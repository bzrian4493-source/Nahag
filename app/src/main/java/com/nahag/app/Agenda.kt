package com.nahag.app

import com.nahag.app.SafeJson.need
import com.nahag.app.SafeJson.needLong
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ───────────── תזכורות (נשמרות בטלפון, AlarmManager) ─────────────

data class Reminder(val id: Int, val text: String, val at: Long)

object Reminders {
    private const val PREFS = "nahag"
    private const val KEY = "reminders"
    private const val CHANNEL = "reminders"

    /** משתנה בכל שינוי – כדי שהמסך יתעדכן */
    var version by mutableStateOf(0)
        private set

    fun list(ctx: Context): List<Reminder> {
        return SafeJson.load(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE), KEY) { o ->
            val id = o.needLong("id") ?: return@load null
            Reminder(id.toInt(), o.need("text") ?: return@load null, o.needLong("at") ?: return@load null)
        }.sortedBy { it.at }
    }

    private fun save(ctx: Context, list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at)) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        version++
    }

    fun add(ctx: Context, text: String, at: Long): Reminder {
        val r = Reminder((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), text.trim(), at)
        save(ctx, list(ctx) + r)
        schedule(ctx, r)
        return r
    }

    fun remove(ctx: Context, id: Int) {
        cancelAlarm(ctx, id)
        save(ctx, list(ctx).filter { it.id != id })
    }

    /** מוחק תזכורות שהטקסט שלהן מכיל את המילים. מחזיר כמה נמחקו. */
    fun removeMatching(ctx: Context, query: String): Int {
        val q = query.trim()
        val hits = list(ctx).filter { q.isBlank() || it.text.contains(q) }
        hits.forEach { cancelAlarm(ctx, it.id) }
        save(ctx, list(ctx).filter { r -> hits.none { it.id == r.id } })
        return hits.size
    }

    private fun pending(ctx: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, id,
        Intent(ctx, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val at = maxOf(r.at, System.currentTimeMillis() + 2_000)
        val pi = pending(ctx, r.id)
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarm(ctx: Context, id: Int) {
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx, id))
    }

    /**
     * אחרי הדלקה, שינוי שעון/אזור זמן, ובכל פתיחה של עוזי. תזכורות שהזמן שלהן עבר בזמן שהטלפון היה כבוי:
     * אחת – מוצגת רגיל; כמה – התראה אחת "פספסת N" במקום מבול.
     */
    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        val (past, future) = list(ctx).partition { it.at < now - 60_000 }
        future.forEach { schedule(ctx, it) }
        when {
            past.size == 1 -> schedule(ctx, past[0])
            past.size > 1 -> {
                save(ctx, future)
                past.forEach { cancelAlarm(ctx, it.id) }
                notifyText(ctx, 1, "⏰ פספסת ${past.size} תזכורות", past.joinToString("\n") { "• ${it.text}" })
            }
        }
    }

    private fun notifyText(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "תזכורות", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(id, n) } catch (e: SecurityException) { }
    }

    fun fire(ctx: Context, id: Int) {
        val r = list(ctx).firstOrNull { it.id == id } ?: return
        save(ctx, list(ctx).filter { it.id != id })
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "תזכורות", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("⏰ תזכורת")
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(r.id, n)
        } catch (e: SecurityException) {
        }
        // ברכב – גם בקול
        val assistant = Assistant.get(ctx)
        if (assistant.driveMode) assistant.say("תזכורת: ${r.text}")
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.fire(context, intent.getIntExtra("id", -1))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
            Reminders.rescheduleAll(context)
            return
        }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.rescheduleAll(context)
            Morning.schedule(context)
            VoiceWakeService.remindAfterBoot(context)
        }
    }
}

// ───────────── יומן (יומן הטלפון / Google) ─────────────

data class CalEvent(val title: String, val begin: Long, val end: Long, val allDay: Boolean)

