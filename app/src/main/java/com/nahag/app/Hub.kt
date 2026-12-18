package com.nahag.app

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap

/** הודעת וואטסאפ אחרונה מצ'אט אחד */
data class ChatMsg(
    val key: String,
    val sender: String,
    val text: String,
    val count: Int,
    val time: Long,
    val reply: Notification.Action?,
    val pkg: String = "com.whatsapp",
    /** קבוצה (לא שיחה פרטית) */
    val group: Boolean = false,
    /** ההודעה האחרונה בהתראה היא שלי (אחרי "השב" וואטסאפ מפרסם את ההתראה שוב) */
    val mine: Boolean = false,
    /** זמן ההודעה עצמה (MessagingStyle), 0 אם אין */
    val msgTime: Long = 0L,
)

/** מה שאפליקציית הניווט מציגה בהתראה שלה (Google Maps: חץ + מרחק + זמן הגעה) */
data class NavInfo(
    val pkg: String,
    val title: String,
    val text: String,
    val sub: String,
    val arrow: Bitmap?,
)

/** השיר שמתנגן עכשיו (מכל נגן) */
data class TrackInfo(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val positionMs: Long,
    val updatedAt: Long,
    val speed: Float,
    val playing: Boolean,
    val pkg: String,
    val art: Bitmap?,
) {
    /** מיקום נוכחי משוער */
    fun positionNow(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - updatedAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p
    }
}

/** מצב חי לדשבורד – מתעדכן מ-NahagNotificationListener */
object Live {
    var connected by mutableStateOf(false)
    var messages by mutableStateOf<List<ChatMsg>>(emptyList())
    var unread by mutableStateOf(0)

    /** הודעה חדשה שהגיעה עכשיו – פותחת חלון "השמע / התעלם" */
    var incoming by mutableStateOf<ChatMsg?>(null)
    var nav by mutableStateOf<NavInfo?>(null)
    var track by mutableStateOf<TrackInfo?>(null)

    /** שיחה שמצלצלת עכשיו (מענה בקול) */
    var ringing by mutableStateOf<RingingCall?>(null)

    /** עוצמת הקול במיקרופון 0..1 (לכדור ה-HUD) */
    var micLevel by mutableStateOf(0f)
}

object Hub {
    /** מפתח לזיהוי הודעה שכבר טופלה. לוגיקה טהורה (LogicTest) */
    fun dedupeKey(m: ChatMsg): String = m.key + "|" + (if (m.msgTime > 0) m.msgTime.toString() else m.sender + "|" + m.text)

    val CHAT_APPS = setOf("com.whatsapp", "com.whatsapp.w4b")
    val NAV_APPS = setOf("com.google.android.apps.maps", "com.waze")

    private val IDLE_NAV = listOf(
        "פועלת ברקע", "פועל ברקע", "ללחוץ לפתיחה", "לחץ לפתיחה", "הקש לפתיחה",
        "running in the background", "running in background", "tap to open",
    )

    /** התראה קבועה של Waze/מפות בלי הנחיה ("Waze פועלת ברקע. יש ללחוץ לפתיחה") – לא ניווט */
    fun isIdleNav(title: String, text: String): Boolean {
        val all = "$title $text".lowercase()
        return IDLE_NAV.any { all.contains(it) }
    }

    /** האפליקציות שנבחרו בהגדרות (ברירת מחדל: וואטסאפ) */
    fun chatApps(ctx: Context): Set<String> = Prefs(ctx).chatApps

    fun hasAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openAccessSettings(ctx: Context) {
        val tries = listOf(
            Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS").putExtra(
                "android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME",
                ComponentName(ctx, NahagNotificationListener::class.java).flattenToString(),
            ),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
            }
        }
    }

    /** פרטי האפליקציה – משם: ⋮ ← "אפשר הגדרות מוגבלות" (Android 13+, אפליקציה שהותקנה מקובץ) */
    fun openAppInfo(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
        }
    }

    /** שליטה בנגן שמתנגן עכשיו. false = אין נגן פעיל (אז משתמשים ב-Music) */
    fun media(action: Music.Action): Boolean = NahagNotificationListener.instance?.control(action) ?: false

    /** תשובה להודעה דרך כפתור "השב" של ההתראה. נקרא רק אחרי אישור קולי, או מ-AutoReply (בתנאים שם). */
    fun sendReply(ctx: Context, msg: ChatMsg, text: String): Boolean {
        val action = msg.reply ?: return false
        val inputs = action.remoteInputs ?: return false
        if (inputs.isEmpty()) return false
        val intent = Intent()
        val results = Bundle()
        for (ri in inputs) results.putCharSequence(ri.resultKey, text)
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            action.actionIntent.send(ctx, 0, intent)
            AutoReply.mark(ctx, msg.sender)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }

    /** פותח את הצ'אט בוואטסאפ (דרך ההתראה) */
    fun openChat(ctx: Context, msg: ChatMsg) {
        val sbn = NahagNotificationListener.instance?.find(msg.key)
        try {
            sbn?.notification?.contentIntent?.send()
                ?: ctx.packageManager.getLaunchIntentForPackage(msg.pkg)
                    ?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } catch (e: Exception) {
        }
    }
}

