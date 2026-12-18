package com.nahag.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * קריאה בטוחה של רשימות ששמורות כ-JSON (תזכורות, משימות, רשימות, מקומות, זיכרון).
 * פריט פגום לא מוחק את כל הרשימה: מדלגים רק עליו. ואם משהו נכשל, הטקסט המקורי נשמר בצד (`<key>_bak`)
 * לפני שהשמירה הבאה דורסת – כך אפשר לשחזר.
 */
object SafeJson {
    /** פענוח טהור: הפריטים התקינים + האם היה פגום. נבדק ב-CommandsTest */
    fun <T> parse(raw: String?, item: (JSONObject) -> T?): Pair<List<T>, Boolean> {
        if (raw.isNullOrBlank()) return emptyList<T>() to false
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return emptyList<T>() to true
        }
        var bad = false
        val out = ArrayList<T>()
        for (i in 0 until arr.length()) {
            val v = try {
                arr.optJSONObject(i)?.let(item)
            } catch (e: Exception) {
                null
            }
            if (v == null) bad = true else out += v
        }
        return out to bad
    }

    fun <T> load(sp: SharedPreferences, key: String, item: (JSONObject) -> T?): List<T> {
        val raw = sp.getString(key, null)
        val (list, bad) = parse(raw, item)
        if (bad && raw != null && sp.getString("${key}_bak", null) != raw) {
            sp.edit().putString("${key}_bak", raw).commit()
            DiagLog.log("⚠️ נתונים", "$key: נמצא פריט פגום. המקור נשמר בגיבוי")
        }
        return list
    }

    /** מחרוזת חובה (לא ריקה) */
    fun JSONObject.need(k: String): String? = optString(k, "").takeIf { it.isNotBlank() }

    /** מספר חובה */
    fun JSONObject.needLong(k: String): Long? = if (has(k)) optLong(k, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE } else null
}
