package com.nahag.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Calendar

/**
 * אישיות "עוזר-על" (בהשראת עוזר-העל של הממציא מהסרטים – מקורית, בלי שם/לוגו של מארוול):
 * מנומס, רגוע, חד, עם הומור יבש. פונה למשתמש בתואר (`user_title`, ברירת מחדל "אדוני").
 * כבוי (`persona_on` = false) → עוזי הרגיל.
 */
object Persona {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("persona_on", true)
    fun setEnabled(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("persona_on", on).apply()

    /** איך לפנות אליו: "אדוני" / שם פרטי / ריק */
    fun title(ctx: Context): String = sp(ctx).getString("user_title", "אדוני") ?: ""
    fun setTitle(ctx: Context, t: String) = sp(ctx).edit().putString("user_title", t.trim()).apply()

    /** ", אדוני" – או כלום כשהאישיות כבויה / אין תואר */
    fun addr(ctx: Context): String = title(ctx).takeIf { enabled(ctx) && it.isNotBlank() }?.let { ", $it" } ?: ""

    private fun pick(vararg s: String) = s.random()

    fun driveReady(ctx: Context): String = if (!enabled(ctx)) "מוכן לנסיעה" else pick(
        "כל המערכות פועלות. מוכן לנסיעה${addr(ctx)}.",
        "מחובר לרכב. אני כאן אם תצטרך משהו${addr(ctx)}.",
        "מערכות מוכנות. נסיעה טובה${addr(ctx)}.",
    )

    fun thanks(ctx: Context): String = if (!enabled(ctx)) "בכיף." else pick(
        "לשירותך${addr(ctx)}.", "תמיד${addr(ctx)}.", "בשמחה${addr(ctx)}.", "על לא דבר${addr(ctx)}.",
    )

    fun intro(ctx: Context): String = if (!enabled(ctx)) "אני עוזי, העוזר הקולי שלך." else
        "אני עוזי. עוזר אישי, נהג משנה, מזכיר וסופר קופה – בעיקר מי שזוכר את כל מה שאתה לא צריך לזכור${addr(ctx)}."

    /** תוספת ל-system prompt של ה-AI */
    fun promptAddon(ctx: Context?): String {
        if (ctx == null || !enabled(ctx)) return ""
        val t = title(ctx)
        return """
            - אישיות: אתה עוזר-על אלגנטי בסגנון עוזר אישי של ממציא גאון מהסרטים – רגוע, בטוח, מנומס מאוד, חד, עם הומור יבש ועדין.
              ${if (t.isNotBlank()) "פנה אליו \"$t\" מדי פעם (לא בכל משפט)." else ""} אל תגיד שאתה דמות מסרט ואל תשתמש בשמות של דמויות.
            - פרואקטיבי: כשזה רלוונטי, הוסף בסוף הערה מועילה אחת וקצרה (משימה חשובה שפתוחה, פגישה קרובה, סוללה נמוכה).
            - "דוח מצב" / "סטטוס" / "תמונת מצב": status_report. ספירת מזומן נעשית בפקודות מובנות ("ספירת מזומן").
        """.trimIndent()
    }

    private fun hello(h: Int) = when (h) {
        in 5..11 -> "בוקר טוב"
        in 12..16 -> "צהריים טובים"
        in 17..20 -> "ערב טוב"
        else -> "לילה טוב"
    }

    /** דוח מצב בסגנון עוזר-על: כל מה שחשוב עכשיו, במשפטים קצרים */
    suspend fun statusReport(ctx: Context): String = coroutineScope {
        val now = System.currentTimeMillis()
        val weatherJob = async(Dispatchers.IO) { runCatching { Morning.weather(ctx, 0) }.getOrNull() }
        val parts = mutableListOf<String>()
        parts += "${hello(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))}${addr(ctx)}. השעה ${Agenda.hm(now)}."

        val alerts = mutableListOf<String>()
        val unread = Live.unread
        if (unread > 0) alerts += if (unread == 1) "הודעה אחת שלא נקראה" else "$unread הודעות שלא נקראו"
        val calls = runCatching { CallsLog.missed(ctx).size }.getOrDefault(0)
        if (calls > 0) alerts += if (calls == 1) "שיחה אחת שלא נענתה" else "$calls שיחות שלא נענו"
        Branch.summary?.takeIf { it.open > 0 }?.let { b ->
            alerts += "${b.open} פניות פתוחות בסניף" + if (b.urgent.isNotEmpty()) ", ${b.urgent.size} דחופות" else ""
        }
        if (alerts.isNotEmpty()) parts += "יש לך " + Lists.joinHe(alerts) + "."

        runCatching {
            Agenda.events(ctx, now, Agenda.dayStart(1)).firstOrNull { !it.allDay && it.begin > now }
        }.getOrNull()?.let { e ->
            val min = ((e.begin - now) / 60_000).toInt()
            parts += if (min <= 60) "בעוד $min דקות: ${e.title}." else "הפגישה הבאה: ${e.title} ב-${Agenda.hm(e.begin)}."
        }
        Tasks.briefLine(ctx)?.let { parts += it }
        CashCount.activeLine(ctx)?.let { parts += it }

        withTimeoutOrNull(5000) { weatherJob.await() }?.let { parts += it }

        val lvl = Power.level(ctx)
        if (lvl in 0..20 && !Power.charging(ctx)) parts += "הסוללה על $lvl אחוז – מומלץ להטעין."
        if (alerts.isEmpty() && parts.size <= 2) parts += "הכל שקט. שום דבר לא דורש את תשומת לבך."
        parts.joinToString(" ")
    }
}

object StatusReportTool : AssistantTool {
    override val name = "status_report"
    override val description = "דוח מצב קצר: הודעות ושיחות שלא נענו, פניות סניף, הפגישה הבאה, משימות להיום, ספירת מזומן פתוחה, מזג אוויר, סוללה."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put("properties", JSONObject())
    override fun statusText(input: JSONObject) = "סורק מערכות…"
    override suspend fun run(input: JSONObject, context: Context): String = Persona.statusReport(context)
}
