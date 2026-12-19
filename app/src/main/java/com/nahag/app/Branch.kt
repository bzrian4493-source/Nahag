package com.nahag.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

// ───────────── חיבור לאפליקציית "פניות סניף" (com.branch.inbox) ─────────────
// הצד השני: NahagBridge ב-BranchInbox. הוא בודק את החתימה של עוזי; כאן בודקים את החתימה שלו.

data class BranchCase(
    val id: Long,
    val name: String,
    val cat: Int,
    val catLabel: String,
    val vip: Boolean,
    val waitingMin: Long?,
    val remindAt: Long?,
    val lastText: String?,
)

data class BranchSummary(
    val open: Int,
    val complaints: Int,
    val faults: Int,
    val quotes: Int,
    val reminders: Int,
    val newToday: Int,
    val urgent: List<BranchCase>,
)

object Branch {
    const val PKG = "com.branch.inbox"
    private const val AUTH = "com.branch.inbox.nahag"
    const val EVENT = "com.nahag.app.BRANCH_EVENT"
    const val COMPLAINT = 3
    const val FAULT = 2

    /** SHA-256 של תעודת החתימה של פניות סניף (branchinbox-debug.keystore) */
    private const val CERT = "4521D9261960A0B9AC3570E8916BD866DBF6EA76929FE8A023BF61B23041C26A"

    /** למסך: null = לא מותקן / לא מחובר / גרסה ישנה */
    var summary by mutableStateOf<BranchSummary?>(null)
        private set

