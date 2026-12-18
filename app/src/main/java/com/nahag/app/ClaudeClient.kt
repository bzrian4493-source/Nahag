package com.nahag.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ClaudeApiException(message: String) : Exception(message)

/** קריאה בודדת ל-Messages API. חוסמת – להריץ על Dispatchers.IO. */
class ClaudeClient(private val apiKey: String, private val model: String, private val onConn: (HttpURLConnection) -> Unit = {}) {

    fun send(system: String, tools: JSONArray, messages: JSONArray): JSONObject {
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", system)
            .put("tools", tools)
            .put("messages", messages)

        val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        onConn(conn)
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ClaudeApiException(errorMessage(code, text))
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val detail = runCatching {
            JSONObject(body).getJSONObject("error").getString("message")
        }.getOrDefault("")
        return when {
            code == 401 -> "מפתח ה-API לא תקין. בדוק בהגדרות"
            code == 403 -> "למפתח אין הרשאה. בדוק את החשבון ב-Anthropic"
            code == 404 -> "המודל לא נמצא. בחר מודל אחר בהגדרות"
            code == 429 -> "יותר מדי בקשות. נסה שוב עוד רגע"
            code == 529 || code >= 500 -> "השרת של Claude עמוס. נסה שוב עוד רגע"
            detail.contains("credit", ignoreCase = true) -> "נגמר הקרדיט בחשבון Anthropic"
            else -> "שגיאה מ-Claude ($code) $detail".trim()
        }
    }

    companion object {
        private const val API_URL = "https://api.anthropic.com/v1/messages"
    }
}
