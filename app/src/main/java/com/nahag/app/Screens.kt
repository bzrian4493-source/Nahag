package com.nahag.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFF4FC3F7)
private val ErrorRed = Color(0xFFFF8A80)

@Composable
fun NahagTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Color(0xFF05080F),
            surface = Color(0xFF0B1224),
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}

// ───────────── מסך ראשי בסגנון מסך רכב ─────────────

private val BgTop = Color(0xFF05080F)
private val BgBottom = Color(0xFF0B1224)
private val Glass = Color(0x14FFFFFF)
private val GlassStrong = Color(0x1FFFFFFF)
private val GlassBorder = Color(0x26FFFFFF)
private val SubText = Color(0xFF9AA7C7)

private data class OrbPalette(val a: Color, val b: Color)

private fun paletteFor(s: VoiceState) = when (s) {
    VoiceState.IDLE -> OrbPalette(Color(0xFF4FC3F7), Color(0xFF6C63FF))
    VoiceState.LISTENING -> OrbPalette(Color(0xFF00E5A0), Color(0xFF00B8D4))
    VoiceState.THINKING -> OrbPalette(Color(0xFFFFC857), Color(0xFFFF7A3D))
    VoiceState.SPEAKING -> OrbPalette(Color(0xFFFF5C8A), Color(0xFFA855F7))
}

/** קיצורי דרך במסך הראשי */
enum class QuickAction { NAVIGATE, MUSIC, NEXT_SONG, PHONE }

@Composable
fun MainScreen(
    state: VoiceState,
    status: String,
    heard: String,
    answer: String,
    error: String?,
    onMainButton: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenSettings: () -> Unit,
    modeLabel: String,
    updateBanner: String?,
    onUpdate: () -> Unit,
    driveMode: Boolean,
    wakeWordOn: Boolean,
    wakeStatus: String,
    onToggleDrive: () -> Unit,
    giant: Boolean,
    onQuick: (QuickAction) -> Unit,
) {
    val glow by animateColorAsState(paletteFor(state).a, tween(600), label = "glow")
    val title = when (state) {
        VoiceState.IDLE -> "לחץ ודבר"
        VoiceState.LISTENING -> status.ifBlank { "מקשיב…" }
        VoiceState.THINKING -> status.ifBlank { "חושב…" }
        VoiceState.SPEAKING -> "מדבר"
    }
    val hint = when (state) {
        VoiceState.IDLE -> if (driveMode && wakeWordOn) "או אמור \"היי נהג\"" else "לחץ על העיגול כדי לדבר"
        VoiceState.LISTENING -> "לחץ כדי לסיים"
        VoiceState.THINKING -> "לחץ כדי לבטל"
        VoiceState.SPEAKING -> "לחץ כדי לעצור"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
            .then(if (giant) Modifier.clickable(onClick = onMainButton) else Modifier),
    ) {
        // הילה עדינה בצבע המצב
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.16f), Color.Transparent), radius = 1400f)),
        )
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
            val landscape = maxWidth > maxHeight
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    SideRail(driveMode, onToggleDrive, onNewConversation, onOpenSettings)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1.3f).fillMaxHeight()) {
                        if (updateBanner != null) {
                            UpdateBanner(updateBanner, onUpdate)
                            Spacer(Modifier.height(10.dp))
                        }
                        VoiceCard(
                            state, title, hint, heard, answer, error, glow, onMainButton,
                            orbSize = if (giant) 260.dp else 220.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!giant) {
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ClockHeader(modeLabel, driveMode, wakeStatus)
                            Spacer(Modifier.height(12.dp))
                            QuickGrid(onQuick, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    ClockHeader(modeLabel, driveMode, wakeStatus)
                    if (updateBanner != null) {
                        Spacer(Modifier.height(10.dp))
                        UpdateBanner(updateBanner, onUpdate)
                    }
                    Spacer(Modifier.height(12.dp))
                    VoiceCard(
                        state, title, hint, heard, answer, error, glow, onMainButton,
                        orbSize = if (giant) 300.dp else 230.dp,
                        modifier = Modifier.weight(1f),
                    )
                    if (!giant) {
                        Spacer(Modifier.height(12.dp))
                        QuickGrid(onQuick, Modifier.height(196.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    BottomDock(driveMode, onToggleDrive, onNewConversation, onOpenSettings)
                }
            }
        }
    }
}

@Composable
private fun rememberNow(): Date {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(5_000)
        }
    }
    return now
}

