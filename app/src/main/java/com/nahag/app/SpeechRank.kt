package com.nahag.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** נרמול עברי משותף לניתוב פקודות (לא להכתבת הודעה): ניקוד, גרשיים, מקף, רווחים. */
object HebNorm {
    private val NIQQUD = Regex("[\\u0591-\\u05C7]")

    fun routing(s: String): String = s
        .replace('־', ' ').replace('–', ' ') // מקף עברי – לפני הניקוד (הוא בתוך אותו טווח תווים)
        .replace('״', '"').replace('׳', '\'')
        .replace(NIQQUD, "")
        .replace(Regex("\\s+"), " ").trim()

    /** בלי תחילית דבוקה אחת (ו/ה/ב/ל/מ/ש/כ) – להשוואת שמות ("לדני" = "דני") */
    fun bare(word: String): String =
        if (word.length > 2 && word[0] in "והבלמשכ") word.substring(1) else word
}

/**
 * בחירה בין ההשערות של זיהוי הדיבור: ביטחון המנוע + פקודה מוכרת + ישות מוכרת (מועדף / מקום) − מרחק מההשערה הראשונה.
 * לוגיקה טהורה – נבדקת ב-LogicTest. כששתי השערות מובילות לפעולות שונות בהפרש קטן – `ambiguous` (שאלת הבהרה).
 */
object Ranker {
    data class Pick(val text: String, val index: Int, val runnerUp: String?, val ambiguous: Boolean, val scores: List<Double>)

    /** התחלות של פקודות מוכרות → שם הפעולה (להשוואה בין השערות) */
    private val ACTIONS = listOf(
        "תתקשר" to "call", "התקשר" to "call", "חייג" to "call", "תחייג" to "call",
        "שלח" to "send", "תשלח" to "send", "תגיד ל" to "send", "תכתוב ל" to "send",
        "נווט" to "nav", "סע" to "nav", "תנווט" to "nav",
        "נגן" to "music", "תנגן" to "music", "שיר הבא" to "music", "תעצור את המוזיקה" to "music",
        "תזכיר לי" to "remind", "תזכורת" to "remind",
        "תוסיף" to "list", "קניתי" to "list", "צריך לקנות" to "list", "תרשום" to "list",
        "מה השעה" to "time", "מה התאריך" to "time", "כמה סוללה" to "battery",
        "מה פספסתי" to "missed", "מי כתב" to "missed", "מי התקשר" to "missed",
        "משימה" to "task", "משימות" to "task", "סיימתי" to "task",
        "ספירת מזומן" to "cash", "כמה יצא" to "cash", "תדליק" to "flash", "תכבה" to "flash",
        "תפתח" to "open", "עוצמה" to "volume", "ווליום" to "volume", "תגביר" to "volume", "תנמיך" to "volume",
        "דוח מצב" to "status", "סטטוס" to "status", "מה יש לי" to "agenda", "סיכום" to "summary",
    )

    fun action(t: String): String? {
        val s = HebNorm.routing(t).lowercase().removePrefix("היי עוזי").removePrefix("עוזי").trim(' ', ',')
        return ACTIONS.firstOrNull { (p, _) -> s.startsWith(p) }?.second
    }

    private fun hasEntity(t: String, entities: List<String>): Boolean {
        val words = YesNo.words(t).map { HebName.norm(HebNorm.bare(it)) }.toSet()
        return entities.any { e -> HebName.norm(e).split(" ").let { p -> p.isNotEmpty() && p.all { it.length >= 2 && it in words } } }
    }

    fun pick(all: List<String>, conf: FloatArray?, entities: List<String>): Pick? {
        val hyps = all.map { it.trim() }.filter { it.isNotBlank() }
        if (hyps.isEmpty()) return null
        val first = hyps[0]
        val scores = hyps.mapIndexed { i, h ->
            val c = conf?.getOrNull(i)?.takeIf { it > 0f }?.toDouble() ?: (1.0 - 0.12 * i)
            val dist = if (i == 0) 0.0 else distance(h, first).toDouble() / maxOf(h.length, first.length, 1)
            2.0 * c + (if (action(h) != null) 1.0 else 0.0) + (if (hasEntity(h, entities)) 0.8 else 0.0) - 1.2 * dist
        }
        val order = scores.indices.sortedByDescending { scores[it] }
        val best = order[0]
        val second = order.getOrNull(1)
        val ambiguous = second != null && action(hyps[best]) != null && action(hyps[second]) != null &&
            action(hyps[best]) != action(hyps[second]) && scores[best] - scores[second] < 0.25
        return Pick(hyps[best], best, second?.let { hyps[it] }, ambiguous, scores)
    }

    fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j - 1] + (if (a[i - 1] == b[j - 1]) 0 else 1), prev[j] + 1, cur[j - 1] + 1)
            prev = cur
        }
        return prev[b.length]
    }

    fun entities(ctx: Context): List<String> =
        (Favorites.all(ctx).flatMap { listOf(it.nick, it.name) } + PlaceAlerts.saved(ctx).map { it.name } + listOf("בית", "עבודה", "סניף"))
            .filter { it.isNotBlank() }.distinct()
}

/** הקשרי הקשבה: כמה שקט מסיים משפט, ואילו מילים להעדיף */
enum class Listen(val completeMs: Long, val possiblyMs: Long) {
    COMMAND(1200, 1000),
    /** הכתבה, מספרים, שמות – אנשים עוצרים לחשוב */
    DICTATION(2300, 2000),
    /** "כן/לא" – קצר */
    CONFIRM(800, 600),
    /** האזנה רציפה ל"היי עוזי" */
    WAKE(1500, 1200),
}

/**
 * יומן השערות על המכשיר (`filesDir/speech.jsonl`, 400 אחרונות): כל ההשערות, הציונים, מה נבחר, ותיקון המשתמש
 * ("לא, התכוונתי…" תוך 20 שניות). חומר לבדיקות זהב. לא יוצא מהטלפון; בשיתוף יומן – רק 20 אחרונות, מספרים מוסתרים.
 */
object SpeechLog {
    private const val MAX = 400
    @Volatile private var lastAt = 0L

    private fun file(c: Context) = File(c.filesDir, "speech.jsonl")

    fun record(c: Context, all: List<String>, scores: List<Double>, chosen: String, how: String) {
        val now = System.currentTimeMillis()
        val corr = now - lastAt < 20_000 && Regex("^(לא[, ]|התכוונתי|אמרתי)").containsMatchIn(chosen.trim())
        lastAt = now
        val o = JSONObject().put("t", now).put("hyps", JSONArray(all)).put("scores", JSONArray(scores.map { "%.2f".format(it) }))
            .put("chosen", chosen).put("how", how).apply { if (corr) put("correctsPrevious", true) }
        synchronized(this) {
            try {
                val f = file(c)
                val lines = (if (f.exists()) f.readLines() else emptyList()) + o.toString()
                f.writeText(lines.takeLast(MAX).joinToString("\n") + "\n")
            } catch (e: Exception) { }
        }
    }

    fun recent(c: Context, n: Int): List<String> = try {
        file(c).takeIf { it.exists() }?.readLines()?.takeLast(n)?.map { DiagLog.redact(it) }.orEmpty()
    } catch (e: Exception) {
        emptyList()
    }
}
