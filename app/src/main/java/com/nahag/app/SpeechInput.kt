package com.nahag.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SpeechException(message: String) : Exception(message)

/** דיבור לטקסט בעברית. חייב לרוץ על ה-Main thread. */
class SpeechInput(private val context: Context) {

    private var current: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /** מחזיר את הטקסט שנאמר, או null אם לא נשמע כלום. זורק SpeechException בשגיאה אמיתית. */
    suspend fun listen(preferOffline: Boolean = false, onPartial: (String) -> Unit = {}): String? =
        suspendCancellableCoroutine { cont ->
            if (!isAvailable()) {
                cont.resumeWithException(SpeechException("זיהוי דיבור לא זמין במכשיר (צריך את אפליקציית Google)"))
                return@suspendCancellableCoroutine
            }
            val r = SpeechRecognizer.createSpeechRecognizer(context)
            current = r
            var closed = false

            fun close() {
                if (closed) return
                closed = true
                r.destroy()
                if (current === r) current = null
            }

            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    firstResult(partialResults)?.let(onPartial)
                }

                override fun onResults(results: Bundle?) {
                    close()
                    if (cont.isActive) cont.resume(firstResult(results)?.takeIf { it.isNotBlank() })
                }

                override fun onError(error: Int) {
                    close()
                    if (!cont.isActive) return
                    val msg = errorMessage(error)
                    if (msg == null) cont.resume(null) else cont.resumeWithException(SpeechException(msg))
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
            }
            r.startListening(intent)
        }

    /** סיום הקשבה מוקדם – מה שנאמר עד עכשיו יעובד */
    fun stopListening() {
        current?.stopListening()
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
        12, 13 -> "עברית לא זמינה בזיהוי הדיבור. הורד עברית ב-Google ← דיבור"
        else -> "שגיאת זיהוי דיבור ($code)"
    }
}
