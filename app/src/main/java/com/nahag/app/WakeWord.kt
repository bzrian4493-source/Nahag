package com.nahag.app

/** זיהוי מילת ההפעלה "היי עוזי" בטקסט שזיהוי הדיבור החזיר. ("היי נהג" – השם הקודם – עדיין עובד.) */
object WakeWord {

    private val NAMES = setOf(
        "עוזי", "עוזיי", "אוזי", "עוזיה", "uzi", "uzzi", "ozi", "ozzy", "oozy",
        "נהג", "נאהג", "nahag", "nahaag",
    )
    /** "עוזי" לבד (בתחילת המשפט) מספיק – "נהג" לבד לא (מילה נפוצה) */
    private val SOLO = setOf("עוזי", "עוזיי", "אוזי", "uzi", "uzzi", "ozi", "ozzy")
    // רק פנייה מפורשת – "עוזי" לבד (למשל "עוזי אמר ש…") או "שלום עוזי" לא מעירים
    private val GREETINGS = setOf("היי", "הי", "הייי", "hey", "hi")

    /**
     * null = אין מילת הפעלה.
     * "" = רק "היי עוזי" (צריך להקשיב לבקשה).
     * אחרת = הבקשה שנאמרה מיד אחרי, למשל "היי עוזי מה השעה" → "מה השעה".
     */
    fun match(raw: String): String? {
        val words = raw.lowercase()
            .replace(Regex("[?!.,״\"'׳\\-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        for (i in words.indices) {
            val w = words[i]
            val hit = when {
                // "היי עוזי" – חייב פנייה לפני השם
                w in NAMES -> (i > 0 && words[i - 1] in GREETINGS) || (i == 0 && w in SOLO)
                // מחובר: "היעוזי", "הייעוזי"
                GREETINGS.any { g -> NAMES.any { n -> w == g + n } } -> true
                else -> false
            }
            if (hit) return words.drop(i + 1).joinToString(" ")
        }
        return null
    }
}
