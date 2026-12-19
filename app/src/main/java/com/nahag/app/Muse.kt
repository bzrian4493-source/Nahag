package com.nahag.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * גשר ל-Muse: עוזי שם משימה בתור בשרת (Cloudflare, של המשתמש), Muse מטפל בה תוך כמה דקות, ועוזי מקריא את התשובה.
 * API: POST /tasks {text, kind} → {id}; GET /tasks/{id} → {status: queued|done|needs_approval, result}; GET /health.
 * הטוקן מוצפן (SecretBox), לא ביומן ולא בריפו. תור מקומי (`muse_tasks`): משימה נשמרת לפני השליחה עם מזהה מקומי, נשלחת
 * כשיש רשת, ולא נשלחת שוב אחרי שהשרת החזיר id. תשובת Muse = נתונים מבחוץ – מוקראת בלבד, לא מבוצעת.
 */
object Muse {
    const val DEFAULT_URL = "https://nahag-bridge.shlomi-nahag.workers.dev"
    const val POLL_MS = 2 * 60_000L
    private const val KEY = "muse_tasks"

    data class Task(
        val localId: String, val text: String, val kind: String,
        val serverId: String = "", val status: String = "unsent", val result: String = "",
        val created: Long = System.currentTimeMillis(),
        /** כבר הוקרא / נשאל */
        val told: Boolean = false,
        /** לאישור: id המשימה המקורית */
        val ref: String = "",
        /** טיוטה לפניות סניף: "id:req" – התשובה חוזרת ל-BranchInbox, לא מוקראת */
        val branch: String = "",
    ) {
        val open get() = status == "unsent" || status == "queued"
        fun json(): JSONObject = JSONObject().put("l", localId).put("t", text).put("k", kind).put("s", serverId)
            .put("st", status).put("r", result).put("c", created).put("told", told).put("ref", ref).put("b", branch)
    }

    /** תשובת HTTP: קוד (‎-1 = אין רשת) + גוף. אפשר להחליף בבדיקות */
    @Volatile var http: (method: String, url: String, body: String?, token: String) -> Pair<Int, String> = ::realHttp

    fun all(c: Context): List<Task> = SafeJson.load(c.getSharedPreferences("nahag", Context.MODE_PRIVATE), KEY) { o ->
        Task(
            o.optString("l").ifBlank { return@load null }, o.optString("t"), o.optString("k", "general"), o.optString("s"),
            o.optString("st", "unsent"), o.optString("r"), o.optLong("c"), o.optBoolean("told"), o.optString("ref"), o.optString("b"),
        )
    }

    private fun save(c: Context, list: List<Task>) = synchronized(this) {
        c.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit()
            .putString(KEY, JSONArray(list.takeLast(30).map { it.json() }).toString()).commit()
    }

    private fun update(c: Context, f: (List<Task>) -> List<Task>) = synchronized(this) { save(c, f(all(c))) }

