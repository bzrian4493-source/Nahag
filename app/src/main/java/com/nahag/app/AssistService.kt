package com.nahag.app

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * עוזי כעוזר דיגיטלי מלא של Android. כשהמשתמש בוחר בו, המערכת מחזיקה את השירות הזה מחובר תמיד, ולכן:
 * - "זיהוי הקול שלי" חוזר לבד אחרי הדלקת הטלפון (מותר לפתוח מיקרופון מהרקע);
 * - כפתור ההפעלה וקיצור העוזר עובדים גם במסך נעילה.
 * כשעוזר אחר (Gemini) נבחר – המערכת מנתקת אותנו, וכל השאר ממשיך לעבוד כרגיל.
 */
class UziInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        DiagLog.init(applicationContext)
        DiagLog.log("🪟 עוזר", "Android חיבר את עוזי כעוזר הראשי")
        VoiceWake.sync(this)
    }

    override fun onLaunchVoiceAssistFromKeyguard() = AssistActivity.open(this)

    companion object {
        /** true = המערכת מחוברת לשירות (לא רק "נבחר"). אחרי עדכון מגרסה ישנה נדרשת בחירה מחדש או הדלקה */
        fun isActive(c: Context): Boolean = try {
            isActiveService(c, ComponentName(c, UziInteractionService::class.java))
        } catch (e: Exception) {
            false
        }
    }
}

/** המערכת מבקשת להציג עוזר → החלון הקיים (AssistActivity). אין כאן חלון נוסף */
class UziSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = object : VoiceInteractionSession(this) {
        override fun onPrepareShow(args: Bundle?, showFlags: Int) {
            super.onPrepareShow(args, showFlags)
            setUiEnabled(false)
        }

        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            AssistActivity.open(context)
            hide()
        }
    }
}

/**
 * Android דורש מכל עוזר להצהיר על שירות זיהוי דיבור. אנחנו משתמשים בזה של Google, ולכן כאן אין זיהוי.
 * `selectableAsDefault=false` (res/xml/recognition_service.xml) – שלא יהפוך לזיהוי הדיבור של הטלפון.
 */
class UziRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        try { listener?.error(SpeechRecognizer.ERROR_CLIENT) } catch (e: Exception) { }
    }

    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}

/** כשהטלפון נעול והעירו את עוזי בקול או בכפתור העוזר – רק דברים לא פרטיים, אלא אם המשתמש התיר הכול */
object LockGuard {
    const val REPLY = "הטלפון נעול. פתח אותו ואני אעזור."

    fun locked(c: Context): Boolean = c.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true

    private val PRIVATE = Regex("הודע|וואטסאפ|ווצאפ|כתב|פניות|פנייה|יומן|פתק|משימ|זוכר|הוצא|תקציב|קוד")

    private val PUBLIC = listOf(
        "(מה|איזה) (השעה|שעה|התאריך|תאריך|יום)( היום| עכשיו)?",
        "כמה (סוללה|בטריה|בטרייה|אחוז סוללה|אחוזי סוללה)( יש| נשאר| נשארה| יש לי| נשאר לי)?",
        "(עצור|די|שקט|בטל|תפסיק|מספיק|תעצור|תודה|זהו)",
        "(תפעיל|הפעל|תעצור|עצור|תפסיק|הפסק|תמשיך|המשך) (את ה)?מוזיקה",
        "(נגן|תנגן) .{1,40}",
        "(תעביר ל)?שיר (הבא|קודם)",
        "(תגביר|תנמיך)( את המוזיקה| את הווליום| קצת)?",
        "(עוצמה|ווליום) \\d{1,3}",
        "(תעיר|תעירי) אותי .{1,40}",
        "(תפעיל|הפעל|שים|תשים|תכוון) (לי )?(טיימר|שעון מעורר) .{1,40}",
        "(מה|איך) מזג האוויר( היום| מחר| עכשיו)?",
    ).map { Regex(it) }

    /** לוגיקה טהורה (לבדיקות). התאמה מלאה בלבד – "מה השעה ומה כתב דני" לא עובר */
    fun isPublic(raw: String): Boolean {
        val t = raw.replace(Regex("[?!.,״\"'׳\\-]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        if (PRIVATE.containsMatchIn(t)) return false
        return PUBLIC.any { it.matches(t) } || FlashlightTool.parse(t) != null
    }
}