@Composable
private fun ClockHeader(modeLabel: String, driveMode: Boolean, wakeStatus: String) {
    val now = rememberNow()
    val time = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(now) }
    val date = remember(now) { SimpleDateFormat("EEEE, d בMMMM", Locale("he", "IL")).format(now) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(time, fontSize = 44.sp, fontWeight = FontWeight.Light, color = Color.White, lineHeight = 48.sp)
            Text(date, fontSize = 15.sp, color = SubText)
        }
        Column(horizontalAlignment = Alignment.End) {
            Chip(modeLabel)
            if (driveMode) {
                Spacer(Modifier.height(6.dp))
                Chip(wakeStatus.ifBlank { "🚗 מצב נהיגה" }, highlight = true)
            }
        }
    }
}

@Composable
private fun Chip(text: String, highlight: Boolean = false) {
    Text(
        text,
        fontSize = 13.sp,
        color = if (highlight) Color(0xFF00E5A0) else SubText,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (highlight) Color(0x2200E5A0) else Glass)
            .border(1.dp, if (highlight) Color(0x5500E5A0) else GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun UpdateBanner(text: String, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF00A86B), Color(0xFF0097A7))))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 16.dp),
    )
}

@Composable
private fun VoiceCard(
    state: VoiceState,
    title: String,
    hint: String,
    heard: String,
    answer: String,
    error: String?,
    glow: Color,
    onMainButton: () -> Unit,
    orbSize: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Glass)
            .border(1.dp, GlassBorder, shape)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val hasTalk = heard.isNotBlank() || answer.isNotBlank() || error != null
        Spacer(Modifier.weight(if (hasTalk) 0.3f else 1f))
        VoiceOrb(state, orbSize, onMainButton)
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
        Text(hint, fontSize = 15.sp, color = SubText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        if (hasTalk) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (heard.isNotBlank()) {
                    Bubble(heard, fromUser = true, accent = glow, modifier = Modifier.align(Alignment.Start))
                    Spacer(Modifier.height(8.dp))
                }
                if (answer.isNotBlank()) {
                    Bubble(answer, fromUser = false, accent = glow, modifier = Modifier.align(Alignment.End))
                    Spacer(Modifier.height(8.dp))
                }
                if (error != null) {
                    Text(
                        "⚠️ $error",
                        fontSize = 16.sp,
                        color = Color(0xFFFFB4A8),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x33FF5252))
                            .padding(12.dp),
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Bubble(text: String, fromUser: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val shape = if (fromUser) RoundedCornerShape(20.dp, 6.dp, 20.dp, 20.dp)
    else RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp)
    Column(
        modifier
            .fillMaxWidth(0.9f)
            .clip(shape)
            .background(if (fromUser) GlassStrong else accent.copy(alpha = 0.16f))
            .border(1.dp, if (fromUser) GlassBorder else accent.copy(alpha = 0.35f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(if (fromUser) "אתה" else "נהג", fontSize = 12.sp, color = if (fromUser) SubText else accent, fontWeight = FontWeight.Bold)
        Text(text, fontSize = if (fromUser) 17.sp else 21.sp, color = Color.White, lineHeight = if (fromUser) 22.sp else 28.sp)
    }
}

@Composable
private fun VoiceOrb(state: VoiceState, size: Dp, onClick: () -> Unit) {
    val pal = paletteFor(state)
    val a by animateColorAsState(pal.a, tween(500), label = "orbA")
    val b by animateColorAsState(pal.b, tween(500), label = "orbB")
    val inf = rememberInfiniteTransition(label = "orb")
    val pulse by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (state == VoiceState.LISTENING) 1300 else 2800, easing = LinearEasing)),
        label = "pulse",
    )
    val breathe by inf.animateFloat(
        0.97f, 1.03f,
        infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")

    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val core = r * 0.6f
            drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.32f), Color.Transparent), center, r), r)
            if (state == VoiceState.IDLE || state == VoiceState.LISTENING) {
                val strength = if (state == VoiceState.LISTENING) 0.7f else 0.25f
                for (i in 0 until 3) {
                    val p = (pulse + i / 3f) % 1f
                    drawCircle(
                        a.copy(alpha = (1f - p) * strength),
                        radius = core + (r - core) * p,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }
            if (state == VoiceState.THINKING) {
                val rr = core + 12.dp.toPx()
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, a, b, Color.Transparent)),
                    startAngle = spin,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(center.x - rr, center.y - rr),
                    size = Size(rr * 2, rr * 2),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        val scale = if (state == VoiceState.IDLE) breathe else 1f
        Box(
            Modifier
                .size(size * 0.6f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(20.dp, CircleShape, ambientColor = a, spotColor = a)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(a, b)))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val glyph = Modifier.size(size * 0.24f)
            when (state) {
                VoiceState.SPEAKING -> SoundBars(glyph)
                VoiceState.THINKING -> ThinkingDots(glyph)
                else -> MicGlyph(glyph)
            }
        }
    }
}

