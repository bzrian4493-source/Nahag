package com.nahag.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * מקומות + תזכורות לפי מקום:
 * "תזכיר לי כשאגיע לסניף לבדוק את הקופה" → נשמר; בניתוק מהרכב (= הגעת) בודקים את המיקום האחרון
 * (בלי GPS ברקע) מול המקומות: בית/עבודה מהכתובות בהגדרות, או מקום ששמרת ("תשמור את המקום הזה בתור סניף").
 * בהגעה לעבודה/סניף – גם המשימות של היום (פעם ביום).
 */
object PlaceAlerts {
    private const val PLACES = "places_v1"          // [{name, lat, lng}]
    private const val ALERTS = "place_alerts_v1"    // [{id, place, text}]
    private const val CHANNEL = "places"
    private const val RADIUS_M = 350f

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    data class Place(val name: String, val lat: Double, val lng: Double)
    data class Alert(val id: Long, val place: String, val text: String)

    // ───── שמות מקומות ─────

    private val HOME = setOf("בית", "הבית", "ביתה", "הביתה")
    private val WORK = setOf("עבודה", "העבודה", "סניף", "הסניף", "חנות", "החנות", "משרד", "המשרד")

    /** "לסניף" → "סניף", "הביתה" → "בית" */
    fun canon(raw: String): String {
        var w = raw.trim().removePrefix("ל").trim()
        if (w in HOME || raw.trim() in HOME) return "בית"
        if (w.startsWith("ה") && w.drop(1) in WORK) w = w.drop(1)
        return if (w in WORK) (if (w == "סניף") "סניף" else "עבודה") else w.removePrefix("ה")
    }

    fun saved(ctx: Context): List<Place> = try {
        val a = JSONArray(sp(ctx).getString(PLACES, "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Place(o.getString("name"), o.getDouble("lat"), o.getDouble("lng")) } }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveHere(ctx: Context, name: String): Boolean {
        val l = Places.current(ctx) ?: return false
        val n = canon(name)
        val list = saved(ctx).filter { it.name != n } + Place(n, l.latitude, l.longitude)
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("lat", it.lat).put("lng", it.lng)) }
        sp(ctx).edit().putString(PLACES, a.toString()).apply()
        return true
    }

    /** קואורדינטות למקום (רשת – לא ב-Main) */
    fun resolve(ctx: Context, name: String): Pair<Double, Double>? {
        saved(ctx).firstOrNull { it.name == name }?.let { return it.lat to it.lng }
        val p = Prefs(ctx)
        return when (name) {
            "בית" -> Morning.geocode(ctx, p.homeAddress)
            "עבודה", "סניף" -> saved(ctx).firstOrNull { it.name == "סניף" || it.name == "עבודה" }?.let { it.lat to it.lng }
                ?: Morning.geocode(ctx, p.workAddress)
            else -> null
        }
    }

    fun alerts(ctx: Context): List<Alert> = try {
        val a = JSONArray(sp(ctx).getString(ALERTS, "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Alert(o.getLong("id"), o.getString("place"), o.getString("text")) } }
    } catch (e: Exception) {
        emptyList()
    }

    private fun saveAlerts(ctx: Context, list: List<Alert>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("place", it.place).put("text", it.text)) }
        sp(ctx).edit().putString(ALERTS, a.toString()).apply()
    }

    fun placeWord(p: String) = when (p) { "בית" -> "הביתה"; else -> "ל$p" }

    // ───── פקודות ─────

    private val ADD = Regex(
        "^(?:תזכיר לי |תזכירי לי |תזכורת )?(?:כש|ש)(?:אגיע|אני מגיע|אני אגיע|נגיע|אהיה|אני אהיה|אני בא)\\s+(הביתה|לבית|בבית|ל\\S+|ב\\S+)(?:\\s+(?:תזכיר לי|תזכירי לי|להזכיר לי))?\\s*(?:ש|את )?(.+)$",
    )
    private val SAVE = Regex("^(?:תשמור|שמור|תזכור|תשמרי)(?: את)? (?:המקום הזה|המיקום הזה|המיקום|המקום|כאן|פה)(?: בתור| בשם| כ)?\\s*(.+)$")
    private val THIS_IS = Regex("^(?:זה|זאת|פה זה|כאן זה) (הסניף|העבודה|הבית|החנות|המשרד)$")

