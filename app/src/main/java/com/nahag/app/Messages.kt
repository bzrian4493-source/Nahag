package com.nahag.app

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * הודעות (שלב 5): אילו אפליקציות מקריאים, הקראה אוטומטית בנהיגה, מצב פרטיות (רק שם השולח),
 * שעות שקטות, "מה פספסתי?" ותשובה "אני בדרך" עם זמן הגעה מהניווט.
 * כל שליחה – רק דרך כלי עם needsConfirmation (אישור קולי). היוצא מן הכלל היחיד: `AutoReply`.
 */
object Messages {

    /** אפליקציות הודעות מוכרות: חבילה → שם */
    val KNOWN = listOf(
        "com.whatsapp.w4b" to "וואטסאפ עסקי",
        "com.whatsapp" to "וואטסאפ",
        "com.google.android.apps.messaging" to "הודעות SMS (Google)",
        "com.samsung.android.messaging" to "הודעות SMS (סמסונג)",
        "org.telegram.messenger" to "טלגרם",
        "org.thoughtcrime.securesms" to "סיגנל",
        "com.facebook.orca" to "מסנג'ר",
    )
    val DEFAULT_APPS = setOf("com.whatsapp", "com.whatsapp.w4b")

    /** "חרדי חריש ⚙️ (68 הודעות)" → "חרדי חריש" – בלי אימוג'י ובלי מונה */
    fun cleanName(raw: String): String = raw
        .replace(Regex("\\(\\s*\\d+\\s*(?:הודעות|הודעה|messages?|new messages?)\\s*\\)"), "")
        .replace(Regex("[\\p{So}\\p{Sk}\\p{Cs}\\x{FE0F}\\x{200D}~]"), "")
        .replace(Regex("\\s+"), " ")
        .trim().trim('-', '·', ',', ':').trim()

    fun label(pkg: String): String = KNOWN.firstOrNull { it.first == pkg }?.second ?: "הודעות"

