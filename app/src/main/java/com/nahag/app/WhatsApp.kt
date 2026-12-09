package com.nahag.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * הודעה חדשה בוואטסאפ לאיש קשר (גם בלי שכתב קודם):
 * אנשי קשר (READ_CONTACTS) → מספר → פתיחת הצ'אט עם ההודעה כתובה (api.whatsapp.com/send) →
 * אם שירות הנגישות WaSendService מופעל – הוא לוחץ "שלח" לבד, אחרת המשתמש לוחץ.
 * נקרא רק אחרי אישור קולי (SendWhatsAppTool.needsConfirmation).
 */
object WhatsApp {
    val PKGS = listOf("com.whatsapp", "com.whatsapp.w4b")

    data class Contact(val name: String, val phone: String)

    class Pending(val text: String, val until: Long, val done: CompletableDeferred<Boolean>)

    /** שליחה שמחכה ללחיצה על "שלח" – רק אחרי "כן", ל-15 שניות */
    @Volatile
    var pending: Pending? = null

    fun hasContacts(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun installedPkg(ctx: Context): String? = PKGS.firstOrNull {
        try {
            ctx.packageManager.getPackageInfo(it, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun autoSendOn(ctx: Context): Boolean {
        val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(ctx, WaSendService::class.java)
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun openAccessibilitySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }

    /** "0521234567" / "+972 52-123-4567" → "972521234567" */
    fun normalize(phone: String): String? {
        var d = phone.filter { it.isDigit() || it == '+' }
        if (d.startsWith("+")) d = d.substring(1)
        d = d.filter { it.isDigit() }
        if (d.startsWith("00")) d = d.substring(2)
        if (d.startsWith("0")) d = "972" + d.substring(1)
        return d.takeIf { it.length in 9..15 }
    }

    /** מחפש איש קשר עם טלפון לפי שם (מדויק → מתחיל ב → מכיל) */
    fun findContact(ctx: Context, query: String): Contact? {
        val q = query.trim()
        if (q.length < 2 || !hasContacts(ctx)) return null
        val rows = mutableListOf<Contact>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$q%"),
                null,
            )?.use { c ->
                while (c.moveToNext() && rows.size < 50) {
                    val name = c.getString(0) ?: continue
                    val num = c.getString(1) ?: continue
                    rows.add(Contact(name, num))
                }
            }
        } catch (e: Exception) {
            return null
        }
        if (rows.isEmpty()) return null
        fun mobile(c: Contact) = normalize(c.phone)?.startsWith("9725") == true
        val best = rows.sortedWith(
            compareBy<Contact>(
                { if (it.name.equals(q, true)) 0 else if (it.name.startsWith(q, true)) 1 else 2 },
                { if (mobile(it)) 0 else 1 },
                { it.name.length },
            )
        ).first()
        return best
    }

    /** פותח את הצ'אט עם ההודעה; עם שירות הנגישות – גם לוחץ "שלח". מחזיר משפט להקראה. */
    suspend fun send(ctx: Context, contact: Contact, text: String): String {
        val pkg = installedPkg(ctx) ?: return "וואטסאפ לא מותקן בטלפון."
        val num = normalize(contact.phone) ?: return "המספר של ${contact.name} לא תקין."
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$num&text=${Uri.encode(text)}")
        val auto = autoSendOn(ctx)
        val done = CompletableDeferred<Boolean>()
        pending = if (auto) Pending(text, System.currentTimeMillis() + 15_000, done) else null
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            pending = null
            return "לא הצלחתי לפתוח את וואטסאפ."
        }
        if (!auto) return "פתחתי את הצ'אט עם ${contact.name}, ההודעה כתובה – לחץ שלח. " +
            "כדי שאשלח לבד: הגדרות ← הודעות ← שליחה אוטומטית."
        val ok = withTimeoutOrNull(13_000) { done.await() } ?: false
        pending = null
        return if (ok) "נשלח ל${contact.name} בוואטסאפ." else "פתחתי את וואטסאפ עם ההודעה, אבל לא הצלחתי ללחוץ שלח. לחץ בעצמך."
    }
}

/**
 * שירות נגישות: לוחץ "שלח" בוואטסאפ – רק כשיש שליחה מאושרת שמחכה (WhatsApp.pending),
 * רק בוואטסאפ, ורק אם תיבת הכתיבה מכילה בדיוק את ההודעה שאושרה. אחרי השליחה מחזיר את עוזי במצב נהיגה.
 */
class WaSendService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val p = WhatsApp.pending ?: return
        if (System.currentTimeMillis() > p.until) {
            WhatsApp.pending = null
            return
        }
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in WhatsApp.PKGS) return
        val root = rootInActiveWindow ?: return
        // בטיחות: שולחים רק אם בתיבה כתוב מה שאושר
        val entry = root.findAccessibilityNodeInfosByViewId("$pkg:id/entry").firstOrNull()
        val typed = entry?.text?.toString()?.trim()
        if (entry != null && typed != p.text.trim()) return
        val btn = findSend(root, pkg) ?: return
        val clicked = click(btn)
        if (!clicked) return
        WhatsApp.pending = null
        p.done.complete(true)
        handler.postDelayed({
            if (Assistant.get(this).driveMode) {
                try {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                } catch (e: Exception) {
                }
            }
        }, 900)
    }

    private fun findSend(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull()?.let { return it }
        for (label in listOf("שליחה", "שלח", "Send")) {
            root.findAccessibilityNodeInfosByText(label).firstOrNull {
                it.contentDescription?.toString()?.equals(label, true) == true
            }?.let { return it }
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var depth = 0
        while (n != null && depth < 4) {
            if (n.isClickable && n.isEnabled) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = n.parent
            depth++
        }
        return false
    }

    override fun onInterrupt() {}
}

object SendWhatsAppTool : AssistantTool {
    override val name = "send_whatsapp"
    override val description = "שולח הודעת וואטסאפ חדשה לאיש קשר לפי שם (מאנשי הקשר בטלפון), גם אם לא כתב קודם. " +
        "דורש אישור קולי. לתשובה למי שכתב עכשיו עדיף reply_message."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put(
            "properties", JSONObject()
                .put("name", JSONObject().put("type", "string").put("description", "שם איש הקשר, למשל 'אמא' או 'דני כהן'"))
                .put("text", JSONObject().put("type", "string").put("description", "ההודעה, בדיוק כמו שהמשתמש אמר")),
        )
        .put("required", JSONArray().put("name").put("text"))
    override val needsConfirmation = true

    override fun confirmationPrompt(input: JSONObject): String {
        val c = WhatsApp.findContact(App.ctx ?: return "", input.optString("name"))
        return "לשלוח בוואטסאפ ל${c?.name ?: input.optString("name")}: ${input.optString("text")}"
    }

    override fun statusText(input: JSONObject) = "שולח בוואטסאפ…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val text = input.optString("text").trim()
        if (text.isEmpty()) return "מה לכתוב?"
        if (!WhatsApp.hasContacts(context)) return "צריך לאשר לעוזי גישה לאנשי קשר: הגדרות ← הודעות."
        val c = WhatsApp.findContact(context, name) ?: return "לא מצאתי את $name באנשי הקשר."
        return WhatsApp.send(context, c, text)
    }
}

/** הקשר האפליקציה – ל-confirmationPrompt שלא מקבל context */
object App {
    @Volatile
    var ctx: Context? = null
}