@Composable
private fun MicGlyph(modifier: Modifier, color: Color = Color.White) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        val cw = w * 0.4f
        val ch = h * 0.58f
        drawRoundRect(color, Offset((w - cw) / 2, 0f), Size(cw, ch), CornerRadius(cw / 2, cw / 2))
        val aw = w * 0.74f
        drawArc(
            color, 0f, 180f, false,
            topLeft = Offset((w - aw) / 2, h * 0.16f),
            size = Size(aw, h * 0.62f),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        drawLine(color, Offset(w / 2, h * 0.78f), Offset(w / 2, h * 0.97f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun SoundBars(modifier: Modifier) {
    val inf = rememberInfiniteTransition(label = "bars")
    val t by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "t")
    Canvas(modifier) {
        val n = 5
        val bw = size.width / (n * 2f - 1f)
        for (i in 0 until n) {
            val bh = size.height * (0.3f + 0.7f * abs(sin(t + i * 0.9f)))
            drawRoundRect(
                Color.White,
                Offset(bw * 2 * i, (size.height - bh) / 2),
                Size(bw, bh),
                CornerRadius(bw / 2, bw / 2),
            )
        }
    }
}

@Composable
private fun ThinkingDots(modifier: Modifier) {
    val inf = rememberInfiniteTransition(label = "dots")
    val t by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "t")
    Canvas(modifier) {
        for (i in 0 until 3) {
            val alpha = 0.3f + 0.7f * ((sin(t - i * 1.2f) + 1f) / 2f)
            drawCircle(
                Color.White.copy(alpha = alpha),
                radius = size.width * 0.1f,
                center = Offset(size.width * (0.2f + 0.3f * i), size.height / 2),
            )
        }
    }
}

@Composable
private fun QuickGrid(onQuick: (QuickAction) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.weight(1f)) {
            QuickTile("🧭", "ניווט", "פותח את Waze", Color(0xFF33CCFF), Modifier.weight(1f)) { onQuick(QuickAction.NAVIGATE) }
            Spacer(Modifier.width(12.dp))
            QuickTile("🎵", "מוזיקה", "נגן", Color(0xFFFF5C8A), Modifier.weight(1f)) { onQuick(QuickAction.MUSIC) }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f)) {
            QuickTile("⏭", "שיר הבא", "דלג", Color(0xFFA855F7), Modifier.weight(1f)) { onQuick(QuickAction.NEXT_SONG) }
            Spacer(Modifier.width(12.dp))
            QuickTile("📞", "טלפון", "חייגן", Color(0xFF00E5A0), Modifier.weight(1f)) { onQuick(QuickAction.PHONE) }
        }
    }
}

