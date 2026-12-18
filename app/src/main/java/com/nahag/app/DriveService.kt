package com.nahag.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.launch
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.KeyEvent

/**
 * מצב נהיגה: שירות קדמה (התראה קבועה) שמחזיק את המיקרופון זמין ברקע
 * – בשביל "היי עוזי" – ו-MediaSession בשביל כפתור Play/Pause בהגה.
 */
class DriveService : Service() {

    private var session: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val assistant = Assistant.get(this)
        try {
            val n = buildNotification()
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            // אנדרואיד לא מרשה מיקרופון מהרקע – מבקשים לחיצה אחת.
            // חייבים בכל זאת להיכנס לקדמה לרגע, אחרת האפליקציה קורסת.
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } catch (e2: Exception) {
                    // אין מה לעשות
                }
            }
            askToStart(this)
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java)?.cancel(ASK_ID)
        assistant.changeDriveMode(true)
        if (assistant.prefs.mediaButton) startMediaSession()
        NavOverlay.start(this)
        CarVolume.startWatching(this) // עוצמה לרכב ברגע שהשמע עובר לרמקולים של הרכב
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        NavOverlay.stop()
        CarVolume.stopWatching(this)
        session?.release()
        session = null
        Assistant.get(this).changeDriveMode(false)
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        ensureChannels(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, DriveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (Assistant.get(this).prefs.wakeWord) "אמור \"היי עוזי\" או לחץ על כפתור הקול בהגה"
        else "לחץ על כפתור הקול בהגה"
        return Notification.Builder(this, CHANNEL_DRIVE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("🚗 עוזי – מצב נהיגה")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null as Icon?, "כבה", stop).build())
            .build()
    }

    private fun startMediaSession() {
        val s = MediaSession(this, "nahag")
        s.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                @Suppress("DEPRECATION")
                val ev = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                    ?: return super.onMediaButtonEvent(mediaButtonIntent)
                if (ev.keyCode !in MEDIA_KEYS) return super.onMediaButtonEvent(mediaButtonIntent)
                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                    when (ev.keyCode) {
                        // רכבים שולחים PLAY לבד בחיבור – זו בקשה למוזיקה, לא לעוזי
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            DiagLog.log("🎛️ כפתור", "PLAY מהרכב → מוזיקה")
                            val ctx = applicationContext
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                                try { Music.run(ctx, Music.Action.PLAY) } catch (e: Exception) { }
                            }
                        }
                        // PAUSE (רכב/שיחה) – לא להפעיל את עוזי
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> DiagLog.log("🎛️ כפתור", "PAUSE – התעלמתי")
                        else -> Assistant.get(this@DriveService).onMainButton()
                    }
                }
                return true
            }
        })
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
                .setState(PlaybackState.STATE_PAUSED, 0, 1f)
                .build()
        )
        s.isActive = true
        session = s
        playSilence()
    }

    /** רבע שנייה של שקט – כך אנדרואיד שולח את כפתורי המדיה אלינו (עד שאפליקציית מוזיקה מתנגנת) */
    private fun playSilence() {
        Thread {
            try {
                val rate = 16000
                val samples = rate / 4
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(rate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(ShortArray(samples), 0, samples)
                track.play()
                Thread.sleep(400)
                track.stop()
                track.release()
            } catch (e: Exception) {
                // לא קריטי
            }
        }.start()
    }

    companion object {
        const val ACTION_STOP = "com.nahag.app.STOP_DRIVE"
        private const val CHANNEL_DRIVE = "drive"
        private const val CHANNEL_ASK = "drive_ask"
        private const val NOTIF_ID = 7
        private const val ASK_ID = 8

        private val MEDIA_KEYS = setOf(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_VOICE_ASSIST,
        )

        /** false = אין הרשאת מיקרופון או שאנדרואיד חסם */
        fun start(context: Context): Boolean {
            if (!Assistant.get(context).hasMic()) return false
            return try {
                context.startForegroundService(Intent(context, DriveService::class.java))
                true
            } catch (e: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DriveService::class.java))
            context.getSystemService(NotificationManager::class.java)?.cancel(ASK_ID)
        }

        /** הטלפון התחבר לבלוטוס של הרכב */
        fun carConnected(context: Context) {
            if (Assistant.get(context).driveMode) return
            // עם הרשאת "הצגה מעל אפליקציות" מותר לפתוח את המסך מהרקע – הכי אמין
            if (Settings.canDrawOverlays(context)) {
                try {
                    context.startActivity(
                        IntentToken.sign(context, Intent(context, MainActivity::class.java))
                            .setAction(MainActivity.ACTION_AUTO_DRIVE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    return
                } catch (e: Exception) {
                    // ממשיכים לניסיון הבא
                }
            }
            if (!start(context)) {
                askToStart(context)
            } else if (Morning.shouldAutoBrief(context)) {
                Assistant.get(context).morningBriefing(thenMusic = Assistant.get(context).prefs.musicAutoplay)
            }
        }

        private fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DRIVE, "מצב נהיגה", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ASK, "התחברות לרכב", NotificationManager.IMPORTANCE_HIGH))
        }

        /** כשאי אפשר להפעיל לבד: התראה "לחץ להפעלה" */
        fun askToStart(context: Context) {
            ensureChannels(context)
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val pi = PendingIntent.getActivity(
                context, 2,
                IntentToken.sign(context, Intent(context, MainActivity::class.java))
                    .setAction(MainActivity.ACTION_AUTO_DRIVE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(context, CHANNEL_ASK)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("🚗 מחובר לרכב")
                .setContentText("לחץ כדי להפעיל את עוזי (כדי שזה יקרה לבד – ראה הגדרות)")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try {
                nm.notify(ASK_ID, n)
            } catch (e: SecurityException) {
                // אין הרשאת התראות
            }
        }
    }
}

/** התחברות/ניתוק מהבלוטוס של הרכב שנבחר בהגדרות */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        val address = try {
            device.address
        } catch (e: SecurityException) {
            return
        }
        if (address !in Prefs(context).carDevices) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                DriveService.carConnected(context)
                // עוצמת שמע לרכב – מחכים שהשמע עובר לבלוטוס
                val pending = goAsync()
                val app = context.applicationContext
                Thread {
                    try { CarVolume.onCarConnected(app) } catch (e: Exception) { DiagLog.error("עוצמה ברכב", e) } finally { pending.finish() }
                }.start()
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (Prefs(context).trackParking) Places.onCarDisconnected(context) // "איפה חניתי?"
                Thread { try { PlaceAlerts.onArrive(context.applicationContext) } catch (e: Exception) { DiagLog.error("הגעה", e) } }.start()
                DriveService.stop(context)
            }
        }
    }
}
