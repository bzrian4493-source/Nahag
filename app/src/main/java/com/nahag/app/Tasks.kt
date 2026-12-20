package com.nahag.app

import com.nahag.app.SafeJson.need
import com.nahag.app.SafeJson.needLong
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * משימות וסדר יום – כמו עוזר אישי:
 * משימה = טקסט + יום (yyyyMMdd, ריק = בלי תאריך) + שעה (אופציונלי, אז גם תזכורת) + חשוב.
 * משימות פתוחות מימים שעברו "עוברות" אוטומטית להיום (מסומנות "מאתמול").
 * נשמר בטלפון בלבד (SharedPreferences `tasks_v1`).
 */
data class Task(
    val id: Long,
    val text: String,
    val day: String,          // yyyyMMdd או ""
    val minute: Int = -1,     // דקה ביום (8:30 = 510), -1 = בלי שעה
    val important: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long = 0,
    val created: Long = System.currentTimeMillis(),
    val reminderId: Int = 0,
    val photo: String = "",       // שם קובץ ב-filesDir/photo_tasks (משימת תמונה מ"תמונות עבודה")
    val photoType: String = "",   // remind|check|send_customer|followup
    val photoNote: String = "",   // הערת מק"ט/מחיר מהתמונה
)

object Tasks {
    private const val KEY = "tasks_v1"

    var version by mutableStateOf(0)
        private set

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    private val DAY = SimpleDateFormat("yyyyMMdd", Locale.US)
    fun dayKey(offset: Int = 0): String = DAY.format(Date(Agenda.dayStart(offset)))
    fun dayKeyOf(ms: Long): String = DAY.format(Date(ms))

    fun all(ctx: Context): List<Task> = SafeJson.load(sp(ctx), KEY) { o ->
        Task(
            o.needLong("id") ?: return@load null, o.need("text") ?: return@load null, o.optString("day"), o.optInt("minute", -1),
            o.optBoolean("important"), o.optBoolean("done"), o.optLong("doneAt"), o.optLong("created"),
            o.optInt("rem"), o.optString("photo"), o.optString("ptype"), o.optString("pnote"),
        )
    }

