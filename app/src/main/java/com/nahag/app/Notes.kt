package com.nahag.app

import com.nahag.app.SafeJson.need
import com.nahag.app.SafeJson.needLong
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

// ───────────── פתקים ורשימת קניות (נשמרים בטלפון בלבד) ─────────────

enum class ListKind(val key: String, val title: String) {
    SHOPPING("shopping", "רשימת הקניות"),
    NOTES("notes", "הפתקים");

    companion object {
        fun of(s: String?): ListKind = if ((s ?: "").trim().lowercase() in setOf("notes", "note", "פתקים", "פתק")) NOTES else SHOPPING
    }
}

data class ListItem(val id: Long, val kind: ListKind, val text: String, val done: Boolean, val created: Long)

object Lists {
    private const val PREFS = "nahag"
    private const val KEY = "lists_v1"

    /** משתנה בכל שינוי – כדי שהמסך יתעדכן */
    var version by mutableStateOf(0)
        private set

    fun all(ctx: Context): List<ListItem> {
        return SafeJson.load(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE), KEY) { o ->
            ListItem(
                o.needLong("id") ?: return@load null, ListKind.of(o.optString("kind")), o.need("text") ?: return@load null,
                o.optBoolean("done"), o.optLong("created"),
            )
        }
    }

    fun items(ctx: Context, kind: ListKind): List<ListItem> =
        all(ctx).filter { it.kind == kind }.sortedWith(compareBy<ListItem> { it.done }.thenBy { it.created })

    fun open(ctx: Context, kind: ListKind) = items(ctx, kind).filter { !it.done }

    private fun save(ctx: Context, list: List<ListItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("kind", it.kind.key).put("text", it.text)
                    .put("done", it.done).put("created", it.created)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        version++
    }

    private fun same(a: String, b: String) = a.trim().lowercase() == b.trim().lowercase()

    /** מוסיף פריטים. מחזיר (נוספו, כבר היו). פריט שסומן כנקנה – חוזר לרשימה. */
    fun add(ctx: Context, kind: ListKind, texts: List<String>): Pair<List<String>, List<String>> {
        var list = all(ctx)
        val added = mutableListOf<String>()
        val existed = mutableListOf<String>()
        var t = System.currentTimeMillis()
        for (raw in texts) {
            val text = raw.trim().trimEnd('.', ',')
            if (text.isEmpty()) continue
            val old = if (kind == ListKind.SHOPPING) list.firstOrNull { it.kind == kind && same(it.text, text) } else null
            when {
                old == null -> {
                    list = list + ListItem(t++, kind, text, false, System.currentTimeMillis())
                    added += text
                }
                old.done -> {
                    list = list.map { if (it.id == old.id) it.copy(done = false) else it }
                    added += text
                }
                else -> existed += text
            }
        }
        save(ctx, list)
        return added to existed
    }

    fun setDone(ctx: Context, id: Long, done: Boolean) = save(ctx, all(ctx).map { if (it.id == id) it.copy(done = done) else it })

    fun remove(ctx: Context, id: Long) = save(ctx, all(ctx).filter { it.id != id })

    /** מוחק פריטים שמכילים את המילים. מחזיר את מה שנמחק. */
    fun removeMatching(ctx: Context, kind: ListKind, query: String): List<ListItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val mine = all(ctx).filter { it.kind == kind }
        // קניות: רק פריט זהה ("קניתי חלב" לא מוחק "חלב סויה"), ועותק אחד בכל פעם.
        // פתקים: גם חלק מהטקסט, אבל רק אם יש בדיוק פתק אחד כזה
        val exact = mine.filter { same(it.text, q) || same(it.text.removePrefix("ה"), q.removePrefix("ה")) }.take(1)
        val hits = exact.ifEmpty {
            if (kind != ListKind.NOTES) emptyList()
            else mine.filter { it.text.lowercase().contains(q) }.takeIf { it.size == 1 }.orEmpty()
        }
        if (hits.isNotEmpty()) save(ctx, all(ctx).filter { r -> hits.none { it.id == r.id } })
        return hits
    }

    /** מוחק את כל הרשימה. מחזיר כמה נמחקו. */
    fun clear(ctx: Context, kind: ListKind): Int {
        val n = all(ctx).count { it.kind == kind }
        save(ctx, all(ctx).filter { it.kind != kind })
        return n
    }

    fun clearDone(ctx: Context, kind: ListKind) = save(ctx, all(ctx).filter { !(it.kind == kind && it.done) })

    /** "חלב, לחם וביצים" */
    fun joinHe(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " ו" + items.last()
    }

    /** טקסט להקראה */
    fun speak(ctx: Context, kind: ListKind): String {
        val open = open(ctx, kind)
        return when (kind) {
            ListKind.SHOPPING -> when (open.size) {
                0 -> "רשימת הקניות ריקה."
                1 -> "ברשימת הקניות: ${open[0].text}."
                else -> "ברשימת הקניות ${open.size} פריטים: ${joinHe(open.map { it.text })}."
            }
            ListKind.NOTES -> when (open.size) {
                0 -> "אין פתקים."
                1 -> "יש לך פתק אחד: ${open[0].text}."
                else -> {
                    val last = open.takeLast(8)
                    "יש לך ${open.size} פתקים. " + last.mapIndexed { i, n -> "פתק ${i + 1}: ${n.text}." }.joinToString(" ")
                }
            }
        }
    }

    /** "חלב ולחם וביצים" / "חלב, לחם" → פריטים נפרדים */
    fun splitItems(s: String): List<String> {
        val parts = s.split(Regex("\\s*[,،;]\\s*|\\s+גם\\s+")).flatMap { splitVav(it) }
        return parts.map { it.trim().removePrefix("את ").trim() }.filter { it.isNotEmpty() }
    }

    // מילים שמתחילות ב-ו ולא כדאי לפצל אותן
    private val VAV_WORDS = listOf("ניל", "רדים", "ופל", "יטמינ", "ודקה", "ישקי", "יסקי", "אפלים")

    private fun splitVav(s: String): List<String> {
        val out = mutableListOf<String>()
        val words = s.trim().split(Regex("\\s+"))
        var cur = StringBuilder()
        for ((i, w) in words.withIndex()) {
            val rest = w.removePrefix("ו")
            val split = i > 0 && w.startsWith("ו") && rest.length >= 2 &&
                !rest.startsWith("ו") && VAV_WORDS.none { rest.startsWith(it) }
            if (split) {
                out += cur.toString()
                cur = StringBuilder(rest)
            } else {
                if (cur.isNotEmpty()) cur.append(' ')
                cur.append(w)
            }
        }
        out += cur.toString()
        return out
    }
}

