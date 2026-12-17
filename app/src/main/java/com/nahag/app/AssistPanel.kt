package com.nahag.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * חלון עוזר צף בסגנון עוזר קולי של טלפון: עולה מלמטה מעל האפליקציה הפתוחה, מציג מה נשמע ומה עוזי עונה.
 * אותו View בשני מקומות: `AssistActivity` (כפתור ההפעלה / העוזר הראשי) ו-`AssistOverlay` ("היי עוזי" מעל Waze).
 * Views רגילים (לא Compose) – כדי לעבוד גם בחלון צף בלי Lifecycle. מתעדכן 10 פעמים בשנייה מ-`Assistant`.
 */
class AssistPanel(private val c: Context, maxAnswerDp: Int, onClose: () -> Unit, onOpenApp: () -> Unit) {
    private val assistant = Assistant.get(c)
    private val handler = Handler(Looper.getMainLooper())
    private val gold = Color.parseColor("#E8C26A")
    private val soft = Color.parseColor("#B8B0A0")

    private val label = text(14f, soft)
    private val heard = text(16f, soft)
    private val answer = text(19f, Color.WHITE)
    private val scroll: ScrollView
    private val orb = text(26f, Color.BLACK)
    val view: View

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

    private fun text(size: Float, color: Int) = TextView(c).apply { textSize = size; setTextColor(color) }

    init {
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(12), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#F50E0E10"))
                setStroke(dp(1), Color.parseColor("#66E8C26A"))
            }
            isClickable = true // לחיצה על החלון עצמו לא סוגרת אותו
        }

        val top = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(17f, gold).apply { text = "עוזי"; typeface = Typeface.DEFAULT_BOLD })
        label.setPadding(dp(10), 0, dp(10), 0)
        top.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(text(18f, soft).apply {
            text = "✕"
            gravity = Gravity.CENTER
            contentDescription = "סגור"
            setOnClickListener { onClose() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        box.addView(top)

        box.addView(heard)
        scroll = object : ScrollView(c) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(dp(maxAnswerDp), MeasureSpec.AT_MOST))
        }
        answer.setPadding(0, dp(6), 0, dp(6))
        scroll.addView(answer)
        box.addView(scroll)

        val bottom = FrameLayout(c)
        orb.apply {
            text = "🎤"
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(gold) }
            contentDescription = "דבר עם עוזי"
            setOnClickListener { assistant.interrupt() }
        }
        bottom.addView(orb, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))
        bottom.addView(text(14f, gold).apply {
            text = "פתח את עוזי"
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setOnClickListener { onOpenApp() }
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(48), Gravity.CENTER_VERTICAL or Gravity.START))
        bottom.setPadding(0, dp(12), 0, dp(6))
        bottom.clipToPadding = false
        box.clipChildren = false
        bottom.clipChildren = false
        box.addView(bottom)
        view = box
    }

    private val tick = object : Runnable {
        override fun run() {
            bind()
            handler.postDelayed(this, 100)
        }
    }

    fun start() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun stop() = handler.removeCallbacks(tick)

    private fun set(v: TextView, s: String) {
        if (v.text.toString() != s) v.text = s
        val vis = if (s.isBlank()) View.GONE else View.VISIBLE
        if (v.visibility != vis) v.visibility = vis
    }

    private fun bind() {
        val st = assistant.state
        set(label, when (st) {
            VoiceState.LISTENING -> "מקשיב…"
            VoiceState.THINKING -> assistant.status.ifBlank { "חושב…" }
            VoiceState.SPEAKING -> "לחץ על המיקרופון כדי לקטוע"
            VoiceState.IDLE -> "לחץ על המיקרופון כדי לדבר"
        })
        set(heard, assistant.heard)
        val a = assistant.error ?: assistant.answer
        if (answer.text.toString() != a) scroll.scrollTo(0, 0)
        set(answer, a)
        val size = if (st == VoiceState.LISTENING) 1f + 0.25f * Live.micLevel else 1f
        orb.scaleX = size
        orb.scaleY = size
        orb.alpha = if (st == VoiceState.THINKING) 0.6f else 1f
    }
}

/**
 * נפתח בלחיצה ארוכה על כפתור ההפעלה / החלקה מהפינה, כשעוזי מוגדר כעוזר הראשי (ACTION_ASSIST).
 * שקוף – האפליקציה שמתחת נשארת גלויה. מוצג גם מעל מסך נעילה, אבל שם עונים רק על דברים לא פרטיים (LockGuard).
 */
class AssistActivity : ComponentActivity() {
    private lateinit var assistant: Assistant
    private lateinit var panel: AssistPanel
    private val handler = Handler(Looper.getMainLooper())
    private var idleSince = 0L
    private var asking = false
    private var attachedAt = 0L