object Agenda {
    fun hasCalendar(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun canWriteCalendar(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun events(ctx: Context, from: Long, to: Long): List<CalEvent> {
        if (!hasCalendar(ctx)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val out = mutableListOf<CalEvent>()
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.VISIBLE,
                ),
                null, null, CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(4) == 0) continue
                    var begin = c.getLong(1)
                    var end = c.getLong(2)
                    val allDay = c.getInt(3) == 1
                    if (allDay) {
                        // אירוע של יום שלם נשמר ב-UTC
                        begin = utcDayToLocal(begin)
                        end = utcDayToLocal(end)
                    }
                    out += CalEvent(c.getString(0) ?: "(בלי שם)", begin, end, allDay)
                }
            }
        } catch (e: SecurityException) {
        }
        // אותו אירוע מכמה יומנים (למשל חגים) – פעם אחת
        return out.distinctBy { Triple(it.title.trim(), it.begin, it.allDay) }
    }

    private fun utcDayToLocal(utc: Long): Long {
        val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
        return Calendar.getInstance().apply {
            clear()
            set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /** מוסיף אירוע ליומן הראשי. מחזיר false אם אין יומן שאפשר לכתוב אליו. */
    fun addEvent(ctx: Context, title: String, begin: Long, minutes: Int): Boolean {
        if (!canWriteCalendar(ctx)) return false
        val calId = writableCalendar(ctx) ?: return false
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, begin)
            put(CalendarContract.Events.DTEND, begin + minutes * 60_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        return try {
            ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) != null
        } catch (e: Exception) {
            false
        }
    }

    private fun writableCalendar(ctx: Context): Long? =
        queryCalendars(ctx, withPrimary = true) ?: queryCalendars(ctx, withPrimary = false)

    private fun queryCalendars(ctx: Context, withPrimary: Boolean): Long? = try {
        val cols = mutableListOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
        if (withPrimary) cols += CalendarContract.Calendars.IS_PRIMARY
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, cols.toTypedArray(), null, null, null)?.use { c ->
            var best: Long? = null
            var bestScore = -1
            while (c.moveToNext()) {
                if (c.getInt(1) < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                val primary = withPrimary && c.getInt(3) == 1
                val score = (if (primary) 2 else 0) + (if (c.getInt(2) == 1) 1 else 0)
                if (score > bestScore) {
                    bestScore = score
                    best = c.getLong(0)
                }
            }
            best
        }
    } catch (e: Exception) {
        null
    }

    // ---------- טקסט להקראה ----------

    fun dayStart(offsetDays: Int): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, offsetDays)
    }.timeInMillis

    fun hm(t: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))

    /** "היום" / "מחר" / "ביום חמישי, 12 בדצמבר" */
    fun dayWord(t: Long): String {
        val d = ((dayStartOf(t) - dayStart(0)) / 86_400_000L).toInt()
        return when (d) {
            0 -> "היום"
            1 -> "מחר"
            2 -> "מחרתיים"
            else -> SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(Date(t))
        }
    }

    private fun dayStartOf(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun whenText(t: Long): String = "${dayWord(t)} ב-${hm(t)}"

    /** סיכום יום להקראה: אירועים + תזכורות */
    fun summary(ctx: Context, offsetDays: Int): String {
        val from = if (offsetDays == 0) System.currentTimeMillis() else dayStart(offsetDays)
        val to = dayStart(offsetDays + 1)
        val evs = events(ctx, if (offsetDays == 0) dayStart(0) else from, to)
            .filter { it.allDay || it.end > from }
            .filter { !DayPlan.isBackground(it.title) && it.title.trim() != "ילדים" } // בלוקים קבועים של יומן עוזי
        val rems = Reminders.list(ctx).filter { it.at in from until to }
        val day = when (offsetDays) { 0 -> "היום"; 1 -> "מחר"; else -> dayWord(from) }
        val parts = mutableListOf<String>()
        evs.forEach { e -> parts += if (e.allDay) "${e.title}, כל היום" else "ב-${hm(e.begin)} ${e.title}" }
        rems.forEach { r -> parts += "תזכורת ב-${hm(r.at)}: ${r.text}" }
        val noCal = if (!hasCalendar(ctx)) " (היומן לא מחובר – אפשר לחבר במסך העוזר היומי)" else ""
        // משימות
        val tasks = when (offsetDays) {
            0 -> Tasks.briefLine(ctx)
            1 -> Tasks.forDay(ctx, Tasks.dayKey(1)).filter { !it.done }.takeIf { it.isNotEmpty() }?.let { l ->
                (if (l.size == 1) "משימה למחר: " else "${l.size} משימות למחר: ") + Lists.joinHe(l.take(4).map { Tasks.label(it) }) + "."
            }
            else -> null
        }
        val base = if (parts.isEmpty()) "אין לך פגישות $day$noCal."
        else "$day יש לך ${parts.size} דברים: " + parts.joinToString(". ") + "." + noCal
        return if (tasks != null) "$base $tasks" else base
    }
}

