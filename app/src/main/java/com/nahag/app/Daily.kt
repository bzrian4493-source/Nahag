package com.nahag.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CallLog
import android.service.notification.NotificationListenerService
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * עוזר יומי: שיחות שלא נענו + "תחזיר לו צלצול", שעון מעורר וטיימר, "איפה חניתי?", סיכום ערב,
 * "מה המספר של X", שליחת מיקום, נא לא להפריע בנהיגה, ווידג'ט במסך הבית.
 */

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

private fun hm(ms: Long) = SimpleDateFormat("H:mm", Locale.US).format(Date(ms))

private fun ago(ms: Long): String {
    val min = ((System.currentTimeMillis() - ms) / 60_000).toInt()
    return when {
        min < 1 -> "עכשיו"
        min == 1 -> "לפני דקה"
        min < 60 -> "לפני $min דקות"
        min < 120 -> "לפני שעה"
        min < 24 * 60 -> "לפני ${min / 60} שעות"
        else -> "ב-" + SimpleDateFormat("d/M בשעה H:mm", Locale.US).format(Date(ms))
    }
}

private fun nameSchema(desc: String = "שם או כינוי") = JSONObject().put("type", "object")
    .put("properties", JSONObject().put("name", JSONObject().put("type", "string").put("description", desc)))
    .put("required", JSONArray().put("name"))

private fun emptySchema() = JSONObject().put("type", "object").put("properties", JSONObject())

// ───────────── שיחות שלא נענו ─────────────

object CallsLog {
    data class Missed(val name: String, val number: String, val time: Long, val count: Int)

    fun hasAccess(ctx: Context) = granted(ctx, Manifest.permission.READ_CALL_LOG)

    /** שיחות שלא נענו ב-24 השעות האחרונות, מקובצות לפי מספר (החדשה קודם) */
    fun missed(ctx: Context, sinceMs: Long = System.currentTimeMillis() - 24 * 3600_000L): List<Missed> {
        if (!hasAccess(ctx)) return emptyList()
        val rows = mutableListOf<Triple<String, String, Long>>()
        try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} > ?",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString(), sinceMs.toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && rows.size < 50) {
                    val num = c.getString(1).orEmpty()
                    rows += Triple(c.getString(0).orEmpty(), num, c.getLong(2))
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return rows.groupBy { WhatsApp.normalize(it.second) ?: it.second }.values.map { g ->
            val f = g.first()
            Missed(f.first.ifBlank { spaced(f.second).ifBlank { "מספר חסוי" } }, f.second, f.third, g.size)
        }
    }

    fun summary(ctx: Context): String? {
        if (!hasAccess(ctx)) return null
        val list = missed(ctx)
        if (list.isEmpty()) return "אין שיחות שלא נענו."
        val total = list.sumOf { it.count }
        val head = if (total == 1) "שיחה אחת שלא נענתה" else "$total שיחות שלא נענו"
        val who = list.take(4).joinToString(", ") { m ->
            m.name + (if (m.count > 1) " ${m.count} פעמים" else "") + " " + ago(m.time)
        }
        return "$head: $who."
    }

    /** "0521234567" → "052 123 4567" – נוח לשמוע */
    fun spaced(num: String): String {
        val d = num.filter { it.isDigit() }
        return when {
            d.length == 10 && d.startsWith("0") -> "${d.substring(0, 3)} ${d.substring(3, 6)} ${d.substring(6)}"
            d.length == 9 && d.startsWith("0") -> "${d.substring(0, 2)} ${d.substring(2, 5)} ${d.substring(5)}"
            else -> d.chunked(3).joinToString(" ")
        }
    }
}

object MissedCallsTool : AssistantTool {
    override val name = "missed_calls"
    override val description = "מי התקשר ולא ענית ב-24 השעות האחרונות."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "בודק שיחות…"
    override suspend fun run(input: JSONObject, context: Context): String =
        CallsLog.summary(context) ?: "צריך לאשר לעוזי גישה ליומן השיחות: הגדרות ← עוזר יומי."
}