    private fun save(ctx: Context, list: List<Task>) {
        val arr = JSONArray()
        // שומרים משימות שבוצעו רק 14 יום
        val keepFrom = System.currentTimeMillis() - 14L * 86_400_000L
        // משימה שבוצעה לפני יותר מ-14 יום נמחקת – וגם עותק התמונה שלה
        list.filter { it.done && it.doneAt <= keepFrom && it.photo.isNotEmpty() }
            .forEach { runCatching { java.io.File(PhotoTasks.dir(ctx), it.photo).delete() } }
        list.filter { !it.done || it.doneAt > keepFrom }.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("text", it.text).put("day", it.day).put("minute", it.minute)
                    .put("important", it.important).put("done", it.done).put("doneAt", it.doneAt)
                    .put("created", it.created).put("rem", it.reminderId)
                    .put("photo", it.photo).put("ptype", it.photoType).put("pnote", it.photoNote)
            )
        }
        sp(ctx).edit().putString(KEY, arr.toString()).apply()
        version++
        MicWidget.refresh(ctx)
    }

    /** האם המשימה "של היום": היום, או פתוחה מיום שעבר (עוברת אוטומטית) */
    private fun isToday(t: Task, today: String) = t.day == today || (!t.done && t.day.isNotEmpty() && t.day < today)

    fun overdue(t: Task) = !t.done && t.day.isNotEmpty() && t.day < dayKey(0)

    private val ORDER = compareBy<Task>({ !it.important }, { if (it.minute < 0) 9999 else it.minute }, { it.created })

    fun today(ctx: Context): List<Task> { val d = dayKey(0); return all(ctx).filter { isToday(it, d) }.sortedWith(ORDER) }
    fun openToday(ctx: Context) = today(ctx).filter { !it.done }
    fun forDay(ctx: Context, key: String) = all(ctx).filter { it.day == key }.sortedWith(ORDER)
    fun undated(ctx: Context) = all(ctx).filter { it.day.isEmpty() && !it.done }.sortedWith(ORDER)
    fun later(ctx: Context): List<Task> {
        val tomorrow = dayKey(1)
        return all(ctx).filter { !it.done && it.day > tomorrow }.sortedWith(compareBy<Task>({ it.day }).then(ORDER))
    }

    fun add(ctx: Context, text: String, day: String, minute: Int = -1, important: Boolean = false): Task {
        var remId = 0
        if (minute >= 0 && day.isNotEmpty()) {
            val at = atMillis(day, minute)
            if (at > System.currentTimeMillis()) remId = Reminders.add(ctx, text, at).id
        }
        val t = Task(System.currentTimeMillis(), text.trim().trimEnd('.', ','), day, minute, important, reminderId = remId)
        save(ctx, all(ctx) + t)
        return t
    }

    /** משימת תמונה מ"תמונות עבודה" – כמו add, עם קובץ תמונה פרטי מצורף */
    fun addPhoto(ctx: Context, text: String, day: String, minute: Int, photo: String, photoType: String, photoNote: String): Task {
        var remId = 0
        if (minute >= 0 && day.isNotEmpty()) {
            val at = atMillis(day, minute)
            if (at > System.currentTimeMillis()) remId = Reminders.add(ctx, text, at).id
        }
        val t = Task(
            System.currentTimeMillis(), text.trim(), day, minute, reminderId = remId,
            photo = photo, photoType = photoType, photoNote = photoNote,
        )
        save(ctx, all(ctx) + t)
        return t
    }

    /** משימות תמונה פתוחות של היום (כולל מאתמול) – לכרטיס במסך הבית */
    fun openPhotoToday(ctx: Context): List<Task> = openToday(ctx).filter { it.photo.isNotEmpty() }

    fun photoFile(ctx: Context, t: Task): java.io.File? =
        t.photo.takeIf { it.isNotEmpty() }?.let { java.io.File(PhotoTasks.dir(ctx), it) }?.takeIf { it.exists() }

    fun setDone(ctx: Context, id: Long, done: Boolean) {
        if (done) all(ctx).firstOrNull { it.id == id }?.reminderId?.takeIf { it != 0 }?.let { Reminders.remove(ctx, it) }
        save(ctx, all(ctx).map { if (it.id == id) it.copy(done = done, doneAt = if (done) System.currentTimeMillis() else 0) else it })
    }

    fun toggleImportant(ctx: Context, id: Long) = save(ctx, all(ctx).map { if (it.id == id) it.copy(important = !it.important) else it })

    fun remove(ctx: Context, id: Long) {
        val t = all(ctx).firstOrNull { it.id == id }
        t?.reminderId?.takeIf { it != 0 }?.let { Reminders.remove(ctx, it) }
        // מחיקת משימה מוחקת גם את עותק התמונה (סגירה ב"בוצע" שומרת אותו עד ניקוי 14 הימים)
        t?.photo?.takeIf { it.isNotEmpty() }?.let { runCatching { java.io.File(PhotoTasks.dir(ctx), it).delete() } }
        save(ctx, all(ctx).filter { it.id != id })
    }

    /** הזזה ליום אחר – גם התזכורת שלה זזה לאותה שעה ביום החדש */
    fun moveTo(ctx: Context, id: Long, day: String) {
        save(ctx, all(ctx).map { t ->
            if (t.id != id) return@map t
            var rem = t.reminderId
            if (rem != 0) {
                Reminders.remove(ctx, rem)
                rem = 0
                val at = if (t.minute >= 0 && day.isNotEmpty()) atMillis(day, t.minute) else 0L
                if (at > System.currentTimeMillis()) rem = Reminders.add(ctx, t.text, at).id
            }
            t.copy(day = day, reminderId = rem)
        })
    }

    /** חיפוש משימה פתוחה לפי מילים ("ספירת מזומן", "מזומן") */
    fun find(ctx: Context, query: String, includeDone: Boolean = false): Task? {
        val q = query.trim().removePrefix("את ").removePrefix("ה").trim()
        if (q.length < 2) return null
        val list = all(ctx).filter { includeDone || !it.done }
        val nq = HebName.norm(q)
        return list.firstOrNull { it.text.equals(q, true) }
            ?: list.firstOrNull { it.text.contains(q, true) || q.contains(it.text, true) }
            ?: list.firstOrNull { HebName.norm(it.text).contains(nq) }
            ?: list.firstOrNull { t -> q.split(" ").filter { it.length >= 3 }.any { w -> t.text.contains(w, true) } }
    }

    fun atMillis(day: String, minute: Int): Long = try {
        val c = Calendar.getInstance().apply { time = DAY.parse(day)!! }
        c.set(Calendar.HOUR_OF_DAY, minute / 60); c.set(Calendar.MINUTE, minute % 60)
        c.timeInMillis
    } catch (e: Exception) {
        0L
    }

    fun hm(minute: Int) = "%d:%02d".format(minute / 60, minute % 60)

    fun dayName(day: String): String = when (day) {
        "" -> "בלי תאריך"
        dayKey(0) -> "היום"
        dayKey(1) -> "מחר"
        else -> try {
            Agenda.dayWord(DAY.parse(day)!!.time)
        } catch (e: Exception) {
            day
        }
    }

    fun label(t: Task): String = (if (t.minute >= 0) "ב-${hm(t.minute)} " else "") + t.text + (if (t.important) " (חשוב)" else "")

    // ───── טקסט להקראה ─────

    fun speakDay(ctx: Context, offset: Int): String {
        val list = if (offset == 0) openToday(ctx) else forDay(ctx, dayKey(offset)).filter { !it.done }
        val word = if (offset == 0) "היום" else if (offset == 1) "מחר" else dayName(dayKey(offset))
        if (list.isEmpty()) {
            val doneToday = if (offset == 0) today(ctx).count { it.done } else 0
            return if (doneToday > 0) "סיימת את כל המשימות של היום – $doneToday בוצעו. כל הכבוד!" else "אין משימות $word."
        }
        val head = if (list.size == 1) "יש משימה אחת $word" else "יש ${list.size} משימות $word"
        val items = list.take(7).joinToString(". ") { label(it) + if (overdue(it)) " (מאתמול)" else "" }
        val more = if (list.size > 7) ". ועוד ${list.size - 7}" else ""
        return "$head: $items$more."
    }

    /** שורה לסיכום בוקר / "מה יש לי היום" */
    fun briefLine(ctx: Context): String? {
        val open = openToday(ctx)
        if (open.isEmpty()) return null
        val first = open.firstOrNull { it.important } ?: open.first()
        return (if (open.size == 1) "משימה להיום: ${label(first)}." else "${open.size} משימות להיום, הראשונה: ${label(first)}.") +
            (open.count { overdue(it) }.takeIf { it > 0 }?.let { " $it מהן מאתמול." } ?: "")
    }

    /** סיכום ערב: כמה בוצעו ומה נשאר */
    fun eveningLine(ctx: Context): String? {
        val t = today(ctx)
        if (t.isEmpty()) return null
        val done = t.count { it.done }
        val left = t.filter { !it.done }
        return if (left.isEmpty()) "סיימת היום את כל $done המשימות. כל הכבוד!"
        else "היום סיימת $done מתוך ${t.size} משימות. נשארו: ${Lists.joinHe(left.take(4).map { it.text })} – הן יעברו למחר."
    }

    /** סדר יום מלא: יומן + תזכורות + משימות, לפי שעה */
    fun dayPlan(ctx: Context, offset: Int): String {
        val from = if (offset == 0) System.currentTimeMillis() else Agenda.dayStart(offset)
        val to = Agenda.dayStart(offset + 1)
        val items = mutableListOf<Pair<Int, String>>()
        Agenda.events(ctx, Agenda.dayStart(offset), to).filter { it.allDay || it.end > from }.forEach { e ->
            items += (if (e.allDay) -1 else minuteOf(e.begin)) to (if (e.allDay) "${e.title} (כל היום)" else "ב-${Agenda.hm(e.begin)} ${e.title}")
        }
        val taskIds = (if (offset == 0) openToday(ctx) else forDay(ctx, dayKey(offset)).filter { !it.done })
        val remIds = taskIds.map { it.reminderId }.toSet()
        Reminders.list(ctx).filter { it.at in from until to && it.id !in remIds }.forEach { r ->
            items += minuteOf(r.at) to "ב-${Agenda.hm(r.at)} תזכורת: ${r.text}"
        }
        val untimed = mutableListOf<String>()
        taskIds.forEach { t ->
            if (t.minute >= 0) items += t.minute to "ב-${hm(t.minute)} ${t.text}" + (if (t.important) " (חשוב)" else "")
            else untimed += t.text + (if (t.important) " (חשוב)" else "")
        }
        val word = if (offset == 0) "היום" else if (offset == 1) "מחר" else dayName(dayKey(offset))
        if (items.isEmpty() && untimed.isEmpty()) return "$word הלוח שלך פנוי – אין פגישות, תזכורות או משימות."
        val sb = StringBuilder("סדר היום $word: ")
        sb.append(items.sortedBy { it.first }.joinToString(". ") { it.second })
        if (untimed.isNotEmpty()) {
            if (items.isNotEmpty()) sb.append(". ")
            sb.append("משימות בלי שעה: ").append(Lists.joinHe(untimed.take(6)))
        }
        return sb.append(".").toString()
    }

    private fun minuteOf(ms: Long): Int = Calendar.getInstance().apply { timeInMillis = ms }.let {
        it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE)
    }

    // ───── ניתוח טקסט בעברית: יום / שעה / חשוב ─────

    data class Parsed(val text: String, val day: String, val minute: Int, val important: Boolean)

    private val WEEKDAYS = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")

    /** "למחר בשמונה להתקשר לבנק, חשוב" → (להתקשר לבנק, מחר, 8:00, חשוב) */
    fun parse(raw: String, defaultDay: String = dayKey(0)): Parsed {
        var s = " " + raw.trim() + " "
        var important = false
        for (w in listOf(" דחוף ", " חשוב ", " חשובה ", " דחופה ", " בעדיפות ", ", חשוב", ", דחוף")) {
            if (s.contains(w)) { important = true; s = s.replace(w, " ") }
        }
        var day: String? = null
        when {
            Regex(" (?:ל|ב)?מחרתיים ").containsMatchIn(s) -> { day = dayKey(2); s = s.replace(Regex(" (?:ל|ב)?מחרתיים "), " ") }
            Regex(" (?:ל|עד )?מחר ").containsMatchIn(s) -> { day = dayKey(1); s = s.replace(Regex(" (?:ל|עד )?מחר "), " ") }
            Regex(" (?:ל|עד )?היום ").containsMatchIn(s) -> { day = dayKey(0); s = s.replace(Regex(" (?:ל|עד )?היום "), " ") }
            Regex(" (?:בלי תאריך|מתישהו|כשיהיה זמן) ").containsMatchIn(s) -> { day = ""; s = s.replace(Regex(" (?:בלי תאריך|מתישהו|כשיהיה זמן) "), " ") }
            else -> {
                val m = Regex(" (?:ל|ב|עד )?יום (ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת) ").find(s)
                    ?: Regex(" (?:ל|ב)(ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת) ").find(s)
                if (m != null) {
                    val target = WEEKDAYS.indexOf(m.groupValues[1]) + 1 // Calendar.SUNDAY = 1
                    val now = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                    var diff = (target - now + 7) % 7
                    if (diff == 0) diff = 7
                    day = dayKey(diff)
                    s = s.replace(m.value, " ")
                }
            }
        }
        // שעה: "בשמונה", "בשמונה וחצי", "ב-14:30", "בשעה 3"
        var minute = -1
        val hasTime = Regex(" (?:בשעה |ב-?)(\\d{1,2}(:\\d{2})?|אחת|שתיים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|אחת עשרה|שתים עשרה)").containsMatchIn(s)
        if (hasTime) {
            HebrewTime.parse(s)?.let { p ->
                val c = Calendar.getInstance().apply { timeInMillis = p.at }
                minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
                if (day == null) day = dayKeyOf(p.at)
                s = " " + p.rest + " "
            }
        }
        val text = s.replace(Regex("\\s+"), " ").trim().removePrefix(":").removePrefix("את ").trim()
        return Parsed(text, day ?: defaultDay, minute, important)
    }
}

