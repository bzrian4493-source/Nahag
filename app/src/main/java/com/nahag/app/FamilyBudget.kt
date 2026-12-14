package com.nahag.app

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest

/**
 * חיבור לאפליקציית התקציב המשפחתי (com.family.budget, ריפו family-budget, הצד שלה: UziBridge.java).
 * "הוצאתי 200 על דלק" → אישור קולי → נרשם שם (וגם בשיטס). "כמה נשאר להוציא" → תשובה מהתקציב.
 * רק אחרי בדיקת חתימה של אפליקציית התקציב. הקישור לשיטס לא נמצא כאן (הריפו של עוזי ציבורי).
 */
object FamilyBudget {
    const val PKG = "com.family.budget"
    private const val AUTH = "com.family.budget.uzi"

    /** SHA-256 של תעודת החתימה של התקציב (familybudget-debug.keystore) */
    private const val CERT = "A6947A10C1F6D75A8054A86E90719C6A766817B4DD44CE0968DA37C09AB4A169"

    const val MISSING = "אפליקציית התקציב לא מותקנת, או שצריך לעדכן אותה לגרסה האחרונה."

    @Suppress("DEPRECATION")
    private fun trusted(ctx: Context): Boolean = try {
        val pm = ctx.packageManager
        val info = pm.resolveContentProvider(AUTH, 0)
        if (info == null || info.packageName != PKG) false
        else {
            val want = CERT.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            if (Build.VERSION.SDK_INT >= 28) {
                pm.hasSigningCertificate(PKG, want, PackageManager.CERT_INPUT_SHA256)
            } else {
                pm.getPackageInfo(PKG, PackageManager.GET_SIGNATURES).signatures.orEmpty().any {
                    MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()), want)
                }
            }
        }
    } catch (e: Exception) {
        false
    }

    private suspend fun call(ctx: Context, method: String, extras: Bundle): String? = withContext(Dispatchers.IO) {
        try {
            if (!trusted(ctx)) null
            else ctx.contentResolver.call(Uri.parse("content://$AUTH"), method, null, extras)
                ?.takeIf { !it.containsKey("error") }?.getString("reply")
        } catch (e: Exception) {
            DiagLog.error("תקציב", e)
            null
        }
    }

    /** text = "דלק 200 במזומן" – אפליקציית התקציב מזהה סכום וקטגוריה */
    suspend fun add(ctx: Context, text: String): String =
        call(ctx, "add", Bundle().apply { putString("text", text) }) ?: MISSING

    suspend fun summary(ctx: Context, category: String = ""): String =
        call(ctx, "summary", Bundle().apply { putString("category", category) }) ?: MISSING

    data class Spoken(val amount: Double, val what: String)

    private val FILLER = setOf("הוצאתי", "הוצאה", "רשום", "תרשום", "תוסיף", "הוסף", "שילמתי", "לתקציב", "בתקציב",
        "שקל", "שקלים", "ש״ח", "שח", "על", "של", "בבקשה", "עוזי", "לי")

    /** "הוצאתי מאתיים שקל על דלק" → 200 + "דלק". null = אין סכום. */
    fun parseSpoken(t: String): Spoken? {
        val words = t.replace("₪", " ").split(" ").filter { it.isNotBlank() }
        // קודם ספרות
        var idx = words.indexOfFirst { it.replace(",", "").toDoubleOrNull() != null }
        var len = 1
        var amount = if (idx >= 0) words[idx].replace(",", "").toDouble() else null
        if (amount == null) {
            // מספר במילים: החלון הארוך ביותר שמתפרש
            loop@ for (n in 4 downTo 1) for (i in 0..words.size - n) {
                val v = HebNum.parse(words.subList(i, i + n))
                if (v != null && v > 0) { amount = v; idx = i; len = n; break@loop }
            }
        }
        val a = amount ?: return null
        if (a <= 0) return null
        val rest = (words.take(idx) + words.drop(idx + len)).filter { it !in FILLER }
            .map { if (it.length > 2 && (it.startsWith("ב") || it.startsWith("ל")) && it.drop(1) in setOf("סופר", "דלק", "מסעדה", "קפה")) it.drop(1) else it }
        return Spoken(a, rest.joinToString(" ").trim())
    }

    fun money(a: Double) = if (a == Math.floor(a)) "${a.toLong()} שקל" else "${"%.2f".format(a)} שקל"
}

object AddExpenseTool : AssistantTool {
    override val name = "add_expense"
    override val description = "רושם הוצאה בתקציב המשפחתי (נשמר גם בשיטס המשותף עם האישה). " +
        "amount = הסכום בשקלים, description = על מה (למשל 'דלק', 'סופר', 'מסעדה'). אפשר 'במזומן' או 'ב-3 תשלומים' בתיאור."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put(
        "properties", JSONObject()
            .put("amount", JSONObject().put("type", "number").put("description", "הסכום בשקלים"))
            .put("description", JSONObject().put("type", "string").put("description", "על מה ההוצאה")),
    ).put("required", org.json.JSONArray().put("amount").put("description"))
    override val needsConfirmation = true
    override fun confirmationPrompt(input: JSONObject) =
        "לרשום הוצאה של ${FamilyBudget.money(input.optDouble("amount"))} על ${input.optString("description")}?"
    override fun statusText(input: JSONObject) = "רושם הוצאה…"
    override suspend fun run(input: JSONObject, context: Context): String {
        val a = input.optDouble("amount", 0.0)
        if (a <= 0) return "לא הבנתי את הסכום."
        return FamilyBudget.add(context, "${input.optString("description")} ${if (a == Math.floor(a)) a.toLong().toString() else a.toString()}".trim())
    }
}

object BudgetSummaryTool : AssistantTool {
    override val name = "budget_summary"
    override val description = "כמה נשאר להוציא בתקציב המשפחתי במחזור הנוכחי (16 עד 15), או בקטגוריה מסוימת."
    override val inputSchema: JSONObject = JSONObject().put("type", "object").put(
        "properties", JSONObject()
            .put("category", JSONObject().put("type", "string").put("description", "קטגוריה (אופציונלי), למשל 'סופר'")),
    )
    override fun statusText(input: JSONObject) = "בודק תקציב…"
    override suspend fun run(input: JSONObject, context: Context): String =
        FamilyBudget.summary(context, input.optString("category", ""))
}
