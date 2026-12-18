package com.nahag.app

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

/**
 * תוכן הודעה כפי שהוא מוקרא. בנהיגה קוד אימות (בנק, וואטסאפ, SMS) לא נאמר בקול – נוסעים שומעים.
 * רק ניסוח ברור של קוד אימות: "הקוד לשער 4521" מחבר כן מוקרא, כי בדרך צריך אותו.
 */
object SpokenMessage {
    private val CODE_WORDS = Regex(
        "קוד ה?(?:אימות|זיהוי|הזדהות|אישור|כניסה (?:שלך|חד)|sms)|ה?קוד שלך|חד[- ]?פעמית?|" +
            "verification|security code|login code|one[- ]?time|\\botp\\b|passcode|\\b2fa\\b|authentication|code is|your .{0,30}code",
        RegexOption.IGNORE_CASE,
    )
    private val NUMBER = Regex("(?<![\\d.,])\\d{4,8}(?!\\d|[.,]\\d)|(?<!\\d)\\d{3}[- ]\\d{3}(?!\\d)")
    private val LINK = Regex("(?:https?://|www\\.)\\S+", RegexOption.IGNORE_CASE)

    fun isCode(text: String): Boolean = CODE_WORDS.containsMatchIn(text) && NUMBER.containsMatchIn(text)

    /** "דני כתב: …" / "הגיע קוד אימות מהבנק" */
    fun line(sender: String, text: String, hideCodes: Boolean, max: Int = Int.MAX_VALUE): String {
        if (hideCodes && isCode(text)) return "הגיע קוד אימות מ$sender. הוא מחכה לך בטלפון."
        val clean = text.replace(LINK, "קישור")
        return "$sender כתב: " + if (clean.length <= max) clean else clean.take(max) + "…"
    }

    fun hide(ctx: Context): Boolean = Prefs(ctx).hideCodes && Assistant.get(ctx).driveMode
}

/** "שקט לרבע שעה" – בלי הקראת הודעות ופניות עד השעה הזו, ואז חוזר לבד. תזכורות ושיחות נכנסות ממשיכות. */
object Mute {
    private val START = listOf("שקט", "תהיה בשקט", "תשתוק", "תשתיק הודעות", "תשתיק את ההודעות", "אל תקריא", "בלי הקראות", "תפסיק להקריא")
    private val END = setOf(
        "תחזור להקריא", "תמשיך להקריא", "אפשר להקריא", "תתחיל להקריא", "בטל שקט", "תבטל שקט", "תבטל את השקט", "מספיק שקט", "צא משקט",
    )

    fun active(prefs: Prefs, now: Long = System.currentTimeMillis()): Boolean = prefs.muteUntil > now

    /** דקות מתוך המשפט, null = לא נאמר זמן */
    fun minutes(t: String): Int? {
        val s = t.replace('-', ' ')
        return when {
            s.contains("רבע שעה") -> 15
            s.contains("חצי שעה") -> 30
            s.contains("שעתיים") -> 120
            s.contains("דקות") -> {
                val before = s.substringBefore("דקות").trim().split(" ")
                (1..minOf(3, before.size)).mapNotNull { n ->
                    val w = before.takeLast(n)
                    HebNum.parse(w) ?: HebNum.parse(listOf(w[0].removePrefix("ל")) + w.drop(1))
                }.lastOrNull()?.toInt()?.takeIf { it in 1..600 }
            }
            Regex("(?:^| )ל?שעה(?: |$)").containsMatchIn(s) -> 60
            else -> null
        }
    }

    fun command(t: String, ctx: Context): String? {
        val prefs = Prefs(ctx)
        if (t in END) {
            prefs.muteUntil = 0
            return "בסדר, חוזר להקריא הודעות."
        }
        val start = START.firstOrNull { t == it || t.startsWith("$it ") } ?: return null
        val said = minutes(t)
        // "שקט" לבד = עצור (נבדק קודם); בלי זמן – רק כשביקשו במפורש על הקראות
        if (said == null && !(start.contains("קרי") || start.contains("הודעות") || start.contains("הקראות"))) return null
        val min = said ?: 15
        prefs.muteUntil = System.currentTimeMillis() + min * 60_000L
        val len = when (min) { 15 -> "רבע שעה"; 30 -> "חצי שעה"; 60 -> "שעה"; 120 -> "שעתיים"; else -> "$min דקות" }
        return "בסדר, $len בלי הקראת הודעות. תזכורות ושיחות ימשיכו."
    }
}

