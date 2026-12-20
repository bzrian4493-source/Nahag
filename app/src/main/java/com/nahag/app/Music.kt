package com.nahag.app

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.json.JSONArray
import org.json.JSONObject

/**
 * שליטה באפליקציית המוזיקה שנבחרה בהגדרות (Spotify, YouTube Music וכו'), בלי חיבור לחשבון ובלי תשלום:
 * כפתורי מדיה ישירות לאפליקציה, "נגן <שיר/אמן>" דרך MEDIA_PLAY_FROM_SEARCH, ווליום דרך AudioManager.
 */
object Music {

    enum class Action { PLAY, PAUSE, NEXT, PREVIOUS, LOUDER, QUIETER }

    const val YMUSIC_V4 = "io.ymusic.android"
    const val YMUSIC_OLD = "com.kapp.youtube.final"

    /** אפליקציות מוזיקה מוכרות – תמיד ברשימה אם מותקנות. YMusic ראשונה (המועדפת על המשתמש). */
    val KNOWN = listOf(
        YMUSIC_V4, // YMusic V4 – מקבל "נגן X" ומנגן ישר, בלי מסך
        YMUSIC_OLD, // YMusic הישן
        "com.google.android.apps.youtube.music", // YouTube Music
        "com.spotify.music",
        "com.google.android.youtube", // YouTube / Premium
        "app.revanced.android.youtube",
        "app.revanced.android.apps.youtube.music",
        "com.apple.android.music",
        "deezer.android.app",
        "com.soundcloud.android",
        "com.sec.android.app.music", // Samsung Music
        "com.amazon.mp3",
        "com.aspiro.tidal",
    )

