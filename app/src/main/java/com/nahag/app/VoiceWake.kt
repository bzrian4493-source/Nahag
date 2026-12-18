package com.nahag.app

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * "זיהוי הקול שלי": "היי עוזי" במצב בית גם כשעוזי סגור (כבוי עד שהמשתמש מקליט ומדליק).
 * 1. `KwsCore` משווה את המיקרופון להקלטות של המשתמש, בטלפון בלבד.
 * 2. חשד → אותו שמע (כולל מה שכבר נאמר) עובר לזיהוי הדיבור דרך צינור (EXTRA_AUDIO_SOURCE, Android 13+)
 *    שמוודא שנאמר "עוזי" ומחזיר גם את הבקשה. רק אם הבדיקה בהקלטה הראתה שזה נתמך בטלפון; אחרת סף מחמיר.
 * 3. `Assistant.startTurn` כרגיל (חלון צף).
 * בנהיגה לא פעיל – שם נשארת הלולאה של Assistant (ברעש של רכב ההשוואה חלשה יותר).
 */
object VoiceWake {
    const val SAMPLES = 5
    /** אורך הקלטה אחת */
    const val CLIP_MS = 2600

    /** השירות רץ – אז הלולאה הישנה במצב בית כבויה */
    @Volatile var running = false
        internal set
    /** המיקרופון פתוח אצלנו כרגע */
    @Volatile var recording = false
        internal set

    var status by mutableStateOf("")
        internal set
    /** האירוע האחרון, להצגה בהגדרות */
    var last by mutableStateOf("")
        internal set

    fun supported() = Build.VERSION.SDK_INT >= 29

    private fun dir(c: Context) = File(c.filesDir, "voice_wake").apply { mkdirs() }
    private fun file(c: Context, i: Int) = File(dir(c), "$i.pcm")

    /** ההקלטות נשמרות רק בתיקייה הפרטית של עוזי (בלי גיבוי) – כדי לחשב מחדש אם האלגוריתם משתנה */
    fun save(c: Context, clips: List<ShortArray>) {
        clips.forEachIndexed { i, x ->
            val b = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            b.asShortBuffer().put(x)
            file(c, i).writeBytes(b.array())
        }
    }

    fun load(c: Context): List<ShortArray> = (0 until SAMPLES).mapNotNull { i ->
        val f = file(c, i)
        if (!f.exists()) return@mapNotNull null
        val b = f.readBytes()
        ShortArray(b.size / 2).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    fun enrolled(c: Context) = (0 until SAMPLES).all { file(c, it).exists() }

    fun delete(c: Context) {
        dir(c).listFiles()?.forEach { it.delete() }
        Prefs(c).voiceWake = false
        sync(c)
    }

    /** מפעיל/מכבה לפי ההגדרות. לקרוא רק כשעוזי על המסך או מ-UziInteractionService – אחרת אנדרואיד חוסם את המיקרופון */
    fun sync(c: Context) {
        val app = c.applicationContext
        val want = supported() && Prefs(app).voiceWake && enrolled(app) && Assistant.get(app).hasMic() && !DiagLog.safeMode(app)
        if (want == running) return
        try {
            if (want) app.startForegroundService(Intent(app, VoiceWakeService::class.java))
            else app.stopService(Intent(app, VoiceWakeService::class.java))
        } catch (e: Exception) {
            DiagLog.error("זיהוי הקול שלי", e)
        }
    }

    /** סבב שיחה מתחיל: מחכים שהמיקרופון ישתחרר */
    suspend fun awaitReleased() {
        var left = 20
        while (recording && left-- > 0) delay(30)
    }

    /** בדיקות בלבד (אמולטור בלי מיקרופון): מקור שמע חלופי */
    internal var testMic: (() -> Mic?)? = null

    /** פתיחת מיקרופון 16kHz, או null */
    @SuppressLint("MissingPermission") // הקורא בודק hasMic
    internal fun openMic(): Mic? {
        testMic?.let { return it() }
        val min = AudioRecord.getMinBufferSize(Kws.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return null
        return try {
            val r = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, Kws.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, Kws.BLOCK * 2 * 12),
            )
            if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return null }
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); return null }
            Mic(r)
        } catch (e: Exception) {
            null
        }
    }

    /** הקלטה אחת לרישום. חוסם – לקרוא מ-thread רקע */
    fun record(): ShortArray? {
        val r = openMic() ?: return null
        try {
            val out = ShortArray(Kws.RATE * CLIP_MS / 1000)
            var at = 0
            while (at < out.size) {
                val n = r.read(out, at, out.size - at)
                if (n <= 0) return null
                at += n
            }
            return out
        } finally {
            r.close()
        }
    }
}