/** "תחזור על זה" – הדבר האחרון שעוזי אמר (תשובה, הודעה, תזכורת) */
object Repeat {
    @Volatile var last: String = ""
    private val ASK = setOf(
        "תחזור", "תחזור על זה", "תחזור על זה שוב", "תחזור שוב", "תגיד שוב", "תגיד את זה שוב", "שוב", "עוד פעם", "עוד פעם אחת",
        "מה אמרת", "לא שמעתי", "לא שמעתי אותך", "תקריא שוב", "תקריא את זה שוב", "מה", "תחזור על ההודעה", "תקריא שוב את ההודעה",
    )

    fun command(t: String): String? = if (t in ASK) last.ifBlank { "עוד לא אמרתי כלום." } else null
}

/** פתיחת אפליקציה לפי השם שרואים במסך הבית, או השם העברי שלה */
object OpenAppTool : AssistantTool {
    override val name = "open_app"
    override val description = "פותח אפליקציה שמותקנת בטלפון לפי השם שלה ('תפתח את יוטיוב'). לא לניווט ליעד ולא להשמעת שיר."
    override val inputSchema: JSONObject by lazy {
        JSONObject().put("type", "object")
        .put("properties", JSONObject().put("app", JSONObject().put("type", "string").put("description", "שם האפליקציה")))
        .put("required", JSONArray().put("app"))
    }
    override fun statusText(input: JSONObject) = "פותח אפליקציה…"

    private val VERBS = listOf("תפתח לי", "פתח לי", "תפתחי", "תפתח", "פתח")

    /** שם עברי → חבילות, לפי סדר עדיפות */
    private val ALIASES: Map<String, List<String>> = mapOf(
        "וואטסאפ עסקי" to listOf("com.whatsapp.w4b"), "ווטסאפ עסקי" to listOf("com.whatsapp.w4b"),
        "וואטסאפ" to listOf("com.whatsapp", "com.whatsapp.w4b"), "ווטסאפ" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "ווצאפ" to listOf("com.whatsapp", "com.whatsapp.w4b"), "וואצאפ" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "יוטיוב" to listOf("com.google.android.youtube", "app.revanced.android.youtube"),
        "יוטיוב מיוזיק" to listOf("com.google.android.apps.youtube.music"),
        "וואי מיוזיק" to listOf("io.ymusic.android"), "וויז" to listOf("com.waze"), "ווייז" to listOf("com.waze"),
        "מפות" to listOf("com.google.android.apps.maps"), "גוגל מפות" to listOf("com.google.android.apps.maps"),
        "ספוטיפיי" to listOf("com.spotify.music"), "ספוטיפי" to listOf("com.spotify.music"),
        "פייסבוק" to listOf("com.facebook.katana"), "מסנג'ר" to listOf("com.facebook.orca"), "מסנגר" to listOf("com.facebook.orca"),
        "אינסטגרם" to listOf("com.instagram.android"), "טיקטוק" to listOf("com.zhiliaoapp.musically"),
        "טלגרם" to listOf("org.telegram.messenger"), "סיגנל" to listOf("org.thoughtcrime.securesms"),
        "גימייל" to listOf("com.google.android.gm"), "מייל" to listOf("com.google.android.gm"), "דואר" to listOf("com.google.android.gm"),
        "כרום" to listOf("com.android.chrome"), "גוגל" to listOf("com.google.android.googlequicksearchbox"),
        "חנות" to listOf("com.android.vending"), "גוגל פליי" to listOf("com.android.vending"), "פליי סטור" to listOf("com.android.vending"),
        "דרייב" to listOf("com.google.android.apps.docs"), "שיטס" to listOf("com.google.android.apps.docs.editors.sheets"),
        "קלוד" to listOf("com.anthropic.claude"), "גמיני" to listOf("com.google.android.apps.bard"), "גימיני" to listOf("com.google.android.apps.bard"),
        "פניות סניף" to listOf("com.branch.inbox"), "תקציב" to listOf("com.family.budget"),
    )

    /** "תפתח את המצלמה" → "המצלמה"; null = לא בקשת פתיחה */
    fun parse(t: String): String? {
        val verb = VERBS.firstOrNull { t.startsWith("$it ") } ?: return null
        var rest = t.removePrefix(verb).trim().removePrefix("את ").trim()
        for (p in listOf("אפליקציית ", "האפליקציה של ", "האפליקציה ", "אפליקציה של ")) rest = rest.removePrefix(p)
        return rest.trim().takeIf { it.length >= 2 }
    }

    /** apps = (חבילה, שם). מדויק → מתחיל ב → מכיל; עם ובלי ה' הידיעה */
    fun match(query: String, apps: List<Pair<String, String>>): String? {
        val q = query.trim().lowercase()
        val forms = listOf(q, q.removePrefix("ה")).distinct().filter { it.length >= 2 }
        for (f in forms) ALIASES[f]?.firstOrNull { p -> apps.any { it.first == p } }?.let { return it }
        for (f in forms) apps.firstOrNull { it.second.lowercase() == f }?.let { return it.first }
        for (f in forms.filter { it.length >= 3 }) {
            apps.filter { it.second.lowercase().startsWith(f) }.minByOrNull { it.second.length }?.let { return it.first }
            apps.filter { " ${it.second.lowercase()} ".contains(" $f ") }.minByOrNull { it.second.length }?.let { return it.first }
        }
        return null
    }

