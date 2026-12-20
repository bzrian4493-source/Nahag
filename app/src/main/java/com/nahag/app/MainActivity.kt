package com.nahag.app

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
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
import kotlinx.coroutines.launch

/** המסך. כל הלוגיקה הקולית ב-Assistant (משותף גם למצב נהיגה ברקע). */
class MainActivity : ComponentActivity() {

    private lateinit var assistant: Assistant
    private val prefs: Prefs get() = assistant.prefs

    private var showSettings by mutableStateOf(false)
    private var showLists by mutableStateOf<ListKind?>(null)
    private var showTasks by mutableStateOf(false)
    private var showDay by mutableStateOf(false)
    private var locationGranted by mutableStateOf(false)
    private var overlayGranted by mutableStateOf(false)
    private var giant by mutableStateOf(false)
    private var hasAccess by mutableStateOf(false)
    private var calendarGranted by mutableStateOf(false)

    private val dashActions by lazy {
        DashActions(
            onMainButton = ::onMainButton,
            onNewConversation = { assistant.newConversation() },
            onOpenSettings = { assistant.stopAll(); showSettings = true },
            onToggleDrive = ::toggleDrive,
            onUpdate = ::startUpdate,
            onNavHome = { navToSaved(prefs.homeAddress, "הבית") },
            onNavWork = { navToSaved(prefs.workAddress, "העבודה") },
            onOpenNav = ::openNavApp,
            onReadMessage = { assistant.readMessage(it) },
            onReplyMessage = { m -> withPermissions { assistant.replyByVoice(m) } },
            onOpenChat = { Hub.openChat(this, it) },
            onMedia = ::media,
            onGrantAccess = { Hub.openAccessSettings(this) },
            onAppInfo = ::showRestrictedHelp,
            onDismissVoice = { assistant.stopAll(); assistant.error = null },
            onAsk = { text ->
                if (assistant.state != VoiceState.IDLE) assistant.stopAll()
                assistant.startTurn(firstText = text)
            },
            onConnectCalendar = ::connectCalendar,
            onOpenLists = { showLists = it },
            onOpenTasks = { showTasks = true },
            onOpenDay = {
                if (!Agenda.canWriteCalendar(this)) connectCalendar()
                showDay = true
            },
            onOpenBranch = { Branch.openApp(this) },
            onMorning = ::morning,
            onMessageFavorite = { f -> withPermissions { assistant.messageByVoice(f) } },
        )
    }

    private lateinit var updater: Updater
    private var update by mutableStateOf<UpdateInfo?>(null)
    private var updateStatus by mutableStateOf("")
    private var updating by mutableStateOf(false)

    private var afterPermission: (() -> Unit)? = null
    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val action = afterPermission
            afterPermission = null
            action?.invoke()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        assistant = Assistant.get(this)
        giant = prefs.giantButton
        Music.autoSelect(this)
        HebrewSpeech.autoDownloadOnce(this)

        updater = Updater(this)
        if (prefs.aiEnabled && prefs.activeKey.isBlank()) showSettings = true
        checkForUpdate(silent = true)
        if (!DiagLog.safeMode(this)) Glasses.start(this)

