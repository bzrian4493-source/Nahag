package com.nahag.app

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.util.TimeZone

/**
 * יומן חכם אישי (Time Blocking) על יומן Google נפרד בשם "עוזי" – לא נוגעים ביומן הראשי.
 * הבלוקים הקבועים (עבודה / ילדים) כבר ביומן; עוזי משבץ בתוכם פריטים, מזהיר מהתנגשויות ולא דורס.
 * כל שינוי רק אחרי "כן". אופליין: ספק היומן של אנדרואיד שומר מקומית ומסנכרן לבד – כתיבה אחת, בלי כפילות.
 */
data class Block(
    val id: Long, val title: String, val begin: Long, val end: Long,
    val allDay: Boolean = false, val recurring: Boolean = false,
) {
    /** בלוק רקע (עבודה) – אפשר לשבץ בתוכו */
    val background get() = DayPlan.isBackground(title)
    val kind get() = DayPlan.kindOf(title)
}

/** גישה ליומן "עוזי". מוחלף בבדיקות */
interface CalStore {
    fun available(): Boolean
    fun list(from: Long, to: Long): List<Block>
    fun insert(title: String, begin: Long, end: Long): Long?
    fun move(id: Long, begin: Long, end: Long): Boolean
    fun delete(id: Long): Boolean
}

object DayPlan {
    const val CAL_NAME = "עוזי"
    const val BUFFER_MIN = 10
    private const val MIN = 60_000L

    enum class Kind(val label: String, val color: Long) {
        WORK("עבודה", 0xFFD4AF37), CLIENTS("לקוחות", 0xFFFF9F43), FAMILY("משפחה", 0xFF4CD08A),
        PERSONAL("אישי", 0xFF5AA9FF), REST("מנוחה", 0xFFB48CFF),
    }

    @Volatile var store: ((Context) -> CalStore) = { AndroidCalStore(it.applicationContext) }

    /** "עוזי", "יומן עוזי", "עוזי 🤖", "Uzi" – בלי סימני כיוון/אימוג'י */
    fun isUziName(name: String): Boolean {
        val n = name.replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        return n == "עוזי" || n.split(' ').any { it == "עוזי" || it == "uzi" }
    }

    fun isBackground(title: String) = title.trim().let { it == "עבודה" || it.startsWith("עבודה ") || it.startsWith("משמרת") }

    fun kindOf(title: String): Kind {
        val t = title.trim()
        return when {
            Regex("ילדים|משפחה|אשתי|אמא|אבא|הורים|ילד").containsMatchIn(t) -> Kind.FAMILY
            Regex("לקוח|פגישה עם|הצעת מחיר|התקנה|ביקור").containsMatchIn(t) -> Kind.CLIENTS
            Regex("מנוחה|הפסקה|ארוחה|שינה|ספורט|הליכה").containsMatchIn(t) -> Kind.REST
            Regex("עבודה|משמרת|דוח|סניף|ספירה|ישיבה|מלאי|הזמנ").containsMatchIn(t) -> Kind.WORK
            else -> Kind.PERSONAL
        }
    }

    // ───── לוגיקה טהורה (נבדקת בלי אנדרואיד) ─────

    /** פריטים שתופסים זמן (לא בלוק הרקע ולא יום שלם) */
    fun busy(list: List<Block>) = list.filter { !it.background && !it.allDay }

    /** פריט שמתנגש בטווח (כולל מרווח ביטחון) */
    fun conflict(list: List<Block>, begin: Long, end: Long, ignoreId: Long = -1, buffer: Int = BUFFER_MIN): Block? =
        busy(list).firstOrNull { it.id != ignoreId && it.begin < end + buffer * MIN && it.end > begin - buffer * MIN }

    /** חלון חיפוש לפי חלק היום */
    data class Window(val from: Long, val to: Long)

    /** הזמן הפנוי הראשון בחלון, בקפיצות של רבע שעה, עם מרווח ביטחון */
    fun freeSlot(list: List<Block>, w: Window, minutes: Int, now: Long, ignoreId: Long = -1): Long? {
        var s = maxOf(w.from, roundUp(now + 5 * MIN))
        while (s + minutes * MIN <= w.to) {
            if (conflict(list, s, s + minutes * MIN, ignoreId) == null) return s
            s += 15 * MIN
        }
        return null
    }