    /** האפליקציות מ-KNOWN שמותקנות בטלפון (וואטסאפ תמיד מוצג) */
    fun installed(ctx: Context): List<Pair<String, String>> = KNOWN.filter { (pkg, _) ->
        pkg == "com.whatsapp" || try {
            ctx.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** מתי התחיל מצב הנהיגה (לסיכום "מה פספסתי בנסיעה") */
    @Volatile
    var driveStart = 0L

    private val lastAnnounced = HashMap<String, Long>()

    // ───── שעות שקטות ─────

    private fun minutes(hhmm: String): Int? {
        val p = hhmm.split(":")
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    /** האם עכשיו שעות שקטות (גם טווח שעובר חצות, למשל 22:00–07:00) */
    fun isQuiet(prefs: Prefs, now: Calendar = Calendar.getInstance()): Boolean {
        if (!prefs.quietEnabled) return false
        val from = minutes(prefs.quietFrom) ?: return false
        val to = minutes(prefs.quietTo) ?: return false
        val cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return if (from <= to) cur in from until to else cur >= from || cur < to
    }

    // ───── הודעה חדשה ─────

    /** נקרא מ-NahagNotificationListener כשמגיעה הודעה חדשה. true = להציג את חלון "השמע / השב". */
    fun onIncoming(ctx: Context, m: ChatMsg): Boolean {
        val assistant = Assistant.get(ctx)
        val prefs = assistant.prefs
        val fav = Favorites.isFavorite(ctx, m.sender)
        val quiet = isQuiet(prefs)
        val answered = AutoReply.handle(ctx, m, assistant.driveMode, driveStart) // גם בשעות שקטות: השליחה שקטה
        if (quiet && !(fav && prefs.favBreakQuiet)) return false // נשמר בהתראות, נכנס ל"מה פספסתי", בלי חלון ובלי קול
        // קבוצות לא מוקראות בנהיגה (רק אם זה מועדף) – נכנסות ל"מה פספסתי"
        if (m.group && !fav) return !assistant.driveMode
        if (assistant.driveMode && prefs.msgAnnounce && !Mute.active(prefs) && (fav || !prefs.favOnlyAnnounce)) {
            val now = System.currentTimeMillis()
            // לא יותר מפעם בדקה לאותו צ'אט (קבוצות פעילות)
            if (now - (lastAnnounced[m.sender] ?: 0L) > 60_000L) {
                lastAnnounced[m.sender] = now
                assistant.announce(announceText(prefs, m) + if (answered) " עניתי שאתה נוהג." else "", force = quiet)
            }
        }
        return !prefs.favOnlyAnnounce || fav || !assistant.driveMode
    }

    private fun announceText(prefs: Prefs, m: ChatMsg): String =
        if (prefs.msgPrivacy) "הודעה חדשה מ${m.sender}."
        else SpokenMessage.line(m.sender, m.text, prefs.hideCodes, 220) // נקרא רק בנהיגה

    // ───── "מה פספסתי?" ─────

    fun missedSummary(ctx: Context): String {
        if (!Hub.hasAccess(ctx)) return "אין לי גישה להתראות. פתח את עוזי ולחץ 'אשר גישה' בכרטיס ההודעות."
        val prefs = Prefs(ctx)
        val calls = CallsLog.missed(ctx).let { l ->
            if (l.isEmpty()) "" else " שיחות שלא נענו: " + l.take(3).joinToString(", ") { it.name } + "."
        }
        val all = Live.messages
        if (all.isEmpty()) return "אין הודעות חדשות.$calls"
        val inDrive = Assistant.get(ctx).driveMode && driveStart > 0
        val list = if (inDrive) all.filter { it.time >= driveStart }.ifEmpty { all } else all
        // קודם אנשים (מועדפים בראש), אחר כך קבוצות – רק כמה
        val people = list.filter { !it.group }
            .sortedByDescending { (if (Favorites.isFavorite(ctx, it.sender)) 2 else 0) + (if (it.pkg == "com.whatsapp.w4b") 1 else 0) }
        val groups = list.filter { it.group }
        val parts = mutableListOf<String>()
        if (people.isNotEmpty()) {
            val names = people.take(4).joinToString(", ") { if (it.count > 1) "${it.sender} ${it.count}" else it.sender }
            val more = if (people.size > 4) " ועוד ${people.size - 4}" else ""
            parts += "מאנשים: $names$more."
        }
        if (groups.isNotEmpty()) {
            val g = groups.sumOf { it.count }
            parts += if (groups.size == 1) "בקבוצה ${groups.first().sender.substringAfter(" ב")}: ${count(g)}."
            else "ועוד ${count(g)} ב-${groups.size} קבוצות."
        }
        val head = if (inDrive && list !== all) "בזמן הנסיעה:" else ""
        val sb = StringBuilder(listOf(head, parts.joinToString(" ")).filter { it.isNotBlank() }.joinToString(" "))
        if (people.isNotEmpty()) {
            if (!prefs.msgPrivacy && people.size <= 2) {
                for (m in people.take(2)) sb.append(" ${SpokenMessage.line(m.sender, m.text, SpokenMessage.hide(ctx), 160)}.")
            } else {
                sb.append(" לשמוע? אמור: מה כתב ${people.first().sender}.")
            }
        }
        return sb.toString() + calls
    }

    private fun count(n: Int) = if (n == 1) "הודעה אחת" else "$n הודעות"
    private fun people(n: Int) = if (n == 1) "צ'אט אחד" else "$n צ'אטים"

    // ───── חיפוש צ'אט לפי שם ─────

    private val ME_WORDS = setOf("", "לו", "לה", "להם", "לאחרון", "אחרון", "האחרון", "לאחרונה")

    /** "דני" → ההודעה האחרונה מדני. ריק / "לו" → ההודעה האחרונה בכלל. */
    /**
     * תשובה להודעה: ההודעה (מפתח ההתראה) נקבעת ברגע האישור, והשליחה רק אליה – בלי חיפוש מחדש.
     * כך הודעה מאדם אחר שנכנסת בין ה"כן" לביצוע לא משנה את הנמען. שם ריק = אין נמען (לא "האחרון").
     */
    private data class Locked(val query: String, val key: String, val sender: String, val at: Long)
    @Volatile private var locked: Locked? = null

    /** באישור: מוצא ונועל. null = אין הודעה פתוחה מהשם הזה */
    fun lockReply(name: String): ChatMsg? {
        val q = name.trim()
        val m = if (q.isBlank()) null else find(q)
        locked = m?.let { Locked(q, it.key, it.sender, System.currentTimeMillis()) }
        return m
    }

    /**
     * בביצוע: רק ההודעה שננעלה, אם עדיין קיימת (אותו מפתח התראה). אחרת – לא מנחשים.
     * מחזיר את ההודעה, או את הסיבה שאין.
     */
    fun takeLocked(name: String): Pair<ChatMsg?, String> {
        val l = locked
        locked = null
        if (name.isBlank()) return null to "לא אמרת למי לענות, אז לא שלחתי. אמור: תענה ל… ומה לכתוב."
        if (l == null || l.query != name.trim() || System.currentTimeMillis() - l.at > 180_000)
            return null to "אין הודעה פתוחה מ$name, אז לא שלחתי."
        val m = Live.messages.firstOrNull { it.key == l.key }
            ?: return null to "ההודעה מ${l.sender} כבר לא זמינה, אז לא שלחתי. אמור שוב למי לענות."
        return m to ""
    }

    fun find(name: String): ChatMsg? {
        val n = name.trim().removePrefix("ל").let { if (it.length >= 3) it else name.trim() }
        val all = Live.messages
        if (name.trim() in ME_WORDS) return Live.incoming ?: all.firstOrNull()
        return all.firstOrNull { it.sender.contains(name.trim(), ignoreCase = true) }
            ?: all.firstOrNull { it.sender.contains(n, ignoreCase = true) }
            ?: all.firstOrNull { m -> m.sender.split(" ").any { w -> w.length >= 2 && name.contains(w) } }
    }

    // ───── זמן הגעה מהניווט ─────

    private val CLOCK = Regex("(?<![\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])")
    private val MIN = Regex("(\\d+)\\s*(?:דק|min)")
    private val HOUR = Regex("(\\d+)\\s*(?:שע|hr|h\\b)")

    /** זמן ההגעה לפי ההתראה של Google Maps / Waze, "18:45". null = אין ניווט / לא נמצא. */
    fun eta(): String? {
        val nav = Live.nav ?: return null
        val all = listOf(nav.sub, nav.text, nav.title).joinToString(" · ")
        CLOCK.find(all)?.let { return "%d:%s".format(it.groupValues[1].toInt(), it.groupValues[2]) }
        val min = MIN.find(all)?.groupValues?.get(1)?.toIntOrNull()
        val hr = HOUR.find(all)?.groupValues?.get(1)?.toIntOrNull()
        if (min == null && hr == null) return null
        val total = (hr ?: 0) * 60 + (min ?: 0)
        if (total <= 0 || total > 24 * 60) return null
        return SimpleDateFormat("H:mm", Locale.US).format(Date(System.currentTimeMillis() + total * 60_000L))
    }

    fun onMyWayText(): String {
        val e = eta()
        return if (e != null) "אני בדרך, אגיע בערך ב-$e" else "אני בדרך"
    }
}

// ───── כלים ─────

private fun nameSchema(extra: JSONObject.() -> Unit = {}): JSONObject {
    val props = JSONObject().put(
        "name", JSONObject().put("type", "string")
            .put("description", "שם השולח או הקבוצה כמו שמופיע בהודעה. ריק = ההודעה האחרונה"),
    )
    props.extra()
    return JSONObject().put("type", "object").put("properties", props)
}

object MissedMessagesTool : AssistantTool {
    override val name = "missed_messages"
    override val description = "סיכום ההודעות שלא נקראו (וואטסאפ, SMS ועוד – לפי ההגדרות): ממי וכמה. " +
        "לשאלות כמו 'מה פספסתי', 'יש הודעות', 'מי כתב לי'."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put("properties", JSONObject())
    override fun statusText(input: JSONObject) = "בודק הודעות…"
    override suspend fun run(input: JSONObject, context: Context): String = Messages.missedSummary(context)
}

object ReadMessageTool : AssistantTool {
    override val name = "read_message"
    override val description = "מקריא את תוכן ההודעה האחרונה מאדם או קבוצה ('מה כתב דני'). רק כשמבקשים את התוכן."
    override val inputSchema: JSONObject = nameSchema()
    override fun statusText(input: JSONObject) = "מחפש הודעה…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name")
        val m = Messages.find(name) ?: return if (name.isBlank()) "אין הודעות חדשות." else "אין הודעה חדשה מ$name."
        val line = SpokenMessage.line(m.sender, m.text, SpokenMessage.hide(context))
        return if (m.count > 1) "${m.sender} שלח ${m.count} הודעות. האחרונה: ${line.removePrefix("${m.sender} כתב: ")}" else line
    }
}

object ReplyMessageTool : AssistantTool {
    override val name = "reply_message"
    override val description = "שולח תשובה למי ששלח הודעה (דרך כפתור 'השב' של ההתראה). " +
        "אפשר רק למי שיש ממנו הודעה שלא נקראה. דורש אישור קולי."
    override val inputSchema: JSONObject = nameSchema {
        put("text", JSONObject().put("type", "string").put("description", "מה לשלוח, בדיוק כמו שהמשתמש אמר"))
    }.put("required", JSONArray().put("text"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val m = Messages.lockReply(input.optString("name"))
        return "לשלוח ל${m?.sender ?: input.optString("name").ifBlank { "?" }}: ${input.optString("text")}"
    }
    override fun statusText(input: JSONObject) = "שולח…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val (m, why) = Messages.takeLocked(input.optString("name"))
        if (m == null) return why
        if (m.reply == null) return "אי אפשר לענות ל${m.sender} מכאן."
        return if (Hub.sendReply(context, m, input.optString("text").trim())) "נשלח ל${m.sender}." else "לא הצלחתי לשלוח."
    }
}

object OnMyWayTool : AssistantTool {
    override val name = "reply_on_my_way"
    override val description = "עונה למי ששלח הודעה 'אני בדרך' + זמן הגעה לפי הניווט הפעיל (Waze / Google Maps). דורש אישור קולי."
    override val inputSchema: JSONObject = nameSchema()
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val m = Messages.lockReply(input.optString("name"))
        return "לשלוח ל${m?.sender ?: input.optString("name").ifBlank { "?" }}: ${Messages.onMyWayText()}"
    }
    override fun statusText(input: JSONObject) = "שולח…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val (m, why) = Messages.takeLocked(input.optString("name"))
        if (m == null) return why
        if (m.reply == null) return "אי אפשר לענות ל${m.sender} מכאן."
        val text = Messages.onMyWayText()
        if (!Hub.sendReply(context, m, text)) return "לא הצלחתי לשלוח."
        return if (Messages.eta() == null) "נשלח ל${m.sender}: אני בדרך. לא מצאתי זמן הגעה – אין ניווט פעיל."
        else "נשלח ל${m.sender}: $text."
    }
}


