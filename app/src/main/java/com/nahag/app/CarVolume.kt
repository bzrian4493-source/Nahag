package com.nahag.app

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * עוצמת שמע ברכב: בחיבור לבלוטוס של הרכב – מחכה שהשמע עובר לרכב ומעלה את עוצמת המדיה לרמה שנשמרה
 * (`car_volume_on`, `car_volume` באחוזים). גם פקודות קוליות: "עוצמה 70", "תגביר ל-80 אחוז", "תשמור את העוצמה לרכב".
 */
object CarVolume {

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("car_volume_on", true)
    fun setEnabled(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("car_volume_on", on).apply()

    /** העוצמה ששומרים לרכב, באחוזים */
    fun level(ctx: Context) = sp(ctx).getInt("car_volume", 60).coerceIn(5, 100)
    fun setLevel(ctx: Context, pct: Int) = sp(ctx).edit().putInt("car_volume", pct.coerceIn(5, 100)).apply()

    private fun audio(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** עוצמת המדיה עכשיו, באחוזים */
    fun currentPercent(ctx: Context): Int {
        val a = audio(ctx)
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    fun setPercent(ctx: Context, pct: Int) {
        val a = audio(ctx)
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val idx = Math.round(pct.coerceIn(0, 100) * max / 100f).coerceIn(0, max)
        try {
            a.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
        } catch (e: SecurityException) {
            // "נא לא להפריע" יכול לחסום – לא קריטי
        }
    }

    private fun carAudioReady(ctx: Context): Boolean = try {
        audio(ctx).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
    } catch (e: Exception) {
        false
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var callback: android.media.AudioDeviceCallback? = null
    @Volatile private var appliedAt = 0L

    /** רמקול בלוטוס של הרכב? (כתובת ברשימת הרכבים; בלי כתובת – מניחים שכן, כי מצב נהיגה פועל) */
    private fun isCarSpeaker(ctx: Context, d: AudioDeviceInfo): Boolean {
        if (d.type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return false
        val addr = try { d.address.orEmpty() } catch (e: Exception) { "" }
        val cars = Prefs(ctx).carDevices
        return addr.isBlank() || cars.isEmpty() || cars.any { it.equals(addr, ignoreCase = true) }
    }

    /** קובע עוצמה פעמיים: אחרי 2.5ש', ושוב אחרי 8ש' – כי יש רכבים שמחזירים עוצמה משלהם אחרי החיבור */
    private fun applySoon(ctx: Context, why: String) {
        if (!enabled(ctx)) return
        val now = System.currentTimeMillis()
        if (now - appliedAt < 60_000) return // פעם אחת לחיבור
        appliedAt = now
        for (delay in listOf(2_500L, 8_000L)) {
            main.postDelayed({
                setPercent(ctx, level(ctx))
                DiagLog.log("🔊 עוצמה ברכב", "${level(ctx)}% ($why, ${delay / 1000}ש')")
            }, delay)
        }
    }

    /**
     * מ-DriveService (מצב נהיגה): מאזין לרגע שהשמע באמת עובר לרמקולים של הרכב (A2DP) – לפעמים זה קורה
     * הרבה אחרי חיבור הבלוטוס עצמו. אם השמע כבר ברכב כשמצב נהיגה מתחיל – קובע מיד.
     */
    fun startWatching(ctx: Context) {
        val app = ctx.applicationContext
        stopWatching(app)
        val a = audio(app)
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { isCarSpeaker(app, it) }) applySoon(app, "השמע עבר לרכב")
            }

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (removed.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) appliedAt = 0L
            }
        }
        try {
            a.registerAudioDeviceCallback(cb, main) // נקרא מיד גם על מכשירים שכבר מחוברים
            callback = cb
        } catch (e: Exception) {
            DiagLog.error("עוצמה ברכב", e)
        }
    }

    fun stopWatching(ctx: Context) {
        callback?.let { try { audio(ctx).unregisterAudioDeviceCallback(it) } catch (e: Exception) { } }
        callback = null
    }

    /** מהרסיבר של הבלוטוס (ב-thread): מחכה עד 9 שניות שהשמע עובר לרכב, ואז קובע את העוצמה */
    fun onCarConnected(ctx: Context) {
        if (!enabled(ctx)) return
        val until = System.currentTimeMillis() + 9_000
        while (!carAudioReady(ctx) && System.currentTimeMillis() < until) Thread.sleep(500)
        if (!carAudioReady(ctx)) {
            DiagLog.log("🔊 עוצמה ברכב", "השמע עוד לא ברכב – מחכה במצב נהיגה")
            return
        }
        applySoon(ctx, "חיבור לרכב")
    }

    /**
     * פקודה קולית. null = לא פקודת עוצמה.
     * "עוצמה 70" / "ווליום 7" (עד 10 = מתוך 10) / "תגביר ל-80 אחוז" / "עוצמה מקסימלית" / "תשמור את העוצמה לרכב".
     */
    fun command(ctx: Context, t: String): String? {
        if (isSaveCommand(t)) {
            val pct = currentPercent(ctx)
            setLevel(ctx, pct)
            return "שמרתי. ברכב אעלה לבד ל-$pct אחוז"
        }
        val pct = parseLevel(t) ?: return null
        setPercent(ctx, pct)
        return "עוצמה $pct אחוז"
    }

    fun isSaveCommand(t: String): Boolean =
        (t.contains("תשמור") || t.contains("שמור") || t.contains("תזכור")) &&
            (t.contains("עוצמה") || t.contains("ווליום")) && t.contains("רכב")

    private val VOL = Regex("""^(?:תקבע |תכוון |תשים |קבע )?(?:את )?(?:ה)?(?:עוצמה|עוצמת השמע|ווליום|וליום)(?: על| ל|-| ב)?\s*(.+)$""")
    private val TO = Regex("""^(?:תגביר|הגבר|תנמיך|הנמך|תעלה|תוריד)(?: את)?(?: ה(?:עוצמה|ווליום|מוזיקה))?\s*(?:ל|עד)[- ]?\s*(.+)$""")

    /** אחוזים 0–100, או null */
    fun parseLevel(raw: String): Int? {
        val t = raw.trim().replace("%", " אחוז").replace(Regex("\\s+"), " ")
        val rest = (VOL.find(t) ?: TO.find(t))?.groupValues?.get(1)?.trim() ?: return null
        if (rest.contains("מקסימ") || rest == "מלאה" || rest == "הכי חזק") return 100
        val percent = rest.contains("אחוז")
        val words = rest.replace("אחוזים", " ").replace("אחוז", " ").replace("-", " ").trim()
            .split(" ").filter { it.isNotBlank() }
        val n = words.firstOrNull()?.toDoubleOrNull() ?: HebNum.parse(words) ?: return null
        val pct = if (!percent && n <= 10) n * 10 else n
        return pct.toInt().takeIf { it in 0..100 }
    }
}
