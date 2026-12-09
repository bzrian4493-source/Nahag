package com.nahag.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var speaker: Speaker
    private lateinit var speech: SpeechInput
    private lateinit var gemini: GeminiEngine
    private lateinit var claude: ClaudeEngine
    private val engine: ChatEngine get() = if (prefs.provider == Prefs.CLAUDE) claude else gemini

    private var state by mutableStateOf(VoiceState.IDLE)
    private var status by mutableStateOf("")
    private var heard by mutableStateOf("")
    private var answer by mutableStateOf("")
    private var error by mutableStateOf<String?>(null)
    private var showSettings by mutableStateOf(false)

    private lateinit var updater: Updater
    private var update by mutableStateOf<UpdateInfo?>(null)
    private var updateStatus by mutableStateOf("")
    private var updating by mutableStateOf(false)
    private var job: Job? = null

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startTurn() else error = "בלי הרשאת מיקרופון אי אפשר לדבר עם נהג"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this)
        speaker = Speaker(this)
        speech = SpeechInput(this)
        gemini = GeminiEngine(applicationContext, Tools.ALL, { prefs.geminiKey }, { prefs.geminiModel })
        claude = ClaudeEngine(applicationContext, Tools.ALL, { prefs.claudeKey }, { prefs.claudeModel })

        updater = Updater(this)
        if (prefs.aiEnabled && prefs.activeKey.isBlank()) showSettings = true
        checkForUpdate(silent = true)

        setContent {
            NahagTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (showSettings) {
                        BackHandler { showSettings = false }
                        SettingsScreen(
                            prefs = prefs,
                            onTestVoice = { rate ->
                                lifecycleScope.launch { speaker.speak("שלום, אני נהג. ככה אני נשמע.", rate) }
                            },
                            onBack = { showSettings = false },
                            versionName = updater.currentName,
                            updateStatus = updateStatus,
                            updateAvailable = update != null && !updating,
                            onCheckUpdate = { checkForUpdate(silent = false) },
                            onUpdate = ::startUpdate,
                        )
                    } else {
                        MainScreen(
                            state = state,
                            status = status,
                            heard = heard,
                            answer = answer,
                            error = error ?: speaker.problem,
                            onMainButton = ::onMainButton,
                            onNewConversation = ::newConversation,
                            onOpenSettings = { stopAll(); showSettings = true },
                            modeLabel = when {
                                !prefs.aiEnabled -> "📴 פקודות מובנות בלבד"
                                prefs.activeKey.isBlank() -> "📴 פקודות מובנות (אין מפתח AI)"
                                else -> "🧠 פקודות + בינה מלאכותית"
                            },
                            updateBanner = when {
                                updating -> updateStatus
                                update != null -> "🔄 יש גרסה חדשה (${update!!.versionName}) – לחץ לעדכון"
                                else -> null
                            },
                            onUpdate = ::startUpdate,
                        )
                    }
                }
            }
        }
    }

    private fun onMainButton() {
        when (state) {
            VoiceState.IDLE -> {
                val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) startTurn() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
            VoiceState.LISTENING -> speech.stopListening()
            VoiceState.THINKING, VoiceState.SPEAKING -> stopAll()
        }
    }

    private fun startTurn() {
        job?.cancel()
        job = lifecycleScope.launch {
            error = null
            try {
                state = VoiceState.LISTENING
                heard = ""
                val text = speech.listen(preferOffline = !isOnline()) { heard = it }
                if (text.isNullOrBlank()) {
                    error = "לא שמעתי. לחץ ונסה שוב."
                    return@launch
                }
                heard = text
                answer = ""
                state = VoiceState.THINKING
                status = "חושב…"
                val reply = respond(text) ?: return@launch
                answer = reply
                state = VoiceState.SPEAKING
                speaker.speak(reply, prefs.speechRate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = friendlyError(e)
                error = msg
                state = VoiceState.SPEAKING
                speaker.speak(msg, prefs.speechRate)
            } finally {
                state = VoiceState.IDLE
                status = ""
            }
        }
    }

    /**
     * קודם פקודות מובנות (בלי אינטרנט). רק אם לא זוהתה פקודה – בינה מלאכותית, אם מופעלת ויש אינטרנט.
     * null = אין מה להגיד (למשל "עצור").
     */
    private suspend fun respond(text: String): String? {
        val confirm: suspend (String) -> Boolean = { prompt -> confirmByVoice(prompt) }
        LocalCommands.handle(text, this, confirm)?.let { r ->
            when (r.action) {
                LocalCommands.Action.STOP -> return null
                LocalCommands.Action.NEW_CONVERSATION -> { gemini.reset(); claude.reset() }
                LocalCommands.Action.NONE -> {}
            }
            return r.reply
        }
        return when {
            !prefs.aiEnabled -> LocalCommands.NOT_UNDERSTOOD
            prefs.activeKey.isBlank() -> "בשביל שאלות חופשיות צריך מפתח בינה מלאכותית בהגדרות. " + LocalCommands.HELP
            !isOnline() -> "אין אינטרנט, אז רק פקודות מובנות. " + LocalCommands.HELP
            else -> engine.ask(userText = text, confirm = confirm, onStatus = { status = it })
        }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** שואל בקול "כן או לא?" ומקשיב. ברירת המחדל היא לא – שום דבר לא יוצא בלי "כן" ברור. */
    private suspend fun confirmByVoice(prompt: String): Boolean = withContext(Dispatchers.Main) {
        state = VoiceState.SPEAKING
        speaker.speak("$prompt. כן או לא?", prefs.speechRate)
        state = VoiceState.LISTENING
        heard = ""
        val reply = try {
            speech.listen(preferOffline = !isOnline()) { heard = it }
        } catch (e: SpeechException) {
            null
        }
        state = VoiceState.THINKING
        val yes = reply != null && isYes(reply)
        if (!yes) speaker.speak("בוטל", prefs.speechRate)
        yes
    }

    private fun checkForUpdate(silent: Boolean) {
        lifecycleScope.launch {
            if (!silent) updateStatus = "בודק…"
            try {
                update = updater.check()
                updateStatus = update?.let { "יש גרסה חדשה: ${it.versionName}" } ?: "יש לך את הגרסה האחרונה"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!silent) updateStatus = "לא הצלחתי לבדוק עדכון. בדוק אינטרנט"
            }
        }
    }

    private fun startUpdate() {
        val info = update ?: return
        if (updating) return
        if (!updater.canInstall()) {
            updateStatus = "צריך לאשר פעם אחת: הפעל 'אפשר ממקור זה', חזור ולחץ שוב על עדכון"
            updater.openInstallPermissionSettings()
            return
        }
        stopAll()
        updating = true
        lifecycleScope.launch {
            try {
                updateStatus = "מוריד עדכון…"
                val apk = updater.download(info) { pct ->
                    updateStatus = if (pct >= 0) "מוריד עדכון… $pct%" else "מוריד עדכון…"
                }
                updateStatus = "פותח התקנה – לחץ 'עדכן'"
                updater.install(apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateStatus = "העדכון נכשל: ${e.message}"
            } finally {
                updating = false
            }
        }
    }

    private fun stopAll() {
        job?.cancel()
        job = null
        speaker.stop()
        state = VoiceState.IDLE
        status = ""
    }

    private fun newConversation() {
        stopAll()
        gemini.reset()
        claude.reset()
        heard = ""
        answer = ""
        error = null
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is SpeechException, is ClaudeApiException, is GeminiApiException -> e.message ?: "שגיאה"
        is SocketTimeoutException -> "החיבור איטי מדי. נסה שוב"
        is IOException -> "אין חיבור לאינטרנט"
        else -> "משהו השתבש: ${e.message ?: e.javaClass.simpleName}"
    }

    override fun onDestroy() {
        job?.cancel()
        speaker.shutdown()
        super.onDestroy()
    }

    companion object {
        private val NO_WORDS = listOf("לא", "בטל", "עזוב", "אל ")
        private val YES_WORDS = listOf("כן", "אישור", "מאשר", "בטח", "יאללה", "תשלח", "שלח", "תתקשר", "חייג", "בסדר", "אוקיי", "ok")

        fun isYes(text: String): Boolean {
            val t = " ${text.trim().lowercase()} "
            if (NO_WORDS.any { t.contains(" $it") }) return false
            return YES_WORDS.any { t.contains(it) }
        }
    }
}
