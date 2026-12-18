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

    /** ambiguous = יש באנשי הקשר עוד מספר תחת אותו שם – באישור מוקראות 4 הספרות האחרונות */
    data class Contact(val name: String, val phone: String, val ambiguous: Boolean = false)

    /** איש הקשר שהמשתמש אישר: נקבע באישור (lock) ומשמש בשליחה (locked) – שלא יתחלף בין "כן" לביצוע */
    private val locks = HashMap<String, Pair<Contact, Long>>()

    fun lock(ctx: Context, query: String): Contact? = synchronized(locks) {
        val c = findContact(ctx, query) ?: return null
        locks[query.trim()] = c to System.currentTimeMillis()
        c
    }

    fun locked(ctx: Context, query: String): Contact? = synchronized(locks) {
        locks.remove(query.trim())?.takeIf { System.currentTimeMillis() - it.second < 180_000 }?.first
    } ?: findContact(ctx, query)

    /** איך להקריא את הנמען באישור */
    fun spoken(c: Contact?, fallback: String): String {
        c ?: return fallback
        if (!c.ambiguous) return c.name
        val d = c.phone.filter { it.isDigit() }.takeLast(4)
        return "${c.name}, במספר שמסתיים ב-${d.toList().joinToString(" ")}"
    }

    enum class Kind { SEND, VOICE, VIDEO }

    class Pending(
        val text: String,
        val until: Long,
        val done: CompletableDeferred<Boolean>,
        val kind: Kind = Kind.SEND,
        /** מי אמור להופיע בכותרת הצ'אט (שמות ו-7 ספרות אחרונות) – בלי התאמה לא לוחצים */
        val expect: List<String> = emptyList(),
    )

    /** שמות אפשריים בכותרת הצ'אט: השם, וגם השם והכינוי של מועדף עם אותו מספר */
    fun expected(ctx: Context, c: Contact, num: String): List<String> =
        (listOf(c.name, num.takeLast(7)) + Favorites.all(ctx).filter { normalize(it.phone) == num }.flatMap { listOf(it.name, it.label) })
            .filter { it.isNotBlank() }.distinct()

    /** האם כותרת הצ'אט שייכת לנמען. לוגיקה טהורה (LogicTest) */
    fun titleMatches(title: String, expect: List<String>): Boolean {
        val digits = title.filter { it.isDigit() }
        val t = HebName.norm(title)
        return expect.any { e ->
            if (e.all { it.isDigit() }) e.length >= 7 && digits.endsWith(e)
            else HebName.norm(e).let { it.length >= 2 && (t == it || t.contains(it)) }
        }
    }


    /** אחרי לחיצה על שיחה – חלון קצר ללחיצה על "התקשר" בחלון האישור של וואטסאפ (אם מופיע) */
    @Volatile
    var callConfirmUntil = 0L

    /** שליחה שמחכה ללחיצה על "שלח" – רק אחרי "כן", ל-15 שניות */
    @Volatile
    var pending: Pending? = null

    fun hasContacts(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun isInstalled(ctx: Context, pkg: String) = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** וואטסאפ לשליחה/שיחות: לפי ההגדרה, ברירת מחדל וואטסאפ עסקי (המשתמש עובד בעיקר עליו) */
    fun installedPkg(ctx: Context): String? {
        val order = when (Prefs(ctx).waApp) {
            "wa" -> listOf("com.whatsapp", "com.whatsapp.w4b")
            else -> listOf("com.whatsapp.w4b", "com.whatsapp")
        }
        return order.firstOrNull { isInstalled(ctx, it) }
    }

    /** וואטסאפ עסקי תמיד בין האפליקציות שמוצגות ומוקראות (פעם אחת, למי שבחר קודם בלי) */
    fun ensureBusinessShown(ctx: Context) {
        val sp = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)
        if (sp.getBoolean("w4b_added", false)) return
        sp.edit().putBoolean("w4b_added", true).apply()
        if (isInstalled(ctx, "com.whatsapp.w4b")) {
            val p = Prefs(ctx)
            p.chatApps = p.chatApps + "com.whatsapp.w4b"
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
        Favorites.match(ctx, q)?.let { return Contact(it.label, it.phone) }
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
        if (rows.isEmpty()) rows += fuzzyContacts(ctx, q)
        if (rows.isEmpty()) return null
        fun mobile(c: Contact) = normalize(c.phone)?.startsWith("9725") == true
        val best = rows.sortedWith(
            compareBy<Contact>(
                { if (it.name.equals(q, true)) 0 else if (it.name.startsWith(q, true)) 1 else 2 },
                { if (mobile(it)) 0 else 1 },
                { it.name.length },
            )
        ).first()
        val other = rows.any { it.name.equals(best.name, true) && normalize(it.phone) != normalize(best.phone) }
        return if (other) best.copy(ambiguous = true) else best
    }

    /** אין התאמה מדויקת – משווים בכתיב "מנורמל" (בלי ו/י, אותיות סופיות) מול כל אנשי הקשר */
    private fun fuzzyContacts(ctx: Context, q: String): List<Contact> {
        val n = HebName.norm(q)
        if (n.length < 2) return emptyList()
        val out = mutableListOf<Contact>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c ->
                var seen = 0
                while (c.moveToNext() && seen < 5000 && out.size < 20) {
                    seen++
                    val name = c.getString(0) ?: continue
                    val num = c.getString(1) ?: continue
                    val nn = HebName.norm(name)
                    if (nn == n || nn.startsWith("$n ") || nn.split(" ").any { it == n }) out += Contact(name, num)
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** חיפוש אנשי קשר לבחירת מועדפים (שם + טלפון, בלי כפילויות) */
    fun searchContacts(ctx: Context, query: String, limit: Int = 25): List<Contact> {
        if (!hasContacts(ctx) || query.isBlank()) return emptyList()
        val out = LinkedHashMap<String, Contact>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%${query.trim()}%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val name = c.getString(0) ?: continue
                    val num = c.getString(1) ?: continue
                    val key = name + "|" + (normalize(num) ?: num)
                    if (key !in out) out[key] = Contact(name, num)
                }
            }
        } catch (e: Exception) {
        }
        return out.values.toList()
    }

    private fun callMime(pkg: String, video: Boolean): String {
        val base = if (pkg == "com.whatsapp.w4b") "vnd.com.whatsapp.w4b" else "vnd.com.whatsapp"
        return "vnd.android.cursor.item/$base." + if (video) "video.call" else "voip.call"
    }

    /** שיחת וואטסאפ ישירה דרך אנשי הקשר (וואטסאפ מוסיף שורה "שיחה קולית" לכל איש קשר שיש לו וואטסאפ) */
    private fun directCallIntent(ctx: Context, pkg: String, num: String, video: Boolean): Intent? {
        if (!hasContacts(ctx)) return null
        val mime = callMime(pkg, video)
        return try {
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID),
                "${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.Data.DATA1} LIKE ?",
                arrayOf(mime, "$num@%"),
                null,
            )?.use { c ->
                if (!c.moveToFirst()) return null
                val id = c.getLong(0)
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(android.content.ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, id), mime)
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** שיחה (קולית / וידאו) בוואטסאפ. קודם ישירות דרך אנשי הקשר, אחרת פתיחת הצ'אט + לחיצה (נגישות). */
    suspend fun call(ctx: Context, contact: Contact, video: Boolean): String {
        val pkg = installedPkg(ctx) ?: return "וואטסאפ לא מותקן בטלפון."
        val num = normalize(contact.phone) ?: return "המספר של ${contact.name} לא תקין."
        val what = if (video) "שיחת וידאו" else "שיחה"
        directCallIntent(ctx, pkg, num, video)?.let { i ->
            try {
                ctx.startActivity(i)
                return "מתחיל $what בוואטסאפ עם ${contact.name}."
            } catch (e: Exception) {
            }
        }
        val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$num"))
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val auto = autoSendOn(ctx)
        val done = CompletableDeferred<Boolean>()
        pending = if (auto) Pending("", System.currentTimeMillis() + 15_000, done, if (video) Kind.VIDEO else Kind.VOICE, expected(ctx, contact, num)) else null
        try {
            ctx.startActivity(chat)
        } catch (e: Exception) {
            pending = null
            return "לא הצלחתי לפתוח את וואטסאפ."
        }
        if (!auto) return "פתחתי את הצ'אט עם ${contact.name} – לחץ על ${if (video) "המצלמה" else "השפופרת"} למעלה."
        val ok = withTimeoutOrNull(13_000) { done.await() } ?: false
        pending = null
        return if (ok) "מתחיל $what בוואטסאפ עם ${contact.name}."
        else "פתחתי את הצ'אט עם ${contact.name}, אבל לא מצאתי את כפתור השיחה. לחץ בעצמך."
    }

    /** פותח את הצ'אט עם ההודעה; עם שירות הנגישות – גם לוחץ "שלח". מחזיר משפט להקראה. */
    suspend fun send(ctx: Context, contact: Contact, text: String): String {
        val pkg = installedPkg(ctx) ?: return "וואטסאפ לא מותקן בטלפון."
        val num = normalize(contact.phone) ?: return "המספר של ${contact.name} לא תקין."
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$num&text=${Uri.encode(text)}")
        val auto = autoSendOn(ctx)
        val done = CompletableDeferred<Boolean>()
        pending = if (auto) Pending(text, System.currentTimeMillis() + 15_000, done, expect = expected(ctx, contact, num)) else null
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
        // חלון "להתקשר?" של וואטסאפ אחרי לחיצה על שיחה
        if (WhatsApp.pending == null && System.currentTimeMillis() < WhatsApp.callConfirmUntil) {
            val pkg = event?.packageName?.toString()
            if (pkg in WhatsApp.PKGS) {
                val root = rootInActiveWindow ?: return
                // רק כפתור שהטקסט שלו הוא בדיוק "התקשר"/"Call" – לא כל כפתור אישור בכל חלון
                val b = CONFIRM_LABELS.firstNotNullOfOrNull { l ->
                    root.findAccessibilityNodeInfosByText(l).firstOrNull {
                        it.className?.toString()?.endsWith("Button") == true && it.text?.toString()?.trim().equals(l, true)
                    }
                }
                if (b != null && click(b)) WhatsApp.callConfirmUntil = 0L
            }
            return
        }
        val p = WhatsApp.pending ?: return
        if (System.currentTimeMillis() > p.until) {
            WhatsApp.pending = null
            return
        }
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in WhatsApp.PKGS) return
        val root = rootInActiveWindow ?: return
        // הצ'אט הנכון? כותרת לא נמצאה או של מישהו אחר = לא לוחצים (המשתמש ילחץ בעצמו)
        val title = TITLE_IDS.firstNotNullOfOrNull { id -> root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull()?.text?.toString() }
        if (title == null || !WhatsApp.titleMatches(title, p.expect)) return
        if (p.kind != WhatsApp.Kind.SEND) {
            val labels = if (p.kind == WhatsApp.Kind.VIDEO) VIDEO_LABELS else VOICE_LABELS
            val btn = findByDesc(root, labels) ?: return
            if (!click(btn)) return
            WhatsApp.pending = null
            WhatsApp.callConfirmUntil = System.currentTimeMillis() + 5_000
            p.done.complete(true)
            return
        }
        // בטיחות: שולחים רק אם תיבת ההודעה נמצאה ובה בדיוק מה שאושר.
        // תיבה לא נמצאה (למשל וואטסאפ שינה מסך בעדכון) = לא שולחים – המשתמש ילחץ בעצמו.
        val entry = root.findAccessibilityNodeInfosByViewId("$pkg:id/entry").firstOrNull() ?: return
        val typed = entry.text?.toString()?.trim()
        if (typed != p.text.trim()) return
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

    private fun findByDesc(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            root.findAccessibilityNodeInfosByText(label).firstOrNull {
                it.contentDescription?.toString()?.equals(label, true) == true
            }?.let { return it }
        }
        return null
    }

    override fun onInterrupt() {}

    companion object {
        private val VOICE_LABELS = listOf("שיחה קולית", "שיחת קול", "Voice call", "Audio call")
        private val VIDEO_LABELS = listOf("שיחת וידאו", "שיחת וידיאו", "Video call")
        private val CONFIRM_LABELS = listOf("התקשר", "התקשרות", "Call")
        private val TITLE_IDS = listOf("conversation_contact_name", "conversation_contact_name_text")
    }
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
        val c = App.ctx?.let { WhatsApp.lock(it, input.optString("name")) }
        return "לשלוח בוואטסאפ ל${WhatsApp.spoken(c, input.optString("name"))}: ${input.optString("text")}"
    }

    override fun statusText(input: JSONObject) = "שולח בוואטסאפ…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val text = input.optString("text").trim()
        if (text.isEmpty()) return "מה לכתוב?"
        val c = WhatsApp.locked(context, name)
            ?: return if (!WhatsApp.hasContacts(context)) "צריך לאשר לעוזי גישה לאנשי קשר, או להוסיף את $name למועדפים: הגדרות ← הודעות."
            else "לא מצאתי את $name באנשי הקשר."
        return WhatsApp.send(context, c, text)
    }
}

