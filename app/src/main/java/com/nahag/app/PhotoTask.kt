package com.nahag.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import java.io.File
import java.util.Calendar

/**
 * משימת תמונה מ"תמונות עבודה" (com.shlomi.workphotos) – רק לפי בחירת שלומי על תמונה.
 * התמונה מועתקת מיד לאחסון הפרטי של עוזי, המשימה נכנסת ל-Tasks הקיים (עם תזכורת ב-due).
 * אפס טוקנים/AI: התמונה לא נשלחת לשום מקום. send_customer = משימה לשלומי בלבד, לא נשלח כלום.
 */
object PhotoTasks {
    const val ACTION = "com.nahag.app.action.CREATE_PHOTO_TASK"
    const val SOURCE_PKG = "com.shlomi.workphotos"
    const val MAX_NOTE = 500
    const val MAX_BYTES = 25L * 1024 * 1024

    val LABELS = mapOf(
        "remind" to "תזכיר לי",
        "check" to "בדוק מלאי או מחיר",
        "send_customer" to "שלח ללקוח",
        "followup" to "מעקב",
    )

    fun label(type: String): String = LABELS[type] ?: type

    /** אימות טהור (נבדק ב-LogicTest). caller = callingPackage/referrer אם זמין. */
    fun validate(
        type: String?, note: String?, photoNote: String?, due: Long,
        sourceApp: String?, caller: String?, now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (type == null || type !in LABELS) return false
        if ((note?.length ?: 0) > MAX_NOTE || (photoNote?.length ?: 0) > MAX_NOTE) return false
        if (sourceApp != SOURCE_PKG) return false
        if (!caller.isNullOrBlank() && caller != SOURCE_PKG) return false
        // due: 0 = בלי תזכורת; אחרת עתידי (עם מרווח קטן לשעון) ולא רחוק מדי
        if (due != 0L && (due < now - 5 * 60_000L || due > now + 366L * 86_400_000L)) return false
        return true
    }

    /** טקסט המשימה כפי שיופיע במסך/בתזכורת/בהקראה */
    fun textFor(type: String, note: String?, photoNote: String?): String {
        val parts = listOfNotNull(
            note?.trim()?.takeIf { it.isNotEmpty() },
            photoNote?.trim()?.takeIf { it.isNotEmpty() && it != note?.trim() },
        )
        return "📌 משימת תמונה: ${label(type)}" + if (parts.isEmpty()) "" else " – " + parts.joinToString(" · ")
    }

    fun dir(ctx: android.content.Context): File = File(ctx.filesDir, "photo_tasks").apply { mkdirs() }
}

/** מקבלת את ה-Intent מ"תמונות עבודה", יוצרת משימה ומחזירה RESULT_OK + task_id. בלי UI. */
class PhotoTaskActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var copied: File? = null
        try {
            val type = intent.getStringExtra("task_type")
            val note = intent.getStringExtra("note")
            val photoNote = intent.getStringExtra("photo_note")
            val due = intent.getLongExtra("due_at_millis", 0L)
            val sourceApp = intent.getStringExtra("source_app")
            val caller = callingPackage ?: referrer?.host
            @Suppress("DEPRECATION")
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (uri == null || !PhotoTasks.validate(type, note, photoNote, due, sourceApp, caller)) {
                setResult(RESULT_CANCELED); finish(); return
            }
            // העתקה מיד – הרשאת ה-URI זמנית. תקרה לגודל, קובץ ריק = כישלון.
            val dest = File(PhotoTasks.dir(this), "pt_${System.currentTimeMillis()}.jpg")
            copied = dest
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("no stream")
            input.use { ins ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > PhotoTasks.MAX_BYTES) throw IllegalStateException("too big")
                        out.write(buf, 0, n)
                    }
                }
            }
            if (dest.length() == 0L) throw IllegalStateException("empty")

            val (day, minute) = if (due > 0) {
                val c = Calendar.getInstance().apply { timeInMillis = due }
                Tasks.dayKeyOf(due) to (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
            } else {
                Tasks.dayKey(0) to -1 // בלי מועד – מופיעה היום ועוברת למחר אם לא נסגרה
            }
            val task = Tasks.addPhoto(
                this, PhotoTasks.textFor(type!!, note, photoNote), day, minute,
                photo = dest.name, photoType = type, photoNote = photoNote?.trim().orEmpty(),
            )
            DiagLog.log("📌 תמונה", "משימה נוצרה: ${PhotoTasks.label(type)}")
            Toast.makeText(this, "נוצרה משימה בעוזי 📌", Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK, Intent().putExtra("task_id", task.id.toString()))
        } catch (e: Exception) {
            copied?.delete()
            DiagLog.log("📌 תמונה", "נדחתה: ${e.javaClass.simpleName}")
            setResult(RESULT_CANCELED)
        }
        finish()
    }
}
