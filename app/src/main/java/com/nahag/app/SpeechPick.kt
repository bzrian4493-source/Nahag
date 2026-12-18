package com.nahag.app

import android.content.Context

/** "כן או לא?" – לפי מילים שלמות. ("לכן חשבתי" הכיל "כן" ואישר שליחה; "אל תענה" הכיל "תענה" וענה לשיחה.) */
object YesNo {
    private val NO = setOf("לא", "אל", "בטל", "תבטל", "תבטלי", "ביטול", "עזוב", "תעזוב", "עצור", "תעצור", "חכה", "רגע", "שלילי", "בלי", "no")
    private val YES = setOf(
        "כן", "אישור", "מאשר", "מאשרת", "בטח", "ברור", "יאללה", "תשלח", "שלח", "תתקשר", "התקשר", "חייג", "תחייג", "בסדר", "אוקיי", "אוקי",
        "סבבה", "קדימה", "חיובי", "נכון", "ok", "okay", "yes",
    )

    fun words(s: String): List<String> = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }

    /** רק תשובה קצרה וברורה: מילת "כן" בתחילת המשפט, ובלי אף מילת "לא". כל ספק = לא */
    fun isYes(text: String): Boolean {
        val w = words(text)
        if (w.isEmpty() || w.size > 7 || w.any { it in NO }) return false
        return w.take(3).any { it in YES }
    }

    fun isNo(text: String): Boolean = words(text).any { it in NO }

    /** true = כן, false = לא ברור שלא (באחת ההשערות), null = לא ברור (לשאול שוב) */
    fun decide(first: String?, all: List<String>): Boolean? = when {
        all.any { isNo(it) } -> false
        first != null && isYes(first) -> true
        else -> null
    }
}

/**
 * זיהוי הדיבור מחזיר עד 5 השערות למה שנאמר. ההשערה הראשונה היא ברירת המחדל; האחרות עוזרות רק כשהיא לא פקודה מוכרת,
 * או כשבשליחה/חיוג השם בה לא מוכר ובאחרת יש שם של מועדף. באישורי "כן או לא?" ובהכתבת הודעה – תמיד רק הראשונה.
 */
object Hypotheses {
    const val MAX = 5
    private val TO_PERSON = setOf("תתקשר", "התקשר", "תתקשרי", "תחייג", "חייג", "שלח", "תשלח", "תשלחי", "תגיד", "תכתוב", "כתוב", "הודעה", "וואטסאפ", "שיחה", "שיחת")

    /** השערות חלופיות ששווה לנסות כפקודה: קצרות, ודומות לראשונה (לא משפט אחר לגמרי) */
    fun alternatives(all: List<String>): List<String> {
        val first = all.firstOrNull()?.trim().orEmpty()
        if (first.isBlank() || YesNo.words(first).size > 6) return emptyList()
        return all.drop(1).map { it.trim() }.filter { it.isNotBlank() && it != first }.distinct()
            .filter { distance(it, first) * 10 <= maxOf(it.length, first.length) * 4 }
    }

    /** "תתקשר לאימה" / "תתקשר לאמא" → השנייה, אם "אמא" מועדפת ו"אימה" לא מוכר לנו */
    fun refineName(all: List<String>, names: List<String>, known: (String) -> Boolean): String? {
        val first = all.firstOrNull() ?: return null
        val w = YesNo.words(first)
        if (w.none { it in TO_PERSON } || hasName(first, names)) return first
        val others = w.filter { it !in TO_PERSON }.map { it.removePrefix("ל") }.filter { it.length >= 2 }
        val better = alternatives(all).firstOrNull { hasName(it, names) } ?: return first
        return if (others.any(known)) first else better
    }

    private fun hasName(text: String, names: List<String>): Boolean {
        val t = " " + YesNo.words(text).joinToString(" ") + " "
        return names.map { YesNo.words(it).joinToString(" ") }.filter { it.length >= 2 }.any { t.contains(" $it ") || t.contains(" ל$it ") }
    }

    private fun names(ctx: Context) = Favorites.all(ctx).flatMap { listOf(it.nick, it.name) }.filter { it.isNotBlank() }

    fun refine(all: List<String>, ctx: Context): String? =
        refineName(all, names(ctx)) { word -> WhatsApp.searchContacts(ctx, word, 1).isNotEmpty() }

    /** בהכתבת הודעה: שמות, בלי מילות פקודה */
    fun dictationHints(ctx: Context): List<String> = names(ctx).distinct().take(50)

    /** מילים שהזיהוי יעדיף (Android 13+, רק במנועים שתומכים; אחרים מתעלמים) */
    fun hints(ctx: Context): List<String> = (
        names(ctx) + listOf(
            "עוזי", "תתקשר ל", "שלח הודעה ל", "תגיד ל", "מה פספסתי", "נווט ל", "נווט הביתה", "נגן", "שיר הבא", "עצור", "תודה",
            "תזכיר לי", "מה יש לי היום", "תוסיף לרשימת הקניות", "משימות", "ספירת מזומן", "כמה יצא", "דוח מצב", "פניות בסניף",
            "תחזור על זה", "שקט לרבע שעה", "תדליק פנס", "תפתח את", "תקלה",
        )
        ).distinct().take(100)

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j - 1] + (if (a[i - 1] == b[j - 1]) 0 else 1), prev[j] + 1, cur[j - 1] + 1)
            prev = cur
        }
        return prev[b.length]
    }
}