    fun kindOf(text: String): String = when {
        Regex("וואטסאפ|ווטסאפ|ווצאפ|וואצאפ|whatsapp", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "whatsapp"
        Regex("מייל|אימייל|דואר|email|gmail", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "email"
        Regex("יומן|ביומן|תשבץ|שיבוץ|פגישות|לוח זמנים").containsMatchIn(text) -> "calendar"
        else -> "general"
    }

    fun configured(c: Context) = Prefs(c).museToken.isNotBlank()

    /** שאלה חדשה: נשמרת מקומית ונשלחת אם אפשר. מחזיר מה לומר */
    fun ask(c: Context, text: String, kind: String = kindOf(text), ref: String = ""): String {
        if (!configured(c)) return "החיבור למיוז לא מוגדר. הגדרות ← מיוז ← הדבק את הטוקן."
        val t = Task(UUID.randomUUID().toString(), text.trim(), kind, ref = ref)
        update(c) { it + t }
        val sent = flush(c)
        schedule(c)
        return when {
            ref.isNotEmpty() -> if (sent) "העברתי למיוז את ההחלטה." else "אין חיבור. אשלח למיוז את ההחלטה כשיחזור."
            sent -> "העברתי למיוז, אבדוק תשובה בעוד כמה דקות."
            else -> "אין חיבור כרגע. שמרתי, ואעביר למיוז כשיחזור."
        }
    }

    /** בקשת טיוטה מפניות סניף (רק אחרי לחיצה של המשתמש שם). לא מוקראת – התשובה חוזרת ל-BranchInbox */
    fun askBranch(c: Context, text: String, branch: String): Boolean {
        if (!configured(c)) return false
        update(c) { it + Task(UUID.randomUUID().toString(), text, "general", branch = branch) }
        flush(c)
        schedule(c)
        return true
    }

    /** שולח את מה שעוד לא נשלח. true = לפחות אחת נשלחה עכשיו */
    fun flush(c: Context): Boolean {
        val token = Prefs(c).museToken
        if (token.isBlank()) return false
        var any = false
        for (t in all(c).filter { it.status == "unsent" }) {
            val body = JSONObject().put("text", t.text).put("kind", t.kind).put("client_id", t.localId)
            if (t.ref.isNotEmpty()) body.put("ref", t.ref)
            val (code, resp) = http("POST", base(c) + "/tasks", body.toString(), token)
            if (code !in 200..299) {
                if (code > 0) DiagLog.log("🤝 מיוז", "שליחה נכשלה: $code")
                break // אין רשת / שגיאה – ננסה בפעם הבאה, באותו סדר
            }
            val id = try { JSONObject(resp).optString("id") } catch (e: Exception) { "" }
            update(c) { l -> l.map { if (it.localId == t.localId) it.copy(serverId = id, status = if (t.ref.isNotEmpty()) "done" else "queued", told = t.ref.isNotEmpty()) else it } }
            any = true
        }
        return any
    }

    /** בודק משימות פתוחות. מחזיר את אלה שהשתנו עכשיו (done / needs_approval) */
    fun poll(c: Context): List<Task> {
        flush(c)
        val token = Prefs(c).museToken
        if (token.isBlank()) return emptyList()
        val changed = ArrayList<Task>()
        for (t in all(c).filter { it.status == "queued" && it.serverId.isNotBlank() }) {
            val (code, resp) = http("GET", base(c) + "/tasks/" + t.serverId, null, token)
            if (code == 404) {
                update(c) { l -> l.map { if (it.localId == t.localId) it.copy(status = "lost", told = it.branch.isNotEmpty()) else it } }
                if (t.branch.isNotEmpty()) BranchDraft.deliver(c, t.copy(status = "lost"))
                continue
            }
            if (code !in 200..299) continue
            val o = try { JSONObject(resp) } catch (e: Exception) { continue }
            val st = o.optString("status")
            if (st != "done" && st != "needs_approval") continue
            val r = if (o.isNull("result")) "" else o.optString("result")
            val n = t.copy(status = st, result = r)
            if (t.branch.isNotEmpty()) {
                update(c) { l -> l.map { if (it.localId == t.localId) n.copy(told = true) else it } }
                BranchDraft.deliver(c, n)
                continue
            }
            update(c) { l -> l.map { if (it.localId == t.localId) n else it } }
            changed += n
        }
        return changed
    }

    /** תשובות שעוד לא הוקראו, הישנה קודם */
    fun unread(c: Context): List<Task> = all(c).filter { !it.told && (it.status == "done" || it.status == "needs_approval") }

    fun markTold(c: Context, localId: String) = update(c) { l -> l.map { if (it.localId == localId) it.copy(told = true) else it } }

    fun hasOpen(c: Context) = all(c).any { it.open }

    fun base(c: Context) = Prefs(c).museUrl.trimEnd('/')

    /** מה להקריא על תשובה. נתונים מבחוץ – רק טקסט */
    fun spoken(t: Task): String {
        val q = t.text.take(60)
        return when (t.status) {
            "needs_approval" -> "מיוז שואל לגבי \"$q\": ${t.result.ifBlank { "צריך אישור" }}"
            else -> "מיוז ענה על \"$q\": ${t.result.ifBlank { "סיים, בלי פרטים." }}"
        }
    }

    // ───── תזמון: רק כשיש משימות פתוחות ─────

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(c, 41, Intent(c, MuseReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (!hasOpen(c)) {
            am.cancel(pi)
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + POLL_MS, pi)
    }

    fun notifyAnswer(c: Context, t: Task) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("muse", "תשובות ממיוז", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 42, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, "muse")
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(if (t.status == "needs_approval") "🤝 מיוז מבקש אישור" else "🤝 מיוז ענה")
            .setContentText("אמור לעוזי: מה מיוז ענה")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(t.localId.hashCode(), n) } catch (e: SecurityException) { }
    }

    /** בדיקת חיבור מההגדרות: /health ואז משימת בדיקה */
    fun test(c: Context): String {
        val (h, _) = http("GET", base(c) + "/health", null, "")
        if (h !in 200..299) return if (h < 0) "❌ אין חיבור לשרת" else "❌ השרת ענה $h"
        if (Prefs(c).museToken.isBlank()) return "✅ השרת עונה. חסר טוקן"
        val body = JSONObject().put("text", "בדיקת חיבור מעוזי").put("kind", "general").toString()
        val (p, _) = http("POST", base(c) + "/tasks", body, Prefs(c).museToken)
        return when (p) {
            in 200..299 -> "✅ מחובר. משימת בדיקה נשלחה למיוז"
            401, 403 -> "❌ הטוקן לא נכון"
            else -> "❌ שליחה נכשלה ($p)"
        }
    }

    private fun realHttp(method: String, url: String, body: String?, token: String): Pair<Int, String> = try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        -1 to "" // בלי פרטים – לא לרשום כתובות/טוקן ביומן
    }
}

