package com.nahag.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class GeminiApiException(message: String) : Exception(message)

/** עומס / מכסה – שווה לנסות שוב או מודל אחר */
private class GeminiBusy(val code: Int, message: String, val detail: String) : Exception(message)

/**
 * Gemini API (generateContent) עם function calling.
 * מפתח מ-Google AI Studio בלי חשבון חיוב = חינם לגמרי (עם מכסה יומית/לדקה).
 * תוכן המודל נשמר בהיסטוריה כמו שהוא – כולל thoughtSignature שחובה להחזיר ב-Gemini 3.
 */
class GeminiEngine(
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
    ): String = withContext(Dispatchers.IO) { guarded { askInner(userText, confirm, onStatus) } }

    private suspend fun askInner(
        userText: String,
        confirm: suspend (String) -> Boolean,
        onStatus: (String) -> Unit,
    ): String {
        trimHistory()
        val start = history.size
        var done: String? = null // מה הכלים החזירו בסבב הזה (גם שגיאות)
        try {
            history.add(textMessage("user", userText))
            for (round in 0 until MAX_TOOL_ROUNDS) {
                checkDeadline()
                val content = send()
                history.add(content.put("role", "model").put(OWNER, lastModel))
                val parts = content.optJSONArray("parts") ?: JSONArray()

                val responses = JSONArray()
                for (i in 0 until parts.length()) {
                    val call = parts.getJSONObject(i).optJSONObject("functionCall") ?: continue
                    val name = call.getString("name")
                    val (out, isError) = executeTool(name, call.optJSONObject("args") ?: JSONObject(), confirm, onStatus)
                    done = listOfNotNull(done, if (out.startsWith(DECLINED)) "בוטל." else out).joinToString(" ")
                    val response = JSONObject().put(if (isError) "error" else "result", out)
                    responses.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", name).put("response", response)
                                .apply { call.optString("id").takeIf { it.isNotEmpty() }?.let { put("id", it) } }
                        )
                    )
                }
                if (responses.length() == 0) {
                    return textOf(parts).ifBlank { "אין לי תשובה כרגע." }
                }
                history.add(JSONObject().put("role", "user").put("parts", responses))
                status(onStatus, "חושב…")
            }
            while (history.size > start) history.removeAt(history.lastIndex)
            return done ?: "הבקשה מסובכת מדי, נסה לפשט אותה."
        } catch (e: Throwable) {
            while (history.size > start) history.removeAt(history.lastIndex)
            // הפעולה כבר בוצעה ורק הניסוח נכשל – עונים את התוצאה, לא "שגיאה" (שלא יבקשו שוב ותישלח פעמיים)
            val result = done
            if (result != null && (e is GeminiApiException || e is java.io.IOException)) {
                DiagLog.log("⚠️ Gemini", "נכשל אחרי שהפעולה בוצעה – עונה את התוצאה")
                return result
            }
            throw e
        }
    }

    /** מודלים שלא מקבלים thinkingBudget=0 – לא מבזבזים עליהם בקשה נוספת בכל פעם */
    private val noBudget = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** המודל שענה אחרון */
    private var lastModel = ""

    /** המודל שנבחר תקוע/עמוס → כמה דקות מתחילים ישר מהגיבוי שהצליח (אחרת 12 שניות המתנה בכל שלב) */
    private var sticky = ""
    private var stickyFor = ""
    private var stickyUntil = 0L

    /**
     * שולח עם המודל שנבחר; בעומס (5xx) מנסה שוב אחרי רגע, ואם עדיין עמוס / נגמרה המכסה (429) –
     * עובר למודל חינמי אחר. כל ניסיון נרשם ביומן התקלות.
     */
    private fun send(): JSONObject {
        val primary = model().trim()
        val first = sticky.takeIf { stickyFor == primary && System.currentTimeMillis() < stickyUntil }.orEmpty()
        val chain = (listOf(first, primary) + FALLBACK_MODELS).filter { it.isNotBlank() }.distinct()
        var last: GeminiBusy? = null
        for ((i, m) in chain.withIndex()) {
            for (attempt in 0..1) {
                try {
                    val c = sendWith(m, fallback = m != primary)
                    lastModel = m
                    if (m == primary) {
                        sticky = ""
                    } else if (m != first) {
                        sticky = m
                        stickyFor = primary
                        stickyUntil = System.currentTimeMillis() + STICKY_MS
                    }
                    if (i > 0 || attempt > 0) DiagLog.log("✅ Gemini", "הצליח עם $m (ניסיון ${attempt + 1})")
                    return c
                } catch (e: java.net.SocketTimeoutException) {
                    // תקוע – לא לחכות שוב, ישר למודל הבא
                    DiagLog.log("⚠️ Gemini", "$m → timeout")
                    last = GeminiBusy(408, "החיבור איטי מדי. נסה שוב", "timeout")
                    break
                } catch (e: GeminiBusy) {
                    last = e
                    DiagLog.log("⚠️ Gemini", "$m → ${e.code} ${e.detail.take(120)}")
                    // 503 עם המודל הראשי – ישר לגיבוי (לא לחכות שוב 20 שניות)
                    if (e.code == 429 || e.code == 400 || e.code == 404 || e.code == 403 || attempt == 1 || i == 0) break
                    Thread.sleep(1000)
                }
            }
        }
        throw GeminiApiException(last?.message ?: "השרת של Gemini עמוס. נסה שוב עוד רגע")
    }

    /** מחזיר את ה-content של המועמד הראשון */
    private fun sendWith(modelName: String, fallback: Boolean = false, thinking: Boolean = modelName !in noBudget): JSONObject {
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
            .put("contents", contentsFor(history, modelName))
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations())))
            .put(
                "generationConfig",
                JSONObject().put("maxOutputTokens", 1024).apply {
                    // בלי "חשיבה" – תשובה מהירה. אם המודל לא תומך – שולחים שוב בלי (noBudget)
                    if (thinking) put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                },
            )

        val m = URLEncoder.encode(modelName, "UTF-8")
        checkDeadline()
        val conn = (URL("$BASE/$m:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = if (fallback) 15_000 else 12_000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey())
        }
        active = conn
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code == 400 && thinking && !text.contains("thought_signature")) {
                // חלק מהמודלים מחזירים "invalid argument" כללי על thinkingBudget=0 – ניסיון נוסף בלי
                DiagLog.log("⚠️ Gemini", "$modelName → 400, מנסה שוב בלי thinkingConfig")
                return sendWith(modelName, fallback, false).also { noBudget.add(modelName) }
            }
            if (fallback && (code == 400 || code == 404 || code == 403)) {
                // מודל הגיבוי לא קיבל את הבקשה – לנסות את הבא
                throw GeminiBusy(code, errorMessage(code, text), text.take(160))
            }
            if (code == 429 || code >= 500) {
                val detail = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("")
                throw GeminiBusy(code, errorMessage(code, text), detail)
            }
            if (code !in 200..299) {
                DiagLog.log("❌ Gemini", "$modelName → $code ${text.take(160)}")
                throw GeminiApiException(errorMessage(code, text))
            }
            val json = JSONObject(text)
            val cand = json.optJSONArray("candidates")?.optJSONObject(0)
            val content = cand?.optJSONObject("content")
            if (content == null) {
                val reason = json.optJSONObject("promptFeedback")?.optString("blockReason")
                    ?: cand?.optString("finishReason") ?: ""
                throw GeminiApiException("Gemini לא החזיר תשובה $reason".trim())
            }
            return content
        } finally {
            conn.disconnect()
        }
    }

    private fun declarations(): JSONArray = JSONArray().apply {
        tools.forEach { t ->
            val d = JSONObject().put("name", t.name).put("description", t.description)
            // Gemini לא אוהב אובייקט בלי שדות – כלי בלי פרמטרים נשלח בלי parameters
            val props = t.inputSchema.optJSONObject("properties")
            if (props != null && props.length() > 0) d.put("parameters", t.inputSchema)
            put(d)
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val detail = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("")
        return when {
            code == 429 -> "נגמרה המכסה החינמית של Gemini לעכשיו. נסה שוב עוד דקה, או מחר"
            detail.contains("API key", ignoreCase = true) -> "מפתח Gemini לא תקין. בדוק בהגדרות"
            code == 403 -> "למפתח Gemini אין הרשאה"
            code == 404 -> "המודל של Gemini לא נמצא. בדוק את שם המודל בהגדרות"
            code >= 500 -> "השרת של Gemini עמוס. נסה שוב עוד רגע"
            else -> "שגיאה מ-Gemini ($code) $detail".trim()
        }
    }

    private fun textMessage(role: String, text: String) =
        JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun textOf(parts: JSONArray): String = buildString {
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (p.optBoolean("thought")) continue
            p.optString("text").takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
        }
    }.trim()

    /** ההיסטוריה חייבת להתחיל בהודעת טקסט של המשתמש (לא בתשובת כלי) */
    private fun trimHistory() {
        while (history.size > MAX_HISTORY) history.removeAt(0)
        while (history.isNotEmpty() && !isUserText(history[0])) history.removeAt(0)
    }

    private fun isUserText(m: JSONObject): Boolean {
        if (m.optString("role") != "user") return false
        val p = m.optJSONArray("parts")?.optJSONObject(0) ?: return false
        return p.has("text")
    }

    companion object {
        /** מודלים חינמיים לגיבוי כשהמודל שנבחר עמוס */
        private val FALLBACK_MODELS = listOf(
            "gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.1-flash-lite", "gemini-flash-lite-latest",
        )

        private const val STICKY_MS = 5 * 60_000L

        /** שדה פנימי בהיסטוריה: איזה מודל כתב את ההודעה. לא נשלח */
        internal const val OWNER = "_model"

        /** ערך רשמי של Google להיסטוריה שעברה ממודל אחר (ai.google.dev ← thought-signatures ← FAQ) */
        internal const val DUMMY_SIGNATURE = "skip_thought_signature_validator"

        /**
         * ההיסטוריה כפי ש-modelName צריך לקבל אותה: הודעות שהוא כתב – בדיוק כמו שהן (thoughtSignature חובה ב-Gemini 3);
         * הודעות של מודל אחר – בלי החתימות שלו, ועם חתימת "דלג" על קריאת הכלי הראשונה (בלעדיה: 400 missing thought_signature).
         */
        internal fun contentsFor(history: List<JSONObject>, modelName: String): JSONArray {
            val out = JSONArray()
            for (c in history) {
                val copy = JSONObject(c.toString())
                val owner = copy.remove(OWNER)
                if (copy.optString("role") != "model" || owner == modelName) {
                    out.put(copy)
                    continue
                }
                val parts = copy.optJSONArray("parts") ?: JSONArray()
                val np = JSONArray()
                var signed = false
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought", false)) continue
                    p.remove("thoughtSignature")
                    p.remove("thought_signature")
                    if (p.length() == 0) continue
                    if (p.has("functionCall") && !signed) {
                        p.put("thoughtSignature", DUMMY_SIGNATURE)
                        signed = true
                    }
                    np.put(p)
                }
                if (np.length() > 0) out.put(copy.put("parts", np))
            }
            return out
        }

        private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"
    }
}
