package com.nahag.app

import android.content.Context

/** הגדרות שנשמרות במכשיר. allowBackup=false במניפסט, כדי שהמפתח לא יגובה לענן. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString(KEY_API, "") ?: ""
        set(v) = sp.edit().putString(KEY_API, v.trim()).apply()

    var model: String
        get() = sp.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString(KEY_MODEL, v).apply()

    var speechRate: Float
        get() = sp.getFloat(KEY_RATE, 1.0f)
        set(v) = sp.edit().putFloat(KEY_RATE, v).apply()

    companion object {
        private const val KEY_API = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_RATE = "speech_rate"

        const val DEFAULT_MODEL = "claude-sonnet-5-5"

        /** מזהה מודל ← שם בעברית למסך ההגדרות */
        val MODELS = listOf(
            "claude-haiku-5-5" to "Haiku – הכי מהיר וזול",
            "claude-sonnet-5-5" to "Sonnet – מאוזן (מומלץ)",
            "claude-opus-5-5" to "Opus – הכי חכם, איטי יותר",
        )
    }
}
