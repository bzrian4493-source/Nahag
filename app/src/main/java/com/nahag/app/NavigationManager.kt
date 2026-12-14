package com.nahag.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateOf

/** אפליקציות הניווט שעוזי יודע לפתוח */
enum class NavigationProvider(val key: String, val label: String, val pkg: String, val shortLabel: String) {
    WAZE("waze", "Waze", "com.waze", "Waze"),
    GOOGLE_MAPS("google_maps", "גוגל מפות", "com.google.android.apps.maps", "מפות");

    companion object {
        /** ברירת מחדל = Waze (כמו שהיה לפני) */
        val DEFAULT = WAZE

        fun fromKey(key: String?): NavigationProvider? = values().firstOrNull { it.key == key }
    }
}

/**
 * רכיב מרכזי לניווט: בחירת אפליקציה, שמירת הבחירה האחרונה ופתיחת ניווט ליעד.
 * לא מבקש אישור בעצמו – האישור הקולי נעשה ב-NavigateTool (needsConfirmation) לפני הקריאה ל-open.
 */
object NavigationManager {

    /** מה קרה בניסיון לפתוח ניווט */
    enum class Outcome { APP, WEB, FAILED, EMPTY }

    fun lastProvider(context: Context): NavigationProvider = Prefs(context).navProvider

    /** הבחירה האחרונה כמצב Compose – כפתור הניווט בדשבורד מתעדכן מיד כשמחליפים בקול. null = עוד לא נקרא מההגדרות */
    val selected = mutableStateOf<NavigationProvider?>(null)

    fun saveProvider(context: Context, provider: NavigationProvider) {
        Prefs(context).navProvider = provider
        selected.value = provider
    }

    /** קישור לאפליקציה עצמה (Deep Link רשמי) */
    fun appIntent(provider: NavigationProvider, destination: String): Intent {
        val q = Uri.encode(destination)
        val uri = when (provider) {
            NavigationProvider.WAZE -> "waze://?q=$q&navigate=yes"
            NavigationProvider.GOOGLE_MAPS -> "google.navigation:q=$q&mode=d"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .setPackage(provider.pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** קישור HTTPS – כשהאפליקציה לא מותקנת (נפתח בדפדפן / באפליקציה אחרת) */
    fun webIntent(provider: NavigationProvider, destination: String): Intent {
        val q = Uri.encode(destination)
        val uri = when (provider) {
            NavigationProvider.WAZE -> "https://waze.com/ul?q=$q&navigate=yes"
            NavigationProvider.GOOGLE_MAPS ->
                "https://www.google.com/maps/dir/?api=1&destination=$q&travelmode=driving&dir_action=navigate"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * פותח ניווט ליעד. לא קורס אף פעם: אין אפליקציה → קישור HTTPS; גם זה נכשל → FAILED.
     * בלי בדיקת "מותקן?" מראש (ב-Android 11+ זה דורש <queries>) – פשוט מנסים ותופסים את השגיאה.
     * [start] – להחלפה בבדיקות.
     */
    fun open(
        context: Context,
        destination: String,
        provider: NavigationProvider = lastProvider(context),
        start: (Intent) -> Unit = { context.startActivity(it) },
    ): Outcome {
        val dest = destination.trim()
        if (dest.isEmpty()) return Outcome.EMPTY
        return try {
            start(appIntent(provider, dest)); Outcome.APP
        } catch (e: ActivityNotFoundException) {
            tryWeb(provider, dest, start)
        } catch (e: SecurityException) {
            tryWeb(provider, dest, start)
        }
    }

    private fun tryWeb(provider: NavigationProvider, dest: String, start: (Intent) -> Unit): Outcome = try {
        start(webIntent(provider, dest)); Outcome.WEB
    } catch (e: Exception) {
        Outcome.FAILED
    }

    /** "בוויז" / "עם גוגל מפות" בתוך משפט → הספק + המשפט בלעדיו. בלי ציון אפליקציה → (null, הטקסט כמו שהוא). */
    fun extractProvider(text: String): Pair<NavigationProvider?, String> {
        for ((provider, names) in SPOKEN) {
            for (name in names) for (prep in PREPS) {
                val phrase = "$prep$name"
                val m = Regex("(^|\\s)" + Regex.escape(phrase) + "(?=\\s|$)").find(text) ?: continue
                val rest = (text.substring(0, m.range.first) + " " + text.substring(m.range.last + 1))
                    .replace(Regex("\\s+"), " ").trim()
                return provider to rest
            }
        }
        return null to text
    }

    /** "תשתמש בגוגל מפות" / "עבור לוויז" / "ניווט עם וויז מעכשיו" → בחירת ספק בלי לפתוח ניווט */
    fun choiceCommand(t: String): NavigationProvider? {
        val starts = listOf(
            "תשתמש ב", "תשתמשי ב", "תעבור ל", "תעברי ל", "עבור ל", "תחליף ל", "תחליפי ל",
            "ניווט עם ", "ניווט ב", "ספק ניווט ", "אפליקציית ניווט ",
        )
        val s = starts.firstOrNull { t.startsWith(it) } ?: return null
        val rest = t.removePrefix(s).removeSuffix(" מעכשיו").removeSuffix(" לניווט").removeSuffix(" לניווטים").trim()
        return SPOKEN.firstOrNull { (_, names) -> rest in names }?.first
    }

    private val PREPS = listOf("ב", "עם ", "דרך ", "ב ")

    /** איך הזיהוי הקולי כותב את השמות (אחרי lowercase) */
    private val SPOKEN: List<Pair<NavigationProvider, List<String>>> = listOf(
        NavigationProvider.GOOGLE_MAPS to listOf(
            "גוגל מפות", "מפות גוגל", "גוגל מאפס", "גוגל מפס", "גוגל מאפ", "google maps", "maps", "גוגל",
        ),
        NavigationProvider.WAZE to listOf("ווייז", "וויז", "וייז", "ויז", "waze"),
    )
}