object WhatsAppCallTool : AssistantTool {
    override val name = "whatsapp_call"
    override val description = "שיחה קולית או שיחת וידאו בוואטסאפ לאיש קשר או מועדף לפי שם. דורש אישור קולי."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put(
            "properties", JSONObject()
                .put("name", JSONObject().put("type", "string").put("description", "שם או כינוי, למשל 'אמא'"))
                .put("video", JSONObject().put("type", "boolean").put("description", "true = שיחת וידאו")),
        )
        .put("required", JSONArray().put("name"))
    override val needsConfirmation = true

    override fun confirmationPrompt(input: JSONObject): String {
        val c = App.ctx?.let { WhatsApp.lock(it, input.optString("name")) }
        val what = if (input.optBoolean("video")) "שיחת וידאו" else "להתקשר"
        return "$what בוואטסאפ ל${WhatsApp.spoken(c, input.optString("name"))}"
    }

    override fun statusText(input: JSONObject) = "מתקשר…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val c = WhatsApp.locked(context, name)
            ?: return if (!WhatsApp.hasContacts(context)) "צריך לאשר גישה לאנשי קשר, או להוסיף את $name למועדפים: הגדרות ← הודעות."
            else "לא מצאתי את $name באנשי הקשר."
        return WhatsApp.call(context, c, input.optBoolean("video"))
    }
}