/**
 * גישה להתראות (המשתמש מאשר פעם אחת): הודעות וואטסאפ, הנחיות ניווט מ-Google Maps / Waze,
 * והשיר שמתנגן בכל נגן (MediaSessionManager דורש את ההרשאה הזו).
 */
class NahagNotificationListener : NotificationListenerService() {

    private var sessions: MediaSessionManager? = null
    private var controller: MediaController? = null
    private val seenIncoming = ArrayDeque<String>()

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = updateTrack()
        override fun onMetadataChanged(metadata: MediaMetadata?) = updateTrack()
        override fun onSessionDestroyed() {
            pickController(currentSessions())
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        pickController(list)
    }

    override fun onListenerConnected() {
        instance = this
        Live.connected = true
        rescan()
        sessions = getSystemService(MediaSessionManager::class.java)
        try {
            sessions?.addOnActiveSessionsChangedListener(sessionsListener, component())
        } catch (e: SecurityException) {
        }
        pickController(currentSessions())
    }

    override fun onListenerDisconnected() {
        try {
            sessions?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: Exception) {
        }
        controller?.unregisterCallback(controllerCallback)
        controller = null
        if (instance === this) instance = null
        Live.connected = false
        // בלי גישה להתראות המידע הזה כבר לא מתעדכן – לא להציג/להקריא מצב ישן
        Live.ringing = null
        Live.incoming = null
        Live.nav = null
        seenIncoming.clear()
        Live.messages = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // שיחה נכנסת (טלפון / וואטסאפ) → מענה בקול
        CallAnswer.detect(sbn)?.let { c ->
            if (Live.ringing?.key != c.key) {
                Live.ringing = c
                DiagLog.log("📞", "שיחה נכנסת: ${c.caller.ifBlank { "לא מזוהה" }} (${c.pkg})")
                Assistant.get(this).onIncomingCall(c)
            }
            return
        }
        rescan()
        if (sbn.packageName in Hub.chatApps(this)) {
            val m = parseChat(sbn) ?: return
            if (m.group && Prefs(this).hideGroups && !Favorites.isFavorite(this, m.sender)) return
            // הודעה שאני שלחתי (תשובה מהטלפון / מענה אוטומטי) – לא "הודעה נכנסת"
            if (m.mine) return
            // אותה הודעה = אותה התראה + אותו זמן הודעה. "כן" פעמיים מאותו אדם = שתי הודעות
            val sig = Hub.dedupeKey(m)
            if (sig !in seenIncoming && System.currentTimeMillis() - m.time < 20_000) {
                seenIncoming.addLast(sig)
                while (seenIncoming.size > 50) seenIncoming.removeFirst()
                if (Messages.onIncoming(this, m)) Live.incoming = m
            }
        } else if (sbn.packageName in Hub.NAV_APPS || sbn.notification.category == Notification.CATEGORY_TRANSPORT) {
            // נגן חדש התחיל – בודקים שוב את הסשנים
            pickController(currentSessions())
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (Live.ringing?.key == sbn.key) Live.ringing = null
        rescan()
        val inc = Live.incoming
        if (inc != null && inc.key == sbn.key) Live.incoming = null
    }

    fun find(key: String): StatusBarNotification? = all().firstOrNull { it.key == key }

    private fun all(): List<StatusBarNotification> = try {
        activeNotifications?.toList().orEmpty()
    } catch (e: Exception) {
        emptyList()
    }

    private fun rescan() {
        val all = all()
        val apps = Hub.chatApps(this)
        val hideGroups = Prefs(this).hideGroups
        val chats = all.filter { it.packageName in apps }.mapNotNull(::parseChat)
            .filter { !hideGroups || !it.group || Favorites.isFavorite(this, it.sender) }
            .sortedByDescending { it.time }
        val changed = Live.unread != chats.sumOf { it.count }
        Live.messages = chats
        Live.unread = chats.sumOf { it.count }
        if (changed) MicWidget.refresh(this)
        Live.nav = all.filter { it.packageName in Hub.NAV_APPS && isNavigation(it) }
            .maxByOrNull { it.postTime }
            ?.let(::parseNav)
    }

    private fun parseChat(sbn: StatusBarNotification): ChatMsg? {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return null
        val ex = n.extras
        var sender = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        var count = 1
        var mine = false
        var msgTime = 0L
        val style = try {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        } catch (e: Exception) {
            null
        }
        val msgs = style?.messages.orEmpty()
        var group = style?.isGroupConversation == true ||
            ex.getBoolean("android.isGroupConversation", false) ||
            !ex.getCharSequence("android.conversationTitle").isNullOrBlank() ||
            (msgs.isEmpty() && (sender.contains(" @ ") || Regex("^.+: .+").matches(sender)))
        if (msgs.isNotEmpty()) {
            val last = msgs.last()
            val me = style?.user?.name?.toString()
            mine = last.person == null || (!me.isNullOrBlank() && last.person?.name?.toString() == me)
            val person = last.person?.name?.toString()
            val conv = style?.conversationTitle?.toString()
            if (conv != null && person != null && conv != person) group = true
            sender = when {
                person != null && conv != null && conv != person -> "${Messages.cleanName(person)} ב${Messages.cleanName(conv)}"
                else -> Messages.cleanName(person ?: conv ?: sender)
            }
            text = last.text?.toString().orEmpty()
            count = msgs.size
            msgTime = last.timestamp
        }
        sender = Messages.cleanName(sender).ifBlank { sender }
        if (sender.isBlank() || text.isBlank()) return null
        val reply = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        return ChatMsg(sbn.key, sender, text, count, sbn.postTime, reply, sbn.packageName, group, mine, msgTime)
    }

    private fun isNavigation(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        val ex = n.extras
        if (Hub.isIdleNav(
                ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            )
        ) return false
        return n.category == Notification.CATEGORY_NAVIGATION || (n.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    private fun parseNav(sbn: StatusBarNotification): NavInfo {
        val n = sbn.notification
        val ex = n.extras
        val arrow = try {
            n.getLargeIcon()?.loadDrawable(this)?.toBitmap(160, 160)
        } catch (e: Exception) {
            null
        }
        return NavInfo(
            pkg = sbn.packageName,
            title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
            arrow = arrow,
        )
    }

    // ---------- מוזיקה ----------

    private fun component() = ComponentName(this, NahagNotificationListener::class.java)

    private fun currentSessions(): List<MediaController> = try {
        sessions?.getActiveSessions(component()).orEmpty()
    } catch (e: SecurityException) {
        emptyList()
    }

    private fun pickController(list: List<MediaController>?) {
        val others = list.orEmpty().filter { it.packageName != packageName }
        val best = others.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: others.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(controllerCallback)
            controller = best
            best?.registerCallback(controllerCallback)
        }
        updateTrack()
    }

    private fun updateTrack() {
        val c = controller
        if (c == null) {
            Live.track = null
            return
        }
        val md = c.metadata
        val st = c.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.description?.title?.toString().orEmpty()
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.description?.subtitle?.toString().orEmpty()
        val art = try {
            md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        } catch (e: Exception) {
            null
        }
        val nowPlaying = st?.state == PlaybackState.STATE_PLAYING
        if (Live.track?.playing == true && !nowPlaying && Live.track?.pkg == c.packageName) {
            try {
                val a = Assistant.get(this)
                if (a.driveMode) DiagLog.log("🎵 מוזיקה נעצרה", "מצב ${st?.state} · עוזי ${a.state}")
                a.onMusicStopped()
            } catch (e: Exception) { }
        }
        Live.track = TrackInfo(
            title = title,
            artist = artist,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            positionMs = st?.position ?: 0L,
            updatedAt = st?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            playing = st?.state == PlaybackState.STATE_PLAYING,
            pkg = c.packageName,
            art = art,
        )
    }

    fun control(action: Music.Action): Boolean {
        val c = controller ?: return false
        val t = c.transportControls
        when (action) {
            Music.Action.PLAY -> t.play()
            Music.Action.PAUSE -> t.pause()
            Music.Action.NEXT -> t.skipToNext()
            Music.Action.PREVIOUS -> t.skipToPrevious()
            else -> return false
        }
        return true
    }

    companion object {
        @Volatile
        var instance: NahagNotificationListener? = null
    }
}