// ───────────── כלים ל-AI ─────────────

private fun tObj(vararg props: Pair<String, JSONObject>, required: List<String> = emptyList()): JSONObject {
    val p = JSONObject()
    props.forEach { p.put(it.first, it.second) }
    return JSONObject().put("type", "object").put("properties", p).apply {
        if (required.isNotEmpty()) put("required", JSONArray(required))
    }
}

private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)

object AddTaskTool : AssistantTool {
    override val name = "add_task"
    override val description = "מוסיף משימה לרשימת המשימות (סדר היום). when: 'היום' / 'מחר' / 'ביום חמישי' / 'בלי תאריך'; " +
        "time אופציונלי ('בשמונה וחצי', '14:00') – אז גם תזכורת. important = חשוב/דחוף."
    override val inputSchema: JSONObject = tObj(
        "text" to str("המשימה עצמה, קצר"),
        "when" to str("היום / מחר / ביום X / בלי תאריך. ברירת מחדל: היום"),
        "time" to str("שעה, אם נאמרה"),
        "important" to JSONObject().put("type", "boolean"),
        required = listOf("text"),
    )
    override fun statusText(input: JSONObject) = "מוסיף משימה…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val p = Tasks.parse(
            input.optString("text") + " " + input.optString("when") + " " + input.optString("time").let { if (it.isBlank()) "" else "ב" + it.trim().removePrefix("ב") },
        )
        if (p.text.isBlank()) return "מה המשימה?"
        val t = Tasks.add(context, p.text, p.day, p.minute, p.important || input.optBoolean("important"))
        return "הוספתי ל${Tasks.dayName(t.day).let { if (it == "בלי תאריך") "רשימה בלי תאריך" else it }}: ${Tasks.label(t)}." +
            if (t.reminderId != 0) " אזכיר לך בזמן." else ""
    }
}