/** שיחת טלפון רגילה. עם הרשאת CALL_PHONE – מחייג ישר, אחרת פותח את החייגן עם המספר. */
object PhoneCallTool : AssistantTool {
    override val name = "phone_call"
    override val description = "שיחת טלפון רגילה לאיש קשר או מועדף לפי שם. דורש אישור קולי."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", JSONObject().put("name", JSONObject().put("type", "string").put("description", "שם או כינוי")))
        .put("required", JSONArray().put("name"))
    override val needsConfirmation = true

    override fun confirmationPrompt(input: JSONObject): String {
        val c = App.ctx?.let { WhatsApp.lock(it, input.optString("name")) }
        return "להתקשר ל${WhatsApp.spoken(c, input.optString("name"))}"
    }

    override fun statusText(input: JSONObject) = "מחייג…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val c = WhatsApp.locked(context, name)
            ?: return if (!WhatsApp.hasContacts(context)) "צריך לאשר גישה לאנשי קשר: הגדרות ← הודעות."
            else "לא מצאתי את $name באנשי הקשר."
        val direct = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.phone)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            if (direct) "מתקשר ל${c.name}." else "פתחתי את החייגן עם המספר של ${c.name} – לחץ חייג."
        } catch (e: Exception) {
            "לא הצלחתי להתקשר."
        }
    }
}