    suspend fun command(t: String, ctx: Context): String? {
        val a = Persona.addr(ctx)
        // "תזכיר לי כשאגיע לסניף לבדוק את הקופה" / "כשאגיע הביתה תזכיר לי לתלות כביסה"
        ADD.find(t)?.let { m ->
            val raw = m.groupValues[1]
            val place = canon(if (raw.startsWith("ב") && raw != "בית") raw.drop(1) else raw)
            val text = m.groupValues[2].trim()
            if (text.length < 2) return "מה להזכיר לך כשתגיע ${placeWord(place)}?"
            val where = withContext(Dispatchers.IO) { resolve(ctx, place) }
            saveAlerts(ctx, alerts(ctx) + Alert(System.currentTimeMillis(), place, text))
            return if (where != null) "רשמתי$a. כשתגיע ${placeWord(place)} – אזכיר לך: $text."
            else "רשמתי: $text. אבל אני עוד לא יודע איפה ה$place. כשתהיה שם, אמור: תשמור את המקום הזה בתור $place."
        }
        SAVE.find(t)?.let { m ->
            val name = canon(m.groupValues[1])
            if (name.isBlank()) return null
            return if (saveHere(ctx, name)) "שמרתי את המיקום הזה בתור $name$a." else "אין לי מיקום כרגע. צריך לאשר מיקום בהגדרות, ולפתוח מפות לרגע."
        }
        THIS_IS.find(t)?.let { m ->
            val name = canon(m.groupValues[1])
            return if (saveHere(ctx, name)) "רשמתי: כאן זה ה$name." else "אין לי מיקום כרגע."
        }
        if (t.contains("תזכורות") && (t.contains("למקום") || t.contains("כשאגיע") || t.contains("לפי מקום"))) {
            val l = alerts(ctx)
            return if (l.isEmpty()) "אין תזכורות לפי מקום." else "תזכורות לפי מקום: " + l.joinToString(". ") { "${placeWord(it.place)}: ${it.text}" } + "."
        }
        return null
    }

    // ───── הגעה ─────

    private fun near(l: Location, p: Pair<Double, Double>): Boolean {
        val r = FloatArray(1)
        Location.distanceBetween(l.latitude, l.longitude, p.first, p.second, r)
        return r[0] <= RADIUS_M
    }

    /** ניתוק מהרכב = הגעה. רץ ב-thread (רשת לכתובות שלא נשמרו). */
    fun onArrive(ctx: Context) {
        val l = Places.current(ctx) ?: return
        if (System.currentTimeMillis() - l.time > 15 * 60_000L) return
        val names = (alerts(ctx).map { it.place } + listOf("בית", "עבודה", "סניף") + saved(ctx).map { it.name }).distinct()
        val here = names.firstOrNull { n -> resolve(ctx, n)?.let { near(l, it) } == true } ?: return
        val workish = here == "עבודה" || here == "סניף"
        val due = alerts(ctx).filter { it.place == here || (workish && (it.place == "עבודה" || it.place == "סניף")) }
        val parts = mutableListOf<String>()
        if (due.isNotEmpty()) {
            saveAlerts(ctx, alerts(ctx).filter { a -> due.none { it.id == a.id } })
            parts += (if (due.size == 1) "תזכורת: " else "תזכורות: ") + Lists.joinHe(due.map { it.text }) + "."
        }
        if (workish) {
            val key = "arrive_tasks_" + Tasks.dayKey(0)
            if (!sp(ctx).getBoolean(key, false)) {
                sp(ctx).edit().putBoolean(key, true).apply()
                Tasks.briefLine(ctx)?.let { parts += it }
            }
        }
        if (parts.isEmpty()) return
        val text = "הגעת ${if (here == "בית") "הביתה" else "ל$here"}${Persona.addr(ctx)}. " + parts.joinToString(" ")
        notify(ctx, text)
        // מגיעים מ-thread רקע → הדיבור (ומצב Compose) רק ב-Main
        if (!Messages.isQuiet(Prefs(ctx))) android.os.Handler(android.os.Looper.getMainLooper()).post { Assistant.get(ctx).say(text) }
        DiagLog.log("📍", text.take(120))
    }

    private fun notify(ctx: Context, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "תזכורות לפי מקום", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle("📍 הגעת")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(7301, n) } catch (e: SecurityException) { }
    }
}

/** זיכרון אישי: "תזכור ש…" → נשמר בטלפון, עוזי וה-AI יודעים את זה. */
object Memory {
    private const val KEY = "memory_v1" // [{id, text}]
    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    data class Fact(val id: Long, val text: String)