object ListTasksTool : AssistantTool {
    override val name = "list_tasks"
    override val description = "המשימות הפתוחות: day = 'היום' (כולל מה שנשאר מאתמול) / 'מחר' / 'הכל'."
    override val inputSchema: JSONObject = tObj("day" to str("היום / מחר / הכל"))
    override fun statusText(input: JSONObject) = "בודק משימות…"
    override suspend fun run(input: JSONObject, context: Context): String = when (input.optString("day")) {
        "מחר" -> Tasks.speakDay(context, 1)
        "הכל" -> {
            val all = Tasks.all(context).filter { !it.done }
            if (all.isEmpty()) "אין משימות פתוחות."
            else "יש ${all.size} משימות פתוחות: " + all.take(10).joinToString(". ") { Tasks.dayName(it.day) + ": " + Tasks.label(it) } + "."
        }
        else -> Tasks.speakDay(context, 0)
    }
}

object CompleteTaskTool : AssistantTool {
    override val name = "complete_task"
    override val description = "מסמן משימה כבוצעה לפי מילים מתוכה ('ספירת מזומן')."
    override val inputSchema: JSONObject = tObj("query" to str("מילים מהמשימה"), required = listOf("query"))
    override suspend fun run(input: JSONObject, context: Context): String {
        val t = Tasks.find(context, input.optString("query")) ?: return "לא מצאתי משימה כזאת."
        Tasks.setDone(context, t.id, true)
        val left = Tasks.openToday(context).size
        return "סימנתי: ${t.text} – בוצע. " + if (left == 0) "סיימת את כל המשימות של היום!" else "נשארו $left להיום."
    }
}

