package com.nahag.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * כלי ש-Claude יכול להפעיל. כדי להוסיף יכולת: מממשים את הממשק ומוסיפים ל-Tools.ALL.
 * כל פעולה שיוצאת החוצה (שליחת SMS, חיוג, הודעה) חייבת needsConfirmation = true –
 * האפליקציה תשאל בקול "כן או לא?" לפני הביצוע.
 */
interface AssistantTool {
    val name: String
    val description: String
    val inputSchema: JSONObject
    val needsConfirmation: Boolean get() = false

    /** מה להקריא לפני אישור, למשל "לשלוח לדני: אני בדרך" */
    fun confirmationPrompt(input: JSONObject): String = ""

    /** הודעה קצרה למסך בזמן הביצוע */
    fun statusText(input: JSONObject): String = "מבצע…"

    suspend fun run(input: JSONObject, context: Context): String
}

private fun emptySchema() = JSONObject().put("type", "object").put("properties", JSONObject())

object DateTimeTool : AssistantTool {
    override val name = "get_date_time"
    override val description = "מחזיר את התאריך, היום בשבוע והשעה הנוכחיים במכשיר."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "בודק שעה…"

    override suspend fun run(input: JSONObject, context: Context): String =
        SimpleDateFormat("EEEE, d בMMMM yyyy, HH:mm", Locale("he", "IL")).format(Date())
}

object BatteryTool : AssistantTool {
    override val name = "get_battery"
    override val description = "מחזיר את אחוז הסוללה של הטלפון והאם הוא בטעינה."
    override val inputSchema = emptySchema()
    override fun statusText(input: JSONObject) = "בודק סוללה…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (bm.isCharging) "בטעינה" else "לא בטעינה"
        return "$pct%, $charging"
    }
}

object NavigateTool : AssistantTool {
    override val name = "navigate"
    override val description = "פותח ניווט ב-Waze ליעד (כתובת, עיר או שם מקום)."
    override val inputSchema: JSONObject = JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().put("destination", JSONObject().put("type", "string").put("description", "היעד, למשל 'דיזנגוף 50 תל אביב'")))
        .put("required", org.json.JSONArray().put("destination"))
    override fun statusText(input: JSONObject) = "פותח ניווט…"

    override suspend fun run(input: JSONObject, context: Context): String {
        val dest = input.optString("destination").trim()
        if (dest.isEmpty()) return "לא נאמר יעד"
        val q = Uri.encode(dest)
        val waze = Intent(Intent.ACTION_VIEW, Uri.parse("waze://?q=$q&navigate=yes"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(waze)
            "פותח ניווט ל$dest בוויז"
        } catch (e: ActivityNotFoundException) {
            // אין Waze מותקן – פותחים את הקישור (דפדפן / מפות)
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$q&navigate=yes"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "Waze לא מותקן, פתחתי קישור ניווט ל$dest"
        }
    }
}

object Tools {
    val ALL: List<AssistantTool> = listOf(
        DateTimeTool, BatteryTool, NavigateTool, MusicTool,
        SetReminderTool, ListRemindersTool, CancelReminderTool, AgendaTool, AddEventTool,
        AddToListTool, GetListTool, RemoveFromListTool, ClearListTool,
        BranchCasesTool, BranchMessageTool, BranchCloseTool, BranchRemindTool,
        WeatherTool, MorningTool,
        MissedMessagesTool, ReadMessageTool, ReplyMessageTool, OnMyWayTool, SendWhatsAppTool,
        WhatsAppCallTool, PhoneCallTool,
        MissedCallsTool, CallBackTool, AlarmTool, TimerTool, WhereParkedTool, NavToCarTool, SaveParkingTool,
        SendLocationTool, ContactNumberTool, EveningTool, CommuteTool,
        AddTaskTool, ListTasksTool, CompleteTaskTool, MoveTaskTool, DeleteTaskTool, DayPlanTool,
        StatusReportTool, RememberTool, PlaceReminderTool, LeaveTool,
        AddExpenseTool, BudgetSummaryTool,
    )
}