    fun installed(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(PKG, 0); true
    } catch (e: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    private fun trusted(ctx: Context): Boolean = try {
        val pm = ctx.packageManager
        val info = pm.resolveContentProvider(AUTH, 0)
        if (info == null || info.packageName != PKG) false
        else {
            val want = CERT.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            if (Build.VERSION.SDK_INT >= 28) {
                pm.hasSigningCertificate(PKG, want, PackageManager.CERT_INPUT_SHA256)
            } else {
                pm.getPackageInfo(PKG, PackageManager.GET_SIGNATURES).signatures.orEmpty().any {
                    MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()), want)
                }
            }
        }
    } catch (e: Exception) {
        false
    }

    private fun call(ctx: Context, method: String, arg: String? = null, extras: Bundle? = null): Bundle? = try {
        if (!trusted(ctx)) null
        else ctx.contentResolver.call(Uri.parse("content://$AUTH"), method, arg, extras)?.takeIf { !it.containsKey("error") }
    } catch (e: Exception) {
        null
    }

    private fun parse(o: JSONObject) = BranchCase(
        id = o.optLong("id"),
        name = o.optString("name"),
        cat = o.optInt("cat"),
        catLabel = o.optString("catLabel", "פנייה"),
        vip = o.optBoolean("vip"),
        waitingMin = if (o.has("waitingMin")) o.optLong("waitingMin") else null,
        remindAt = if (o.has("remindAt")) o.optLong("remindAt") else null,
        lastText = if (o.has("lastText")) o.optString("lastText") else null,
    )

    private fun parseList(s: String?): List<BranchCase> = try {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { parse(a.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    /** קורא מחדש ומעדכן את המסך. לקרוא מחוץ ל-Main thread. */
    suspend fun refresh(ctx: Context): BranchSummary? {
        val b = call(ctx, "summary")
        val s = b?.let {
            BranchSummary(
                it.getInt("open"), it.getInt("complaints"), it.getInt("faults"), it.getInt("quotes"),
                it.getInt("reminders"), it.getInt("newToday"), parseList(it.getString("urgent")),
            )
        }
        withContext(Dispatchers.Main) { summary = s }
        MicWidget.refresh(ctx)
        return s
    }

    /** filter: open / complaint / fault / quote / remind. (סה"כ, עד 8 ראשונות) */
    fun list(ctx: Context, filter: String): Pair<Int, List<BranchCase>>? =
        call(ctx, "list", filter)?.let { it.getInt("total") to parseList(it.getString("items")) }

    fun find(ctx: Context, name: String): List<BranchCase>? =
        call(ctx, "find", name.trim())?.let { parseList(it.getString("items")) }

    fun case(ctx: Context, id: Long): BranchCase? =
        call(ctx, "case", null, Bundle().apply { putLong("id", id) })?.getString("item")?.let {
            try { parse(JSONObject(it)) } catch (e: Exception) { null }
        }

    // ── טיוטה מ-Muse (BranchInbox יוזם, רק בלחיצה של המשתמש) ──

    private fun draftArgs(id: Long, req: String) = Bundle().apply { putLong("id", id); putString("req", req) }

    /** הבקשה עצמה (JSON בלי שם/טלפון) – רק אם עדיין ממתינה שם */
    fun draftRequest(ctx: Context, id: Long, req: String): String? =
        call(ctx, "draftRequest", null, draftArgs(id, req))?.takeIf { it.getBoolean("ok") }?.getString("payload")

    fun draftResult(ctx: Context, id: Long, req: String, json: String): Boolean =
        call(ctx, "draftResult", null, draftArgs(id, req).apply { putString("result", json) })?.getBoolean("ok") == true

    fun draftFailed(ctx: Context, id: Long, req: String, reason: String): Boolean =
        call(ctx, "draftFailed", null, draftArgs(id, req).apply { putString("reason", reason) })?.getBoolean("ok") == true

    fun close(ctx: Context, id: Long): Boolean =
        call(ctx, "close", null, Bundle().apply { putLong("id", id) })?.getBoolean("ok") == true

    fun remind(ctx: Context, id: Long, at: Long): Boolean =
        call(ctx, "remind", null, Bundle().apply { putLong("id", id); putLong("at", at) })?.getBoolean("ok") == true

    fun openApp(ctx: Context) {
        ctx.packageManager.getLaunchIntentForPackage(PKG)?.let {
            ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    const val NOT_CONNECTED = "אין חיבור לפניות סניף. צריך לעדכן את שתי האפליקציות לגרסה האחרונה."

    // ───── טקסט להקראה ─────

    /** "מכהן" / "מ-052…" */
    fun from(name: String): String = if (name.firstOrNull()?.let { it in 'א'..'ת' } == true) "מ$name" else "מ-$name"

    fun waitText(min: Long): String = when {
        min < 2 -> "כרגע"
        min < 60 -> "$min דקות"
        min < 90 -> "שעה"
        min < 24 * 60 -> "${(min + 30) / 60} שעות"
        min < 48 * 60 -> "יום"
        else -> "${min / (24 * 60)} ימים"
    }

    /** "תלונה מכהן, ממתין שעתיים" (בלי תוכן ההודעה) */
    fun describe(c: BranchCase): String = buildString {
        append(c.catLabel.takeIf { c.cat != 0 } ?: "פנייה")
        append(" ")
        append(from(c.name))
        if (c.vip) append(", לקוח חשוב")
        c.waitingMin?.let { if (it >= 2) append(", ממתין ${waitText(it)}") }
    }

    fun spokenSummary(s: BranchSummary): String {
        if (s.open == 0) return "אין פניות פתוחות בסניף."
        val parts = mutableListOf<String>()
        if (s.complaints > 0) parts += if (s.complaints == 1) "תלונה אחת" else "${s.complaints} תלונות"
        if (s.faults > 0) parts += if (s.faults == 1) "תקלה אחת" else "${s.faults} תקלות"
        if (s.quotes > 0) parts += if (s.quotes == 1) "הצעת מחיר אחת" else "${s.quotes} הצעות מחיר"
        val head = (if (s.open == 1) "יש פנייה פתוחה אחת" else "יש ${s.open} פניות פתוחות") +
            (if (parts.isNotEmpty()) ": " + Lists.joinHe(parts) else "") + "."
        val urgent = s.urgent.take(3)
        return if (urgent.isEmpty()) head
        else "$head הדחופות: " + urgent.joinToString(". ") { describe(it) } + "."
    }

    fun spokenList(total: Int, items: List<BranchCase>, what: String): String = when {
        total == 0 -> "אין $what פתוחות."
        else -> (if (total == 1) "יש אחת: " else "יש $total. ") + items.take(5).joinToString(". ") { describe(it) } + "."
    }

    /** מוצא פנייה אחת לפי שם. מחזיר (פנייה, הודעת שגיאה) */
    fun pick(ctx: Context, name: String): Pair<BranchCase?, String> {
        val clean = name.trim().removePrefix("לקוח ").removePrefix("הלקוח ").removePrefix("הלקוחה ").trim()
        if (clean.isEmpty()) return null to "של איזה לקוח?"
        val hits = find(ctx, clean) ?: return null to NOT_CONNECTED
        return when (hits.size) {
            0 -> null to "לא מצאתי פנייה פתוחה של $clean."
            1 -> hits[0] to ""
            else -> null to "מצאתי כמה: " + hits.take(4).joinToString(", ") { it.name } + ". של מי בדיוק?"
        }
    }
}

/** פניות סניף מודיע על פנייה/הודעה חדשה. בלי פרטים – שואלים אותו (כך אי אפשר לזייף תוכן). */
class BranchReceiver : BroadcastReceiver() {
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Branch.EVENT) return
        val id = intent.getLongExtra("id", -1)
        val app = context.applicationContext
        val pending = goAsync()
        GlobalScope.launch(Dispatchers.IO) {
            try {
                Branch.refresh(app)
                val assistant = withContext(Dispatchers.Main) { Assistant.get(app) }
                val prefs = assistant.prefs
                if (!assistant.driveMode || !prefs.branchAnnounce || id < 0) return@launch
                val c = Branch.case(app, id) ?: return@launch
                val important = c.cat >= Branch.FAULT || c.vip
                if (!important && !prefs.branchAnnounceAll) return@launch
                // לא יותר מפעם ב-10 דקות לאותה פנייה
                val now = System.currentTimeMillis()
                if (now - (lastSaid[id] ?: 0L) < 10 * 60_000L) return@launch
                lastSaid[id] = now
                withContext(Dispatchers.Main) { assistant.announce("פנייה חדשה בסניף: ${Branch.describe(c.copy(waitingMin = null))}") }
            } catch (e: Exception) {
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val lastSaid = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    }
}

// ───────────── כלים (AI + פקודות מובנות) ─────────────

private fun bProps(vararg p: Pair<String, String>): JSONObject {
    val o = JSONObject()
    p.forEach { (k, d) -> o.put(k, JSONObject().put("type", "string").put("description", d)) }
    return o
}

object BranchCasesTool : AssistantTool {
    override val name = "branch_cases"
    override val description = "פניות הלקוחות של הסניף (מאפליקציית פניות סניף): כמה פתוחות, מה הדחוף, תלונות/תקלות/הצעות מחיר/תזכורות. בלי תוכן ההודעות."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", bProps("filter" to "summary (ברירת מחדל: סיכום + דחופות) / complaint / fault / quote / remind"))
    override fun statusText(input: JSONObject) = "בודק פניות…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val f = input.optString("filter").ifBlank { "summary" }
        if (f == "summary" || f == "open" || f == "urgent") {
            return Branch.refresh(context)?.let { Branch.spokenSummary(it) } ?: Branch.NOT_CONNECTED
        }
        val what = when (f) { "complaint" -> "תלונות"; "fault" -> "תקלות"; "quote" -> "הצעות מחיר"; else -> "תזכורות" }
        val (total, items) = Branch.list(context, f) ?: return Branch.NOT_CONNECTED
        if (f == "remind") {
            if (total == 0) return "אין תזכורות ללקוחות."
            return items.take(5).joinToString(". ") { c ->
                "${c.name}" + (c.remindAt?.let { ", ${Agenda.whenText(it)}" } ?: "")
            } + "."
        }
        return Branch.spokenList(total, items, what)
    }
}

object BranchMessageTool : AssistantTool {
    override val name = "branch_case_message"
    override val description = "מקריא את ההודעה האחרונה של לקוח בפניות סניף. רק כשהמשתמש מבקש במפורש מה הלקוח כתב."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", bProps("name" to "שם הלקוח או סוף מספר הטלפון"))
        .put("required", JSONArray().put("name"))
    override fun statusText(input: JSONObject) = "בודק פנייה…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val (c, err) = Branch.pick(context, input.optString("name"))
        c ?: return err
        val text = Branch.case(context, c.id)?.lastText?.trim().orEmpty()
        return if (text.isEmpty()) "אין טקסט בפנייה של ${c.name}." else "${c.name} כתב: $text"
    }
}

object BranchCloseTool : AssistantTool {
    override val name = "branch_close_case"
    override val description = "סוגר פנייה של לקוח בפניות סניף (טופלה)."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", bProps("name" to "שם הלקוח או סוף מספר הטלפון"))
        .put("required", JSONArray().put("name"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject) = "לסגור את הפנייה של ${input.optString("name")}"
    override fun statusText(input: JSONObject) = "סוגר פנייה…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val (c, err) = Branch.pick(context, input.optString("name"))
        c ?: return err
        val ok = Branch.close(context, c.id)
        Branch.refresh(context)
        return if (ok) "סגרתי את הפנייה של ${c.name}." else "לא הצלחתי לסגור את הפנייה."
    }
}

object BranchRemindTool : AssistantTool {
    override val name = "branch_remind_case"
    override val description = "קובע תזכורת בפניות סניף לחזור ללקוח (על הפנייה שלו) בזמן מסוים."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", bProps(
            "name" to "שם הלקוח או סוף מספר הטלפון",
            "datetime" to "מתי, YYYY-MM-DDTHH:MM לפי השעה המקומית",
        ))
        .put("required", JSONArray().put("name").put("datetime"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val at = HebrewTime.iso(input.optString("datetime"))
        return "לקבוע תזכורת לחזור ל${input.optString("name")}" + (at?.let { ", ${Agenda.whenText(it)}" } ?: "")
    }
    override fun statusText(input: JSONObject) = "קובע תזכורת…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val at = HebrewTime.iso(input.optString("datetime")) ?: return "זמן לא תקין"
        if (at < System.currentTimeMillis() - 60_000) return "הזמן הזה כבר עבר"
        val (c, err) = Branch.pick(context, input.optString("name"))
        c ?: return err
        val ok = Branch.remind(context, c.id, at)
        Branch.refresh(context)
        return if (ok) "בסדר, פניות סניף יזכיר לך לחזור ל${c.name} ${Agenda.whenText(at)}." else "לא הצלחתי לקבוע את התזכורת."
    }
}
