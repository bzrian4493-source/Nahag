package com.nahag.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Long, val versionName: String, val apkUrl: String, val notes: String,
    /** "sha256:…" מ-GitHub, size בבתים */
    val digest: String = "", val size: Long = -1,
)

/**
 * עדכון מתוך האפליקציה: בודק את ה-Release האחרון ב-GitHub (תג build-N, N = versionCode),
 * מוריד את Nahag.apk ופותח את מסך ההתקנה של אנדרואיד.
 */
class Updater(private val context: Context) {

    val currentCode: Long
        get() = PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0)
        )

    val currentName: String
        get() = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

    /** null = אין גרסה חדשה יותר */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            val code = conn.responseCode
            if (code == 404) return@withContext null // עדיין אין Release
            if (code !in 200..299) throw Exception("GitHub החזיר שגיאה $code")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val remote = json.optString("tag_name").removePrefix("build-").toLongOrNull()
                ?: return@withContext null
            if (remote <= currentCode) return@withContext null
            val assets = json.optJSONArray("assets")
            // רק הקובץ בשם המדויק, מהריפו שלנו, עם טביעת SHA-256 של GitHub ובגודל סביר
            var asset: JSONObject? = null
            for (i in 0 until (assets?.length() ?: 0)) {
                val a = assets!!.getJSONObject(i)
                if (a.optString("name") == ApkCheck.ASSET) asset = a
            }
            asset ?: return@withContext null
            val url = asset.optString("browser_download_url")
            if (!url.startsWith("https://github.com/$REPO/releases/download/")) return@withContext null
            val size = asset.optLong("size", -1)
            if (size > ApkCheck.MAX_BYTES) return@withContext null
            UpdateInfo(remote, "0.1.$remote", url, json.optString("body"), asset.optString("digest"), size)
        } finally {
            conn.disconnect()
        }
    }

    /** מוריד לקובץ זמני. onProgress מקבל 0..100 (או -1 אם הגודל לא ידוע). */
    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "Nahag.apk")
        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) throw Exception("ההורדה נכשלה (${conn.responseCode})")
            val total = conn.contentLengthLong
            if (total > ApkCheck.MAX_BYTES) throw Exception("הקובץ גדול מהצפוי")
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -2
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done > ApkCheck.MAX_BYTES) throw Exception("הקובץ גדול מהצפוי")
                        val pct = if (total > 0) (done * 100 / total).toInt() else -1
                        if (pct != lastPct) {
                            lastPct = pct
                            withContext(Dispatchers.Main) { onProgress(pct) }
                        }
                    }
                }
            }
            // לפני התקנה: אותו קובץ ש-GitHub מפרסם, החבילה שלנו, והחתימה שלנו
            val bad = when {
                info.digest.isBlank() -> "אין טביעת אצבע לקובץ"
                !ApkCheck.digestMatches(info.digest, ApkCheck.sha256(out)) -> "הקובץ שירד לא תואם למקור"
                else -> ApkCheck.problem(context, out)
            }
            if (bad != null) {
                out.delete()
                DiagLog.log("🛡️ עדכון", "נדחה: $bad")
                throw Exception("העדכון נדחה: $bad")
            }
            out
        } catch (e: Exception) {
            out.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** צריך פעם אחת לאשר "התקנה ממקור לא ידוע" לעוזי */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    companion object {
        const val REPO = "bzrian4493-source/Nahag"
        private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    }
}
