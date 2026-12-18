package com.nahag.app

import android.content.Context
import android.os.Bundle
import android.speech.tts.Voice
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
    private val appCtx = context.applicationContext
    private val sp = appCtx.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    /** מנוע Google (קול עברי ברור יותר מהמנועים של היצרנים) אם מותקן, אחרת ברירת המחדל של הטלפון */
    private val tts: TextToSpeech = if (isInstalled(appCtx, GOOGLE_TTS)) {
        TextToSpeech(appCtx, this, GOOGLE_TTS)
    } else {
        TextToSpeech(appCtx, this)
    }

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
        applyVoice()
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

    /** קולות עבריים מותקנים במכשיר: (שם, תיאור). הטובים קודם. */
    fun hebrewVoices(): List<Pair<String, String>> = try {
        rankVoices(tts.voices.orEmpty()).mapIndexed { i, v -> v.name to describe(v, i) }
    } catch (e: Exception) {
        emptyList()
    }

    /** שם הקול שנבחר ("" = אוטומטי) */
    var voiceName: String
        get() = sp.getString("tts_voice", "").orEmpty()
        set(v) {
            sp.edit().putString("tts_voice", v).apply()
            applyVoice()
        }

    /** הקול שנבחר, ואם לא נבחר – הקול העברי הכי איכותי שמותקן במכשיר (לא דורש אינטרנט) */
    private fun applyVoice() {
        try {
            val all = rankVoices(tts.voices.orEmpty())
            val chosen = all.firstOrNull { it.name == voiceName } ?: all.firstOrNull() ?: return
            tts.voice = chosen
        } catch (e: Exception) {
            // לא נורא – נשאר הקול של setLanguage
        }
    }

    private fun rankVoices(voices: Set<Voice>): List<Voice> = voices
        .filter { it.locale.language == "iw" || it.locale.language == "he" }
        .filter { !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        .sortedWith(
            compareBy<Voice>({ it.isNetworkConnectionRequired }, { -it.quality }, { it.latency }, { it.name }),
        )

    private fun describe(v: Voice, i: Int): String {
        val q = if (v.quality >= Voice.QUALITY_HIGH) "איכות גבוהה" else "איכות רגילה"
        val net = if (v.isNetworkConnectionRequired) "צריך אינטרנט" else "עובד בלי אינטרנט"
        return "קול ${i + 1} · $q · $net"
    }

    private fun finish(id: String?) {
        if (id != null) pending.remove(id)?.complete(Unit)
    }

    suspend fun speak(text: String, rate: Float = 1.0f) {
        if (!ready.await()) return
        val clean = forEar(cleanForSpeech(text))
        if (clean.isBlank()) return
        tts.setSpeechRate(rate)
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        pending[id] = done
        audio.requestAudioFocus(focusRequest)
        try {
            if (tts.speak(clean, TextToSpeech.QUEUE_FLUSH, params, id) == TextToSpeech.ERROR) {
                pending.remove(id)
                return
            }
            // מנוע שנתקע לא תוקע את עוזי: מקסימום לפי אורך הטקסט
            val limit = 4_000L + (clean.length * 140L / rate.coerceAtLeast(0.5f)).toLong()
            if (kotlinx.coroutines.withTimeoutOrNull(limit) { done.await() } == null) {
                pending.remove(id)
                tts.stop()
                DiagLog.log("🔈 הקראה", "נתקעה – נעצרה אחרי ${limit / 1000} שניות")
            }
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
        const val GOOGLE_TTS = "com.google.android.tts"

        private fun isInstalled(ctx: Context, pkg: String): Boolean = try {
            ctx.packageManager.getApplicationInfo(pkg, 0)
            true
        } catch (e: Exception) {
            false
        }

        /** קיצורים שמנוע ההקראה אומר לא ברור → מילים מלאות */
        fun forEar(s: String): String = s
            .replace(Regex("""(\d)\s*%"""), "$1 אחוז")
            .replace(Regex("""(\d)\s*₪"""), "$1 שקלים")
            .replace("₪", "שקלים ")
            .replace(Regex("""ק["״]מ"""), "קילומטר")
            .replace(Regex("""דק['׳](?=\s|$|[.,])"""), "דקות")
            .replace(Regex("""מ['׳](?=\s|$|[.,])"""), "מטר")
            .replace(Regex("""\s+"""), " ")
            .trim()

        /** מסיר סימני עיצוב שהמודל אולי השאיר, כדי שלא יוקראו */
        fun cleanForSpeech(s: String): String =
            s.replace(Regex("[*#_`>|~]"), " ")
                .replace(Regex("[\\p{So}\\p{Cs}\\x{FE0F}\\x{200D}]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
