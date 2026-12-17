package com.nahag.app

import android.Manifest
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** המנוע האמיתי (TensorFlow Lite) על הקלטות אמיתיות, והשירות. ההקלטות: local-wake (MIT) */
@RunWith(AndroidJUnit4::class)
class VoiceWakeTest {
    @get:Rule
    val perms: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext

    private fun pad(x: ShortArray): ShortArray {
        val r = java.util.Random(1)
        return ShortArray(x.size + 20000) { i -> if (i in 10000 until 10000 + x.size) x[i - 10000] else (r.nextGaussian() * 8).toInt().toShort() }
    }

    private fun clip(i: Int): ShortArray {
        val b = ins.context.assets.open("ok$i.pcm").use { it.readBytes() }
        return pad(ShortArray(b.size / 2).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) })
    }

    @Test fun engineDetectsSamePhraseOnly() = KwsModel(app).use { m ->
        val t = listOf(Kws.template(clip(0), m)!!, Kws.template(clip(1), m)!!)
        fun best(x: ShortArray): Double {
            val s = KwsStream(m)
            var low = 1.0
            for (at in 0..x.size - Kws.BLOCK step Kws.BLOCK) if (s.push(x.copyOfRange(at, at + Kws.BLOCK)) != null) low = minOf(low, Kws.score(t, s.recent))
            return low
        }
        val same = best(clip(2))
        val reversed = best(clip(2).reversedArray())
        assertTrue("same=$same", same < Kws.threshold(0, verified = false))
        assertTrue("reversed=$reversed", reversed > Kws.threshold(2, verified = true))
    }

    /** השירות עולה, מחזיק מעמד ונכבה – בלי קריסה */
    @Test fun serviceStartsAndStops() {
        app.getSharedPreferences("nahag", 0).edit().remove("last_crash").commit()
        VoiceWake.save(app, listOf(0, 1, 2, 0, 1).map { clip(it) })
        Prefs(app).voiceWake = true
        try {
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
                Thread.sleep(6000)
                assertTrue("השירות לא עלה. ${VoiceWake.last}", VoiceWake.running)
                assertFalse("המנוע לא נטען", VoiceWake.last.startsWith("⚠️"))
                ins.runOnMainSync { VoiceWake.delete(app) }
                Thread.sleep(2000)
                assertFalse(VoiceWake.running)
            }
        } finally {
            Prefs(app).voiceWake = false
        }
    }

    private fun waitFor(what: String, sec: Int, ok: () -> Boolean) {
        val until = System.currentTimeMillis() + sec * 1000
        while (!ok()) {
            if (System.currentTimeMillis() > until) throw AssertionError("$what לא קרה. סטטוס: ${VoiceWake.status} · ${VoiceWake.last}\n" + DiagLog.read().takeLast(1500))
            Thread.sleep(50)
        }
    }

    /** חדר שקט, ופעם אחת (אחרי arm) ההקלטה. בקצב אמיתי, כמו מיקרופון */
    private inner class FakeRoom : Mic(null) {
        private val r = java.util.Random(5)
        override fun read(x: ShortArray, at: Int, n: Int): Int {
            Thread.sleep(n * 1000L / Kws.RATE)
            for (i in 0 until n) {
                val say = voice
                x[at + i] = if (say != null && pos < say.size) say[pos++] else (r.nextGaussian() * 8).toInt().toShort()
            }
            return n
        }
        override val silenced get() = mute
        override fun close() {}
    }
    @Volatile private var voice: ShortArray? = null
    @Volatile private var pos = 0
    @Volatile private var mute = false

    /** מהאזנה לפקודה וחזרה, מעבר לנהיגה וחזרה, והשתקה של Android – על המנוע האמיתי עם מיקרופון מדומה */
    @Test fun handoffBetweenListeningAndCommand() {
        app.getSharedPreferences("nahag", 0).edit().remove("last_crash").commit()
        VoiceWake.save(app, listOf(0, 1, 0, 1, 0).map { clip(it) })
        val prefs = Prefs(app)
        prefs.voiceWake = true
        prefs.voiceWakeVerify = ""
        VoiceWake.testMic = { FakeRoom() }
        val a = Assistant.get(app)
        try {
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
                waitFor("האזנה", 15) { VoiceWake.recording }
                Thread.sleep(3000)
                assertFalse("התעורר משקט", a.busy)
                // "היי עוזי" → סבב מתחיל והמיקרופון משתחרר
                pos = 0
                voice = clip(2)
                waitFor("התעוררות", 8) { a.busy }
                waitFor("שחרור המיקרופון", 2) { !VoiceWake.recording }
                voice = null
                waitFor("סוף הסבב", 60) { !a.busy }
                waitFor("חזרה להאזנה", 5) { VoiceWake.recording }
                // נהיגה: הלולאה הרגילה מקשיבה, ואנחנו משחררים
                ins.runOnMainSync { a.changeDriveMode(true) }
                waitFor("שחרור בנהיגה", 3) { !VoiceWake.recording }
                assertFalse(a.driveByVoice)
                // בחירה בזיהוי הקול בנהיגה
                prefs.voiceWakeDrive = true
                ins.runOnMainSync { a.refreshHandsFree() }
                waitFor("זיהוי הקול בנהיגה", 5) { a.driveByVoice && VoiceWake.recording }
                prefs.voiceWakeDrive = false
                ins.runOnMainSync { a.changeDriveMode(false) }
                waitFor("חזרה מנהיגה", 5) { VoiceWake.recording }
                // Android משתיק את המיקרופון → לא ממשיכים להעמיד פנים
                mute = true
                waitFor("זיהוי השתקה", 6) { VoiceWake.status.contains("השתיק") }
                waitFor("שחרור אחרי השתקה", 2) { !VoiceWake.recording }
                mute = false
                waitFor("התאוששות מהשתקה", 14) { VoiceWake.recording }
            }
        } finally {
            VoiceWake.testMic = null
            prefs.voiceWakeDrive = false
            ins.runOnMainSync { a.changeDriveMode(false); a.stopAll(); VoiceWake.delete(app) }
        }
    }

    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
    }

    /** מסך כבוי, מצב "תמיד": "היי עוזי" מדליק את המסך ומציג את חלון העוזר עם הסבב שהתחיל */
    @Test fun wakesWithScreenOff() {
        app.getSharedPreferences("nahag", 0).edit().remove("last_crash").commit()
        shell("appops set com.nahag.app SYSTEM_ALERT_WINDOW allow")
        VoiceWake.save(app, listOf(0, 1, 0, 1, 0).map { clip(it) })
        val prefs = Prefs(app)
        prefs.voiceWake = true
        prefs.voiceWakeVerify = ""
        prefs.voiceWakeMode = WakePolicy.ALWAYS
        voice = null
        mute = false
        VoiceWake.testMic = { FakeRoom() }
        val a = Assistant.get(app)
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        try {
            // בלי use: הסגירה של ActivityScenario נתקעת כשהמסך כבוי
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java))
            run {
                waitFor("האזנה", 15) { VoiceWake.recording }
                shell("input keyevent 223")
                waitFor("כיבוי מסך", 10) { !pm.isInteractive && !NavOverlay.appVisible }
                Thread.sleep(2000)
                assertTrue("הפסיק להקשיב במסך כבוי: ${VoiceWake.status}", VoiceWake.recording)
                pos = 0
                voice = clip(2)
                waitFor("התעוררות במסך כבוי", 8) { a.busy }
                waitFor("חלון עוזר והמסך נדלק", 8) { AssistActivity.visible && pm.isInteractive }
                android.util.Log.i("QA", "QA PASS: screen-off wake, window shown, screen on")
            }
        } finally {
            voice = null
            VoiceWake.testMic = null
            prefs.voiceWakeMode = WakePolicy.BALANCED
            ins.runOnMainSync { a.stopAll(); VoiceWake.delete(app) }
            shell("input keyevent 224")
            shell("input keyevent 82")
        }
    }
}
