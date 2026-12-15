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

    /** מהרסיבר של הבלוטוס (ב-thread): מחכה עד 9 שניות שהשמע עובר לרכב, ואז קובע את העוצמה */
    fun onCarConnected(ctx: Context) {
        if (!enabled(ctx)) return
        val until = System.currentTimeMillis() + 9_000
        while (!carAudioReady(ctx) && System.currentTimeMillis() < until) Thread.sleep(500)
        if (!carAudioReady(ctx)) {
            DiagLog.log("🔊 עוצמה ברכב", "השמע לא עבר לרכב – לא שיניתי")
            return
        }
        Thread.sleep(1500) // הרכב קובע עוצמה משלו מיד אחרי החיבור – קובעים אחריו
        setPercent(ctx, level(ctx))
        DiagLog.log("🔊 עוצמה ברכב", "${level(ctx)}%")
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
