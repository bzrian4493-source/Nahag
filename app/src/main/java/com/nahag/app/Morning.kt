package com.nahag.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ───────────── סיכום בוקר: יומן + מזג אוויר + זמן נסיעה + פניות סניף + קניות ─────────────
// הכל חינם ובלי מפתח: מזג אוויר Open-Meteo, כתובות Nominatim (OpenStreetMap), מסלול OSRM.
// זמן הנסיעה בלי פקקים (אין שירות חינמי עם פקקים) – לפקקים: "סע לעבודה" פותח Waze.

object Morning {
    private const val UA = "Uzi-personal-assistant/1.0 (Android)"

    internal fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "he")
        return try {
            if (c.responseCode !in 200..299) throw Exception("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ───── מיקום ─────

    fun hasLocation(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    /** המיקום האחרון שהטלפון יודע (בלי להדליק GPS). נשמר גם לפעם הבאה. */
    @SuppressLint("MissingPermission")
    fun lastLocation(ctx: Context): Pair<Double, Double>? {
        if (hasLocation(ctx)) {
            val lm = ctx.getSystemService(LocationManager::class.java)
            val best = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { p -> try { lm?.getLastKnownLocation(p) } catch (e: Exception) { null } }
                .maxByOrNull { it.time }
            if (best != null) {
                sp(ctx).edit().putString("last_loc", "${best.latitude},${best.longitude}").apply()
                return best.latitude to best.longitude
            }
        }
        return sp(ctx).getString("last_loc", null)?.let(::parsePair)
    }

    private fun parsePair(s: String): Pair<Double, Double>? {
        val p = s.split(",")
        return if (p.size == 2) (p[0].toDoubleOrNull() ?: return null) to (p[1].toDoubleOrNull() ?: return null) else null
    }

    /** כתובת → קואורדינטות (נשמר בטלפון כדי לא לשאול כל פעם) */
    fun geocode(ctx: Context, address: String): Pair<Double, Double>? {
        val a = address.trim()
        if (a.isEmpty()) return null
        val key = "geo|$a"
        sp(ctx).getString(key, null)?.let { parsePair(it) }?.let { return it }
        return try {
            val arr = JSONArray(get("https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=il&q=" + Uri.encode(a)))
            if (arr.length() == 0) null
            else {
                val o = arr.getJSONObject(0)
                val r = o.getString("lat").toDouble() to o.getString("lon").toDouble()
                sp(ctx).edit().putString(key, "${r.first},${r.second}").apply()
                r
            }
        } catch (e: Exception) {
            null
        }
    }

    /** איפה לבדוק מזג אוויר: מיקום הטלפון, ואם אין – כתובת הבית */
    private fun weatherPlace(ctx: Context): Pair<Double, Double>? =
        lastLocation(ctx) ?: geocode(ctx, Prefs(ctx).homeAddress)

    // ───── מזג אוויר ─────

    private fun wmo(code: Int): String = when (code) {
        0 -> "בהיר"
        1 -> "בהיר ברובו"
        2 -> "מעונן חלקית"
        3 -> "מעונן"
        45, 48 -> "ערפל"
        51, 53, 55 -> "טפטוף"
        56, 57, 66, 67 -> "גשם קפוא"
        61 -> "גשם קל"
        63 -> "גשם"
        65 -> "גשם חזק"
        71, 73, 75, 77, 85, 86 -> "שלג"
        80 -> "ממטרים קלים"
        81 -> "ממטרים"
        82 -> "ממטרים חזקים"
        95 -> "סופת רעמים"
        96, 99 -> "סופת רעמים עם ברד"
        else -> ""
    }

    /** dayOffset 0 = היום (כולל עכשיו), 1 = מחר. null = אין מיקום / אין אינטרנט */
    fun weather(ctx: Context, dayOffset: Int): String? {
        val (lat, lon) = weatherPlace(ctx) ?: return null
        return try {
            val o = JSONObject(get(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                    "&timezone=auto&forecast_days=2"
            ))
            val d = o.getJSONObject("daily")
            val i = dayOffset.coerceIn(0, 1)
            val max = Math.round(d.getJSONArray("temperature_2m_max").getDouble(i))
            val min = Math.round(d.getJSONArray("temperature_2m_min").getDouble(i))
            val pop = d.getJSONArray("precipitation_probability_max").optInt(i, 0)
            val sky = wmo(d.getJSONArray("weather_code").optInt(i, -1))
            val rain = when {
                pop >= 60 -> ", סיכוי לגשם $pop אחוז – כדאי מטריה"
                pop >= 30 -> ", סיכוי לגשם $pop אחוז"
                else -> ""
            }
            if (i == 0) {
                val cur = o.optJSONObject("current")
                val now = cur?.let { Math.round(it.getDouble("temperature_2m")) }
                val nowSky = cur?.let { wmo(it.optInt("weather_code", -1)) }.orEmpty()
                (if (now != null) "בחוץ $now מעלות" + (if (nowSky.isNotEmpty()) ", $nowSky" else "") + ". " else "") +
                    "היום בין $min ל-$max$rain."
            } else {
                "מחר" + (if (sky.isNotEmpty()) " $sky," else "") + " בין $min ל-$max מעלות$rain."
            }
        } catch (e: Exception) {
            null
        }
    }

    // ───── זמן נסיעה לעבודה ─────

    private fun distKm(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val r = FloatArray(1)
        android.location.Location.distanceBetween(a.first, a.second, b.first, b.second, r)
        return r[0] / 1000.0
    }

    /** "לעבודה בערך 25 דקות נסיעה (בלי פקקים)". null = אין כתובת / כבר שם / אין חיבור */
    fun commute(ctx: Context): String? = commuteTo(ctx, home = false)

    /** זמן נסיעה מהמיקום הנוכחי לעבודה / הביתה (OSRM, חינם, בלי פקקים). null = אין כתובת / כבר שם / אין חיבור */
    fun commuteTo(ctx: Context, home: Boolean): String? {
        val prefs = Prefs(ctx)
        val work = geocode(ctx, if (home) prefs.homeAddress else prefs.workAddress) ?: return null
        val from = lastLocation(ctx) ?: (if (home) geocode(ctx, prefs.workAddress) else geocode(ctx, prefs.homeAddress)) ?: return null
        if (distKm(from, work) < 1.5) return if (home) "אתה כבר ליד הבית." else "אתה כבר ליד העבודה."
        val where = if (home) "הביתה" else "לעבודה"
        return try {
            val o = JSONObject(get(
                "https://router.project-osrm.org/route/v1/driving/" +
                    "${from.second},${from.first};${work.second},${work.first}?overview=false"
            ))
            val sec = o.getJSONArray("routes").getJSONObject(0).getDouble("duration")
            val min = Math.max(1, Math.round(sec / 60.0).toInt())
            val t = if (min < 60) "$min דקות" else "${min / 60} שעות ו-${min % 60} דקות"
            "$where בערך $t נסיעה, בלי פקקים. לזמן עם פקקים אמור: סע ${if (home) "הביתה" else "לעבודה"}."
        } catch (e: Exception) {
            null
        }
    }

    // ───── הסיכום ─────

    private fun hello(hour: Int) = when (hour) {
        in 5..11 -> "בוקר טוב"
        in 12..16 -> "צהריים טובים"
        in 17..20 -> "ערב טוב"
        else -> "לילה טוב"
    }

    /** בונה את הסיכום. רץ ברקע (רשת). כל חלק שנכשל פשוט מדולג. */
    suspend fun build(ctx: Context): String = coroutineScope {
        val now = Calendar.getInstance()
        val weatherJob = async(Dispatchers.IO) { withTimeoutOrNull(9000) { weather(ctx, 0) } }
        val commuteJob = async(Dispatchers.IO) {
            if (now.get(Calendar.HOUR_OF_DAY) < 13) withTimeoutOrNull(9000) { commute(ctx) } else null
        }
        val branchJob = async(Dispatchers.IO) { if (Branch.installed(ctx)) Branch.refresh(ctx) else null }

        val parts = mutableListOf<String>()
        parts += hello(now.get(Calendar.HOUR_OF_DAY)) + Persona.addr(ctx) + "! היום " +
            SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(Date()) + "."
        val w = weatherJob.await()
        parts += w ?: if (!hasLocation(ctx) && Prefs(ctx).homeAddress.isBlank())
            "למזג אוויר צריך לאשר מיקום: הגדרות, סיכום בוקר."
        else "לא הצלחתי לבדוק מזג אוויר."
        parts += withContext(Dispatchers.IO) { Agenda.summary(ctx, 0) }
        commuteJob.await()?.let { parts += it }
        branchJob.await()?.let { s ->
            parts += when {
                s.open == 0 -> "בסניף אין פניות פתוחות."
                s.complaints > 0 -> "בסניף ${s.open} פניות פתוחות, מהן ${if (s.complaints == 1) "תלונה אחת" else "${s.complaints} תלונות"}."
                else -> "בסניף ${s.open} פניות פתוחות."
            }
        }
        val shop = Lists.open(ctx, ListKind.SHOPPING).size
        if (shop > 0) parts += if (shop == 1) "ברשימת הקניות פריט אחד." else "ברשימת הקניות $shop פריטים."
        parts.joinToString(" ")
    }

    // ───── פעם ביום, בהתחברות לרכב בבוקר ─────

    private fun todayKey() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun briefedToday(ctx: Context) = sp(ctx).getString("brief_day", "") == todayKey()

    fun markBriefed(ctx: Context) = sp(ctx).edit().putString("brief_day", todayKey()).apply()

    /** מתאים להקריא אוטומטית בחיבור לרכב: 5:00–11:00, ועוד לא הוקרא היום */
    fun shouldAutoBrief(ctx: Context): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return Prefs(ctx).morningOnCar && h in 5..10 && !briefedToday(ctx)
    }

    // ───── התראה יומית בשעה קבועה ─────

    private const val CHANNEL = "morning"
    const val ACTION_MORNING = "com.nahag.app.MORNING"

    private fun alarmIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7001, Intent(ctx, MorningReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** מתזמן (או מבטל) את ההתראה היומית לפי ההגדרה "HH:mm" */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent(ctx)
        am.cancel(pi)
        val t = Prefs(ctx).morningTime
        val hm = t.split(":").mapNotNull { it.toIntOrNull() }
        if (hm.size != 2) return
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hm[0]); set(Calendar.MINUTE, hm[1])
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 30_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi)
        }
    }

    fun notify(ctx: Context, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "סיכום בוקר", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 7002,
            IntentToken.sign(ctx, Intent(ctx, MainActivity::class.java)).setAction(ACTION_MORNING).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("☀️ סיכום בוקר – לחץ לשמוע")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(7003, n)
        } catch (e: SecurityException) {
        }
    }
}