    fun all(ctx: Context): List<Fact> = try {
        val a = JSONArray(sp(ctx).getString(KEY, "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Fact(o.getLong("id"), o.getString("text")) } }
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(ctx: Context, l: List<Fact>) {
        val a = JSONArray()
        l.takeLast(100).forEach { a.put(JSONObject().put("id", it.id).put("text", it.text)) }
        sp(ctx).edit().putString(KEY, a.toString()).apply()
    }

    fun add(ctx: Context, text: String): Fact {
        val f = Fact(System.currentTimeMillis(), text.trim().trimEnd('.'))
        save(ctx, all(ctx) + f)
        return f
    }

    private fun words(q: String) = q.split(" ").map { it.removePrefix("ה").removePrefix("ו") }.filter { it.length >= 2 }

    fun search(ctx: Context, q: String): List<Fact> {
        val ws = words(q)
        if (ws.isEmpty()) return emptyList()
        val nq = HebName.norm(q)
        return all(ctx).filter { f -> f.text.contains(q, true) || HebName.norm(f.text).contains(nq) || ws.any { w -> w.length >= 3 && f.text.contains(w, true) } }
    }

    fun remove(ctx: Context, ids: Set<Long>) = save(ctx, all(ctx).filter { it.id !in ids })

    /** ל-system prompt */
    fun promptAddon(ctx: Context?): String {
        val l = ctx?.let { all(it) }.orEmpty()
        if (l.isEmpty()) return ""
        return "- דברים שהמשתמש ביקש שתזכור (השתמש בהם כשרלוונטי): " + l.takeLast(40).joinToString("; ") { it.text } + "."
    }

    private val ADD = Regex("^(?:תזכור|תזכרי|זכור|תרשום בזיכרון|תשמור בזיכרון|תכניס לזיכרון|שמור בזיכרון)(?: לי)?(?: ש| את זה ש|:)?\\s*(.+)$")
    private val ASK = Regex("^(?:מה אתה זוכר|מה את זוכרת|מה זכרת|מה שמרת|מה אתה יודע|מה רשמת)(?: על| לגבי| בקשר ל)\\s*(.+)$")
    private val FORGET = Regex("^(?:תשכח|תשכחי|שכח|תמחק מהזיכרון|מחק מהזיכרון|תוריד מהזיכרון)(?: את)?(?: מה ש| ש)?\\s*(.+)$")

    suspend fun command(t: String, ctx: Context, confirm: suspend (String) -> Boolean): String? {
        val a = Persona.addr(ctx)
        if (t in setOf("מה אתה זוכר", "מה את זוכרת", "מה בזיכרון", "מה שמרת בזיכרון", "מה יש בזיכרון", "מה זכרת")) {
            val l = all(ctx)
            return if (l.isEmpty()) "הזיכרון שלי ריק$a. אמור: תזכור ש, ואז מה." else "אני זוכר ${l.size} דברים: " + l.takeLast(8).joinToString(". ") { it.text } + "."
        }
        // לא לבלבל עם "תזכור את המקום הזה" (מקומות)
        ADD.find(t)?.takeIf { !t.contains("המקום") && !t.contains("המיקום") }?.let { m ->
            val text = m.groupValues[1].trim()
            if (text.length < 3) return "מה לזכור?"
            add(ctx, text)
            return "נרשם בזיכרון$a: $text."
        }
        ASK.find(t)?.let { m ->
            val found = search(ctx, m.groupValues[1])
            if (found.isEmpty()) return null // אולי שאלה כללית – ה-AI יענה
            return found.take(5).joinToString(". ") { it.text } + "."
        }
        FORGET.find(t)?.let { m ->
            val found = search(ctx, m.groupValues[1])
            if (found.isEmpty()) return "לא מצאתי בזיכרון משהו כזה."
            val what = if (found.size == 1) found[0].text else "${found.size} דברים על ${m.groupValues[1]}"
            if (!confirm("לשכוח: $what")) return "בסדר, לא נגעתי."
            remove(ctx, found.map { it.id }.toSet())
            return "נשכח$a."
        }
        return null
    }
}

object RememberTool : AssistantTool {
    override val name = "remember_fact"
    override val description = "שומר בזיכרון האישי עובדה שהמשתמש ביקש לזכור ('תזכור שהספק מגיע בשלישי'). נשמר בטלפון ונכנס לשיחות הבאות."
    override val inputSchema: JSONObject = pObj("fact" to pStr("העובדה, במשפט קצר"), required = listOf("fact"))
    override fun statusText(input: JSONObject) = "שומר בזיכרון…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val f = input.optString("fact").trim()
        if (f.isBlank()) return "מה לזכור?"
        Memory.add(context, f)
        return "נשמר בזיכרון: $f"
    }
}

object PlaceReminderTool : AssistantTool {
    override val name = "place_reminder"
    override val description = "תזכורת לפי מקום – כשהמשתמש יגיע (ניתוק מהרכב שם). place: 'בית' / 'עבודה' / 'סניף' או מקום ששמר."
    override val inputSchema: JSONObject = pObj("place" to pStr("בית / עבודה / סניף / שם מקום"), "text" to pStr("מה להזכיר"), required = listOf("place", "text"))
    override fun statusText(input: JSONObject) = "רושם תזכורת למקום…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val place = PlaceAlerts.canon(input.optString("place"))
        return PlaceAlerts.command("תזכיר לי כשאגיע ${PlaceAlerts.placeWord(place)} ${input.optString("text")}", context)
            ?: "לא הצלחתי לרשום."
    }
}

private fun pObj(vararg props: Pair<String, JSONObject>, required: List<String> = emptyList()): JSONObject {
    val p = JSONObject()
    props.forEach { (k, v) -> p.put(k, v) }
    return JSONObject().put("type", "object").put("properties", p).put("required", JSONArray(required))
}

private fun pStr(desc: String) = JSONObject().put("type", "string").put("description", desc)
