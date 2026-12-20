package com.nahag.app

import android.content.Context
import org.json.JSONObject

/**
 * פקודות מובנות – עובדות בלי אינטרנט ובלי בינה מלאכותית, ותמיד נבדקות ראשונות.
 * משתמשות באותם AssistantTool שה-AI משתמש בהם, כך שאין כפילות.
 * פקודה חדשה: להוסיף כלל ב-match(). פעולה שיוצאת החוצה – דרך כלי עם needsConfirmation.
 */
object LocalCommands {

    enum class Action { NONE, NEW_CONVERSATION, STOP, DONE, DICTATE, CONTINUE, MUSIC_AFTER }

    /** DICTATE: arg = שם איש הקשר – עוזי ישאל "מה לכתוב?" ויקשיב */
    data class Result(val reply: String, val action: Action = Action.NONE, val arg: String = "")

    const val HELP = "אני יודע בלי אינטרנט: מה השעה, מה התאריך, כמה סוללה, " +
        "נווט ל ואז יעד, תפעיל מוזיקה, נגן ואז שיר או זמר, שיר הבא, תנמיך, " +
        "תזכיר לי מחר בשמונה ואז מה, מה יש לי היום, מה התזכורות שלי, " +
        "תוסיף חלב לרשימת הקניות, מה ברשימה, תרשום פתק ואז מה, " +
        "מה פספסתי, מה כתב ואז שם, תגיד לו שאני בדרך, שלח הודעה לאמא, שלח הודעה לאמא שאני מאחר, " +
        "תתקשר לאמא, תתקשר לאמא בוואטסאפ, שיחת וידאו עם אמא, מי התקשר אליי, תחזיר לו צלצול, " +
        "תוסיף משימה למחר בעשר להתקשר לבנק, מה המשימות להיום, סיימתי בנק, תעביר את הבנק למחר, מה סדר היום, " +
        "תעיר אותי מחר בשש, טיימר לעשר דקות, איפה חניתי, נווט לרכב, סיכום ערב, " +
        "מה המספר של דני, תשלח לאמא את המיקום שלי, " +
        "כמה פניות פתוחות בסניף, מה הדחוף, תסגור את הפנייה של ואז שם, " +
        "סיכום בוקר, מה מזג האוויר מחר, סע הביתה, " +
        "דוח מצב, ספירת מזומן ואז שלוש של מאתיים, כמה יצא, סיים ספירה, מתי לצאת, יוצא לעבודה, יוצא הביתה, לילה טוב, " +
        "תפתח את ואז אפליקציה, תדליק פנס, תחזור על זה, שקט לרבע שעה, " +
        "תזכור ש, כשאגיע לסניף תזכיר לי, מצב שמשה, מצב משקפיים, " +
        "שיחה חדשה, עצור, ותודה כדי לסיים."

    const val NOT_UNDERSTOOD = "לא הבנתי. אפשר לומר למשל: מה השעה, נווט לתל אביב, או תזכיר לי מחר בשמונה להתקשר לבנק."

    private val NAV_VERBS = listOf(
        "תנווט", "נווט", "תנווטי", "נווטי", "ניווט", "תסע", "סע", "תסעי", "סעי",
        "קח אותי", "תיקח אותי", "קחי אותי", "תיקחי אותי", "איך מגיעים",
    )

