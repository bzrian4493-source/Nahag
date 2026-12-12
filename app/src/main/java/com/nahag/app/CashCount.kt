package com.nahag.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** מספרים בעברית בדיבור: "שלוש", "חמש עשרה", "שלוש מאות וחמישים", "אלפיים", "1,250" */
object HebNum {
    private val UNITS = mapOf(
        "אפס" to 0, "אחד" to 1, "אחת" to 1, "שניים" to 2, "שנים" to 2, "שתיים" to 2, "שתים" to 2, "שני" to 2, "שתי" to 2,
        "שלוש" to 3, "שלושה" to 3, "שלושת" to 3, "ארבע" to 4, "ארבעה" to 4, "ארבעת" to 4,
        "חמש" to 5, "חמישה" to 5, "חמשת" to 5, "שש" to 6, "שישה" to 6, "ששת" to 6,
        "שבע" to 7, "שבעה" to 7, "שבעת" to 7, "שמונה" to 8, "שמונת" to 8, "תשע" to 9, "תשעה" to 9, "תשעת" to 9,
        "עשר" to 10, "עשרה" to 10, "עשרת" to 10,
        "עשרים" to 20, "שלושים" to 30, "ארבעים" to 40, "חמישים" to 50, "שישים" to 60, "שבעים" to 70, "שמונים" to 80, "תשעים" to 90,
        "מאה" to 100, "מאתיים" to 200, "אלפיים" to 2000,
    )

    /** האם המילה (אולי עם ו' בהתחלה) היא חלק ממספר */
    fun isNumWord(w: String): Boolean = value(w) != null || bare(w) in setOf("מאות", "אלף", "אלפים", "אלפי")

    private fun bare(w: String): String = if (w.length > 1 && w.startsWith("ו") && (UNITS.containsKey(w.drop(1)) ||
            w.drop(1) in setOf("מאות", "אלף", "אלפים") || w.drop(1).replace(",", "").toDoubleOrNull() != null)) w.drop(1) else w

    private fun value(w: String): Double? {
        val b = bare(w)
        b.replace(",", "").toDoubleOrNull()?.let { return it }
        return UNITS[b]?.toDouble()
    }

    /** מילים רצופות → מספר. null אם אין מספר */
    fun parse(words: List<String>): Double? {
        if (words.isEmpty()) return null
        var total = 0.0
        var cur = 0.0
        var any = false
        for (w in words) {
            val b = bare(w)
            when {
                b == "מאות" -> { cur = (if (cur == 0.0) 1.0 else cur) * 100; any = true }
                b == "אלף" || b == "אלפים" || b == "אלפי" -> { total += (if (cur == 0.0) 1.0 else cur) * 1000; cur = 0.0; any = true }
                b == "אלפיים" -> { total += 2000; any = true }
                else -> { cur += value(w) ?: return null; any = true }
            }
        }
        return if (any) total + cur else null
    }
}

/**
 * ספירת מזומן בקול: "ספירת מזומן" → "שלוש של מאתיים, חמש של מאה" → "כמה יצא" → "סיים ספירה".
 * נשמר בטלפון (`cash_session`, היסטוריה `cash_history` – 30 אחרונות).
 */
object CashCount {
    data class Item(val count: Double, val denom: Double) {
        val amount get() = count * denom
    }

    private const val SESSION = "cash_session"
    private const val HISTORY = "cash_history"
    private const val MAX_AGE = 3 * 3600_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    /** משתנה בכל שינוי – כדי שמסכים (משקפיים) יתעדכנו */
    var version by mutableStateOf(0)
        private set

    /** הספירה הפתוחה (או null) */
    fun current(ctx: Context): List<Item>? = load(ctx)?.second

    fun fmt(v: Double) = num(v)

    private val DENOM = mapOf(
        "מאתיים" to 200.0, "מאה" to 100.0, "חמישים" to 50.0, "עשרים" to 20.0, "עשר" to 10.0, "עשרה" to 10.0,
        "חמש" to 5.0, "חמישה" to 5.0, "שתיים" to 2.0, "שניים" to 2.0, "שקל" to 1.0, "אחד" to 1.0, "אחת" to 1.0,
        "חצי" to 0.5,
    )
    private val VALID = setOf(200.0, 100.0, 50.0, 20.0, 10.0, 5.0, 2.0, 1.0, 0.5, 0.1)
    private val CONNECT = setOf("של", "כפול", "x", "×", "*", "שטרות", "מטבעות")
    private val SKIP = setOf("שטרות", "שטר", "מטבעות", "מטבע", "של", "שקל", "שקלים", "ש״ח", "שח", "₪", "ועוד", "עוד", "גם", "תוסיף", "לספירה")

    // ───── מצב ─────

    private fun load(ctx: Context): Pair<Long, MutableList<Item>>? {
        val raw = sp(ctx).getString(SESSION, null) ?: return null
        return loadJson(raw)
    }

