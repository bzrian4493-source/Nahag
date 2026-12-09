package com.nahag.app

import android.content.Context
import org.json.JSONObject

/**
 * פקודות מובנות – עובדות בלי אינטרנט ובלי בינה מלאכותית, ותמיד נבדקות ראשונות.
 * משתמשות באותם AssistantTool שה-AI משתמש בהם, כך שאין כפילות.
 * פקודה חדשה: להוסיף כלל ב-match(). פעולה שיוצאת החוצה – דרך כלי עם needsConfirmation.
 */
object LocalCommands {

    enum class Action { NONE, NEW_CONVERSATION, STOP, DONE }

    data class Result(val reply: String, val action: Action = Action.NONE)

    const val HELP = "אני יודע בלי אינטרנט: מה השעה, מה התאריך, כמה סוללה, " +
        "נווט ל ואז יעד, שיחה חדשה, עצור, ותודה כדי לסיים."

    const val NOT_UNDERSTOOD = "לא הבנתי. אפשר לומר למשל: מה השעה, כמה סוללה, או נווט לתל אביב."

    private val NAV_VERBS = listOf(
        "תנווט", "נווט", "תנווטי", "נווטי", "ניווט", "תסע", "סע", "תסעי", "סעי",
        "קח אותי", "תיקח אותי", "קחי אותי", "תיקחי אותי", "איך מגיעים",
    )

    /** null = לא פקודה מובנית (אפשר להעביר ל-AI) */
    suspend fun handle(
        raw: String,
        context: Context,
        confirm: suspend (String) -> Boolean,
    ): Result? {
        val t = normalize(raw)
        if (t.isEmpty()) return null

        if (t in setOf("עצור", "די", "שקט", "בטל", "תשתוק", "סטופ")) return Result("", Action.STOP)
        if (t in setOf("תודה", "תודה רבה", "זהו", "זה הכל", "זה הכול", "סיימנו", "ביי", "יאללה ביי", "אין צורך", "לא צריך"))
            return Result("בכיף.", Action.DONE)
        if (t.contains("שיחה חדשה") || t == "תתחיל מחדש") return Result("בסדר, מתחילים שיחה חדשה.", Action.NEW_CONVERSATION)
        if (t.contains("מה אתה יודע") || t.contains("מה את יודעת") || t == "עזרה" || t.contains("מה אפשר"))
            return Result(HELP)

        if (t.contains("שעה") && (t.contains("מה") || t.contains("כמה")) && !t.contains("עוד"))
            return Result("השעה " + run(DateTimeTool, JSONObject(), context, confirm).substringAfterLast(", "))
        if (t.contains("תאריך") || t.contains("איזה יום") || t == "מה היום" || t.contains("מה היום בשבוע"))
            return Result("היום " + run(DateTimeTool, JSONObject(), context, confirm).substringBeforeLast(", "))
        if (t.contains("סוללה") || t.contains("בטריה") || t.contains("בטרייה"))
            return Result("הסוללה " + run(BatteryTool, JSONObject(), context, confirm))

        navDestination(t)?.let { dest ->
            return Result(run(NavigateTool, JSONObject().put("destination", dest), context, confirm))
        }
        return null
    }

    private suspend fun run(
        tool: AssistantTool,
        input: JSONObject,
        context: Context,
        confirm: suspend (String) -> Boolean,
    ): String {
        if (tool.needsConfirmation && !confirm(tool.confirmationPrompt(input))) return "בוטל."
        return tool.run(input, context)
    }

    /** "נווט לתל אביב" → "תל אביב". "תנווט ללוד" → "לוד". */
    private fun navDestination(t: String): String? {
        val verb = NAV_VERBS.firstOrNull { t.startsWith("$it ") } ?: return null
        var rest = t.removePrefix(verb).trim()
        rest = rest.removePrefix("אל ").removePrefix("עד ").trim()
        if (rest.startsWith("ל") && rest.length > 2) rest = rest.substring(1)
        return rest.trim().takeIf { it.length >= 2 }
    }

    private fun normalize(s: String) =
        s.replace(Regex("[?!.,״\"']"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
}
