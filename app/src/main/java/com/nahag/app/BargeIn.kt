package com.nahag.app

/**
 * קטיעה באמצע דיבור: בזמן שעוזי מקריא המיקרופון פתוח ושומע גם את עוזי עצמו מהרמקול.
 * כאן מפרידים – מילים שנמצאות בתשובה שמוקראת = הד; "עוזי" / "עצור" או 3 מילים חדשות ברצף = המשתמש מדבר.
 * לוגיקה טהורה (בדיקות: LogicTest).
 */
object BargeIn {
    private val NAMES = setOf("עוזי", "עוזיי", "אוזי", "uzi", "uzzi")
    private val STOPS = setOf("עצור", "תעצור", "תפסיק", "מספיק", "סטופ", "שקט")
    private val HOLDS = setOf("רגע", "חכה")
    private const val RUN = 3

    private fun words(s: String): List<String> = s.lowercase()
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .split(Regex("\\s+")).filter { it.isNotBlank() }

    /** האם המשתמש התחיל לדבר מעל ההקראה. strict (נהיגה / מוזיקה ברקע) = רק "עוזי" או "עצור". */
    fun isInterrupt(heard: String, spoken: String, strict: Boolean): Boolean {
        val w = words(heard)
        val s = words(spoken).toSet()
        if (w.any { (it in NAMES || it in STOPS || it in HOLDS) && it !in s }) return true
        return !strict && runStart(w, s) >= 0
    }

    /** מה המשתמש ביקש, בלי ההד. "" = הפסיק את עוזי אבל עוד לא נשמעה בקשה (צריך להקשיב). */
    fun request(heard: String, spoken: String): String {
        val w = words(heard)
        val s = words(spoken).toSet()
        val name = w.indexOfLast { it in NAMES && it !in s }
        if (name >= 0) return tail(w, name, s)
        val stop = w.indexOfFirst { it in STOPS && it !in s }
        if (stop >= 0) return listOf("עצור", tail(w, stop, s)).filter { it.isNotBlank() }.joinToString(" ")
        val hold = w.indexOfLast { it in HOLDS && it !in s }
        if (hold >= 0) return tail(w, hold, s)
        val i = runStart(w, s)
        return if (i >= 0) w.drop(i).joinToString(" ") else ""
    }

    /** מה שאחרי מילת הקטיעה; רק מילים מההקראה = הד שנשאר בזנב, לא בקשה */
    private fun tail(w: List<String>, at: Int, spoken: Set<String>): String {
        val rest = w.drop(at + 1)
        return if (rest.any { isNew(it, spoken) }) rest.joinToString(" ") else ""
    }

    /** תחילת הרצף הראשון של 3 מילים שלא נאמרו בהקראה, או 1- */
    private fun runStart(w: List<String>, spoken: Set<String>): Int {
        var run = 0
        for (i in w.indices) {
            run = if (isNew(w[i], spoken)) run + 1 else 0
            if (run == RUN) return i - RUN + 1
        }
        return -1
    }

    /** מספרים לא נספרים: "17" מוקרא "שבע עשרה" והזיהוי כותב פעם ככה ופעם ככה */
    private fun isNew(w: String, spoken: Set<String>): Boolean =
        w.length > 1 && !HebNum.isNumWord(w) && w !in spoken && spoken.none { near(w, it) }

    private fun near(a: String, b: String): Boolean {
        if (minOf(a.length, b.length) < 3) return false
        if (bare(a) == bare(b)) return true
        val max = if (minOf(a.length, b.length) >= 6) 2 else 1
        return a.length >= 4 && distance(a, b) <= max
    }

    private fun bare(w: String) = if (w.length > 3 && w[0] in "והבלמשכ") w.drop(1) else w

    private fun distance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 3
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val sub = prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(sub, prev[j] + 1, cur[j - 1] + 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