    /** אפליקציות מוזיקה מותקנות: (חבילה, שם). המוכרות קודם. */
    fun musicApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val pkgs = mutableSetOf<String>()
        KNOWN.filter { isInstalled(context, it) }.forEach { pkgs += it }
        pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
            .forEach { pkgs += it.serviceInfo.packageName }
        pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
            .forEach { pkgs += it.activityInfo.packageName }
        // כל אפליקציה שמקבלת כפתורי מדיה (נגנים כמו YMusic)
        pm.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)
            .forEach { pkgs += it.activityInfo.packageName }
        pkgs -= context.packageName
        return pkgs.filter { pm.getLaunchIntentForPackage(it) != null }
            .map { it to label(context, it) }
            .sortedWith(compareBy<Pair<String, String>>({ KNOWN.indexOf(it.first).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it.second }))
    }

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * אם עוד לא נבחרה אפליקציה – בוחר לבד את הראשונה המוכרת שמותקנת (YMusic V4 אם יש).
     * מי שבחר ב-YMusic הישן או באפליקציה שכבר לא מותקנת – עובר ל-YMusic V4 כשהוא מותקן.
     */
    fun autoSelect(context: Context) {
        val prefs = Prefs(context)
        val cur = prefs.musicApp
        if (cur.isNotBlank() && isInstalled(context, YMUSIC_V4) && (cur == YMUSIC_OLD || !isInstalled(context, cur))) {
            prefs.musicApp = YMUSIC_V4
            return
        }
        if (cur.isNotBlank()) return
        KNOWN.firstOrNull { isInstalled(context, it) }?.let { prefs.musicApp = it }
    }

    /** כל האפליקציות שאפשר לפתוח – אם האפליקציה שלך לא ברשימה הקצרה */
    fun allApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { it to label(context, it) }
            .sortedBy { it.second }
    }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    suspend fun run(context: Context, action: Action): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pkg = Prefs(context).musicApp
        return when (action) {
            Action.LOUDER -> volume(audio, AudioManager.ADJUST_RAISE, "הגברתי")
            Action.QUIETER -> volume(audio, AudioManager.ADJUST_LOWER, "הנמכתי")
            Action.PLAY -> play(context, audio, pkg)
            Action.PAUSE -> key(context, audio, pkg, KeyEvent.KEYCODE_MEDIA_PAUSE, "עצרתי את המוזיקה")
            Action.NEXT -> key(context, audio, pkg, KeyEvent.KEYCODE_MEDIA_NEXT, "שיר הבא")
            Action.PREVIOUS -> key(context, audio, pkg, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "שיר קודם")
        }
    }

    private fun volume(audio: AudioManager, dir: Int, done: String): String {
        repeat(2) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0) }
        return done
    }

    private suspend fun play(context: Context, audio: AudioManager, pkg: String): String {
        if (pkg.isBlank()) return NO_APP
        delay(300) // זיהוי הדיבור לפעמים עוצר את המוזיקה לרגע
        if (audio.isMusicActive) return "המוזיקה כבר מתנגנת"
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "${label(context, pkg)} לא מותקנת"
        // 1. ברקע: חיבור ל-MediaBrowserService של האפליקציה → play(), בלי לפתוח מסך (Issue #2)
        if (background(context)) {
            val c = controller(context, pkg)
            if (c != null) {
                DiagLog.log("🎵 מוזיקה", "ניגון ברקע: ${label(context, pkg)}")
                c.transportControls.play()
                if (started(audio, c, 4000)) return "מנגן"
            }
            sendKey(context, pkg, KeyEvent.KEYCODE_MEDIA_PLAY)
            if (started(audio, null, 2000)) return "מנגן"
        } else sendKey(context, pkg, KeyEvent.KEYCODE_MEDIA_PLAY)
        // 2. גיבוי: פותחים את האפליקציה ושולחים שוב, ברקע
        val app = context.applicationContext
        val bg = background(context)
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.Main) {
            if (!bg) {
                delay(1500)
                if (audio.isMusicActive) return@launch
            }
            if (!openApp(app, launch)) return@launch
            delay(2500)
            if (!audio.isMusicActive) sendKey(app, pkg, KeyEvent.KEYCODE_MEDIA_PLAY)
            backToUzi(app, audio)
        }
        return if (bg) "לא הצלחתי ברקע, פתחתי את ${label(context, pkg)}" else "מנגן"
    }

    /** "נגן בלי לפתוח" (ברירת מחדל כן) / "פתח אפליקציה" – בהגדרות מוזיקה */
    fun background(context: Context) = context.getSharedPreferences("nahag", Context.MODE_PRIVATE).getBoolean("music_bg", true)
    fun setBackground(context: Context, on: Boolean) =
        context.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit().putBoolean("music_bg", on).apply()

    private var browser: MediaBrowser? = null
    private var browserPkg = ""

    /** MediaController של האפליקציה דרך ה-MediaBrowserService שלה (YMusic V4 / YouTube Music / Spotify). null = אין/נכשל */
    private suspend fun controller(context: Context, pkg: String): MediaController? = withContext(Dispatchers.Main) {
        val app = context.applicationContext
        browser?.let { b ->
            if (browserPkg == pkg && b.isConnected) return@withContext try { MediaController(app, b.sessionToken) } catch (e: Exception) { null }
            try { b.disconnect() } catch (e: Exception) { }
            browser = null
        }
        val svc = try {
            app.packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0)
                .firstOrNull()?.serviceInfo
        } catch (e: Exception) { null } ?: return@withContext null
        withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<MediaController?> { cont ->
                lateinit var b: MediaBrowser
                b = MediaBrowser(app, ComponentName(svc.packageName, svc.name), object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        val mc = try { MediaController(app, b.sessionToken) } catch (e: Exception) { null }
                        if (mc != null) { browser = b; browserPkg = pkg }
                        if (cont.isActive) cont.resume(mc)
                    }
                    override fun onConnectionFailed() { if (cont.isActive) cont.resume(null) }
                }, null)
                cont.invokeOnCancellation { try { b.disconnect() } catch (e: Exception) { } }
                try { b.connect() } catch (e: Exception) { if (cont.isActive) cont.resume(null) }
            }
        }.also { if (it == null) DiagLog.log("🎵 מוזיקה", "אין חיבור רקע ל-${label(app, pkg)}") }
    }

    /** מחכה שהניגון יתחיל (מצב ה-session או מוזיקה פעילה) */
    private suspend fun started(audio: AudioManager, c: MediaController?, ms: Long = 6000): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            if (audio.isMusicActive) return true
            val st = try { c?.playbackState?.state } catch (e: Exception) { null }
            if (st == PlaybackState.STATE_PLAYING) return true
            delay(250)
        }
        return false
    }

    private fun openApp(app: Context, i: Intent): Boolean = try {
        app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }

    /** בנהיגה עוזי חוזר לחזית אחרי שהמוזיקה התחילה (כשנאלצנו לפתוח את האפליקציה) */
    private suspend fun backToUzi(app: Context, audio: AudioManager) {
        if (!Assistant.get(app).driveMode) return
        for (i in 0 until 16) { if (audio.isMusicActive) break; delay(250) }
        try {
            app.startActivity(Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } catch (e: Exception) { }
    }

    /**
     * "נגן עומר אדם" – חיפוש והשמעה. קודם באפליקציה שנבחרה; אם היא לא תומכת בחיפוש בקול (כמו YMusic הישן; V4 תומך) –
     * באפליקציה מותקנת אחרת שתומכת (YouTube Music / YouTube / Spotify), ואם אין – פותח חיפוש באפליקציה שנבחרה.
     */
    suspend fun playSearch(context: Context, query: String): String {
        val pkg = Prefs(context).musicApp
        val pm = context.packageManager
        // 1. ברקע: playFromSearch דרך ה-session של האפליקציה, עוזי נשאר בחזית (Issue #2)
        if (pkg.isNotBlank() && background(context)) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            controller(context, pkg)?.let { c ->
                val ok = try {
                    c.transportControls.playFromSearch(query, Bundle()); true
                } catch (e: Exception) { false }
                if (ok && started(audio, c, 8000)) {
                    DiagLog.log("🎵 מוזיקה", "חיפוש ברקע הצליח: ${label(context, pkg)}")
                    return "מנגן $query"
                }
                DiagLog.log("🎵 מוזיקה", "חיפוש ברקע לא התחיל – פותח את האפליקציה")
            }
        }
        val opened = background(context) && pkg.isNotBlank()

        fun playIntent(p: String?) = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { if (p != null) setPackage(p) }

        fun supports(i: Intent) = pm.queryIntentActivities(i, 0).isNotEmpty()

        fun start(i: Intent): Boolean = try {
            context.startActivity(i)
            true
        } catch (e: Exception) {
            false
        }

        if (pkg.isNotBlank() && supports(playIntent(pkg)) && start(playIntent(pkg))) {
            val app = context.applicationContext
            kotlinx.coroutines.GlobalScope.launch(Dispatchers.Main) {
                backToUzi(app, app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            }
            return if (opened) "לא הצלחתי ברקע, פתחתי את ${label(context, pkg)} ומנגן $query" else "מחפש ומנגן $query"
        }

        val other = KNOWN.firstOrNull { it != pkg && isInstalled(context, it) && supports(playIntent(it)) }
        if (other != null && start(playIntent(other))) {
            return if (pkg.isBlank()) "מחפש ומנגן $query ב${label(context, other)}"
            else "ב${label(context, pkg)} אין חיפוש בקול, אז מנגן $query ב${label(context, other)}"
        }

        if (pkg.isNotBlank()) {
            val search = Intent(Intent.ACTION_SEARCH)
                .putExtra(SearchManager.QUERY, query)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (supports(search) && start(search)) return "פתחתי חיפוש של $query ב${label(context, pkg)}"
            return "${label(context, pkg)} לא תומכת בחיפוש בקול. אפשר לומר תפעיל מוזיקה"
        }
        if (start(playIntent(null))) return "מחפש ומנגן $query"
        return NO_APP
    }

    private suspend fun key(context: Context, audio: AudioManager, pkg: String, code: Int, done: String): String {
        delay(300) // מחכים שהמוזיקה תחזור אחרי ההקשבה
        when {
            // מוזיקה מתנגנת – הכפתור יגיע לאפליקציה שמנגנת עכשיו
            audio.isMusicActive -> {
                val t = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
            }
            pkg.isNotBlank() -> sendKey(context, pkg, code)
            else -> return NO_APP
        }
        return done
    }

    /** כפתור מדיה ישירות לאפליקציה (גם כשהיא לא מנגנת כרגע) */
    private fun sendKey(context: Context, pkg: String, code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            try {
                context.sendBroadcast(
                    Intent(Intent.ACTION_MEDIA_BUTTON)
                        .setPackage(pkg)
                        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, code))
                )
            } catch (e: Exception) {
                // לא נורא
            }
        }
    }

    private const val NO_APP = "עוד לא בחרת אפליקציית מוזיקה. בחר בהגדרות, בחלק מוזיקה"
}