/** השעה הקבועה הגיעה: מכין סיכום, מציג בהתראה, ומתזמן את מחר */
class MorningReceiver : BroadcastReceiver() {
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        GlobalScope.launch(Dispatchers.IO) {
            try {
                Morning.schedule(app)
                val text = withTimeoutOrNull(8500) { Morning.build(app) } ?: "הסיכום מוכן – לחץ כדי לשמוע."
                Morning.notify(app, text)
            } catch (e: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}

// ───────────── כלים ─────────────

object WeatherTool : AssistantTool {
    override val name = "get_weather"
    override val description = "מזג האוויר במיקום של המשתמש (או בכתובת הבית): היום או מחר."
    override val inputSchema: JSONObject = JSONObject().put("type", "object")
        .put("properties", JSONObject().put("day", JSONObject().put("type", "string").put("description", "today / tomorrow")))
    override fun statusText(input: JSONObject) = "בודק מזג אוויר…"

    override suspend fun run(input: JSONObject, context: Context): String = withContext(Dispatchers.IO) {
        val day = if (input.optString("day") == "tomorrow") 1 else 0
        Morning.weather(context, day)
            ?: if (!Morning.hasLocation(context) && Prefs(context).homeAddress.isBlank())
                "כדי לדעת מזג אוויר צריך לאשר מיקום: הגדרות, סיכום בוקר."
            else "לא הצלחתי לבדוק מזג אוויר כרגע."
    }
}

object MorningTool : AssistantTool {
    override val name = "morning_briefing"
    override val description = "סיכום בוקר: תאריך, מזג אוויר, מה ביומן היום, זמן נסיעה לעבודה, פניות בסניף ורשימת קניות."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put("properties", JSONObject())
    override fun statusText(input: JSONObject) = "מכין סיכום…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val t = Morning.build(context)
        Morning.markBriefed(context)
        return t
    }
}


/** "זמן נסיעה לעבודה" / "כמה זמן הביתה" – בלי בינה מלאכותית, מהיר */
object CommuteTool : AssistantTool {
    override val name = "commute_time"
    override val description = "זמן נסיעה משוער מהמיקום הנוכחי לעבודה או הביתה (בלי פקקים)."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put(
        "properties", JSONObject().put("to", JSONObject().put("type", "string").put("description", "work = לעבודה, home = הביתה")),
    )
    override fun statusText(input: JSONObject) = "מחשב זמן נסיעה…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val home = input.optString("to") == "home"
        val p = Prefs(context)
        if ((if (home) p.homeAddress else p.workAddress).isBlank())
            return "עוד לא שמרתי כתובת ${if (home) "בית" else "עבודה"}. אפשר להוסיף בהגדרות."
        return withContext(Dispatchers.IO) { withTimeoutOrNull(9000) { Morning.commuteTo(context, home) } }
            ?: "לא הצלחתי לחשב עכשיו. אמור: סע ${if (home) "הביתה" else "לעבודה"}, ו-Waze יראה את הזמן עם פקקים."
    }
}
