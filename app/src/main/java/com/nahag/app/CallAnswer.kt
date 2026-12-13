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
 * ולוחץ על הכפתור בהתראה. בלי הרשאות טלפון נוספות.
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

    fun isAnswer(t: String) = ANSWER_WORDS.any { t.contains(it) } || t.contains("תענה") || t.contains("עונה")
    fun isDecline(t: String) = DECLINE_WORDS.any { t.contains(it) } || t.contains("תדחה") || t.contains("לא עכשיו") ||
        t.contains("תנתק") || t.contains("לא לענות")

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
