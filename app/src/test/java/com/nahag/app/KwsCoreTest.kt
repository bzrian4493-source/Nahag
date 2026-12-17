package com.nahag.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** "זיהוי הקול שלי" בלי המודל (הוא נבדק על אמולטור ב-VoiceWakeTest): תדרים, גבולות דיבור, השוואה, שקט */
class KwsCoreTest {
    private val rnd = java.util.Random(3)

    /** שקט, צליל, שקט */
    private fun clip(before: Int, tone: Int, after: Int, hz: Double = 440.0, noise: Double = 8.0) =
        ShortArray(before + tone + after) { i ->
            val s = if (i in before until before + tone) 6000 * sin(2 * PI * hz * i / Kws.RATE) else 0.0
            (s + rnd.nextGaussian() * noise).toInt().toShort()
        }

    @Test fun melPeakFollowsFrequency() {
        fun peak(hz: Double): Int {
            val out = FloatArray(Kws.MELS)
            Kws.melFrame(clip(0, 2000, 0, hz), 100, out)
            return out.indices.maxByOrNull { out[it] }!!
        }
        val p = listOf(200.0, 500.0, 1000.0, 2000.0, 3500.0).map { peak(it) }
        assertEquals(p.sorted(), p)
        assertEquals(5, p.toSet().size)
    }

    @Test fun findsSpeech() {
        val b = Kws.speechBounds(clip(12000, 12000, 16000))!!
        assertTrue("$b", b.first in 11300..12100 && b.last in 23900..24700)
        assertNull(Kws.problem(clip(12000, 12000, 16000)))
        assertNull(Kws.speechBounds(clip(0, 0, 40000)))
        assertNotNull(Kws.problem(clip(12000, 1600, 26000))) // קצר מדי
        assertNotNull(Kws.problem(clip(4000, 32000, 5000))) // ארוך מדי
    }

    @Test fun distanceIgnoresSpeedAndContext() {
        fun v(k: Int) = FloatArray(Kws.DIM).also { it[k] = 1f }
        val t = listOf(v(1), v(2), v(3))
        assertEquals(0.0, Kws.distance(t, listOf(v(9), v(1), v(1), v(2), v(2), v(3))), 1e-6)
        assertTrue(Kws.distance(t, listOf(v(9), v(8), v(7), v(6))) > 0.9)
        assertTrue(Kws.distance(t, listOf(v(1), v(8), v(7))) > 0.5)
        assertEquals(1.0, Kws.score(emptyList(), t), 1e-6)
    }

    @Test fun modelSleepsInSilence() {
        var calls = 0
        val s = KwsStream({ calls++; FloatArray(Kws.DIM) { i -> i.toFloat() } })
        val x = clip(16000 * 5, 8000, 16000 * 5)
        for (at in 0..x.size - Kws.BLOCK step Kws.BLOCK) s.push(x.copyOfRange(at, at + Kws.BLOCK))
        assertTrue("calls=$calls", calls in 10..40) // מתוך 131 בלוקים
    }

    @Test fun thresholds() {
        for (v in listOf(true, false)) assertTrue(Kws.threshold(0, v) < Kws.threshold(1, v) && Kws.threshold(1, v) < Kws.threshold(2, v))
        for (s in 0..2) assertTrue(Kws.threshold(s, false) < Kws.threshold(s, true))
    }

    @Test fun balancedListening() {
        fun a(mode: Int, on: Boolean, locked: Boolean, charging: Boolean, driving: Boolean = false) = WakePolicy.allow(mode, on, locked, charging, driving)
        // מאוזן: מסך דלוק תמיד, כבוי רק בטעינה
        assertTrue(a(1, on = true, locked = true, charging = false))
        assertTrue(a(1, on = false, locked = true, charging = true))
        assertFalse(a(1, on = false, locked = true, charging = false))
        // חסכוני
        assertTrue(a(0, on = true, locked = false, charging = false))
        assertFalse(a(0, on = true, locked = true, charging = true))
        // תמיד, ובנהיגה
        assertTrue(a(2, on = false, locked = true, charging = false))
        assertTrue(a(0, on = false, locked = true, charging = false, driving = true))
    }

    @Test fun lockedPhoneRevealsNothingPrivate() {
        for (t in listOf("מה השעה", "מה השעה?", "איזה יום היום", "כמה סוללה יש", "תדליק פנס", "נגן עומר אדם", "תעיר אותי מחר בשבע", "תפעיל טיימר לעשר דקות", "מה מזג האוויר מחר", "עצור"))
            assertTrue(t, LockGuard.isPublic(t))
        for (t in listOf("מה פספסתי", "מה כתב דני", "תקרא הודעות", "מה יש לי היום", "שלח הודעה לאמא", "מה השעה ומה כתב דני", "נגן את ההודעה האחרונה",
            "תחזור על זה", "כמה נשאר בתקציב", "תתקשר לאמא", "סיכום בוקר", "איפה חניתי", "מה אתה זוכר עליי", "תעיר אותי ותקרא הודעות", "דוח מצב"))
            assertFalse(t, LockGuard.isPublic(t))
    }
}