    fun roundUp(t: Long): Long = ((t + 15 * MIN - 1) / (15 * MIN)) * (15 * MIN)

    /** "היום צפוף": פריטים בלי מרווח ביניהם, או יותר מדי פריטים */
    fun crowded(list: List<Block>): String? {
        val b = busy(list).sortedBy { it.begin }
        val tight = b.zipWithNext().firstOrNull { (x, y) -> y.begin - x.end < BUFFER_MIN * MIN }
        return when {
            tight != null -> "אין מרווח בין ${tight.first.title} ל${tight.second.title}"
            b.size >= 7 -> "${b.size} פריטים ביום"
            else -> null
        }
    }

    data class When(val day: Int, val from: Int, val to: Int, val exact: Long?, val minutes: Int, val rest: String)

    private val DAYS = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")

    /** "הכנת דוח מחר בבוקר", "לקוח כהן ביום חמישי בעשר לחצי שעה" → יום, חלון (דקות מחצות), שעה מדויקת, משך */
    fun parseWhen(input: String, now: Long): When {
        var s = " " + input.replace(Regex("[?!.,]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        // משך: "שעה להכנת דוח", "הכנת דוח לחצי שעה", "למשך שעתיים"
        var minutes = 60
        val durs = "חצי שעה|רבע שעה|שעה וחצי|שעתיים|שלוש שעות|שעה|(\\d+) דקות"
        fun mins(v: String, n: String) = when (v) {
            "חצי שעה" -> 30; "רבע שעה" -> 15; "שעה וחצי" -> 90; "שעתיים" -> 120; "שלוש שעות" -> 180; "שעה" -> 60
            else -> n.toIntOrNull()?.coerceIn(5, 480) ?: 60
        }
        Regex("^ ($durs) (?:ל|של |בשביל )?").find(s)?.let { m -> minutes = mins(m.groupValues[1], m.groupValues[2]); s = " " + s.substring(m.range.last + 1) }
            ?: Regex(" (?:ל|למשך |של )($durs)(?= )").find(s)?.let { m -> minutes = mins(m.groupValues[1], m.groupValues[2]); s = s.removeRange(m.range) + " " }
        // יום
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        var day = 0
        Regex(" (מחרתיים|מחר|היום)(?= )").find(s)?.let { m ->
            day = when (m.groupValues[1]) { "מחרתיים" -> 2; "מחר" -> 1; else -> 0 }; s = s.removeRange(m.range) + " "
        } ?: Regex(" (?:ב?יום |ב)(${DAYS.joinToString("|")})(?= )").find(s)?.let { m ->
            var d = DAYS.indexOf(m.groupValues[1]) + 1 - cal.get(Calendar.DAY_OF_WEEK)
            if (d <= 0) d += 7
            day = d; s = s.removeRange(m.range) + " "
        }
        // חלק היום
        var from = 9 * 60; var to = 21 * 60
        val part = Regex(" (בבוקר|בצהריים|בצהרים|אחרי הצהריים|אחר הצהריים|אחה\"צ|בערב)(?= )").find(s)
        part?.let {
            when (it.groupValues[1]) {
                "בבוקר" -> { from = 9 * 60; to = 12 * 60 }
                "בצהריים", "בצהרים" -> { from = 12 * 60; to = 15 * 60 + 30 }
                "בערב" -> { from = 17 * 60; to = 21 * 60 }
                else -> { from = 17 * 60; to = 19 * 60 }
            }
        }
        // שעה מדויקת: HebrewTime על הטקסט בלי היום (אם אין שעה הוא מחזיר null)
        var exact: Long? = null
        HebrewTime.parse(s.trim(), now)?.let { p ->
            val c = Calendar.getInstance().apply { timeInMillis = p.at }
            val base = Calendar.getInstance().apply {
                timeInMillis = now; add(Calendar.DAY_OF_YEAR, day)
                set(Calendar.HOUR_OF_DAY, c.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, c.get(Calendar.MINUTE))
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            // "בעוד שעה" – יחסי
            exact = if (Regex(" (?:בעוד|עוד) ").containsMatchIn(s)) p.at else base.timeInMillis
            s = " " + p.rest + " "
        }
        if (part != null) s = s.replace(part.value.trim(), " ")
        val rest = s.replace(Regex("\\s+"), " ").trim().removePrefix("את ").trim()
        return When(day, from, to, exact, minutes, rest)
    }

    fun window(w: When, now: Long): Window {
        val d = dayRange(now, w.day).first
        return Window(d + w.from * MIN, d + w.to * MIN)
    }

    fun dayRange(now: Long, offset: Int): Pair<Long, Long> {
        val c = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, offset) }
        val a = c.timeInMillis
        c.add(Calendar.DAY_OF_YEAR, 1)
        return a to c.timeInMillis
    }

    /** מה עכשיו / מה הבא – כולל בלוקי רקע */
    fun nowAndNext(list: List<Block>, now: Long): Pair<Block?, Block?> {
        val timed = list.filter { !it.allDay }.sortedBy { it.begin }
        val cur = timed.filter { it.begin <= now && it.end > now }.let { c -> c.firstOrNull { !it.background } ?: c.firstOrNull() }
        val next = timed.firstOrNull { it.begin > now && (cur == null || it.id != cur.id) }
        return cur to next
    }

    fun span(b: Block) = "${Agenda.hm(b.begin)}–${Agenda.hm(b.end)}"

    /** סיכום קצר להקראה: מה עכשיו, מה הבא */
    fun nextLine(list: List<Block>, now: Long): String {
        val (cur, next) = nowAndNext(list, now)
        val parts = mutableListOf<String>()
        cur?.let { parts += "עכשיו ${it.title} עד ${Agenda.hm(it.end)}" }
        parts += next?.let { "הבא: ${it.title} ב-${Agenda.hm(it.begin)}" } ?: "אין עוד בלוקים היום"
        crowded(list.filter { it.end > now })?.let { parts += "שים לב, היום צפוף: $it" }
        return parts.joinToString(". ") + "."
    }

    /** "הפגישה" / "הבלוק" לבד = הפריט הבא. אחרת לפי שם */
    fun find(list: List<Block>, q: String, now: Long): Block? {
        val c = busy(list).filter { it.end > now }.sortedBy { it.begin }
        val k = norm(q)
        if (k in setOf("פגישה", "בלוק", "אירוע", "פגישה הבאה", "בלוק הבא", "")) return c.firstOrNull()
        return c.firstOrNull { norm(it.title) == k } ?: c.firstOrNull { norm(it.title).contains(k) || (k.length >= 3 && k.contains(norm(it.title))) }
    }

    private fun norm(s: String) = s.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        .map { w -> if (w.length > 2 && w.startsWith("ה")) w.substring(1) else w }.joinToString(" ")
        .removePrefix("את ").trim()

    fun unavailableText(c: Context): String =
        if (!Agenda.hasCalendar(c)) "היומן לא מחובר. במסך הבית לחץ על \"חבר יומן\"."
        else "לא מצאתי בטלפון יומן בשם \"$CAL_NAME\". ביומן Google: ☰ ← סמן ✓ ליד \"$CAL_NAME\", וחכה רגע לסנכרון." +
            (AndroidCalStore(c.applicationContext).calendars().map { it.second }.distinct().takeIf { it.isNotEmpty() }
                ?.let { "\n\nהיומנים שעוזי רואה בטלפון: " + it.joinToString(", ") } ?: "")
}

/** פקודות קוליות. null = לא פקודת יומן */
object DayPlanCommands {
    private const val MIN = 60_000L
    private val SCHEDULE = Regex("^(?:(?:תשבץ|שבץ|תשבצי)(?: לי)?(?: (?:זמן|בלוק|מקום) ?(?:ל|של |בשביל )?)?|(?:תמצא|מצא|תמצאי)(?: לי)? (?:זמן|חלון|מקום ביומן) ?(?:ל|של |בשביל )?)\\s*(.+)$")
    private val NEXT = setOf(
        "מה הבלוק הבא", "מה הבלוק הבא שלי", "מה הבא", "מה הבא שלי", "מה הבא ביומן", "מה עכשיו", "מה עכשיו ביומן",
        "מה הבלוק עכשיו", "איזה בלוק עכשיו", "מה יש לי עכשיו", "מה יש לי אחר כך", "מה אחר כך", "מה הפגישה הבאה", "מה הפגישה הבאה שלי",
    )
    private val MOVE = Regex("^(תזיז|הזז|תזיזי|תדחה|דחה|תדחי|תקדים|הקדם|תקדימי|תעביר|העבר)(?: לי)?(?: את)? (.+)$")
    private val AMOUNT = Regex(" (?:ב-?|ב )(שעה וחצי|חצי שעה|רבע שעה|שעתיים|שעה|(\\d+) דקות|(\\d+) דק)(?: (אחורה|קדימה))?$")
    private val CANCEL = Regex("^(?:תבטל|בטל|תבטלי|תמחק|מחק|תמחקי)(?: לי)?(?: את)? (.+?)(?: מהיומן| ביומן)?$")
    private val PLAN_WORD = Regex("פגישה|בלוק|יומן|אירוע")
    private val INTO_CAL = Regex("^(?:(?:תוסיף|תוסיפי|הוסף|תכניס|תכניסי|הכנס|תרשום|תרשמי|רשום|תשים|תשימי|שים|תקבע|תקבעי|קבע)(?: לי)? )?(?:(משימה|בלוק|פגישה|אירוע)(?: חדשה| חדש)? )?(.+)$")