    /** null = אין אפליקציה כזו */
    fun open(query: String, ctx: Context): String? {
        val pkg = match(query, Music.allApps(ctx)) ?: return null
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return null
        return try {
            ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "פותח את ${Music.label(ctx, pkg)}."
        } catch (e: Exception) {
            "לא הצלחתי לפתוח את ${Music.label(ctx, pkg)}."
        }
    }

    override suspend fun run(input: JSONObject, context: Context): String =
        open(input.optString("app"), context) ?: "לא מצאתי אפליקציה בשם ${input.optString("app")}."
}

/** פנס – CameraManager.setTorchMode, בלי הרשאת מצלמה */
object FlashlightTool : AssistantTool {
    override val name = "flashlight"
    override val description = "מדליק או מכבה את הפנס של הטלפון."
    override val inputSchema: JSONObject by lazy {
        JSONObject().put("type", "object")
        .put("properties", JSONObject().put("on", JSONObject().put("type", "boolean").put("description", "true = להדליק")))
        .put("required", JSONArray().put("on"))
    }
    override fun statusText(input: JSONObject) = "פנס…"

    /** "תדליק פנס" → true, "תכבה את הפנס" → false, null = לא על הפנס */
    fun parse(t: String): Boolean? {
        val w = t.split(" ")
        if (w.size > 5 || w.none { it == "פנס" || it == "הפנס" }) return null
        return when {
            w[0] in setOf("כבה", "תכבה", "תכבי", "סגור", "תסגור") -> false
            w[0] in setOf("הדלק", "תדליק", "תדליקי", "הפעל", "תפעיל", "תפעילי", "פנס", "תאיר") -> true
            else -> null
        }
    }

    override suspend fun run(input: JSONObject, context: Context): String {
        val on = input.optBoolean("on", true)
        return try {
            val cm = context.getSystemService(CameraManager::class.java)
            val id = cm?.cameraIdList?.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "לא מצאתי פנס בטלפון."
            cm.setTorchMode(id, on)
            if (on) "הדלקתי את הפנס." else "כיביתי את הפנס."
        } catch (e: Exception) {
            "לא הצלחתי – אולי המצלמה בשימוש."
        }
    }
}

/** צליל קצר ועדין בזמן שעוזי חושב – כדי לדעת ששמע, בלי להסתכל במסך */
object ThinkSound {
    private const val RATE = 22050

    private val wave: ShortArray by lazy {
        val n = RATE * 130 / 1000
        ShortArray(n) { i ->
            val fade = sin(PI * i / n)
            (sin(2 * PI * 620 * i / RATE) * fade * fade * 3200).toInt().toShort()
        }
    }

    fun play() {
        Thread {
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    )
                    .setBufferSizeInBytes(wave.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(wave, 0, wave.size)
                track.play()
                Thread.sleep(250)
            } catch (e: Exception) {
                // צליל בלבד
            } finally {
                try { track?.release() } catch (e: Exception) { }
            }
        }.start()
    }
}

/** כפתור "מצב נהיגה" בווילון ההגדרות המהירות */
class DriveTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        update(Assistant.get(this).driveMode)
    }

    override fun onClick() {
        super.onClick()
        if (Assistant.get(this).driveMode) {
            DriveService.stop(this)
            update(false)
        } else if (isLocked) {
            unlockAndRun { open() } // שאף אחד לא יפעיל הקראת הודעות מטלפון נעול
        } else {
            open()
        }
    }

    private fun update(on: Boolean) {
        val t = qsTile ?: return
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    /** דרך המסך: אנדרואיד לא מרשה להפעיל מיקרופון ברקע מכפתור */
    private fun open() {
        val i = IntentToken.sign(this, Intent(this, MainActivity::class.java)).setAction(MainActivity.ACTION_TILE_DRIVE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }

    companion object {
        /** Android 13+: חלון "להוסיף את הכפתור?" בלחיצה אחת. false = צריך להוסיף ידנית */
        fun requestAdd(ctx: Context): Boolean {
            if (Build.VERSION.SDK_INT < 33) return false
            return try {
                ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
                    ComponentName(ctx, DriveTileService::class.java), "מצב נהיגה",
                    Icon.createWithResource(ctx, R.drawable.ic_tile_drive), ctx.mainExecutor,
                ) { }
                true
            } catch (e: Exception) {
                false
            }
        }
    }
}
