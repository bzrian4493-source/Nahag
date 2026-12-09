package com.nahag.app

import android.content.Context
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

object Tools {
    val ALL: List<AssistantTool> = listOf(DateTimeTool, BatteryTool)
}