        setContent {
            NahagTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (showSettings && LockGuard.locked(this@MainActivity)) {
                        // הגדרות (מפתחות, מועדפים, יומן) לא נפתחות מעל מסך נעילה
                        BackHandler { closeSettings() }
                        LockedNotice(onBack = ::closeSettings)
                    } else if (showSettings) {
                        BackHandler { closeSettings() }
                        SettingsScreen(
                            prefs = prefs,
                            onTestVoice = { rate ->
                                lifecycleScope.launch { assistant.speaker.speak("שלום, אני עוזי. ככה אני נשמע.", rate) }
                            },
                            onBack = ::closeSettings,
                            versionName = updater.currentName,
                            updateStatus = updateStatus,
                            updateAvailable = update != null && !updating,
                            onCheckUpdate = { checkForUpdate(silent = false) },
                            onUpdate = ::startUpdate,
                            onLoadCarDevices = ::loadCarDevices,
                            overlayGranted = overlayGranted,
                            onRequestOverlay = ::requestOverlay,
                            onHandsFreeChanged = { giant = prefs.giantButton; assistant.refreshHandsFree() },
                            locationGranted = locationGranted,
                            onRequestLocation = { requestLocation() },
                        )
                    } else if (showDay) {
                        BackHandler { showDay = false }
                        DayPlanScreen(onBack = { showDay = false })
                    } else if (showTasks) {
                        BackHandler { showTasks = false }
                        TasksScreen(onBack = { showTasks = false })
                    } else if (showLists != null) {
                        BackHandler { showLists = null }
                        ListsScreen(initial = showLists!!, onBack = { showLists = null })
                    } else {
                        if (assistant.driveMode) {
                            MainScreen(
                                state = assistant.state,
                                status = assistant.status,
                                heard = assistant.heard,
                                answer = assistant.answer,
                                error = assistant.error ?: assistant.speaker.problem,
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
                                driveMode = assistant.driveMode,
                                wakeWordOn = prefs.wakeWord,
                                wakeStatus = assistant.wakeStatus,
                                giant = giant,
                                hasAccess = hasAccess || Live.connected,
                                a = dashActions,
                            )
                        } else {
                            DailyScreen(
                                state = assistant.state,
                                status = assistant.status,
                                heard = assistant.heard,
                                answer = assistant.answer,
                                error = assistant.error ?: assistant.speaker.problem,
                                history = assistant.history,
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
                                hasAccess = hasAccess || Live.connected,
                                hasCalendar = calendarGranted,
                                a = dashActions,
                            )
                        }
                    }
                }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onPause() {
        NavOverlay.appVisible = false
        Assistant.get(this).setScreenVisible(false)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        NavOverlay.appVisible = true
        Assistant.get(this).setScreenVisible(true)
        VoiceWake.sync(this) // "זיהוי הקול שלי": מותר להתחיל רק כשעוזי על המסך
        overlayGranted = Settings.canDrawOverlays(this)
        hasAccess = Hub.hasAccess(this)
        calendarGranted = Agenda.hasCalendar(this)
        MicWidget.refresh(this, force = true)
        locationGranted = Morning.hasLocation(this)
        val app = applicationContext
        Thread { try { LeaveAlert.plan(app) } catch (e: Exception) { } }.start()
        Thread { try { Reminders.rescheduleAll(app) } catch (e: Exception) { } }.start()
        Thread { try { if (Muse.hasOpen(app)) { Muse.flush(app); Muse.schedule(app) } } catch (e: Exception) { } }.start()
    }

    private fun connectCalendar() {
        afterPermission = { calendarGranted = Agenda.hasCalendar(this) }
        permissions.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }

    /** הפעלה בלי מגע: התחברות לרכב, או כפתור הקול בהגה */
    private fun handleIntent(intent: Intent?) {
        // פעולות פנימיות רק עם הטוקן שלנו (MainActivity מיוצא – כל אפליקציה יכולה לשלוח לו). קיצורי דרך: רק כשהטלפון פתוח
        val trusted = IntentToken.valid(this, intent)
        val unlocked = !LockGuard.locked(this)
        val internal = intent?.action in setOf(Morning.ACTION_MORNING, ACTION_AUTO_DRIVE, MicWidget.ACTION_ASK, MicWidget.ACTION_OPEN, ACTION_TILE_DRIVE)
        // הפעלת מיקרופון בלי טוקן (קיצור דרך, כפתור קול של אוזניות/הגה, או אפליקציה אחרת): רק כשהטלפון פתוח, או במצב נהיגה
        val listen = intent?.action in setOf(MicWidget.ACTION_LISTEN, Intent.ACTION_VOICE_COMMAND, RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE)
        if (!trusted && listen && !ListenGate.allowed(unlocked, assistant.driveMode)) {
            DiagLog.log("🛡️ אבטחה", "התעלמתי מהפעלת מיקרופון כשהטלפון נעול: ${intent?.action?.substringAfterLast('.')}")
            return
        }
        if (internal && !trusted && !(intent?.action == ACTION_TILE_DRIVE && unlocked)) {
            DiagLog.log("🛡️ אבטחה", "התעלמתי מבקשה חיצונית: ${intent?.action?.substringAfterLast('.')}")
            return
        }
        when (intent?.action) {
            Morning.ACTION_MORNING -> {
                showSettings = false
                showLists = null
                showTasks = false
                showDay = false
                assistant.morningBriefing()
            }
            ACTION_AUTO_DRIVE -> {
                showOverLockScreen()
                showLists = null
                showTasks = false
                showDay = false
                startDrive(greet = true)
            }
            ACTION_TILE_DRIVE -> {
                showSettings = false
                showLists = null
                showTasks = false
                showDay = false
                if (!assistant.driveMode) startDrive(greet = false)
            }
            MicWidget.ACTION_OPEN -> {
                // לחיצה על שורה בווידג'ט – פותחת את החלק המתאים בעוזי
                showSettings = false
                showLists = null
                val section = intent.getStringExtra(MicWidget.EXTRA_SECTION)
                showDay = section == "day"
                showTasks = section == "tasks"
            }
            MicWidget.ACTION_ASK -> {
                showSettings = false
                showLists = null
                showTasks = false
                showDay = false
                val text = intent.getStringExtra(MicWidget.EXTRA_TEXT).orEmpty()
                if (text.isNotBlank()) assistant.startTurn(firstText = text)
            }
            MicWidget.ACTION_LISTEN, Intent.ACTION_VOICE_COMMAND, RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE -> {
                // ווידג'ט עם טוקן, או כפתור קול של המערכת. במסך נעול עונים רק על דברים לא פרטיים (LockGuard)
                if (trusted || assistant.driveMode) showOverLockScreen()
                showSettings = false
                showLists = null
                showTasks = false
                showDay = false
                withPermissions { if (assistant.hasMic()) assistant.startTurn(beep = true) }
            }
        }
    }