    /** null = לא פקודה מובנית (אפשר להעביר ל-AI) */
    suspend fun handle(
        raw: String,
        context: Context,
        confirm: suspend (String) -> Boolean,
    ): Result? {
        val t = normalize(raw)
        if (t.isEmpty()) return null

        if (t in setOf("עצור", "די", "שקט", "בטל", "תשתוק", "סטופ", "תפסיק", "מספיק", "תעצור")) return Result("", Action.STOP)

        // שיחה מצלצלת: "ענה" / "דחה"
        Live.ringing?.let { c ->
            when (CallAnswer.reply(t, afterQuestion = false)) {
                CallAnswer.Reply.ANSWER -> return Result(if (CallAnswer.press(c.answer)) "" else "לא הצלחתי לענות", Action.DONE)
                CallAnswer.Reply.DECLINE -> return Result(if (CallAnswer.press(c.decline)) "דחיתי" else "לא הצלחתי לדחות", Action.DONE)
                else -> {}
            }
        }

        // השתקה ("אל תקריא הודעות") היא פקודה שלילית מכוונת – לפני שער השלילה
        Mute.command(t, context)?.let { return Result(it, Action.DONE) }
        // שאלת יומן = מידע בלבד, גם "אל תוסיף כלום רק תגיד מה יש" (Issue #3) – לפני שער השלילה
        DayPlanCommands.info(t, context)?.let { return Result(it) }
        // שלילה לפני כל כלל אחר: "אל תפעיל מוזיקה" לא מפעיל, "לא צריך לשלוח" לא שולח
        if (isNegated(t)) return Result("בסדר, לא עושה.", Action.DONE)
        // Muse: "שאל את מיוז…", "מה מיוז ענה"
        MuseCommands.handle(raw, t, context, confirm)?.let { return Result(it) }

        // "תחזור על זה", "שקט לרבע שעה", "תדליק פנס"
        Repeat.command(t)?.let { return Result(it) }
        AutoReply.command(t, context, confirm)?.let { return Result(it) }
        FlashlightTool.parse(t)?.let { return Result(run(FlashlightTool, JSONObject().put("on", it), context, confirm), Action.DONE) }

        // "עוזי, תקלה [מה קרה]" – מסמן ביומן את הרגע + תמונת מצב
        BugMark.parse(t)?.let { return Result(BugMark.mark(context, it)) }

        // ספירת מזומן (לפני "זהו"/"תודה" – כשסופרים, "זהו" = סיום ספירה)
        CashCount.command(raw, context)?.let { (reply, more) -> return Result(reply, if (more) Action.CONTINUE else Action.NONE) }

        // חלונית ניווט צפה: "תכבה חלונית ניווט" (לפני פקודות "תכבה…" אחרות)
        NavOverlay.command(t, context)?.let { return Result(it) }
        // מצב HUD (שמשה) / משקפיים
        Hud.command(t)?.let { return Result(it) }
        Glasses.command(t, context)?.let { return Result(it) }
        // שגרות במילה אחת + מתי לצאת
        Routines.command(t, context)?.let { (reply, music) -> return Result(reply, if (music) Action.MUSIC_AFTER else Action.DONE) }
        if (t.startsWith("מתי לצאת") || t.contains("מתי אני צריך לצאת") || t.contains("מתי כדאי לצאת") || t.contains("מתי אני יוצא") ||
            t.contains("מתי לזוז") || t.contains("מתי צריך לצאת")
        ) return Result(LeaveAlert.answer(context))
        // תזכורות לפי מקום + שמירת מקומות, זיכרון אישי
        PlaceAlerts.command(t, context)?.let { return Result(it) }
        Memory.command(t, context, confirm)?.let { return Result(it) }

        // דוח מצב / מי אתה
        if (t in setOf("דוח מצב", "סטטוס", "תמונת מצב", "עדכון מצב", "סטטוס מערכות", "תן לי דוח מצב", "תן לי תמונת מצב", "מה הסטטוס", "דו״ח מצב", "דוח"))
            return Result(Persona.statusReport(context))
        if (t in setOf("מי אתה", "מה אתה", "מי זה עוזי", "תציג את עצמך", "מה השם שלך", "איך קוראים לך"))
            return Result(Persona.intro(context))
        if (t in setOf("תודה", "תודה רבה", "זהו", "זה הכל", "זה הכול", "סיימנו", "ביי", "יאללה ביי", "אין צורך", "לא צריך"))
            return Result(Persona.thanks(context), Action.DONE)
        if (t.contains("שיחה חדשה") || t == "תתחיל מחדש") return Result("בסדר, מתחילים שיחה חדשה.", Action.NEW_CONVERSATION)
        if (t in setOf("מה אתה יודע", "מה את יודעת", "מה אתה יודע לעשות", "מה את יודעת לעשות", "עזרה", "מה אפשר לעשות", "מה אפשר להגיד", "מה אפשר לבקש"))
            return Result(HELP)

        // תקציב משפחתי: "הוצאתי 200 על דלק", "כמה נשאר להוציא"
        budgetCommand(t, context, confirm)?.let { return it }

        // יומן עוזי (Time Blocking): "תשבץ לי…", "מה הבלוק הבא", "תזיז את הפגישה בשעה", "תבטל את הפגישה…"
        DayPlanCommands.handle(t, context, confirm)?.let { return Result(it) }

        // משימות וסדר יום
        taskCommand(t, raw, context, confirm)?.let { return Result(it) }

        // תזכורות ויומן
        if (isReminderRequest(t)) {
            val p = HebrewTime.parse(t) ?: return null // בלי זמן ברור – ה-AI ינסה
            branchCallback(p.rest, context)?.let { c ->
                val input = JSONObject().put("name", c.name)
                    .put("datetime", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US).format(java.util.Date(p.at)))
                return Result(run(BranchRemindTool, input, context, confirm))
            }
            val input = JSONObject()
                .put("text", p.rest.ifBlank { "תזכורת" })
                .put("datetime", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US).format(java.util.Date(p.at)))
            return Result(run(SetReminderTool, input, context, confirm))
        }
        // פניות סניף
        branchCommand(t, context, confirm)?.let { return Result(it) }
        // הודעות: "מה פספסתי", "מה כתב דני", "תגיד לדני שאני בדרך"
        // עוזר יומי: שיחות שלא נענו, שעון, חניה, ערב, מספר, מיקום
        dailyCommand(t, context, confirm)?.let { return Result(it) }
        dictateTarget(t, context)?.let { return Result("", Action.DICTATE, it) }
        messageCommand(t, context, confirm)?.let { return Result(it) }
        callCommand(t, context, confirm)?.let { return Result(it) }

        // סיכום בוקר ומזג אוויר
        val evening = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 17
        if (evening && t in setOf("סיכום", "סיכום יום", "סיכום יומי", "תעדכן אותי"))
            return Result(run(EveningTool, JSONObject(), context, confirm))
        if (t.startsWith("בוקר טוב") || t.contains("סיכום בוקר") || t.contains("סיכום יומי") || t.contains("תדרוך") ||
            t in setOf("סיכום", "סיכום יום", "מה המצב היום", "מה קורה היום", "תעדכן אותי", "מה חדש היום")
        ) return Result(run(MorningTool, JSONObject(), context, confirm))
        if (t.contains("מזג") || t.contains("ירד גשם") || t.contains("יורד גשם") || t.contains("יהיה גשם") ||
            t.contains("כמה מעלות") || t.contains("צריך מטריה") || t.contains("צריך מטרייה") || t.contains("קר בחוץ") || t.contains("חם בחוץ")
        ) {
            val day = if (t.contains("מחר")) "tomorrow" else "today"
            return Result(run(WeatherTool, JSONObject().put("day", day), context, confirm))
        }

        // פתקים ורשימת קניות (לפני "מה יש לי" של היומן)
        listCommand(raw, context, confirm)?.let { return Result(it) }
        if (t.contains("תזכור") && has(t, "תמחק", "מחק", "תבטל", "תמחקי", "תבטלי"))
            return Result(run(CancelReminderTool, JSONObject().put("query", ""), context, confirm))
        if (t.contains("תזכורות") && (t.contains("מה") || t.contains("אילו") || t.contains("איזה") || t.contains("יש לי")))
            return Result(run(ListRemindersTool, JSONObject(), context, confirm))
        if (t.contains("מה יש לי") || t.contains("מה ביומן") || t.contains("מה בלוז") || t.contains("מה התוכניות") ||
            t.contains("מה התכניות") || t.contains("יש לי משהו") || t.contains("מה מתוכנן")
        ) {
            val offset = when {
                t.contains("מחרתיים") -> 2
                t.contains("מחר") -> 1
                else -> 0
            }
            return Result(Agenda.summary(context, offset))
        }

        if (t.contains("שעה") && (t.contains("מה") || t.contains("כמה")) && !t.contains("עוד"))
            return Result("השעה " + run(DateTimeTool, JSONObject(), context, confirm).substringAfterLast(", "))
        if (t.contains("תאריך") || t.contains("איזה יום") || t == "מה היום" || t.contains("מה היום בשבוע"))
            return Result("היום " + run(DateTimeTool, JSONObject(), context, confirm).substringBeforeLast(", "))
        if (t.contains("סוללה") || t.contains("בטריה") || t.contains("בטרייה"))
            return Result("הסוללה " + run(BatteryTool, JSONObject(), context, confirm))

        CarVolume.command(context, t)?.let { return Result(it) } // "עוצמה 70", "תשמור את העוצמה לרכב"
        musicControl(t)?.let { return Result(Music.run(context, it)) }
        musicSearch(t)?.let { return Result(Music.playSearch(context, it)) }
        if (isMusicPlay(t)) return Result(Music.run(context, Music.Action.PLAY))

        // "תשתמש בגוגל מפות" / "עבור לוויז" → רק שמירת הבחירה (בלי לפתוח כלום, לכן בלי אישור)
        NavigationManager.choiceCommand(t)?.let { p ->
            NavigationManager.saveProvider(context, p)
            return Result("בסדר, מעכשיו מנווט ב${p.label}")
        }

        // "נווט בווייז לכתובת…" / "נווט לתל אביב בגוגל מפות" → האפליקציה שנאמרה (ונשמרת אחרי אישור), אחרת האחרונה
        val (navApp, navText) = NAV_VERBS.firstOrNull { t.startsWith("$it ") }
            ?.let { NavigationManager.extractProvider(t) } ?: (null to t)
        if (navApp != null && navDestination(navText) == null) return Result("לאן לנווט?")
        navDestination(navText)?.let { d ->
            // "סע הביתה" / "נווט לעבודה" → הכתובות השמורות
            val prefs = Prefs(context)
            val saved = when (d) {
                "הביתה", "בית", "הבית" -> prefs.homeAddress.ifBlank { return Result("עוד לא שמרת כתובת בית. הגדרות ← ניווט.") }
                "עבודה", "העבודה", "לעבודה" -> prefs.workAddress.ifBlank { return Result("עוד לא שמרת כתובת עבודה. הגדרות ← ניווט.") }
                else -> null
            }
            val dest = saved ?: d
            val input = JSONObject().put("destination", dest)
            if (navApp != null) input.put("app", navApp.key)
            return Result(run(NavigateTool, input, context, confirm))
        }
        // "תפתח את יוטיוב" – אחרון, ורק אם יש אפליקציה כזו; אחרת ה-AI ("תפתח רשימה חדשה")
        OpenAppTool.parse(t)?.let { q -> OpenAppTool.open(q, context)?.let { return Result(it, Action.DONE) } }
        return null
    }

    private suspend fun run(
        tool: AssistantTool,
        input: JSONObject,
        context: Context,
        confirm: suspend (String) -> Boolean,
    ): String {
        if (tool.needsConfirmation && !confirm(tool.confirmationPrompt(input))) return "בוטל."
        return tool.run(input, context)
    }

    /** תקציב משפחתי (אפליקציית התקציב, `FamilyBudget`) */
    /** "הוצאתי 200" בלי על מה → מחכים לתשובה ("על דלק") עד 40 שניות */
    private var pendingExpense: Double? = null
    private var pendingAt = 0L

    /** "תרשום הוצאה" לבד (כרטיס התקציב במסך הבית) → "כמה ועל מה?" → התשובה הבאה */
    private var pendingFullAt = 0L

    private suspend fun budgetCommand(t: String, context: Context, confirm: suspend (String) -> Boolean): Result? {
        if (pendingFullAt > 0) {
            val fresh = System.currentTimeMillis() - pendingFullAt < 40_000
            pendingFullAt = 0L
            if (fresh && t !in setOf("לא", "בטל", "עזוב", "לא משנה")) {
                val sp = FamilyBudget.parseSpoken(t)
                if (sp != null && sp.what.isNotBlank()) {
                    return Result(run(AddExpenseTool, JSONObject().put("amount", sp.amount).put("description", sp.what), context, confirm))
                }
                if (sp != null) {
                    pendingExpense = sp.amount
                    pendingAt = System.currentTimeMillis()
                    return Result("על מה ${FamilyBudget.money(sp.amount)}?", Action.CONTINUE)
                }
            }
        }
        pendingExpense?.let { amount ->
            pendingExpense = null
            if (System.currentTimeMillis() - pendingAt < 40_000 && t !in setOf("לא", "בטל", "עזוב", "לא משנה")) {
                val what = t.split(" ").filter { it.isNotBlank() && it != "על" }.joinToString(" ").trim()
                if (what.isNotBlank() && what.split(" ").size <= 6) {
                    val input = JSONObject().put("amount", amount).put("description", what)
                    return Result(run(AddExpenseTool, input, context, confirm))
                }
            }
        }
        val isAdd = t.startsWith("הוצאתי ") || t.startsWith("שילמתי ") ||
            listOf("תרשום הוצאה", "רשום הוצאה", "תוסיף הוצאה", "הוסף הוצאה", "תכניס הוצאה").any { t.startsWith(it) }
        if (isAdd) {
            if (t in setOf("תרשום הוצאה", "רשום הוצאה", "תוסיף הוצאה", "הוסף הוצאה", "תכניס הוצאה")) {
                pendingFullAt = System.currentTimeMillis()
                return Result("כמה ועל מה?", Action.CONTINUE)
            }
            val sp = FamilyBudget.parseSpoken(t) ?: return null // בלי סכום – ה-AI ינסה
            if (sp.what.isBlank()) {
                pendingExpense = sp.amount
                pendingAt = System.currentTimeMillis()
                return Result("על מה ${FamilyBudget.money(sp.amount)}?", Action.CONTINUE)
            }
            val input = JSONObject().put("amount", sp.amount).put("description", sp.what)
            return Result(run(AddExpenseTool, input, context, confirm))
        }
        val asks = t.contains("כמה נשאר להוציא") || t.contains("כמה נשאר בתקציב") || t.contains("מצב התקציב") ||
            t.contains("מה עם התקציב") || t.startsWith("כמה הוצאתי") || t.startsWith("כמה הוצאנו") ||
            (t.startsWith("כמה נשאר ב") && !t.contains("זמן") && !t.contains("דקות") && !t.contains("נסיעה") && !t.contains("סוללה"))
        if (!asks) return null
        // קטגוריה: "כמה נשאר בסופר", "כמה הוצאתי על דלק", "כמה נשאר בתקציב של מסעדות"
        val cat = Regex("(?:בתקציב של|על|בקטגוריה|בקטגוריית) (.+)$").find(t)?.groupValues?.get(1)
            ?: Regex("^כמה נשאר ב(\\S+)$").find(t)?.groupValues?.get(1)?.takeIf { it != "תקציב" }
        val c = cat?.let { " $it ".replace(Regex(" (?:החודש|במחזור|השבוע)(?= )"), " ").trim() }.orEmpty()
            .takeIf { it !in setOf("", "להוציא", "החודש", "במחזור") }.orEmpty()
        return Result(FamilyBudget.summary(context, c))
    }

    private fun has(t: String, vararg words: String) = words.any { " $t ".contains(" $it ") }
    private fun mentionsMusic(t: String) = t.contains("מוזיקה") || t.contains("מוסיקה") || t.contains("שיר")

    /** עצירה, דילוג, ווליום */
    private fun musicControl(t: String): Music.Action? = when {
        t.contains("שיר הבא") || t.contains("תעביר שיר") || t.contains("העבר שיר") || t.contains("שיר אחר") ||
            has(t, "תדלג", "דלג") || t in setOf("הבא", "הבא בבקשה", "תעביר") -> Music.Action.NEXT
        t.contains("שיר קודם") || t.contains("השיר הקודם") || t.contains("תחזיר שיר") || t == "הקודם" ->
            Music.Action.PREVIOUS
        has(t, "תגביר", "הגבר", "תגבירי") || t.contains("יותר חזק") || t.contains("תעלה ווליום") ||
            t.contains("תעלה את הווליום") || t.contains("תעלה את המוזיקה") -> Music.Action.LOUDER
        has(t, "תנמיך", "הנמך", "תנמיכי") || t.contains("יותר חלש") || t.contains("יותר בשקט") ||
            t.contains("תוריד ווליום") || t.contains("תוריד את הווליום") || t.contains("תוריד את המוזיקה") ->
            Music.Action.QUIETER
        t in setOf("השהה", "תשהה", "פאוז") -> Music.Action.PAUSE
        mentionsMusic(t) && has(t, "עצור", "תעצור", "תעצרי", "השהה", "תשהה", "כבה", "תכבה", "תפסיק", "די", "תשתיק") ->
            Music.Action.PAUSE
        else -> null
    }

    private val PLAY_VERBS = listOf(
        "תשים לי", "שים לי", "תנגן לי", "נגן לי", "תשמיע לי", "תפעיל לי", "תשימי לי", "תנגני לי",
        "תשים", "שים", "תנגן", "נגן", "תשמיע", "השמע", "תפעיל", "הפעל", "תפעילי", "תשימי", "תנגני", "תשמיעי",
    )

    /** "תפעיל X" שהוא לא שיר */
    private val NOT_SONG = listOf(
        "מצב", "ניווט", "את הניווט", "וויז", "ווייז", "waze", "טיימר", "שעון", "בלוטוס", "פנס", "את הפנס",
        "רמקול", "את הרמקול", "מזגן", "תזכורת", "רדיו", "את הרדיו", "וייפיי", "wifi", "מיקום", "את המיקום",
    )

    /** "נגן עומר אדם" → "עומר אדם". "תשים מוזיקה" → null (הפעלה רגילה). */
    private fun musicSearch(t: String): String? {
        val verb = PLAY_VERBS.firstOrNull { t.startsWith("$it ") } ?: return null
        var rest = t.removePrefix(verb).trim()
        for (p in listOf("את השיר ", "את ", "שירים של ", "שיר של ", "השיר ", "שיר ")) rest = rest.removePrefix(p)
        rest = rest.trim()
        if (NOT_SONG.any { rest == it || rest.startsWith("$it ") }) return null
        if (rest.length < 2 || rest in setOf("מוזיקה", "מוסיקה", "משהו", "שיר", "שירים", "את המוזיקה", "מוזיקה בבקשה", "המוזיקה", "המוסיקה", "השירים", "לי מוזיקה"))
            return null
        return rest
    }

    private fun isMusicPlay(t: String): Boolean =
        t in setOf("מוזיקה", "מוסיקה", "שיר", "שירים", "נגן", "תנגן", "פליי", "תמשיך לנגן") ||
            (mentionsMusic(t) && has(t, "תפעיל", "הפעל", "תדליק", "תשים", "שים", "נגן", "תנגן", "תמשיך", "המשך", "תחזיר"))

    /** "נווט לתל אביב" → "תל אביב". "תנווט ללוד" → "לוד". */
    private fun navDestination(t: String): String? {
        val verb = NAV_VERBS.firstOrNull { t.startsWith("$it ") } ?: return null
        var rest = t.removePrefix(verb).trim()
        rest = rest.removePrefix("אל ").removePrefix("עד ").trim()
        if (rest.startsWith("ל") && rest.length > 2) rest = rest.substring(1)
        rest = rest.trim().removePrefix("הכתובת ").removePrefix("כתובת ").trim()
        if (rest == "כתובת" || rest == "הכתובת") return null
        return rest.takeIf { it.length >= 2 }
    }

    private fun isReminderRequest(t: String): Boolean =
        listOf("תזכיר לי", "תזכירי לי", "להזכיר לי", "תקבע תזכורת", "תעשה לי תזכורת", "תרשום תזכורת", "תזכורת ל")
            .any { t.startsWith(it) || t.contains(" $it") }

    // ───── פניות סניף ─────

    private val BRANCH_WORDS = listOf("פניות", "פנייה", "פניה", "בסניף", "הסניף", "לקוחות")

    /** "לחזור לכהן" / "להתקשר ללקוח כהן" + יש פנייה פתוחה אחת בשם הזה → תזכורת בפניות סניף */
    private fun branchCallback(rest: String, context: Context): BranchCase? {
        val m = Regex("^(?:לחזור|להתקשר|לענות|לטפל|לדבר|לחזור עם תשובה)\\s+(?:אל |עם |ל|ב)?(.+)$").find(rest.trim()) ?: return null
        var name = m.groupValues[1].trim()
        for (p in listOf("לקוח ", "הלקוח ", "הלקוחה ", "לקוחה ", "פנייה של ", "הפנייה של ")) name = name.removePrefix(p)
        name = name.removePrefix("של ").trim()
        if (name.length < 2 || !Branch.installed(context)) return null
        return Branch.find(context, name)?.singleOrNull()
    }

    /** null = לא פקודת פניות סניף */
    private suspend fun branchCommand(t: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        val aboutBranch = BRANCH_WORDS.any { t.contains(it) }

        // "מה כתב כהן?" – רק אם יש פנייה כזו (אחרת אולי זה וואטסאפ אישי / AI)
        Regex("^מה (?:כתב|כתבה|רצה|רצתה|ביקש|ביקשה|שלח|שלחה) (?:הלקוח |הלקוחה |לקוח )?(.+)$").find(t)?.let { m ->
            val name = m.groupValues[1].removeSuffix(" בסניף").trim()
            if (!Branch.installed(context)) return null
            val hits = Branch.find(context, name) ?: return null
            if (hits.isEmpty()) return null
            return run(BranchMessageTool, JSONObject().put("name", name), context, confirm)
        }

        // "תסגור את הפנייה של כהן"
        if (has(t, "תסגור", "סגור", "תסגרי") && (t.contains("פני") || t.contains("לקוח"))) {
            var name = t.substringAfter(" ").trim()
            for (p in listOf("את הפנייה של ", "את הפניה של ", "הפנייה של ", "הפניה של ", "פנייה של ", "פניה של ",
                "את הפנייה ", "את הפניה ", "של ", "את ", "הלקוח ", "לקוח ", "ללקוח ")) name = name.removePrefix(p)
            name = name.removeSuffix(" בסניף").trim()
            if (name.isBlank() || name.startsWith("פני")) return "של איזה לקוח לסגור את הפנייה?"
            return run(BranchCloseTool, JSONObject().put("name", name), context, confirm)
        }

        val asks = has(t, "כמה", "מה", "יש", "תקריא", "תגיד", "תעדכן", "איזה", "אילו") || t.startsWith("עדכון")
        val filter = when {
            t.contains("תלונות") || t.contains("תלונה") -> "complaint"
            t.contains("תקלות") || (t.contains("תקלה") && aboutBranch) -> "fault"
            t.contains("הצעות מחיר") || t.contains("הצעת מחיר") -> "quote"
            aboutBranch && (t.contains("תזכורות") || t.contains("לחזור")) -> "remind"
            t.contains("דחוף") || t.contains("דחופ") -> if (aboutBranch || t == "מה הדחוף" || t == "מה דחוף") "summary" else null
            aboutBranch -> "summary"
            else -> null
        } ?: return null
        if (!asks) return null
        if (!aboutBranch && filter != "complaint" && filter != "summary") return null
        if (!Branch.installed(context)) return if (aboutBranch) "אפליקציית פניות סניף לא מותקנת בטלפון." else null
        return run(BranchCasesTool, JSONObject().put("filter", filter), context, confirm)
    }

    // ───── הודעות ─────

    private val SEND_VERBS = "תענה|תעני|ענה|עני|תגיד|תגידי|תשלח|תשלחי|שלח|שלחי|תכתוב|תכתבי|תחזיר|תחזירי"

    /** null = לא פקודת הודעות */
    private suspend fun messageCommand(t: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        if (t.contains("מה פספסתי") || t.contains("מה פיספסתי") || t.contains("מי כתב לי") || t.contains("מי שלח לי") ||
            t.contains("הודעות חדשות") || t.contains("יש הודעות") || t.contains("יש לי הודעות") || t == "הודעות" ||
            t.contains("מה הגיע") || t.contains("מי חיפש אותי")
        ) return run(MissedMessagesTool, JSONObject(), context, confirm)

        // "מה כתב דני" (אחרי פניות סניף – שם פנייה קודמת)
        Regex("^מה (?:כתב|כתבה|כתבו|שלח|שלחה|שלחו|רצה|רצתה) (?:לי )?(.+)$").find(t)?.let { m ->
            val name = m.groupValues[1].trim()
            Messages.find(name) ?: return null
            return run(ReadMessageTool, JSONObject().put("name", name), context, confirm)
        }
        if (t == "תקריא" || t == "תקריא את ההודעה" || t == "מה כתבו" || t == "תקריא הודעה")
            return run(ReadMessageTool, JSONObject().put("name", ""), context, confirm)

        // "שלח הודעה לאמא שאני מאחר" / "תשלח וואטסאפ לדני כהן אני בדרך" → איש קשר
        val tw = t.replace(Regex("\\s+(?:ב|ל)?(?:וואטסאפ|ווטסאפ|ווצאפ|וואצאפ|וטסאפ|ואטסאפ)(?:\\s+(?:עסקי|ביזנס))?(?=\\s|$)"), "").trim()
        val saidWhatsApp = tw != t || t.contains("הודעה") || t.contains("הודעת")
        if (saidWhatsApp) Regex("^(?:$NEW_VERBS)\\s+(?:הודעה\\s+|הודעת\\s+)?ל(.+)$").find(tw)?.let { m0 ->
            return sendToName(m0.groupValues[1].trim(), context, confirm)
        }

        // "תגיד לדני שאני בדרך" / "תענה לו שאני מאחר" / "תענה שאני בדרך"
        val m = Regex("^($SEND_VERBS)(?:\\s+ל(\\S+(?:\\s+\\S+)?))?\\s+ש(.+)$").find(tw) ?: return null
        val verb = m.groupValues[1]
        var name = m.groupValues[2].trim()
        val body = dropConnector("ש" + m.groupValues[3].trim())
        val pronoun = name in setOf("ו", "ה", "הם", "הן", "אחרון", "אחרונה")
        if (pronoun) name = ""
        if (name.isEmpty()) {
            // בלי שם – "תגיד לו ש…" או "תענה שאני בדרך" (למי שכתב אחרון)
            if (!pronoun && !verb.contains("ענ") && !verb.contains("תחזיר")) return null
        } else if (name.length < 2) {
            return null // "תגיד לי ש…"
        } else if (Messages.find(name) == null) {
            val first = name.substringBefore(" ")
            if (first.length >= 2 && Messages.find(first) != null) {
                name = first
            } else {
                // אין ממנו הודעה – הודעה חדשה בוואטסאפ לאיש קשר (רק "תגיד/תשלח/תכתוב", לא "תענה")
                if (verb.contains("ענ")) return null
                return sendToName(m.groupValues[2].trim() + " " + body, context, confirm)
            }
        }
        val target = Messages.find(name) ?: return null
        if (target.reply == null) return "אי אפשר לענות ל${target.sender} מכאן."
        val onWay = body.startsWith("אני בדרך") || body.startsWith("אני כבר בדרך") || body == "אני מגיע" || body == "אני מגיעה"
        return if (onWay) run(OnMyWayTool, JSONObject().put("name", name), context, confirm)
        else run(ReplyMessageTool, JSONObject().put("name", name).put("text", body), context, confirm)
    }

    private val NEW_VERBS = "תשלח|תשלחי|שלח|שלחי|תכתוב|תכתבי|כתוב"

    /** "שלח הודעה לאמא" / "תכתוב לדני בוואטסאפ" (בלי תוכן) → שם, כדי לשאול "מה לכתוב?" */
    private fun dictateTarget(t: String, context: Context): String? {
        val tw = t.replace(Regex("\\s+(?:ב|ל)?(?:וואטסאפ|ווטסאפ|ווצאפ|וואצאפ|וטסאפ|ואטסאפ)(?:\\s+(?:עסקי|ביזנס))?(?=\\s|$)"), "").trim()
        val m = Regex("^(?:$NEW_VERBS)\\s+(?:הודעה\\s+|הודעת\\s+)?ל(\\S+(?:\\s+\\S+)?)$").find(tw) ?: return null
        if (tw == t && !t.contains("הודעה") && !t.contains("הודעת")) {
            // "תכתוב לדני" בלי "הודעה"/"וואטסאפ" – רק אם זה מועדף
            if (Favorites.match(context, m.groupValues[1]) == null) return null
        }
        val name = m.groupValues[1].trim()
        if (name.length < 2 || name.substringAfter(" ", "x").startsWith("ש")) return null
        return name
    }

    // ───── משימות וסדר יום ─────

    private val ADD_TASK = Regex(
        "^(?:תוסיף|תוסיפי|הוסף|תרשום|תרשמי|תכניס|תשים|רשום)(?: לי)? (?:משימה|משימות|מטלה|מטלות|למשימות|לרשימת המשימות|לסדר היום|לסדר יום)(?: חדשה| חדשות)?(?: ש)?:?\\s+(.+)$"
    )
    private val ADD_TASK2 = Regex("^(?:תוסיף|תוסיפי|הוסף|תרשום|תכניס|רשום)(?: לי)? (.+?) (?:למשימות|לרשימת המשימות|לסדר היום)(.*)$")

    private val TASK_WORD = Regex("(?:^|\\s)(?:ה|ל|את ה)?(?:משימות|משימה|מטלות|מטלה|משימות יומיות)(?:\\s|$)")
    private val TASK_ACTION = Regex("^(?:תוסיף|תוסיפי|הוסף|תרשום|תרשמי|תכניס|תשים|רשום|תמחק|מחק|תוריד|הורד|תעביר|העבר|תדחה|דחה|תזיז|סיימתי|עשיתי|ביצעתי|גמרתי|תסמן|סמן|בוצע)\\s")

    /** null = לא פקודת משימות */
    private suspend fun taskCommand(t: String, raw: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        // הוספה: "תוסיף משימה למחר בשמונה להתקשר לבנק", "תוסיף לי משימות להיום ספירת מזומן, בנק"
        // (על הטקסט עם הפסיקים – כדי לפצל כמה משימות)
        val tr = raw.replace(Regex("[?!.״\"']"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        val addText = ADD_TASK.find(tr)?.groupValues?.get(1)
            ?: ADD_TASK2.find(tr)?.let { it.groupValues[1] + " " + it.groupValues[2] }
            ?: Regex("^משימה(?: חדשה)?:? (.+)$").find(tr)?.groupValues?.get(1)
        if (addText != null) {
            // כמה משימות: מופרדות בפסיק או "וגם"; היום/שעה שנאמרו בהתחלה חלים על כולן
            val first = Tasks.parse(addText)
            val parts = first.text.split(Regex("\\s*[,،;]\\s*|\\s+וגם\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return "מה המשימה?"
            val added = parts.map { p -> Tasks.add(context, p, first.day, if (parts.size == 1) first.minute else -1, first.important) }
            val where = Tasks.dayName(first.day).let { if (it == "בלי תאריך") "לרשימה (בלי תאריך)" else "ל$it" }
            return if (added.size == 1) "הוספתי $where: ${Tasks.label(added[0])}." + (if (added[0].reminderId != 0) " אזכיר לך בזמן." else "")
            else "הוספתי $where ${added.size} משימות: ${Lists.joinHe(added.map { it.text })}."
        }

        // סדר יום
        if (t.contains("סדר יום") || t.contains("סדר היום") || t.contains("מה התוכנית") || t.contains("מה התכנית") ||
            t.contains("תכנן לי את") || t.contains("איך נראה היום") || t.contains("איך נראה מחר")
        ) return run(DayPlanTool, JSONObject().put("day", if (t.contains("מחר")) "מחר" else "היום"), context, confirm)

        // רשימה – כל שאלה/בקשה על משימות שאינה הוספה/מחיקה/העברה/סימון:
        // "תן לי איזה משימות יש לי לעשות היום", "תקריא לי את המשימות", "משימות יומיות", "יש לי משימות?"
        val askTasks = TASK_WORD.containsMatchIn(t) && !TASK_ACTION.containsMatchIn(t)
        if (askTasks || t.contains("מה נשאר לי") || t.contains("מה נשאר להיום") || t.contains("מה נשאר לעשות") ||
            t.contains("יש לי לעשות") || t.contains("צריך לעשות היום") || t.contains("אני צריך לעשות")
        ) return run(ListTasksTool, JSONObject().put("day", if (t.contains("מחר")) "מחר" else if (t.contains("כל המשימות") || t.contains("כל המטלות")) "הכל" else "היום"), context, confirm)

        // בוצע: "סיימתי ספירת מזומן", "תסמן את הבנק כבוצע"
        Regex("^(?:סיימתי|עשיתי|ביצעתי|גמרתי|בוצע|בוצעה|תסמן(?: את)?|סמן(?: את)?)(?: עם)? (.+?)(?: כבוצע| כבוצעה| כגמור| בוצע)?$").find(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (Tasks.find(context, q) == null) return null
            return run(CompleteTaskTool, JSONObject().put("query", q), context, confirm)
        }

        // העברה: "תעביר את הבנק למחר", "תדחה את ספירת מזומן ליום חמישי"
        Regex("^(?:תעביר|העבר|תדחה|דחה|תזיז|תדחי)(?: את)? (?:המשימה )?(.+?) (?:ל|אל )(מחרתיים|מחר|היום|יום \\S+|ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)$").find(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (Tasks.find(context, q) == null) return null
            val w = m.groupValues[2].let { if (it.startsWith("יום")) "ב$it" else if (it in setOf("מחר", "מחרתיים", "היום")) it else "ביום $it" }
            return run(MoveTaskTool, JSONObject().put("query", q).put("when", w), context, confirm)
        }

        // מחיקה: "תמחק את המשימה בנק"
        Regex("^(?:תמחק|מחק|תוריד|הורד)(?: את)? (?:ה)?משימה (.+)$").find(t)?.let { m ->
            return run(DeleteTaskTool, JSONObject().put("query", m.groupValues[1].trim()), context, confirm)
        }
        Regex("^(?:תמחק|מחק|תוריד|הורד)(?: את)? (.+?) מ(?:ה)?משימות$").find(t)?.let { m ->
            return run(DeleteTaskTool, JSONObject().put("query", m.groupValues[1].trim()), context, confirm)
        }
        return null
    }

    // ───── עוזר יומי ─────

    private val EVENING_WORDS = listOf("בערב", "אחר הצהריים", "אחרי הצהריים", "אחה״צ", "אחהצ", "בלילה", "בצהריים", "בצהרים")

    /** null = לא פקודה יומית */
    private suspend fun dailyCommand(t: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        // שיחות שלא נענו / להחזיר צלצול
        if (t.contains("מי התקשר") || t.contains("מי צלצל") || t.contains("שיחות שלא נענו") || t.contains("שיחה שלא נענתה") ||
            t.contains("פספסתי שיח") || t.contains("שיחות שפספסתי")
        ) return run(MissedCallsTool, JSONObject(), context, confirm)
        Regex("^(?:תחזיר|תחזירי|החזר)\\s+(?:לו\\s+|לה\\s+)?(?:צלצול|שיחה)(?:\\s+ל(.+))?$").find(t)?.let { m ->
            val who = m.groupValues[1].trim()
            return if (who.length >= 2) run(PhoneCallTool, JSONObject().put("name", who), context, confirm)
            else run(CallBackTool, JSONObject(), context, confirm)
        }
        if (t in setOf("תתקשר בחזרה", "תתקשר אליו בחזרה", "תתקשר אליה בחזרה", "תחזור אליו", "תחזור אליה"))
            return run(CallBackTool, JSONObject(), context, confirm)

        // טיימר
        if (t.startsWith("טיימר") || Regex("^(?:תפעיל|הפעל|תשים|שים|תכוון|כוון|תעשה)(?: לי)? טיימר").containsMatchIn(t)) {
            var d = t.substringAfter("טיימר").trim()
            for (p in listOf("של ", "ל", "על ")) d = d.removePrefix(p)
            d = d.trim()
            Regex("^(\\d+) שניות$").find(d)?.let {
                return run(TimerTool, JSONObject().put("seconds", it.groupValues[1].toInt()), context, confirm)
            }
            val p = HebrewTime.parse("בעוד $d") ?: return "לכמה זמן? למשל: טיימר לעשר דקות."
            val sec = ((p.at - System.currentTimeMillis() + 500) / 1000).toInt()
            return run(TimerTool, JSONObject().put("seconds", sec), context, confirm)
        }

        // שעון מעורר: "תעיר אותי מחר בשש", "שעון מעורר לשש וחצי"
        if (t.contains("תעיר אותי") || t.contains("תעירי אותי") || t.contains("שעון מעורר") || t.contains("השכמה")) {
            val tt = t.replace("שעון מעורר ל", "שעון מעורר ב").replace("השכמה ל", "השכמה ב").replace("אותי ל", "אותי ב")
            val p = HebrewTime.parse(tt) ?: return "לאיזו שעה? למשל: תעיר אותי בשש וחצי."
            val c = java.util.Calendar.getInstance().apply { timeInMillis = p.at }
            var h = c.get(java.util.Calendar.HOUR_OF_DAY)
            val explicit24 = Regex("(?<!\\d)(1[3-9]|2[0-3])[:.]\\d\\d").containsMatchIn(t)
            if (h in 13..23 && EVENING_WORDS.none { t.contains(it) } && !explicit24) h -= 12 // שעון מעורר = בוקר
            return run(
                AlarmTool,
                JSONObject().put("hour", h).put("minute", c.get(java.util.Calendar.MINUTE)).put("label", p.rest.ifBlank { "עוזי" }),
                context, confirm,
            )
        }

        // חניה
        if (t.contains("איפה חניתי") || t.contains("איפה החניתי") || t.contains("איפה הרכב") || t.contains("איפה האוטו") ||
            t.contains("איפה השארתי את הרכב") || t.contains("איפה השארתי את האוטו") || t.contains("איפה החנייה") || t.contains("איפה החניה")
        ) return run(WhereParkedTool, JSONObject(), context, confirm)
        if (Regex("^(?:תנווט|נווט|קח אותי|תיקח אותי|איך מגיעים|תחזיר אותי)(?: חזרה)? (?:ל|אל )?(?:ה)?(?:רכב|אוטו|חניה|חנייה)$").containsMatchIn(t))
            return run(NavToCarTool, JSONObject(), context, confirm)
        if (t in setOf("חניתי כאן", "חניתי פה", "תשמור חניה", "תשמור חנייה", "תשמור איפה חניתי", "תזכור איפה חניתי", "תזכור שחניתי כאן"))
            return run(SaveParkingTool, JSONObject(), context, confirm)

        // זמן נסיעה – בלי AI
        if (Regex("(?:זמן נסיעה|כמה זמן (?:נסיעה )?|מתי אגיע|תוך כמה זמן אגיע|כמה זמן לוקח להגיע) ?(?:ל|אל )?(?:ה)?(עבודה|בית|הביתה)").containsMatchIn(t) ||
            t.contains("כמה זמן לעבודה") || t.contains("כמה זמן הביתה")
        ) {
            val home = t.contains("בית")
            return run(CommuteTool, JSONObject().put("to", if (home) "home" else "work"), context, confirm)
        }

        // סיכום ערב
        if (t.contains("סיכום ערב") || t.contains("סיכום לילה") || t.contains("מה מחכה לי מחר") || t == "לילה טוב" || t == "מה מחר")
            return run(EveningTool, JSONObject(), context, confirm)

        // "מה המספר של דני"
        Regex("^(?:מה|תן לי|תני לי|תגיד לי|תגידי לי|תגיד|תקריא)(?: את)? (?:המספר|הטלפון|מספר הטלפון|הנייד)(?: של)? (.+)$").find(t)?.let { m ->
            return run(ContactNumberTool, JSONObject().put("name", m.groupValues[1].trim().removePrefix("ל")), context, confirm)
        }

        // שליחת מיקום: "תשלח לאשתי את המיקום שלי", "שלח מיקום לאמא"
        val tw = " $t".replace(WA_WORDS, "").trim()
        val loc = "(?:את\\s+)?(?:המיקום|מיקום|איפה אני)(?:\\s+שלי)?(?:\\s+הנוכחי)?"
        val who = Regex("^(?:תשלח|שלח|תשלחי|שלחי|תשתף|שתף)\\s+ל(\\S+(?:\\s+\\S+)?)\\s+$loc$").find(tw)?.groupValues?.get(1)
            ?: Regex("^(?:תשלח|שלח|תשלחי|שלחי|תשתף|שתף)\\s+$loc\\s+(?:ל|עם\\s+)(.+)$").find(tw)?.groupValues?.get(1)
        if (who != null) return run(SendLocationTool, JSONObject().put("name", who.trim()), context, confirm)
        return null
    }

    // ───── שיחות ─────

    private val WA_WORDS = Regex("\\s+(?:ב|דרך |דרך ה|ב)?(?:וואטסאפ|ווטסאפ|ווצאפ|וואצאפ|וטסאפ|ואטסאפ)(?:\\s+(?:עסקי|ביזנס))?(?=\\s|$)")
    private val VIDEO_WORDS = Regex("\\s+(?:ב)?(?:שיחת )?(?:וידאו|וידיאו|ווידאו|ווידיאו)(?=\\s|$)")

    /** "תתקשר לאמא" (טלפון) / "תתקשר לאמא בוואטסאפ" / "שיחת וידאו עם דני". null = לא פקודת שיחה. */
    private suspend fun callCommand(t: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        val wa = WA_WORDS.containsMatchIn(" $t")
        val video = VIDEO_WORDS.containsMatchIn(" $t")
        val clean = " $t".replace(WA_WORDS, "").replace(VIDEO_WORDS, "").trim()
        var raw = Regex("^(?:תתקשר|תתקשרי|התקשר|התקשרי|תחייג|תחייגי|חייג|חייגי|תצלצל|תצלצלי|צלצל)(?:\\s+(?:אל|עם))?\\s+(.+)$")
            .find(clean)?.groupValues?.get(1)
        if (raw == null && video && listOf("שיחת", "תעשה", "תפתח", "תתחיל", "וידאו", "וידיאו").any { t.startsWith(it) }) {
            raw = Regex("^(?:(?:תעשה|תפתח|תתחיל)\\s+)?(?:עם\\s+)?(.+)$").find(clean)?.groupValues?.get(1)
        }
        raw = raw?.trim()?.takeIf { it.length >= 2 } ?: return null
        // "לאמא" → "אמא"; שם שמתחיל ב-ל (לאה) – מנסים גם כמו שהוא
        val candidates = listOf(raw.removePrefix("ל"), raw).filter { it.length >= 2 }.distinct()
        val target = candidates.firstOrNull { WhatsApp.findContact(context, it) != null }
            ?: return if (!WhatsApp.hasContacts(context)) "כדי להתקשר צריך לאשר גישה לאנשי קשר, או להוסיף מועדפים: הגדרות ← הודעות."
            else "לא מצאתי את ${candidates.first()} באנשי הקשר."
        return if (wa || video) run(WhatsAppCallTool, JSONObject().put("name", target).put("video", video), context, confirm)
        else run(PhoneCallTool, JSONObject().put("name", target), context, confirm)
    }

    /** "שאני מאחר" → "אני מאחר", אבל "שלום" נשאר */
    private fun dropConnector(body: String): String {
        if (!body.startsWith("ש") || body.length < 3) return body
        val after = body.substring(1)
        val ok = listOf(
            "אני", "אנחנו", "ה", "את", "אתם", "אתה", "תבוא", "תבואי", "תתקשר", "תתקשרי", "תחזור", "תחזרי", "תקנה", "תקני",
            "תביא", "תביאי", "יש", "אין", "לא", "צריך", "כבר", "מחר", "היום", "הוא", "היא", "זה", "אגיע", "נגיע",
            "אחזור", "אתקשר", "אאחר", "נתראה", "בסדר", "הכל", "הכול",
        )
        return if (ok.any { after.startsWith(it) }) after else body
    }

    /** "דני כהן שאני בדרך" / "אמא אני מאחר" → איש קשר + הודעה → send_whatsapp (עם אישור). null = לא נמצא. */
    private suspend fun sendToName(rest: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        val words = rest.split(" ").filter { it.isNotBlank() }
        if (words.size < 2) return null
        val anyFav = Favorites.match(context, words[0]) != null ||
            (words.size > 2 && Favorites.match(context, words.take(2).joinToString(" ")) != null)
        if (!anyFav && !WhatsApp.hasContacts(context))
            return "כדי לשלוח הודעה חדשה צריך לאשר גישה לאנשי קשר, או להוסיף מועדפים: הגדרות ← הודעות."
        for (n in listOf(2, 1)) {
            if (words.size <= n) continue
            val name = words.take(n).joinToString(" ")
            var body = words.drop(n).joinToString(" ")
            // אם שני המילים הראשונות הן שם אבל המילה השנייה היא כבר "שאני…" – ננסה מילה אחת
            if (n == 2 && words[1].startsWith("ש") && words[1].length > 2) continue
            if (WhatsApp.findContact(context, name) == null) continue
            body = dropConnector(body)
            if (body.isBlank()) return "מה לכתוב ל$name?"
            return run(SendWhatsAppTool, JSONObject().put("name", name).put("text", body), context, confirm)
        }
        return "לא מצאתי את ${words.first()} באנשי הקשר."
    }

    // ───── פתקים ורשימת קניות ─────

    private val ADD_VERBS = listOf(
        "תוסיף לי", "תוסיפי לי", "תוסיף", "תוסיפי", "הוסף", "תכניס", "תכניסי",
        "תרשום לי", "תרשמי לי", "תרשום", "תרשמי", "רשום", "תשים", "שים",
        "תכתוב לי", "תכתבי לי", "תכתוב", "תכתבי", "כתוב",
    )
    private val NOTE_VERBS = setOf("תרשום לי", "תרשמי לי", "תרשום", "תרשמי", "רשום", "תכתוב לי", "תכתבי לי", "תכתוב", "תכתבי", "כתוב")
    private val SHOP_TARGETS = listOf(
        "לרשימת הקניות", "ברשימת הקניות", "לרשימת קניות", "ברשימת קניות", "לרשימה של הקניות",
        "לרשימה", "ברשימה", "לקניות", "לסל הקניות", "לסל",
    )
    private val SHOP_NEED = listOf("צריך לקנות", "צריכים לקנות", "צריכה לקנות", "חסר לנו", "חסרים לנו", "נגמר לנו", "נגמרו לנו", "נגמרה לנו")
    private val DEL_VERBS = listOf(
        "תמחק", "תמחקי", "מחק", "תוריד", "תורידי", "הורד", "תסיר", "תסירי", "הסר",
        "תוציא", "תוציאי", "תנקה", "תנקי", "נקה", "תרוקן", "תרוקני",
    )
    private val SHOP_FROM = listOf(
        "מהרשימת הקניות", "מרשימת הקניות", "מרשימת קניות", "מהרשימה", "מהקניות",
        "את כל רשימת הקניות", "את רשימת הקניות", "רשימת הקניות", "רשימת קניות", "את כל הרשימה", "את הרשימה", "הרשימה",
    )
    private val NOTE_FROM = listOf("מהפתקים", "את כל הפתקים", "את הפתקים", "הפתקים", "את הפתק", "הפתק", "פתקים", "פתק")
    private val ALL_WORDS = setOf("", "הכל", "הכול", "את הכל", "את הכול", "כל", "את כל", "כבר הכל", "כבר הכול")
    private val READ_WORDS = arrayOf("מה", "תקריא", "תקריאי", "הקרא", "תגיד", "תגידי", "יש", "תראה", "תזכיר")

    private fun strip(s: String, phrases: List<String>): String {
        var r = " $s "
        for (p in phrases.sortedByDescending { it.length }) r = r.replace(" $p ", " ")
        return r.replace(Regex("\\s+"), " ").trim()
    }

    private fun cleanItem(s: String): String {
        var r = s.trim().trim(',', ':').trim()
        for (p in listOf("את ", "גם ")) r = r.removePrefix(p)
        return r.trim().trim(',', ':').trim()
    }

    /** "תרשום שהקוד הוא…" → "הקוד הוא…" (רק כשה-ש היא מילת חיבור) */
    private fun dropShe(s: String): String {
        if (!s.startsWith("ש")) return s
        val after = s.substring(1)
        val starts = listOf("ה", "צריך", "צריכה", "יש", "אני", "אנחנו", "לא", "מחר", "היום", "אמא", "אבא", "הוא", "היא", "כדאי", "חייב")
        return if (starts.any { after.startsWith(it) }) after else s
    }

    /** null = לא פקודת רשימה */
    private suspend fun listCommand(raw: String, context: Context, confirm: suspend (String) -> Boolean): String? {
        // כמו normalize, אבל שומרים פסיקים כדי לפצל פריטים
        val t = raw.replace(Regex("[?!.״\"']"), " ").replace(Regex("\\s*,\\s*"), ", ")
            .replace(Regex("\\s+"), " ").trim().lowercase()
        if (t.isEmpty()) return null
        val words = t.replace(",", " ")
        val mentionsShop = words.contains("רשימ") || words.contains("קניות")
        val mentionsNote = words.contains("פתק")
        val shop = JSONObject().put("list", "shopping")
        val notes = JSONObject().put("list", "notes")

        // מחיקה: "תמחק חלב מהרשימה", "תנקה את רשימת הקניות", "תמחק את הפתק על הבנק"
        DEL_VERBS.firstOrNull { t.startsWith("$it ") }?.let { verb ->
            if (!mentionsShop && !mentionsNote) return null
            if (words.contains("תזכור")) return null
            val noteList = mentionsNote && !words.contains("רשימת הקניות")
            var rest = strip(t.removePrefix(verb).trim(), if (noteList) NOTE_FROM else SHOP_FROM)
            rest = cleanItem(rest).removePrefix("על ").removePrefix("של ").trim()
            val input = if (noteList) notes else shop
            return if (rest in ALL_WORDS) run(ClearListTool, input, context, confirm)
            else run(RemoveFromListTool, JSONObject(input.toString()).put("item", rest), context, confirm)
        }

        // "קניתי חלב" / "קניתי הכל"
        if (t.startsWith("קניתי ") || t.startsWith("קנינו ")) {
            val rest = cleanItem(strip(t.substring(6), SHOP_FROM))
            return if (rest in ALL_WORDS) run(ClearListTool, shop, context, confirm)
            else run(RemoveFromListTool, JSONObject(shop.toString()).put("item", rest), context, confirm)
        }

        // הוספה בלי פועל: "צריך לקנות חלב", "נגמר לנו הלחם"
        SHOP_NEED.firstOrNull { t.startsWith("$it ") }?.let { p ->
            val rest = cleanItem(strip(t.removePrefix(p), SHOP_TARGETS))
            if (rest.isEmpty()) return null
            return run(AddToListTool, JSONObject(shop.toString()).put("items", rest), context, confirm)
        }
        SHOP_TARGETS.firstOrNull { t.startsWith("$it ") }?.let { p ->
            val rest = cleanItem(t.removePrefix(p))
            if (rest.isEmpty() || has(rest, *READ_WORDS)) return null
            return run(AddToListTool, JSONObject(shop.toString()).put("items", rest), context, confirm)
        }

        // הוספה עם פועל: "תוסיף חלב ולחם לרשימת הקניות", "תרשום פתק…", "תרשום שהקוד הוא…"
        ADD_VERBS.firstOrNull { t.startsWith("$it ") }?.let { verb ->
            val rest0 = t.removePrefix(verb).trim()
            if (words.contains("תזכורת") || words.contains("ביומן") || words.contains("פגישה")) return null
            val toShop = SHOP_TARGETS.any { " $rest0 ".contains(" $it ") } || rest0.contains("רשימת הקניות")
            if (toShop) {
                val rest = cleanItem(strip(rest0, SHOP_TARGETS + listOf("רשימת הקניות", "רשימת קניות")))
                if (rest.isEmpty()) return null
                return run(AddToListTool, JSONObject(shop.toString()).put("items", rest), context, confirm)
            }
            if (rest0.startsWith("הודעה") || rest0.startsWith("ל") && rest0.contains("הודעה") ||
                words.contains("וואטסאפ") || words.contains("ווטסאפ") || words.contains("סמס")
            ) return null // הודעות – ל-AI (עם אישור קולי)
            val isNote = verb in NOTE_VERBS || rest0.startsWith("פתק")
            if (!isNote) return null // "תשים שיר…" – למוזיקה / AI
            var rest = rest0.removePrefix("פתק חדש").removePrefix("פתק").trim().trim(':', ',').trim()
            rest = dropShe(rest.removePrefix("לי ").removePrefix("לעצמי ").trim())
            if (rest.length < 2) return null
            return run(AddToListTool, JSONObject(notes.toString()).put("items", rest), context, confirm)
        }
        if (t.startsWith("פתק ") || t.startsWith("פתק חדש ")) {
            val rest = dropShe(t.removePrefix("פתק חדש").removePrefix("פתק").trim().trim(':', ',').trim())
            if (rest.length < 2) return null
            return run(AddToListTool, JSONObject(notes.toString()).put("items", rest), context, confirm)
        }

        // קריאה: "מה ברשימה?", "מה צריך לקנות?", "תקריא את הפתקים"
        if (words.contains("מה צריך לקנות") || words.contains("מה לקנות") || words == "רשימת קניות" || words == "רשימת הקניות" ||
            (mentionsShop && has(words, *READ_WORDS))
        ) return run(GetListTool, shop, context, confirm)
        if (words.contains("מה רשמתי") || words == "פתקים" || words == "הפתקים" || (mentionsNote && has(words, *READ_WORDS)))
            return run(GetListTool, notes, context, confirm)
        return null
    }

    /** פקודה שלילית בתחילת המשפט. "אל תשכח…" / "אל תיתן לי לשכוח" הן בקשות – לא שלילה */
    fun isNegated(raw: String): Boolean {
        // מילות פתיחה לא משנות את הכוונה: "בבקשה אל תפעיל", "עוזי, אל תשלח", "רגע, לא צריך"
        var t = raw.trim()
        while (true) {
            val f = FILLERS.firstOrNull { t == it || t.startsWith("$it ") } ?: break
            t = t.removePrefix(f).trim()
        }
        if (Regex("^(אל|לא) (תשכח|תשכחי|תיתן לי לשכוח|תתן לי לשכוח|לשכוח)").containsMatchIn(t)) return false
        return Regex("^(אל ת\\S+|אל ל\\S+|לא ל\\S+|לא צריך|לא צריכה|אין צורך|אין צריך|בלי ל\\S+|עזוב|עזבי|לא משנה)( |$)").containsMatchIn(t)
    }

    private val FILLERS = listOf("היי עוזי", "עוזי", "בבקשה", "רגע", "אז", "טוב", "אוקיי", "אוקי", "תקשיב", "שמע", "אני מבקש", "אני מבקשת")

    private fun normalize(s: String) =
        HebNorm.routing(s).replace(Regex("[?!.,״\"']"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
}
