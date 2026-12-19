package com.nahag.app

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * "מתי לצאת?": הפגישה הבאה ביומן שיש לה מיקום → זמן נסיעה (OSRM, חינם, בלי פקקים) + 10 דק' מרווח.
 * `plan` (מ-MainActivity.onResume / "מתי לצאת") קובע תזכורת רגילה 5 דק' לפני זמן היציאה – פעם אחת לכל פגישה.
 */
object LeaveAlert {
    private const val BUFFER_MIN = 10

    data class Next(val title: String, val begin: Long, val location: String)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    fun next(ctx: Context, withinMs: Long = 8 * 3600_000L): Next? {
        if (!Agenda.hasCalendar(ctx)) return null
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + withinMs)
        }.build()
        return try {
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.ALL_DAY,
                ),
                null, null, CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(3) != 0) continue
                    val begin = c.getLong(1)
                    val loc = c.getString(2)?.trim().orEmpty()
                    if (begin > now && loc.length >= 3) return@use Next(c.getString(0) ?: "פגישה", begin, loc)
                }
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** דקות נסיעה (רשת – לא ב-Main) */
    fun travelMin(ctx: Context, location: String): Int? {
        val to = Morning.geocode(ctx, location) ?: Morning.geocode(ctx, location.substringBefore(",")) ?: return null
        return travelTo(ctx, to)
    }

    /** דקות נסיעה לקואורדינטות (OSRM, בלי פקקים; רשת – לא ב-Main) */
    fun travelTo(ctx: Context, to: Pair<Double, Double>): Int? {
        val from = Morning.lastLocation(ctx) ?: Morning.geocode(ctx, Prefs(ctx).homeAddress) ?: return null
        return try {
            val o = JSONObject(Morning.get(
                "https://router.project-osrm.org/route/v1/driving/${from.second},${from.first};${to.second},${to.first}?overview=false",
            ))
            Math.max(1, Math.round(o.getJSONArray("routes").getJSONObject(0).getDouble("duration") / 60.0).toInt())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun answer(ctx: Context): String = withContext(Dispatchers.IO) {
        val a = Persona.addr(ctx)
        if (!Agenda.hasCalendar(ctx)) return@withContext "צריך לחבר את היומן כדי שאדע מתי לצאת."
        val n = next(ctx) ?: return@withContext "אין פגישה עם מיקום בשעות הקרובות$a."
        val min = travelMin(ctx, n.location) ?: return@withContext "${n.title} ב-${Agenda.hm(n.begin)} ב${n.location}. לא הצלחתי לחשב זמן נסיעה."
        val leave = n.begin - (min + BUFFER_MIN) * 60_000L
        val left = ((leave - System.currentTimeMillis()) / 60_000).toInt()
        schedule(ctx, n, min)
        val whenText = when {
            left <= 0 -> "כדאי לצאת עכשיו$a"
            left < 60 -> "כדאי לצאת בעוד $left דקות, ב-${Agenda.hm(leave)}"
            else -> "כדאי לצאת ב-${Agenda.hm(leave)}"
        }
        "${n.title} ב-${Agenda.hm(n.begin)}. נסיעה כ-$min דקות בלי פקקים. $whenText. אזכיר לך."
    }

    private fun schedule(ctx: Context, n: Next, min: Int) {
        val key = "leave|${n.title}|${n.begin}"
        if (sp(ctx).getBoolean(key, false)) return
        val at = n.begin - (min + BUFFER_MIN + 5) * 60_000L
        if (at <= System.currentTimeMillis()) return
        Reminders.add(ctx, "בעוד 5 דקות כדאי לצאת ל${n.title} (נסיעה כ-$min דקות)", at)
        sp(ctx).edit().putBoolean(key, true).apply()
    }

    // ───── מסך הבית: "מתי לצאת" לפני בלוק עבודה / איסוף ילדים / פגישה עם מיקום ─────

    private val KIDS_PLACES = listOf("איסוף", "ילדים", "גן", "בית ספר", "צהרון")
    private const val RAIN_EXTRA_MIN = 10
    @Volatile private var homeCache: Pair<Long, String?>? = null

    /** מקום האיסוף – מקום שמור בשם "איסוף"/"ילדים"/"גן"/"בית ספר"/"צהרון" */
    private fun kidsPlace(ctx: Context): Pair<Double, Double>? =
        PlaceAlerts.saved(ctx).firstOrNull { it.name in KIDS_PLACES }?.let { it.lat to it.lng }

    /**
     * שורה למסך הבית: "לעבודה 17:00 · צא ב-16:38 · 12 דק' נסיעה". רשת – לא ב-Main. null = אין מה להציג.
     * נסיעה = OSRM בלי פקקים; גשם (תחזית) מוסיף 10 דק'. מטמון 10 דק'.
     */
    fun homeLine(ctx: Context, now: Long = System.currentTimeMillis()): String? {
        homeCache?.let { (at, v) -> if (now - at < 10 * 60_000L) return v }
        val v = try { computeHome(ctx, now) } catch (e: Exception) { null }
        homeCache = now to v
        return v
    }

    private fun computeHome(ctx: Context, now: Long): String? {
        data class Target(val label: String, val begin: Long, val to: Pair<Double, Double>?)
        val within = 3 * 3600_000L
        val targets = mutableListOf<Target>()
        val st = DayPlan.store(ctx)
        if (st.available()) {
            val (d0, d1) = DayPlan.dayRange(now, 0)
            st.list(d0, d1).filter { !it.allDay && it.begin > now && it.begin - now <= within }.sortedBy { it.begin }
                .firstOrNull { DayPlan.isBackground(it.title) || it.title.contains("ילדים") || it.title.contains("איסוף") }
                ?.let { b ->
                    val kids = !DayPlan.isBackground(b.title)
                    targets += Target(if (kids) "לאיסוף" else "לעבודה", b.begin, if (kids) kidsPlace(ctx) else PlaceAlerts.resolve(ctx, "עבודה"))
                }
        }
        next(ctx, within)?.let { n ->
            targets += Target("ל${n.title}", n.begin, Morning.geocode(ctx, n.location) ?: Morning.geocode(ctx, n.location.substringBefore(",")))
        }
        val t = targets.minByOrNull { it.begin } ?: return null
        if (t.to == null) {
            return if (t.label == "לאיסוף") "איסוף ב-${Agenda.hm(t.begin)} · אמור \"תשמור את המקום הזה בתור איסוף\"" else null
        }
        val min = travelTo(ctx, t.to) ?: return null
        if (min <= 3) return null // כבר שם
        val rain = Morning.weather(ctx, 0)?.contains("גשם") == true
        val leave = t.begin - (min + BUFFER_MIN + (if (rain) RAIN_EXTRA_MIN else 0)) * 60_000L
        val left = ((leave - now) / 60_000).toInt()
        val whenText = if (left <= 0) "צא עכשיו" else "צא ב-${Agenda.hm(leave)}"
        return "${t.label} ${Agenda.hm(t.begin)} · $whenText · $min דק' נסיעה" + if (rain) " · גשם +$RAIN_EXTRA_MIN" else ""
    }

    /** בדיקה שקטה (thread): אם יש פגישה עם מיקום – קובע תזכורת יציאה */
    fun plan(ctx: Context) {
        val n = next(ctx) ?: return
        if (sp(ctx).getBoolean("leave|${n.title}|${n.begin}", false)) return
        val min = travelMin(ctx, n.location) ?: return
        schedule(ctx, n, min)
    }
}

/**
 * שגרות במילה אחת:
 * "יוצא לעבודה" → משימות היום + ניווט לעבודה + מוזיקה. "יוצא הביתה" / "סיימתי לעבוד" → סיכום היום + ניווט הביתה + מוזיקה.
 * "לילה טוב" → מה מחכה מחר.
 */
object Routines {
    private val TO_WORK = setOf("יוצא לעבודה", "אני יוצא לעבודה", "נוסע לעבודה", "אני נוסע לעבודה", "בדרך לעבודה", "יאללה לעבודה", "יוצאים לעבודה", "יוצא לסניף", "נוסע לסניף")
    private val TO_HOME = setOf("יוצא הביתה", "אני יוצא הביתה", "נוסע הביתה", "אני נוסע הביתה", "בדרך הביתה", "יאללה הביתה", "סיימתי לעבוד", "סיימתי את היום", "יוצאים הביתה", "סוף יום")
    private val NIGHT = setOf("לילה טוב", "לילה טוב עוזי", "הולך לישון", "אני הולך לישון")

    /** null = לא שגרה. second = לנגן מוזיקה אחרי ההקראה */
    suspend fun command(t: String, ctx: Context): Pair<String, Boolean>? {
        val a = Persona.addr(ctx)
        val p = Prefs(ctx)
        when (t) {
            in TO_WORK -> {
                val parts = mutableListOf("יוצאים לעבודה$a.")
                Tasks.briefLine(ctx)?.let { parts += it }
                if (p.workAddress.isNotBlank()) {
                    NavigateTool.run(JSONObject().put("destination", p.workAddress), ctx); parts += "פתחתי ניווט."
                } else parts += "אין לי כתובת עבודה – אפשר להוסיף בהגדרות."
                return parts.joinToString(" ") to true
            }
            in TO_HOME -> {
                val parts = mutableListOf("יום עבודה הושלם$a.")
                Tasks.eveningLine(ctx)?.let { parts += it }
                CashCount.activeLine(ctx)?.let { parts += "שים לב: $it" }
                if (p.homeAddress.isNotBlank()) {
                    NavigateTool.run(JSONObject().put("destination", p.homeAddress), ctx); parts += "מנווט הביתה."
                }
                return parts.joinToString(" ") to true
            }
            in NIGHT -> return (Evening.build(ctx) + " לילה טוב$a.") to false
        }
        return null
    }
}

object LeaveTool : AssistantTool {
    override val name = "when_to_leave"
    override val description = "מתי לצאת לפגישה הבאה ביומן שיש לה מיקום: זמן נסיעה (בלי פקקים) + 10 דק' מרווח, וקובע תזכורת יציאה."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put("properties", JSONObject())
    override fun statusText(input: JSONObject) = "מחשב זמן יציאה…"
    override suspend fun run(input: JSONObject, context: Context): String = LeaveAlert.answer(context)
}
