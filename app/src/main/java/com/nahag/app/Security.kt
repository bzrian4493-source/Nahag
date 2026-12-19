package com.nahag.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * פעולות פנימיות שמגיעות ל-MainActivity (ווידג'ט, התראות, מצב נהיגה, סיכום בוקר). MainActivity מיוצא, אז כל אפליקציה
 * יכולה לשלוח לו intent – רק מה שנושא את הטוקן הסודי שלנו נחשב פנימי. הטוקן נוצר פעם אחת ונשמר רק אצלנו.
 */
object IntentToken {
    const val EXTRA = "com.nahag.app.TOKEN"

    private fun token(c: Context): String {
        val sp = c.getSharedPreferences("nahag", Context.MODE_PRIVATE)
        sp.getString("intent_token", null)?.let { return it }
        val b = ByteArray(24).also { SecureRandom().nextBytes(it) }
        val t = Base64.encodeToString(b, Base64.NO_WRAP or Base64.URL_SAFE)
        sp.edit().putString("intent_token", t).commit()
        return t
    }

    fun sign(c: Context, i: Intent): Intent = i.putExtra(EXTRA, token(c))

    fun valid(c: Context, i: Intent?): Boolean {
        val got = i?.getStringExtra(EXTRA) ?: return false
        return MessageDigest.isEqual(got.toByteArray(), token(c).toByteArray())
    }
}

/**
 * הצפנת מפתחות API בכספת של Android (AES-GCM, המפתח לא יוצא מהמכשיר). בלי ספרייה נוספת.
 * אם הכספת לא זמינה (בדיקות Robolectric, מכשירים בעייתיים) – נשאר טקסט רגיל, כמו קודם, ולא מאבדים את המפתח.
 */
object SecretBox {
    private const val PREFIX = "enc1:"
    private const val ALIAS = "uzi_prefs"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    fun isSealed(stored: String) = stored.startsWith(PREFIX)

    /** null = הכספת לא זמינה */
    fun seal(plain: String): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.doFinal(plain.toByteArray())
        PREFIX + Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP)
    } catch (e: Throwable) {
        null
    }

    /** null = לא הצלחנו לפתוח (נשאר מוצפן) */
    fun open(stored: String): String? {
        if (!isSealed(stored)) return stored
        return try {
            val parts = stored.removePrefix(PREFIX).split(":")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)))
        } catch (e: Throwable) {
            null
        }
    }
}

/** בדיקת קובץ עדכון לפני התקנה (Updater). לוגיקה טהורה נבדקת ב-LogicTest */
object ApkCheck {
    /** תעודת החתימה של עוזי מ-0.1.100 (אחרי החלפת המפתח הציבורי הישן). אותה טביעה בפניות סניף ובתקציב */
    const val CERT = "A2E128D817B076F611F47C6DEDB23BDE94DEDC23B2FDD80061B604A1D920F44D"
    /** המפתח הישן – רק לטלפונים לפני Android 9, שלא מכירים החלפת מפתח */
    const val OLD_CERT = "7E021A29FD3BE1D8CD06357ABC2A67DFAF00612EA7F13748148147BEEADF6F4A"
    const val ASSET = "Nahag.apk"
    const val MAX_BYTES = 80L * 1024 * 1024

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s ->
            val b = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(b)
                if (n < 0) break
                md.update(b, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** "sha256:abc…" של GitHub מול הקובץ */
    fun digestMatches(githubDigest: String, actualHex: String): Boolean {
        val want = githubDigest.removePrefix("sha256:").lowercase()
        return want.length == 64 && MessageDigest.isEqual(want.toByteArray(), actualHex.lowercase().toByteArray())
    }

    /** null = תקין, אחרת למה לא להתקין */
    @Suppress("DEPRECATION")
    fun problem(c: Context, apk: File): String? {
        if (apk.length() > MAX_BYTES) return "הקובץ גדול מהצפוי"
        val pm = c.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: return "הקובץ פגום"
        if (info.packageName != c.packageName) return "הקובץ שייך לאפליקציה אחרת"
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return "הקובץ לא חתום"
            if (s.hasMultipleSigners()) return "חתימה לא צפויה"
            s.apkContentsSigners
        } else info.signatures
        val got = sigs?.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02X".format(b) } }.orEmpty()
        val want = if (Build.VERSION.SDK_INT >= 28) CERT else OLD_CERT
        return if (got.size == 1 && got[0] == want) null else "החתימה לא של עוזי"
    }
}

/** הפעלת הקשבה שלא נושאת את הטוקן שלנו. לוגיקה טהורה (LogicTest) */
object ListenGate {
    fun allowed(unlocked: Boolean, driveMode: Boolean): Boolean = unlocked || driveMode
}