    private fun loadJson(raw: String): Pair<Long, MutableList<Item>>? = try {
        val o = JSONObject(raw)
        val started = o.getLong("started")
        if (System.currentTimeMillis() - o.optLong("touched", started) > MAX_AGE) null
        else {
            val a = o.getJSONArray("items")
            started to (0 until a.length()).map { a.getJSONObject(it).let { j -> Item(j.getDouble("c"), j.getDouble("d")) } }.toMutableList()
        }
    } catch (e: Exception) {
        null
    }

    private fun save(ctx: Context, started: Long, items: List<Item>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("c", it.count).put("d", it.denom)) }
        sp(ctx).edit().putString(
            SESSION, JSONObject().put("started", started).put("touched", System.currentTimeMillis()).put("items", a).toString(),
        ).apply()
        version++
    }

    private fun clear(ctx: Context) {
        sp(ctx).edit().remove(SESSION).apply()
        version++
    }

    fun active(ctx: Context) = load(ctx) != null

    fun activeLine(ctx: Context): String? = load(ctx)?.let { "ספירת מזומן פתוחה: ${money(it.second.sumOf { i -> i.amount })} עד עכשיו." }

    // ───── טקסט ─────

    fun money(v: Double): String {
        val whole = v.toLong()
        val agorot = Math.round((v - whole) * 100)
        val s = String.format(Locale.US, "%,d", whole)
        return if (agorot == 0L) "$s שקל" else "$s שקל ו-$agorot אגורות"
    }

    private fun num(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    private fun breakdown(items: List<Item>): String =
        items.groupBy { it.denom }.toSortedMap(compareByDescending { it })
            .map { (d, l) -> if (d == 1.0 && l.all { it.count == 1.0 }) "${money(l.sumOf { it.amount })} בודדים" else "${num(l.sumOf { it.count })} של ${num(d)}" }
            .joinToString(", ")

    // ───── פענוח ─────

    /** "שלוש של מאתיים וחמש של מאה" → [(3,200),(5,100)]. סכום בודד ("ועוד 350") → (1, 350). null = לא ספירה */
    fun parseItems(text: String): List<Item>? {
        val words = text.replace(Regex("(\\d)\\s*[x×*]\\s*(\\d)"), "$1 x $2").replace(Regex("[,،;]\\s"), " ").split(" ").filter { it.isNotBlank() }
        val out = mutableListOf<Item>()
        var i = 0
        var pending = mutableListOf<String>()
        while (i < words.size) {
            val w = words[i]
            if (w in CONNECT) {
                // הכמות = המספר שלפני; הערך = המילה הבאה (אחרי "שטרות"/"של")
                var j = i + 1
                while (j < words.size && words[j] in setOf("של", "שטרות", "מטבעות", "שטר")) j++
                if (j >= words.size) return null
                val count = HebNum.parse(pending) ?: return null
                val dw = words[j].removePrefix("ה")
                val denom = dw.replace(",", "").toDoubleOrNull() ?: DENOM[dw] ?: DENOM[words[j]] ?: return null
                if (denom !in VALID || count <= 0) return null
                out += Item(count, denom)
                pending = mutableListOf()
                i = j + 1
                // "שקל"/"שקלים" אחרי הערך
                while (i < words.size && words[i] in setOf("שקל", "שקלים", "ש״ח", "שח", "₪")) i++
                continue
            }
            if (HebNum.isNumWord(w)) pending += w
            else if (w !in SKIP) return null
            i++
        }
        if (pending.isNotEmpty()) {
            val v = HebNum.parse(pending) ?: return null
            out += Item(1.0, v)
        }
        return out.ifEmpty { null }
    }

    // ───── פקודות ─────

    private val START = Regex("^(?:תתחיל |נתחיל |התחל |תפתח |פתח )?(?:ספירת מזומן|ספירת קופה|ספירת כסף|ספירה חדשה|ספירת הקופה|לספור כסף|לספור מזומן|לספור את הקופה)(?: חדשה)?$")
    private val END = Regex("^(?:סיים|סיום|תסיים|סגור|תסגור|סיימתי|גמרתי|זהו סיימתי)(?: את)?(?: ה)? ?(?:ספירה|הספירה|לספור|ספירת מזומן|ספירת הקופה|ספירת קופה)?$")
    private val TOTAL = setOf("כמה יצא", "כמה יש", "מה הסכום", "כמה זה", "סיכום ביניים", "כמה עד עכשיו", "מה יצא", "כמה ספרנו", "תקריא את הספירה")
    private val UNDO = Regex("^(?:טעות|תמחק את האחרון|מחק את האחרון|בטל את האחרון|תבטל את האחרון|תוריד את האחרון|לא נכון)$")
    private val LAST = Regex("(?:מה|כמה) (?:הייתה|היה|יצא ב)ה?ספירה האחרונה|(?:מה|כמה) יצא בספירה הקודמת|הספירה האחרונה")

    /** null = לא פקודת ספירה. second = להמשיך להקשיב */
    fun command(raw: String, ctx: Context): Pair<String, Boolean>? {
        // "1,250" → "1250" לפני שמורידים סימני פיסוק
        val t = raw.replace(Regex("(\\d),(\\d{3})"), "$1$2").replace(",", " ").replace(Regex("[?!.״\"'״]"), " ")
            .replace(Regex("\\s+"), " ").trim().lowercase()
        if (t.isEmpty()) return null
        val a = Persona.addr(ctx)
        if (START.matches(t)) {
            save(ctx, System.currentTimeMillis(), emptyList())
            return "מתחיל ספירה$a. אמור למשל: שלוש של מאתיים. בסוף אמור: סיים ספירה." to true
        }
        if (LAST.containsMatchIn(t)) return lastText(ctx) to false

        val s = load(ctx)
        if (s != null) {
            val (started, items) = s
            if (END.matches(t) || t == "סיימתי" || t == "זהו") return finish(ctx, started, items) to false
            if (t in TOTAL || t.startsWith("כמה יצא")) {
                return (if (items.isEmpty()) "עדיין לא ספרנו כלום." else "עד עכשיו ${money(items.sumOf { it.amount })}: ${breakdown(items)}.") to true
            }
            if (UNDO.matches(t)) {
                if (items.isEmpty()) return "אין מה למחוק." to true
                val r = items.removeAt(items.size - 1)
                save(ctx, started, items)
                return "מחקתי ${num(r.count)} של ${num(r.denom)}. סך הכל ${money(items.sumOf { it.amount })}." to true
            }
            if (t in setOf("בטל ספירה", "תבטל את הספירה", "תמחק את הספירה", "בטל את הספירה")) {
                clear(ctx); return "הספירה בוטלה." to false
            }
            parseItems(t.removePrefix("תוסיף ").removePrefix("ועוד ").removePrefix("עוד "))?.let { add ->
                items += add
                save(ctx, started, items)
                val added = add.joinToString(", ") { if (it.count == 1.0) money(it.amount) else "${num(it.count)} של ${num(it.denom)}" }
                return "$added. סך הכל ${money(items.sumOf { it.amount })}." to true
            }
            return null
        }
        // בלי ספירה פתוחה: משפט שמתחיל במספר וכולו ספירה ("שלוש של מאתיים חמש של מאה") – פותח ספירה לבד
        val first = t.substringBefore(" ")
        if (HebNum.isNumWord(first) && t.contains(" של ")) {
            parseItems(t)?.takeIf { l -> l.any { it.count != 1.0 } }?.let { add ->
                save(ctx, System.currentTimeMillis(), add)
                return "פתחתי ספירה$a. סך הכל ${money(add.sumOf { it.amount })}. אפשר להמשיך." to true
            }
        }
        return null
    }

    private fun finish(ctx: Context, started: Long, items: List<Item>): String {
        clear(ctx)
        if (items.isEmpty()) return "הספירה נסגרה בלי סכומים."
        val total = items.sumOf { it.amount }
        val h = try { JSONArray(sp(ctx).getString(HISTORY, "[]")) } catch (e: Exception) { JSONArray() }
        val n = JSONArray().put(JSONObject().put("time", System.currentTimeMillis()).put("total", total).put("text", breakdown(items)))
        for (i in 0 until minOf(h.length(), 29)) n.put(h.get(i))
        sp(ctx).edit().putString(HISTORY, n.toString()).apply()
        // משימה פתוחה "ספירת מזומן" → בוצע
        val task = Tasks.find(ctx, "ספירת מזומן") ?: Tasks.find(ctx, "מזומן")
        task?.let { Tasks.setDone(ctx, it.id, true) }
        return "ספירה הושלמה: ${money(total)}. ${breakdown(items)}. שמרתי" + (if (task != null) ", וסימנתי את המשימה ${task.text} כבוצעה." else ".")
    }

    fun lastText(ctx: Context): String = try {
        val o = JSONArray(sp(ctx).getString(HISTORY, "[]")).getJSONObject(0)
        val at = SimpleDateFormat("d/M בשעה HH:mm", Locale("he", "IL")).format(Date(o.getLong("time")))
        "הספירה האחרונה, $at: ${money(o.getDouble("total"))}. ${o.optString("text")}."
    } catch (e: Exception) {
        "עוד אין ספירות שמורות."
    }

    /** ל-UI: היסטוריה (זמן, סכום, פירוט) */
    fun history(ctx: Context): List<Triple<Long, Double, String>> = try {
        val a = JSONArray(sp(ctx).getString(HISTORY, "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Triple(o.getLong("time"), o.getDouble("total"), o.optString("text")) } }
    } catch (e: Exception) {
        emptyList()
    }
}