    // ── שאלת מידע ≠ יצירה (Issue #3): "מה יש לי היום ביומן" לעולם לא משבץ ──
    private val CREATE_VERB = Regex("^(?:תוסיף|תוסיפי|הוסף|תכניס|תכניסי|הכנס|תרשום|תרשמי|רשום|תשים|תשימי|שים|תקבע|תקבעי|קבע|תשבץ|שבץ|תשבצי|תזכיר|תזכירי|תמצא|מצא|תמצאי)(?:\\s|$)")
    private val QUESTION = Regex("^(?:מה|מתי|איזה|אילו|האם|כמה|מי|איך|יש לי|תגיד|תגידי|תקריא|תקריאי|תספר|תספרי|ספר|תראה|תראי)(?:\\s|$)")
    private val CAL_TOPIC = Regex("יומן|בלוק|פנוי|פנויה|פגישה|פגישות|אירוע|מתוכנן")
    private val ONLY_TELL = Regex("(?:^|\\s)רק (?:תגיד|תגידי|תקריא|תקריאי|תספר|תספרי|תראה|תראי)(?: לי)?(?:\\s|$)")

    /** האם זו שאלה על היומן (קריאה בלבד). "אל תוסיף כלום רק תגיד מה יש" = שאלה */
    fun isInfoQuestion(t: String): Boolean {
        val tt = t.trim().trim('?', ' ')
        if (ONLY_TELL.containsMatchIn(tt)) return CAL_TOPIC.containsMatchIn(tt) || tt.contains("מה יש")
        if (CREATE_VERB.containsMatchIn(tt)) return false
        return QUESTION.containsMatchIn(tt) && CAL_TOPIC.containsMatchIn(tt)
    }

