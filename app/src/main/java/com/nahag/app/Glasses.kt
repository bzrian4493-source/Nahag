package com.nahag.app

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * משקפי מסך (VITURE Luma וכו'): כשמתחבר מסך חיצוני – עוזי מציג עליו HUD משלו (Presentation), והטלפון נשאר רגיל.
 * אם הטלפון רק משכפל את המסך (בלי מסך נפרד) – "מצב משקפיים" מציג את אותו HUD על כל מסך הטלפון.
 * שחור = שקוף במשקפיים. בנהיגה – לא מציגים כלום (בטיחות).
 */
object Glasses {
    var connected by mutableStateOf(false)
    var screenMode by mutableStateOf(false)

    fun enabled(ctx: Context) = ctx.getSharedPreferences("nahag", 0).getBoolean("glasses_hud", false)
    fun setEnabled(ctx: Context, v: Boolean) = ctx.getSharedPreferences("nahag", 0).edit().putBoolean("glasses_hud", v).apply()

    private var presentation: Presentation? = null
    private var listener: DisplayManager.DisplayListener? = null

    private val ON = setOf("מצב משקפיים", "תציג במשקפיים", "הצג במשקפיים", "משקפיים", "תפעיל משקפיים", "מצב משקפי מסך")
    private val OFF = setOf("צא ממצב משקפיים", "סגור משקפיים", "בטל מצב משקפיים", "תסגור את המשקפיים")

    fun command(t: String, ctx: Context): String? = when (t) {
        in ON -> {
            if (connected) "המשקפיים מחוברים – עוזי כבר מוצג בהם${Persona.addr(ctx)}."
            else { screenMode = true; "מצב משקפיים פעיל. אם המשקפיים משכפלים את המסך – תראה את עוזי בהם. ליציאה: חזור." }
        }
        in OFF -> { screenMode = false; "חזרתי למסך הרגיל." }
        else -> null
    }

    /** מ-MainActivity.onCreate */
    fun start(activity: ComponentActivity) {
        val dm = activity.getSystemService(DisplayManager::class.java) ?: return
        fun refresh() {
            val d = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            connected = d != null
            if (d == null || !enabled(activity)) { dismiss(); return }
            if (presentation?.display?.displayId == d.displayId && presentation?.isShowing == true) return
            dismiss()
            try {
                presentation = HudPresentation(activity, d).also { it.show() }
                DiagLog.log("🕶️", "משקפיים/מסך חיצוני: ${d.name}")
            } catch (e: Exception) {
                presentation = null
                DiagLog.error("משקפיים", e)
            }
        }
        val l = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refresh()
            override fun onDisplayRemoved(displayId: Int) = refresh()
            override fun onDisplayChanged(displayId: Int) {}
        }
        listener = l
        dm.registerDisplayListener(l, null)
        refresh()
    }

    fun stop(activity: ComponentActivity) {
        listener?.let { activity.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(it) }
        listener = null
        dismiss()
    }

    private fun dismiss() {
        try { presentation?.dismiss() } catch (e: Exception) { }
        presentation = null
    }

    private class HudPresentation(private val activity: ComponentActivity, display: Display) : Presentation(activity, display) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val v = ComposeView(context).apply {
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setContent { GlassesHud(onExit = null) }
            }
            window?.decorView?.setViewTreeLifecycleOwner(activity)
            window?.decorView?.setViewTreeSavedStateRegistryOwner(activity)
            setContentView(v)
        }
    }
}

private val GGold = Color(0xFFFFD27A)
private val GCyan = Color(0xFF7FE3FF)
private val GDim = Color(0xFF9AA0AA)