// ───────────── כלים (AI + פקודות מובנות) ─────────────

private fun listProps(vararg p: Pair<String, String>): JSONObject {
    val o = JSONObject()
    p.forEach { (k, d) -> o.put(k, JSONObject().put("type", "string").put("description", d)) }
    return o
}

private const val LIST_DESC = "shopping = רשימת הקניות, notes = פתקים"

object AddToListTool : AssistantTool {
    override val name = "add_to_list"
    override val description = "מוסיף פריטים לרשימת הקניות או פתק חדש. נשמר בטלפון."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", listProps(
            "list" to LIST_DESC,
            "items" to "לקניות: פריטים מופרדים בפסיק ('חלב, לחם'). לפתק: כל הטקסט של הפתק",
        ))
        .put("required", JSONArray().put("list").put("items"))
    override fun statusText(input: JSONObject) = "רושם…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val kind = ListKind.of(input.optString("list"))
        val raw = input.optString("items").trim()
        if (raw.isEmpty()) return "לא נאמר מה לרשום"
        if (kind == ListKind.NOTES) {
            Lists.add(context, kind, listOf(raw))
            return "רשמתי פתק: $raw"
        }
        val (added, existed) = Lists.add(context, kind, Lists.splitItems(raw))
        return buildString {
            if (added.isNotEmpty()) append("הוספתי לרשימת הקניות: ${Lists.joinHe(added)}.")
            if (existed.isNotEmpty()) {
                if (isNotEmpty()) append(" ")
                append("${Lists.joinHe(existed)} כבר ברשימה.")
            }
        }.ifEmpty { "לא נאמר מה לרשום" }
    }
}

object GetListTool : AssistantTool {
    override val name = "get_list"
    override val description = "מחזיר את מה שברשימת הקניות או את הפתקים."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", listProps("list" to LIST_DESC))
    override fun statusText(input: JSONObject) = "בודק ברשימה…"

    override suspend fun run(input: JSONObject, context: Context): String =
        Lists.speak(context, ListKind.of(input.optString("list")))
}

object RemoveFromListTool : AssistantTool {
    override val name = "remove_from_list"
    override val description = "מוחק פריט אחד מרשימת הקניות (למשל אחרי שנקנה) או פתק אחד לפי מילים ממנו."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", listProps("list" to LIST_DESC, "item" to "הפריט או מילים מהפתק"))
        .put("required", JSONArray().put("list").put("item"))
    override fun statusText(input: JSONObject) = "מוחק…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val kind = ListKind.of(input.optString("list"))
        val items = if (kind == ListKind.SHOPPING) Lists.splitItems(input.optString("item")) else listOf(input.optString("item"))
        val removed = items.flatMap { Lists.removeMatching(context, kind, it) }
        if (removed.isEmpty()) {
            val near = Lists.items(context, kind).filter { r -> items.any { q -> q.isNotBlank() && r.text.contains(q.trim(), true) } }
            return if (near.isEmpty()) "לא מצאתי את זה ב${kind.title}"
            else "לא מחקתי. יש ב${kind.title}: ${Lists.joinHe(near.map { it.text })}. אמור את השם המדויק"
        }
        return if (kind == ListKind.NOTES) "מחקתי את הפתק: ${removed.first().text}"
        else "הורדתי מהרשימה: ${Lists.joinHe(removed.map { it.text })}"
    }
}

object ClearListTool : AssistantTool {
    override val name = "clear_list"
    override val description = "מוחק את כל רשימת הקניות או את כל הפתקים."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", listProps("list" to LIST_DESC))
        .put("required", JSONArray().put("list"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String =
        if (ListKind.of(input.optString("list")) == ListKind.NOTES) "למחוק את כל הפתקים" else "לרוקן את רשימת הקניות"
    override fun statusText(input: JSONObject) = "מוחק…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val kind = ListKind.of(input.optString("list"))
        val n = Lists.clear(context, kind)
        return if (n == 0) (if (kind == ListKind.NOTES) "אין פתקים" else "רשימת הקניות כבר ריקה") else if (kind == ListKind.NOTES) "מחקתי את כל הפתקים" else "רשימת הקניות רוקנה"
    }
}