// ───────────── זמנים בעברית: "מחר בשמונה", "בעוד חצי שעה", "ביום חמישי בשלוש" ─────────────

object HebrewTime {
    data class Parsed(val at: Long, val rest: String)

    private val NUM = mapOf(
        "אחת" to 1, "אחד" to 1, "שתיים" to 2, "שתים" to 2, "שתי" to 2, "שני" to 2, "שניים" to 2,
        "שלוש" to 3, "שלושה" to 3, "ארבע" to 4, "ארבעה" to 4, "חמש" to 5, "חמישה" to 5,
        "שש" to 6, "שישה" to 6, "שבע" to 7, "שבעה" to 7, "שמונה" to 8, "תשע" to 9, "תשעה" to 9,
        "עשר" to 10, "עשרה" to 10, "אחת עשרה" to 11, "אחד עשר" to 11, "שתים עשרה" to 12, "שנים עשר" to 12,
        "חמש עשרה" to 15, "עשרים" to 20, "עשרים וחמש" to 25, "שלושים" to 30, "ארבעים" to 40,
        "ארבעים וחמש" to 45, "חמישים" to 50,
    )
    private val NUM_RE = NUM.keys.sortedByDescending { it.length }.joinToString("|")
    private val DAYS = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")

    private fun num(s: String): Int? = s.toIntOrNull() ?: NUM[s]

    /** " פחות רבע" → 15 דקות לפני השעה */
    private fun before(suffix: String): Int? = when (suffix.trim()) {
        "פחות רבע" -> 15; "פחות עשרה" -> 10; "פחות חמישה" -> 5; "פחות עשרים" -> 20; else -> null
    }

