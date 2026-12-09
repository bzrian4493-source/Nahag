package com.nahag.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** הקראה בעברית. speak() מחכה עד סוף ההקראה. מוזיקה ברקע מונמכת בזמן הדיבור. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val tts = TextToSpeech(context.applicationContext, this)

    /** null = הכול תקין; אחרת הודעת בעיה להצגה */
    @Volatile
    var problem: String? = null
        private set

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            problem = "מנוע ההקראה לא זמין במכשיר"
            ready.complete(false)
            return
        }
        val r = tts.setLanguage(Locale("he", "IL"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            problem = "אין קול עברי במנוע ההקראה. התקן 'עברית' בהגדרות ← הקראת טקסט"
        }
        tts.setAudioAttributes(attrs)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finish(utteranceId)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
        })
        ready.complete(true)
    }

    private fun finish(id: String?) {
        if (id != null) pending.remove(id)?.complete(Unit)
    }

    suspend fun speak(text: String, rate: Float = 1.0f) {
        if (!ready.await()) return
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return
        tts.setSpeechRate(rate)
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        pending[id] = done
        audio.requestAudioFocus(focusRequest)
        try {
            if (tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
                pending.remove(id)
                return
            }
            done.await()
        } catch (e: CancellationException) {
            tts.stop()
            throw e
        } finally {
            audio.abandonAudioFocusRequest(focusRequest)
        }
    }

    fun stop() {
        tts.stop()
        pending.values.forEach { it.complete(Unit) }
        pending.clear()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }

    companion object {
        /** מסיר סימני עיצוב שהמודל אולי השאיר, כדי שלא יוקראו */
        fun cleanForSpeech(s: String): String =
            s.replace(Regex("[*#_`>|~]"), " ")
                .replace(Regex("[\\p{So}\\p{Cs}\\x{FE0F}\\x{200D}]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
