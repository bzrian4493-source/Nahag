package com.nahag.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Claude (בתשלום לפי שימוש). לולאת tool use מול /v1/messages. */
class ClaudeEngine(
    context: Context,
    tools: List<AssistantTool>,
    private val apiKey: () -> String,
    private val model: () -> String,
) : ChatEngine(context, tools) {

    private val history = mutableListOf<JSONObject>()

    override fun reset() = history.clear()

    override suspend fun ask(
        userText: String,
        confirm: suspend (String) -> Boolean,
        onStatus: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        trimHistory()
        val start = history.size
        try {
            val client = ClaudeClient(apiKey(), model())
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
                    if (block.optString("type") != "tool_use") continue
                    val (out, isError) = executeTool(
                        block.getString("name"),
                        block.optJSONObject("input") ?: JSONObject(),
                        confirm, onStatus,
                    )
                    results.put(
                        JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", block.getString("id"))
                            .put("content", out)
                            .apply { if (isError) put("is_error", true) }
                    )
                }
                history.add(JSONObject().put("role", "user").put("content", results))
                status(onStatus, "חושב…")
            }
            "הבקשה מסובכת מדי, נסה לפשט אותה."
        } catch (e: Throwable) {
            // לא להשאיר היסטוריה שבורה (tool_use בלי תוצאה)
            while (history.size > start) history.removeAt(history.lastIndex)
            throw e
        }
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

    private fun trimHistory() {
        while (history.size > MAX_HISTORY) history.removeAt(0)
        while (history.isNotEmpty() &&
            !(history[0].optString("role") == "user" && history[0].opt("content") is String)
        ) history.removeAt(0)
    }
}
