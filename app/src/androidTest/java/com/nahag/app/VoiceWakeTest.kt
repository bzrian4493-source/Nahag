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
}
