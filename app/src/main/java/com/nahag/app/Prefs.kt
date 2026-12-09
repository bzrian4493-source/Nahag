package com.nahag.app

import android.content.Context

/** הגדרות שנשמרות במכשיר. allowBackup=false במניפסט, כדי שהמפתחות לא יגובו לענן. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v).apply()

    /** "gemini" (חינם) או "claude" (בתשלום) */
    var provider: String
        get() = str(KEY_PROVIDER, GEMINI)
        set(v) = put(KEY_PROVIDER, v)

    var geminiKey: String
        get() = str(KEY_GEMINI_KEY, "")
        set(v) = put(KEY_GEMINI_KEY, v.trim())

    var geminiModel: String
        get() = str(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)
        set(v) = put(KEY_GEMINI_MODEL, v.trim())

    var claudeKey: String
        get() = str(KEY_CLAUDE_KEY, "")
        set(v) = put(KEY_CLAUDE_KEY, v.trim())

    var claudeModel: String
        get() = str(KEY_CLAUDE_MODEL, DEFAULT_CLAUDE_MODEL)
        set(v) = put(KEY_CLAUDE_MODEL, v)

    /** בינה מלאכותית לשאלות חופשיות. כבוי = רק פקודות מובנות (בלי אינטרנט) */
    var aiEnabled: Boolean
        get() = sp.getBoolean(KEY_AI, true)
        set(v) = sp.edit().putBoolean(KEY_AI, v).apply()

    var speechRate: Float
        get() = sp.getFloat(KEY_RATE, 1.0f)
        set(v) = sp.edit().putFloat(KEY_RATE, v).apply()

    /** המפתח של הספק הנבחר */
    val activeKey: String get() = if (provider == CLAUDE) claudeKey else geminiKey

    companion object {
        const val GEMINI = "gemini"
        const val CLAUDE = "claude"

        private const val KEY_PROVIDER = "provider"
        private const val KEY_GEMINI_KEY = "gemini_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_CLAUDE_KEY = "api_key"
        private const val KEY_CLAUDE_MODEL = "model"
        private const val KEY_RATE = "speech_rate"
        private const val KEY_AI = "ai_enabled"

        const val DEFAULT_GEMINI_MODEL = "gemini-flash-latest"
        const val DEFAULT_CLAUDE_MODEL = "claude-sonnet-5-5"

        val GEMINI_MODELS = listOf(
            "gemini-flash-latest" to "Flash – חכם ומהיר (מומלץ)",
            "gemini-flash-lite-latest" to "Flash-Lite – יותר בקשות חינם ביום",
        )

        val CLAUDE_MODELS = listOf(
            "claude-haiku-5-5" to "Haiku – הכי מהיר וזול",
            "claude-sonnet-5-5" to "Sonnet – מאוזן",
            "claude-opus-5-5" to "Opus – הכי חכם, יקר",
        )
    }
}