object CallBackTool : AssistantTool {
    override val name = "call_back"
    override val description = "מחזיר צלצול (שיחת טלפון) למי שהתקשר אחרון ולא ענית. דורש אישור קולי."
    override val inputSchema = emptySchema()
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val m = App.ctx?.let { CallsLog.missed(it).firstOrNull() }
        return "להחזיר צלצול ל${m?.name ?: "מי שהתקשר"}"
    }
    override fun statusText(input: JSONObject) = "מחייג…"
    override suspend fun run(input: JSONObject, context: Context): String {
        if (!CallsLog.hasAccess(context)) return "צריך לאשר גישה ליומן השיחות: הגדרות ← עוזר יומי."
        val m = CallsLog.missed(context).firstOrNull() ?: return "אין שיחות שלא נענו."
        val direct = granted(context, Manifest.permission.CALL_PHONE)
        return try {
            context.startActivity(
                Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(m.number)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            if (direct) "מתקשר ל${m.name}." else "פתחתי את החייגן עם המספר של ${m.name} – לחץ חייג."
        } catch (e: Exception) {
            "לא הצלחתי להתקשר."
        }
    }
}

// ───────────── שעון מעורר וטיימר (אפליקציית השעון של הטלפון) ─────────────

object AlarmTool : AssistantTool {
    override val name = "set_alarm"
    override val description = "מכוון שעון מעורר באפליקציית השעון (שעה 0-23 ודקות). לשעות שלא נאמר בוקר/ערב – בוקר."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put(
        "properties", JSONObject()
            .put("hour", JSONObject().put("type", "integer"))
            .put("minute", JSONObject().put("type", "integer"))
            .put("label", JSONObject().put("type", "string")),
    ).put("required", JSONArray().put("hour"))
    override fun statusText(input: JSONObject) = "מכוון שעון…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val h = input.optInt("hour", -1)
        val m = input.optInt("minute", 0)
        if (h !in 0..23 || m !in 0..59) return "לאיזו שעה לכוון?"
        return try {
            context.startActivity(
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, h)
                    .putExtra(AlarmClock.EXTRA_MINUTES, m)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, input.optString("label").ifBlank { "עוזי" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            val now = Calendar.getInstance()
            val today = h * 60 + m > now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            "כיוונתי שעון מעורר ל-%d:%02d %s.".format(h, m, if (today) "היום" else "מחר")
        } catch (e: Exception) {
            "לא מצאתי אפליקציית שעון."
        }
    }
}

object TimerTool : AssistantTool {
    override val name = "set_timer"
    override val description = "מפעיל טיימר באפליקציית השעון לכמות שניות."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put(
        "properties", JSONObject()
            .put("seconds", JSONObject().put("type", "integer"))
            .put("label", JSONObject().put("type", "string")),
    ).put("required", JSONArray().put("seconds"))
    override fun statusText(input: JSONObject) = "מפעיל טיימר…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val sec = input.optInt("seconds", 0)
        if (sec !in 1..86_399) return "לכמה זמן?"
        return try {
            context.startActivity(
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, sec)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, input.optString("label").ifBlank { "עוזי" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "טיימר ל" + duration(sec) + "."
        } catch (e: Exception) {
            "לא מצאתי אפליקציית שעון."
        }
    }

    fun duration(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        val parts = mutableListOf<String>()
        if (h > 0) parts += if (h == 1) "שעה" else if (h == 2) "שעתיים" else "$h שעות"
        if (m > 0) parts += if (m == 1) "דקה" else "$m דקות"
        if (s > 0 && h == 0) parts += "$s שניות"
        return parts.joinToString(" ו")
    }
}

// ───────────── מיקום: "איפה חניתי?", שליחת מיקום ─────────────