    /** תשובת מידע מיומן עוזי: עכשיו, הבא, מה נשאר (קצר). null = לא שאלת יומן */
    fun info(t: String, c: Context, now: Long = System.currentTimeMillis()): String? {
        if (!isInfoQuestion(t)) return null
        val tt = t.trim()
        val offset = when { tt.contains("מחרתיים") -> 2; tt.contains("מחר") -> 1; else -> 0 }
        val st = DayPlan.store(c)
        if (!st.available()) return if (tt.contains("בלוק")) DayPlan.unavailableText(c) else Agenda.summary(c, offset)
        val (a, b) = DayPlan.dayRange(now, offset)
        val list = st.list(a, b)
        val dayW = when (offset) { 0 -> "היום"; 1 -> "מחר"; else -> "מחרתיים" }
        if (tt.contains("פנוי")) {
            val from = if (offset == 0) now else a
            val slot = DayPlan.freeSlot(list, DayPlan.Window(from, b - 3 * 60 * MIN), 30, now)
            return slot?.let { "הזמן הפנוי הקרוב $dayW: ${Agenda.hm(it)}." } ?: "אין זמן פנוי $dayW."
        }
        if (offset == 0) {
            val rest = DayPlan.busy(list).filter { it.begin > now }.sortedBy { it.begin }.drop(1).take(3)
            return DayPlan.nextLine(list, now).removeSuffix(".") +
                (if (rest.isNotEmpty()) ". אחר כך: " + rest.joinToString(", ") { "${it.title} ב-${Agenda.hm(it.begin)}" } else "") + "."
        }
        val items = list.filter { !it.allDay }.sortedBy { it.begin }
        if (items.isEmpty()) return "$dayW אין כלום ביומן עוזי."
        return "$dayW: " + items.take(5).joinToString(", ") { "${it.title} ${DayPlan.span(it)}" } + "."
    }