/** ה-HUD של המשקפיים. onExit != null = מוצג על מסך הטלפון ("מצב משקפיים") */
@Composable
fun GlassesHud(onExit: (() -> Unit)?) {
    val ctx = LocalContext.current
    val assistant = remember { Assistant.get(ctx) }
    if (onExit != null) BackHandler { onExit() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
    @Suppress("UNUSED_VARIABLE") val tv = Tasks.version
    @Suppress("UNUSED_VARIABLE") val cv = CashCount.version

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .then(if (onExit != null) Modifier.clickable { assistant.onMainButton() } else Modifier)
                .padding(28.dp),
        ) {
            if (assistant.driveMode) {
                Text("🚗 מצב נהיגה – המשקפיים מושבתים לבטיחות", color = GDim, fontSize = 22.sp, modifier = Modifier.align(Alignment.Center))
                return@Box
            }
            Column(Modifier.fillMaxSize()) {
                // שורה עליונה: שעה · מצב עוזי · סוללה
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(SimpleDateFormat("HH:mm", Locale.US).format(Date(now)), color = GGold, fontSize = 34.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(16.dp))
                    val st = when (assistant.state) {
                        VoiceState.LISTENING -> "● מקשיב"
                        VoiceState.THINKING -> "● חושב"
                        VoiceState.SPEAKING -> "● מדבר"
                        else -> "עוזי"
                    }
                    Text(st, color = if (assistant.state == VoiceState.IDLE) GDim else GCyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    val lvl = remember(now) { Power.level(ctx) }
                    if (lvl >= 0) Text("🔋 $lvl%", color = GDim, fontSize = 20.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    // מרכז: ספירה / תשובה
                    Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        val cash = CashCount.current(ctx)
                        if (cash != null) {
                            Text("💰 ספירת מזומן", color = GCyan, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text(CashCount.money(cash.sumOf { it.amount }), color = GGold, fontSize = 64.sp, fontWeight = FontWeight.Black)
                            cash.takeLast(4).reversed().forEach {
                                Text("${CashCount.fmt(it.count)} × ${CashCount.fmt(it.denom)} = ${CashCount.fmt(it.amount)}", color = Color.White, fontSize = 24.sp)
                            }
                        } else {
                            if (assistant.heard.isNotBlank()) Text("״${assistant.heard}״", color = GDim, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                assistant.answer.ifBlank { "אמור \"היי עוזי\" או לחץ על הכדור בטלפון" },
                                color = if (assistant.answer.isBlank()) GDim else Color.White,
                                fontSize = if (assistant.answer.length > 120) 24.sp else 30.sp,
                                fontWeight = FontWeight.Bold, maxLines = 6, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                    // צד: משימות היום
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                            .border(1.dp, Color(0x44FFD27A), RoundedCornerShape(16.dp)).padding(14.dp),
                    ) {
                        Text("משימות היום", color = GGold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        val tasks = remember(tv) { Tasks.today(ctx) }
                        if (tasks.isEmpty()) Text("אין משימות", color = GDim, fontSize = 20.sp)
                        tasks.take(6).forEach { t ->
                            Text(
                                (if (t.done) "✓ " else "○ ") + Tasks.label(t),
                                color = if (t.done) GDim else Color.White, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // שורה תחתונה: הודעות · סניף · פגישה הבאה
                val bits = mutableListOf<String>()
                Live.incoming?.let { bits += "✉ ${it.sender}" } ?: run { if (Live.unread > 0) bits += "✉ ${Live.unread} הודעות" }
                Branch.summary?.takeIf { it.open > 0 }?.let { bits += "🏪 ${it.open} פניות" }
                val next = remember(now / 60_000) {
                    runCatching { Agenda.events(ctx, System.currentTimeMillis(), Agenda.dayStart(1)).firstOrNull { !it.allDay && it.begin > System.currentTimeMillis() } }.getOrNull()
                }
                next?.let { bits += "📅 ${Agenda.hm(it.begin)} ${it.title}" }
                Text(bits.joinToString("   ·   "), color = GCyan, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
                if (onExit != null) Text("חזור = יציאה", color = Color(0x55FFFFFF), fontSize = 14.sp)
            }
        }
    }
}