object Places {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    fun hasFine(ctx: Context) = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    /** המיקום האחרון שהטלפון יודע (Waze/מפות מעדכנים אותו בזמן נסיעה) – בלי להדליק GPS */
    @SuppressLint("MissingPermission")
    fun current(ctx: Context): Location? {
        if (!Morning.hasLocation(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
    }

    /** בזמן נהיגה – שומרים את המיקום האחרון (כדי שיהיה לנו גם אם בניתוק אין גישה) */
    fun track(ctx: Context) {
        val l = current(ctx) ?: return
        if (System.currentTimeMillis() - l.time > 3 * 60_000L) return
        sp(ctx).edit().putString("drive_loc", "${l.latitude},${l.longitude},${l.time}").apply()
    }

    /** ניתוק מהרכב → "חנית כאן" */
    fun onCarDisconnected(ctx: Context) {
        val now = System.currentTimeMillis()
        val l = current(ctx)
        val v = if (l != null && now - l.time < 10 * 60_000L) "${l.latitude},${l.longitude},$now"
        else sp(ctx).getString("drive_loc", null)?.split(",")?.takeIf { it.size == 3 && now - (it[2].toLongOrNull() ?: 0) < 20 * 60_000L }
            ?.let { "${it[0]},${it[1]},$now" }
        if (v != null) sp(ctx).edit().putString("parked", v).apply()
        MicWidget.refresh(ctx, force = true)
    }

    /** "חניתי כאן" – שמירה ידנית */
    fun saveHere(ctx: Context): Boolean {
        val l = current(ctx) ?: return false
        sp(ctx).edit().putString("parked", "${l.latitude},${l.longitude},${System.currentTimeMillis()}").apply()
        MicWidget.refresh(ctx, force = true)
        return true
    }

    fun parked(ctx: Context): Triple<Double, Double, Long>? {
        val p = sp(ctx).getString("parked", null)?.split(",") ?: return null
        if (p.size != 3) return null
        return Triple(p[0].toDoubleOrNull() ?: return null, p[1].toDoubleOrNull() ?: return null, p[2].toLongOrNull() ?: return null)
    }

    /** קואורדינטות → "רחוב הרצל 12, רמת גן" (Nominatim, חינם) */
    fun address(lat: Double, lng: Double): String? = try {
        val o = JSONObject(
            Morning.get("https://nominatim.openstreetmap.org/reverse?format=json&accept-language=he&zoom=18&lat=$lat&lon=$lng")
        ).optJSONObject("address")
        if (o == null) null else {
            val road = o.optString("road")
            val num = o.optString("house_number")
            val city = listOf("city", "town", "village", "suburb").map { o.optString(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
            listOf(listOf(road, num).filter { it.isNotBlank() }.joinToString(" "), city).filter { it.isNotBlank() }.joinToString(", ")
                .ifBlank { null }
        }
    } catch (e: Exception) {
        null
    }

    fun mapsLink(lat: Double, lng: Double) = "https://maps.google.com/?q=%.6f,%.6f".format(Locale.US, lat, lng)

    /** ניווט ברגל לרכב */
    fun walkTo(ctx: Context, lat: Double, lng: Double): Boolean {
        val tries = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=%.6f,%.6f&mode=w".format(Locale.US, lat, lng)))
                .setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:%.6f,%.6f?q=%.6f,%.6f(%s)".format(Locale.US, lat, lng, lat, lng, Uri.encode("הרכב")))),
        )
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
            }
        }
        return false
    }
}

object WhereParkedTool : AssistantTool {
    override val name = "where_parked"
    override val description = "איפה החניתי את הרכב (נשמר אוטומטית כשהבלוטוס של הרכב מתנתק)."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "בודק איפה חנית…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val p = Places.parked(context)
            ?: return if (!Places.hasFine(context)) "עוד לא שמרתי חניה. צריך לאשר מיקום מדויק: הגדרות ← עוזר יומי."
            else "עוד לא שמרתי חניה. היא נשמרת כשיוצאים מהרכב, או כשאומרים: חניתי כאן."
        val addr = withContext(Dispatchers.IO) { withTimeoutOrNull(7000) { Places.address(p.first, p.second) } }
        return "חנית ${ago(p.third)}" + (addr?.let { " ליד $it" } ?: "") + ". אמור: נווט לרכב."
    }
}

object NavToCarTool : AssistantTool {
    override val name = "navigate_to_car"
    override val description = "ניווט ברגל למקום שבו החניתי."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "פותח ניווט…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val p = Places.parked(context) ?: return "עוד לא שמרתי איפה חנית."
        return if (Places.walkTo(context, p.first, p.second)) "פותח ניווט ברגל לרכב." else "לא מצאתי אפליקציית מפות."
    }
}

object SaveParkingTool : AssistantTool {
    override val name = "save_parking"
    override val description = "שומר את המיקום הנוכחי כמקום החניה."
    override val inputSchema = emptySchema()
    override suspend fun run(input: JSONObject, context: Context): String =
        if (Places.saveHere(context)) "שמרתי. אחר כך תשאל: איפה חניתי?" else "אין לי מיקום. צריך לאשר מיקום: הגדרות ← עוזר יומי."
}