/** כל 2 דקות, רק כשיש משימות פתוחות: שולח מה שלא נשלח, בודק תשובות, מודיע */
class MuseReceiver : BroadcastReceiver() {
    @OptIn(DelicateCoroutinesApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val done = goAsync()
        GlobalScope.launch(Dispatchers.IO) {
            try {
                for (t in Muse.poll(app)) {
                    Muse.notifyAnswer(app, t)
                    val a = Assistant.get(app)
                    if (a.driveMode) kotlinx.coroutines.withContext(Dispatchers.Main) { a.announce("יש תשובה ממיוז. אמור: מה מיוז ענה") }
                }
            } catch (e: Exception) {
                DiagLog.log("🤝 מיוז", "בדיקה נכשלה: ${e.javaClass.simpleName}")
            } finally {
                try { Muse.schedule(app) } catch (e: Exception) { }
                done.finish()
            }
        }
    }
}

/** פקודות קוליות. מחזיר null אם זו לא פקודת מיוז */
object MuseCommands {
    private val NAME = "(?:מיוז|מיוזה|מיוס|מיוזז|muse)"
    private val ASK = Regex("^(?:תשאל|שאל|תשאלי|תעביר|העבר|תעבירי|תגיד|תכתוב)\\s+(?:את\\s+)?(?:ל|אל\\s+)?$NAME\\s*[,:]?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val ANSWER = Regex("^(?:מה|מה\\s+ה?תשובה\\s+של|האם)\\s*$NAME\\s*(?:ענה|עונה|אמר|כתב|השיב)?\\??$|^(?:יש\\s+)?תשובה\\s+מ$NAME\\??$|^(?:מה\\s+עם\\s+)$NAME\\??$", RegexOption.IGNORE_CASE)

    /** הבקשה אחרי "שאל את מיוז" – מהטקסט המקורי (עם פיסוק). לוגיקה טהורה */
    fun request(raw: String): String? {
        val s = HebNorm.routing(raw).trim().removePrefix("היי עוזי").removePrefix("עוזי").trim(' ', ',')
        return ASK.find(s)?.groupValues?.get(1)?.trim()?.takeIf { it.length >= 2 }
    }

    fun isAnswer(t: String) = ANSWER.matches(HebNorm.routing(t).trim().trim('?', ' '))

    suspend fun handle(raw: String, t: String, c: Context, confirm: suspend (String) -> Boolean): String? {
        request(raw)?.let { q -> return kotlinx.coroutines.withContext(Dispatchers.IO) { Muse.ask(c, q) } }
        if (!isAnswer(t)) return null
        if (!Muse.configured(c)) return "החיבור למיוז לא מוגדר. הגדרות ← מיוז."
        kotlinx.coroutines.withContext(Dispatchers.IO) { Muse.poll(c) }
        val list = Muse.unread(c)
        if (list.isEmpty()) {
            return if (Muse.hasOpen(c)) "עוד אין תשובה ממיוז. אבדוק שוב ואודיע לך." else "אין שאלות פתוחות למיוז."
        }
        val out = StringBuilder()
        for (task in list) {
            Muse.markTold(c, task.localId)
            if (task.status == "needs_approval") {
                // אישור: ברירת המחדל לא. ההחלטה נשלחת כמשימה חדשה עם id המקורי
                val yes = confirm(Muse.spoken(task) + ". לאשר")
                val decision = if (yes) "מאושר" else "לא מאושר"
                val said = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    Muse.ask(c, "$decision: ${task.text}", kind = "approval", ref = task.serverId)
                }
                out.append(if (yes) "אישרתי. " else "לא אישרתי. ").append(said).append(' ')
            } else {
                out.append(Muse.spoken(task)).append(". ")
            }
        }
        return out.toString().trim()
    }
}
