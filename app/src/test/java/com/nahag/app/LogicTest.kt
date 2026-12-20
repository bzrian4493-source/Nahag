package com.nahag.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** בדיקות לוגיקה טהורה – בלי Context */
class LogicTest {

    @Test fun idleNavNotification() {
        assertTrue(Hub.isIdleNav("Waze", "פועלת ברקע. יש ללחוץ לפתיחה."))
        assertTrue(Hub.isIdleNav("Waze is running in the background", "Tap to open"))
        assertFalse(Hub.isIdleNav("200 מ'", "פנה ימינה לרחוב הרצל"))
    }

    @Test fun bugMarkParse() {
        assertEquals("", BugMark.parse("תקלה"))
        assertEquals("המוזיקה נעצרה", BugMark.parse("יש תקלה המוזיקה נעצרה"))
        assertEquals("השיר נעצר", BugMark.parse("תקלה השיר נעצר"))
        assertNull(BugMark.parse("מה התקלה הכי נפוצה"))
    }

    @Test fun carVolumeLevel() {
        assertEquals(70, CarVolume.parseLevel("עוצמה 70"))
        assertEquals(70, CarVolume.parseLevel("ווליום 7"))
        assertEquals(80, CarVolume.parseLevel("תגביר ל-80 אחוז"))
        assertEquals(60, CarVolume.parseLevel("תוריד את הווליום לשישים אחוז"))
        assertEquals(100, CarVolume.parseLevel("עוצמה מקסימלית"))
        assertNull(CarVolume.parseLevel("תגביר"))
        assertNull(CarVolume.parseLevel("תגביר לי את המוזיקה"))
        assertTrue(CarVolume.isSaveCommand("תשמור את העוצמה לרכב"))
    }

    @Test fun speechForEar() {
        assertEquals("נותרו 8 דקות, 4.2 קילומטר", Speaker.forEar("נותרו 8 דק', 4.2 ק\"מ"))
        assertEquals("סוללה 40 אחוז", Speaker.forEar("סוללה 40%"))
        assertEquals("עלה 50 שקלים", Speaker.forEar("עלה 50₪"))
    }

    @Test fun wakeWordStrictWhileAudio() {
        assertEquals("מה השעה", WakeWord.match("היי עוזי מה השעה", strict = true))
        assertEquals("", WakeWord.match("היעוזי", strict = true))
        assertNull(WakeWord.match("עוזי בוא נרקוד", strict = true))
        assertNull(WakeWord.match("היי נהג", strict = true))
        assertNull(WakeWord.match("ואז אמרתי לו היי עוזי", strict = true))
        assertEquals("", WakeWord.match("עוזי"))
    }

    @Test fun wakeWord() {
        assertEquals("מה השעה", WakeWord.match("היי עוזי מה השעה"))
        assertEquals("", WakeWord.match("היי עוזי"))
        assertEquals("", WakeWord.match("עוזי"))
        assertNull(WakeWord.match("שלום מה נשמע"))
    }

    @Test fun hebrewNumbers() {
        assertEquals(3.0, HebNum.parse(listOf("שלוש"))!!, 0.0)
        assertEquals(15.0, HebNum.parse(listOf("חמש", "עשרה"))!!, 0.0)
        assertEquals(350.0, HebNum.parse(listOf("שלוש", "מאות", "וחמישים"))!!, 0.0)
        assertEquals(1200.0, HebNum.parse(listOf("אלף", "ומאתיים"))!!, 0.0)
        assertEquals(3000.0, HebNum.parse(listOf("שלושת", "אלפים"))!!, 0.0)
        assertEquals(1250.0, HebNum.parse(listOf("1250"))!!, 0.0)
        assertNull(HebNum.parse(listOf("שולחן")))
    }

    @Test fun cashItems() {
        val a = CashCount.parseItems("שלוש של מאתיים וחמש של מאה")!!
        assertEquals(2, a.size)
        assertEquals(1100.0, a.sumOf { it.amount }, 0.0)

        val b = CashCount.parseItems("3 של 200 5 של 100 שתיים של חמישים")!!
        assertEquals(1200.0, b.sumOf { it.amount }, 0.0)

        val c = CashCount.parseItems("שלושה שטרות של מאתיים")!!
        assertEquals(600.0, c.sumOf { it.amount }, 0.0)

        val d = CashCount.parseItems("350 שקל")!!
        assertEquals(350.0, d.sumOf { it.amount }, 0.0)

        assertNull(CashCount.parseItems("תזכיר לי מחר"))
        assertNull(CashCount.parseItems("שלוש של שולחנות"))
    }