@Composable
private fun QuickTile(
    emoji: String,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.22f), Glass)))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) { Text(emoji, fontSize = 22.sp) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            Text(subtitle, fontSize = 13.sp, color = SubText, maxLines = 1)
        }
    }
}

@Composable
private fun BottomDock(
    driveMode: Boolean,
    onToggleDrive: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(shape)
            .background(GlassStrong)
            .border(1.dp, GlassBorder, shape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DriveToggle(driveMode, onToggleDrive, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        DockIcon(Icons.Filled.Refresh, "שיחה חדשה", onNewConversation)
        Spacer(Modifier.width(8.dp))
        DockIcon(Icons.Filled.Settings, "הגדרות", onOpenSettings)
    }
}

@Composable
private fun SideRail(
    driveMode: Boolean,
    onToggleDrive: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .width(80.dp)
            .fillMaxHeight()
            .clip(shape)
            .background(GlassStrong)
            .border(1.dp, GlassBorder, shape)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("נהג", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (driveMode) Color(0x3300E5A0) else Glass)
                .border(1.dp, if (driveMode) Color(0x8800E5A0) else GlassBorder, CircleShape)
                .clickable(onClick = onToggleDrive),
            contentAlignment = Alignment.Center,
        ) { Text("🚗", fontSize = 24.sp) }
        Spacer(Modifier.height(14.dp))
        DockIcon(Icons.Filled.Refresh, "שיחה חדשה", onNewConversation)
        Spacer(Modifier.height(14.dp))
        DockIcon(Icons.Filled.Settings, "הגדרות", onOpenSettings)
    }
}

@Composable
private fun DriveToggle(driveMode: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(
                if (driveMode) Brush.horizontalGradient(listOf(Color(0xFF0F5A43), Color(0xFF0E4A5A)))
                else SolidColor(Glass)
            )
            .border(1.dp, if (driveMode) Color(0x8800E5A0) else GlassBorder, shape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🚗", fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (driveMode) "מצב נהיגה פעיל" else "מצב נהיגה",
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
            )
            Text(
                if (driveMode) "לחץ לכיבוי" else "לחץ להפעלה",
                fontSize = 12.sp, color = if (driveMode) Color(0xFF00E5A0) else SubText, maxLines = 1,
            )
        }
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (driveMode) Color(0xFF00E5A0) else Color(0xFF55607A)),
        )
    }
}

@Composable
private fun DockIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Glass)
            .border(1.dp, GlassBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White)
    }
}

