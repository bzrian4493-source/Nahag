package com.nahag.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SpeechException(message: String, val code: Int = 0) : Exception(message)

/** דיבור לטקסט בעברית. חייב לרוץ על ה-Main thread. */
class SpeechInput(private val context: Context) {

    private var current: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * מחזיר את הטקסט שנאמר, או null אם לא נשמע כלום. זורק SpeechException בשגיאה אמיתית.
     * onDevice – זיהוי על המכשיר בלבד (Android 12+, בלי אינטרנט, בלי צפצוף) אם זמין.
     * noSpeechTimeoutMs – אם לא התחילו לדבר תוך הזמן הזה, מחזיר null (0 = ברירת המחדל של המערכת).
     */
    suspend fun listen(
        preferOffline: Boolean = false,
        onDevice: Boolean = false,
        noSpeechTimeoutMs: Long = 0,
        maxMs: Long = 0,
        onPartial: (String) -> Unit = {},
    ): String? {
        // קודם הזיהוי של Google (תומך בעברית), ואם הוא נכשל בשפה – ברירת המחדל של המערכת
        val google = if (onDevice) null else HebrewSpeech.googleService(context)
        try {
            return listenOnce(preferOffline, onDevice, google, noSpeechTimeoutMs, maxMs, onPartial)
        } catch (e: SpeechException) {
            if (e.code !in LANGUAGE_ERRORS) throw e
            HebrewSpeech.requestDownload(context)
            if (google == null) throw e
        }
        return listenOnce(preferOffline, onDevice, null, noSpeechTimeoutMs, maxMs, onPartial)
    }

    private suspend fun listenOnce(
        preferOffline: Boolean,
        onDevice: Boolean,
        service: ComponentName?,
        noSpeechTimeoutMs: Long,
        maxMs: Long,
        onPartial: (String) -> Unit,
    ): String? =
        suspendCancellableCoroutine { cont ->
            if (!isAvailable()) {
                cont.resumeWithException(SpeechException("זיהוי דיבור לא זמין במכשיר (צריך את אפליקציית Google)"))
                return@suspendCancellableCoroutine
            }
            val useOnDevice = onDevice && Build.VERSION.SDK_INT >= 31 &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            val r = if (useOnDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else if (service != null) SpeechRecognizer.createSpeechRecognizer(context, service)
            else SpeechRecognizer.createSpeechRecognizer(context)
            current = r
            var closed = false
            var began = false
            val timers = mutableListOf<Runnable>()

            fun close() {
                if (closed) return
                closed = true
                Live.micLevel = 0f
                timers.forEach { main.removeCallbacks(it) }
                r.destroy()
                if (current === r) current = null
            }

            if (noSpeechTimeoutMs > 0) {
                val noSpeech = Runnable {
                    if (!began && !closed) {
                        r.cancel()
                        close()
                        if (cont.isActive) cont.resume(null)
                    }
                }
                timers += noSpeech
                main.postDelayed(noSpeech, noSpeechTimeoutMs)
            }
            if (maxMs > 0) {
                val maxTime = Runnable { if (!closed) r.stopListening() }
                timers += maxTime
                main.postDelayed(maxTime, maxMs)
            }

            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {
                    began = true
                }
                override fun onRmsChanged(rmsdB: Float) {
                    Live.micLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    val p = firstResult(partialResults)
                    if (!p.isNullOrBlank()) began = true
                    p?.let(onPartial)
                }

                override fun onResults(results: Bundle?) {
                    close()
                    if (cont.isActive) cont.resume(firstResult(results)?.takeIf { it.isNotBlank() })
                }

                override fun onError(error: Int) {
                    close()
                    if (!cont.isActive) return
                    val msg = errorMessage(error)
                    if (msg == null) cont.resume(null) else cont.resumeWithException(SpeechException(msg, error))
                }
            })

            cont.invokeOnCancellation { main.post { r.cancel(); close() } }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "he-IL")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // בלי אינטרנט: זיהוי על המכשיר (צריך חבילת עברית אופליין מורדת)
                if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                // לסיים מהר אחרי שמפסיקים לדבר (לא להמשיך "להקשיב" עוד הרבה)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            }
            r.startListening(intent)
        }

    /** סיום הקשבה מוקדם – מה שנאמר עד עכשיו יעובד */
    fun stopListening() {
        current?.stopListening()
    }

    companion object {
        /** 12 = ERROR_LANGUAGE_NOT_SUPPORTED, 13 = ERROR_LANGUAGE_UNAVAILABLE */
        private val LANGUAGE_ERRORS = setOf(12, 13)
    }

    private fun firstResult(b: Bundle?): String? =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    /** null = "לא נשמע כלום" (לא שגיאה) */
    private fun errorMessage(code: Int): String? = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "אין אינטרנט, וזיהוי הדיבור בעברית לא מותקן לשימוש בלי אינטרנט. ראה הוראות בהגדרות"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "אין הרשאת מיקרופון"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "זיהוי הדיבור עסוק, נסה שוב"
        SpeechRecognizer.ERROR_AUDIO -> "בעיה במיקרופון"
        12, 13 -> "עברית עדיין לא מותקנת בזיהוי הדיבור. ביקשתי מהטלפון להוריד אותה – " +
            "אם לא הסתדר: הגדרות ← הורד עברית לזיהוי דיבור"
        else -> "שגיאת זיהוי דיבור ($code)"
    }
}
