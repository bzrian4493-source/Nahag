package com.nahag.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * חלונית ניווט צפה בסגנון Android Auto – מעל Waze / גוגל מפות, רק במצב נהיגה (מופעלת מ-DriveService).
 * מציגה חץ + מרחק + הוראה + זמן הגעה (מהתראת הניווט, `Live.nav` / `NavText.parse`) וכפתור 🎤 לעוזי.
 * מוצגת רק כשיש ניווט פעיל, עוזי לא על המסך, יש הרשאת "הצגה מעל אפליקציות", ו-`nav_overlay` דלוק.
 * Views רגילים (לא Compose) – בלי Lifecycle בשירות. גרירה = הזזה, ✕ = הסתרה עד סוף הניווט הנוכחי.
 */
object NavOverlay {
    /** MainActivity על המסך (onResume/onPause) – אז כרטיס הניווט בדשבורד כבר מציג את זה */
    @Volatile var appVisible = false

    private val handler = Handler(Looper.getMainLooper())
    private var ctx: Context? = null
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var arrow: ImageView? = null
    private var arrowText: TextView? = null
    private var distance: TextView? = null
    private var instruction: TextView? = null
    private var eta: TextView? = null
    private var lastNav: NavInfo? = null
    private var dismissed = false
    private var running = false

    /** האם להציג – לוגיקה טהורה (לבדיקות) */
    fun shouldShow(enabled: Boolean, canDraw: Boolean, hasNav: Boolean, appOnScreen: Boolean, dismissed: Boolean) =
        enabled && canDraw && hasNav && !appOnScreen && !dismissed

    fun start(context: Context) {
        ctx = context.applicationContext
        if (running) return
        running = true
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        hide()
        dismissed = false
        lastNav = null
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            try { refresh() } catch (e: Exception) { hide() }
            handler.postDelayed(this, 1000)
        }
    }

    private fun refresh() {
        val c = ctx ?: return
        val nav = Live.nav
        if (nav == null) dismissed = false // ניווט נגמר → בפעם הבאה מציגים שוב
        val show = shouldShow(
            Prefs(c).navOverlay, Settings.canDrawOverlays(c), nav != null, appVisible, dismissed,
        )
        if (!show || nav == null) { hide(); return }
        if (root == null) create(c)
        if (nav != lastNav) { bind(nav); lastNav = nav }
    }

    private fun bind(nav: NavInfo) {
        val t = NavText.parse(nav)
        val bmp = nav.arrow
        if (bmp != null) {
            arrow?.setImageBitmap(bmp); arrow?.visibility = View.VISIBLE; arrowText?.visibility = View.GONE
        } else {
            arrow?.visibility = View.GONE; arrowText?.visibility = View.VISIBLE
        }
        distance?.text = t.distance.ifBlank { "ניווט" }
        distance?.visibility = View.VISIBLE
        instruction?.text = listOf(t.instruction, t.street).filter { it.isNotBlank() }.joinToString(" · ")
        val bottom = listOfNotNull(t.eta?.let { "הגעה $it" }, t.remain.takeIf { it.isNotBlank() }).joinToString(" · ")
        eta?.text = bottom
        eta?.visibility = if (bottom.isBlank()) View.GONE else View.VISIBLE
    }

    private fun hide() {
        val v = root ?: return
        try { (ctx?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.removeView(v) } catch (e: Exception) { }
        root = null; arrow = null; arrowText = null; distance = null; instruction = null; eta = null; lastNav = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun create(c: Context) {
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt() }
        val gold = Color.parseColor("#E8C26A")

        val box = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#EE0E0E10"))
                setStroke(dp(1), Color.parseColor("#66E8C26A"))
            }
            elevation = dp(8).toFloat()
        }

        // חץ הפנייה (מההתראה, צבוע זהב) או חץ כללי
        val arrowBox = LinearLayout(c).apply { gravity = Gravity.CENTER }
        arrow = ImageView(c).apply { setColorFilter(gold, PorterDuff.Mode.SRC_IN) }
        arrowText = TextView(c).apply { text = "⬆"; setTextColor(gold); textSize = 30f; visibility = View.GONE }
        arrowBox.addView(arrow, LinearLayout.LayoutParams(dp(48), dp(48)))
        arrowBox.addView(arrowText)
        box.addView(arrowBox, LinearLayout.LayoutParams(dp(52), dp(52)))

        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(10), 0) }
        distance = TextView(c).apply { setTextColor(gold); textSize = 24f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1 }
        instruction = TextView(c).apply {
            setTextColor(Color.WHITE); textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        }
        eta = TextView(c).apply { setTextColor(Color.parseColor("#B8B0A0")); textSize = 12f; maxLines = 1 }
        col.addView(distance); col.addView(instruction); col.addView(eta)
        box.addView(col, LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT))

        // 🎤 – מדברים עם עוזי בלי לצאת מהניווט
        val mic = TextView(c).apply {
            text = "🎤"; textSize = 22f; gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(gold) }
            contentDescription = "דבר עם עוזי"
            setOnClickListener { Assistant.get(c).onMainButton() }
        }
        box.addView(mic, LinearLayout.LayoutParams(dp(48), dp(48)))

        val close = TextView(c).apply {
            text = "✕"; textSize = 14f; setTextColor(Color.parseColor("#B8B0A0")); setPadding(dp(8), dp(4), dp(2), dp(4))
            contentDescription = "סגור חלונית"
            setOnClickListener { dismissed = true; hide() }
        }
        box.addView(close)

        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lastX ?: dp(12)
            y = lastY ?: dp(90)
        }

        // גרירה על כל החלונית (הכפתורים עדיין לוחצים)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        box.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 6 || abs(dy) > 6) {
                        p.x = startX + dx.toInt(); p.y = startY + dy.toInt()
                        lastX = p.x; lastY = p.y
                        try { (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(box, p) } catch (ex: Exception) { }
                    }
                    true
                }
                else -> true
            }
        }

        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(box, p)
        root = box; params = p
    }

    /** המיקום האחרון שגררו אליו (עד סגירת האפליקציה) */
    private var lastX: Int? = null
    private var lastY: Int? = null

    /** "כבה חלונית ניווט" / "הפעל חלונית ניווט" */
    fun command(t: String, context: Context): String? {
        if (!t.contains("חלונית") && !t.contains("חלון ניווט") && !t.contains("חלון צף")) return null
        val off = listOf("כבה", "תכבה", "בטל", "תבטל", "תסתיר", "הסתר", "בלי").any { t.contains(it) }
        val on = listOf("הפעל", "תפעיל", "הדלק", "תדליק", "תציג", "הצג", "תחזיר").any { t.contains(it) }
        if (!off && !on) return null
        Prefs(context).navOverlay = !off
        if (off) { dismissed = true; hide(); return "כיביתי את חלונית הניווט." }
        dismissed = false
        return if (Settings.canDrawOverlays(context)) "חלונית הניווט תופיע מעל Waze ומפות בזמן ניווט, במצב נהיגה."
        else "צריך לאשר לעוזי להופיע מעל אפליקציות: הגדרות ← ידיים חופשיות."
    }
}