/** פירוק התראת הניווט (Waze / Google Maps) לכרטיס בסגנון Android Auto */
object NavText {
    data class Turn(
        val distance: String,     // "300 מ'" / "1.2 ק"מ"
        val instruction: String,  // "פנה ימינה לרחוב הרצל"
        val street: String,
        val eta: String?,         // "18:45"
        val remain: String,       // "12 דק' · 5.3 ק"מ"
    )

    private val DIST = Regex("(\\d+(?:[.,]\\d+)?)\\s*(ק\"מ|ק״מ|קמ|km|מטר|מ'|מ׳|מ(?=\\s|$)|m\\b|ft|mi)")
    private val MIN = Regex("(\\d+)\\s*(?:דק|min)")
    private val HR = Regex("(\\d+)\\s*(?:שע|hr|h\\b)")

    fun parse(nav: NavInfo): Turn {
        val title = nav.title.trim()
        val text = nav.text.trim()
        val sub = nav.sub.trim()
        // מרחק לפנייה: קודם בכותרת, אחר כך בטקסט
        val dm = DIST.find(title) ?: DIST.find(text)
        val distance = dm?.value?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val inTitle = dm != null && title.contains(dm.value)
        var instruction = (if (inTitle) title.replace(dm!!.value, "") else title)
            .replace(Regex("^[\\s·,\\-–]+|[\\s·,\\-–]+$"), "").trim()
        var street = if (dm != null && !inTitle) text.replace(dm.value, "").replace(Regex("^[\\s·,\\-–]+|[\\s·,\\-–]+$"), "").trim() else text
        if (instruction.isBlank()) { instruction = street; street = "" }
        // זמן ומרחק שנותרו – בדרך כלל ב-subText ("12 דק' · 5.3 ק"מ · 18:45")
        val rem = mutableListOf<String>()
        val src = sub
        val h = HR.find(src)?.groupValues?.get(1)?.toIntOrNull()
        val m = MIN.find(src)?.groupValues?.get(1)?.toIntOrNull()
        if (h != null && h > 0) rem += if (h == 1) "שעה" else "$h שעות"
        if (m != null) rem += "$m דק'"
        DIST.findAll(src).firstOrNull()?.let { rem += it.value }
        return Turn(distance, instruction, street, Messages.eta(), rem.joinToString(" · "))
    }
}
