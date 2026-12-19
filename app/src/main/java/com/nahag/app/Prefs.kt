package com.nahag.app

import android.content.Context

/** הגדרות שנשמרות במכשיר. allowBackup=false במניפסט, כדי שהמפתחות לא יגובו לענן. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nahag", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v).apply()

    /** גשר Muse: כתובת השרת, והטוקן מוצפן (לא ביומן) */
    var museUrl: String
        get() = str("muse_url", Muse.DEFAULT_URL).ifBlank { Muse.DEFAULT_URL }
        set(v) = put("muse_url", v.trim())

    var museToken: String
        get() = secret("muse_token")
        set(v) = putSecret("muse_token", v.trim())

    /** מפתחות API מוצפנים בכספת של Android (SecretBox). מפתח ישן בטקסט רגיל מוצפן בקריאה הראשונה */
    private fun secret(key: String): String {
        val raw = str(key, "")
        if (raw.isEmpty()) return ""
        val plain = SecretBox.open(raw) ?: return ""
        if (!SecretBox.isSealed(raw)) SecretBox.seal(plain)?.let { put(key, it) }
        return plain
    }

    private fun putSecret(key: String, v: String) = put(key, if (v.isEmpty()) "" else SecretBox.seal(v) ?: v)

    /** "gemini" (חינם) או "claude" (בתשלום) */
    var provider: String
        get() = str(KEY_PROVIDER, GEMINI)
        set(v) = put(KEY_PROVIDER, v)

    var geminiKey: String
        get() = secret(KEY_GEMINI_KEY)
        set(v) = putSecret(KEY_GEMINI_KEY, v.trim())

    var geminiModel: String
        get() = str(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)
        set(v) = put(KEY_GEMINI_MODEL, v.trim())

    var claudeKey: String
        get() = secret(KEY_CLAUDE_KEY)
        set(v) = putSecret(KEY_CLAUDE_KEY, v.trim())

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

    /** כתובות הבלוטוס של הרכב/ים: התחברות = מצב נהיגה, ניתוק = כיבוי */
    var carDevices: Set<String>
        get() = sp.getStringSet(KEY_CARS, emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet(KEY_CARS, v.toSet()).apply()

    /** מילת הפעלה "היי עוזי" במצב נהיגה */
    var wakeWord: Boolean
        get() = sp.getBoolean(KEY_WAKE, true)
        set(v) = sp.edit().putBoolean(KEY_WAKE, v).apply()

    /** שיחה רציפה: כמה שניות להקשיב שוב אחרי תשובה (0 = כבוי). ברירת מחדל 7, כמו עוזר קולי רגיל */
    var followUpSeconds: Int
        get() = sp.getInt(KEY_FOLLOW, sp.getInt(KEY_FOLLOW_OLD, 0).takeIf { it > 0 } ?: 7)
        set(v) = sp.edit().putInt(KEY_FOLLOW, v).apply()

    /** שיחה רציפה גם בנהיגה – ברירת מחדל כבוי (רדיו ונוסעים נשמעים כמו שאלה), אלא אם כבר הופעלה בגרסה קודמת */
    var followUpDrive: Boolean
        get() = sp.getBoolean("follow_up_drive", sp.getInt(KEY_FOLLOW_OLD, 0) > 0)
        set(v) = sp.edit().putBoolean("follow_up_drive", v).apply()

    /** אפשר לקטוע את עוזי בקול באמצע תשובה (BargeIn) */
    var bargeIn: Boolean
        get() = sp.getBoolean("barge_in", true)
        set(v) = sp.edit().putBoolean("barge_in", v).apply()

    /** מענה אוטומטי למועדפים בנהיגה (AutoReply) – כבוי עד שהמשתמש מדליק */
    var autoReply: Boolean
        get() = sp.getBoolean("auto_reply_on", false)
        set(v) = sp.edit().putBoolean("auto_reply_on", v).apply()

    var autoReplyText: String
        get() = str("auto_reply_text", "").ifBlank { AutoReply.DEFAULT_TEXT }
        set(v) = put("auto_reply_text", v.trim())

    /** צליל עדין בזמן שעוזי חושב (ThinkSound) */
    var thinkSound: Boolean
        get() = sp.getBoolean("think_sound", true)
        set(v) = sp.edit().putBoolean("think_sound", v).apply()

    /** בנהיגה לא להקריא קודי אימות (SpokenMessage) */
    var hideCodes: Boolean
        get() = sp.getBoolean("hide_codes", true)
        set(v) = sp.edit().putBoolean("hide_codes", v).apply()

    /** "שקט לרבע שעה": בלי הקראת הודעות עד הזמן הזה (Mute), 0 = לא פעיל */
    var muteUntil: Long
        get() = sp.getLong("mute_until", 0L)
        set(v) = sp.edit().putLong("mute_until", v).apply()

    /** חלון עוזי צף מעל אפליקציה אחרת בזמן שיחה (AssistOverlay) */
    var assistOverlay: Boolean
        get() = sp.getBoolean("assist_overlay", true)
        set(v) = sp.edit().putBoolean("assist_overlay", v).apply()

    /** כפתור Play/Pause בהגה מפעיל את עוזי (במצב נהיגה, כשלא מתנגנת מוזיקה) */
    var mediaButton: Boolean
        get() = sp.getBoolean(KEY_MEDIA, true)
        set(v) = sp.edit().putBoolean(KEY_MEDIA, v).apply()

    /** שמירת מיקום בזמן נסיעה ל"איפה חניתי?" (ברירת מחדל כבוי – חוסך סוללה) */
    var trackParking: Boolean
        get() = sp.getBoolean("track_parking", false)
        set(v) = sp.edit().putBoolean("track_parking", v).apply()

    /** לא להקשיב ל"היי עוזי" כשמתנגן שמע (מוזיקה/פודקאסט) – רק כפתור/מיקרופון */
    var wakePauseAudio: Boolean
        get() = sp.getBoolean("wake_pause_audio", false)
        set(v) = sp.edit().putBoolean("wake_pause_audio", v).apply()

    /** "היי עוזי" גם במצב בית – כשעוזי פתוח על המסך */
    var wakeDaily: Boolean
        get() = sp.getBoolean("wake_daily", true)
        set(v) = sp.edit().putBoolean("wake_daily", v).apply()

    /** "זיהוי הקול שלי" (VoiceWake) – כבוי עד שהמשתמש מקליט ומדליק */
    var voiceWake: Boolean
        get() = sp.getBoolean("voice_wake", false)
        set(v) = sp.edit().putBoolean("voice_wake", v).apply()

    /** איך מאמתים "עוזי" על אותו שמע: "google" / "device" / "" = לא נתמך בטלפון (נקבע בסוף ההקלטה) */
    var voiceWakeVerify: String
        get() = str("voice_wake_verify", "")
        set(v) = sp.edit().putString("voice_wake_verify", v).apply()

    /** 0 נמוכה / 1 רגילה / 2 גבוהה */
    var voiceWakeSensitivity: Int
        get() = sp.getInt("voice_wake_sens", 1)
        set(v) = sp.edit().putInt("voice_wake_sens", v).apply()

    /** מדיניות האזנה (WakePolicy): 0 רק כשהטלפון פתוח / 1 מאוזן / 2 תמיד. ברירת מחדל מאוזן; `voice_wake_screen_off` = ההגדרה של 0.1.94 */
    var voiceWakeMode: Int
        get() = sp.getInt("voice_wake_mode", if (sp.getBoolean("voice_wake_screen_off", false)) 2 else 1)
        set(v) = sp.edit().putInt("voice_wake_mode", v).apply()

    /** כשהטלפון נעול והעירו את עוזי בקול/בכפתור העוזר – לענות על הכול (LockGuard). כבוי = רק דברים לא פרטיים */
    var lockedFull: Boolean
        get() = sp.getBoolean("locked_full", false)
        set(v) = sp.edit().putBoolean("locked_full", v).apply()

    /** "זיהוי הקול שלי" גם בנהיגה, במקום הלולאה של זיהוי הדיבור. כבוי = רק כגיבוי כשהיא נכשלת */
    var voiceWakeDrive: Boolean
        get() = sp.getBoolean("voice_wake_drive", false)
        set(v) = sp.edit().putBoolean("voice_wake_drive", v).apply()

    /** "היי עוזי" רק כשהטלפון בטעינה (חוסך סוללה) */
    var wakeOnlyCharging: Boolean
        get() = sp.getBoolean("wake_charging", false)
        set(v) = sp.edit().putBoolean("wake_charging", v).apply()

    /** איזה וואטסאפ לשליחה ושיחות: "w4b" עסקי / "wa" רגיל / "" אוטומטי (עסקי אם מותקן) */
    var waApp: String
        get() = str("wa_app", "")
        set(v) = put("wa_app", v)

    /** בלי צליל "ביפ" בזמן ההמתנה ל"היי עוזי" */
    var quietWake: Boolean
        get() = sp.getBoolean("quiet_wake", true)
        set(v) = sp.edit().putBoolean("quiet_wake", v).apply()

    /** כל המסך הוא כפתור אחד */
    var giantButton: Boolean
        get() = sp.getBoolean(KEY_GIANT, false)
        set(v) = sp.edit().putBoolean(KEY_GIANT, v).apply()

    /** אפליקציית המוזיקה (שם חבילה), "" = לא נבחרה */
    /** כתובת הבית – לכפתור "הביתה" בכרטיס הניווט */
    var homeAddress: String
        get() = str("home_address", "")
        set(v) = put("home_address", v.trim())

    /** כתובת העבודה – לכפתור "לעבודה" */
    var workAddress: String
        get() = str("work_address", "")
        set(v) = put("work_address", v.trim())

    /** אפליקציית הניווט האחרונה שנבחרה (waze / google_maps). לא נבחרה = Waze */
    var navProvider: NavigationProvider
        get() = NavigationProvider.fromKey(sp.getString(KEY_NAV_PROVIDER, null)) ?: NavigationProvider.DEFAULT
        set(v) = put(KEY_NAV_PROVIDER, v.key)

    /** חלונית ניווט צפה מעל Waze / מפות במצב נהיגה (NavOverlay) */
    var navOverlay: Boolean
        get() = sp.getBoolean("nav_overlay", true)
        set(v) = sp.edit().putBoolean("nav_overlay", v).apply()

    var musicApp: String
        get() = str(KEY_MUSIC_APP, "")
        set(v) = put(KEY_MUSIC_APP, v)

    /** להפעיל מוזיקה לבד כשמתחברים לרכב */
    fun getBool(key: String) = sp.getBoolean(key, false)
    fun setBool(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    /** סיכום בוקר בקול כשמתחברים לרכב בבוקר (פעם ביום, 5:00–11:00) */
    var morningOnCar: Boolean
        get() = sp.getBoolean("morning_on_car", true)
        set(v) = sp.edit().putBoolean("morning_on_car", v).apply()

    /** התראת סיכום בוקר יומית "HH:mm", "" = כבוי */
    var morningTime: String
        get() = str("morning_time", "")
        set(v) = put("morning_time", v)

    /** פניות סניף: להקריא בנהיגה פנייה חדשה (תלונה / תקלה / לקוח חשוב) */
    var branchAnnounce: Boolean
        get() = sp.getBoolean("branch_announce", true)
        set(v) = sp.edit().putBoolean("branch_announce", v).apply()

    /** פניות סניף: להקריא כל פנייה חדשה, לא רק דחופות */
    var branchAnnounceAll: Boolean
        get() = sp.getBoolean("branch_announce_all", false)
        set(v) = sp.edit().putBoolean("branch_announce_all", v).apply()

    /** אפליקציות ההודעות שעוזי מציג ומקריא (שמות חבילה) */
    var chatApps: Set<String>
        get() = sp.getStringSet("chat_apps", null)?.toSet() ?: Messages.DEFAULT_APPS
        set(v) = sp.edit().putStringSet("chat_apps", v.toSet()).apply()

    /** להקריא הודעה חדשה בקול במצב נהיגה */
    var msgAnnounce: Boolean
        get() = sp.getBoolean("msg_announce", true)
        set(v) = sp.edit().putBoolean("msg_announce", v).apply()

    /** מצב פרטיות: בהקראה אוטומטית ובסיכום – רק שם השולח, בלי התוכן */
    var msgPrivacy: Boolean
        get() = sp.getBoolean("msg_privacy", true)
        set(v) = sp.edit().putBoolean("msg_privacy", v).apply()

    /** רק הודעות מאנשים פרטיים – בלי קבוצות (ברירת מחדל: כן) */
    var hideGroups: Boolean
        get() = sp.getBoolean("hide_groups", true)
        set(v) = sp.edit().putBoolean("hide_groups", v).apply()

    /** בנהיגה להקריא רק הודעות ממועדפים */
    var favOnlyAnnounce: Boolean
        get() = sp.getBoolean("fav_only", false)
        set(v) = sp.edit().putBoolean("fav_only", v).apply()

    /** מועדפים עוקפים שעות שקטות */
    var favBreakQuiet: Boolean
        get() = sp.getBoolean("fav_quiet", true)
        set(v) = sp.edit().putBoolean("fav_quiet", v).apply()

    /** שעות שקטות: בלי הקראה וחלון הודעה (הודעות ופניות) */
    var quietEnabled: Boolean
        get() = sp.getBoolean("quiet_on", false)
        set(v) = sp.edit().putBoolean("quiet_on", v).apply()

    var quietFrom: String
        get() = str("quiet_from", "22:00")
        set(v) = put("quiet_from", v)

    var quietTo: String
        get() = str("quiet_to", "07:00")
        set(v) = put("quiet_to", v)

    var musicAutoplay: Boolean
        get() = sp.getBoolean(KEY_MUSIC_AUTO, false)
        set(v) = sp.edit().putBoolean(KEY_MUSIC_AUTO, v).apply()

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
        private const val KEY_CARS = "car_devices"
        private const val KEY_WAKE = "wake_word"
        private const val KEY_FOLLOW = "follow_up_v3" // v3: ברירת מחדל דלוק (המשתמש ביקש שיחה כמו Gemini)
        private const val KEY_FOLLOW_OLD = "follow_up_v2"
        private const val KEY_MEDIA = "media_button"
        private const val KEY_GIANT = "giant_button"
        private const val KEY_MUSIC_APP = "music_app"
        private const val KEY_MUSIC_AUTO = "music_autoplay"
        private const val KEY_NAV_PROVIDER = "nav_provider"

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
