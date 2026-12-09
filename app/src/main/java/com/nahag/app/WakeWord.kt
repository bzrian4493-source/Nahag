package com.nahag.app

/** זיהוי מילת ההפעלה "היי נהג" בטקסט שזיהוי הדיבור החזיר. */
object WakeWord {

    private val NAMES = setOf("נהג", "נאהג", "nahag", "nahaag")
    // רק פנייה מפורשת – "נהג" לבד (למשל "נהג האוטובוס…") או "שלום נהג" לא מעירים
    private val GREETINGS = setOf("היי", "הי", "הייי", "hey", "hi")

    /**
     * null = אין מילת הפעלה.
     * "" = רק "היי נהג" (צריך להקשיב לבקשה).
     * אחרת = הבקשה שנאמרה מיד אחרי, למשל "היי נהג מה השעה" → "מה השעה".
     */
    fun match(raw: String): String? {
        val words = raw.lowercase()
            .replace(Regex("[?!.,״\"'׳\\-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        for (i in words.indices) {
            val w = words[i]
            val hit = when {
                // "היי נהג" – חייב פנייה לפני השם
                w in NAMES -> i > 0 && words[i - 1] in GREETINGS
                // מחובר: "הינהג", "היינהג"
                GREETINGS.any { g -> NAMES.any { n -> w == g + n } } -> true
                else -> false
            }
            if (hit) return words.drop(i + 1).joinToString(" ")
        }
        return null
    }
}