@Composable
fun SettingsScreen(
    prefs: Prefs,
    onTestVoice: (Float) -> Unit,
    onBack: () -> Unit,
    versionName: String,
    updateStatus: String,
    updateAvailable: Boolean,
    onCheckUpdate: () -> Unit,
    onUpdate: () -> Unit,
    onLoadCarDevices: ((List<Pair<String, String>>) -> Unit) -> Unit,
    overlayGranted: Boolean,
    onRequestOverlay: () -> Unit,
    onHandsFreeChanged: () -> Unit,
) {
    var provider by remember { mutableStateOf(prefs.provider) }
    var aiOn by remember { mutableStateOf(prefs.aiEnabled) }
    var rate by remember { mutableStateOf(prefs.speechRate) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה") }
            Text("הגדרות", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))

        Text("פקודות מובנות – תמיד פעילות, בלי אינטרנט", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(LocalCommands.HELP, fontSize = 14.sp, color = Color.LightGray)
        Spacer(Modifier.height(16.dp))
        HebrewSpeechSettings()
        Spacer(Modifier.height(16.dp))

        HandsFreeSettings(prefs, onLoadCarDevices, overlayGranted, onRequestOverlay, onHandsFreeChanged)
        Spacer(Modifier.height(24.dp))

        MusicSettings(prefs)
        Spacer(Modifier.height(24.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("בינה מלאכותית לשאלות חופשיות", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(checked = aiOn, onCheckedChange = { aiOn = it; prefs.aiEnabled = it })
        }
        Text("רק כשאין פקודה מובנית מתאימה, ויש אינטרנט.", fontSize = 14.sp, color = Color.LightGray)
        Spacer(Modifier.height(8.dp))

        if (aiOn) {
        Text("מי עונה?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Choice("Gemini – חינם (מומלץ)", provider == Prefs.GEMINI) { provider = Prefs.GEMINI; prefs.provider = Prefs.GEMINI }
        Choice("Claude – בתשלום לפי שימוש", provider == Prefs.CLAUDE) { provider = Prefs.CLAUDE; prefs.provider = Prefs.CLAUDE }
        Spacer(Modifier.height(16.dp))

        if (provider == Prefs.GEMINI) {
            KeyAndModel(
                title = "מפתח Gemini API",
                hint = "aistudio.google.com ← Get API key ← Create API key.\n" +
                    "חינם כל עוד לא מחברים חשבון חיוב (Billing). נשמר רק בטלפון.",
                placeholder = "AIza…",
                initialKey = prefs.geminiKey,
                onKey = { prefs.geminiKey = it },
                models = Prefs.GEMINI_MODELS,
                initialModel = prefs.geminiModel,
                onModel = { prefs.geminiModel = it },
            )
        } else {
            KeyAndModel(
                title = "מפתח Claude API",
                hint = "console.anthropic.com ← API Keys. כל שאלה עולה כסף. נשמר רק בטלפון.",
                placeholder = "sk-ant-…",
                initialKey = prefs.claudeKey,
                onKey = { prefs.claudeKey = it },
                models = Prefs.CLAUDE_MODELS,
                initialModel = prefs.claudeModel,
                onModel = { prefs.claudeModel = it },
            )
        }
        }

        Spacer(Modifier.height(16.dp))
        Text("מהירות דיבור: ${"%.1f".format(rate)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Slider(
            value = rate,
            onValueChange = { rate = it },
            onValueChangeFinished = { prefs.speechRate = rate },
            valueRange = 0.6f..1.6f,
        )
        OutlinedButton(onClick = { onTestVoice(rate) }) { Text("🔊 בדיקת קול") }

        Spacer(Modifier.height(24.dp))
        Text("עדכונים", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("גרסה מותקנת: $versionName", fontSize = 16.sp, color = Color.LightGray)
        if (updateStatus.isNotBlank()) Text(updateStatus, fontSize = 16.sp)
        Row {
            OutlinedButton(onClick = onCheckUpdate) { Text("בדוק עדכון") }
            if (updateAvailable) {
                Spacer(Modifier.width(8.dp))
                Button(onClick = onUpdate) { Text("עדכן עכשיו") }
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("סיום", fontSize = 20.sp)
        }
    }
}

/** ידיים חופשיות: רכב בבלוטוס, "היי נהג", שיחה רציפה, כפתורים בהגה, כפתור ענק */
@Composable
private fun HandsFreeSettings(
    prefs: Prefs,
    onLoadCarDevices: ((List<Pair<String, String>>) -> Unit) -> Unit,
    overlayGranted: Boolean,
    onRequestOverlay: () -> Unit,
    onChanged: () -> Unit,
) {
    var cars by remember { mutableStateOf(prefs.carDevices) }
    var devices by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var wake by remember { mutableStateOf(prefs.wakeWord) }
    var follow by remember { mutableStateOf(prefs.followUpSeconds.toFloat()) }
    var media by remember { mutableStateOf(prefs.mediaButton) }
    var giant by remember { mutableStateOf(prefs.giantButton) }

    Text("🚗 ידיים חופשיות", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))

    Text("הרכב שלי (בלוטוס)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(
        "כשהטלפון מתחבר לבלוטוס של הרכב – נהג נדלק לבד ומקשיב. כשמתנתק – נכבה.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Text(
        if (cars.isEmpty()) "לא נבחר רכב" else "נבחרו ${cars.size} מכשירים",
        fontSize = 16.sp,
    )
    OutlinedButton(onClick = { onLoadCarDevices { devices = it } }) { Text("בחר רכב מהרשימה") }
    devices?.let { list ->
        if (list.isEmpty()) {
            Text("לא נמצאו מכשירים. הפעל בלוטוס, התחבר לרכב פעם אחת ונסה שוב.", fontSize = 14.sp, color = ErrorRed)
        }
        list.forEach { (address, name) ->
            val checked = address in cars
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        cars = if (checked) cars - address else cars + address
                        prefs.carDevices = cars
                    },
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                Text(name, fontSize = 16.sp)
            }
        }
    }
    if (overlayGranted) {
        Text("✅ נהג יכול להיפתח לבד כשמתחברים לרכב", fontSize = 14.sp, color = Color.LightGray)
    } else {
        Text(
            "כדי שנהג ייפתח לבד בלי לגעת – צריך לאשר פעם אחת 'הצגה מעל אפליקציות אחרות'. " +
                "בלי זה תופיע התראה 'לחץ להפעלה'.",
            fontSize = 14.sp, color = Color.LightGray,
        )
        OutlinedButton(onClick = onRequestOverlay) { Text("אשר הצגה מעל אפליקציות") }
    }
    Spacer(Modifier.height(12.dp))

    SwitchRow("מילת הפעלה \"היי נהג\"", wake) { wake = it; prefs.wakeWord = it; onChanged() }
    Text(
        "פועלת במצב נהיגה. נהג ישן ומתעורר רק כשאומרים \"היי נהג\" – כל דיבור אחר (רדיו, נוסעים) לא מעיר אותו. " +
            "אפשר גם בבת אחת: \"היי נהג, מה השעה\". רוצה שקט מלא? כבה, והפעל בכפתור בהגה או במסך.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(12.dp))

    val sec = follow.toInt()
    Text(
        if (sec == 0) "שיחה רציפה: כבויה" else "שיחה רציפה: מקשיב עוד $sec שניות אחרי כל תשובה",
        fontSize = 18.sp, fontWeight = FontWeight.Bold,
    )
    Slider(
        value = follow,
        onValueChange = { follow = it.toInt().toFloat() },
        onValueChangeFinished = { prefs.followUpSeconds = follow.toInt() },
        valueRange = 0f..12f,
        steps = 11,
    )
    Text(
        "כבוי (מומלץ) = אחרי כל תשובה נהג חוזר לישון עד \"היי נהג\". " +
            "דלוק = ממשיך להקשיב כמה שניות לשאלה נוספת. אמור \"תודה\" או \"זהו\" כדי לסיים.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(12.dp))

    SwitchRow("כפתור Play/Pause בהגה מפעיל את נהג", media) { media = it; prefs.mediaButton = it; onChanged() }
    Text(
        "במצב נהיגה, כשלא מתנגנת מוזיקה. כפתור הקול (🎤) בהגה עובד תמיד: " +
            "בפעם הראשונה הטלפון ישאל באיזו אפליקציה – בחר 'נהג' ← 'תמיד'.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(12.dp))

    SwitchRow("כפתור ענק – כל המסך לוחץ", giant) { giant = it; prefs.giantButton = it; onChanged() }
}

/** בחירת אפליקציית מוזיקה + הפעלה אוטומטית ברכב */
@Composable
private fun MusicSettings(prefs: Prefs) {
    val context = LocalContext.current
    var app by remember { mutableStateOf(prefs.musicApp) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var auto by remember { mutableStateOf(prefs.musicAutoplay) }

    Text("🎵 מוזיקה", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text(
        if (app.isBlank()) "לא נבחרה אפליקציה" else "האפליקציה שלי: ${Music.label(context, app)}",
        fontSize = 16.sp,
    )
    Row {
        OutlinedButton(onClick = { apps = Music.musicApps(context) }) { Text("בחר אפליקציית מוזיקה") }
        if (apps != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { apps = Music.allApps(context) }) { Text("הצג הכול") }
        }
    }
    apps?.let { list ->
        if (list.isEmpty()) Text("לא נמצאו אפליקציות מוזיקה. לחץ 'הצג הכול'.", fontSize = 14.sp, color = ErrorRed)
        list.forEach { (pkg, name) ->
            Choice(name, app == pkg) {
                app = pkg
                prefs.musicApp = pkg
                apps = null
            }
        }
    }
    Text(
        "אומרים: \"תפעיל מוזיקה\", \"נגן עומר אדם\", \"שיר הבא\", \"שיר קודם\", " +
            "\"עצור מוזיקה\", \"תגביר\", \"תנמיך\". חינם, בלי להתחבר לחשבון.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(8.dp))
    SwitchRow("להפעיל מוזיקה כשמתחברים לרכב", auto) { auto = it; prefs.musicAutoplay = it }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Choice(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(title, fontSize = 16.sp)
    }
}

/** שדה מפתח + בחירת מודל. key() מבטיח מצב נפרד לכל ספק כשמחליפים. */
@Composable
private fun KeyAndModel(
    title: String,
    hint: String,
    placeholder: String,
    initialKey: String,
    onKey: (String) -> Unit,
    models: List<Pair<String, String>>,
    initialModel: String,
    onModel: (String) -> Unit,
) = key(title) {
    var apiKey by remember { mutableStateOf(initialKey) }
    var showKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(initialModel) }

    Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(hint, fontSize = 14.sp, color = Color.LightGray)
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = apiKey,
        onValueChange = { apiKey = it; onKey(it) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "הסתר מפתח" else "הצג מפתח") }

    Spacer(Modifier.height(8.dp))
    Text("מודל", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    models.forEach { (id, name) ->
        Choice(name, model == id) { model = id; onModel(id) }
    }
    OutlinedTextField(
        value = model,
        onValueChange = { model = it; onModel(it) },
        label = { Text("שם מודל (אפשר לשנות ידנית)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun HebrewSpeechSettings() {
    val ctx = LocalContext.current
    val hasGoogle = remember { HebrewSpeech.hasGoogle(ctx) }
    val found = remember { HebrewSpeech.describeServices(ctx) }
    var msg by remember { mutableStateOf("") }
    Text("🎤 זיהוי דיבור בעברית", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    if (hasGoogle) {
        Text("✓ משתמש בזיהוי של Google (תומך בעברית)", fontSize = 14.sp, color = Color(0xFF81C784))
    } else {
        Text(
            "⚠️ לא נמצא זיהוי דיבור של Google – בלעדיו אין עברית. התקן את \"שירותי דיבור של Google\" " +
                "(Speech Services by Google), ואז סגור ופתח את נהג:",
            fontSize = 14.sp, color = Color(0xFFFFB74D),
        )
        OutlinedButton(onClick = { HebrewSpeech.openGoogleInStore(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("התקן שירותי דיבור של Google")
        }
    }
    Text("נמצא בטלפון: $found", fontSize = 13.sp, color = Color.LightGray)
    Button(
        onClick = {
            msg = if (HebrewSpeech.requestDownload(ctx)) {
                "ביקשתי מהטלפון להוריד עברית. אם מופיע חלון – אשר. ההורדה ממשיכה ברקע."
            } else {
                HebrewSpeech.openVoiceSettings(ctx)
                "פתחתי את הגדרות הקול: זיהוי דיבור אופליין ← כל השפות ← עברית ← הורד."
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("⬇️ הורד עברית לזיהוי דיבור") }
    OutlinedButton(onClick = { HebrewSpeech.openVoiceSettings(ctx) }, modifier = Modifier.fillMaxWidth()) {
        Text("פתח הגדרות קול של Google")
    }
    if (msg.isNotBlank()) Text(msg, fontSize = 14.sp, color = Color.LightGray)
    Text(
        "אם עדיין לא מזהה עברית: הגדרות הטלפון ← Google ← שירותים לחיפוש, Assistant וקול ← קול ← " +
            "שפות ← סמן עברית; ושם גם זיהוי דיבור אופליין ← עברית ← הורד.",
        fontSize = 13.sp, color = Color.LightGray,
    )
}
