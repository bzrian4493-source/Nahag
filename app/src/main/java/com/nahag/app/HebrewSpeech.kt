package com.nahag.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * עברית בזיהוי הדיבור: בחירת שירות הזיהוי של Google (ולא של Samsung/יצרן, שלרוב אין בו עברית),
 * והורדת חבילת העברית לזיהוי על המכשיר (Android 13+).
 */
object HebrewSpeech {
    const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
    private const val PREFS = "nahag"
    private const val KEY_AUTO_DOWNLOAD = "hebrew_download_requested"

    /** שירות הזיהוי של Google אם מותקן, אחרת null (= ברירת המחדל של המערכת). */
    fun googleService(ctx: Context): ComponentName? = try {
        ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo }
            .firstOrNull { it.packageName == GOOGLE_APP }
            ?.let { ComponentName(it.packageName, it.name) }
    } catch (e: RuntimeException) {
        null
    }

    fun hasGoogle(ctx: Context): Boolean = googleService(ctx) != null

    /**
     * מבקש מהמערכת להוריד עברית לזיהוי על המכשיר. Android 13+ בלבד.
     * מחזיר true אם הבקשה נשלחה. חייב לרוץ על ה-Main thread.
     */
    fun requestDownload(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return try {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) return false
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
            }
            r.triggerModelDownload(intent)
            Handler(Looper.getMainLooper()).postDelayed({ r.destroy() }, 10_000)
            true
        } catch (e: RuntimeException) {
            false
        }
    }

    /** פעם אחת בלבד (בפתיחה הראשונה אחרי העדכון) – מוריד עברית לבד. */
    fun autoDownloadOnce(ctx: Context) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (sp.getBoolean(KEY_AUTO_DOWNLOAD, false)) return
        sp.edit().putBoolean(KEY_AUTO_DOWNLOAD, true).apply()
        requestDownload(ctx)
    }

    /** פותח את הגדרות הקול של Google (שם: זיהוי דיבור אופליין ← עברית). */
    fun openVoiceSettings(ctx: Context) {
        val tries = listOf(
            Intent().setComponent(
                ComponentName(GOOGLE_APP, "com.google.android.apps.gsa.settingsui.VoiceSearchPreferences")
            ),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$GOOGLE_APP")),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
            } catch (e: SecurityException) {
            }
        }
    }

    /** פותח את Play כדי להתקין / לעדכן את אפליקציית Google. */
    fun openGoogleInStore(ctx: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GOOGLE_APP"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GOOGLE_APP"))
        try {
            ctx.startActivity(market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            try {
                ctx.startActivity(web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: ActivityNotFoundException) {
            }
        }
    }
}