    suspend fun handle(t: String, c: Context, confirm: suspend (String) -> Boolean, now: Long = System.currentTimeMillis()): String? {
        val st by lazy { DayPlan.store(c) }
        val tt = t.trim().trim('?', ' ')
        info(tt, c, now)?.let { return it }

        if (tt in NEXT || tt.startsWith("מה הבלוק")) {
            if (!st.available()) return if (tt.contains("בלוק")) DayPlan.unavailableText(c) else null
            val (a, b) = DayPlan.dayRange(now, 0)
            return DayPlan.nextLine(st.list(a, b), now)
        }

        // "משימה של חצי שעה ביומן בשעה 10 לבדוק מלאי", "תוסיף ליומן פגישה עם כהן מחר" → שיבוץ ביומן עוזי (לא משימה)
        // יצירה רק עם פועל יצירה מפורש ("תוסיף", "תקבע", "שים") או "משימה/פגישה/בלוק" בתחילת המשפט
        val toCal = INTO_CAL.find(tt)?.takeIf { m ->
            Regex("(?:^|\\s)(?:ביומן|ליומן)(?:\\s|$)").containsMatchIn(tt) &&
                (CREATE_VERB.containsMatchIn(tt) || m.groupValues[1].isNotEmpty())
        }
        val body = toCal?.let { m ->
            val noun = m.groupValues[1]
            val b = m.groupValues[2].replace(Regex("(?:^|\\s)(?:ביומן|ליומן)(?: של עוזי)?(?=\\s|$)"), " ")
                .replace(Regex("\\s+"), " ").trim().removePrefix("של ").trim()
            // בלי תיאור: "פגישה מחר בעשר" → הכותרת "פגישה"
            if (noun == "פגישה" && DayPlan.parseWhen(b, now).rest.isBlank()) "$b פגישה" else b
        } ?: SCHEDULE.find(tt)?.groupValues?.get(1)
        body?.let { text ->
            val w = DayPlan.parseWhen(text, now)
            if (w.rest.isBlank()) return "מה לשבץ?"
            if (!st.available()) return DayPlan.unavailableText(c)
            val win = DayPlan.window(w, now)
            val day = DayPlan.dayRange(win.from, 0)
            val list = st.list(day.first, day.second)
            if (w.exact != null && w.exact < now) return "השעה ${Agenda.hm(w.exact)} כבר עברה. תגיד שעה אחרת."
            val begin = if (w.exact != null) {
                val clash = DayPlan.conflict(list, w.exact, w.exact + w.minutes * MIN)
                if (clash == null) w.exact else {
                    val alt = DayPlan.freeSlot(list, DayPlan.Window(w.exact, day.second - 3 * 60 * MIN), w.minutes, now)
                        ?: return "ב-${Agenda.hm(w.exact)} יש כבר ${clash.title} (${DayPlan.span(clash)}), ואין זמן פנוי אחר באותו יום."
                    if (!confirm("ב-${Agenda.hm(w.exact)} יש כבר ${clash.title}. הזמן הפנוי הקרוב: ${Agenda.hm(alt)}. לשבץ שם")) return "בסדר, לא שיבצתי."
                    return insert(st, w.rest, alt, w.minutes, list)
                }
            } else DayPlan.freeSlot(list, win, w.minutes, now)
                ?: return "אין זמן פנוי של ${dur(w.minutes)} ${Agenda.dayWord(win.from)} בשעות האלה. נסה חלק אחר של היום."
            if (!confirm("לשבץ ${w.rest}, ${Agenda.dayWord(begin)} ${Agenda.hm(begin)}–${Agenda.hm(begin + w.minutes * MIN)}")) return "בסדר, לא שיבצתי."
            return insert(st, w.rest, begin, w.minutes, list)
        }

        MOVE.find(tt)?.let { m ->
            if (!st.available()) return null
            var body = " " + m.groupValues[2]
            val earlier = m.groupValues[1].let { it.contains("קדים") || it.contains("הקדם") }
            val list = st.list(now - 60 * MIN, now + 8 * 86_400_000L)
            var delta: Long? = null
            AMOUNT.find(body)?.let { a ->
                val mins = when (a.groupValues[1]) {
                    "שעה וחצי" -> 90; "חצי שעה" -> 30; "רבע שעה" -> 15; "שעתיים" -> 120; "שעה" -> 60
                    else -> (a.groupValues[2].ifEmpty { a.groupValues[3] }).toIntOrNull() ?: return null
                }
                delta = (if (earlier) -mins else mins) * MIN
                body = body.removeRange(a.range)
            }
            var newAbs: Long? = null
            var q = body.trim()
            if (delta == null) {
                val cuts = Regex(" (?:ל|אל |ב)").findAll(body).map { it.range.first }.toList().reversed()
                val hit = cuts.firstNotNullOfOrNull { p ->
                    val tg = body.substring(p + 1).let { x -> if (x.startsWith("אל ")) x.substring(3) else if (x.startsWith("ל")) x.substring(1) else x }
                    absolute(tg, 0, now, probe = true)?.let { p to tg }
                } ?: return null
                q = body.substring(0, hit.first).trim()
                newAbs = -1L
                body = hit.second
            }
            if (q.isBlank()) return null
            val ev = DayPlan.find(list, q, now) ?: return null
            // "תעביר את הבנק למחר" – אם זו משימה ולא כתוב פגישה/בלוק, זה של המשימות
            if (!PLAN_WORD.containsMatchIn(q) && Tasks.find(c, q) != null) return null
            if (ev.recurring) return "${ev.title} הוא בלוק קבוע. אותו משנים ביומן Google."
            val len = ev.end - ev.begin
            val newBegin = delta?.let { ev.begin + it } ?: absolute(body, ev.begin, now) ?: return null
            if (newAbs == null && delta == null) return null
            val day = DayPlan.dayRange(newBegin, 0)
            val dayList = st.list(day.first, day.second)
            DayPlan.conflict(dayList, newBegin, newBegin + len, ignoreId = ev.id)?.let { clash ->
                return "לא הזזתי: ב-${Agenda.hm(newBegin)} יש ${clash.title} (${DayPlan.span(clash)})." +
                    (DayPlan.freeSlot(dayList, DayPlan.Window(newBegin, day.second - 3 * 60 * MIN), (len / MIN).toInt(), now, ev.id)
                        ?.let { " פנוי ב-${Agenda.hm(it)}." } ?: "")
            }
            if (!confirm("להזיז את ${ev.title} ל${Agenda.dayWord(newBegin)} ב-${Agenda.hm(newBegin)}")) return "בסדר, לא הזזתי."
            return if (st.move(ev.id, newBegin, newBegin + len)) "הזזתי. ${ev.title}: ${Agenda.dayWord(newBegin)} ${Agenda.hm(newBegin)}."
            else "לא הצלחתי לשנות ביומן."
        }

        CANCEL.find(tt)?.let { m ->
            val q = m.groupValues[1].trim()
            if (!PLAN_WORD.containsMatchIn(q) && !tt.contains("מהיומן")) return null
            if (!st.available()) return null
            val list = st.list(now - 60 * MIN, now + 8 * 86_400_000L)
            val ev = DayPlan.find(list, q.replace(Regex("^(?:ה)?(?:פגישה|בלוק|אירוע)(?: של| עם)?\\s*"), ""), now) ?: return "לא מצאתי ביומן עוזי את \"$q\"."
            if (ev.recurring) return "${ev.title} הוא בלוק קבוע. אותו משנים ביומן Google."
            if (!confirm("לבטל את ${ev.title}, ${Agenda.dayWord(ev.begin)} ב-${Agenda.hm(ev.begin)}")) return "בסדר, לא ביטלתי."
            return if (st.delete(ev.id)) "ביטלתי את ${ev.title}." else "לא הצלחתי למחוק ביומן."
        }
        return null
    }

