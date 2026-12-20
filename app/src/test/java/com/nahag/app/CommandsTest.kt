package com.nahag.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ניתוב פקודות: מה נענה מקומית (בלי AI) ומה עובר ל-AI. רץ עם Robolectric (Context אמיתי, SharedPreferences בזיכרון).
 * כל באג שנמצא אצל המשתמש → משפט חדש כאן.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommandsTest {
    private lateinit var ctx: Context
    private val no: suspend (String) -> Boolean = { false }
    private val yes: suspend (String) -> Boolean = { true }

    @Before fun setUp() {
        DayPlan.store = { AndroidCalStore(it.applicationContext) }
        ctx = ApplicationProvider.getApplicationContext()
        App.ctx = ctx
        ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit().clear().commit()
        Hud.on = false
    }

    private fun ask(s: String, confirm: suspend (String) -> Boolean = no) = runBlocking { LocalCommands.handle(s, ctx, confirm) }

    @Test fun tasksAreLocal() {
        // באג אמיתי: עבר ל-AI ולקח 30 שניות
        for (s in listOf(
            "תן לי איזה משימות יש לי לעשות היום", "תקריא לי את המשימות", "משימות יומיות",
            "מה המשימות להיום", "מה יש לי לעשות היום",
        )) assertNotNull("צריך להיות מקומי: $s", ask(s))
    }

    @Test fun songWordAloneIsLocal() {
        // באג אמיתי: "שיר" עבר ל-AI, לקח 29 שניות ונכשל
        for (s in listOf("שיר", "שירים")) assertNotNull("צריך להיות מקומי: $s", ask(s))
    }

    @Test fun geminiHistoryAcrossModels() {
        // באג אמיתי: 400 "Function call is missing a thought_signature" במודל הגיבוי אחרי כלי
        val user = org.json.JSONObject("""{"role":"user","parts":[{"text":"שיר"}]}""")
        val call = org.json.JSONObject(
            """{"role":"model","_model":"a","parts":[{"thought":true,"text":"x"},
               {"functionCall":{"name":"music"},"thoughtSignature":"SIG"},{"functionCall":{"name":"battery"}}]}""",
        )
        val same = GeminiEngine.contentsFor(listOf(user, call), "a").getJSONObject(1)
        assertEquals("SIG", same.getJSONArray("parts").getJSONObject(1).getString("thoughtSignature"))
        assertTrue(!same.has("_model"))
        val other = GeminiEngine.contentsFor(listOf(user, call), "b").getJSONObject(1)
        val parts = other.getJSONArray("parts")
        assertEquals(2, parts.length())
        assertEquals(GeminiEngine.DUMMY_SIGNATURE, parts.getJSONObject(0).getString("thoughtSignature"))
        assertTrue(!parts.getJSONObject(1).has("thoughtSignature"))
        assertTrue(!other.has("_model"))
        assertEquals("SIG", call.getJSONArray("parts").getJSONObject(1).getString("thoughtSignature")) // ההיסטוריה לא השתנתה
    }

    @Test fun addAndListTask() {
        val r = ask("תוסיף משימה להיום ספירת מזומן")
        assertNotNull(r)
        assertTrue(r!!.reply, r.reply.contains("ספירת מזומן"))
        assertTrue(ask("מה המשימות להיום")!!.reply.contains("ספירת מזומן"))
    }

    @Test fun cashCountFlow() {
        assertEquals(LocalCommands.Action.CONTINUE, ask("ספירת מזומן")!!.action)
        val add = ask("שלוש של מאתיים, חמש של מאה")!!
        assertTrue(add.reply, add.reply.contains("1,100"))
        assertTrue(ask("כמה יצא")!!.reply.contains("1,100"))
        assertTrue(ask("טעות")!!.reply.contains("600"))
        val end = ask("סיים ספירה")!!
        assertTrue(end.reply, end.reply.contains("600"))
        assertTrue(CashCount.lastText(ctx).contains("600"))
        assertNull(CashCount.current(ctx))
    }

    @Test fun cashAutoStart() {
        val r = ask("שלוש של מאתיים")!!
        assertTrue(r.reply, r.reply.contains("600"))
    }

    @Test fun memory() {
        assertTrue(ask("תזכור שהספק מגיע בימי שלישי")!!.reply.contains("נרשם"))
        assertTrue(ask("מה אתה זוכר על הספק")!!.reply.contains("שלישי"))
        // באג: "מה אתה יודע על X" נבלע בעזרה במקום ללכת ל-AI
        assertNull(ask("מה אתה יודע על פריז"))
        assertTrue(ask("תשכח את הספק", yes)!!.reply.contains("נשכח"))
        assertTrue(Memory.all(ctx).isEmpty())
    }

    @Test fun placeReminder() {
        val r = ask("תזכיר לי כשאגיע לסניף לבדוק את הקופה")!!
        assertTrue(r.reply, r.reply.contains("לבדוק את הקופה"))
        assertEquals("סניף", PlaceAlerts.alerts(ctx).single().place)
    }

    @Test fun bugMarkIsLocal() {
        assertNotNull(ask("תקלה"))
        assertNotNull(ask("תקלה המוזיקה נעצרה"))
    }

    @Test fun volumeIsLocal() {
        assertNotNull(ask("עוצמה 70"))
        assertNotNull(ask("תשמור את העוצמה לרכב"))
    }

    @Test fun hudCommand() {
        assertNotNull(ask("מצב שמשה"))
        assertTrue(Hud.on)
        ask("צא ממצב שמשה")
        assertTrue(!Hud.on)
    }

    @Test fun helpAndPersona() {
        assertNotNull(ask("עזרה"))
        assertNotNull(ask("מי אתה"))
        assertEquals(LocalCommands.Action.DONE, ask("תודה")!!.action)
    }

    @Test fun budgetIsLocal() {
        val add = ask("הוצאתי 200 על דלק")
        assertNotNull(add)
        assertEquals("בוטל.", add!!.reply) // אישור קולי לפני רישום ("לא" = בוטל)
        assertNotNull(ask("כמה נשאר להוציא"))
        assertNotNull(ask("כמה נשאר בסופר"))
        assertTrue(ask("כמה הוצאתי החודש")!!.reply.contains("התקציב")) // לא מותקן בבדיקה → הודעה ברורה
        // באג אמיתי: "תוסיף הוצאה של 200 שקל" בלי על מה → שואל, ואז "על דלק"
        val q = ask("תוסיף הוצאה של 200 שקל")!!
        assertEquals(LocalCommands.Action.CONTINUE, q.action)
        assertEquals("בוטל.", ask("על דלק")!!.reply)
        // כרטיס התקציב במסך הבית: "תרשום הוצאה" לבד → שואל, ואז "מאתיים על דלק"
        val full = ask("תרשום הוצאה")!!
        assertEquals(LocalCommands.Action.CONTINUE, full.action)
        assertEquals("בוטל.", ask("מאתיים על דלק")!!.reply)
    }

    @Test fun freeQuestionsGoToAi() {
        for (s in listOf("מה הבירה של צרפת", "ספר לי בדיחה", "כמה זה 15 אחוז מ-200")) assertNull("צריך ללכת ל-AI: $s", ask(s))
    }

    @Test fun stopWordsEndTheTurn() {
        for (w in listOf("עצור", "תפסיק", "מספיק", "תעצור")) assertEquals(w, LocalCommands.Action.STOP, ask(w)!!.action)
    }

    @Test fun followUpDefaults() {
        val p = Prefs(ctx)
        assertEquals(7, p.followUpSeconds)
        assertEquals(false, p.followUpDrive)
        // מי שכבר כיוון שיחה רציפה בגרסה קודמת – נשאר לו, גם בנהיגה
        ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit().putInt("follow_up_v2", 4).commit()
        assertEquals(4, p.followUpSeconds)
        assertEquals(true, p.followUpDrive)
        p.followUpSeconds = 0
        assertEquals(0, p.followUpSeconds)
    }

    /** החלון הצף נבנה ונפתח מ-ACTION_ASSIST בלי קריסה */
    @Test fun assistWindowOpens() {
        val i = android.content.Intent(android.content.Intent.ACTION_ASSIST).setPackage(ctx.packageName)
        assertNotNull(ctx.packageManager.resolveActivity(i, 0))
        val c = org.robolectric.Robolectric.buildActivity(AssistActivity::class.java, i).setup()
        assertTrue(AssistActivity.visible)
        c.pause().stop().destroy()
        assertEquals(false, AssistActivity.visible)
    }

    @Test fun muteAndResume() {
        val p = Prefs(ctx)
        assertEquals(LocalCommands.Action.STOP, ask("שקט")!!.action)
        assertEquals(false, Mute.active(p))
        assertTrue(ask("שקט לרבע שעה")!!.reply.contains("רבע שעה"))
        assertEquals(true, Mute.active(p))
        assertEquals(false, Mute.active(p, System.currentTimeMillis() + 16 * 60_000L))
        ask("תחזור להקריא")
        assertEquals(false, Mute.active(p))
        ask("אל תקריא הודעות")
        assertEquals(true, Mute.active(p))
    }

    @Test fun repeatLastReply() {
        Repeat.last = "הודעה חדשה מדני."
        assertEquals("הודעה חדשה מדני.", ask("תחזור על זה")!!.reply)
        assertEquals("הודעה חדשה מדני.", ask("מה אמרת?")!!.reply)
    }

    @Test fun flashlightAndUnknownAppAreSafe() {
        assertNotNull(ask("תדליק פנס")) // בלי פנס (מדמה) – תשובה, לא קריסה
        assertNull(ask("תפתח את אפליקציה שלא קיימת")) // עובר ל-AI
        assertTrue(ask("תוסיף פנס לרשימת הקניות")!!.reply.contains("פנס"))
    }

    private fun chat(sender: String, group: Boolean = false, mine: Boolean = false): ChatMsg {
        val pi = android.app.PendingIntent.getBroadcast(ctx, 0, android.content.Intent("test.REPLY"), android.app.PendingIntent.FLAG_MUTABLE)
        val action = android.app.Notification.Action.Builder(null as android.graphics.drawable.Icon?, "השב", pi)
            .addRemoteInput(android.app.RemoteInput.Builder("k").build()).build()
        return ChatMsg("key", sender, "מה קורה", 1, System.currentTimeMillis(), action, group = group, mine = mine)
    }

    private fun sentReplies(): List<String> = org.robolectric.Shadows.shadowOf(ctx as android.app.Application).broadcastIntents
        .filter { it.action == "test.REPLY" }
        .map { android.app.RemoteInput.getResultsFromIntent(it)?.getCharSequence("k").toString() }

    @Test fun autoReplyRules() {
        ctx.getSharedPreferences("auto_reply", Context.MODE_PRIVATE).edit().clear().commit()
        Favorites.save(ctx, listOf(Favorite("דניאל כהן", "0501234567", "דני"), Favorite("אמא", "0521112222", "")))
        val start = System.currentTimeMillis() - 60_000L
        fun go(m: ChatMsg, driving: Boolean = true) = AutoReply.handle(ctx, m, driving, start)

        assertEquals("כבוי כברירת מחדל", false, go(chat("דניאל כהן")))
        Prefs(ctx).autoReply = true
        assertEquals("לא בנהיגה", false, go(chat("דניאל כהן"), driving = false))
        assertEquals("קבוצה", false, go(chat("דניאל כהן", group = true)))
        assertEquals("הודעה שלי", false, go(chat("דניאל כהן", mine = true)))
        assertEquals("לא מועדף", false, go(chat("דניאל לוי")))
        assertTrue(sentReplies().isEmpty())

        assertEquals(true, go(chat("דניאל כהן")))
        assertEquals(listOf(AutoReply.DEFAULT_TEXT), sentReplies())
        assertEquals("פעם אחת בנסיעה", false, go(chat("דניאל כהן")))
        // עניתי לאמא בעצמי → לא לענות גם אוטומטית
        assertEquals(true, Hub.sendReply(ctx, chat("אמא"), "כבר מגיע"))
        assertEquals(false, go(chat("אמא")))
        assertEquals(2, sentReplies().size)
        assertTrue(ask("למי ענית")!!.reply.let { it.contains("דניאל כהן") && !it.contains("אמא") })
    }

    @Test fun autoReplyByVoiceNeedsYes() {
        val p = Prefs(ctx)
        ask("תפעיל מענה אוטומטי", yes)
        assertEquals("בלי מועדפים לא נדלק", false, p.autoReply)
        Favorites.save(ctx, listOf(Favorite("אמא", "0521112222", "")))
        ask("תפעיל מענה אוטומטי", no)
        assertEquals(false, p.autoReply)
        ask("תפעיל מענה אוטומטי", yes)
        assertEquals(true, p.autoReply)
        ask("תכבה מענה אוטומטי", no)
        assertEquals(false, p.autoReply)
    }

    /** כל פעולה שיוצאת החוצה / מוחקת: אישור קולי עם משפט ברור */
    @Test fun externalToolsNeedConfirmation() {
        App.ctx = ctx
        val external = setOf(
            "send_whatsapp", "whatsapp_call", "phone_call", "call_back", "send_location", "reply_message", "reply_on_my_way",
            "navigate", "add_calendar_event", "cancel_reminder", "clear_list", "delete_task", "branch_close_case", "branch_remind_case", "add_expense",
        )
        val byName = Tools.ALL.associateBy { it.name }
        val sample = org.json.JSONObject().put("name", "דני").put("text", "אני בדרך").put("destination", "תל אביב").put("id", "1")
            .put("title", "פגישה").put("list", "shopping").put("index", 1).put("query", "חלב").put("amount", 50).put("item", "חלב")
        for (n in external) {
            val t = byName[n] ?: throw AssertionError("כלי חסר: $n")
            assertTrue("$n בלי אישור", t.needsConfirmation)
            assertTrue("$n: משפט אישור ריק", t.confirmationPrompt(sample).isNotBlank())
        }
    }

    @Test fun internalIntentsNeedToken() {
        val i = android.content.Intent("com.nahag.app.WIDGET_ASK")
        assertFalse(IntentToken.valid(ctx, i))
        assertFalse(IntentToken.valid(ctx, i.putExtra(IntentToken.EXTRA, "guess")))
        assertTrue(IntentToken.valid(ctx, IntentToken.sign(ctx, android.content.Intent("x"))))
    }

    @Test fun apiKeyRoundTrip() {
        val p = Prefs(ctx)
        p.geminiKey = " AIzaTest123 "
        assertEquals("AIzaTest123", p.geminiKey)
        p.geminiKey = ""
        assertEquals("", p.geminiKey)
    }

    @Test fun negationDoesNothing() {
        for (t in listOf("אל תפעיל מוזיקה", "אל תשלח הודעה לאמא", "לא צריך לנגן כלום", "אל תדליק פנס", "אל תפעיל מענה אוטומטי", "לא לשלוח"))
            assertEquals(t, "בסדר, לא עושה.", ask(t)?.reply)
        assertFalse(ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).getBoolean("auto_reply_on", false))
        // אלה בקשות, לא שלילה
        assertFalse(LocalCommands.isNegated("אל תשכח לקנות חלב"))
        assertFalse(LocalCommands.isNegated("לא לשכוח את הפגישה"))
        assertFalse(LocalCommands.isNegated("תפעיל מוזיקה"))
    }

    @Test fun boughtMilkKeepsSoyMilk() {
        Lists.add(ctx, ListKind.SHOPPING, listOf("חלב סויה", "לחם"))
        ask("קניתי חלב", yes)
        assertEquals(listOf("חלב סויה", "לחם"), Lists.open(ctx, ListKind.SHOPPING).map { it.text }.sorted())
        ask("קניתי לחם", yes)
        assertEquals(listOf("חלב סויה"), Lists.open(ctx, ListKind.SHOPPING).map { it.text })
    }

    @Test fun corruptItemDoesNotWipeList() {
        val raw = """[{"id":1,"kind":"shopping","text":"חלב"},{"id":"x"},7,{"id":2,"kind":"shopping","text":"לחם"}]"""
        val (items, bad) = SafeJson.parse(raw) { o -> with(SafeJson) { o.needLong("id")?.let { it to (o.need("text") ?: return@parse null) } } }
        assertTrue(bad)
        assertEquals(listOf("חלב", "לחם"), items.map { it.second })
        assertTrue(SafeJson.parse("{oops") { it }.second)
        // מהשמירה עצמה: הגיבוי נשמר לפני שנדרס
        val sp = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)
        val key = "lists_v1"
        sp.edit().putString(key, raw).commit()
        assertEquals(2, Lists.all(ctx).size)
        assertEquals(raw, sp.getString("${key}_bak", null))
    }

    @Test fun movingTaskMovesItsReminder() {
        val tomorrow = Tasks.dayKey(1)
        val t = Tasks.add(ctx, "להתקשר לספק", tomorrow, minute = 10 * 60)
        assertTrue(t.reminderId != 0)
        Tasks.moveTo(ctx, t.id, Tasks.dayKey(2))
        val moved = Tasks.all(ctx).first { it.id == t.id }
        val r = Reminders.list(ctx).single()
        assertEquals(moved.reminderId, r.id)
        assertEquals(Tasks.atMillis(Tasks.dayKey(2), 600), r.at)
    }

    @Test fun missedRemindersBecomeOneSummary() {
        val sp = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)
        val old = System.currentTimeMillis() - 3_600_000
        val raw = org.json.JSONArray().apply {
            for (i in 1..3) put(org.json.JSONObject().put("id", i).put("text", "תזכורת $i").put("at", old))
            put(org.json.JSONObject().put("id", 9).put("text", "עתידית").put("at", System.currentTimeMillis() + 3_600_000))
        }.toString()
        sp.edit().putString("reminders", raw).commit()
        assertEquals(4, Reminders.list(ctx).size)
        Reminders.rescheduleAll(ctx)
        assertEquals(listOf("עתידית"), Reminders.list(ctx).map { it.text })
    }

    @Test fun sameTextTwiceIsTwoMessages() {
        val a = ChatMsg("k1", "דני", "כן", 1, 0L, null, "com.whatsapp", msgTime = 1000L)
        val b = a.copy(msgTime = 2000L)
        assertTrue(Hub.dedupeKey(a) != Hub.dedupeKey(b))
        assertEquals(Hub.dedupeKey(a), Hub.dedupeKey(a.copy(count = 2)))
    }

    @Test fun rememberNeedsYesFromAi() {
        assertTrue("remember_fact" in ChatEngine.ALWAYS_CONFIRM)
        assertTrue("read_message" in ChatEngine.UNTRUSTED_TOOLS)
    }

    private fun msg(key: String, sender: String, text: String) = ChatMsg(key, sender, text, 1, System.currentTimeMillis(), null, "com.whatsapp")

    /** הודעה מאדם אחר נכנסת בין ה"כן" לביצוע – התשובה עדיין לאדם שאושר */
    @Test fun replyStaysWithConfirmedSender() {
        Live.messages = listOf(msg("k-dani", "דני", "מתי אתה מגיע?"))
        val prompt = ReplyMessageTool.confirmationPrompt(org.json.JSONObject().put("name", "דני").put("text", "עוד רבע שעה"))
        assertTrue(prompt, prompt.contains("דני"))
        // "דניאל" כותב עכשיו ונכנס ראשון ברשימה – חיפוש מחדש היה בוחר בו
        Live.messages = listOf(msg("k-daniel", "דניאל", "היי"), msg("k-dani", "דני", "מתי אתה מגיע?"))
        assertEquals("k-daniel", Messages.find("דני")?.key)
        val (m, _) = Messages.takeLocked("דני")
        assertEquals("k-dani", m?.key)
        // נעילה חד־פעמית
        assertNull(Messages.takeLocked("דני").first)
    }

    @Test fun replyNeverGuessesRecipient() {
        Live.messages = listOf(msg("k1", "יוסי", "שלום"))
        // שם ריק – לא "האחרון"
        ReplyMessageTool.confirmationPrompt(org.json.JSONObject().put("name", "").put("text", "כן"))
        assertNull(Messages.takeLocked("").first)
        // ההודעה שאושרה נעלמה (נקראה/נמחקה) – עוצרים, לא מחפשים מישהו אחר
        Messages.lockReply("יוסי")
        Live.messages = listOf(msg("k2", "יוסי כהן", "עוד הודעה"))
        val (m, why) = Messages.takeLocked("יוסי")
        assertNull(m)
        assertTrue(why, why.contains("לא שלחתי"))
        // בלי אישור קודם – לא שולחים
        assertNull(Messages.takeLocked("יוסי").first)
        val r = kotlinx.coroutines.runBlocking { ReplyMessageTool.run(org.json.JSONObject().put("name", "יוסי").put("text", "x"), ctx) }
        assertTrue(r, r.contains("לא שלחתי"))
    }

    @Test fun negationInsideSentence() {
        for (t in listOf("בבקשה אל תפעיל מוזיקה", "עוזי אל תשלח הודעה לאמא", "רגע לא צריך לנגן", "טוב בבקשה אל תדליק פנס", "אל תשתיק", "בבקשה אל תשתיק את ההודעות"))
            assertEquals(t, "בסדר, לא עושה.", ask(t)?.reply)
        assertEquals(0L, ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).getLong("mute_until", 0L))
        // השתקה מפורשת עדיין עובדת
        assertTrue(ask("תשתיק הודעות")?.reply.orEmpty().contains("בלי הקראת"))
        assertFalse(LocalCommands.isNegated("בבקשה אל תשכח לקנות חלב"))
        assertFalse(LocalCommands.isNegated("תגיד לדני אל תבוא"))
    }

    /** שרת מדומה של הגשר: רושם בקשות, מחזיר תשובות לפי התור */
    private inner class FakeBridge {
        var online = true
        val posts = ArrayList<org.json.JSONObject>()
        val status = HashMap<String, Pair<String, String?>>()
        val tokens = ArrayList<String>()
        fun install() {
            Muse.http = { method, url, body, token ->
                tokens += token
                when {
                    !online -> -1 to ""
                    method == "POST" && url.endsWith("/tasks") -> {
                        val id = "srv${posts.size + 1}"
                        posts += org.json.JSONObject(body!!)
                        status[id] = "queued" to null
                        201 to """{"id":"$id","status":"queued"}"""
                    }
                    method == "GET" && url.contains("/tasks/") -> {
                        val id = url.substringAfterLast('/')
                        val e = status[id]
                        if (e == null) 404 to ""
                        else 200 to org.json.JSONObject().put("id", id).put("status", e.first).put("result", e.second ?: org.json.JSONObject.NULL).toString()
                    }
                    url.endsWith("/health") -> 200 to """{"ok":true}"""
                    else -> 400 to ""
                }
            }
        }
    }

    private fun museSetup(): FakeBridge {
        Prefs(ctx).museToken = "test-token"
        return FakeBridge().also { it.install() }
    }

    @Test fun museAskAndAnswer() {
        val b = museSetup()
        val r = ask("שאל את מיוז מה מצב ההזמנה של כהן?")
        assertTrue(r?.reply.orEmpty(), r?.reply.orEmpty().contains("העברתי למיוז"))
        assertEquals(1, b.posts.size)
        assertEquals("מה מצב ההזמנה של כהן?", b.posts[0].getString("text"))
        assertEquals("general", b.posts[0].getString("kind"))
        assertEquals("whatsapp", Muse.kindOf("תעביר בוואטסאפ לדני"))
        // עוד אין תשובה
        assertTrue(ask("מה מיוז ענה")?.reply.orEmpty().contains("עוד אין תשובה"))
        // Muse סיים
        b.status["srv1"] = "done" to "ההזמנה יצאה היום"
        val changed = Muse.poll(ctx)
        assertEquals(1, changed.size)
        val a = ask("מה מיוז ענה?")?.reply.orEmpty()
        assertTrue(a, a.contains("ההזמנה יצאה היום"))
        // לא מוקרא פעמיים, ואין עוד משימות פתוחות
        assertTrue(ask("מה מיוז ענה")?.reply.orEmpty().contains("אין שאלות פתוחות"))
        assertFalse(Muse.hasOpen(ctx))
        assertTrue("טוקן בכל בקשה", b.tokens.all { it == "test-token" || it.isEmpty() })
    }

    @Test fun museApprovalNeedsYes() {
        val b = museSetup()
        ask("תעביר למיוז תשלח ללקוח הצעת מחיר")
        b.status["srv1"] = "needs_approval" to "לשלוח לכהן הצעה של 2,000 שקל?"
        Muse.poll(ctx)
        // "לא" – ההחלטה נשלחת כ"לא מאושר" עם ה-id המקורי
        val r = ask("מה מיוז ענה", no)?.reply.orEmpty()
        assertTrue(r, r.contains("לא אישרתי"))
        assertEquals(2, b.posts.size)
        assertEquals("approval", b.posts[1].getString("kind"))
        assertEquals("srv1", b.posts[1].getString("ref"))
        assertTrue(b.posts[1].getString("text").startsWith("לא מאושר"))
        // שאלה שנייה, הפעם "כן"
        ask("שאל את מיוז עוד משהו")
        b.status["srv3"] = "needs_approval" to "לאשר?"
        Muse.poll(ctx)
        assertTrue(ask("מה מיוז ענה", yes)?.reply.orEmpty().contains("אישרתי"))
        assertTrue(b.posts.last().getString("text").startsWith("מאושר"))
    }

    @Test fun museOfflineQueueNoDuplicates() {
        val b = museSetup()
        b.online = false
        assertTrue(ask("שאל את מיוז מה קורה")?.reply.orEmpty().contains("אין חיבור"))
        assertEquals(0, b.posts.size)
        assertTrue(Muse.hasOpen(ctx))
        // עדיין אין רשת – לא נשלח, לא אובד
        Muse.flush(ctx)
        assertEquals(1, Muse.all(ctx).size)
        b.online = true
        assertTrue(Muse.flush(ctx))
        assertEquals(1, b.posts.size)
        // flush/poll חוזרים לא שולחים שוב
        Muse.flush(ctx); Muse.poll(ctx); Muse.flush(ctx)
        assertEquals(1, b.posts.size)
        assertEquals("srv1", Muse.all(ctx).single().serverId)
    }

    @Test fun museNotConfiguredAndParsing() {
        Muse.http = { _, _, _, _ -> throw AssertionError("לא אמור לפנות לרשת") }
        assertTrue(ask("שאל את מיוז משהו")?.reply.orEmpty().contains("לא מוגדר"))
        assertEquals("מה שלום כהן", MuseCommands.request("היי עוזי, תשאל את מיוז: מה שלום כהן"))
        assertEquals("לבדוק מיילים", MuseCommands.request("תעביר למיוז לבדוק מיילים"))
        assertNull(MuseCommands.request("שאל את דני מה קורה"))
        assertTrue(MuseCommands.isAnswer("מה מיוז ענה"))
        assertTrue(MuseCommands.isAnswer("יש תשובה ממיוז?"))
        assertFalse(MuseCommands.isAnswer("מה השעה"))
    }

    // ───── יומן עוזי (Time Blocking) ─────

    private class FakeCal(var ok: Boolean = true) : CalStore {
        val items = ArrayList<Block>()
        var nextId = 100L
        var inserts = 0
        override fun available() = ok
        override fun list(from: Long, to: Long) = items.filter { it.begin < to && it.end > from }
        override fun insert(title: String, begin: Long, end: Long): Long? { inserts++; val id = nextId++; items += Block(id, title, begin, end); return id }
        override fun move(id: Long, begin: Long, end: Long): Boolean {
            val i = items.indexOfFirst { it.id == id }; if (i < 0) return false
            items[i] = items[i].copy(begin = begin, end = end); return true
        }
        override fun delete(id: Long) = items.removeIf { it.id == id }
    }

    private val H = 3_600_000L
    private fun tomorrowAt(h: Double) = DayPlan.dayRange(System.currentTimeMillis(), 1).first + (h * H).toLong()

    /** מחר: בלוק עבודה קבוע 9–15:30, ילדים 15:30–17, פגישה עם כהן 9–10 */
    private fun calSetup(): FakeCal {
        val f = FakeCal()
        f.items += Block(1, "עבודה", tomorrowAt(9.0), tomorrowAt(15.5), recurring = true)
        f.items += Block(2, "ילדים", tomorrowAt(15.5), tomorrowAt(17.0), recurring = true)
        f.items += Block(3, "פגישה עם כהן", tomorrowAt(9.0), tomorrowAt(10.0))
        DayPlan.store = { f }
        return f
    }

    @Test fun dayPlanScheduleFreeSlotWithBuffer() {
        val f = calSetup()
        // "לא" – כלום לא נכתב
        assertTrue(ask("תשבץ לי הכנת דוח מחר בבוקר", no)?.reply.orEmpty().contains("לא שיבצתי"))
        assertEquals(0, f.inserts)
        val r = ask("תשבץ לי הכנת דוח מחר בבוקר", yes)?.reply.orEmpty()
        assertTrue(r, r.contains("שיבצתי"))
        assertEquals(1, f.inserts)
        val b = f.items.last()
        assertEquals("הכנת דוח", b.title)
        // אחרי כהן (10:00) + 10 דק' מרווח → 10:15, שעה
        assertEquals(tomorrowAt(10.25), b.begin)
        assertEquals(H, b.end - b.begin)
    }

    @Test fun dayPlanConflictWarnsAndDoesNotOverwrite() {
        val f = calSetup()
        var asked = ""
        val r = ask("תשבץ לי שיחה עם הבנק מחר בתשע") { p -> asked = p; false }?.reply.orEmpty()
        assertTrue(asked, asked.contains("יש כבר פגישה עם כהן"))
        assertTrue(r, r.contains("לא שיבצתי"))
        assertEquals(0, f.inserts)
        assertEquals(3, f.items.size)
    }

    @Test fun dayPlanMoveCancelAndNegation() {
        val f = calSetup()
        // שלילה – לא נוגעים
        ask("אל תזיז את הפגישה עם כהן בשעה", yes)
        assertEquals(tomorrowAt(9.0), f.items.first { it.id == 3L }.begin)
        // הזזה בשעה
        assertTrue(ask("תזיז את הפגישה עם כהן בשעה", yes)?.reply.orEmpty().contains("הזזתי"))
        assertEquals(tomorrowAt(10.0), f.items.first { it.id == 3L }.begin)
        // הזזה לשעה מדויקת שמתנגשת – מזהיר ולא דורס
        f.items += Block(4, "ספק מזגנים", tomorrowAt(12.0), tomorrowAt(13.0))
        val c = ask("תזיז את הפגישה עם כהן לשתים עשרה", yes)?.reply.orEmpty()
        assertTrue(c, c.contains("לא הזזתי"))
        assertEquals(tomorrowAt(10.0), f.items.first { it.id == 3L }.begin)
        // בלוק קבוע לא זז
        assertTrue(ask("תזיז את הבלוק ילדים בשעה", yes)?.reply.orEmpty().let { it.contains("קבוע") || it.contains("לא") })
        // ביטול – רק אחרי כן
        ask("תבטל את הפגישה עם כהן", no)
        assertTrue(f.items.any { it.id == 3L })
        assertTrue(ask("תבטל את הפגישה עם כהן", yes)?.reply.orEmpty().contains("ביטלתי"))
        assertFalse(f.items.any { it.id == 3L })
        assertTrue(f.items.any { it.id == 1L }) // הבלוק הקבוע נשאר
    }

    @Test fun dayPlanNextAndUnavailable() {
        val f = calSetup()
        val n = ask("מה הבלוק הבא")?.reply.orEmpty()
        assertTrue(n, n.contains("הבא") || n.contains("אין עוד בלוקים"))
        f.ok = false
        assertTrue(ask("תשבץ לי הכנת דוח מחר")?.reply.orEmpty().let { it.contains("עוזי") || it.contains("יומן") })
        assertEquals(0, f.inserts)
        // לא יומן – לא נתפס ("תעביר לדני", "תמצא לי מסעדה")
        assertNull(DayPlanCommands.let { kotlinx.coroutines.runBlocking { it.handle("תמצא לי מסעדה", ctx, no) } })
        assertEquals("calendar", Muse.kindOf("תשבץ לי ביומן את כל הפגישות של השבוע"))
    }

    @Test fun dayPlanParseWhen() {
        val now = System.currentTimeMillis()
        val a = DayPlan.parseWhen("הכנת דוח מחר בבוקר", now)
        assertEquals(1, a.day); assertEquals(9 * 60, a.from); assertNull(a.exact); assertEquals("הכנת דוח", a.rest)
        val b = DayPlan.parseWhen("לקוח כהן מחר בעשר לחצי שעה", now)
        assertEquals(30, b.minutes); assertEquals(tomorrowAt(10.0), b.exact); assertEquals("לקוח כהן", b.rest)
        val c = DayPlan.parseWhen("שעתיים לסידור מלאי מחר", now)
        assertEquals(120, c.minutes); assertEquals("סידור מלאי", c.rest)
    }

    @Test fun dayPlanCalendarName() {
        assertTrue(DayPlan.isUziName("עוזי"))
        assertTrue(DayPlan.isUziName("\u200Fעוזי "))
        assertTrue(DayPlan.isUziName("יומן עוזי"))
        assertTrue(DayPlan.isUziName("עוזי 🤖"))
        assertTrue(DayPlan.isUziName("Uzi"))
        assertFalse(DayPlan.isUziName("עוזיאל"))
        assertFalse(DayPlan.isUziName("משפחה"))
    }

    /** באג מדווח 19.12: "משימה של חצי שעה ביומן בשעה 10…" נרשם כמשימה במקום ביומן */
    @Test fun dayPlanTaskWordWithCalendarGoesToCalendar() {
        val f = calSetup()
        val r = ask("משימה של חצי שעה ביומן מחר בשעה 11 לבדוק מלאי", yes)?.reply.orEmpty()
        assertTrue(r, r.contains("שיבצתי"))
        val b = f.items.last()
        assertEquals("לבדוק מלאי", b.title)
        assertEquals(tomorrowAt(11.0), b.begin)
        assertEquals(30 * 60_000L, b.end - b.begin)
        assertTrue("לא נוצרה משימה", Tasks.today(ctx).none { it.text.contains("ביומן") })
        // "תוסיף ליומן פגישה עם כהן מחר בשתיים" – גם ליומן עוזי
        assertTrue(ask("תוסיף ליומן פגישה עם הספק מחר בשתיים", yes)?.reply.orEmpty().contains("שיבצתי"))
        assertEquals("פגישה עם הספק", f.items.last().title)
        // שאלה – לא משבצים
        val before = f.inserts
        ask("מה ביומן מחר")
        assertEquals(before, f.inserts)
        // משימה רגילה בלי "ביומן" – נשארת משימה
        ask("משימה חדשה להתקשר לבנק", yes)
        assertEquals(before, f.inserts)
    }

    /** באג מדווח 20.12 (Issue #3): "מה יש לי היום ביומן" ניסה להוסיף משימה. שאלה = מידע בלבד */
    @Test fun calendarQuestionNeverCreates() {
        val f = calSetup()
        val tasksBefore = Tasks.today(ctx).size
        var asked = false
        val spy: suspend (String) -> Boolean = { asked = true; true }
        for (s in listOf(
            "מה יש לי היום ביומן", "מה יש לי מחר ביומן", "מה הבלוק הבא שלי", "מתי אני פנוי מחר",
            "אל תוסיף כלום רק תגיד מה יש", "מה יש ביומן היום?", "יש לי פגישה מחר?",
        )) {
            val r = ask(s, spy)
            assertNotNull("צריך תשובה מקומית: $s", r)
            assertFalse("לא שואלים אישור בשאלה: $s", asked)
            assertFalse("לא 'בסדר, לא עושה': $s", r!!.reply.contains("לא עושה"))
        }
        assertEquals(0, f.inserts)
        assertEquals(tasksBefore, Tasks.today(ctx).size)
        assertTrue(ask("מה יש לי מחר ביומן")!!.reply.contains("פגישה עם כהן"))
        // יצירה – רק עם פועל מפורש
        assertTrue(ask("תוסיף לי היום ביומן פגישה עם הספק בשמונה בערב", yes)?.reply.orEmpty().let { it.contains("שיבצתי") || it.contains("עברה") || it.contains("אין זמן") })
        assertTrue(DayPlanCommands.isInfoQuestion("מה יש לי היום ביומן"))
        assertFalse(DayPlanCommands.isInfoQuestion("תוסיף לי היום ביומן פגישה"))
        assertTrue(DayPlanCommands.isInfoQuestion("אל תוסיף כלום רק תגיד מה יש"))
        assertFalse(DayPlanCommands.isInfoQuestion("אל תשלח רק תגיד מה הוא כתב"))
    }

    // ── טיוטה מ-Muse לפניות סניף (BranchInbox Issue #1) ──

    @Test fun branchDraftResultJson() {
        val (ok, _) = BranchDraft.resultJson("done", "```json\n{\"draft\":\"שלום, נבדוק ונחזור\",\"flags\":[\"stock\"]}\n```")
        assertEquals("שלום, נבדוק ונחזור", org.json.JSONObject(ok!!).getString("draft"))
        val (plain, _) = BranchDraft.resultJson("done", "שלום, נחזור אליך היום")
        assertEquals("שלום, נחזור אליך היום", org.json.JSONObject(plain!!).getString("draft"))
        assertNull(BranchDraft.resultJson("done", "  ").first)
        val (none, why) = BranchDraft.resultJson("needs_approval", "מה המחיר?")
        assertNull(none)
        assertTrue(why.orEmpty(), why.orEmpty().contains("מה המחיר?"))
        assertNull(BranchDraft.resultJson("lost", "").first)
    }

    @Test fun branchDraftNotSpoken() {
        val b = museSetup()
        assertTrue(Muse.askBranch(ctx, "${BranchDraft.PREFIX} {}", "7:req1"))
        assertEquals("general", b.posts[0].getString("kind"))
        assertTrue(b.posts[0].getString("text").startsWith(BranchDraft.PREFIX))
        b.status["srv1"] = "done" to "{\"draft\":\"שלום\"}"
        // התשובה חוזרת לפניות סניף (כאן לא מותקן) – לא נכנסת לתשובות שמוקראות
        assertTrue(Muse.poll(ctx).isEmpty())
        assertTrue(Muse.unread(ctx).isEmpty())
        assertFalse(Muse.hasOpen(ctx))
        assertTrue(ask("מה מיוז ענה")?.reply.orEmpty().contains("אין שאלות פתוחות"))
    }
}
