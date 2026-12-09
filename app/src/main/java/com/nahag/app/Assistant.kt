package com.nahag.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * שיחה עם Claude כולל לולאת tool use:
 * שולחים → אם Claude ביקש כלי, מריצים (עם אישור קולי אם צריך) → מחזירים תוצאה → עד תשובה סופית.
 * ההיסטוריה נשמרת בזיכרון בלבד (מתאפסת בכפתור "שיחה חדשה" או ביציאה מהאפליקציה).
 */
class Assistant(private val context: Context, private val tools: List<AssistantTool>) {

    private val history = mutableListOf<JSONObject>()

    fun reset() = history.clear()

    suspend fun ask(
        userText: String,
        apiKey: String,
        model: String,
        confirm: suspend (String) -> Boolean,
        onStatus: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        trimHistory()
        val start = history.size
        try {
            val client = ClaudeClient(apiKey, model)
            history.add(JSONObject().put("role", "user").put("content", userText))
            for (round in 0 until MAX_TOOL_ROUNDS) {
                val resp = client.send(SYSTEM_PROMPT, toolsJson(), JSONArray(history))
                val content = resp.getJSONArray("content")
                history.add(JSONObject().put("role", "assistant").put("content", content))
                if (resp.optString("stop_reason") != "tool_use") {
                    return@withContext textOf(content).ifBlank { "אין לי תשובה כרגע." }
                }
                val results = JSONArray()
                for (i in 0 until content.length()) {
                    val block = content.getJSONObject(i)
                    if (block.optString("type") == "tool_use") {
                        results.put(runTool(block, confirm, onStatus))
                    }
                }
                history.add(JSONObject().put("role", "user").put("content", results))
                withContext(Dispatchers.Main) { onStatus("חושב…") }
            }
            "הבקשה מסובכת מדי, נסה לפשט אותה."
        } catch (e: Throwable) {
            // לא להשאיר היסטוריה שבורה (tool_use בלי תוצאה) – אחרת הבקשה הבאה תיכשל
            while (history.size > start) history.removeAt(history.lastIndex)
            throw e
        }
    }

    private suspend fun runTool(
        block: JSONObject,
        confirm: suspend (String) -> Boolean,
        onStatus: (String) -> Unit,
    ): JSONObject {
        val id = block.getString("id")
        val name = block.getString("name")
        val input = block.optJSONObject("input") ?: JSONObject()
        val tool = tools.firstOrNull { it.name == name }
        var isError = false
        val output = try {
            when {
                tool == null -> { isError = true; "כלי לא מוכר: $name" }
                tool.needsConfirmation && !confirm(tool.confirmationPrompt(input)) ->
                    "המשתמש לא אישר. הפעולה לא בוצעה. אל תנסה שוב בלי בקשה חדשה."
                else -> {
                    withContext(Dispatchers.Main) { onStatus(tool.statusText(input)) }
                    tool.run(input, context)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            isError = true
            "שגיאה: ${e.message}"
        }
        return JSONObject()
            .put("type", "tool_result")
            .put("tool_use_id", id)
            .put("content", output)
            .apply { if (isError) put("is_error", true) }
    }

    private fun toolsJson(): JSONArray = JSONArray().apply {
        tools.forEach {
            put(
                JSONObject()
                    .put("name", it.name)
                    .put("description", it.description)
                    .put("input_schema", it.inputSchema)
            )
        }
    }

    private fun textOf(content: JSONArray): String = buildString {
        for (i in 0 until content.length()) {
            val b = content.getJSONObject(i)
            if (b.optString("type") == "text") append(b.optString("text")).append(' ')
        }
    }.trim()

    /** שומר רק את ההודעות האחרונות; ההיסטוריה חייבת להתחיל בהודעת משתמש רגילה */
    private fun trimHistory() {
        while (history.size > MAX_HISTORY) history.removeAt(0)
        while (history.isNotEmpty() && !isPlainUserMessage(history[0])) history.removeAt(0)
    }

    private fun isPlainUserMessage(m: JSONObject) =
        m.optString("role") == "user" && m.opt("content") is String

    companion object {
        private const val MAX_TOOL_ROUNDS = 6
        private const val MAX_HISTORY = 24

        private val SYSTEM_PROMPT = """
            אתה "נהג", עוזר קולי אישי למשתמש שנוהג ברכב. כל מה שאתה כותב מוקרא לו בקול.
            - ענה בעברית, קצר וברור: משפט או שניים, אלא אם ביקשו יותר.
            - טקסט רגיל בלבד: בלי כוכביות, כותרות, רשימות, אימוג'י או קישורים.
            - כתוב מספרים, שעות ותאריכים בצורה שנוח לשמוע.
            - כשצריך מידע מהטלפון – השתמש בכלים. אל תמציא תוצאות.
            - בטיחות קודם: לעולם אל תציע להסתכל על המסך או להקליד בזמן נהיגה.
            - פעולות שיוצאות החוצה (שליחת הודעה, חיוג) דורשות אישור קולי שהאפליקציה מבקשת.
              אם המשתמש לא אישר – אל תנסה שוב בלי בקשה חדשה.
            - אם משהו לא ברור, שאל שאלה קצרה אחת.
        """.trimIndent()
    }
}