    private fun insert(st: CalStore, title: String, begin: Long, minutes: Int, list: List<Block>): String {
        val end = begin + minutes * MIN
        st.insert(title, begin, end) ?: return "לא הצלחתי לכתוב ליומן עוזי."
        val crowd = DayPlan.crowded(list + Block(-2, title, begin, end))
        return "שיבצתי: $title, ${Agenda.dayWord(begin)} ${Agenda.hm(begin)}–${Agenda.hm(end)}." + (crowd?.let { " שים לב, היום צפוף: $it." } ?: "")
    }

    private fun dur(m: Int) = when (m) { 30 -> "חצי שעה"; 60 -> "שעה"; 90 -> "שעה וחצי"; 120 -> "שעתיים"; else -> "$m דקות" }

    /** "מחר", "מחר בעשר", "שעה 3", "ארבע", "-5" – יחסית ליום של האירוע. probe = רק לבדוק שזה זמן */
    private fun absolute(target: String, orig: Long, now: Long, probe: Boolean = false): Long? {
        val s = target.trim()
        val dayM = Regex("^(מחרתיים|מחר|היום)(?=\\s|$)").find(s)
        val timePart = s.removePrefix(dayM?.value ?: "").trim()
        val hm = if (timePart.isEmpty()) null else {
            val p = HebrewTime.parse(if (timePart.startsWith("ב")) timePart else "ב$timePart", now) ?: return null
            if (p.rest.isNotBlank()) return null // יש עוד מילים – זה לא רק זמן
            Calendar.getInstance().apply { timeInMillis = p.at }.let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }
        }
        if (dayM == null && hm == null) return null
        if (probe) return 0
        val o = Calendar.getInstance().apply { timeInMillis = orig }
        val r = Calendar.getInstance().apply {
            timeInMillis = if (dayM != null) DayPlan.dayRange(now, when (dayM.value) { "מחרתיים" -> 2; "מחר" -> 1; else -> 0 }).first
            else DayPlan.dayRange(orig, 0).first
            set(Calendar.HOUR_OF_DAY, hm?.first ?: o.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, hm?.second ?: o.get(Calendar.MINUTE))
        }
        return r.timeInMillis
    }
}