/** אותה שליטה במוזיקה – גם לבינה המלאכותית */
object MusicTool : AssistantTool {
    override val name = "music"
    override val description =
        "שליטה במוזיקה באפליקציית המוזיקה של המשתמש: play (הפעלה), pause (עצירה), next (שיר הבא), " +
            "previous (שיר קודם), louder (הגברה), quieter (הנמכה), או search עם query כדי לנגן שיר/אמן/פלייליסט."
    override val inputSchema: JSONObject = JSONObject()
        .put("type", "object")
        .put(
            "properties", JSONObject()
                .put(
                    "action", JSONObject().put("type", "string")
                        .put("enum", JSONArray(listOf("play", "pause", "next", "previous", "louder", "quieter", "search")))
                )
                .put("query", JSONObject().put("type", "string").put("description", "מה לנגן, רק עם search"))
        )
        .put("required", JSONArray().put("action"))

    override fun statusText(input: JSONObject) = "מוזיקה…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val query = input.optString("query").trim()
        return when (input.optString("action")) {
            "search" -> if (query.isNotEmpty()) Music.playSearch(context, query) else Music.run(context, Music.Action.PLAY)
            "pause" -> Music.run(context, Music.Action.PAUSE)
            "next" -> Music.run(context, Music.Action.NEXT)
            "previous" -> Music.run(context, Music.Action.PREVIOUS)
            "louder" -> Music.run(context, Music.Action.LOUDER)
            "quieter" -> Music.run(context, Music.Action.QUIETER)
            else -> Music.run(context, Music.Action.PLAY)
        }
    }
}