    fun parse(input: String, nowMs: Long = System.currentTimeMillis()): Parsed? {
        var s = " " + input.replace(Regex("\\s+"), " ").trim() + " "
        val now = Calendar.getInstance().apply { timeInMillis = nowMs }

        // 1. יחסי: "בעוד חצי שעה", "בעוד 10 דקות", "בעוד שעתיים"
        val rel = Regex(" (?:בעוד|עוד) (חצי שעה|רבע שעה|שעה וחצי|שעתיים|שעה|דקה|(\\d+|$NUM_RE) (דקות|דקה|שעות|שעה))(?= )")
        rel.find(s)?.let { m ->
            val minutes = when (m.groupValues[1]) {
                "חצי שעה" -> 30
                "רבע שעה" -> 15
                "שעה וחצי" -> 90
                "שעתיים" -> 120
                "שעה" -> 60
                "דקה" -> 1
                else -> {
                    val n = num(m.groupValues[2]) ?: return null
                    if (m.groupValues[3].startsWith("שע")) n * 60 else n
                }
            }
            s = s.removeRange(m.range)
            return Parsed(nowMs + minutes * 60_000L, clean(s))
        }

        // 2. יום
        var dayOffset: Int? = null
        Regex(" (מחרתיים|מחר|היום|הערב|הלילה)(?= )").find(s)?.let { m ->
            dayOffset = when (m.groupValues[1]) { "מחרתיים" -> 2; "מחר" -> 1; else -> 0 }
            if (m.groupValues[1] == "הערב" || m.groupValues[1] == "הלילה") s = s.replaceRange(m.range, " בערב")
            else s = s.removeRange(m.range)
        }
        if (dayOffset == null) {
            Regex(" (?:ב?יום |ב)(${DAYS.joinToString("|")})(?= )").find(s)?.let { m ->
                val target = DAYS.indexOf(m.groupValues[1]) + 1 // Calendar.SUNDAY = 1
                var diff = target - now.get(Calendar.DAY_OF_WEEK)
                if (diff <= 0) diff += 7
                dayOffset = diff
                s = s.removeRange(m.range)
            }
        }

        // 3. שעה: "בשעה 8", "ב-8:30", "בשמונה וחצי", "בשלוש אחרי הצהריים"
        var hour: Int? = null
        var minute = 0
        val digits = Regex(" (?:בשעה |ב-?)(\\d{1,2})(?::(\\d{2}))?( פחות רבע| פחות עשרה| פחות חמישה| פחות עשרים)?(?= )")
        val words = Regex(" (?:בשעה |ב)($NUM_RE)( וחצי| ורבע| ועשרה| ועשרים| וחמישה| בדיוק| פחות רבע| פחות עשרה| פחות חמישה| פחות עשרים)?(?= )")
        val dm = digits.find(s)
        if (dm != null) {
            hour = dm.groupValues[1].toInt()
            minute = dm.groupValues[2].toIntOrNull() ?: 0
            before(dm.groupValues[3])?.let { b -> hour = (hour!! + 23) % 24; minute = 60 - b }
            s = s.removeRange(dm.range)
        } else {
            words.find(s)?.let { m ->
                val h = NUM[m.groupValues[1]]
                if (h != null && h in 1..12) {
                    hour = h
                    minute = when (m.groupValues[2].trim()) {
                        "וחצי" -> 30; "ורבע" -> 15; "ועשרה" -> 10; "ועשרים" -> 20; "וחמישה" -> 5; else -> 0
                    }
                    // "בשמונה פחות רבע" = 7:45
                    before(m.groupValues[2])?.let { b -> hour = if (h == 1) 12 else h - 1; minute = 60 - b }
                    s = s.removeRange(m.range)
                }
            }
        }
        if (hour == null && dayOffset == null) return null
        if (hour != null && (hour!! > 23 || minute > 59)) return null

        // 4. בוקר / ערב
        val evening = Regex(" (בערב|בלילה|אחרי הצהריים|אחר הצהריים|אחה\"צ|בצהריים)(?= )").find(s)
        val morning = Regex(" (בבוקר)(?= )").find(s)
        if (evening != null) s = s.removeRange(evening.range)
        if (morning != null) s = s.removeRange(morning.range)
        var h = hour ?: 9
        // "שתים עשרה בלילה" / "12 בערב" = חצות (סוף היום הזה)
        if (hour == 12 && evening != null && evening.groupValues[1] in setOf("בלילה", "בערב")) {
            h = 24
        } else if (hour != null && h < 12) {
            when {
                evening != null && !(evening.groupValues[1] == "בצהריים" && h >= 11) -> h += 12
                morning == null && h in 1..6 -> h += 12 // "בשלוש" = 15:00
            }
        }

        val c = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, h % 24); set(Calendar.MINUTE, minute)
            add(Calendar.DAY_OF_YEAR, (dayOffset ?: 0) + (if (h == 24) 1 else 0))
        }
        if (dayOffset == null && c.timeInMillis <= nowMs) c.add(Calendar.DAY_OF_YEAR, 1)
        return Parsed(c.timeInMillis, clean(s))
    }

    private fun clean(s: String): String {
        var r = " " + s.replace(Regex("\\s+"), " ").trim() + " "
        for (p in listOf("תזכיר לי", "תזכירי לי", "להזכיר לי", "תזכורת", "תרשום תזכורת", "תקבע תזכורת", "תעשה לי תזכורת")) {
            r = r.replace(" $p ", " ")
        }
        r = r.replace(Regex("\\s+"), " ").trim()
        r = r.removePrefix("ש ").removePrefix("על ").trim()
        return r
    }

    /** "2026-12-10T08:00" (מה-AI) → מילישניות */
    fun iso(s: String): Long? = try {
        val t = s.trim().replace(" ", "T")
        val ldt = java.time.LocalDateTime.parse(if (t.length == 16) "$t:00" else t.take(19))
        ldt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

// ───────────── כלים (AI + פקודות מובנות) ─────────────

private fun props(vararg p: Pair<String, String>): JSONObject {
    val o = JSONObject()
    p.forEach { (k, d) -> o.put(k, JSONObject().put("type", "string").put("description", d)) }
    return o
}

object SetReminderTool : AssistantTool {
    override val name = "set_reminder"
    override val description = "קובע תזכורת בטלפון (התראה, ובנהיגה גם בקול) בזמן מסוים."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", props(
            "text" to "על מה להזכיר, למשל 'להתקשר לבנק'",
            "datetime" to "מתי, בפורמט YYYY-MM-DDTHH:MM לפי השעה המקומית",
        ))
        .put("required", JSONArray().put("text").put("datetime"))
    override fun statusText(input: JSONObject) = "קובע תזכורת…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val at = HebrewTime.iso(input.optString("datetime")) ?: return "זמן לא תקין"
        if (at < System.currentTimeMillis() - 60_000) return "הזמן הזה כבר עבר"
        val r = Reminders.add(context, input.optString("text"), at)
        return "בסדר, אזכיר לך ${Agenda.whenText(r.at)}: ${r.text}"
    }
}