/** המיקרופון שלנו. open – כדי שבדיקה תוכל להזין הקלטה */
internal open class Mic(private val r: AudioRecord?) {
    open fun read(x: ShortArray, at: Int, n: Int): Int = r?.read(x, at, n) ?: -1
    val sessionId: Int? get() = r?.audioSessionId
    /** Android נותן לנו שקט במקום קול (אפליקציה אחרת קיבלה עדיפות, או שהשירות נחשב רקע) */
    open val silenced: Boolean
        get() = Build.VERSION.SDK_INT >= 29 && r?.activeRecordingConfiguration?.isClientSilenced == true
    open fun close() {
        try { r?.stop() } catch (e: Exception) { }
        r?.release()
    }
}

/** "איזון חכם": מתי שווה להחזיק מיקרופון פתוח. לוגיקה טהורה (לבדיקות) */
object WakePolicy {
    const val OPEN_ONLY = 0
    const val BALANCED = 1
    const val ALWAYS = 2

    fun allow(mode: Int, screenOn: Boolean, locked: Boolean, charging: Boolean, driving: Boolean): Boolean = when {
        driving -> true
        mode == OPEN_ONLY -> screenOn && !locked
        mode == ALWAYS -> true
        else -> screenOn || charging
    }
}

/** מודל speech-embedding של Google ב-TensorFlow Lite. לא בטוח לריצה משני threads */
class KwsModel(c: Context) : (FloatArray) -> FloatArray, AutoCloseable {
    private val tf: Interpreter
    private val input = ByteBuffer.allocateDirect(Kws.WINDOW * Kws.MELS * 4).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(Kws.DIM * 4).order(ByteOrder.nativeOrder())

    init {
        val b = c.assets.open("speech_embedding.tflite").use { it.readBytes() }
        val direct = ByteBuffer.allocateDirect(b.size).order(ByteOrder.nativeOrder())
        direct.put(b)
        direct.rewind()
        tf = Interpreter(direct, Interpreter.Options().setNumThreads(1))
    }

    override fun invoke(w: FloatArray): FloatArray {
        input.rewind()
        input.asFloatBuffer().put(w)
        output.rewind()
        tf.run(input, output)
        output.rewind()
        return FloatArray(Kws.DIM).also { output.asFloatBuffer().get(it) }
    }

    override fun close() = tf.close()
}

/** מעביר שמע לזיהוי הדיבור דרך צינור, ב-thread נפרד (כתיבה לצינור מלא חוסמת) */
class AudioPipe {
    private val queue = LinkedBlockingQueue<ShortArray>()
    private val write: ParcelFileDescriptor
    val read: ParcelFileDescriptor
    @Volatile private var closed = false

    init {
        val p = ParcelFileDescriptor.createPipe()
        read = p[0]
        write = p[1]
        Thread {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    while (true) {
                        val x = queue.poll(3, TimeUnit.SECONDS) ?: break
                        if (x.isEmpty()) break
                        val b = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                        b.asShortBuffer().put(x)
                        out.write(b.array())
                    }
                }
            } catch (e: Exception) {
                // הזיהוי סגר את הצינור – סיימנו
            }
        }.start()
    }

    fun put(x: ShortArray) {
        if (!closed && x.isNotEmpty()) queue.put(x)
    }

    /** סוף השמע */
    fun end() {
        if (closed) return
        closed = true
        queue.put(ShortArray(0))
    }

    fun release() {
        end()
        try { read.close() } catch (e: Exception) { }
    }
}