/** יומן "עוזי" דרך ספק היומן של אנדרואיד (מסונכרן ל-Google לבד, גם אחרי אופליין) */
class AndroidCalStore(private val c: Context) : CalStore {
    private fun perm(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    private val calId: Long? by lazy { calendars().firstOrNull { DayPlan.isUziName(it.second) }?.first }

    /** כל היומנים בטלפון (id, שם) – גם לאבחון במסך */
    fun calendars(): List<Pair<Long, String>> {
        if (!perm(Manifest.permission.READ_CALENDAR)) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        try {
            c.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.NAME),
                null, null, null,
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val name = cur.getString(1)?.takeIf { it.isNotBlank() } ?: cur.getString(2) ?: ""
                    out += cur.getLong(0) to name
                    // לפעמים השם המוצג שונה מהשם הפנימי – בודקים את שניהם
                    cur.getString(2)?.takeIf { it != name && DayPlan.isUziName(it) }?.let { out += cur.getLong(0) to it }
                }
            }
        } catch (e: Exception) { }
        return out
    }

    override fun available() = calId != null

    override fun list(from: Long, to: Long): List<Block> {
        val id = calId ?: return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        val out = ArrayList<Block>()
        try {
            c.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.RRULE,
                ),
                CalendarContract.Instances.CALENDAR_ID + "=?", arrayOf(id.toString()), CalendarContract.Instances.BEGIN + " ASC",
            )?.use { cur ->
                while (cur.moveToNext()) {
                    out += Block(cur.getLong(0), cur.getString(1) ?: "(בלי שם)", cur.getLong(2), cur.getLong(3), cur.getInt(4) == 1, !cur.getString(5).isNullOrBlank())
                }
            }
        } catch (e: Exception) { }
        return out
    }

    override fun insert(title: String, begin: Long, end: Long): Long? {
        val id = calId ?: return null
        if (!perm(Manifest.permission.WRITE_CALENDAR)) return null
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, id); put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, begin); put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        return try { c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) } } catch (e: Exception) { null }
    }

    override fun move(id: Long, begin: Long, end: Long): Boolean {
        if (!perm(Manifest.permission.WRITE_CALENDAR)) return false
        val v = ContentValues().apply { put(CalendarContract.Events.DTSTART, begin); put(CalendarContract.Events.DTEND, end) }
        return try {
            c.contentResolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), v,
                CalendarContract.Events.CALENDAR_ID + "=?", arrayOf(calId.toString())) > 0
        } catch (e: Exception) { false }
    }

    override fun delete(id: Long): Boolean {
        if (!perm(Manifest.permission.WRITE_CALENDAR)) return false
        return try {
            c.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
                CalendarContract.Events.CALENDAR_ID + "=?", arrayOf(calId.toString())) > 0
        } catch (e: Exception) { false }
    }
}
