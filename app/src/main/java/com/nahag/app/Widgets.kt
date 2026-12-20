package com.nahag.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.CalendarContract
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** עזרים משותפים לווידג'טים של עוזי (Issue #4) */
object WidgetKit {
    const val ACTION_TICK = "com.nahag.app.WIDGET_TICK"

    fun heightDp(m: AppWidgetManager, id: Int): Int = try {
        m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
    } catch (e: Exception) { 0 }

    /** "עכשיו עבודה עד 15:30 · הבא: ילדים 15:30". null = אין יומן עוזי */
    fun blockLine(ctx: Context, now: Long): String? = try {
        val st = DayPlan.store(ctx)
        if (!st.available()) null else {
            val (a, b) = DayPlan.dayRange(now, 0)
            val (cur, next) = DayPlan.nowAndNext(st.list(a, b), now)
            listOfNotNull(
                cur?.let { "עכשיו ${it.title} עד ${Agenda.hm(it.end)}" },
                next?.let { "הבא: ${it.title} ${Agenda.hm(it.begin)}" } ?: if (cur == null) "אין עוד בלוקים היום" else null,
            ).joinToString(" · ")
        }
    } catch (e: Exception) { null }

    /** לחיצה על "דחוף בעבודה" פותחת את פניות סניף */
    fun branchApp(ctx: Context): PendingIntent? {
        val i = ctx.packageManager.getLaunchIntentForPackage(Branch.PKG) ?: return null
        return PendingIntent.getActivity(ctx, 20, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * חיסכון בסוללה: בלי פולינג. מתזמנים עדכון אחד לתחילה/סוף הבלוק הקרוב (התראה לא-מעירה, לא מדויקת).
     */
    fun scheduleBlockTick(ctx: Context, now: Long) {
        try {
            val st = DayPlan.store(ctx)
            if (!st.available()) return
            val (a, b) = DayPlan.dayRange(now, 0)
            val t = st.list(a, b).filter { !it.allDay }.flatMap { listOf(it.begin, it.end) }.filter { it > now }.minOrNull()
                ?: (b + 60_000L) // אחרי חצות – יום חדש
            val pi = PendingIntent.getBroadcast(
                ctx, 30, Intent(ctx, MicWidget::class.java).setAction(ACTION_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).set(AlarmManager.RTC, t + 30_000L, pi)
        } catch (e: Exception) {
        }
    }

    /** תאריך עברי מ-ICU שבתוך אנדרואיד (בלי מקור חדש ובלי רשת) */
    fun hebrewDate(now: Long): String? = try {
        val loc = android.icu.util.ULocale("he_IL@calendar=hebrew;numbers=hebr")
        android.icu.text.SimpleDateFormat("d בMMMM", loc).format(java.util.Date(now))
    } catch (e: Exception) { null }
}

/** ווידג'ט "יומן עוזי": היום, הבלוק עכשיו והבא, מתי לצאת, רצועת שבוע (Issue #4 משימה 2) */
class DayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try { update(context, manager, ids) } catch (e: Exception) { } finally { pending.finish() }
        }.start()
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        val pending = goAsync()
        Thread {
            try { update(context, manager, intArrayOf(id)) } catch (e: Exception) { } finally { pending.finish() }
        }.start()
    }

    companion object {
        private val WEEK = intArrayOf(R.id.wd0, R.id.wd1, R.id.wd2, R.id.wd3, R.id.wd4, R.id.wd5, R.id.wd6)
        private val LETTERS = arrayOf("א", "ב", "ג", "ד", "ה", "ו", "ש")

        /** לקרוא מחוץ ל-Main thread */
        fun update(ctx: Context, m: AppWidgetManager, ids: IntArray? = null) {
            val all = ids ?: m.getAppWidgetIds(ComponentName(ctx, DayWidget::class.java))
            for (id in all) m.updateAppWidget(id, views(ctx, WidgetKit.heightDp(m, id)))
        }

        private fun views(ctx: Context, heightDp: Int): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_day)
            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance()
            v.setTextViewText(R.id.day_title, SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(cal.time))
            v.setTextViewText(R.id.day_heb, listOfNotNull(WidgetKit.hebrewDate(now), "עודכן " + Agenda.hm(now)).joinToString(" · "))

            val st = DayPlan.store(ctx)
            if (st.available()) {
                val (a, b) = DayPlan.dayRange(now, 0)
                val list = st.list(a, b)
                val (cur, next) = DayPlan.nowAndNext(list, now)
                v.setTextViewText(R.id.day_now, cur?.let { "עכשיו: ${it.title} עד ${Agenda.hm(it.end)}" } ?: "אין בלוק עכשיו")
                v.setTextViewText(R.id.day_next, next?.let { "הבא: ${it.title} ${DayPlan.span(it)}" } ?: "אין עוד בלוקים היום")
            } else {
                v.setTextViewText(R.id.day_now, "יומן עוזי לא מחובר")
                v.setTextViewText(R.id.day_next, "לחץ לפתיחה ולחיבור")
            }
            val leave = try { LeaveAlert.homeLine(ctx, now) } catch (e: Exception) { null }
            v.setTextViewText(R.id.day_leave, leave.orEmpty())
            v.setViewVisibility(R.id.day_leave, if (leave != null && (heightDp == 0 || heightDp >= 150)) View.VISIBLE else View.GONE)

            // רצועת שבוע: ראשון–שבת, היום מסומן בזהב
            val today = cal.get(Calendar.DAY_OF_WEEK) - 1
            val sun = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -today) }
            for (i in 0..6) {
                val d = (sun.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }.get(Calendar.DAY_OF_MONTH)
                v.setTextViewText(WEEK[i], "${LETTERS[i]} $d")
                if (i == today) {
                    v.setInt(WEEK[i], "setBackgroundResource", R.drawable.widget_btn_gold)
                    v.setTextColor(WEEK[i], Color.parseColor("#FF0A0A0F"))
                } else {
                    v.setInt(WEEK[i], "setBackgroundResource", 0)
                    v.setTextColor(WEEK[i], Color.parseColor("#FF9A9AA6"))
                }
            }

            // לחיצה → יום היומן בעוזי; "חודש" → אפליקציית היומן בתצוגת היום
            v.setOnClickPendingIntent(R.id.day_root, MicWidget.pi(ctx, 21, MicWidget.ACTION_OPEN, "day"))
            v.setOnClickPendingIntent(R.id.day_panel, MicWidget.pi(ctx, 22, MicWidget.ACTION_OPEN, "day"))
            val month = Intent(Intent.ACTION_VIEW, ContentUris.appendId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time"), now).build())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            v.setOnClickPendingIntent(R.id.day_month, PendingIntent.getActivity(ctx, 23, month,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            WidgetKit.scheduleBlockTick(ctx, now)
            return v
        }
    }
}