    @Test fun money() {
        assertEquals("1,250 שקל", CashCount.money(1250.0))
        assertEquals("10 שקל ו-50 אגורות", CashCount.money(10.5))
    }

    @Test fun placeNames() {
        assertEquals("סניף", PlaceAlerts.canon("לסניף"))
        assertEquals("עבודה", PlaceAlerts.canon("לעבודה"))
        assertEquals("עבודה", PlaceAlerts.canon("לחנות"))
        assertEquals("בית", PlaceAlerts.canon("הביתה"))
        assertEquals("בית", PlaceAlerts.canon("הבית"))
        assertEquals("אמא", PlaceAlerts.canon("לאמא"))
    }

    @Test fun callWords() {
        val a = CallAnswer.Reply.ANSWER; val d = CallAnswer.Reply.DECLINE; val m = CallAnswer.Reply.SILENCE
        for (x in listOf("ענה", "תענה", "כן", "כן תענה", "שנייה אני עונה", "אוקיי")) assertEquals(x, a, CallAnswer.reply(x))
        for (x in listOf("דחה", "תדחה", "לא", "לא עכשיו", "אני לא עונה", "לא לענות")) assertEquals(x, d, CallAnswer.reply(x))
        // באג: "אל תענה" ענה לשיחה
        for (x in listOf("אל תענה", "תשתיק", "תתעלם")) assertEquals(x, m, CallAnswer.reply(x))
        for (x in listOf("אל תדחה", "לכן חשבתי", "מי זה", "לענות או לדחות", "אמרתי לו את זה אתמול כן", "")) assertNull(x, CallAnswer.reply(x))
        // באמצע משפט: רק פקודה מפורשת
        assertEquals(a, CallAnswer.reply("תענה", partial = true))
        for (x in listOf("כן", "לא", "אל", "אל תענה")) assertNull(x, CallAnswer.reply(x, partial = true))
        // לא אחרי שאלה – "כן" של נוסע לא עונה
        assertNull(CallAnswer.reply("כן", afterQuestion = false))
        assertEquals(a, CallAnswer.reply("ענה", afterQuestion = false))
    }