object MoveTaskTool : AssistantTool {
    override val name = "move_task"
    override val description = "מעביר משימה ליום אחר ('תעביר את X למחר')."
    override val inputSchema: JSONObject = tObj("query" to str("מילים מהמשימה"), "when" to str("מחר / ביום X / היום"), required = listOf("query", "when"))
    override suspend fun run(input: JSONObject, context: Context): String {
        val t = Tasks.find(context, input.optString("query")) ?: return "לא מצאתי משימה כזאת."
        val day = Tasks.parse("x " + input.optString("when")).day
        Tasks.moveTo(context, t.id, day)
        return "העברתי את \"${t.text}\" ל${Tasks.dayName(day)}."
    }
}

object DeleteTaskTool : AssistantTool {
    override val name = "delete_task"
    override val description = "מוחק משימה. דורש אישור קולי."
    override val inputSchema: JSONObject = tObj("query" to str("מילים מהמשימה"), required = listOf("query"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val t = App.ctx?.let { Tasks.find(it, input.optString("query"), includeDone = true) }
        return "למחוק את המשימה ${t?.text ?: input.optString("query")}"
    }
    override suspend fun run(input: JSONObject, context: Context): String {
        val t = Tasks.find(context, input.optString("query"), includeDone = true) ?: return "לא מצאתי משימה כזאת."
        Tasks.remove(context, t.id)
        return "מחקתי: ${t.text}."
    }
}

object DayPlanTool : AssistantTool {
    override val name = "day_plan"
    override val description = "סדר היום המלא לפי שעות: פגישות ביומן + תזכורות + משימות. day = היום / מחר."
    override val inputSchema: JSONObject = tObj("day" to str("היום / מחר"))
    override fun statusText(input: JSONObject) = "מכין סדר יום…"
    override suspend fun run(input: JSONObject, context: Context): String =
        Tasks.dayPlan(context, if (input.optString("day") == "מחר") 1 else 0)
}