/** הקשר האפליקציה – ל-confirmationPrompt שלא מקבל context */
object App {
    @Volatile
    var ctx: Context? = null
}

/** אנשי קשר מועדפים: שם + טלפון + כינוי ("אמא", "אשתי"). נשמר ב-SharedPreferences `favorites` (JSON). */
data class Favorite(val name: String, val phone: String, val nick: String = "") {
    /** איך עוזי קורא לו */
    val label: String get() = nick.ifBlank { name }
}

object Favorites {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Favorite> {
        val arr = try {
            JSONArray(sp(ctx).getString("favorites", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Favorite(o.optString("name"), o.optString("phone"), o.optString("nick")).takeIf { it.name.isNotBlank() }
        }
    }

    fun save(ctx: Context, list: List<Favorite>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("phone", it.phone).put("nick", it.nick)) }
        sp(ctx).edit().putString("favorites", arr.toString()).apply()
        MicWidget.refresh(ctx, force = true)
    }

    fun add(ctx: Context, f: Favorite) {
        val cur = all(ctx).filterNot { WhatsApp.normalize(it.phone) == WhatsApp.normalize(f.phone) }
        save(ctx, cur + f)
    }

    private fun same(a: Favorite, b: Favorite) = a.name == b.name && a.phone == b.phone

