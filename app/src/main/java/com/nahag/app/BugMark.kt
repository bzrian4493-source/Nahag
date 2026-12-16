package com.nahag.app

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * "עוזי, תקלה" – המשתמש אומר את זה ברגע שמשהו משתבש (בעיקר בנהיגה). נרשם ביומן "🚩 תקלה" עם תמונת מצב:
 * מצב נהיגה, מה עוזי עושה, "היי עוזי", מוזיקה (מתנגן/מושתק/עוצמה), ניווט, בלוטוס לרכב, שיחה. אחר כך המשתמש שולח את היומן.
 */
object BugMark {
    private val TRIGGERS = listOf("תקלה", "באג", "יש תקלה", "יש באג", "תרשום תקלה", "סמן תקלה", "דווח תקלה", "תדווח תקלה")

    /** null = לא פקודת תקלה. אחרת – התיאור שנאמר אחרי המילה ("" אם אין) */
    fun parse(t: String): String? {
        val s = t.trim()
        val hit = TRIGGERS.sortedByDescending { it.length }.firstOrNull { s == it || s.startsWith("$it ") } ?: return null
        return s.removePrefix(hit).trim().let { if (it.length < 2) "" else it }
    }

    fun mark(ctx: Context, note: String): String {
        val a = Assistant.get(ctx)
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        val muted = try { am.isStreamMute(AudioManager.STREAM_MUSIC) } catch (e: Exception) { false }
        val bt = try {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        } catch (e: Exception) { false }
        val track = Live.track
        val parts = listOf(
            if (note.isNotBlank()) "\"$note\"" else "",
            if (a.driveMode) "נהיגה" else "בית",
            "עוזי ${a.state}",
            "היי עוזי: ${a.wakeStatus.ifBlank { "כבוי" }}",
            "מוזיקה: ${if (am.isMusicActive) "מתנגנת" else "לא"}" +
                (track?.let { " · ${it.pkg.substringAfterLast('.')} ${if (it.playing) "▶" else "⏸"}" } ?: ""),
            "עוצמה $vol%${if (muted) " 🔇מושתק" else ""}",
            "רכב ${if (bt) "מחובר לשמע" else "לא בשמע"}",
            if (Live.nav != null) "ניווט פעיל" else "",
            "מצב שמע ${am.mode}",
        ).filter { it.isNotBlank() }
        DiagLog.log("🚩 תקלה", parts.joinToString(" | "))
        return "רשמתי את התקלה. כשתעצור, שלח לי את יומן התקלות מההגדרות"
    }
}