object SendLocationTool : AssistantTool {
    override val name = "send_location"
    override val description = "שולח בוואטסאפ לאיש קשר או מועדף קישור למיקום הנוכחי שלי. דורש אישור קולי."
    override val inputSchema = nameSchema()
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val c = App.ctx?.let { WhatsApp.lock(it, input.optString("name")) }
        return "לשלוח ל${WhatsApp.spoken(c, input.optString("name"))} את המיקום שלך בוואטסאפ"
    }
    override fun statusText(input: JSONObject) = "שולח מיקום…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val c = WhatsApp.locked(context, name) ?: return "לא מצאתי את $name באנשי הקשר."
        val l = Places.current(context) ?: return "אין לי מיקום. צריך לאשר מיקום: הגדרות ← עוזר יומי."
        return WhatsApp.send(context, c, "המיקום שלי: " + Places.mapsLink(l.latitude, l.longitude))
    }
}

object ContactNumberTool : AssistantTool {
    override val name = "contact_number"
    override val description = "מקריא את מספר הטלפון של איש קשר או מועדף."
    override val inputSchema = nameSchema()
    override fun statusText(input: JSONObject) = "מחפש…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val name = input.optString("name").trim()
        val c = WhatsApp.findContact(context, name)
            ?: return if (!WhatsApp.hasContacts(context)) "צריך לאשר גישה לאנשי קשר: הגדרות ← הודעות." else "לא מצאתי את $name."
        return "המספר של ${c.name}: ${CallsLog.spaced(c.phone)}."
    }
}

// ───────────── סיכום ערב ─────────────

object Evening {
    suspend fun build(ctx: Context): String = coroutineScope {
        val weatherJob = async(Dispatchers.IO) { withTimeoutOrNull(9000) { Morning.weather(ctx, 1) } }
        val branchJob = async(Dispatchers.IO) { if (Branch.installed(ctx)) Branch.refresh(ctx) else null }
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val parts = mutableListOf<String>()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        parts += (if (hour >= 21 || hour < 5) "לילה טוב!" else "ערב טוב!") + " מחר " +
            SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(tomorrow.time) + "."
        parts += withContext(Dispatchers.IO) { Agenda.summary(ctx, 1) }
        weatherJob.await()?.let { parts += it }
        Tasks.eveningLine(ctx)?.let { parts += it }
        CallsLog.missed(ctx).takeIf { it.isNotEmpty() }?.let { l ->
            parts += "היום לא ענית ל" + l.take(3).joinToString(", ") { it.name } + "."
        }
        branchJob.await()?.let { s -> if (s.open > 0) parts += "בסניף נשארו ${s.open} פניות פתוחות." }
        val shop = Lists.open(ctx, ListKind.SHOPPING).size
        if (shop > 0) parts += if (shop == 1) "ברשימת הקניות פריט אחד." else "ברשימת הקניות $shop פריטים."
        parts.joinToString(" ")
    }
}

object EveningTool : AssistantTool {
    override val name = "evening_summary"
    override val description = "סיכום ערב: מה מחכה מחר (יומן, תזכורות, מזג אוויר), שיחות שלא נענו, פניות פתוחות, קניות."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "מכין סיכום ערב…"
    override suspend fun run(input: JSONObject, context: Context): String = Evening.build(context)
}

// ───────────── נא לא להפריע בנהיגה ─────────────

