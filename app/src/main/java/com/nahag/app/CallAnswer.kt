package com.nahag.app

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification

/** שיחה שמצלצלת עכשיו (טלפון רגיל / וואטסאפ / כל אפליקציה עם התראת שיחה) */
data class RingingCall(
    val key: String,
    val pkg: String,
    val caller: String,
    val answer: PendingIntent?,
    val decline: PendingIntent?,
)

/**
 * מענה לשיחות בקול: התראת השיחה (CATEGORY_CALL) מגיעה ל-NahagNotificationListener → `detect` מוצא את כפתורי "ענה"/"דחה"
 * (קודם extras של CallStyle, אחרת לפי שם הכפתור) → `Assistant.onIncomingCall` מנמיך צלצול, שואל "לענות?",
 * מקשיב עד סוף הצלצול, ולוחץ על הכפתור בהתראה. בלי הרשאות טלפון נוספות.
 * `call_voice` (ברירת מחדל כן) – בנהיגה; `call_voice_daily` (ברירת מחדל כבוי) – גם מחוץ לנהיגה.
 */
object CallAnswer {
    private val ANSWER_WORDS = listOf("ענה", "מענה", "קבל", "answer", "accept", "pick up")
    private val DECLINE_WORDS = listOf("דחה", "דחייה", "דחיה", "סרב", "decline", "reject", "dismiss")

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE)
    fun driveOn(ctx: Context) = sp(ctx).getBoolean("call_voice", true)
    fun dailyOn(ctx: Context) = sp(ctx).getBoolean("call_voice_daily", false)
    fun setDrive(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("call_voice", v).apply()
    fun setDaily(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("call_voice_daily", v).apply()
    fun enabled(ctx: Context, driveMode: Boolean) = if (driveMode) driveOn(ctx) else dailyOn(ctx)

    /** null = לא התראת שיחה נכנסת */
    fun detect(sbn: StatusBarNotification): RingingCall? {
        val n = sbn.notification ?: return null
        if (n.category != Notification.CATEGORY_CALL) return null
        val ex: Bundle = n.extras ?: Bundle()
        var answer: PendingIntent? = null
        var decline: PendingIntent? = null
        if (Build.VERSION.SDK_INT >= 31) {
            answer = ex.getParcelable("android.answerIntent")
            decline = ex.getParcelable("android.declineIntent")
        }
        n.actions?.forEach { a ->
            val t = a.title?.toString()?.lowercase().orEmpty()
            if (answer == null && ANSWER_WORDS.any { t.contains(it) }) answer = a.actionIntent
            if (decline == null && DECLINE_WORDS.any { t.contains(it) }) decline = a.actionIntent
        }
        // שיחה פעילה (רק "נתק") – לא שיחה נכנסת
        if (answer == null) return null
        val who = (
            (if (Build.VERSION.SDK_INT >= 28) (ex.getParcelable<android.app.Person>("android.callPerson"))?.name?.toString() else null)
                ?: ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ).orEmpty().let { Messages.cleanName(it) }
        return RingingCall(sbn.key, sbn.packageName, who, answer, decline)
    }

    enum class Reply { ANSWER, DECLINE, SILENCE }

    private val SAY_ANSWER = setOf("ענה", "תענה", "תעני", "עני", "עונה", "לענות", "קבל", "תקבל", "תרים", "הרם", "answer", "accept")
    private val SAY_DECLINE = setOf("דחה", "תדחה", "תדחי", "לדחות", "דוחה", "נתק", "תנתק", "סרב", "תסרב", "decline", "reject")
    private val SAY_SILENCE = setOf("תשתיק", "השתק", "תשתיקי", "להשתיק", "שקט", "תתעלם", "התעלם", "silence", "mute")

    /** מילים ומילות קודקוד לזיהוי בזמן צלצול */
    val HINTS = listOf("ענה", "תענה", "דחה", "תדחה", "תשתיק", "כן", "לא")

    /**
     * מה המשתמש ביקש לעשות בשיחה המצלצלת, לפי מילים שלמות. null = לא ברור, ממשיכים להקשיב.
     * partial – באמצע משפט: רק פקודה מפורשת, בלי "כן"/"לא" ובלי שלילה (המשפט עוד לא נגמר).
     * afterQuestion – מיד אחרי "לענות?": אז גם "כן" ו"לא" מספיקים. אחרת אלה יכולים להיות נוסעים שמדברים.
     */
    fun reply(text: String, partial: Boolean = false, afterQuestion: Boolean = true): Reply? {
        val w = YesNo.words(text)
        if (w.isEmpty()) return null
        val answer = w.any { it in SAY_ANSWER }
        val decline = w.any { it in SAY_DECLINE }
        val silence = w.any { it in SAY_SILENCE }
        val never = "אל" in w
        val no = never || "לא" in w || "בלי" in w
        if (partial && no) return null
        if (listOf(answer, decline, silence).count { it } > 1) return null // "לענות או לדחות" – הד של השאלה
        return when {
            silence -> if (no) null else Reply.SILENCE
            decline -> if (no) null else Reply.DECLINE // "אל תדחה" – לא מנתקים ולא עונים
            // "אל תענה" = לא לענות, אבל לא ביקשו לנתק למתקשר. "לא לענות" = תשובה לשאלה "לענות?"
            answer && never -> Reply.SILENCE
            answer && no -> Reply.DECLINE
            answer -> Reply.ANSWER
            partial || !afterQuestion || w.size > 4 -> null
            no -> Reply.DECLINE
            YesNo.isYes(text) -> Reply.ANSWER
            else -> null
        }
    }

    fun repeatOn(ctx: Context) = sp(ctx).getBoolean("call_repeat", true)
    fun setRepeat(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("call_repeat", v).apply()

    /**
     * "תשתיק": הצלצול נפסק, המתקשר ממשיך לשמוע חיוג. השתקה מלאה דורשת גישת "נא לא להפריע" (יש למי שאישר גישה להתראות);
     * אם נחסם – הצלצול נשאר בעוצמה הנמוכה של lowerRinger. מחזיר פונקציה שמבטלת.
     */
    fun muteRinger(ctx: Context): () -> Unit {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return {}
        return try {
            am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
            val undo = { try { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) { } }
            undo
        } catch (e: Exception) {
            DiagLog.log("📞", "השתקה מלאה נחסמה")
            val none = { }
            none
        }
    }

    fun press(p: PendingIntent?): Boolean = try {
        p?.send(); p != null
    } catch (e: Exception) {
        DiagLog.error("מענה לשיחה", e); false
    }

    /** מנמיך את הצלצול (בלי להשתיק – השתקה דורשת הרשאת "נא לא להפריע"), ומחזיר פונקציה שמחזירה את העוצמה */
    fun lowerRinger(ctx: Context): () -> Unit {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return {}
        val before = try { am.getStreamVolume(AudioManager.STREAM_RING) } catch (e: Exception) { return {} }
        if (before <= 1) return {}
        try {
            repeat(before - 1) { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_LOWER, 0) }
        } catch (e: Exception) { }
        return {
            try {
                val now = am.getStreamVolume(AudioManager.STREAM_RING)
                repeat((before - now).coerceAtLeast(0)) { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_RAISE, 0) }
            } catch (e: Exception) { }
        }
    }
}