    private val mic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        asking = false
        if (ok) assistant.startTurn() else assistant.error = "בלי הרשאת מיקרופון אי אפשר לדבר עם עוזי"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        assistant = Assistant.get(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        panel = AssistPanel(this, maxAnswerDp = 320, onClose = ::close, onOpenApp = {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finishAndRemoveTask()
        })
        val m = (10 * resources.displayMetrics.density).toInt()
        val root = FrameLayout(this).apply { setOnClickListener { close() } }
        root.addView(
            panel.view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM,
            ).apply { setMargins(m, m, m, m) },
        )
        setContentView(root)
        if (savedInstanceState == null) begin(intent)
    }

    /** לחיצה נוספת על כפתור ההפעלה כשהחלון פתוח – שאלה חדשה */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        begin(intent)
    }

    private fun begin(intent: Intent?) {
        idleSince = 0L
        attachedAt = 0L
        if (intent?.getBooleanExtra(EXTRA_ATTACH, false) == true) { // "היי עוזי" כבר התחיל סבב – רק מציגים אותו
            attachedAt = SystemClock.elapsedRealtime()
            return
        }
        DiagLog.log("🪟 עוזר", "נפתח מכפתור ההפעלה")
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            assistant.clearTurn()
            assistant.startTurn()
        } else if (!asking) {
            asking = true
            mic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        VoiceWake.sync(this)
        panel.start()
        handler.post(idleCheck)
    }

    override fun onStop() {
        visible = false
        panel.stop()
        handler.removeCallbacks(idleCheck)
        // הדלקת מסך נעול: המערכת עוצרת ומפעילה את החלון פעם אחת – לא לסגור
        val lighting = attachedAt != 0L && SystemClock.elapsedRealtime() - attachedAt < 2_500
        if (!asking && !isChangingConfigurations && !isFinishing && !lighting) {
            // עברו לאפליקציה אחרת (למשל עוזי פתח Waze): לסיים את המשפט, בלי להמשיך להקשיב
            assistant.onPanelHidden()
            finishAndRemoveTask()
        }
        super.onStop()
    }

    private fun close() {
        assistant.stopAll()
        finishAndRemoveTask()
    }

    /** נסגר לבד: 3 שניות אחרי "תודה"/"עצור"/ביצוע פקודה, 30 שניות אחרי תשובה (זמן לקרוא) */
    private val idleCheck = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (assistant.state != VoiceState.IDLE || asking) idleSince = 0L
            else if (idleSince == 0L) idleSince = now
            else if (now - idleSince > if (assistant.conversationEnded) 3_000L else 30_000L) {
                finishAndRemoveTask()
                return
            }
            handler.postDelayed(this, 500)
        }
    }

    companion object {
        @Volatile var visible = false
            private set

        private const val EXTRA_ATTACH = "attach"

        /** attach = סבב כבר רץ, רק להציג */
        fun open(c: Context, attach: Boolean = false) {
            try {
                c.startActivity(
                    Intent(c, AssistActivity::class.java).putExtra(EXTRA_ATTACH, attach).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                DiagLog.error("חלון עוזר", e)
            }
        }

        /** המסך כבוי או נעול (שם החלון הצף לא נראה), ומותר לנו לפתוח חלון מהרקע */
        fun needsLockScreenWindow(c: Context): Boolean {
            val off = c.getSystemService(android.os.PowerManager::class.java)?.isInteractive == false
            val locked = c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true
            return (off || locked) && !NavOverlay.appVisible && (UziInteractionService.isActive(c) || Settings.canDrawOverlays(c))
        }

        /** האם עוזי הוא העוזר הראשי של הטלפון */
        fun isDefault(c: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 29) {
                return c.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
            }
            return Settings.Secure.getString(c.contentResolver, "assistant").orEmpty().startsWith(c.packageName + "/")
        }

        /** מסך "אפליקציית עוזר דיגיטלי" – אנדרואיד מרשה רק למשתמש לבחור */
        fun openChooser(c: Context) {
            for (a in listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) {
                try {
                    c.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (e: Exception) {
                    // היצרן הסיר את המסך – מנסים את הבא
                }
            }
        }
    }
}

/**
 * אותו חלון מעל אפליקציה אחרת בלי לעצור אותה (למשל "היי עוזי" כש-Waze פתוח). `Assistant.launchTurn` קורא ל-`onTurn`.
 * צריך "הצגה מעל אפליקציות"; `assist_overlay` ברירת מחדל כן.
 */
@SuppressLint("StaticFieldLeak") // applicationContext בלבד
object AssistOverlay {
    private val handler = Handler(Looper.getMainLooper())
    private var panel: AssistPanel? = null
    private var wm: WindowManager? = null
    private var idleSince = 0L

    /** לוגיקה טהורה (לבדיקות) */
    fun shouldShow(enabled: Boolean, canDraw: Boolean, appOnScreen: Boolean, panelOpen: Boolean) =
        enabled && canDraw && !appOnScreen && !panelOpen

    private fun allowed(c: Context) =
        shouldShow(Prefs(c).assistOverlay, Settings.canDrawOverlays(c), NavOverlay.appVisible, AssistActivity.visible)

    fun onTurn(context: Context) {
        val c = context.applicationContext
        handler.post {
            idleSince = 0L
            if (panel != null || !allowed(c)) return@post
            try { show(c) } catch (e: Exception) { DiagLog.error("חלון צף", e); hide() }
        }
    }

    private fun show(c: Context) {
        val p = AssistPanel(c, maxAnswerDp = 120, onClose = { Assistant.get(c).stopAll(); hide() }, onOpenApp = {
            hide()
            c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        val m = c.resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            minOf(m.widthPixels - (20 * m.density).toInt(), (480 * m.density).toInt()),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (12 * m.density).toInt()
        }
        val w = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        w.addView(p.view, lp)
        wm = w
        panel = p
        p.start()
        handler.postDelayed(watch(c), 500)
    }

    private fun watch(c: Context): Runnable = object : Runnable {
        override fun run() {
            if (panel == null) return
            val now = SystemClock.elapsedRealtime()
            if (Assistant.get(c).state != VoiceState.IDLE) idleSince = 0L
            else if (idleSince == 0L) idleSince = now
            if (!allowed(c) || (idleSince != 0L && now - idleSince > 4_000)) { hide(); return }
            handler.postDelayed(this, 500)
        }
    }

    private fun hide() {
        val p = panel ?: return
        panel = null
        p.stop()
        try { wm?.removeView(p.view) } catch (e: Exception) { }
        wm = null
    }
}
