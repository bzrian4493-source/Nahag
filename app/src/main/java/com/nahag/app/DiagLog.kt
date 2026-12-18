package com.nahag.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * יומן תקלות: שורות קצרות עם שעה (שאלה → מובנה/AI + כמה שניות, שגיאות, קריסות).
 * נשמר רק בטלפון (filesDir/diag.log, עד ~400 שורות). המשתמש משתף/מעתיק מהגדרות ← יומן תקלות.
 */
object DiagLog {
    private const val MAX_LINES = 400
    private var file: File? = null
    private val lock = Any()

    fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.applicationContext.filesDir, "diag.log")
        val app = ctx.applicationContext
        // קריסה – נרשמת לפני שהאפליקציה נסגרת
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val text = "${e.javaClass.simpleName}: ${e.message}\n" + e.stackTrace.take(8).joinToString("\n") { "   at $it" }
                log("💥 קריסה", text)
                // מצב בטוח בפתיחה הבאה (בלי התוספות הכבדות) – כדי שאפשר יהיה לפתוח ולשלוח יומן
                app.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit()
                    .putLong("last_crash", System.currentTimeMillis()).putString("last_crash_text", text.take(900)).commit()
            } catch (x: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun log(tag: String, msg: String) {
        val f = file ?: return
        val line = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date()) + "  " + tag + "  " + redact(msg).replace("\n", "\n   ")
        synchronized(lock) {
            try {
                f.appendText(line + "\n")
                if (f.length() > 120_000) {
                    val lines = f.readLines()
                    f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
                }
            } catch (e: Exception) {
            }
        }
    }

    /** פרטיות: מספרי טלפון / מספרים ארוכים לא נכנסים ליומן */
    private val LONG_NUMBER = Regex("""\+?\d[\d\-]{5,}\d""")
    fun redact(msg: String): String = msg.replace(LONG_NUMBER, "•••")

    /** קריסה ב-10 הדקות האחרונות → מצב בטוח */
    fun safeMode(ctx: Context): Boolean =
        System.currentTimeMillis() - ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).getLong("last_crash", 0) < 10 * 60_000L

    fun lastCrash(ctx: Context): String = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).getString("last_crash_text", "").orEmpty()

    fun clearCrash(ctx: Context) = ctx.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit().remove("last_crash").apply()

    fun error(where: String, e: Throwable) =
        log("❌ $where", "${e.javaClass.simpleName}: ${e.message ?: ""}".trim())

    fun read(): String = synchronized(lock) {
        try {
            file?.takeIf { it.exists() }?.readText().orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    fun clear() = synchronized(lock) {
        try {
            file?.writeText("")
        } catch (e: Exception) {
        }
    }

    private fun granted(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    /** מצב הטלפון והאפליקציה – לראש הדוח */
    fun report(ctx: Context): String {
        val p = Prefs(ctx)
        val pm = ctx.packageManager
        val ver = try {
            pm.getPackageInfo(ctx.packageName, 0).versionName
        } catch (e: Exception) {
            "?"
        }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val gpsOn = try { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true } catch (e: Exception) { false }
        val netOn = try { lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true } catch (e: Exception) { false }
        val loc = Places.current(ctx)
        val locAge = loc?.let { ((System.currentTimeMillis() - it.time) / 60_000).toString() + " דק' (דיוק ${it.accuracy.toInt()} מ')" } ?: "אין"
        val battery = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        val onDevice = Build.VERSION.SDK_INT >= 31 && try {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        } catch (e: Exception) {
            false
        }
        fun yn(b: Boolean) = if (b) "✅" else "❌"
        return buildString {
            appendLine("עוזי $ver · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("מצב: ${if (Assistant.get(ctx).driveMode) "נהיגה" else "יומי"} · AI: ${if (p.aiEnabled) p.provider else "כבוי"}")
            appendLine("מיקרופון ${yn(granted(ctx, Manifest.permission.RECORD_AUDIO))} · התראות ${yn(Hub.hasAccess(ctx))} · " +
                "אנשי קשר ${yn(WhatsApp.hasContacts(ctx))} · יומן שיחות ${yn(CallsLog.hasAccess(ctx))} · יומן ${yn(Agenda.hasCalendar(ctx))}")
            appendLine("שליחה אוטומטית ${yn(WhatsApp.autoSendOn(ctx))} · חיסכון סוללה כבוי ${yn(battery)} · זיהוי על המכשיר ${yn(onDevice)}")
            appendLine("עוזר ראשי: ${if (UziInteractionService.isActive(ctx)) "עוזי (מחובר)" else if (AssistActivity.isDefault(ctx)) "עוזי (לא מחובר במלואו)" else "אחר"} · " +
                "הקול שלי: ${if (VoiceWake.running) "פעיל, מצב ${p.voiceWakeMode}, אימות ${p.voiceWakeVerify.ifEmpty { "אין" }}" else "כבוי"} · " +
                "הקשבה היום ${Power.listeningMinutesToday(ctx)} דק'")
            appendLine("מיקום: מדויק ${yn(granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION))} · GPS בטלפון ${yn(gpsOn)} · " +
                "רשת ${yn(netOn)} · מיקום אחרון לפני $locAge")
            appendLine("(עוזי לא מדליק GPS – רק קורא את המיקום האחרון שהטלפון כבר יודע)")
        }
    }

    fun shareText(ctx: Context): String = report(ctx) + "\n— יומן —\n" + read().lines().takeLast(150).joinToString("\n") +
        SpeechLog.recent(ctx, 20).let { if (it.isEmpty()) "" else "\n— השערות דיבור —\n" + it.joinToString("\n") }

    fun share(ctx: Context) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "יומן תקלות – עוזי")
            .putExtra(Intent.EXTRA_TEXT, shareText(ctx))
        ctx.startActivity(Intent.createChooser(i, "שתף יומן תקלות").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