    fun remove(ctx: Context, f: Favorite) = save(ctx, all(ctx).filterNot { same(it, f) })

    fun setNick(ctx: Context, f: Favorite, nick: String) =
        save(ctx, all(ctx).map { if (same(it, f)) it.copy(nick = nick.trim()) else it })

    /** "אמא" / "לאמא" / "דני" → מועדף. כינוי קודם, אחר כך שם. */
    fun match(ctx: Context, query: String): Favorite? {
        val q = query.trim()
        if (q.length < 2) return null
        val list = all(ctx)
        val q2 = q.removePrefix("ל").takeIf { it.length >= 3 && it != q }
        for (x in listOfNotNull(q, q2)) {
            list.firstOrNull { it.nick.isNotBlank() && it.nick.equals(x, true) }?.let { return it }
            list.firstOrNull { it.name.equals(x, true) }?.let { return it }
        }
        for (x in listOfNotNull(q, q2)) {
            list.firstOrNull { it.nick.isNotBlank() && (it.nick.contains(x, true) || x.contains(it.nick, true)) }?.let { return it }
            list.firstOrNull { it.name.contains(x, true) }?.let { return it }
        }
        // כתיב שונה מהזיהוי הקולי: "אישתי" = "אשתי", "יוסי" = "יוסף"…
        for (x in listOfNotNull(q, q2)) {
            val n = HebName.norm(x)
            if (n.length < 2) continue
            list.firstOrNull { it.nick.isNotBlank() && HebName.norm(it.nick) == n }?.let { return it }
            list.firstOrNull { HebName.norm(it.name) == n || HebName.norm(it.name).startsWith("$n ") }?.let { return it }
        }
        return null
    }

    /** האם שולח ההודעה (כפי שמופיע בהתראה) הוא מועדף */
    fun isFavorite(ctx: Context, sender: String): Boolean {
        val s = sender.substringBefore(" ב").trim()
        if (s.isBlank()) return false
        return all(ctx).any { f ->
            f.name.equals(s, true) || (f.nick.isNotBlank() && f.nick.equals(s, true)) ||
                (s.length >= 3 && f.name.startsWith(s, true)) || (f.name.length >= 3 && s.startsWith(f.name, true))
        }
    }
}


/** השוואת שמות בעברית כשהזיהוי הקולי כותב אחרת ("אישתי"/"אשתי", "שירן"/"שירן ") */
object HebName {
    fun norm(s: String): String {
        val t = s.trim().lowercase()
            .replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ')
            .replace(Regex("[\"'׳״\\-.]"), "")
            .replace(Regex("\\s+"), " ")
        // אמות קריאה (ו/י) באמצע ובסוף מילה – הזיהוי הקולי מוסיף/משמיט אותן
        return t.split(" ").joinToString(" ") { w ->
            if (w.length <= 1) w else w.first() + w.substring(1).replace("י", "").replace("ו", "")
        }
    }
}