    /** מעל מסך הנעילה רק בזמן שצריך: בנהיגה, או בסבב שנפתח מכפתור. ביציאה – חוזר להיות רגיל */
    private fun leaveLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false)
            setTurnScreenOn(false)
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    override fun onStop() {
        if (!assistant.driveMode) leaveLockScreen()
        super.onStop()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun onMainButton() {
        if (assistant.state == VoiceState.IDLE && !assistant.hasMic()) {
            withPermissions {
                if (assistant.hasMic()) {
                    assistant.startTurn()
                } else {
                    assistant.error = "בלי הרשאת מיקרופון אי אפשר לדבר עם עוזי"
                }
            }
            return
        }
        assistant.onMainButton()
    }

    private fun navToSaved(address: String, name: String) {
        if (address.isBlank()) {
            assistant.error = "עוד לא שמרת את כתובת $name. הגדרות ← ניווט"
            showSettings = true
            return
        }
        assistant.navigateTo(address)
    }

    private fun openNavApp() {
        val pkg = Live.nav?.pkg ?: NavigationManager.lastProvider(this).pkg
        openApp(pkg, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=")))
    }

    private fun media(action: Music.Action) {
        if (Hub.media(action)) return
        lifecycleScope.launch {
            try {
                Music.run(this@MainActivity, action)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                assistant.error = "לא הצלחתי לשלוט במוזיקה"
            }
        }
    }

    private fun showRestrictedHelp() {
        assistant.error = "אם 'עוזי' אפור ולא נותן לאשר: פרטי האפליקציה ← ⋮ למעלה ← 'אפשר הגדרות מוגבלות', " +
            "ואז שוב 'אשר גישה'."
        Hub.openAppInfo(this)
    }

    private fun openApp(pkg: String?, fallback: Intent) {
        val launch = pkg?.let { packageManager.getLaunchIntentForPackage(it) } ?: fallback
        try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: android.content.ActivityNotFoundException) {
            assistant.error = "לא נמצאה אפליקציה מתאימה"
        }
    }

    private fun toggleDrive() {
        if (assistant.driveMode) DriveService.stop(this) else startDrive(greet = false)
    }

    private fun startDrive(greet: Boolean) {
        withPermissions { doStartDrive(greet) }
    }

    private fun doStartDrive(greet: Boolean) {
        if (!assistant.hasMic()) {
            assistant.error = "מצב נהיגה צריך הרשאת מיקרופון"
            return
        }
        if (!DriveService.start(this)) {
            assistant.error = "לא הצלחתי להפעיל מצב נהיגה"
            return
        }
        if (greet) {
            if (Morning.shouldAutoBrief(this)) {
                assistant.morningBriefing(thenMusic = prefs.musicAutoplay)
            } else {
                assistant.say(Persona.driveReady(this))
                if (prefs.musicAutoplay) assistant.autoPlayMusic()
            }
        }
    }

    /** מבקש מיקרופון (+ התראות באנדרואיד 13+) ואז מריץ את הפעולה */
    private fun withPermissions(action: () -> Unit) {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filter { !granted(it) }
        if (missing.isEmpty()) {
            action()
        } else {
            afterPermission = action
            permissions.launch(missing.toTypedArray())
        }
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    /** רשימת מכשירי הבלוטוס המזווגים: (כתובת, שם) */
    private fun loadCarDevices(onResult: (List<Pair<String, String>>) -> Unit) {
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            afterPermission = {
                if (granted(Manifest.permission.BLUETOOTH_CONNECT)) loadCarDevices(onResult) else onResult(emptyList())
            }
            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        val list = try {
            adapter?.bondedDevices.orEmpty().map { d -> d.address to (d.name ?: d.address) }
        } catch (e: SecurityException) {
            emptyList()
        }
        onResult(list.sortedBy { it.second })
    }

    private fun requestOverlay() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    /** סיכום בוקר. בפעם הראשונה מבקש מיקום (למזג אוויר ונסיעה) */
    private fun morning() {
        // אחרי 17:00 – סיכום ערב (מה מחר)
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 17) {
            assistant.eveningBriefing()
            return
        }
        if (!Morning.hasLocation(this) && !prefs.getBool("asked_location")) {
            prefs.setBool("asked_location", true)
            requestLocation { assistant.morningBriefing() }
        } else {
            assistant.morningBriefing()
        }
    }

    private fun requestLocation(then: () -> Unit = {}) {
        afterPermission = { locationGranted = Morning.hasLocation(this); then() }
        permissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    private fun closeSettings() {
        showSettings = false
        giant = prefs.giantButton
        assistant.refreshHandsFree()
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
        assistant.stopAll()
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

    override fun onDestroy() {
        // במצב נהיגה עוזי ממשיך לעבוד ברקע
        if (!assistant.driveMode && !isChangingConfigurations && !AssistActivity.visible) assistant.stopAll()
        Glasses.stop(this)
        super.onDestroy()
    }

    companion object {
        const val ACTION_TILE_DRIVE = "com.nahag.app.TILE_DRIVE"
        const val ACTION_AUTO_DRIVE = "com.nahag.app.AUTO_DRIVE"
    }
}

@androidx.compose.runtime.Composable
private fun LockedNotice(onBack: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.material3.Text("🔒 הטלפון נעול. פתח אותו כדי לשנות הגדרות.", color = androidx.compose.ui.graphics.Color.White, fontSize = 20.sp)
        androidx.compose.material3.Button(onClick = onBack) { androidx.compose.material3.Text("חזרה") }
    }
}