object DriveDnd {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    /** בנהיגה: רק עדיפות (שיחות ממועדפים לפי הגדרות הטלפון, התראות שקטות – עוזי מקריא). בסוף – מחזיר. */
    fun apply(ctx: Context, driving: Boolean) {
        if (!Prefs(ctx).getBool("drive_dnd")) return
        val l = NahagNotificationListener.instance
        val nm = ctx.getSystemService(NotificationManager::class.java)
        try {
            if (driving) {
                val cur = l?.currentInterruptionFilter ?: nm?.currentInterruptionFilter ?: return
                if (cur != NotificationListenerService.INTERRUPTION_FILTER_ALL) return // כבר במצב שקט – לא נוגעים
                sp(ctx).edit().putBoolean("dnd_set", true).apply()
                if (l != null) l.requestInterruptionFilter(NotificationListenerService.INTERRUPTION_FILTER_PRIORITY)
                else if (nm?.isNotificationPolicyAccessGranted == true) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            } else if (sp(ctx).getBoolean("dnd_set", false)) {
                sp(ctx).edit().putBoolean("dnd_set", false).apply()
                if (l != null) l.requestInterruptionFilter(NotificationListenerService.INTERRUPTION_FILTER_ALL)
                else if (nm?.isNotificationPolicyAccessGranted == true) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } catch (e: Exception) {
        }
    }
}

// ───────────── ווידג'ט במסך הבית ─────────────

class MicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val v = views(context, withBranch = true)
                manager.updateAppWidget(ids, v)
            } catch (e: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_LISTEN = "com.nahag.app.WIDGET_LISTEN"
        const val ACTION_ASK = "com.nahag.app.WIDGET_ASK"
        const val EXTRA_TEXT = "text"

        @Volatile
        private var lastRefresh = 0L

        private fun pi(ctx: Context, code: Int, action: String, text: String? = null) = PendingIntent.getActivity(
            ctx, code,
            IntentToken.sign(ctx, Intent(ctx, MainActivity::class.java)).setAction(action)
                .apply { if (text != null) putExtra(EXTRA_TEXT, text) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** בונה את הווידג'ט עם המידע העדכני. לקרוא מחוץ ל-Main thread (יומן/סניף). */
        private fun views(ctx: Context, withBranch: Boolean): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_mic)
            val now = Calendar.getInstance()
            val hour = now.get(Calendar.HOUR_OF_DAY)
            val hello = when (hour) {
                in 5..11 -> "בוקר טוב"
                in 12..16 -> "צהריים טובים"
                in 17..20 -> "ערב טוב"
                else -> "לילה טוב"
            }
            v.setTextViewText(R.id.widget_title, "עוזי")
            v.setTextViewText(
                R.id.widget_date,
                hello + " · " + SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(now.time),
            )
            v.setTextViewText(R.id.widget_updated, "עודכן " + hm(System.currentTimeMillis()))

            // הודעות
            val msgs = Live.messages
            v.setTextViewText(
                R.id.val_msgs,
                when {
                    !Hub.hasAccess(ctx) -> "צריך לאשר גישה להתראות"
                    msgs.isEmpty() -> "אין הודעות חדשות"
                    else -> {
                        val p = msgs.filter { !it.group }
                        val g = msgs.filter { it.group }.sumOf { it.count }
                        val who = p.take(2).joinToString(", ") { it.sender }
                        listOfNotNull(
                            if (p.isNotEmpty()) "${p.sumOf { it.count }} מאנשים" + (if (who.isNotBlank()) " ($who)" else "") else null,
                            if (g > 0) "$g בקבוצות" else null,
                        ).joinToString(" · ")
                    }
                },
            )

            // היום – האירוע / התזכורת הבאה
            val nowMs = System.currentTimeMillis()
            val today = try {
                val evs = Agenda.events(ctx, Agenda.dayStart(0), Agenda.dayStart(1))
                    .filter { it.allDay || it.end > nowMs }
                    .map { e -> (if (e.allDay) Long.MIN_VALUE else e.begin) to ((if (e.allDay) "" else Agenda.hm(e.begin) + " · ") + e.title) }
                val rems = Reminders.list(ctx).filter { it.at in nowMs until Agenda.dayStart(1) }
                    .map { r -> r.at to (Agenda.hm(r.at) + " · " + r.text) }
                (evs + rems).sortedBy { it.first }.map { it.second }
            } catch (e: Exception) {
                emptyList()
            }
            val openTasks = Tasks.openToday(ctx)
            val tasksText = if (openTasks.isEmpty()) null else "✓ ${openTasks.size} משימות" + " (${openTasks.first().text})"
            v.setTextViewText(
                R.id.val_today,
                listOfNotNull(
                    if (today.isEmpty()) null else today.first() + if (today.size > 1) " +${today.size - 1}" else "",
                    tasksText,
                ).joinToString(" · ").ifBlank { "היום פנוי" },
            )

            // פניות סניף
            val b = if (withBranch && Branch.installed(ctx)) {
                try { kotlinx.coroutines.runBlocking { Branch.refresh(ctx) } } catch (e: Exception) { Branch.summary }
            } else Branch.summary
            v.setTextViewText(
                R.id.val_branch,
                when {
                    !Branch.installed(ctx) -> "אפליקציית פניות סניף לא מותקנת"
                    b == null -> "—"
                    b.open == 0 -> "אין פניות פתוחות"
                    else -> "${b.open} פתוחות" +
                        (if (b.complaints > 0) " · ${b.complaints} תלונות" else "") +
                        (if (b.faults > 0) " · ${b.faults} תקלות" else "")
                },
            )

            // שיחות שלא נענו
            val missed = CallsLog.missed(ctx)
            val calls = missed.sumOf { it.count }.takeIf { it > 0 }?.let { n ->
                (if (n == 1) "שיחה שלא נענתה" else "$n שיחות שלא נענו") + " · " + missed.take(2).joinToString(", ") { it.name }
            }
            v.setTextViewText(
                R.id.val_park,
                calls ?: if (CallsLog.hasAccess(ctx)) "אין שיחות שלא נענו" else "לאישור: הגדרות ← עוזר יומי",
            )
            // כפתור שלישי: המועדף הראשון ("שלח הודעה לאשתי" → עוזי שואל מה לכתוב)
            val fav = Favorites.all(ctx).firstOrNull()
            v.setTextViewText(R.id.widget_parked, if (fav != null) "✉️ ${fav.label}" else "⭐ מועדף")

            // לחיצות
            v.setOnClickPendingIntent(R.id.widget_mic, pi(ctx, 1, ACTION_LISTEN))
            v.setOnClickPendingIntent(R.id.widget_missed, pi(ctx, 2, ACTION_ASK, "מה פספסתי"))
            v.setOnClickPendingIntent(
                R.id.widget_parked,
                if (fav != null) pi(ctx, 3, ACTION_ASK, "שלח הודעה ל${fav.label}") else pi(ctx, 3, ACTION_LISTEN),
            )
            v.setOnClickPendingIntent(R.id.row_msgs, pi(ctx, 4, ACTION_ASK, "מה פספסתי"))
            v.setOnClickPendingIntent(R.id.row_today, pi(ctx, 5, ACTION_ASK, "מה סדר היום"))
            v.setOnClickPendingIntent(R.id.row_branch, pi(ctx, 6, ACTION_ASK, "מה הדחוף בסניף"))
            v.setOnClickPendingIntent(R.id.row_park, pi(ctx, 7, ACTION_ASK, "מי התקשר אליי"))
            v.setOnClickPendingIntent(
                R.id.widget_header,
                PendingIntent.getActivity(
                    ctx, 8, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            return v
        }

        /** עדכון הווידג'ט (לא יותר מפעם ב-20 שניות, אלא אם force). בטוח לקרוא מכל thread. */
        fun refresh(ctx: Context, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastRefresh < 20_000) return
            lastRefresh = now
            val app = ctx.applicationContext
            Thread {
                try {
                    val m = AppWidgetManager.getInstance(app)
                    val ids = m.getAppWidgetIds(ComponentName(app, MicWidget::class.java))
                    if (ids.isNotEmpty()) m.updateAppWidget(ids, views(app, withBranch = false))
                } catch (e: Exception) {
                    DiagLog.error("ווידג'ט", e)
                }
            }.start()
        }
    }
}


/** סוללה: האם בטעינה, וכמה דקות "היי עוזי" הקשיב היום (הדבר שהכי צורך סוללה בעוזי) */
object Power {
    fun charging(ctx: Context): Boolean {
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java) ?: return true
        return bm.isCharging
    }

    fun level(ctx: Context): Int =
        ctx.getSystemService(android.os.BatteryManager::class.java)
            ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

    private fun key() = "listen_" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun addListening(ctx: Context, ms: Long) {
        if (ms <= 0) return
        val sp = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)
        sp.edit().putLong(key(), sp.getLong(key(), 0) + ms).apply()
    }

    fun listeningMinutesToday(ctx: Context): Int =
        (ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).getLong(key(), 0) / 60_000).toInt()

    /** פותח את דף הסוללה של עוזי בהגדרות הטלפון */
    fun openAppBattery(ctx: Context) {
        val tries = listOf(
            Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL").setData(Uri.parse("package:" + ctx.packageName)),
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)),
        )
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
            }
        }
    }
}
