package com.nahag.app

import kotlin.coroutines.coroutineContext
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.SocketTimeoutException

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * המוח של עוזי – אחד לכל האפליקציה (לא תלוי במסך).
 * המסך, כפתור הקול בהגה ו-DriveService (מצב נהיגה ברקע) כולם מפעילים אותו.
 * סבב שיחה: הקשבה → פקודה מובנית / AI → הקראה → (שיחה רציפה) הקשבה שוב כמה שניות.
 * במצב נהיגה, כשאין סבב פעיל – לולאת מילת הפעלה "היי עוזי".
 */
class Assistant private constructor(private val app: Context) {

    val prefs = Prefs(app)
    val speaker = Speaker(app)
    private val speech = SpeechInput(app)
    private val gemini = GeminiEngine(app, Tools.ALL, { prefs.geminiKey }, { prefs.geminiModel })
    private val claude = ClaudeEngine(app, Tools.ALL, { prefs.claudeKey }, { prefs.claudeModel })
    private val engine: ChatEngine get() = if (prefs.provider == Prefs.CLAUDE) claude else gemini
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = MainScope()

    init {
        App.ctx = app
        DiagLog.init(app)
        WhatsApp.ensureBusinessShown(app)
    }

    var state by mutableStateOf(VoiceState.IDLE)
        private set
    var status by mutableStateOf("")
        private set
    var heard by mutableStateOf("")
        private set
    var answer by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)

    /** מצב נהיגה פעיל (DriveService רץ) */
    var driveMode by mutableStateOf(false)
        private set

    /** מה קורה עם מילת ההפעלה – להצגה במסך */
    var wakeStatus by mutableStateOf("")
        private set

    /** היסטוריית השיחה (מה נאמר → מה עוזי ענה) – למסך העוזר היומי */
    val history = mutableStateListOf<Pair<String, String>>()

    private fun addHistory(said: String, reply: String) {
        if (reply.isBlank()) return
        history.add(said to reply)
        while (history.size > 40) history.removeAt(0)
    }

    @Volatile private var job: Job? = null

    /** סבב שיחה פעיל (נקרא גם מה-thread של VoiceWake) */
    val busy: Boolean get() = job != null || micHeld

    /** מקליטים את הקול לרישום (VoiceWakeUi) – אף אחד אחר לא תופס את המיקרופון */
    @Volatile private var micHeld = false

    fun holdMic(on: Boolean) {
        micHeld = on
        refreshHandsFree()
    }

    private var wakeJob: Job? = null
    private var trackJob: Job? = null
    private var wakeOnDevice = true
    private var endConversation = false

    /** הסבב התחיל מ"זיהוי הקול שלי" – במסך נעול עונים רק על דברים לא פרטיים (LockGuard) */
    private var wokenByVoice = false

    /** פקודה שביקשה להמשיך להקשיב (למשל ספירת מזומן) – גם כששיחה רציפה כבויה */
    private var keepListening = false

    /** שגרה ("יוצא לעבודה") – מוזיקה אחרי ההקראה */
    private var musicAfter = false

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** הכפתור הגדול / כפתור בהגה */
    fun onMainButton() {
        when (state) {
            VoiceState.IDLE -> startTurn()
            VoiceState.LISTENING -> speech.stopListening()
            VoiceState.THINKING, VoiceState.SPEAKING -> stopAll()
        }
    }

    /**
     * סבב שיחה. firstText = בקשה שכבר נאמרה (למשל "היי עוזי מה השעה").
     * beep = צפצוף קצר לפני ההקשבה (כשהופעל בלי מגע).
     */
    fun startTurn(firstText: String? = null, beep: Boolean = false, fromWake: Boolean = false) {
        // בהקלדה (מצב יומי) לא צריך מיקרופון
        if (firstText == null && !hasMic()) {
            error = "אין הרשאת מיקרופון – פתח את עוזי ולחץ על הכפתור"
            return
        }
        launchTurn {
            wokenByVoice = fromWake
            if (beep) beep()
            var text = firstText
            var followUp = false
            var wasCut = false
            endConversation = false
            keepListening = false
            while (true) {
                alternatives = emptyList()
                val said = text ?: run {
                    state = VoiceState.LISTENING
                    status = if (followUp) "ממשיך להקשיב… אפשר להמשיך לדבר" else ""
                    heard = ""
                    // אם לא מתחילים לדבר תוך 6 שניות – מפסיקים להקשיב
                    val wait = if (keepListening) 12_000L else if (followUp && !wasCut) followSeconds() * 1000L else 6_000L
                    speech.listen(preferOffline = !isOnline(), noSpeechTimeoutMs = wait, hints = Hypotheses.hints(app)) { heard = it }
                        ?.takeIf { it.isNotBlank() }
                        ?.let { first -> chooseHypothesis(first) }
                }
                if (said == null) {
                    if (!followUp) {
                        error = if (driveMode && prefs.wakeWord) "לא שמעתי. אמור \"היי עוזי\" או לחץ ונסה שוב."
                        else "לא שמעתי. לחץ ונסה שוב."
                    }
                    break
                }
                heard = said
                answer = ""
                state = VoiceState.THINKING
                status = "חושב…"
                endConversation = false
                keepListening = false
                // לפני הצליל וההקראה: גם הקול של עוזי עצמו נחשב isMusicActive
                val music = audio.isMusicActive
                val reply = respondWithSound(said)
                if (reply == null) {
                    endConversation = true
                    break
                }
                answer = reply
                addHistory(said, reply)
                if (WakeWord.match(said) != "") Repeat.last = reply // "כן, אדוני?" לא נחשב
                val cut = speakReply(reply, music)
                wasCut = cut != null
                if (cut != null) {
                    // קטעו את עוזי: הבקשה שנאמרה מעליו, ואם לא נשמעה בקשה – מקשיבים לה
                    musicAfter = false
                    text = cut.ifBlank { null }
                    followUp = true
                    continue
                }
                if (musicAfter) {
                    musicAfter = false
                    try { Music.run(app, Music.Action.PLAY) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
                }
                if (endConversation || !hasMic()) break
                // כשמתנגנת מוזיקה לא ממשיכים להקשיב – המילים של השיר היו הופכות לשאלה
                if (!keepListening && (followSeconds() <= 0 || music || Live.track?.playing == true)) break
                text = null
                followUp = true
            }
        }
    }

    /** שניות הקשבה אחרי תשובה במצב הנוכחי (0 = לא ממשיכים) */
    private fun followSeconds(): Int = if (driveMode && !prefs.followUpDrive) 0 else prefs.followUpSeconds

    /** השיחה הסתיימה ("תודה", "עצור", פקודה שבוצעה) – החלון הצף יכול להיסגר מהר */
    val conversationEnded: Boolean get() = endConversation

    /** מיקרופון בחלון הצף: באמצע תשובה – משתיק ומקשיב מיד */
    fun interrupt() {
        if (state == VoiceState.SPEAKING) startTurn() else onMainButton()
    }

    /** חלון חדש נפתח – בלי הטקסט של השיחה הקודמת */
    fun clearTurn() {
        heard = ""
        answer = ""
        error = null
    }

    /** החלון הצף נעלם (עברו לאפליקציה אחרת): לא ממשיכים להקשיב, אבל מסיימים תשובה שכבר התחילה */
    fun onPanelHidden() {
        if (driveMode) return
        if (state == VoiceState.LISTENING) stopAll() else endConversation = true
    }

    /** צליל עדין כל שנייה וחצי בזמן שמחכים לתשובה. לא בזמן שעוזי שואל "כן או לא?" ומקשיב */
    private suspend fun respondWithSound(said: String): String? = coroutineScope {
        val sound = if (!prefs.thinkSound) null else launch {
            delay(900) // פקודה מובנית עונה מיד – בלי צליל
            while (true) {
                if (state == VoiceState.THINKING) ThinkSound.play()
                delay(1500)
            }
        }
        try { respond(said) } finally { sound?.cancel() }
    }

    private var bargeFailures = 0

    /** השערות נוספות של הזיהוי למשפט הנוכחי – נבדקות רק אם הראשונה לא פקודה מובנית */
    private var alternatives: List<String> = emptyList()

    /** הפקודה המובנית הראשונה שמתאימה: מה שנשמע, ואם לא – השערה דומה. "עצור" רק מההשערה הראשונה */
    /**
     * מבין ההשערות: שם מועדף (refine) ← דירוג (Ranker). שתי פעולות שונות בהפרש קטן → שאלת הבהרה אחת.
     * הכל נרשם ב-SpeechLog (על המכשיר).
     */
    private suspend fun chooseHypothesis(first: String): String {
        val all = speech.alternatives.ifEmpty { listOf(first) }
        val conf = speech.confidences
        val refined = Hypotheses.refine(all, app) ?: first
        if (refined != first) {
            alternatives = emptyList()
            SpeechLog.record(app, all, emptyList(), refined, "favorite")
            return refined
        }
        val pick = Ranker.pick(all, conf, Ranker.entities(app))
        var chosen = pick?.text ?: first
        var how = if (pick == null || pick.index == 0) "first" else "rank"
        if (pick != null && pick.ambiguous && pick.runnerUp != null) {
            state = VoiceState.SPEAKING
            speaker.speak("התכוונת: ${pick.text}, או: ${pick.runnerUp}?", prefs.speechRate)
            state = VoiceState.LISTENING
            val ans = try { speech.listen(preferOffline = !isOnline(), mode = Listen.CONFIRM, hints = listOf(pick.text, pick.runnerUp)) } catch (e: SpeechException) { null }
            chosen = when {
                ans == null -> pick.text
                Ranker.distance(ans, pick.runnerUp) < Ranker.distance(ans, pick.text) -> pick.runnerUp
                else -> pick.text
            }
            how = "asked"
        }
        if (how != "first") DiagLog.log("👂 השערה", "\"${first.take(40)}\" → \"${chosen.take(40)}\" ($how)")
        alternatives = if (chosen == first) Hypotheses.alternatives(all) else emptyList()
        SpeechLog.record(app, all, pick?.scores.orEmpty(), chosen, how)
        return chosen
    }

    private suspend fun localCommand(text: String, confirm: suspend (String) -> Boolean): LocalCommands.Result? {
        LocalCommands.handle(text, app, confirm)?.let { return it }
        for (alt in alternatives) {
            val t = WakeWord.match(alt) ?: alt
            if (t.isBlank()) continue
            val r = LocalCommands.handle(t, app, confirm) ?: continue
            if (r.action == LocalCommands.Action.STOP) continue
            DiagLog.log("👂 השערה", "\"${text.take(40)}\" → \"${t.take(40)}\"")
            heard = t
            return r
        }
        return null
    }

    /**
     * מקריא תשובה ובמקביל מקשיב אם המשתמש מדבר מעליה (`BargeIn`).
     * null = הוקרא עד הסוף; אחרת מה שהמשתמש אמר ("" = רק קטע). באישורים ("כן או לא?") לא משתמשים בזה.
     */
    private suspend fun speakReply(reply: String, music: Boolean): String? = coroutineScope {
        state = VoiceState.SPEAKING
        val spoken = Speaker.forEar(Speaker.cleanForSpeech(reply))
        // תשובה קצרה נגמרת לפני שהמיקרופון נפתח
        if (!prefs.bargeIn || bargeFailures >= 3 || spoken.length < 40 || !hasMic() || inCall()) {
            speaker.speak(reply, prefs.speechRate)
            return@coroutineScope null
        }
        val strict = driveMode || music || Live.track?.playing == true
        var cut = false
        fun check(p: String) {
            if (!cut && BargeIn.isInterrupt(p, spoken, strict)) {
                cut = true
                speaker.stop()
                state = VoiceState.LISTENING
                DiagLog.log("✋ קטיעה", "\"${p.takeLast(40)}\"")
            }
            if (cut) heard = BargeIn.request(p, spoken)
        }
        muteTone(true)
        try {
            val ear = async {
                var said: String? = null
                var tries = 0
                while (said == null && tries < 6) {
                    tries++
                    val r = try {
                        speech.listen(preferOffline = !isOnline(), onDevice = wakeOnDevice, maxMs = 30_000, hints = BARGE_HINTS) { check(it) }
                    } catch (e: SpeechException) {
                        if (wakeOnDevice && e.code in ON_DEVICE_FALLBACK) wakeOnDevice = false
                        else {
                            bargeFailures++
                            DiagLog.log("✋ קטיעה", "שגיאה ${e.code}: ${e.message}")
                            break
                        }
                        null
                    }
                    if (r != null) check(r)
                    if (cut) said = r?.let { BargeIn.request(it, spoken) } ?: "" else delay(300)
                }
                said ?: ""
            }
            speaker.speak(reply, prefs.speechRate)
            if (cut) {
                ear.await()
            } else {
                ear.cancelAndJoin()
                delay(200) // שהמזהה ישתחרר לפני ההקשבה הבאה
                null
            }
        } finally {
            muteTone(false)
        }
    }

    /** בלי ביפ של הזיהוי באמצע ההקראה. לא נוגעים ב-STREAM_MUSIC – שם עוזי מדבר */
    private fun muteTone(on: Boolean) {
        if (!prefs.quietWake) return
        val dir = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (st in listOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)) {
            try { audio.adjustStreamVolume(st, dir, 0) } catch (e: Exception) { }
        }
    }

    /** הקראה קצרה בלי הקשבה אחריה */
    fun say(text: String) {
        Repeat.last = text
        launchTurn(listen = false) {
            state = VoiceState.SPEAKING
            speaker.speak(text, prefs.speechRate)
        }
    }

    /** הודעה יזומה (למשל פנייה חדשה בסניף): מחכה עד דקה שעוזי יתפנה, ורק במצב נהיגה. */
    fun announce(text: String, force: Boolean = false) {
        if (Mute.active(prefs)) return // "שקט לרבע שעה" – גם ממועדפים
        if (!force && Messages.isQuiet(prefs)) return // שעות שקטות (force = מועדף שעוקף)
        scope.launch {
            val until = System.currentTimeMillis() + 60_000
            while (state != VoiceState.IDLE && System.currentTimeMillis() < until) kotlinx.coroutines.delay(1000)
            if (state == VoiceState.IDLE && driveMode) {
                heard = ""
                answer = text
                say(text)
            }
        }
    }

    /**
     * שיחה נכנסת: מנמיך צלצול, "שיחה נכנסת מדני. לענות?", ומקשיב עד סוף הצלצול ל"ענה" / "דחה" / "תשתיק" (`CallAnswer.reply`).
     * "ענה" מתקבל באמצע משפט; "כן"/"לא" רק מיד אחרי השאלה. אחרי "תשתיק" עוד אפשר להגיד "ענה".
     */
    fun onIncomingCall(c: RingingCall) {
        if (!CallAnswer.enabled(app, driveMode)) return
        if (!hasMic()) return
        heard = ""
        launchTurn {
            val restore = CallAnswer.lowerRinger(app)
            var unmute: (() -> Unit)? = null
            fun ringing() = Live.ringing?.key == c.key
            try {
                val who = c.caller.ifBlank { "מספר לא מזוהה" }
                answer = "📞 שיחה נכנסת: $who"
                val maxAsks = if (CallAnswer.repeatOn(app)) 3 else 1
                val until = System.currentTimeMillis() + 60_000
                var asks = 0
                var listens = 0
                var errors = 0
                while (ringing() && System.currentTimeMillis() < until && errors < 5) {
                    // שואלים בהתחלה, ושוב אחרי כל שתי הקשבות בלי תשובה
                    val ask = unmute == null && asks < maxAsks && listens % 2 == 0
                    if (ask) {
                        asks++
                        state = VoiceState.SPEAKING
                        speaker.speak(if (asks == 1) "שיחה נכנסת מ$who. לענות?" else "$who מתקשר. לענות או לדחות?", prefs.speechRate)
                        if (!ringing()) break
                    }
                    listens++
                    state = VoiceState.LISTENING
                    heard = ""
                    val said = try {
                        speech.listen(
                            preferOffline = !isOnline(), hints = CallAnswer.HINTS,
                            acceptPartial = { !ringing() || CallAnswer.reply(it, partial = true) != null },
                        ) { heard = it }.also { errors = 0 }
                    } catch (e: SpeechException) {
                        errors++
                        DiagLog.log("📞", "שגיאת הקשבה ${e.code}")
                        null
                    }
                    if (!ringing()) break
                    val reply = said?.let { CallAnswer.reply(it, afterQuestion = ask) }
                    if (said != null) DiagLog.log("📞", "נשמע: \"${said.take(40)}\" → ${reply ?: "לא ברור"}")
                    when (reply) {
                        CallAnswer.Reply.ANSWER -> {
                            unmute?.invoke()
                            unmute = null
                            restore() // הצלצול חוזר לפני המענה – שלא תישאר עוצמה נמוכה
                            if (!CallAnswer.press(c.answer)) speaker.speak("לא הצלחתי לענות", prefs.speechRate)
                            return@launchTurn
                        }
                        CallAnswer.Reply.DECLINE -> {
                            val ok = CallAnswer.press(c.decline)
                            state = VoiceState.SPEAKING
                            speaker.speak(if (ok) "דחיתי" else "לא הצלחתי לדחות", prefs.speechRate)
                            return@launchTurn
                        }
                        CallAnswer.Reply.SILENCE -> if (unmute == null) {
                            unmute = CallAnswer.muteRinger(app)
                            answer = "🔕 $who – מושתק. אפשר עוד להגיד \"ענה\""
                        }
                        null -> {}
                    }
                    delay(250) // שהמזהה ישתחרר
                }
            } finally {
                unmute?.invoke()
                restore()
                state = VoiceState.IDLE
            }
        }
    }

    /** סיכום בוקר בקול (יומן, מזג אוויר, נסיעה, סניף, קניות). thenMusic – מוזיקה אחרי הסיכום. */
    /** סיכום ערב: מה מחר, שיחות שלא נענו, פניות, קניות */
    fun eveningBriefing() {
        heard = "סיכום ערב"
        launchTurn(listen = false) {
            state = VoiceState.THINKING
            status = "מכין סיכום ערב…"
            val text = Evening.build(app)
            answer = text
            addHistory("🌙 סיכום ערב", text)
            state = VoiceState.SPEAKING
            speaker.speak(text, prefs.speechRate)
        }
    }

    fun morningBriefing(thenMusic: Boolean = false) {
        heard = "סיכום בוקר"
        launchTurn(listen = false) {
            state = VoiceState.THINKING
            status = "מכין סיכום בוקר…"
            val text = Morning.build(app)
            Morning.markBriefed(app)
            answer = text
            addHistory("☀️ סיכום בוקר", text)
            state = VoiceState.SPEAKING
            speaker.speak(text, prefs.speechRate)
            if (thenMusic && prefs.musicApp.isNotBlank()) {
                try { Music.run(app, Music.Action.PLAY) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
            }
        }
    }

    /** מקריא הודעת וואטסאפ */
    fun readMessage(m: ChatMsg) {
        heard = ""
        val line = SpokenMessage.line(m.sender, m.text, SpokenMessage.hide(app))
        answer = line
        say(line)
    }

    /** תשובה קולית להודעה: מקשיב, מקריא, ושולח רק אחרי "כן" ברור. */
    fun replyByVoice(m: ChatMsg) {
        if (!hasMic()) {
            error = "אין הרשאת מיקרופון"
            return
        }
        if (m.reply == null) {
            error = "אי אפשר לענות להודעה הזו מכאן – פתח את וואטסאפ"
            return
        }
        launchTurn {
            heard = ""
            answer = ""
            state = VoiceState.SPEAKING
            speaker.speak("מה לענות ל${m.sender}?", prefs.speechRate)
            state = VoiceState.LISTENING
            status = "אמור את התשובה"
            val said = speech.listen(preferOffline = !isOnline(), mode = Listen.DICTATION, hints = Hypotheses.dictationHints(app)) { heard = it }?.takeIf { it.isNotBlank() }
            if (said == null) {
                error = "לא שמעתי תשובה"
                return@launchTurn
            }
            heard = said
            if (!confirmByVoice("לשלוח ל${m.sender}: $said")) {
                answer = "בוטל"
                return@launchTurn
            }
            val ok = Hub.sendReply(app, m, said)
            answer = if (ok) "נשלח ל${m.sender}" else "לא הצלחתי לשלוח. פתח את וואטסאפ"
            state = VoiceState.SPEAKING
            speaker.speak(answer, prefs.speechRate)
        }
    }

    /** כפתור מועדף בדשבורד: "מה לכתוב לאמא?" → הקשבה → אישור → וואטסאפ */
    fun messageByVoice(f: Favorite) {
        if (!hasMic()) {
            error = "אין הרשאת מיקרופון"
            return
        }
        launchTurn {
            heard = ""
            answer = ""
            val reply = dictateMessage(f.label)
            answer = reply
            addHistory("✉️ ${f.label}", reply)
            state = VoiceState.SPEAKING
            speaker.speak(reply, prefs.speechRate)
        }
    }

    /** שואל "מה לכתוב ל-X?", מקשיב, ושולח בוואטסאפ רק אחרי "כן" (send_whatsapp). */
    private suspend fun dictateMessage(name: String): String {
        val c = WhatsApp.findContact(app, name) ?: return "לא מצאתי את $name באנשי הקשר או במועדפים."
        state = VoiceState.SPEAKING
        speaker.speak("מה לכתוב ל${c.name}?", prefs.speechRate)
        state = VoiceState.LISTENING
        status = "אמור את ההודעה"
        heard = ""
        val said = speech.listen(preferOffline = !isOnline(), mode = Listen.DICTATION, hints = Hypotheses.dictationHints(app)) { heard = it }?.takeIf { it.isNotBlank() }
            ?: return "לא שמעתי הודעה. בוטל."
        heard = said
        state = VoiceState.THINKING
        val input = org.json.JSONObject().put("name", name).put("text", said)
        if (!confirmByVoice(SendWhatsAppTool.confirmationPrompt(input))) return "בוטל."
        status = "שולח…"
        return SendWhatsAppTool.run(input, app)
    }

    /** ניווט ליעד קבוע (בית / עבודה) */
    fun navigateTo(destination: String) {
        scope.launch {
            try {
                NavigateTool.run(org.json.JSONObject().put("destination", destination), app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendlyError(e)
            }
        }
    }

    /** כשמתחברים לרכב: מוזיקה אחרי ה"מוכן לנסיעה" */
    fun autoPlayMusic() {
        if (prefs.musicApp.isBlank()) return
        scope.launch {
            delay(2500)
            try {
                Music.run(app, Music.Action.PLAY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // לא קריטי
            }
        }
    }

    private fun focusRequest(gain: Int): android.media.AudioFocusRequest =
        android.media.AudioFocusRequest.Builder(gain)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener { }
            .build()

    private val musicHold by lazy { focusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE) }
    private val musicDuck by lazy { focusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) }

    /**
     * בזמן שעוזי מקשיב: ברירת מחדל רק מנמיך את המוזיקה (`pause_music_v2` כבוי); אם דלוק – עוצר אותה.
     * הקראה בלי הקשבה (הודעה נכנסת, תזכורת, סיכום) – לא נוגעים כאן, `Speaker` כבר מנמיך. המשתמש לא רוצה שהמוזיקה תיעצר.
     */
    private fun holdMusic(listen: Boolean): Boolean {
        if (!listen || !audio.isMusicActive) return false
        val pause = app.getSharedPreferences("nahag", Context.MODE_PRIVATE).getBoolean("pause_music_v2", false)
        return try {
            audio.requestAudioFocus(if (pause) musicHold else musicDuck) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    private fun releaseMusic() {
        try { audio.abandonAudioFocusRequest(musicHold) } catch (e: Exception) { }
        try { audio.abandonAudioFocusRequest(musicDuck) } catch (e: Exception) { }
    }

    /** מריץ סבב אחד בכל פעם: עוצר את הקודם ואת מילת ההפעלה, ובסוף מחזיר את מילת ההפעלה. */
    private fun launchTurn(listen: Boolean = true, block: suspend () -> Unit) {
        val oldTurn = job
        val oldWake = wakeJob
        wakeJob = null
        oldTurn?.cancel()
        oldWake?.cancel()
        speaker.stop()
        if (listen) AssistOverlay.onTurn(app)
        job = scope.launch {
            val me = coroutineContext[Job]
            if (oldTurn != null) {
                oldTurn.join()
                if (listen) delay(200) // גם הסבב הקודם אולי הקשיב (קטיעה) – שהמזהה ישתחרר
            }
            if (oldWake != null) {
                oldWake.join()
                delay(250) // שהמזהה הקודם ישתחרר
            }
            if (listen) VoiceWake.awaitReleased()
            error = null
            // מוזיקה מפריעה למיקרופון → עוצרים אותה לזמן הסבב (audio focus זמני), והיא חוזרת לבד בסוף
            val held = holdMusic(listen)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = friendlyError(e)
                DiagLog.error("סבב", e)
                error = msg
                state = VoiceState.SPEAKING
                speaker.speak(msg, prefs.speechRate)
            } finally {
                if (held) releaseMusic()
                if (job === me) {
                    job = null
                    state = VoiceState.IDLE
                    status = ""
                    resumeWake()
                }
            }
        }
    }

    /**
     * קודם פקודות מובנות (בלי אינטרנט). רק אם לא זוהתה פקודה – בינה מלאכותית, אם מופעלת ויש אינטרנט.
     * null = אין מה להגיד (למשל "עצור").
     */
    private suspend fun respond(text: String): String? {
        val t0 = System.currentTimeMillis()
        var route = "מובנה"
        var reply: String? = null
        return try {
            respondInner(text) { route = it }.also { reply = it }
        } finally {
            val sec = (System.currentTimeMillis() - t0) / 100 / 10.0
            DiagLog.log(
                if (sec >= 8) "🐢" else "💬",
                "\"${text.take(40)}\" → $route · $sec ש'" + (reply?.let { " · ${it.take(40)}" } ?: ""),
            )
        }
    }

    private suspend fun respondInner(said: String, setRoute: (String) -> Unit): String? {
        val confirm: suspend (String) -> Boolean = { prompt -> confirmByVoice(prompt) }
        // "היי עוזי …" גם בהקלדה / בכפתור – בלי מילת ההפעלה, כדי שהפקודות המובנות יזהו
        val text = WakeWord.match(said) ?: said
        if (text.isBlank()) {
            keepListening = true
            return "כן${Persona.addr(app)}?"
        }
        // טלפון נעול (לא בנהיגה): בכל מקור – קול, כפתור, אוזניות, אפליקציה אחרת – רק דברים לא פרטיים
        if (!driveMode && !prefs.lockedFull && LockGuard.locked(app)) {
            alternatives = emptyList() // השערה דומה לא תעקוף את ההגנה
            if (!LockGuard.isPublic(text)) {
                setRoute("נעול")
                endConversation = true
                return LockGuard.REPLY
            }
        }
        localCommand(text, confirm)?.let { r ->
            when (r.action) {
                LocalCommands.Action.STOP -> return null
                LocalCommands.Action.NEW_CONVERSATION -> { gemini.reset(); claude.reset() }
                LocalCommands.Action.DONE -> endConversation = true
                LocalCommands.Action.DICTATE -> return dictateMessage(r.arg)
                LocalCommands.Action.CONTINUE -> keepListening = true
                LocalCommands.Action.MUSIC_AFTER -> { endConversation = true; musicAfter = true }
                LocalCommands.Action.NONE -> {}
            }
            return r.reply
        }
        return when {
            !prefs.aiEnabled -> LocalCommands.NOT_UNDERSTOOD
            prefs.activeKey.isBlank() -> "בשביל שאלות חופשיות צריך מפתח בינה מלאכותית בהגדרות. " + LocalCommands.HELP
            !isOnline() -> "אין אינטרנט, אז רק פקודות מובנות. " + LocalCommands.HELP
            else -> {
                setRoute("AI (${prefs.provider})")
                engine.ask(userText = text, confirm = confirm, onStatus = { status = it; DiagLog.log("   ↳", it) })
            }
        }
    }

    /** שואל בקול "כן או לא?" ומקשיב. ברירת המחדל היא לא – שום דבר לא יוצא בלי "כן" ברור. */
    /**
     * אישור קולי: כל ההשערות נבדקות – "לא" ברור באחת מהן = לא. "כן" רק מההשערה הראשונה ובצורה ברורה.
     * לא שמעתי / לא ברור → שואלים שוב פעם אחת, במקום לבטל מיד. ברירת המחדל עדיין "לא".
     */
    private suspend fun confirmByVoice(prompt: String): Boolean = withContext(Dispatchers.Main) {
        state = VoiceState.SPEAKING
        speaker.speak("$prompt. כן או לא?", prefs.speechRate)
        var asked = 0
        while (true) {
            state = VoiceState.LISTENING
            heard = ""
            val reply = try {
                speech.listen(preferOffline = !isOnline(), hints = CONFIRM_HINTS, mode = Listen.CONFIRM) { heard = it }
            } catch (e: SpeechException) {
                null
            }
            state = VoiceState.THINKING
            val all = listOfNotNull(reply) + speech.alternatives
            val decision = YesNo.decide(reply, all)
            if (decision == true) return@withContext true
            if (decision == false || asked >= 1) {
                speaker.speak("בוטל", prefs.speechRate)
                return@withContext false
            }
            asked++
            state = VoiceState.SPEAKING
            speaker.speak("לא הבנתי. כן או לא?", prefs.speechRate)
        }
        @Suppress("UNREACHABLE_CODE")
        false
    }

    fun stopAll() {
        job?.cancel()
        job = null
        speaker.stop()
        state = VoiceState.IDLE
        status = ""
        resumeWake()
    }

    fun newConversation() {
        stopAll()
        gemini.reset()
        claude.reset()
        heard = ""
        answer = ""
        error = null
        history.clear()
    }

    // ---------- מצב נהיגה + מילת הפעלה ----------

    /** נקרא מ-DriveService בלבד */
    fun changeDriveMode(on: Boolean) {
        if (driveMode == on) return
        driveMode = on
        loopGaveUp = false
        if (on) {
            // נסיעה חדשה – הזדמנות חדשה למצב הרציף, ולהקשבה עם מוזיקה
            segmentedOffUntil = 0L
            segmentedMisses = 0
            musicHits = 0
        }
        DiagLog.log("🚗", if (on) "מצב נהיגה הופעל" else "מצב נהיגה כובה")
        DriveDnd.apply(app, on)
        trackJob?.cancel()
        trackJob = null
        if (on) {
            // מיקום אחרון בזמן נסיעה – ל"איפה חניתי?" (רק אם הופעל בהגדרות)
            if (prefs.trackParking) trackJob = scope.launch {
                while (true) {
                    try { Places.track(app) } catch (e: Exception) { }
                    delay(30_000)
                }
            }
            Messages.driveStart = System.currentTimeMillis()
            wakeOnDevice = true
            resumeWake()
        } else {
            wakeJob?.cancel()
            wakeJob = null
            wakeStatus = ""
            muteBeep(false)
            job?.cancel()
            job = null
            speaker.stop()
            state = VoiceState.IDLE
            status = ""
            resumeWake() // מצב בית: "היי עוזי" אם עוזי פתוח על המסך
        }
    }

    /** אחרי שינוי בהגדרות */
    fun refreshHandsFree() {
        if (!prefs.wakeWord || !wakeAllowed()) {
            wakeJob?.cancel()
            wakeJob = null
            wakeStatus = ""
            muteBeep(false)
        } else {
            resumeWake()
        }
    }

    /** עוזי פתוח על המסך (MainActivity onResume/onPause) – במצב בית "היי עוזי" עובד רק אז */
    @Volatile var screenVisible = false
        private set

    fun setScreenVisible(v: Boolean) {
        screenVisible = v
        if (driveMode) return
        if (v) {
            musicHits = 0
            resumeWake()
        } else {
            wakeJob?.cancel()
            wakeJob = null
            wakeStatus = ""
            muteBeep(false)
        }
    }

    /** הלולאה של זיהוי הדיבור נכשלה שוב ושוב בנסיעה הזו → "זיהוי הקול שלי" מחליף אותה */
    @Volatile private var loopGaveUp = false

    /** בנהיגה: VoiceWake מקשיב במקום הלולאה (בחירת המשתמש, או גיבוי) */
    val driveByVoice: Boolean
        get() = driveMode && prefs.wakeWord && VoiceWake.running && (prefs.voiceWakeDrive || loopGaveUp)

    /** מקור הקשבה אחד בכל רגע: או הלולאה כאן, או VoiceWake */
    private fun wakeAllowed() = !micHeld &&
        (if (driveMode) !driveByVoice else screenVisible && prefs.wakeDaily && !VoiceWake.running)

    private fun resumeWake() {
        if (!wakeAllowed() || !prefs.wakeWord || !hasMic()) {
            wakeStatus = if (driveByVoice) "😴 ישן – אמור \"היי עוזי\"" else ""
            return
        }
        val old = wakeJob
        if (job != null || old?.isActive == true) return
        // הלולאה הקודמת בוטלה אבל אולי עוד משחררת את המיקרופון – מחכים לה לפני שפותחים חדשה
        wakeJob = scope.launch {
            old?.join()
            wakeLoop()
        }
    }

    /**
     * VoiceWake חושד ששמע "היי עוזי": מוודאים בזיהוי דיבור על אותו שמע (`pipe`), ואם כן – מתחילים סבב עם הבקשה שנאמרה.
     * רשום כ-wakeJob: לחיצה על המיקרופון באמצע מבטלת אותו כמו את הלולאה הרגילה.
     * done (ב-main): true = התעורר, false = לא "עוזי", null = הזיהוי לא עבד (אין רשת / עסוק / בוטל).
     */
    fun verifyWake(pipe: ParcelFileDescriptor, onDevice: Boolean, onPartial: (String) -> Unit, done: (Boolean?) -> Unit) {
        if (job != null || wakeJob?.isActive == true) {
            done(null)
            return
        }
        wakeJob = scope.launch {
            var result: Boolean? = null
            try {
                val text = try {
                    muteBeep(prefs.quietWake)
                    speech.listen(preferOffline = !isOnline(), onDevice = onDevice, maxMs = 11_000, audio = pipe, onPartial = onPartial)
                } finally {
                    muteBeep(false)
                }
                val request = text?.let { WakeWord.match(it) }
                result = request != null
                // תוקף: רק אם האימות הזה עדיין הנוכחי (לא בוטל, לא התחיל סבב אחר בינתיים)
                val self = coroutineContext[Job]
                if (request != null && wakeJob === self && job == null && !micHeld) {
                    wakeJob = null // כמו ב-wakeLoop: ש-startTurn לא יחכה לעצמו
                    wake(request)
                } else if (request != null) {
                    result = null
                }
            } catch (e: SpeechException) {
                DiagLog.log("🗣️ הקול שלי", "אימות: שגיאה ${e.code}")
            } finally {
                done(result)
            }
        }
    }

    /** התעוררות מ-VoiceWake. request ריק = צליל והקשבה. במסך כבוי/נעול מציגים את חלון העוזר, אם Android מרשה */
    fun wake(request: String) {
        if (!driveMode && AssistActivity.needsLockScreenWindow(app)) {
            clearTurn()
            AssistActivity.open(app, attach = true)
        }
        startTurn(firstText = request.ifBlank { null }, beep = request.isBlank(), fromWake = true)
    }

    /** בסוף ההקלטה: האם זיהוי הדיבור יודע לקבל שמע מצינור, ומזהה בו "היי עוזי". מחזיר מצב ל-`voiceWakeVerify` */
    suspend fun testVerify(clips: List<ShortArray>): String {
        if (Build.VERSION.SDK_INT < 33) return ""
        for (mode in listOf(VoiceWakeService.MODE_GOOGLE, VoiceWakeService.MODE_DEVICE)) {
            for (clip in clips.take(2)) {
                val pipe = AudioPipe()
                try {
                    pipe.put(clip)
                    pipe.put(ShortArray(Kws.RATE))
                    pipe.end()
                    val text = withTimeoutOrNull(9_000) {
                        speech.listen(preferOffline = !isOnline(), onDevice = mode == VoiceWakeService.MODE_DEVICE, maxMs = 7_000, audio = pipe.read)
                    }
                    DiagLog.log("🗣️ הקול שלי", "בדיקת אימות $mode: \"${text.orEmpty().take(40)}\"")
                    if (text != null && WakeWord.match(text) != null) return mode
                } catch (e: SpeechException) {
                    DiagLog.log("🗣️ הקול שלי", "בדיקת אימות $mode: שגיאה ${e.code}")
                } finally {
                    pipe.release()
                }
                delay(300)
            }
        }
        return ""
    }

    /** מקשיב ברצף (עדיף על המכשיר, בלי אינטרנט) עד ששומע "היי עוזי". */
    private suspend fun wakeLoop() {
        delay(400)
        var failures = 0
        while (true) {
            if (inCall()) {
                wakeStatus = "📞 בשיחה – \"היי עוזי\" מושהה"
                delay(3000)
                continue
            }
            if (prefs.wakeOnlyCharging && !Power.charging(app)) {
                wakeStatus = "🔋 \"היי עוזי\" רק בטעינה – לחץ על המיקרופון"
                delay(10_000)
                continue
            }
            if (prefs.wakePauseAudio && audio.isMusicActive) {
                wakeStatus = "🎵 מתנגן שמע – \"היי עוזי\" מושהה, לחץ על המיקרופון"
                delay(3000)
                continue
            }
            val segmented = segmentedOk && Build.VERSION.SDK_INT >= 33
            if (musicNow() && (!segmented || musicHits >= 2)) {
                // זיהוי הדיבור של Google עוצר את המוזיקה בכל פתיחה (במצב הרגיל – כל 12 שניות)
                if (driveMode && VoiceWake.running) {
                    DiagLog.log("🎤 היי עוזי", "מתנגנת מוזיקה – עובר ל\"זיהוי הקול שלי\"")
                    loopGaveUp = true
                    wakeJob = null
                    wakeStatus = "😴 ישן – אמור \"היי עוזי\""
                    return
                }
                if (!musicHoldLogged) DiagLog.log("🎤 היי עוזי", "מתנגנת מוזיקה – מושהה כדי לא לעצור אותה")
                musicHoldLogged = true
                wakeStatus = "🎵 מתנגנת מוזיקה – לחץ על המיקרופון"
                delay(2000)
                continue
            }
            musicHoldLogged = false
            wakeStatus = "😴 ישן – אמור \"היי עוזי\""
            // מצב רציף (Android 13+): מיקרופון אחד פתוח עד 5 דקות, בלי "רענון" אחרי כל משפט
            if (segmented && Build.VERSION.SDK_INT >= 33) {
                var request: String? = null
                val t0 = System.currentTimeMillis()
                val got = try {
                    muteBeep(prefs.quietWake)
                    listenStartedAt = t0
                    speech.listenSegmented(
                        sessionMs = 5 * 60_000L,
                        onDevice = wakeOnDevice,
                        preferOffline = !isOnline(),
                        shouldStop = {
                            guardMusic()
                            inCall() || (prefs.wakeOnlyCharging && !Power.charging(app)) ||
                                (prefs.wakePauseAudio && audio.isMusicActive)
                        },
                    ) { seg -> WakeWord.match(seg, strict = musicLikely())?.also { request = it } != null }.also { failures = 0 }
                } catch (e: SpeechException) {
                    if (wakeOnDevice && e.code in ON_DEVICE_FALLBACK) {
                        wakeOnDevice = false
                        delay(300)
                        continue
                    }
                    failures++
                    if (failures <= 3) DiagLog.log("🎤 היי עוזי", "שגיאה (רציף) ${e.code}: ${e.message}")
                    if (failures >= 3) {
                        segmentedOffUntil = System.currentTimeMillis() + SEGMENTED_RETRY_MS
                        DiagLog.log("🎤 היי עוזי", "מצב רציף נכשל – חוזר למצב רגיל")
                    }
                    delay((failures * 2000L).coerceAtMost(15_000L))
                    continue
                } finally {
                    muteBeep(false)
                    Power.addListening(app, System.currentTimeMillis() - t0)
                }
                // null אחרי דקה = השירות פשוט סיים את הסשן. רק סגירות מהירות חוזרות = לא נתמך
                if (got == null && System.currentTimeMillis() - t0 < 10_000) {
                    if (++segmentedMisses >= 3) {
                        segmentedMisses = 0
                        segmentedOffUntil = System.currentTimeMillis() + SEGMENTED_RETRY_MS
                        DiagLog.log("🎤 היי עוזי", "מצב רציף לא עובד כרגע – מצב רגיל ל-5 דקות")
                    }
                    delay(500)
                    continue
                }
                segmentedMisses = 0
                if (!segmentedLogged) {
                    segmentedLogged = true
                    DiagLog.log("🎤 היי עוזי", "מצב רציף פעיל")
                }
                val req = request
                if (req == null) {
                    delay(300)
                    continue
                }
                wakeStatus = ""
                wakeJob = null
                startTurn(firstText = req.ifBlank { null }, beep = req.isBlank())
                return
            }
            val started = System.currentTimeMillis()
            val text = try {
                muteBeep(prefs.quietWake)
                listenStartedAt = started
                speech.listen(preferOffline = !isOnline(), onDevice = wakeOnDevice, maxMs = 12_000, hints = SpeechInput.WAKE_HINTS, mode = Listen.WAKE).also { failures = 0 }
            } catch (e: SpeechException) {
                if (wakeOnDevice && e.code in ON_DEVICE_FALLBACK) {
                    // זיהוי על המכשיר לא תומך בעברית כאן – עוברים לזיהוי הרגיל (עדיין אופליין אם מותקן)
                    wakeOnDevice = false
                    delay(300)
                    continue
                }
                failures++
                if (failures <= 3) DiagLog.log("🎤 היי עוזי", "שגיאה ${e.code}: ${e.message}")
                if (failures >= 6 && driveMode && VoiceWake.running) {
                    DiagLog.log("🎤 היי עוזי", "זיהוי הדיבור נכשל שוב ושוב – עובר ל\"זיהוי הקול שלי\"")
                    loopGaveUp = true
                    wakeJob = null
                    wakeStatus = "😴 ישן – אמור \"היי עוזי\""
                    return
                }
                wakeStatus = when (e.code) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "⚠️ \"היי עוזי\" בלי אינטרנט צריך עברית אופליין – ראה הגדרות"
                    else -> "⚠️ ${e.message}"
                }
                delay((failures * 2000L).coerceAtMost(15_000L))
                continue
            } finally {
                muteBeep(false)
                Power.addListening(app, System.currentTimeMillis() - started)
            }
            if (text == null) {
                // נגמר מהר בלי דיבור (רעש ברכב) – לא להתחיל מחדש כל שנייה
                quickEmpty = if (System.currentTimeMillis() - started < 3000) quickEmpty + 1 else 0
                delay(if (quickEmpty > 0) (quickEmpty * 700L).coerceAtMost(4000L) else 150L)
                continue
            }
            quickEmpty = 0
            // כשמתנגן שמע – רק "היי עוזי" מלא, כדי לא להתעורר ממילים בשיר/בפודקאסט
            val request = WakeWord.match(text, strict = musicLikely())
            if (request == null) {
                delay(100)
                continue
            }
            wakeStatus = ""
            wakeJob = null // כדי ש-startTurn לא יחכה ללולאה הזו עצמה
            startTurn(firstText = request.ifBlank { null }, beep = request.isBlank())
            return
        }
    }

    private var quickEmpty = 0
    /** מצב הקשבה רציף ל"היי עוזי" – נכבה לבד ל-5 דקות אם הוא לא עובד */
    private val segmentedOk get() = System.currentTimeMillis() >= segmentedOffUntil
    private var segmentedOffUntil = 0L
    private var segmentedMisses = 0

    /** מתי נפתחה ההקשבה האחרונה של הלולאה, וכמה פעמים היא עצרה את המוזיקה (בנסיעה הזו) */
    private var listenStartedAt = 0L
    private var musicHits = 0
    private var musicHoldLogged = false
    private var musicNowAt = 0L

    /** מתנגנת מוזיקה עכשיו (כולל הפסקה קצרה בין שירים) */
    private fun musicNow(): Boolean {
        val now = System.currentTimeMillis()
        if (audio.isMusicActive || Live.track?.playing == true) musicNowAt = now
        return musicNowAt != 0L && now - musicNowAt < 6_000
    }

    /** מ-Hub (main): המוזיקה נעצרה. מיד אחרי פתיחת הקשבה = ההקשבה עצרה אותה */
    fun onMusicStopped() {
        if (wakeJob?.isActive != true || System.currentTimeMillis() - listenStartedAt > 3_000) return
        musicHits++
        if (musicHits <= 2) DiagLog.log("🎤 היי עוזי", "ההקשבה עצרה את המוזיקה ($musicHits)")
    }

    private var segmentedLogged = false
    private var beepMuted = false
    private var musicMuted = false

    /**
     * משתיק את ה"ביפ" של זיהוי הדיבור בזמן ההמתנה ל"היי עוזי" (מערכת + התראות, ומוזיקה רק אם לא מתנגן כלום).
     * תמיד מוחזר בסוף כל הקשבה.
     */
    private fun muteBeep(on: Boolean) {
        if (on == beepMuted) return
        beepMuted = on
        val dir = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (st in listOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)) {
            try { audio.adjustStreamVolume(st, dir, 0) } catch (e: Exception) { }
        }
        if (on) {
            // לא משתיקים מוזיקה כשיש ניווט – ההוראות הקוליות של Waze/מפות יוצאות באותו ערוץ
            if (!musicLikely() && Live.nav == null) {
                try {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                    musicMuted = true
                } catch (e: Exception) { }
            }
        } else if (musicMuted) {
            musicMuted = false
            try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) { }
        }
    }

    @Volatile private var lastMusicAt = 0L

    /**
     * יש מוזיקה עכשיו או ממש לאחרונה (בין שירים / טעינה ב-YMusic isMusicActive נהיה false לרגע).
     * אז לא משתיקים את STREAM_MUSIC – המשתמש התלונן שבמצב נהיגה המוזיקה "נכבית".
     */
    private fun musicLikely(): Boolean {
        val now = System.currentTimeMillis()
        if (audio.isMusicActive || Live.track?.playing == true) lastMusicAt = now
        return lastMusicAt != 0L && now - lastMusicAt < 3 * 60_000L
    }

    /** נקרא כל 2 שניות בזמן ההמתנה: אם השתקנו מוזיקה והתחיל לנגן משהו – מחזירים קול מיד */
    private fun guardMusic() {
        if (musicMuted && (audio.isMusicActive || Live.track?.playing == true)) {
            musicMuted = false
            lastMusicAt = System.currentTimeMillis()
            try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) { }
            DiagLog.log("🎵 מוזיקה", "התחילה בזמן המתנה – החזרתי קול")
        }
    }

    private fun inCall(): Boolean = audio.mode == AudioManager.MODE_IN_CALL ||
        audio.mode == AudioManager.MODE_IN_COMMUNICATION ||
        audio.mode == AudioManager.MODE_RINGTONE

    private suspend fun beep() {
        val tone = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (e: RuntimeException) {
            return // אין צפצוף – לא נורא
        }
        try {
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 150)
            delay(250)
        } finally {
            tone.release()
        }
    }

    fun isOnline(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is SpeechException, is ClaudeApiException, is GeminiApiException -> e.message ?: "שגיאה"
        is SocketTimeoutException -> "החיבור איטי מדי. נסה שוב"
        is AiTimeout -> e.message.orEmpty()
        is IOException -> "אין חיבור לאינטרנט"
        else -> "משהו השתבש: ${e.message ?: e.javaClass.simpleName}"
    }

    companion object {
        private val BARGE_HINTS = listOf("עוזי", "עצור", "רגע", "די", "תפסיק", "חכה")
        private const val SEGMENTED_RETRY_MS = 5 * 60_000L

        /** שגיאות שבהן זיהוי על המכשיר לא מתאים → זיהוי רגיל */
        private val ON_DEVICE_FALLBACK = setOf(
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_NETWORK, // על המכשיר בלי חבילת עברית → "אין אינטרנט" שגוי
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            11, // ERROR_SERVER_DISCONNECTED
            12, // ERROR_LANGUAGE_NOT_SUPPORTED
            13, // ERROR_LANGUAGE_UNAVAILABLE
        )

        @Volatile
        private var instance: Assistant? = null

        fun get(context: Context): Assistant =
            instance ?: synchronized(this) {
                instance ?: Assistant(context.applicationContext).also { instance = it }
            }

        private val CONFIRM_HINTS = listOf("כן", "לא", "תשלח", "בטל")

        fun isYes(text: String): Boolean = YesNo.isYes(text)
    }
}