class VoiceWakeService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var alive = false
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var prefs: Prefs
    private lateinit var audio: AudioManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val n = notification()
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(NOTIF_ID, n)
        } catch (e: Exception) {
            DiagLog.error("זיהוי הקול שלי – הפעלה", e)
            // חייבים להיכנס לקדמה לרגע, אחרת קריסה (כמו ב-DriveService)
            if (Build.VERSION.SDK_INT >= 34) {
                try { startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) } catch (e2: Exception) { }
            }
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java)?.cancel(ASK_ID)
        alive = true
        VoiceWake.running = true
        Assistant.get(this).refreshHandsFree() // הלולאה הישנה במצב בית נכבית
        DiagLog.log("🗣️ הקול שלי", "פעיל, אימות: ${prefs.voiceWakeVerify.ifEmpty { "אין" }}")
        startLoop()
        main.postDelayed(watchdog, 30_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.voiceWake = false
            stopSelf()
        }
        // לא STICKY: אנדרואיד היה מרים אותנו מהרקע בלי מיקרופון
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (alive) DiagLog.log("🗣️ הקול שלי", "כובה")
        alive = false
        main.removeCallbacks(watchdog)
        VoiceWake.running = false
        VoiceWake.status = ""
        releaseLock()
        Assistant.get(this).refreshHandsFree()
        super.onDestroy()
    }

    private fun releaseLock() {
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        wakeLock = null
    }

    private fun setStatus(s: String) {
        main.post { if (alive && VoiceWake.status != s) VoiceWake.status = s }
    }

    /** למה לא להקשיב עכשיו, או null */
    private fun pausedBy(own: Mic?): String? {
        val a = Assistant.get(this)
        if (a.busy) return "" // סבב שיחה
        if (a.driveMode && !a.driveByVoice) return "🚗 במצב נהיגה – \"היי עוזי\" הרגיל פעיל"
        if (!a.hasMic()) return "⚠️ אין הרשאת מיקרופון"
        if (audio.mode != AudioManager.MODE_NORMAL) return "📞 בשיחה – מושהה"
        val charging = Power.charging(this)
        val screenOn = getSystemService(PowerManager::class.java)?.isInteractive != false
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        if (!WakePolicy.allow(prefs.voiceWakeMode, screenOn, locked, charging, a.driveMode)) {
            return if (prefs.voiceWakeMode == WakePolicy.OPEN_ONLY) "🔒 מושהה כשהטלפון נעול" else "🌙 מושהה – מסך כבוי בלי טעינה"
        }
        if (prefs.wakeOnlyCharging && !charging) return "🔋 פעיל רק בטעינה"
        if (!charging && Power.level(this) in 0..15) return "🔋 סוללה חלשה – מושהה"
        if (prefs.wakePauseAudio && audio.isMusicActive) return "🎵 מתנגן שמע – מושהה"
        // אפליקציה אחרת מקליטה (הודעה קולית, וידאו) – מפנים לה את המיקרופון. 1999 = HOTWORD של המערכת
        val other = audio.activeRecordingConfigurations.any {
            it.clientAudioSource != 1999 && it.clientAudioSessionId != own?.sessionId
        }
        if (other) return "🎙️ אפליקציה אחרת מקליטה – מושהה"
        return null
    }

    /** כל לולאה מקבלת מספר דור; לולאה ישנה (שנתקעה) יוצאת ברגע שמתחילה חדשה */
    @Volatile private var generation = 0
    /** פעימה מהלולאה – אם נעצרה יותר מדקה, ה-watchdog מתחיל לולאה חדשה */
    @Volatile private var beat = SystemClock.elapsedRealtime()
    private var loopThread: Thread? = null

    private fun current(gen: Int) = alive && gen == generation

    private fun startLoop() {
        val old = loopThread
        val gen = ++generation
        beat = SystemClock.elapsedRealtime()
        loopThread = Thread({
            old?.join(3_000) // שהמיקרופון של הלולאה הקודמת ישתחרר לפני שפותחים שוב
            try {
                loop(gen)
            } catch (t: Throwable) { // כולל OutOfMemory/UnsatisfiedLink – לא מתים בשקט
                DiagLog.log("🗣️ הקול שלי", "הלולאה נפלה: ${t.javaClass.simpleName} ${t.message?.take(80)}")
                VoiceWake.recording = false
                main.post {
                    VoiceWake.last = "⚠️ ההאזנה נעצרה בגלל תקלה – פתח את עוזי כדי להפעיל שוב"
                    if (current(gen)) stopSelf()
                }
            }
        }, "voice-wake-$gen").apply { start() }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (!alive) return
            if (SystemClock.elapsedRealtime() - beat > 60_000) {
                DiagLog.log("🗣️ הקול שלי", "הלולאה לא הגיבה דקה – מתחיל מחדש")
                VoiceWake.recording = false
                startLoop()
            }
            main.postDelayed(this, 30_000)
        }
    }

    private fun loop(gen: Int) {
        val model: KwsModel
        var templates: List<List<FloatArray>>
        try {
            reload = false
            model = KwsModel(this)
            templates = VoiceWake.load(this).mapNotNull { Kws.template(it, model) }
        } catch (e: Throwable) { // כולל UnsatisfiedLinkError
            DiagLog.log("🗣️ הקול שלי", "המנוע לא נטען: ${e.javaClass.simpleName} ${e.message}")
            main.post { VoiceWake.last = "⚠️ המנוע לא נטען בטלפון הזה" }
            stopSelf()
            return
        }
        if (templates.size < 3) {
            main.post { VoiceWake.last = "⚠️ ההקלטות לא טובות – הקלט מחדש" }
            model.close()
            stopSelf()
            return
        }
        model.use {
            var failures = 0
            while (current(gen)) {
                beat = SystemClock.elapsedRealtime()
                if (reload) {
                    reload = false
                    templates = VoiceWake.load(this).mapNotNull { Kws.template(it, model) }
                }
                val why = pausedBy(null)
                if (why != null) {
                    if (why.isNotEmpty()) setStatus(why)
                    SystemClock.sleep(if (why.isEmpty()) 250 else 700)
                    continue
                }
                val mic = VoiceWake.openMic()
                if (mic == null) {
                    failures++
                    if (failures == 3) DiagLog.log("🗣️ הקול שלי", "המיקרופון לא נפתח")
                    SystemClock.sleep((failures * 1000L).coerceAtMost(15_000L))
                    continue
                }
                failures = 0
                VoiceWake.recording = true
                setStatus("👂 מקשיב ל\"היי עוזי\" בקול שלך")
                val t0 = SystemClock.elapsedRealtime()
                try {
                    updateLock()
                    listen(mic, model, templates, gen)
                } catch (e: Exception) {
                    DiagLog.error("הקול שלי", e)
                    SystemClock.sleep(2000)
                } finally {
                    mic.close()
                    VoiceWake.recording = false
                    releaseLock()
                    Power.addListening(this, SystemClock.elapsedRealtime() - t0)
                }
                if (silencedNow) { // המיקרופון כבר שוחרר; מנסים שוב אחרי 10 שניות
                    silencedNow = false
                    var left = 20
                    while (alive && left-- > 0) SystemClock.sleep(500)
                }
            }
        }
    }

    /** המסך יכול לכבות באמצע (בטעינה / "תמיד") – שהמעבד לא יירדם. משתחרר עם המיקרופון */
    private fun updateLock() {
        if (prefs.voiceWakeMode == WakePolicy.OPEN_ONLY && !Assistant.get(this).driveMode) return
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "uzi:voicewake")
            ?.apply { acquire(60 * 60_000L) }
    }

    /** מקשיב עד שצריך לעצור או עד שהתעוררנו. חוזר אחרי שעה לכל היותר (ה-WakeLock מתחדש) */
    private fun listen(mic: Mic, model: KwsModel, templates: List<List<FloatArray>>, gen: Int) {
        val stream = KwsStream(model)
        val block = ShortArray(Kws.BLOCK)
        val ring = ArrayDeque<ShortArray>() // 2 שניות אחרונות, בזיכרון בלבד
        var n = 0
        var cooldown = 0
        var silent = 0
        val until = SystemClock.elapsedRealtime() + 55 * 60_000L
        while (current(gen) && SystemClock.elapsedRealtime() < until) {
            if (!readBlock(mic, block)) return
            beat = SystemClock.elapsedRealtime()
            n++
            if (Assistant.get(this).busy) return
            if (n % 8 == 0) {
                if (pausedBy(mic) != null) return
                silent = if (mic.silenced) silent + 1 else 0
                if (silent >= 4) { // 2.5 שניות
                    onSilenced()
                    return
                }
            }
            ring.addLast(block.copyOf())
            while (ring.size > 25) ring.removeFirst()
            val got = stream.push(block)
            if (cooldown > 0) { cooldown--; continue }
            if (got == null) continue
            val mode = verifyMode()
            val score = Kws.score(templates, stream.recent)
            if (score >= Kws.threshold(prefs.voiceWakeSensitivity, verified = mode.isNotEmpty())) continue
            if (mode.isEmpty()) {
                event("✅ זוהה", score)
                wakeNow()
                return
            }
            val ok = verify(mic, ring, mode)
            if (ok == true) {
                event("✅ זוהה", score)
                waitForTurn()
                return
            }
            if (Assistant.get(this).busy) return
            // האימות לא עבד (למשל בלי רשת): דמיון גבוה מספיק גם לבדו
            if (ok == null && score < Kws.threshold(prefs.voiceWakeSensitivity, verified = false)) {
                event("✅ זוהה בלי אימות", score)
                wakeNow()
                return
            }
            event(if (ok == null) "⚠️ האימות לא זמין" else "🚫 סונן – לא \"היי עוזי\"", score)
            stream.reset()
            ring.clear()
            cooldown = 6
        }
    }

    private fun wakeNow() {
        main.post { if (alive) Assistant.get(this).wake("") }
        waitForTurn()
    }

    /** בלי זה עוזי היה "מקשיב" לשקט. קורה כש-Android מחשיב את השירות כרקע – פתיחה של עוזי מתקנת */
    private fun onSilenced() {
        if (!silencedLogged) DiagLog.log("🗣️ הקול שלי", "Android השתיק את המיקרופון")
        silencedLogged = true
        setStatus("⚠️ Android השתיק את המיקרופון – פתח את עוזי פעם אחת")
        silencedNow = true
    }

    private var silencedLogged = false
    private var silencedNow = false

    private fun verifyMode(): String = if (Build.VERSION.SDK_INT >= 33) prefs.voiceWakeVerify else ""

    private fun readBlock(mic: Mic, block: ShortArray): Boolean {
        var at = 0
        while (at < block.size) {
            val k = mic.read(block, at, block.size - at)
            if (k <= 0) return false
            at += k
        }
        return true
    }

    /** startTurn נשלח ל-main; לא לפתוח שוב את המיקרופון לפני שהוא התחיל */
    private fun waitForTurn() {
        var left = 20
        while (alive && !Assistant.get(this).busy && left-- > 0) SystemClock.sleep(50)
    }

    private fun event(what: String, score: Double) {
        val pct = ((1 - score) * 100).toInt()
        DiagLog.log("🗣️ הקול שלי", "$what (דמיון $pct%)") // בלי טקסט: זה יכול להיות דיבור של אחרים
        main.post { VoiceWake.last = "$what, דמיון $pct%" }
    }

    /** true = עוזי התעורר, false = לא "עוזי", null = האימות לא עבד */
    private fun verify(mic: Mic, ring: ArrayDeque<ShortArray>, mode: String): Boolean? {
        val pipe = AudioPipe()
        ring.forEach { pipe.put(it) }
        val done = CountDownLatch(1)
        val ok = java.util.concurrent.atomic.AtomicReference<Boolean?>(null)
        val onlyName = java.util.concurrent.atomic.AtomicBoolean(false) // נשמע רק "היי עוזי", בלי בקשה
        main.post {
            Assistant.get(this).verifyWake(
                pipe.read, onDevice = mode == MODE_DEVICE,
                onPartial = { onlyName.set(WakeWord.match(it) == "") },
            ) { ok.set(it); done.countDown() }
        }
        try {
            val block = ShortArray(Kws.BLOCK)
            val ear = KwsStream({ FloatArray(Kws.DIM) }, gate = false) // רק למדידת שקט
            ring.forEach { ear.push(it) }
            var n = 0
            var ended = false
            // עד 8 שניות; סוף המשפט: 1.1 שניות שקט, או חצי שנייה אם נאמר רק "היי עוזי"
            while (alive && n < 100 && done.count > 0) {
                if (!readBlock(mic, block)) break
                if (Assistant.get(this).busy) break // לחצו על המיקרופון, או שכבר התעוררנו
                n++
                ear.push(block)
                if (ended) continue
                pipe.put(block.copyOf())
                if (n > 6 && ear.quietBlocks >= (if (onlyName.get()) 6 else 14)) { pipe.end(); ended = true }
            }
            pipe.end()
            done.await(if (Assistant.get(this).busy) 1 else 4, TimeUnit.SECONDS)
        } finally {
            pipe.release()
        }
        return ok.get()
    }

    private fun notification(): Notification {
        channels(this)
        val open = PendingIntent.getActivity(
            this, 20, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 21, Intent(this, VoiceWakeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("עוזי מקשיב ל\"היי עוזי\"")
            .setContentText("ההאזנה בטלפון בלבד")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null as Icon?, "כבה", stop).build())
            .build()
    }

    companion object {
        const val MODE_GOOGLE = "google"
        const val MODE_DEVICE = "device"
        const val ACTION_STOP = "com.nahag.app.STOP_VOICE_WAKE"
        private const val CHANNEL = "voice_wake"
        private const val CHANNEL_ASK = "voice_wake_ask"
        private const val NOTIF_ID = 31
        private const val ASK_ID = 32

        /** אחרי הקלטה מחדש – לטעון את ההקלטות החדשות */
        fun restart(c: Context) {
            reload = true
            VoiceWake.sync(c)
        }

        /** ה-loop טוען מחדש את ההקלטות */
        @Volatile private var reload = false

        private fun channels(c: Context) {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "האזנה ל\"היי עוזי\"", NotificationManager.IMPORTANCE_MIN))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ASK, "הפעלת \"היי עוזי\" אחרי הדלקה", NotificationManager.IMPORTANCE_LOW))
        }

        /** אחרי הדלקת הטלפון אנדרואיד לא מרשה לפתוח מיקרופון לבד – לחיצה אחת על ההתראה */
        fun remindAfterBoot(c: Context) {
            if (!VoiceWake.supported() || !Prefs(c).voiceWake || !VoiceWake.enrolled(c)) return
            if (VoiceWake.running || UziInteractionService.isActive(c)) return // עוזר ראשי – חוזר לבד
            channels(c)
            val pi = PendingIntent.getActivity(
                c, 22, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(c, CHANNEL_ASK)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("לחץ כדי להחזיר את \"היי עוזי\"")
                .setContentText("אחרי הדלקת הטלפון צריך לפתוח את עוזי פעם אחת")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try { c.getSystemService(NotificationManager::class.java)?.notify(ASK_ID, n) } catch (e: SecurityException) { }
        }
    }
}
