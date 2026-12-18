package com.nahag.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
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

    /** כל ההשערות של ההקשבה האחרונה, הטובה ראשונה (ראה Hypotheses) */
    var alternatives: List<String> = emptyList()
        private set

    /** ביטחון המנוע לכל השערה (אם המנוע מחזיר), באותו סדר */
    var confidences: FloatArray? = null
        private set

    /** הקשר ההקשבה הנוכחית – כמה שקט מסיים משפט */
    private var mode = Listen.COMMAND
    private val main = Handler(Looper.getMainLooper())

    fun isAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context) && HebrewSpeech.allServices(context).isNotEmpty()

    /**
     * מחזיר את הטקסט שנאמר, או null אם לא נשמע כלום. זורק SpeechException בשגיאה אמיתית.
     * onDevice – זיהוי על המכשיר בלבד (Android 12+, בלי אינטרנט, בלי צפצוף) אם זמין.
     * hints – מילים להעדיף (Android 13+). acceptPartial – true על תוצאה חלקית = מסיימים מיד ומחזירים אותה.
     * audio – במקום המיקרופון: שמע 16kHz מונו 16bit מצינור (Android 13+; לא כל שירות תומך).
     * noSpeechTimeoutMs – אם לא התחילו לדבר תוך הזמן הזה, מחזיר null (0 = ברירת המחדל של המערכת).
     */
    suspend fun listen(
        preferOffline: Boolean = false,
        onDevice: Boolean = false,
        noSpeechTimeoutMs: Long = 0,
        maxMs: Long = 0,
        hints: List<String> = emptyList(),
        acceptPartial: ((String) -> Boolean)? = null,
        audio: ParcelFileDescriptor? = null,
        mode: Listen = Listen.COMMAND,
        onPartial: (String) -> Unit = {},
    ): String? {
        alternatives = emptyList()
        confidences = null
        this.mode = mode
        // קודם הזיהוי של Google (תומך בעברית), ואם הוא נכשל בשפה – ברירת המחדל של המערכת
        val google = if (onDevice) null else HebrewSpeech.googleService(context)
        try {
            return listenOnce(preferOffline, onDevice, google, noSpeechTimeoutMs, maxMs, hints, acceptPartial, audio, onPartial)
        } catch (e: SpeechException) {
            if (e.code !in LANGUAGE_ERRORS || audio != null) throw e // הצינור כבר נקרא – אין ניסיון שני
            HebrewSpeech.requestDownload(context)
            if (google == null) throw e
        }
        return listenOnce(preferOffline, onDevice, null, noSpeechTimeoutMs, maxMs, hints, acceptPartial, audio, onPartial)
    }

    private suspend fun listenOnce(
        preferOffline: Boolean,
        onDevice: Boolean,
        service: ComponentName?,
        noSpeechTimeoutMs: Long,
        maxMs: Long,
        hints: List<String>,
        acceptPartial: ((String) -> Boolean)?,
        audio: ParcelFileDescriptor?,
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
                    // "ענה" באמצע צלצול – לא מחכים לסוף המשפט
                    if (!closed && !p.isNullOrBlank() && acceptPartial?.invoke(p) == true) {
                        r.cancel()
                        close()
                        if (cont.isActive) cont.resume(p)
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (closed) return
                    close()
                    alternatives = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { !it.isNullOrBlank() }
                    confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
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
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, Hypotheses.MAX)
                if (Build.VERSION.SDK_INT >= 33 && hints.isNotEmpty()) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints))
                }
                if (Build.VERSION.SDK_INT >= 33 && audio != null) {
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Kws.RATE)
                }
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // בלי אינטרנט: זיהוי על המכשיר (צריך חבילת עברית אופליין מורדת)
                if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                // לסיים מהר אחרי שמפסיקים לדבר (לא להמשיך "להקשיב" עוד הרבה)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, mode.completeMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, mode.possiblyMs)
            }
            r.startListening(intent)
        }

    /**
     * הקשבה רציפה ל"היי עוזי" (Android 13+, מצב Segmented): מיקרופון אחד פתוח לאורך sessionMs,
     * בלי לסגור ולפתוח את הזיהוי אחרי כל משפט. כל קטע דיבור עובר ל-onSegment; true = נמצא, עוצרים.
     * מחזיר: הקטע שנמצא, "" אם הסשן נגמר בלי התאמה, null אם המצב לא נתמך (הסשן נסגר מיד / תוצאה רגילה).
     */
    @androidx.annotation.RequiresApi(33)
    suspend fun listenSegmented(
        sessionMs: Long,
        onDevice: Boolean,
        preferOffline: Boolean,
        shouldStop: () -> Boolean,
        onSegment: (String) -> Boolean,
    ): String? =
        suspendCancellableCoroutine { cont ->
            if (!isAvailable()) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            val useOnDevice = onDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            val google = if (useOnDevice) null else HebrewSpeech.googleService(context)
            val r = if (useOnDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else if (google != null) SpeechRecognizer.createSpeechRecognizer(context, google)
            else SpeechRecognizer.createSpeechRecognizer(context)
            current = r
            var closed = false
            var segments = 0
            val t0 = System.currentTimeMillis()

            fun finish(value: String?) {
                if (closed) return
                closed = true
                Live.micLevel = 0f
                main.removeCallbacksAndMessages(TOKEN)
                try { r.cancel() } catch (e: Exception) {}
                r.destroy()
                if (current === r) current = null
                if (cont.isActive) cont.resume(value)
            }

            // בדיקה כל 2 שניות: שיחת טלפון / עצירה מבחוץ
            val watch = object : Runnable {
                override fun run() {
                    if (closed) return
                    if (shouldStop()) finish("") else main.postAtTime(this, TOKEN, android.os.SystemClock.uptimeMillis() + 2000)
                }
            }
            main.postAtTime(watch, TOKEN, android.os.SystemClock.uptimeMillis() + 2000)
            // גיבוי: אם המערכת לא סוגרת לבד
            main.postAtTime({ finish("") }, TOKEN, android.os.SystemClock.uptimeMillis() + sessionMs + 8000)

            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {}

                override fun onSegmentResults(segmentResults: Bundle) {
                    segments++
                    // כל אחת מ-3 ההשערות יכולה להכיל "היי עוזי"
                    val all = segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { !it.isNullOrBlank() }
                        .ifEmpty { listOfNotNull(firstResult(segmentResults)?.takeIf { it.isNotBlank() }) }
                    val hit = all.firstOrNull { onSegment(it) } ?: return
                    finish(hit)
                }

                override fun onEndOfSegmentedSession() {
                    // נסגר מהר בלי אף קטע = כנראה לא נתמך כאן
                    val quick = System.currentTimeMillis() - t0 < 4000 && segments == 0
                    finish(if (quick) null else "")
                }

                override fun onResults(results: Bundle?) {
                    // תוצאה רגילה במקום קטעים = המצב הרציף לא נתמך. עדיין בודקים את מה שנאמר.
                    val t = firstResult(results)?.takeIf { it.isNotBlank() }
                    if (t != null && onSegment(t)) finish(t) else finish(null)
                }

                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        finish("")
                        return
                    }
                    if (closed) return
                    closed = true
                    Live.micLevel = 0f
                    main.removeCallbacksAndMessages(TOKEN)
                    r.destroy()
                    if (current === r) current = null
                    if (cont.isActive) cont.resumeWithException(SpeechException(errorMessage(error) ?: "שגיאת זיהוי", error))
                }
            })

            cont.invokeOnCancellation { main.post { finish(null) } }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "he-IL")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                if (Build.VERSION.SDK_INT >= 33) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(WAKE_HINTS))
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, sessionMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, Listen.WAKE.completeMs)
            }
            r.startListening(intent)
        }

    /** סיום הקשבה מוקדם – מה שנאמר עד עכשיו יעובד */
    fun stopListening() {
        current?.stopListening()
    }

    companion object {
        val WAKE_HINTS = listOf("היי עוזי", "עוזי", "הי עוזי")
        private val TOKEN = Any()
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
