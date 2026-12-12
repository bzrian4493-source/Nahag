package com.nahag.app

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * מצב HUD לשמשה: מסך שחור, טקסט ענק בזהב, הפוך כמו מראה – מניחים את הטלפון על הדשבורד (החלק העליון לכיוון השמשה)
 * ורואים את ההשתקפות בשמשה. בהירות מלאה + מסך דלוק. נכנסים: "מצב HUD" / "מצב שמשה" / כפתור 🪟. יוצאים: לחיצה ארוכה… / "צא מ-HUD".
 */
object Hud {
    var on by mutableStateOf(false)

    private val ON = setOf("מצב hud", "מצב שמשה", "מצב השמשה", "תציג על השמשה", "הצג על השמשה", "מצב ראש למעלה", "hud", "מצב האד", "האד", "תפעיל hud", "תפעיל מצב שמשה")
    private val OFF = setOf("צא ממצב hud", "צא ממצב שמשה", "סגור hud", "תסגור את ה hud", "בטל מצב שמשה", "צא מ hud", "תסגור מצב שמשה", "סגור מצב שמשה", "מסך רגיל")

    fun command(t: String): String? = when (t) {
        in ON -> { on = true; "מצב שמשה פעיל. הנח את הטלפון על הדשבורד, החלק העליון לכיוון השמשה." }
        in OFF -> { on = false; "חזרתי למסך הרגיל." }
        else -> null
    }

    fun mirror(ctx: android.content.Context) = ctx.getSharedPreferences("nahag", 0).getBoolean("hud_mirror", true)
    fun setMirror(ctx: android.content.Context, v: Boolean) = ctx.getSharedPreferences("nahag", 0).edit().putBoolean("hud_mirror", v).apply()
}

private val HudGold = Color(0xFFFFD27A)
private val HudCyan = Color(0xFF7FE3FF)

@Composable
fun HudScreen(state: VoiceState, onMainButton: () -> Unit) {
    val ctx = LocalContext.current
    var mirror by remember { mutableStateOf(Hud.mirror(ctx)) }
    BackHandler { Hud.on = false }
    // בהירות מלאה + מסך דלוק
    DisposableEffect(Unit) {
        val w = (ctx as? Activity)?.window
        val old = w?.attributes?.screenBrightness
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        w?.attributes = w?.attributes?.apply { screenBrightness = 1f }
        onDispose {
            w?.attributes = w?.attributes?.apply { screenBrightness = old ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
    // הכפתורים נעלמים אחרי 5 שניות (כדי שלא ישתקפו בשמשה) וחוזרים בנגיעה
    var showButtons by remember { mutableStateOf(true) }
    LaunchedEffect(showButtons) { if (showButtons) { delay(5_000); showButtons = false } }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .graphicsLayer { scaleY = if (mirror) -1f else 1f }
                .clickable { showButtons = true }
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val nav = Live.nav
            if (nav != null) {
                val turn = remember(nav) { NavText.parse(nav) }
                nav.arrow?.let { bmp ->
                    Image(
                        bmp.asImageBitmap(), contentDescription = null,
                        colorFilter = ColorFilter.tint(HudGold),
                        modifier = Modifier.size(150.dp),
                    )
                }
                if (turn.distance.isNotBlank()) Text(turn.distance, color = HudGold, fontSize = 72.sp, fontWeight = FontWeight.Black)
                Text(
                    turn.instruction, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 2,
                )
                val bottom = listOfNotNull(turn.eta?.let { "הגעה $it" }, turn.remain.ifBlank { null }).joinToString("  ·  ")
                if (bottom.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(bottom, color = HudCyan, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(SimpleDateFormat("HH:mm", Locale.US).format(Date(now)), color = HudGold, fontSize = 120.sp, fontWeight = FontWeight.Black)
                Text("אין ניווט פעיל", color = HudCyan, fontSize = 24.sp)
            }
            Spacer(Modifier.height(16.dp))
            val line = when {
                state == VoiceState.LISTENING -> "● מקשיב"
                state == VoiceState.THINKING -> "● חושב"
                state == VoiceState.SPEAKING -> "● עוזי מדבר"
                Live.incoming != null -> "✉ " + (Live.incoming?.sender ?: "")
                Live.unread > 0 -> "✉ ${Live.unread} הודעות"
                else -> ""
            }
            if (line.isNotBlank()) Text(line, color = if (state == VoiceState.IDLE) Color.White else HudCyan, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        // כפתורים (לא הפוכים) – למטה, רק אחרי נגיעה
        if (showButtons) Row(
            Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HudButton("🎤 דבר") { onMainButton() }
            HudButton(if (mirror) "🔁 מראה: פועל" else "🔁 מראה: כבוי") { mirror = !mirror; Hud.setMirror(ctx, mirror); showButtons = true }
            HudButton("✕ יציאה") { Hud.on = false }
        }
    }
}

@Composable
private fun HudButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, Color(0x55FFD27A), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = Color(0x99FFFFFF), fontSize = 14.sp) }
}
