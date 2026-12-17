package com.nahag.app

import android.content.Context
import org.json.JSONObject

/**
 * מענה אוטומטי בנהיגה: "אני נוהג, אחזור אליך".
 *
 * **השליחה היחידה בעוזי בלי "כן" לכל הודעה** – המשתמש אישר במפורש את התנאים האלה, ואין להרחיב אותם בלי לשאול אותו:
 * כבוי עד שמדליקים; רק במצב נהיגה; רק למועדפים (שם **זהה** לזה שבהתראה, לא התאמה חלקית); לא לקבוצות;
 * פעם אחת לאדם בנסיעה; לא אחרי שכבר עניתי לו; טקסט קבוע שהמשתמש כתב (לא AI).
 */
object AutoReply {
    const val DEFAULT_TEXT = "אני נוהג, אחזור אליך"

    /** הבלוטוס מתנתק ומתחבר (תחנת דלק) = עדיין אותה נסיעה */
    private const val MIN_GAP = 30 * 60_000L

    /** שם → מתי נשלחה אליו תשובה (אוטומטית או שלי). קובץ נפרד: הטקסט והמתג ב-Prefs */
    private fun sp(ctx: Context) = ctx.getSharedPreferences("auto_reply", Context.MODE_PRIVATE)

    private fun key(name: String) = Messages.cleanName(name).lowercase()

    private fun digits(s: String) = s.filter { it.isDigit() }

    /** בשונה מ-Favorites.isFavorite (תחילת שם מספיקה להקראה) – כאן רק זהות מלאה, או אותו מספר טלפון */
    fun isExact(sender: String, favorites: List<Favorite>): Boolean {
        val s = key(sender)
        if (s.isBlank()) return false
        val number = digits(sender).takeIf { it.length >= 9 && sender.none { c -> c.isLetter() } }
        return favorites.any { f ->
            key(f.name) == s || (number != null && digits(f.phone).length >= 9 && digits(f.phone).takeLast(9) == number.takeLast(9))
        }
    }

    /** האם מותר לענות עכשיו לפי הזמנים – לוגיקה טהורה (לבדיקות) */
    fun due(lastReply: Long, driveStart: Long, now: Long): Boolean = lastReply < driveStart && now - lastReply > MIN_GAP

    /** נקרא מ-Hub.sendReply: גם תשובה שלי בקול נחשבת – לא לענות אחריה אוטומטית */
    fun mark(ctx: Context, sender: String) {
        sp(ctx).edit().putLong("at|" + key(sender), System.currentTimeMillis()).apply()
    }

    /** הודעה חדשה. true = נשלחה תשובה אוטומטית */
    fun handle(ctx: Context, m: ChatMsg, driving: Boolean, driveStart: Long): Boolean {
        val prefs = Prefs(ctx)
        if (!prefs.autoReply || !driving || m.group || m.mine || m.reply == null) return false
        if (!isExact(m.sender, Favorites.all(ctx))) return false
        if (!due(sp(ctx).getLong("at|" + key(m.sender), 0L), driveStart, System.currentTimeMillis())) return false
        val ok = Hub.sendReply(ctx, m, prefs.autoReplyText) // מסמן בעצמו (mark)
        DiagLog.log("🚗 מענה אוטומטי", if (ok) "נשלח" else "נכשל")
        if (ok) {
            val sent = sentList(ctx, driveStart) + m.sender
            sp(ctx).edit().putString("sent", JSONObject().put("drive", driveStart).put("names", sent.joinToString("\n")).toString()).apply()
        }
        return ok
    }

    private fun sentList(ctx: Context, driveStart: Long): List<String> = try {
        val o = JSONObject(sp(ctx).getString("sent", "{}").orEmpty())
        if (driveStart != 0L && o.optLong("drive") != driveStart) emptyList()
        else o.optString("names").split("\n").filter { it.isNotBlank() }
    } catch (e: Exception) {
        emptyList()
    }

    /** "תפעיל מענה אוטומטי" (באישור), "תכבה מענה אוטומטי", "למי ענית" */
    suspend fun command(t: String, ctx: Context, confirm: suspend (String) -> Boolean): String? {
        if (t in setOf("למי ענית", "למי ענית אוטומטית", "למי שלחת", "למי שלחת מענה אוטומטי")) {
            val sent = sentList(ctx, 0L)
            return if (sent.isEmpty()) "לא שלחתי אף מענה אוטומטי." else "בנסיעה האחרונה עניתי אוטומטית ל${sent.joinToString(", ")}."
        }
        if (!t.contains("מענה אוטומטי") && !t.contains("תשובה אוטומטית") && !t.contains("תשובות אוטומטיות")) return null
        val prefs = Prefs(ctx)
        val first = t.substringBefore(" ")
        return when (first) {
            "כבה", "תכבה", "תכבי", "בטל", "תבטל", "תפסיק", "תעצור", "עצור", "בלי" -> {
                prefs.autoReply = false
                "כיביתי את המענה האוטומטי."
            }
            "הפעל", "תפעיל", "תפעילי", "הדלק", "תדליק" -> {
                val favs = Favorites.all(ctx)
                when {
                    favs.isEmpty() -> "קודם צריך להוסיף מועדפים בהגדרות, כי אני עונה אוטומטית רק להם."
                    !confirm("להפעיל מענה אוטומטי בנהיגה ל${if (favs.size == 1) favs[0].label else "${favs.size} המועדפים"}: ${prefs.autoReplyText}") -> "בוטל."
                    else -> {
                        prefs.autoReply = true
                        "הפעלתי. בנהיגה אענה פעם אחת לכל מועדף שכותב לך."
                    }
                }
            }
            else -> if (prefs.autoReply) "המענה האוטומטי פועל, רק בנהיגה ורק למועדפים. הטקסט: ${prefs.autoReplyText}." else "המענה האוטומטי כבוי."
        }
    }
}
