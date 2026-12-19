package com.nahag.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * "טיוטה מ-Muse" לפניות סניף (BranchInbox Issue #1). עוזי רק מעביר:
 * שידור MUSE_DRAFT_REQUEST (id + req בלבד) → מושכים את הבקשה מהספק המאומת של BranchInbox → משימה בתור של Muse
 * (kind=general, קידומת [branch_draft v1]) → התשובה חוזרת ל-BranchInbox (draftResult/draftFailed). לא מוקראת ולא נשלחת לאף אחד.
 * שידור מזויף לא עושה כלום: הבקשה קיימת רק אם BranchInbox (חתימה נבדקת) מחזיר אותה עם אותו req.
 */
object BranchDraft {
    const val ACTION = "com.nahag.app.MUSE_DRAFT_REQUEST"
    const val PREFIX = "[branch_draft v1]"

    fun request(c: Context, id: Long, req: String) {
        if (id < 0 || req.isBlank() || req.length > 64) return
        val payload = Branch.draftRequest(c, id, req) ?: return
        if (!Muse.configured(c)) {
            Branch.draftFailed(c, id, req, "החיבור ל-Muse לא מוגדר בעוזי (הגדרות ← מיוז)")
            return
        }
        val text = "$PREFIX הכן טיוטת תשובה ללקוח הסניף לפי הנתונים והכללים. החזר JSON בלבד: " +
            "{\"draft\":\"…\",\"missing\":\"…\",\"next_step\":\"…\",\"remind_hint\":\"…\",\"flags\":[…]}\n$payload"
        Muse.askBranch(c, text, "$id:$req")
        DiagLog.log("🤝 מיוז", "בקשת טיוטה לפניות סניף")
    }

    /** תשובת Muse → JSON ל-BranchInbox. null = כישלון (והסיבה) */
    fun resultJson(status: String, result: String): Pair<String?, String?> {
        if (status == "lost") return null to "המשימה אבדה בשרת של Muse"
        if (status == "needs_approval") return null to "Muse ביקש בירור: ${result.take(150).ifBlank { "בלי פרטים" }}"
        val r = result.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val o = try { JSONObject(r).takeIf { it.optString("draft").isNotBlank() } } catch (e: Exception) { null }
        if (o != null) return o.toString() to null
        if (r.isBlank()) return null to "Muse החזיר תשובה ריקה"
        return JSONObject().put("draft", r).toString() to null
    }

    fun deliver(c: Context, t: Muse.Task) {
        val id = t.branch.substringBefore(':').toLongOrNull() ?: return
        val req = t.branch.substringAfter(':', "")
        if (req.isEmpty()) return
        val (json, why) = resultJson(t.status, t.result)
        val ok = if (json != null) Branch.draftResult(c, id, req, json) else Branch.draftFailed(c, id, req, why ?: "")
        if (!ok) DiagLog.log("🤝 מיוז", "החזרת טיוטה לפניות סניף נכשלה")
    }
}

class BranchDraftReceiver : BroadcastReceiver() {
    @OptIn(DelicateCoroutinesApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BranchDraft.ACTION) return
        val id = intent.getLongExtra("id", -1)
        val req = intent.getStringExtra("req").orEmpty()
        val app = context.applicationContext
        val pending = goAsync()
        GlobalScope.launch(Dispatchers.IO) {
            try { BranchDraft.request(app, id, req) }
            catch (e: Exception) { DiagLog.log("🤝 מיוז", "בקשת טיוטה נכשלה: ${e.javaClass.simpleName}") }
            finally { pending.finish() }
        }
    }
}