object ListRemindersTool : AssistantTool {
    override val name = "list_reminders"
    override val description = "מחזיר את כל התזכורות העתידיות שנקבעו."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put("properties", JSONObject())
    override fun statusText(input: JSONObject) = "בודק תזכורות…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val list = Reminders.list(context)
        if (list.isEmpty()) return "אין תזכורות."
        return list.joinToString(". ") { "${Agenda.whenText(it.at)}: ${it.text}" }
    }
}

object CancelReminderTool : AssistantTool {
    override val name = "cancel_reminder"
    override val description = "מוחק תזכורות שהטקסט שלהן מכיל את המילים שניתנו. ריק = כל התזכורות."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", props("query" to "מילים מהתזכורת, או ריק למחיקת הכול"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val q = input.optString("query").trim()
        val n = App.ctx?.let { c -> Reminders.list(c).count { q.isBlank() || it.text.contains(q) } } ?: 0
        return when {
            q.isBlank() -> "למחוק את כל $n התזכורות"
            n > 1 -> "למחוק $n תזכורות על $q"
            else -> "למחוק את התזכורת על $q"
        }
    }

    override suspend fun run(input: JSONObject, context: Context): String {
        val n = Reminders.removeMatching(context, input.optString("query"))
        return if (n == 0) "לא מצאתי תזכורת כזו" else "נמחקו $n תזכורות"
    }
}

object AgendaTool : AssistantTool {
    override val name = "get_agenda"
    override val description = "מה ביומן ובתזכורות ביום מסוים (אירועים מיומן הטלפון/Google + תזכורות)."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", props("date" to "YYYY-MM-DD, או today / tomorrow"))
    override fun statusText(input: JSONObject) = "בודק ביומן…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val d = input.optString("date").trim()
        val offset = when (d) {
            "", "today" -> 0
            "tomorrow" -> 1
            else -> HebrewTime.iso("${d}T12:00")?.let {
                ((it - Agenda.dayStart(0)) / 86_400_000L).toInt()
            } ?: 0
        }
        return Agenda.summary(context, offset)
    }
}

object AddEventTool : AssistantTool {
    override val name = "add_calendar_event"
    override val description = "מוסיף אירוע/פגישה ליומן של הטלפון (Google)."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", props(
            "title" to "שם האירוע",
            "start" to "התחלה, YYYY-MM-DDTHH:MM לפי השעה המקומית",
            "minutes" to "משך בדקות (ברירת מחדל 60)",
        ))
        .put("required", JSONArray().put("title").put("start"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject): String {
        val at = HebrewTime.iso(input.optString("start"))
        return "לקבוע ביומן: ${input.optString("title")}" + (at?.let { ", ${Agenda.whenText(it)}" } ?: "")
    }
    override fun statusText(input: JSONObject) = "מוסיף ליומן…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val at = HebrewTime.iso(input.optString("start")) ?: return "זמן לא תקין"
        if (!Agenda.canWriteCalendar(context)) return "אין גישה ליומן. צריך לחבר יומן במסך העוזר היומי"
        val minutes = input.optString("minutes").toIntOrNull()?.coerceIn(5, 24 * 60) ?: 60
        val title = input.optString("title").ifBlank { "פגישה" }
        return if (Agenda.addEvent(context, title, at, minutes)) "נקבע ביומן: $title, ${Agenda.whenText(at)}"
        else "לא מצאתי יומן שאפשר לכתוב אליו"
    }
}