    @Test fun hebrewTime() {
        val now = Calendar.getInstance().apply { set(2026, 11, 13, 10, 0, 0) }.timeInMillis
        val p = HebrewTime.parse("מחר בשמונה להתקשר לבנק", now)
        assertNotNull(p)
        val c = Calendar.getInstance().apply { timeInMillis = p!!.at }
        assertEquals(14, c.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, c.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun taskParse() {
        val p = Tasks.parse("למחר בשמונה להתקשר לבנק, חשוב")
        assertEquals(Tasks.dayKey(1), p.day)
        assertTrue(p.important)
        assertTrue(p.text.contains("להתקשר לבנק"))
    }

    @Test fun diagRedactsPhones() {
        assertEquals("שלח ל-••• שלום", DiagLog.redact("שלח ל-0501234567 שלום"))
        assertEquals("מספר •••", DiagLog.redact("מספר 050-1234567"))
        assertEquals("ספירה 200 500 100 · 0.4 ש'", DiagLog.redact("ספירה 200 500 100 · 0.4 ש'"))
    }

    @Test fun budgetSpoken() {
        val a = FamilyBudget.parseSpoken("הוצאתי 200 על דלק")!!
        assertEquals(200.0, a.amount, 0.0); assertEquals("דלק", a.what)
        val b = FamilyBudget.parseSpoken("הוצאתי מאתיים שקל על סופר")!!
        assertEquals(200.0, b.amount, 0.0); assertEquals("סופר", b.what)
        val c = FamilyBudget.parseSpoken("שילמתי 85 במזומן במסעדה")!!
        assertEquals(85.0, c.amount, 0.0); assertTrue(c.what.contains("מזומן"))
        assertNull(FamilyBudget.parseSpoken("הוצאתי הרבה כסף"))
    }

    private val weather = "מחר בתל אביב יהיה חם, 27 מעלות, עם רוח קלה אחר הצהריים ובלי גשם"

    @Test fun bargeInIgnoresOwnVoice() {
        assertFalse(BargeIn.isInterrupt("מחר בתל אביב יהיה חם", weather, strict = false))
        // הזיהוי טועה קצת בהד, והמספר נכתב במילים
        assertFalse(BargeIn.isInterrupt("מחר תל אביב יהיה חם עשרים ושבע מעלות עם רוח קלה", weather, strict = false))
        // מילה אחת-שתיים מוזרות = טעות זיהוי, לא קטיעה
        assertFalse(BargeIn.isInterrupt("מחר בתל אביב יהיה שולחן", weather, strict = false))
    }

    @Test fun bargeInStopsAndKeepsRequest() {
        assertTrue(BargeIn.isInterrupt("מחר בתל אביב עוזי", weather, strict = true))
        assertEquals("כמה זמן הביתה", BargeIn.request("מחר בתל אביב עוזי כמה זמן הביתה", weather))
        assertEquals("", BargeIn.request("מחר בתל אביב עוזי", weather))
        assertEquals("עצור", BargeIn.request("מחר בתל תעצור אביב", weather))
        assertEquals("עצור את המוזיקה", BargeIn.request("מחר עצור את המוזיקה", weather))
        assertTrue(BargeIn.isInterrupt("יהיה חם תוסיף חלב לרשימה", weather, strict = false))
        assertEquals("תוסיף חלב לרשימה", BargeIn.request("יהיה חם תוסיף חלב לרשימה", weather))
        // בנהיגה / עם מוזיקה – נוסעים ורדיו לא קוטעים
        assertFalse(BargeIn.isInterrupt("יהיה חם תוסיף חלב לרשימה", weather, strict = true))
        // "עצור" שעוזי עצמו אומר לא קוטע
        assertFalse(BargeIn.isInterrupt("אפשר להגיד עצור", "אפשר להגיד עצור בכל רגע", strict = true))
    }

    @Test fun assistOverlayOnlyOverOtherApps() {
        assertTrue(AssistOverlay.shouldShow(enabled = true, canDraw = true, appOnScreen = false, panelOpen = false))
        assertFalse(AssistOverlay.shouldShow(enabled = true, canDraw = true, appOnScreen = true, panelOpen = false))
        assertFalse(AssistOverlay.shouldShow(enabled = true, canDraw = true, appOnScreen = false, panelOpen = true))
        assertFalse(AssistOverlay.shouldShow(enabled = true, canDraw = false, appOnScreen = false, panelOpen = false))
    }

    @Test fun verificationCodesAreNotSpoken() {
        for (s in listOf(
            "קוד האימות שלך הוא 482913", "סיסמה חד פעמית: 5521", "Your WhatsApp code: 123-456", "123456 is your verification code",
            "הקוד שלך לכניסה 99821",
        )) {
            assertTrue(s, SpokenMessage.isCode(s))
            assertFalse(s, SpokenMessage.line("הבנק", s, hideCodes = true).any { it.isDigit() })
            assertTrue(s, SpokenMessage.line("הבנק", s, hideCodes = false).any { it.isDigit() })
        }
        // קוד לשער מחבר, סכומים וטלפונים – מוקראים
        for (s in listOf("הקוד לשער 4521", "העברתי לך 2500 שקל", "ניפגש ב-18:30", "קוד האימות עוד לא הגיע"))
            assertFalse(s, SpokenMessage.isCode(s))
        assertEquals("דני כתב: תראה קישור מעולה", SpokenMessage.line("דני", "תראה https://example.com/a?b=1 מעולה", true))
    }

    @Test fun muteMinutes() {
        assertEquals(15, Mute.minutes("שקט לרבע שעה"))
        assertEquals(30, Mute.minutes("שקט חצי שעה"))
        assertEquals(60, Mute.minutes("תשתוק לשעה"))
        assertEquals(120, Mute.minutes("שקט לשעתיים"))
        assertEquals(20, Mute.minutes("שקט ל-20 דקות"))
        assertEquals(10, Mute.minutes("שקט לעשר דקות"))
        assertEquals(25, Mute.minutes("שקט לעשרים וחמש דקות"))
        assertNull(Mute.minutes("אל תקריא הודעות"))
    }

    @Test fun openAppMatching() {
        val apps = listOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business", "com.google.android.youtube" to "YouTube",
            "com.sec.android.app.camera" to "מצלמה", "com.bank.app" to "בנק הפועלים", "io.ymusic.android" to "YMusic",
        )
        assertEquals("com.whatsapp.w4b", OpenAppTool.match("וואטסאפ עסקי", apps))
        assertEquals("com.whatsapp", OpenAppTool.match("וואטסאפ", apps))
        assertEquals("com.google.android.youtube", OpenAppTool.match("יוטיוב", apps))
        assertEquals("com.sec.android.app.camera", OpenAppTool.match("המצלמה", apps))
        assertEquals("com.bank.app", OpenAppTool.match("בנק", apps))
        assertEquals("io.ymusic.android", OpenAppTool.match("ymusic", apps))
        assertNull(OpenAppTool.match("רשימה חדשה", apps))
        assertEquals("המצלמה", OpenAppTool.parse("תפתח את המצלמה"))
        assertNull(OpenAppTool.parse("מתי הבנק נפתח"))
    }

    @Test fun flashlightPhrases() {
        assertEquals(true, FlashlightTool.parse("תדליק את הפנס"))
        assertEquals(false, FlashlightTool.parse("תכבה פנס"))
        assertNull(FlashlightTool.parse("תזכיר לי לקנות פנס"))
        assertNull(FlashlightTool.parse("צריך לקנות פנס"))
    }

    @Test fun autoReplyOnlyExactFavorite() {
        val favs = listOf(Favorite("דניאל כהן", "050-1234567", "דני"), Favorite("אמא ❤️", "0521112222", ""))
        assertTrue(AutoReply.isExact("דניאל כהן", favs))
        assertTrue(AutoReply.isExact("אמא", favs))
        assertTrue(AutoReply.isExact("+972 50-123-4567", favs))
        // שם דומה או חלקי – אדם אחר
        for (s in listOf("דניאל", "דני", "דניאל כהן לוי", "אמא של יוסי", "+972 50-123-4568", "")) assertFalse(s, AutoReply.isExact(s, favs))
    }

    @Test fun autoReplyOncePerDrive() {
        val start = 100 * 3_600_000L
        val now = start + 10 * 60_000L
        assertTrue(AutoReply.due(0L, start, now))
        assertFalse(AutoReply.due(start + 60_000L, start, now + 5 * 3_600_000L)) // כבר ענינו בנסיעה הזו
        assertFalse(AutoReply.due(start - 5 * 60_000L, start, now)) // התנתק והתחבר – אותה נסיעה
        assertTrue(AutoReply.due(start - 3_600_000L, start, now))
    }

    @Test fun confirmNeedsClearYes() {
        for (x in listOf("כן", "כן תשלח", "תשלח לו", "יאללה", "אוקיי", "בטח כן")) assertTrue(x, YesNo.isYes(x))
        // "לכן" הכיל "כן" ואישר שליחה
        for (x in listOf("לכן חשבתי", "לא", "אל תשלח", "כן אבל לא עכשיו", "שכנה", "רגע", "מוכן", "", "אמרתי לאמא שהכול בסדר אצלנו היום כן"))
            assertFalse(x, YesNo.isYes(x))
    }

    @Test fun hypothesesPick() {
        // שם של מועדף בהשערה שנייה, כשהשם בראשונה לא מוכר
        val all = listOf("תתקשר לאימה", "תתקשר לאמא", "תתקשר לרמה")
        assertEquals("תתקשר לאמא", Hypotheses.refineName(all, listOf("אמא")) { false })
        assertEquals("יש איש קשר כזה – לא מחליפים", "תתקשר לאימה", Hypotheses.refineName(all, listOf("אמא")) { it == "אימה" })
        assertEquals("תתקשר לאימה", Hypotheses.refineName(all, listOf("דני")) { false })
        // לא שליחה/חיוג – לא נוגעים
        assertEquals("מה זה אימה", Hypotheses.refineName(listOf("מה זה אימה", "מה זה אמא"), listOf("אמא")) { false })
        // השערה שונה לגמרי, או משפט ארוך – לא מנסים
        assertEquals(listOf("שיר הבא"), Hypotheses.alternatives(listOf("שירה בא", "שיר הבא", "מה השעה עכשיו")))
        assertTrue(Hypotheses.alternatives(listOf("ספר לי על ההיסטוריה של העיר ירושלים", "ספר לי על ההיסטוריה של העיר ירושליים")).isEmpty())
    }

    @Test fun updateDigest() {
        val hex = "aac3e4ebd1d8ee42f8c8ab757f1f29c801f907add74fb84609b0097353723c9f"
        assertTrue(ApkCheck.digestMatches("sha256:$hex", hex.uppercase()))
        assertFalse(ApkCheck.digestMatches("sha256:${hex.dropLast(1)}0", hex))
        assertFalse("בלי טביעה – לא מתקינים", ApkCheck.digestMatches("", hex))
        assertFalse(ApkCheck.digestMatches("sha1:${hex}", "00$hex"))
    }

    @Test fun whatsappChatTitle() {
        val exp = listOf("דני כהן", "4567890", "אבא")
        assertTrue(WhatsApp.titleMatches("דני כהן", exp))
        assertTrue("כתיב אחר", WhatsApp.titleMatches("דניי כהן", exp))
        assertTrue("מספר בלי שם", WhatsApp.titleMatches("+972 52-456-7890", exp))
        assertFalse("צ'אט אחר", WhatsApp.titleMatches("משה לוי", exp))
        assertFalse(WhatsApp.titleMatches("+972 52-111-2222", exp))
        assertFalse("ציפייה ריקה = לא לוחצים", WhatsApp.titleMatches("דני כהן", emptyList()))
    }

    private fun at(text: String, now: Long): Calendar? =
        HebrewTime.parse(text, now)?.let { p -> Calendar.getInstance().apply { timeInMillis = p.at } }

    @Test fun hebrewTimeEdges() {
        val now = Calendar.getInstance().apply { set(2026, 11, 13, 10, 0, 0) }.timeInMillis
        at("מחר בשמונה פחות רבע לצאת", now)!!.let { assertEquals(14, it.get(Calendar.DAY_OF_MONTH)); assertEquals(7, it.get(Calendar.HOUR_OF_DAY)); assertEquals(45, it.get(Calendar.MINUTE)) }
        // 9 בלי בוקר/ערב = בוקר (כמו קודם); 8:50 כבר עבר ב-10:00 → מחר
        at("ב-9 פחות עשרה פגישה", now)!!.let { assertEquals(14, it.get(Calendar.DAY_OF_MONTH)); assertEquals(8, it.get(Calendar.HOUR_OF_DAY)); assertEquals(50, it.get(Calendar.MINUTE)) }
        at("בשלוש פחות רבע להתקשר", now)!!.let { assertEquals(14, it.get(Calendar.HOUR_OF_DAY)); assertEquals(45, it.get(Calendar.MINUTE)) }
        // חצות
        at("בשתים עשרה בלילה לכבות", now)!!.let { assertEquals(14, it.get(Calendar.DAY_OF_MONTH)); assertEquals(0, it.get(Calendar.HOUR_OF_DAY)) }
        at("ב-12 בערב לסגור", now)!!.let { assertEquals(0, it.get(Calendar.HOUR_OF_DAY)) }
        at("מחר בשתים עשרה בלילה", now)!!.let { assertEquals(15, it.get(Calendar.DAY_OF_MONTH)); assertEquals(0, it.get(Calendar.HOUR_OF_DAY)) }
        // צהריים נשאר 12
        at("מחר בשתים עשרה בצהריים", now)!!.let { assertEquals(12, it.get(Calendar.HOUR_OF_DAY)) }
        at("ב-8 בערב", now)!!.let { assertEquals(20, it.get(Calendar.HOUR_OF_DAY)) }
    }

    @Test fun rankHypotheses() {
        // פקודה מוכרת עם ביטחון קרוב מנצחת משפט לא מוכר
        val p = Ranker.pick(listOf("תתקשר לאימה", "תתקשר לאמא"), floatArrayOf(0.6f, 0.55f), listOf("אמא"))!!
        assertEquals("תתקשר לאמא", p.text)
        // ביטחון גבוה ברור – נשארים עם הראשונה
        assertEquals("מה השעה", Ranker.pick(listOf("מה השעה", "מה השעה עכשיו בעולם"), floatArrayOf(0.95f, 0.2f), emptyList())!!.text)
        // בלי ציונים: הראשונה עדיפה כשאין סיבה אחרת
        assertEquals("נגן שיר", Ranker.pick(listOf("נגן שיר", "נגן שירה"), null, emptyList())!!.text)
        // שתי פעולות שונות, ציונים קרובים = שאלת הבהרה
        val amb = Ranker.pick(listOf("נגן לבית", "נווט לבית"), floatArrayOf(0.45f, 0.6f), emptyList())!!
        assertTrue(amb.ambiguous)
        // רחוקות זו מזו – לא שואלים, נשארים עם הראשונה
        assertFalse(Ranker.pick(listOf("תוסיף חלב", "תתקשר לחלב"), floatArrayOf(0.5f, 0.5f), emptyList())!!.ambiguous)
        assertFalse(Ranker.pick(listOf("מה השעה", "מה השעה"), floatArrayOf(0.9f, 0.9f), emptyList())!!.ambiguous)
        assertNull(Ranker.pick(listOf(" ", ""), null, emptyList()))
        assertEquals("call", Ranker.action("היי עוזי, תתקשר לדני"))
    }

    @Test fun confirmFromAllHypotheses() {
        assertEquals(true, YesNo.decide("כן", listOf("כן", "קן")))
        assertEquals(true, YesNo.decide("כן, שלח", listOf("כן, שלח")))
        assertEquals(false, YesNo.decide("כן", listOf("כן", "לא")))
        assertEquals(false, YesNo.decide("לא", listOf("לא")))
        assertEquals("לא שמעתי – לשאול שוב", null, YesNo.decide(null, emptyList()))
        assertEquals("לא ברור – לשאול שוב", null, YesNo.decide("אולי", listOf("אולי")))
        assertEquals(null, YesNo.decide("לכן חשבתי", listOf("לכן חשבתי")))
    }

    @Test fun routingNormalization() {
        assertEquals("אחה\"צ", HebNorm.routing("אחה״צ"))
        assertEquals("שָׁלוֹם".let { HebNorm.routing(it) }, "שלום")
        assertEquals("תל אביב", HebNorm.routing("תל־אביב"))
        assertEquals("דני", HebNorm.bare("לדני"))
        assertEquals("לב", HebNorm.bare("לב"))
        assertEquals(1200L, Listen.COMMAND.completeMs)
        assertTrue(Listen.DICTATION.completeMs >= 2000 && Listen.CONFIRM.completeMs < Listen.COMMAND.completeMs)
    }

    @Test fun listenWithoutTokenOnlyWhenOpenOrDriving() {
        assertTrue(ListenGate.allowed(unlocked = true, driveMode = false))
        assertTrue(ListenGate.allowed(unlocked = false, driveMode = true))
        assertFalse(ListenGate.allowed(unlocked = false, driveMode = false))
    }

    @Test fun photoTaskValidation() {
        val now = 1_700_000_000_000L
        val src = PhotoTasks.SOURCE_PKG
        // תקין: כל הסוגים, עם/בלי מועד, caller תואם או חסר
        for (t in listOf("remind", "check", "send_customer", "followup")) {
            assertTrue(PhotoTasks.validate(t, "הערה", "מקט 123", 0, src, src, now))
            assertTrue(PhotoTasks.validate(t, null, null, now + 3_600_000, src, null, now))
        }
        // נדחה: סוג לא מוכר, מקור אחר, caller אחר, הערה ארוכה, מועד בעבר/רחוק מדי
        assertFalse(PhotoTasks.validate("delete", "", "", 0, src, src, now))
        assertFalse(PhotoTasks.validate(null, "", "", 0, src, src, now))
        assertFalse(PhotoTasks.validate("remind", "", "", 0, "com.evil.app", src, now))
        assertFalse(PhotoTasks.validate("remind", "", "", 0, src, "com.evil.app", now))
        assertFalse(PhotoTasks.validate("remind", "א".repeat(501), "", 0, src, src, now))
        assertFalse(PhotoTasks.validate("remind", "", "", now - 3_600_000, src, src, now))
        assertFalse(PhotoTasks.validate("remind", "", "", now + 400L * 86_400_000, src, src, now))
    }

    @Test fun photoTaskText() {
        assertEquals("📌 משימת תמונה: בדוק מלאי או מחיר – מקט 123 · 1,999 ₪",
            PhotoTasks.textFor("check", "מקט 123", "1,999 ₪"))
        assertEquals("📌 משימת תמונה: שלח ללקוח", PhotoTasks.textFor("send_customer", "", ""))
        // הערה זהה לא נכפלת
        assertEquals("📌 משימת תמונה: מעקב – כהן", PhotoTasks.textFor("followup", "כהן", "כהן"))
    }
}
