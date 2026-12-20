package com.nahag.app

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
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

// ───────────── דשבורד נהיגה: ניווט / וואטסאפ / מוזיקה + סרגל קול ─────────────

private val BgTop = Color(0xFF0A0A0F)
private val BgBottom = Color(0xFF101016)
private val Glass = Color(0x14FFFFFF)
private val GlassStrong = Color(0x1FFFFFFF)
private val GlassBorder = Color(0x26FFFFFF)
private val SubText = Color(0xFF9AA7C7)

private val NavAccent = Color(0xFFD9B77E) // זהב
private val NavDeep = Color(0xFF1A160F)
private val ChatAccent = Color(0xFFE3C99A) // שמפניה
private val ChatDeep = Color(0xFF17140F)
private val MusicAccent = Color(0xFFD9A98C) // זהב ורוד
private val MusicDeep = Color(0xFF181210)

private data class OrbPalette(val a: Color, val b: Color)

private fun paletteFor(s: VoiceState) = when (s) {
    VoiceState.IDLE -> OrbPalette(Color(0xFF4FC3F7), Color(0xFF6C63FF))
    VoiceState.LISTENING -> OrbPalette(Color(0xFF00E5A0), Color(0xFF00B8D4))
    VoiceState.THINKING -> OrbPalette(Color(0xFFFFC857), Color(0xFFFF7A3D))
    VoiceState.SPEAKING -> OrbPalette(Color(0xFFFF5C8A), Color(0xFFB08A4E))
}

/** כל הפעולות של הדשבורד (מומשו ב-MainActivity) */
class DashActions(
    val onMainButton: () -> Unit,
    val onNewConversation: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onToggleDrive: () -> Unit,
    val onUpdate: () -> Unit,
    val onNavHome: () -> Unit,
    val onNavWork: () -> Unit,
    val onOpenNav: () -> Unit,
    val onReadMessage: (ChatMsg) -> Unit,
    val onReplyMessage: (ChatMsg) -> Unit,
    val onOpenChat: (ChatMsg) -> Unit,
    val onMedia: (Music.Action) -> Unit,
    val onGrantAccess: () -> Unit,
    val onAppInfo: () -> Unit,
    val onDismissVoice: () -> Unit,
    val onAsk: (String) -> Unit,
    val onConnectCalendar: () -> Unit,
    val onOpenLists: (ListKind) -> Unit = {},
    val onOpenTasks: () -> Unit = {},
    val onOpenDay: () -> Unit = {},
    val onOpenBranch: () -> Unit = {},
    val onMorning: () -> Unit = {},
    val onMessageFavorite: (Favorite) -> Unit = {},
)

@Composable
fun MainScreen(
    state: VoiceState,
    status: String,
    heard: String,
    answer: String,
    error: String?,
    modeLabel: String,
    updateBanner: String?,
    driveMode: Boolean,
    wakeWordOn: Boolean,
    wakeStatus: String,
    giant: Boolean,
    hasAccess: Boolean,
    a: DashActions,
) {
    if (Hud.on) HudScreen(state, a.onMainButton)
    else MainScreenBody(state, status, heard, answer, error, modeLabel, updateBanner, driveMode, wakeWordOn, wakeStatus, giant, hasAccess, a)
}

@Composable
private fun MainScreenBody(
    state: VoiceState,
    status: String,
    heard: String,
    answer: String,
    error: String?,
    modeLabel: String,
    updateBanner: String?,
    driveMode: Boolean,
    wakeWordOn: Boolean,
    wakeStatus: String,
    giant: Boolean,
    hasAccess: Boolean,
    a: DashActions,
) {
    val glow by animateColorAsState(if (state == VoiceState.IDLE) Color(0xFFD9B77E) else Color(0xFFF0D9A8), tween(600), label = "glow")
    val title = when (state) {
        VoiceState.IDLE -> "לחץ ודבר"
        VoiceState.LISTENING -> status.ifBlank { "מקשיב…" }
        VoiceState.THINKING -> status.ifBlank { "חושב…" }
        VoiceState.SPEAKING -> "מדבר"
    }
    val hint = when (state) {
        VoiceState.IDLE -> if (driveMode && wakeWordOn) "או \"היי עוזי\"" else "המיקרופון כבוי"
        VoiceState.LISTENING -> "לחץ כדי לסיים"
        VoiceState.THINKING -> "לחץ כדי לבטל"
        VoiceState.SPEAKING -> "לחץ כדי לעצור"
    }

    // אחרי תשובה – החלון הקולי נשאר עוד כמה שניות
    var linger by remember { mutableStateOf(false) }
    LaunchedEffect(state, answer, error) {
        if (state == VoiceState.IDLE && (answer.isNotBlank() || error != null)) {
            linger = true
            delay(7_000)
            linger = false
        } else {
            linger = false
        }
    }
    val voiceOpen = !giant && (state != VoiceState.IDLE || linger)
    val incoming = Live.incoming
    LaunchedEffect(incoming) {
        if (incoming != null) {
            delay(25_000)
            if (Live.incoming === incoming) Live.incoming = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
            .then(if (giant) Modifier.clickable(onClick = a.onMainButton) else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.12f), Color.Transparent), radius = 1400f)),
        )
        HudGridStatic()
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
            val landscape = maxWidth > maxHeight
            Column(Modifier.fillMaxSize()) {
                if (!landscape) ClockHeader(modeLabel, driveMode, wakeStatus)
                if (updateBanner != null) {
                    Spacer(Modifier.height(8.dp))
                    UpdateBanner(updateBanner, a.onUpdate)
                }
                Spacer(Modifier.height(10.dp))
                when {
                    giant -> VoiceCard(
                        state, title, hint, heard, answer, error, glow, a.onMainButton,
                        orbSize = 300.dp,
                        modifier = Modifier.weight(1f),
                    )
                    landscape -> Row(Modifier.weight(1f)) {
                        NavCard(a, Modifier.weight(1f).fillMaxHeight())
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ChatCard(hasAccess, a, Modifier.weight(1f))
                            Spacer(Modifier.height(10.dp))
                            MusicCard(hasAccess, a, Modifier.weight(1f))
                        }
                    }
                    else -> {
                        NavCard(a, Modifier.weight(0.35f))
                        Spacer(Modifier.height(10.dp))
                        ChatCard(hasAccess, a, Modifier.weight(0.33f))
                        Spacer(Modifier.height(10.dp))
                        MusicCard(hasAccess, a, Modifier.weight(0.27f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                VoiceBar(state, title, hint, driveMode, a)
            }
        }

        // חלון קולי – עולה מלמטה כשמדברים עם עוזי
        AnimatedVisibility(
            visible = voiceOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            VoiceSheet(state, title, hint, heard, answer, error, glow, a) { linger = false }
        }

        // הודעה חדשה – "השמע / השב / התעלם"
        AnimatedVisibility(
            visible = incoming != null && !voiceOpen && !giant,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            incoming?.let { IncomingSheet(it, a) }
        }
    }
}

// ---------- כרטיסים ----------

@Composable
private fun DashCard(
    accent: Color,
    deep: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxWidth()
            .hudCorners(accent)
            .clip(shape)
            .background(Brush.linearGradient(listOf(deep, Color(0xFF0D0D12))))
            .border(1.dp, accent.copy(alpha = 0.28f), shape)
            .padding(14.dp),
        content = content,
    )
}

@Composable
private fun CardHeader(emoji: String, title: String, accent: Color, badge: Int = 0, extra: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = accent, letterSpacing = 1.sp)
        if (badge > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                if (badge > 99) "99+" else badge.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = Color.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent)
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (extra.isNotBlank()) Text(extra, fontSize = 13.sp, color = SubText, maxLines = 1)
    }
}

/** כפתור פעולה גדול – נוח ללחיצה בנהיגה */
@Composable
private fun BigAction(
    emoji: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(
                if (strong) Brush.linearGradient(listOf(Color(0xFFF0D9A8), accent, Color(0xFFB08A4E)))
                else Brush.linearGradient(listOf(accent.copy(alpha = 0.10f), accent.copy(alpha = 0.04f)))
            )
            .border(1.dp, accent.copy(alpha = if (strong) 0.0f else 0.4f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (emoji.isNotEmpty()) {
            Text(emoji, fontSize = 17.sp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (strong) Color(0xFF0A0A0F) else Color.White,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun NavCard(a: DashActions, modifier: Modifier = Modifier) {
    val nav = Live.nav
    val ctx = LocalContext.current
    val savedApp = remember { NavigationManager.lastProvider(ctx) }
    val navApp = NavigationManager.selected.value ?: savedApp
    DashCard(NavAccent, NavDeep, modifier) {
        CardHeader(
            "🧭", "ניווט", NavAccent,
            extra = when (nav?.pkg) {
                "com.waze" -> "Waze"
                "com.google.android.apps.maps" -> "Google Maps"
                else -> ""
            },
        )
        if (nav != null) {
            val turn = remember(nav) { NavText.parse(nav) }
            // פנייה הבאה – בסגנון Android Auto: חץ גדול, מרחק, הוראה, רחוב
            Row(
                Modifier.weight(1f).fillMaxWidth().clickable(onClick = a.onOpenNav),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .fillMaxHeight(0.9f)
                        .aspectRatio(1f, matchHeightConstraintsFirst = true)
                        .widthIn(max = 128.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Brush.linearGradient(listOf(NavAccent.copy(alpha = 0.28f), NavAccent.copy(alpha = 0.08f))))
                        .border(1.dp, NavAccent.copy(alpha = 0.45f), RoundedCornerShape(26.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = nav.arrow
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), contentDescription = "כיוון", modifier = Modifier.fillMaxSize(0.78f))
                    } else {
                        ArrowGlyph(Modifier.fillMaxSize(0.6f), NavAccent)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (turn.distance.isNotBlank()) {
                        Text(turn.distance, fontSize = 38.sp, fontWeight = FontWeight.Bold, color = NavAccent, maxLines = 1, lineHeight = 40.sp)
                    }
                    Text(
                        turn.instruction.ifBlank { "בניווט" },
                        fontSize = if (turn.distance.isBlank()) 28.sp else 21.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 2, lineHeight = if (turn.distance.isBlank()) 32.sp else 25.sp, overflow = TextOverflow.Ellipsis,
                    )
                    if (turn.street.isNotBlank()) {
                        Text(turn.street, fontSize = 16.sp, color = Color(0xFFCFC8BA), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // הגעה / זמן שנותר
            if (turn.eta != null || turn.remain.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NavAccent.copy(alpha = 0.08f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (turn.eta != null) {
                        Text("הגעה ", fontSize = 14.sp, color = SubText)
                        Text(turn.eta, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    if (turn.remain.isNotBlank()) {
                        Text(turn.remain, fontSize = 16.sp, color = NavAccent, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                BigAction("🗺️", "פתח מפה", NavAccent, Modifier.weight(1f), onClick = a.onOpenNav)
                Spacer(Modifier.width(10.dp))
                BigAction("🏠", "הביתה", NavAccent, Modifier.weight(1f), onClick = a.onNavHome)
            }
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArrowGlyph(Modifier.size(44.dp), NavAccent.copy(alpha = 0.7f))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("לאן נוסעים?", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("אמור \"נווט ל…\" או בחר יעד", fontSize = 15.sp, color = SubText)
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                BigAction("🏠", "הביתה", NavAccent, Modifier.weight(1f), strong = true, onClick = a.onNavHome)
                Spacer(Modifier.width(10.dp))
                BigAction("💼", "לעבודה", NavAccent, Modifier.weight(1f), onClick = a.onNavWork)
                Spacer(Modifier.width(10.dp))
                BigAction("", navApp.shortLabel, NavAccent, Modifier.weight(0.8f), onClick = a.onOpenNav)
            }
        }
    }
}

@Composable
private fun ChatCard(hasAccess: Boolean, a: DashActions, modifier: Modifier = Modifier) {
    val latest = Live.messages.firstOrNull()
    val ctx = LocalContext.current
    val favs = remember { Favorites.all(ctx) }
    DashCard(ChatAccent, ChatDeep, modifier) {
        CardHeader(
            "💬", "הודעות", ChatAccent, badge = if (hasAccess) Live.unread else 0,
            extra = latest?.let { Messages.label(it.pkg) }.orEmpty(),
        )
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            when {
                !hasAccess -> {
                    Text("כדי לראות הודעות, מוזיקה וניווט", fontSize = 17.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("צריך לאשר לעוזי גישה להתראות (פעם אחת)", fontSize = 14.sp, color = SubText)
                }
                latest == null && favs.isNotEmpty() -> {
                    Text("אין הודעות חדשות", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("⭐ לחץ על מועדף ואמור מה לכתוב", fontSize = 14.sp, color = SubText)
                }
                latest == null -> {
                    Text("אין הודעות חדשות", fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("כשתגיע הודעה – אפשר לשמוע ולענות בקול", fontSize = 14.sp, color = SubText)
                }
                else -> {
                    Text(
                        latest.sender, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { a.onOpenChat(latest) },
                    )
                    Text(latest.text, fontSize = 16.sp, color = Color(0xFFCDEBDD), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            when {
                !hasAccess -> {
                    BigAction("🔓", "אשר גישה", ChatAccent, Modifier.weight(1f), strong = true, onClick = a.onGrantAccess)
                    Spacer(Modifier.width(10.dp))
                    BigAction("⚙️", "לא נותן לאשר?", ChatAccent, Modifier.weight(1f), onClick = a.onAppInfo)
                }
                latest == null && favs.isNotEmpty() -> {
                    favs.take(3).forEachIndexed { i, f ->
                        if (i > 0) Spacer(Modifier.width(8.dp))
                        BigAction("⭐", f.label, ChatAccent, Modifier.weight(1f), strong = i == 0) { a.onMessageFavorite(f) }
                    }
                }
                latest != null && Live.messages.size > 1 -> {
                    BigAction("📋", "מה פספסתי", ChatAccent, Modifier.weight(1f), strong = true) { a.onAsk("מה פספסתי") }
                    Spacer(Modifier.width(10.dp))
                    BigAction("🎤", "השב קולית", ChatAccent, Modifier.weight(1f)) { a.onReplyMessage(latest) }
                }
                latest != null -> {
                    BigAction("🔊", "הקרא", ChatAccent, Modifier.weight(1f), strong = true) { a.onReadMessage(latest) }
                    Spacer(Modifier.width(10.dp))
                    BigAction("🎤", "השב קולית", ChatAccent, Modifier.weight(1f)) { a.onReplyMessage(latest) }
                }
            }
        }
    }
}

@Composable
private fun MusicCard(hasAccess: Boolean, a: DashActions, modifier: Modifier = Modifier) {
    val track = Live.track
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(track) {
        while (track?.playing == true) {
            delay(500)
            tick++
        }
    }
    val pos = remember(track, tick) { track?.positionNow() ?: 0L }
    val dur = track?.durationMs ?: 0L

    DashCard(MusicAccent, MusicDeep, modifier) {
        CardHeader("🎵", "מוזיקה", MusicAccent)
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MusicAccent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                val art = track?.art
                if (art != null) {
                    Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Text("🎵", fontSize = 22.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track?.title?.ifBlank { null } ?: "לא מתנגן כלום",
                    fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist?.ifBlank { null } ?: if (hasAccess) "לחץ ▶ כדי לנגן" else "אשר גישה להתראות כדי לראות את השיר",
                    fontSize = 14.sp, color = Color(0xFFE7C6E2), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column {
                if (dur > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x33FFFFFF)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(Brush.horizontalGradient(listOf(MusicAccent, Color(0xFFB08A4E)))),
                        )
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(fmtTime(pos), fontSize = 12.sp, color = SubText)
                        Spacer(Modifier.weight(1f))
                        Text(fmtTime(dur), fontSize = 12.sp, color = SubText)
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MediaButton(56.dp, false, { a.onMedia(Music.Action.PREVIOUS) }) { SkipGlyph(it, forward = false) }
                    val playing = track?.playing == true
                    MediaButton(68.dp, true, { a.onMedia(if (playing) Music.Action.PAUSE else Music.Action.PLAY) }) {
                        if (playing) PauseGlyph(it) else PlayGlyph(it)
                    }
                    MediaButton(56.dp, false, { a.onMedia(Music.Action.NEXT) }) { SkipGlyph(it, forward = true) }
                }
            }
        }
    }
}

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun MediaButton(size: Dp, filled: Boolean, onClick: () -> Unit, glyph: @Composable (Modifier) -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (filled) Brush.linearGradient(listOf(MusicAccent, Color(0xFFB08A4E)))
                else SolidColor(Color(0x22FFFFFF))
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        glyph(Modifier.size(size * 0.38f))
    }
}

@Composable
private fun PlayGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val p = Path().apply {
            moveTo(size.width * 0.18f, 0f)
            lineTo(size.width, size.height / 2)
            lineTo(size.width * 0.18f, size.height)
            close()
        }
        drawPath(p, Color.White)
    }
}

@Composable
private fun PauseGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val bw = size.width * 0.32f
        val r = CornerRadius(bw / 3, bw / 3)
        drawRoundRect(Color.White, Offset(size.width * 0.06f, 0f), Size(bw, size.height), r)
        drawRoundRect(Color.White, Offset(size.width * 0.62f, 0f), Size(bw, size.height), r)
    }
}

@Composable
private fun SkipGlyph(modifier: Modifier, forward: Boolean) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bar = w * 0.16f
        val p = Path()
        if (forward) {
            p.moveTo(0f, 0f); p.lineTo(w - bar, h / 2); p.lineTo(0f, h); p.close()
            drawRoundRect(Color.White, Offset(w - bar, 0f), Size(bar, h), CornerRadius(bar / 3, bar / 3))
        } else {
            p.moveTo(w, 0f); p.lineTo(bar, h / 2); p.lineTo(w, h); p.close()
            drawRoundRect(Color.White, Offset(0f, 0f), Size(bar, h), CornerRadius(bar / 3, bar / 3))
        }
        drawPath(p, Color.White)
    }
}

/** חץ ניווט כללי (כשאין חץ מהאפליקציה) */
@Composable
private fun ArrowGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w / 2, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.66f, h * 0.5f)
            lineTo(w * 0.66f, h)
            lineTo(w * 0.34f, h)
            lineTo(w * 0.34f, h * 0.5f)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(p, color)
    }
}

// ---------- סרגל קול תחתון + חלונות ----------

@Composable
private fun VoiceBar(state: VoiceState, title: String, hint: String, driveMode: Boolean, a: DashActions) {
    val shape = RoundedCornerShape(30.dp)
    val pal = paletteFor(state)
    val c1 by animateColorAsState(pal.a, tween(400), label = "barA")
    val c2 by animateColorAsState(pal.b, tween(400), label = "barB")
    Row(
        Modifier
            .fillMaxWidth()
            .height(80.dp)
            .clip(shape)
            .background(Color(0x0DFFFFFF))
            .border(1.dp, Color(0x33D9B77E), shape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GoldOrb(state, 72.dp, a.onMainButton)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).clickable(onClick = a.onMainButton)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            Text(hint, fontSize = 13.sp, color = SubText, maxLines = 1)
        }
        Box(
            Modifier
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(if (driveMode) Color(0x26D9B77E) else Glass)
                .border(1.dp, if (driveMode) Color(0xB3D9B77E) else GlassBorder, RoundedCornerShape(26.dp))
                .clickable(onClick = a.onToggleDrive)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🚗", fontSize = 20.sp)
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (driveMode) Color(0xFFD9B77E) else Color(0xFF55607A)),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(1.dp, Color(0x55D9B77E), CircleShape)
                .clickable { Hud.on = true },
            contentAlignment = Alignment.Center,
        ) { Text("🪟", fontSize = 18.sp) }
        Spacer(Modifier.width(8.dp))
        DockIcon(Icons.Filled.Settings, "הגדרות", a.onOpenSettings)
    }
}

@Composable
private fun SheetFrame(accent: Color, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xF70C0C11))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .navigationBarsPadding()
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
private fun VoiceSheet(
    state: VoiceState,
    title: String,
    hint: String,
    heard: String,
    answer: String,
    error: String?,
    glow: Color,
    a: DashActions,
    onClosed: () -> Unit,
) {
    SheetFrame(glow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("עוזי", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = glow)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = a.onNewConversation) {
                Icon(Icons.Filled.Refresh, contentDescription = "שיחה חדשה", tint = SubText)
            }
            TextButton(onClick = { a.onDismissVoice(); onClosed() }) { Text("סגור", fontSize = 16.sp) }
        }
        GoldOrb(state, 190.dp, a.onMainButton)
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
        Text(hint, fontSize = 14.sp, color = SubText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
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
                    "⚠️ $error", fontSize = 16.sp, color = Color(0xFFFFB4A8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x33FF5252))
                        .padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun IncomingSheet(m: ChatMsg, a: DashActions) {
    SheetFrame(ChatAccent) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("💬 הודעה חדשה ב${Messages.label(m.pkg)}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ChatAccent)
            Spacer(Modifier.weight(1f))
            if (Live.unread > 1) Text("${Live.unread} שלא נקראו", fontSize = 13.sp, color = SubText)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            m.sender, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
        Text(
            m.text, fontSize = 17.sp, color = Color(0xFFCDEBDD), maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            BigAction("🔊", "השמע", ChatAccent, Modifier.weight(1f), strong = true) {
                Live.incoming = null
                a.onReadMessage(m)
            }
            Spacer(Modifier.width(10.dp))
            BigAction("🎤", "השב", ChatAccent, Modifier.weight(1f)) {
                Live.incoming = null
                a.onReplyMessage(m)
            }
        }
        Spacer(Modifier.height(10.dp))
        BigAction("✕", "התעלם", Color(0xFF8A94B2), Modifier.fillMaxWidth()) { Live.incoming = null }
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
            Text(time, fontSize = 36.sp, fontWeight = FontWeight.Light, color = Color.White, lineHeight = 40.sp)
            Text(date, fontSize = 14.sp, color = Color(0xFFD9B77E), letterSpacing = 0.5.sp)
            if (driveMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(HoloCyan))
                    Spacer(Modifier.width(6.dp))
                    Text("כל המערכות פועלות", fontSize = 12.sp, color = HoloCyan.copy(alpha = 0.85f), letterSpacing = 1.sp)
                }
            }
        }
        if (driveMode) {
            val awake = wakeStatus.contains("ישן") || wakeStatus.isBlank()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (wakeStatus.startsWith("⚠️")) Color(0xFFFF8A80) else Color(0xFFD9B77E)),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        wakeStatus.startsWith("⚠️") -> wakeStatus.removePrefix("⚠️").trim()
                        wakeStatus.contains("בשיחה") -> "בשיחה"
                        awake -> "\"היי עוזי\""
                        else -> wakeStatus
                    },
                    fontSize = 13.sp, color = Color(0xFFD9B77E), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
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
        GoldOrb(state, orbSize, onMainButton)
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
private fun Bubble(text: String, fromUser: Boolean, accent: Color, modifier: Modifier = Modifier, compact: Boolean = false) {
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
        Text(if (fromUser) "אתה" else "עוזי", fontSize = 12.sp, color = if (fromUser) SubText else accent, fontWeight = FontWeight.Bold)
        Text(
            text,
            fontSize = if (compact) 16.sp else if (fromUser) 17.sp else 21.sp,
            color = Color.White,
            lineHeight = if (compact) 23.sp else if (fromUser) 22.sp else 28.sp,
        )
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



// ───────────── מצב עוזר יומי ─────────────

private val DayAccent = Color(0xFF8B7CFF)
private val DayWarm = Color(0xFFFFB86B)

private fun greeting(hour: Int) = when (hour) {
    in 5..11 -> "בוקר טוב" to "☀️"
    in 12..16 -> "צהריים טובים" to "🌤️"
    in 17..20 -> "ערב טוב" to "🌆"
    else -> "לילה טוב" to "🌙"
}

@Composable
fun DailyScreen(
    state: VoiceState,
    status: String,
    heard: String,
    answer: String,
    error: String?,
    history: List<Pair<String, String>>,
    modeLabel: String,
    updateBanner: String?,
    hasAccess: Boolean,
    hasCalendar: Boolean,
    a: DashActions,
) {
    // בלי return מוקדם בתוך פונקציה ענקית – גרם ל-VerifyError (build-52). עטיפה קטנה + גוף נפרד.
    val ctx = LocalContext.current
    if (Glasses.screenMode && !DiagLog.safeMode(ctx)) GlassesHud(onExit = { Glasses.screenMode = false })
    else DailyScreenBody(state, status, heard, answer, error, history, modeLabel, updateBanner, hasAccess, hasCalendar, a)
}

@Composable
private fun DailyScreenBody(
    state: VoiceState,
    status: String,
    heard: String,
    answer: String,
    error: String?,
    history: List<Pair<String, String>>,
    modeLabel: String,
    updateBanner: String?,
    hasAccess: Boolean,
    hasCalendar: Boolean,
    a: DashActions,
) {
    val ctxS = LocalContext.current
    val now = rememberNow()
    val cal = remember(now) { java.util.Calendar.getInstance().apply { time = now } }
    val (hello, _) = greeting(cal.get(java.util.Calendar.HOUR_OF_DAY))
    val date = remember(now) { SimpleDateFormat("EEEE · d בMMMM", Locale("he", "IL")).format(now) }
    val busy = state != VoiceState.IDLE
    val wake = Assistant.get(androidx.compose.ui.platform.LocalContext.current).wakeStatus
    val title = when (state) {
        VoiceState.IDLE -> if (wake.contains("ישן")) "אמור \"היי עוזי\" או לחץ על הכדור" else "במה אפשר לעזור?"
        VoiceState.LISTENING -> status.ifBlank { "מקשיב…" }
        VoiceState.THINKING -> status.ifBlank { "חושב…" }
        VoiceState.SPEAKING -> "מדבר…"
    }
    var typed by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(history.size, heard, state) {
        if (history.isNotEmpty() || busy) scroll.animateScrollTo(scroll.maxValue)
    }
    fun send() {
        if (typed.isNotBlank()) { a.onAsk(typed.trim()); typed = "" }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(LuxInk, Color(0xFF111118), Color(0xFF0C0C12)))),
    ) {
        // זוהר זהב עדין למעלה + רשת HUD וטבעות מסתובבות ברקע
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.07f), Color.Transparent), center = Offset(900f, 0f), radius = 1100f)),
        )
        val safe = remember { DiagLog.safeMode(ctxS) }
        if (!safe) HudBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            // 1. כותרת קומפקטית: ברכה, תאריך, סטטוס מערכות, נהיגה/הגדרות
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val ctxH = LocalContext.current
                    Text(hello + Persona.addr(ctxH), fontSize = 22.sp, fontWeight = FontWeight.Light, color = Color.White)
                    Text(date, fontSize = 12.sp, color = Gold, letterSpacing = 0.5.sp)
                    SystemsLine(state, title)
                }
                GhostIcon(Icons.Filled.Refresh, "שיחה חדשה", a.onNewConversation)
                Spacer(Modifier.width(8.dp))
                GhostIcon(Icons.Filled.Settings, "הגדרות", a.onOpenSettings)
                Spacer(Modifier.width(8.dp))
                // מעבר למצב נהיגה – עיגול זהב ליד ההגדרות
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Gold.copy(alpha = 0.14f))
                        .border(1.dp, Gold.copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = a.onToggleDrive),
                    contentAlignment = Alignment.Center,
                ) { Text("🚗", fontSize = 18.sp) }
            }
            if (updateBanner != null) {
                Spacer(Modifier.height(10.dp))
                UpdateBanner(updateBanner, a.onUpdate)
            }
            Spacer(Modifier.height(10.dp))

            // מסך אחד בלי גלילה. הגלילה נשארת רק כגיבוי לפונט מערכת גדול מאוד (לא נחתך טקסט).
            val chat = history.isNotEmpty() || busy || error != null
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                if (safe) {
                    CrashBanner()
                    Spacer(Modifier.height(8.dp))
                }
                HomeStatusStrip(now, a)              // 2. שורת סטטוס אחת
                Spacer(Modifier.height(10.dp))
                NextBlockCard(now, hasCalendar, a)   // 3. כרטיס בולט: הבלוק הבא + 8. מתי לצאת
                Spacer(Modifier.height(10.dp))
                PhotoTasksCard(a)                    // משימות תמונה פתוחות (רק אם יש)

                if (!chat) {
                    HomeGrid(now, a)                 // 4. גריד 2x2
                    Spacer(Modifier.height(10.dp))
                    BridgeCards(now, a)              // 6. Muse + 7. תקציב היום
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("שיחה", fontSize = 12.sp, color = LuxMuted, letterSpacing = 1.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        Text(
                            "חזרה למסך הבית", fontSize = 13.sp, color = Gold,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = a.onNewConversation)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    history.takeLast(3).forEach { (q, r) ->
                        Bubble(q, fromUser = true, accent = Gold, modifier = Modifier.align(Alignment.Start), compact = true)
                        Spacer(Modifier.height(6.dp))
                        Bubble(r, fromUser = false, accent = Gold, modifier = Modifier.align(Alignment.End), compact = true)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (busy && heard.isNotBlank() && history.lastOrNull()?.first != heard) {
                        Bubble(heard, fromUser = true, accent = Gold, modifier = Modifier.align(Alignment.Start), compact = true)
                    }
                    if (error != null) {
                        Text("⚠️ $error", fontSize = 15.sp, color = Color(0xFFFFB4A8), modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            // 5. ציפים לפעולות מהירות – רוחב מלא, בלי חיתוך מהצד
            if (!chat) {
                QuickChips(a)
                Spacer(Modifier.height(8.dp))
            }

            // סרגל תחתון: מיקרופון זהב + הקלדה (שליחה זהובה בתוך השדה)
            if (busy) {
                Text(title, fontSize = 14.sp, color = Gold, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GoldOrb(state, 76.dp, a.onMainButton)
                Spacer(Modifier.width(4.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    placeholder = { Text(if (busy) "לחץ על הכדור כדי לעצור" else "במה אפשר לעזור?", color = LuxMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Gold.copy(alpha = 0.7f),
                        unfocusedBorderColor = Gold.copy(alpha = 0.22f),
                        cursorColor = Gold,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0x0AFFFFFF),
                        unfocusedContainerColor = Color(0x0AFFFFFF),
                    ),
                    trailingIcon = {
                        Box(
                            Modifier
                                .padding(end = 6.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(0xFFF0D9A8), Gold, Color(0xFFB08A4E))))
                                .clickable { send() },
                            contentAlignment = Alignment.Center,
                        ) {
                            @Suppress("DEPRECATION")
                            Icon(Icons.Filled.Send, contentDescription = "שלח", tint = LuxInk, modifier = Modifier.size(19.dp))
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ───────────── מסך עתידני: רקע HUD, שורת מערכות, לוח סטטוס, פינות זוהרות ─────────────

/** אחרי קריסה: הודעה + שליחת יומן (מצב בטוח ל-10 דקות) */
@Composable
private fun CrashBanner() {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf(true) }
    if (!shown) return
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color(0x22FF6B5B)).border(1.dp, Color(0x66FF6B5B), shape).padding(14.dp),
    ) {
        Text("⚠️ עוזי קרס – פתחתי במצב בטוח", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(DiagLog.lastCrash(ctx).lines().take(3).joinToString("\n"), fontSize = 11.sp, color = Color(0xFFFFB4A8), maxLines = 3)
        Spacer(Modifier.height(8.dp))
        Row {
            Text(
                "📤 שלח יומן תקלות", fontSize = 15.sp, color = LuxInk, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Gold).clickable { DiagLog.share(ctx) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "סגור", fontSize = 15.sp, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, Hairline, RoundedCornerShape(14.dp))
                    .clickable { DiagLog.clearCrash(ctx); shown = false }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** רשת HUD דקה בלי תנועה – למצב נהיגה (לא מסיח) */
@Composable
private fun HudGridStatic() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 44.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(HoloCyan.copy(alpha = 0.03f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(HoloCyan.copy(alpha = 0.03f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
    }
}

/** רשת דקה + טבעות גדולות מסתובבות בפינה העליונה */
@Composable
private fun HudBackdrop() {
    val inf = rememberInfiniteTransition(label = "bg")
    val rot by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "bgRot")
    Canvas(Modifier.fillMaxSize()) {
        val step = 44.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(HoloCyan.copy(alpha = 0.025f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(HoloCyan.copy(alpha = 0.025f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
        val c = Offset(size.width * 0.12f, size.height * 0.06f)
        listOf(0.30f to 0.10f, 0.40f to 0.07f, 0.52f to 0.05f).forEachIndexed { i, (rf, al) ->
            val rr = size.width * rf
            val dir = if (i % 2 == 0) rot else -rot
            for (k in 0 until 12) {
                drawArc(
                    Gold.copy(alpha = al), dir + k * 30f, if (k % 3 == 0) 18f else 8f, false,
                    topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2), style = Stroke(if (k % 3 == 0) 3f else 1.5f),
                )
            }
        }
    }
}

/** "● כל המערכות פועלות" – נקודה תכלכלה מהבהבת; בזמן פעולה – מה עוזי עושה */
@Composable
private fun SystemsLine(state: VoiceState, title: String) {
    val inf = rememberInfiniteTransition(label = "sys")
    val blink by inf.animateFloat(0.25f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "blink")
    Row(verticalAlignment = Alignment.CenterVertically) {
        // alpha בשלב הציור בלבד – בלי recomposition בכל פריים
        Box(Modifier.size(8.dp).graphicsLayer { alpha = blink }.clip(CircleShape).background(HoloCyan))
        Spacer(Modifier.width(6.dp))
        Text(
            if (state == VoiceState.IDLE) "כל המערכות פועלות · עוזי מוכן" else title,
            fontSize = 12.sp, color = HoloCyan.copy(alpha = 0.85f), letterSpacing = 1.sp, maxLines = 1,
        )
    }
}

/** פינות HUD זוהרות סביב כרטיס */
private fun Modifier.hudCorners(color: Color): Modifier = this.drawWithContent {
    drawContent()
    val l = 18.dp.toPx()
    val w = 2.dp.toPx()
    val c = color.copy(alpha = 0.85f)
    val W = size.width
    val H = size.height
    drawLine(c, Offset(0f, 0f), Offset(l, 0f), w); drawLine(c, Offset(0f, 0f), Offset(0f, l), w)
    drawLine(c, Offset(W, 0f), Offset(W - l, 0f), w); drawLine(c, Offset(W, 0f), Offset(W, l), w)
    drawLine(c, Offset(0f, H), Offset(l, H), w); drawLine(c, Offset(0f, H), Offset(0f, H - l), w)
    drawLine(c, Offset(W, H), Offset(W - l, H), w); drawLine(c, Offset(W, H), Offset(W, H - l), w)
}

/** כדור זכוכית זהוב עם מיקרופון – פועם כשמקשיב, מסתובב כשחושב */
@Composable
private fun GoldOrb(state: VoiceState, size: Dp, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "gold")
    val pulse by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (state == VoiceState.LISTENING) 1200 else 3000, easing = LinearEasing)),
        label = "pulse",
    )
    val breathe by inf.animateFloat(
        0.97f, 1.03f,
        infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spin")
    // HUD: טבעות שמסתובבות לאט (מהר יותר כשמקשיב/חושב), גל דיבור כשעוזי מדבר
    val busy = state == VoiceState.LISTENING || state == VoiceState.THINKING
    val rotA by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy) 6000 else 18000, easing = LinearEasing)), label = "rotA")
    val rotB by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(if (busy) 9000 else 26000, easing = LinearEasing)), label = "rotB")
    val talk by inf.animateFloat(0.15f, 0.85f, infiniteRepeatable(tween(260, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "talk")
    val target = when (state) {
        VoiceState.LISTENING -> Live.micLevel
        VoiceState.SPEAKING -> talk
        else -> 0f
    }
    val level by animateFloatAsState(target, tween(110), label = "level")
    val light = Color(0xFFF6E3B8)
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val core = r * 0.58f * (if (state == VoiceState.IDLE) breathe else 1f) * (1f + level * 0.07f)
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.30f + level * 0.35f), Color.Transparent), center, r), r)
            // טבעת HUD מקווקוות (24 מקטעים) + טבעת שנתות דקה, מסתובבות הפוך
            val ringA = core * 1.24f
            val segAlpha = if (state == VoiceState.IDLE) 0.30f else 0.55f + level * 0.4f
            for (i in 0 until 24) {
                val big = i % 6 == 0
                drawArc(
                    (if (big) light else Gold).copy(alpha = if (big) segAlpha else segAlpha * 0.6f),
                    rotA + i * 15f, if (big) 10f else 6f, false,
                    topLeft = Offset(center.x - ringA, center.y - ringA), size = Size(ringA * 2, ringA * 2),
                    style = Stroke(if (big) 2.6f else 1.6f, cap = StrokeCap.Round),
                )
            }
            val ringB = core * 1.42f
            rotate(rotB, center) {
                for (i in 0 until 60) {
                    val a = Math.toRadians(i * 6.0)
                    val len = if (i % 5 == 0) core * 0.07f else core * 0.03f
                    val cx = kotlin.math.cos(a).toFloat()
                    val sy = kotlin.math.sin(a).toFloat()
                    drawLine(
                        Gold.copy(alpha = if (i % 5 == 0) 0.45f else 0.2f),
                        Offset(center.x + cx * ringB, center.y + sy * ringB),
                        Offset(center.x + cx * (ringB - len), center.y + sy * (ringB - len)),
                        1.2f,
                    )
                }
                // קשת "סריקה" תכלכלה עדינה – מגע הולוגרפי
                drawArc(
                    HoloCyan.copy(alpha = 0.35f + level * 0.5f), 0f, 40f + level * 60f, false,
                    topLeft = Offset(center.x - ringB, center.y - ringB), size = Size(ringB * 2, ringB * 2),
                    style = Stroke(2f, cap = StrokeCap.Round),
                )
            }
            val strength = when (state) { VoiceState.LISTENING -> 0.8f; VoiceState.IDLE -> 0.35f; else -> 0.2f }
            for (i in 0 until 2) {
                val f = (pulse + i * 0.5f) % 1f
                drawCircle(Gold.copy(alpha = (1f - f) * strength), core + (r - core) * f, style = Stroke(1.5f))
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF3A2E1C), Color(0xFF1A140C)),
                    center = Offset(center.x, center.y + core * 0.2f), radius = core * 1.2f,
                ),
                core,
            )
            drawCircle(
                Brush.radialGradient(listOf(Gold.copy(alpha = 0.55f), Color.Transparent), center = Offset(center.x, center.y + core * 0.55f), radius = core),
                core,
            )
            drawCircle(Brush.sweepGradient(listOf(light, Gold, Color(0xFF8C6A35), Gold, light)), core, style = Stroke(2.5f))
            drawOval(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), startY = center.y - core * 0.9f, endY = center.y - core * 0.15f),
                topLeft = Offset(center.x - core * 0.62f, center.y - core * 0.88f),
                size = Size(core * 1.24f, core * 0.7f),
            )
            if (state == VoiceState.THINKING) {
                drawArc(
                    Gold, spin, 80f, false, topLeft = Offset(center.x - core - 6f, center.y - core - 6f),
                    size = Size((core + 6f) * 2, (core + 6f) * 2), style = Stroke(3f, cap = StrokeCap.Round),
                )
            }
            val w = core * 0.34f
            val h = core * 0.62f
            val top = center.y - core * 0.48f
            val micColor = if (state == VoiceState.IDLE) light else Color.White
            drawRoundRect(micColor, topLeft = Offset(center.x - w / 2, top), size = Size(w, h), cornerRadius = CornerRadius(w / 2, w / 2))
            val arcR = w * 0.95f
            drawArc(
                micColor, 0f, 180f, false,
                topLeft = Offset(center.x - arcR, top + h - arcR * 1.05f),
                size = Size(arcR * 2, arcR * 2), style = Stroke(core * 0.07f, cap = StrokeCap.Round),
            )
            val stemTop = top + h + arcR * 0.95f
            drawLine(micColor, Offset(center.x, stemTop), Offset(center.x, stemTop + core * 0.16f), core * 0.07f, StrokeCap.Round)
        }
    }
}

// ───────────── עיצוב יוקרתי: זהב, שחור, קווים דקים ─────────────

private val Gold = Color(0xFFD9B77E)
private val HoloCyan = Color(0xFF7FE3FF)
private val LuxInk = Color(0xFF0A0A0F)
private val LuxMuted = Color(0xFF8E8E9A)
private val Hairline = Color(0x1FFFFFFF)
private val LuxSurface = Color(0x0AFFFFFF)

@Composable
private fun GhostIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .border(1.dp, Hairline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color(0xFFCFCFD6), modifier = Modifier.size(20.dp))
    }
}

/** 2. שורת סטטוס אחת: שעה, סוללה, הודעות, פניות דחופות בלבד, משימות. עוטפת לשורה שנייה בפונט גדול – לא נחתכת */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HomeStatusStrip(now: Date, a: DashActions) {
    val ctx = LocalContext.current
    val tv = Tasks.version
    val battery = remember(now) { Power.level(ctx) }
    val tasks = remember(tv, now) { Tasks.openToday(ctx).size }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Branch.refresh(ctx) }
            delay(60_000)
        }
    }
    val urgent = Branch.summary?.urgent?.size ?: 0
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .hudCorners(HoloCyan)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0x1A7FE3FF), Color(0x08D9B77E))))
            .border(1.dp, HoloCyan.copy(alpha = 0.18f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(SimpleDateFormat("HH:mm", Locale.US).format(now), fontSize = 24.sp, fontWeight = FontWeight.Light, color = Gold, letterSpacing = 1.sp)
        Spacer(Modifier.width(10.dp))
        androidx.compose.foundation.layout.FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StatPill("סוללה", if (battery >= 0) "$battery%" else "—") {}
            StatPill("הודעות", Live.unread.toString(), highlight = Live.unread > 0) { if (Live.unread > 0) a.onAsk("מה פספסתי") }
            if (urgent > 0) StatPill("דחופות", urgent.toString(), highlight = true, onClick = a.onOpenBranch)
            StatPill("משימות", tasks.toString(), onClick = a.onOpenTasks)
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, highlight: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 11.sp, color = LuxMuted)
        Spacer(Modifier.width(4.dp))
        Text(
            value, fontSize = 14.sp, color = if (highlight) Gold else Color.White, fontWeight = FontWeight.Bold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        )
    }
}

/** 3. כרטיס בולט אחד: הבלוק הבא מהיומן החכם (יומן "עוזי"), + 8. מתי לצאת. הודעה אחת בלבד כשאין בלוקים */
@Composable
private fun NextBlockCard(now: Date, hasCalendar: Boolean, a: DashActions) {
    val ctx = LocalContext.current
    val minute = now.time / 60_000
    // null = אין יומן "עוזי" (או אין הרשאה)
    val plan = remember(minute, hasCalendar) {
        try {
            val st = DayPlan.store(ctx)
            if (!st.available()) null else {
                val n = System.currentTimeMillis()
                val (a0, b0) = DayPlan.dayRange(n, 0)
                DayPlan.nowAndNext(st.list(a0, b0), n)
            }
        } catch (e: Exception) { null }
    }
    var leave by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hasCalendar) {
        while (true) {
            leave = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LeaveAlert.homeLine(ctx) }
            delay(5 * 60_000L)
        }
    }
    val cur = plan?.first
    val next = plan?.second
    val label = when {
        plan == null -> "היומן החכם"
        next != null -> "הבלוק הבא"
        else -> "היום"
    }
    val main = when {
        plan == null && !hasCalendar -> "לחץ לחיבור היומן"
        plan == null -> "לא מצאתי יומן בשם \"עוזי\" – לחץ לפתיחה"
        next != null -> "${next.title} · ${DayPlan.span(next)}"
        else -> "אין עוד בלוקים היום"
    }
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .hudCorners(Gold)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Gold.copy(alpha = 0.16f), Gold.copy(alpha = 0.04f))))
            .border(1.dp, Gold.copy(alpha = 0.45f), shape)
            .clickable { if (plan == null && !hasCalendar) a.onConnectCalendar() else a.onOpenDay() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.DateRange, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 12.sp, color = Gold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            if (cur != null) Text("עכשיו: ${cur.title} עד ${Agenda.hm(cur.end)}", fontSize = 12.sp, color = LuxMuted)
        }
        Spacer(Modifier.height(4.dp))
        Text(main, fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Medium)
        leave?.let {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(it, fontSize = 14.sp, color = HoloCyan)
            }
        }
    }
}

/** 4. גריד 2x2: משימה הבאה / רשימות / מושהה (מדיה) / מועדף. הטקסט לא נחתך – הכרטיס גדל */
@Composable
private fun HomeGrid(now: Date, a: DashActions) {
    val ctx = LocalContext.current
    val minute = now.time / 60_000
    val tv = Tasks.version
    val lv = Lists.version
    val tasksToday = remember(tv, minute) { Tasks.today(ctx) }
    val open = tasksToday.filter { !it.done }
    val shop = remember(lv) { Lists.open(ctx, ListKind.SHOPPING).size }
    val notes = remember(lv) { Lists.open(ctx, ListKind.NOTES).size }
    val fav = remember { Favorites.all(ctx).firstOrNull() }
    val track = Live.track
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        MiniCard(
            Icons.Outlined.CheckCircle, "משימה הבאה",
            when {
                tasksToday.isEmpty() -> "אין משימות – לחץ להוספה"
                open.isEmpty() -> "הכל בוצע ✓"
                else -> Tasks.label(open.first())
            },
            highlight = open.firstOrNull()?.let { it.important || Tasks.overdue(it) } == true,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            onClick = a.onOpenTasks,
        )
        Spacer(Modifier.width(10.dp))
        MiniCard(
            Icons.Outlined.ShoppingCart, "רשימות",
            listOfNotNull(if (shop > 0) "קניות $shop" else "קניות", if (notes > 0) "פתקים $notes" else null).joinToString(" · "),
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { a.onOpenLists(ListKind.SHOPPING) }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        val hasTrack = track != null && track.title.isNotBlank()
        MiniCard(
            Icons.Outlined.PlayArrow, if (hasTrack && track!!.playing) "מתנגן" else "מושהה",
            if (hasTrack) track!!.title else "לחץ לניגון",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { a.onMedia(if (hasTrack && track!!.playing) Music.Action.PAUSE else Music.Action.PLAY) }
        Spacer(Modifier.width(10.dp))
        MiniCard(
            Icons.Outlined.Star, "מועדף",
            fav?.let { "${it.label} · הודעה" } ?: "לחץ להוספה",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { if (fav != null) a.onMessageFavorite(fav) else a.onOpenSettings() }
    }
}

@Composable
private fun MiniCard(
    icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier,
    highlight: Boolean = false, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(LuxSurface)
            .border(1.dp, if (highlight) Gold.copy(alpha = 0.6f) else Hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, color = LuxMuted)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 15.sp, color = if (highlight) Gold else Color.White, fontWeight = FontWeight.Medium)
    }
}

/** "נשאר להוציא במחזור X מתוך Y. עוד N ימים, בערך Z ליום." → "נשאר X · כ-Z ליום" */
internal fun budgetShort(reply: String): String {
    val left = Regex("נשאר להוציא במחזור (.+?) מתוך").find(reply)?.groupValues?.get(1)
    val perDay = Regex("בערך (.+?) ליום").find(reply)?.groupValues?.get(1)
    return when {
        left != null -> "נשאר $left" + (perDay?.let { " · כ-$it ליום" } ?: "")
        else -> reply.substringBefore(". ").trim().trimEnd('.')
    }
}

/** 6. כרטיס Muse (תשובה מחכה / משימה בעבודה) + 7. תקציב היום (לחיצה = רישום הוצאה בקול). מוצגים רק כשמחוברים */
@Composable
private fun BridgeCards(now: Date, a: DashActions) {
    val ctx = LocalContext.current
    val minute = now.time / 60_000
    val muse = remember(minute) {
        try {
            if (!Muse.configured(ctx)) null else Muse.unread(ctx).size to Muse.all(ctx).count { it.open }
        } catch (e: Exception) { null }
    }
    var budget by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            budget = try {
                FamilyBudget.summary(ctx).takeIf { it != FamilyBudget.MISSING }?.let { budgetShort(it) }
            } catch (e: Exception) { null }
            delay(5 * 60_000L)
        }
    }
    // בלי return מוקדם ב-@Composable (build-52)
    if (muse != null || budget != null) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        if (muse != null) {
            val (unread, open) = muse
            MiniCard(
                Icons.Outlined.Info, "Muse",
                when {
                    unread > 0 -> "תשובה מחכה · לחץ להקראה"
                    open > 0 -> "משימה בעבודה ($open)"
                    else -> "אין משימות פתוחות"
                },
                highlight = unread > 0,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { a.onAsk("מה מיוז ענה") }
        }
        if (muse != null && budget != null) Spacer(Modifier.width(10.dp))
        budget?.let { b ->
            MiniCard(
                Icons.Outlined.ShoppingCart, "תקציב היום",
                "$b\n🎤 לחץ לרישום הוצאה",
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { a.onAsk("תרשום הוצאה") }
        }
    }
}

/** מועדפים כעיגולים עם האות הראשונה – לחיצה = "מה לכתוב?" */
@Composable
private fun FavoritesStrip(a: DashActions) {
    val ctx = LocalContext.current
    val favs = remember { Favorites.all(ctx) }
    Text("מועדפים", fontSize = 12.sp, color = LuxMuted, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp))
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        favs.forEach { f ->
            FavAvatar(f.label.trim().take(1), f.label) { a.onMessageFavorite(f) }
            Spacer(Modifier.width(14.dp))
        }
        FavAvatar("+", if (favs.isEmpty()) "הוסף מועדף" else "הוסף", dim = true, onClick = a.onOpenSettings)
    }
}

@Composable
private fun FavAvatar(initial: String, label: String, dim: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (dim) Color.Transparent else Color(0x22D9B77E))
                .border(1.dp, if (dim) Hairline else Gold.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(initial, fontSize = 20.sp, fontWeight = FontWeight.Light, color = if (dim) LuxMuted else Gold)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, color = if (dim) LuxMuted else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 5. ציפים לפעולות מהירות: רוחב מלא של המסך (מעבר לשוליים), כך שלא נחתכים מהצד */
@Composable
private fun QuickChips(a: DashActions) {
    val evening = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 17
    val list = if (evening) listOf("דוח מצב", "יוצא הביתה", "מתי לצאת?", "ספירת מזומן", "מה סדר היום מחר?", "לילה טוב")
    else listOf("דוח מצב", "מה המשימות להיום?", "מתי לצאת?", "מה פספסתי?", "ספירת מזומן")
    LazyRow(
        Modifier
            .layout { m, c ->
                // לצאת מהשוליים של העמודה (20dp מכל צד) – הציפים מגיעים עד קצה המסך
                val extra = if (c.hasBoundedWidth) 40.dp.roundToPx() else 0
                val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                layout(p.width - extra, p.height) { p.place(-extra / 2, 0) }
            },
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(list) { q ->
            Text(
                q, fontSize = 14.sp, color = Color(0xFFD6D6DE),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, Hairline, RoundedCornerShape(20.dp))
                    .clickable { a.onAsk(q) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun InfoPill(emoji: String, text: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.4f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Suggestion(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 14.sp,
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 2,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DayAccent.copy(alpha = 0.16f))
            .border(1.dp, DayAccent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
    )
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
    locationGranted: Boolean = false,
    onRequestLocation: () -> Unit = {},
) {
    var provider by remember { mutableStateOf(prefs.provider) }
    var aiOn by remember { mutableStateOf(prefs.aiEnabled) }
    var rate by remember { mutableStateOf(prefs.speechRate) }

    var open by remember { mutableStateOf<String?>(null) }
    fun toggle(id: String) { open = if (open == id) null else id }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(LuxInk, Color(0xFF111118), Color(0xFF0C0C12)))),
    ) {
        HudGridStatic()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // כותרת
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostIcon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה", onBack)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("הגדרות", fontSize = 30.sp, fontWeight = FontWeight.Light, color = Color.White)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(HoloCyan))
                        Spacer(Modifier.width(6.dp))
                        Text("עוזי $versionName", fontSize = 12.sp, color = HoloCyan.copy(alpha = 0.85f), letterSpacing = 1.sp)
                    }
                }
            }
            if (updateAvailable) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Gold.copy(alpha = 0.15f))
                        .border(1.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).clickable(onClick = onUpdate)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("⬆️  יש גרסה חדשה – לחץ לעדכון", fontSize = 16.sp, color = Gold, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(18.dp))

            SettingsGroupLabel("עוזי")
            SettingsSection("🦾", "אישיות וקול", "פנייה, מהירות דיבור, משקפיים", open == "persona", { toggle("persona") }) {
                PersonaSettings()
                Spacer(Modifier.height(14.dp))
                Text("מהירות דיבור: ${"%.1f".format(rate)}", fontSize = 15.sp, color = Color.White)
                Slider(
                    value = rate,
                    onValueChange = { rate = it },
                    onValueChangeFinished = { prefs.speechRate = rate },
                    valueRange = 0.6f..1.6f,
                )
                OutlinedButton(onClick = { onTestVoice(rate) }) { Text("🔊 בדיקת קול") }
                Spacer(Modifier.height(10.dp))
                VoicePicker(onTest = { onTestVoice(rate) })
            }
            SettingsSection("🧠", "בינה מלאכותית", if (aiOn) (if (provider == Prefs.GEMINI) "Gemini – חינם" else "Claude – בתשלום") else "כבויה – רק פקודות מובנות", open == "ai", { toggle("ai") }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("שאלות חופשיות", fontSize = 16.sp, color = Color.White, modifier = Modifier.weight(1f))
                    Switch(checked = aiOn, onCheckedChange = { aiOn = it; prefs.aiEnabled = it })
                }
                Text("רק כשאין פקודה מובנית מתאימה, ויש אינטרנט.", fontSize = 13.sp, color = LuxMuted)
                if (aiOn) {
                    Spacer(Modifier.height(10.dp))
                    Choice("Gemini – חינם (מומלץ)", provider == Prefs.GEMINI) { provider = Prefs.GEMINI; prefs.provider = Prefs.GEMINI }
                    Choice("Claude – בתשלום לפי שימוש", provider == Prefs.CLAUDE) { provider = Prefs.CLAUDE; prefs.provider = Prefs.CLAUDE }
                    Spacer(Modifier.height(12.dp))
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
            }
            SettingsSection("🎤", "זיהוי דיבור", "עברית, עבודה בלי אינטרנט", open == "speech", { toggle("speech") }) {
                HebrewSpeechSettings()
            }

            SettingsGroupLabel("בדרכים")
            SettingsSection("🚗", "ידיים חופשיות", "רכב, \"היי עוזי\", כפתורים בהגה", open == "hands", { toggle("hands") }) {
                HandsFreeSettings(prefs, onLoadCarDevices, overlayGranted, onRequestOverlay, onHandsFreeChanged)
            }
            SettingsSection("🗣️", "זיהוי הקול שלי", "\"היי עוזי\" גם כשעוזי סגור – ניסיוני", open == "voicewake", { toggle("voicewake") }) {
                VoiceWakeSettings(prefs, onRequestOverlay)
            }
            SettingsSection("🧭", "ניווט ומקומות", "כתובות בית ועבודה, דשבורד", open == "nav", { toggle("nav") }) {
                NavSettings(prefs)
            }
            SettingsSection("🎵", "מוזיקה", "אפליקציה, הפעלה אוטומטית", open == "music", { toggle("music") }) {
                MusicSettings(prefs)
            }

            SettingsGroupLabel("היום שלי")
            SettingsSection("💬", "הודעות ושיחות", "וואטסאפ, מועדפים, מענה לשיחות בקול", open == "msg", { toggle("msg") }) {
                CallVoiceSettings()
                Spacer(Modifier.height(16.dp))
                MessageSettings(prefs)
            }
            SettingsSection("☀️", "סיכום בוקר", "שעה קבועה, מזג אוויר, נסיעה", open == "morning", { toggle("morning") }) {
                MorningSettings(prefs, locationGranted, onRequestLocation)
            }
            SettingsSection("🧰", "עוזר יומי", "שיחות שלא נענו, מיקום, סוללה", open == "daily", { toggle("daily") }) {
                DailyHelperSettings(prefs)
            }
            SettingsSection("🏪", "פניות סניף", "חיבור והקראת פניות", open == "branch", { toggle("branch") }) {
                BranchSettings(prefs)
            }
            SettingsSection("🤝", "מיוז", "\"שאל את מיוז…\" – תשובה תוך כמה דקות", open == "muse", { toggle("muse") }) {
                MuseSettings(prefs)
            }

            SettingsGroupLabel("מערכת")
            SettingsSection("📖", "מה אפשר להגיד", "כל הפקודות שעובדות בלי אינטרנט", open == "help", { toggle("help") }) {
                Text(LocalCommands.HELP, fontSize = 14.sp, color = Color.LightGray, lineHeight = 22.sp)
            }
            SettingsSection("⬆️", "עדכונים", "גרסה מותקנת $versionName", open == "update", { toggle("update") }) {
                if (updateStatus.isNotBlank()) Text(updateStatus, fontSize = 15.sp, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Row {
                    OutlinedButton(onClick = onCheckUpdate) { Text("בדוק עדכון") }
                    if (updateAvailable) {
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = onUpdate) { Text("עדכן עכשיו") }
                    }
                }
            }
            SettingsSection("🧾", "יומן תקלות", "שליחה לתיקון בעיות", open == "diag", { toggle("diag") }) {
                DiagSettings()
            }

            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFF0D9A8), Gold, Color(0xFFB08A4E))))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Text("סיום", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = LuxInk) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** מענה לשיחות נכנסות בקול */
@Composable
private fun CallVoiceSettings() {
    val ctx = LocalContext.current
    var drive by remember { mutableStateOf(CallAnswer.driveOn(ctx)) }
    var daily by remember { mutableStateOf(CallAnswer.dailyOn(ctx)) }
    Text("📞 מענה לשיחות בקול", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Text(
        "כשמגיעה שיחה (טלפון או וואטסאפ) עוזי מנמיך את הצלצול ושואל \"לענות?\" – אומרים \"ענה\", \"דחה\" או \"תשתיק\" (הצלצול נפסק, בלי לנתק). " +
            "צריך גישה להתראות (כבר מאושרת).",
        fontSize = 13.sp, color = LuxMuted,
    )
    SwitchRow("במצב נהיגה", drive) { drive = it; CallAnswer.setDrive(ctx, it) }
    SwitchRow("גם מחוץ לנהיגה (בבית / בסניף)", daily) { daily = it; CallAnswer.setDaily(ctx, it) }
    var again by remember { mutableStateOf(CallAnswer.repeatOn(ctx)) }
    SwitchRow("לחזור על שם המתקשר אם לא עניתי", again) { again = it; CallAnswer.setRepeat(ctx, it) }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    Text(
        text, fontSize = 12.sp, color = Gold.copy(alpha = 0.8f), letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 8.dp),
    )
}

/** כרטיס הגדרות מתקפל: אייקון בעיגול זהב, כותרת ושורת תקציר. נפתח רק אחד בכל פעם. */
@Composable
private fun SettingsSection(
    emoji: String,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(shape)
            .background(if (expanded) Color(0x14D9B77E) else LuxSurface)
            .border(1.dp, if (expanded) Gold.copy(alpha = 0.45f) else Hairline, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Gold.copy(alpha = 0.10f)).border(1.dp, Gold.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(emoji, fontSize = 19.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White)
                Text(subtitle, fontSize = 13.sp, color = LuxMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (expanded) "−" else "+", fontSize = 22.sp, color = Gold)
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

/** עוזי כעוזר הראשי של הטלפון (כפתור ההפעלה) + חלון צף */
@Composable
private fun AssistantSettings(prefs: Prefs) {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(AssistActivity.isDefault(context)) }
    var active by remember { mutableStateOf(UziInteractionService.isActive(context)) }
    LaunchedEffect(Unit) {
        while (true) { // חוזרים ממסך הבחירה של אנדרואיד – הסטטוס מתעדכן לבד
            kotlinx.coroutines.delay(1000)
            isDefault = AssistActivity.isDefault(context)
            active = UziInteractionService.isActive(context)
        }
    }
    Text("העוזר הראשי: עוזי או Gemini", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(
        if (active) "✅ עוזי הוא העוזר הראשי. לחיצה ארוכה על כפתור ההפעלה פותחת אותו, גם במסך נעול. " +
            "כדי לחזור ל־Gemini: לחץ למטה ובחר Google."
        else if (isDefault) "⚠️ עוזי נבחר, אבל Android עוד לא חיבר אותו במלואו. הפעל מחדש את הטלפון, או בחר Google ואז שוב עוזי."
        else "בחר את עוזי כאפליקציית העוזר הדיגיטלי, ולחיצה ארוכה על כפתור ההפעלה תפתח אותו מעל כל אפליקציה. " +
            "הוא יחליף את Gemini בכפתור, ו-\"Hey Google\" עלול להפסיק לעבוד. אפשר להחזיר מאותו מסך. " +
            "גם כש־Gemini העוזר הראשי, \"היי עוזי\", הווידג'ט, הקיצורים ומצב נהיגה ממשיכים לעבוד.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    OutlinedButton(onClick = { AssistActivity.openChooser(context) }) {
        Text(if (isDefault) "שנה עוזר ראשי" else "בחר את עוזי כעוזר הראשי")
    }
    var overlay by remember { mutableStateOf(prefs.assistOverlay) }
    SwitchRow("חלון צף כשמדברים עם עוזי מעל אפליקציה אחרת", overlay) { overlay = it; prefs.assistOverlay = it }
    var think by remember { mutableStateOf(prefs.thinkSound) }
    SwitchRow("צליל עדין בזמן שעוזי חושב", think) { think = it; prefs.thinkSound = it }
    var tileHelp by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { tileHelp = !DriveTileService.requestAdd(context) }) { Text("הוסף כפתור נהיגה לווילון") }
    if (tileHelp) Text(
        "גרור את הווילון עד למטה ← עיפרון (עריכה) ← גרור את \"מצב נהיגה\" למעלה.",
        fontSize = 14.sp, color = Color.LightGray,
    )
}

/** ידיים חופשיות: רכב בבלוטוס, "היי עוזי", שיחה רציפה, כפתורים בהגה, כפתור ענק */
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

    Spacer(Modifier.height(8.dp))
    AssistantSettings(prefs)
    Spacer(Modifier.height(12.dp))

    Text("הרכב שלי (בלוטוס)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(
        "כשהטלפון מתחבר לבלוטוס של הרכב – עוזי נדלק לבד ומקשיב. כשמתנתק – נכבה.",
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
        Text("✅ עוזי יכול להיפתח לבד כשמתחברים לרכב", fontSize = 14.sp, color = Color.LightGray)
    } else {
        Text(
            "כדי שעוזי ייפתח לבד בלי לגעת – צריך לאשר פעם אחת 'הצגה מעל אפליקציות אחרות'. " +
                "בלי זה תופיע התראה 'לחץ להפעלה'.",
            fontSize = 14.sp, color = Color.LightGray,
        )
        OutlinedButton(onClick = onRequestOverlay) { Text("אשר הצגה מעל אפליקציות") }
    }
    Spacer(Modifier.height(12.dp))

    SwitchRow("מילת הפעלה \"היי עוזי\"", wake) { wake = it; prefs.wakeWord = it; onChanged() }
    var quietWake by remember { mutableStateOf(prefs.quietWake) }
    if (wake) SwitchRow("בלי צליל ההקשבה (ביפ)", quietWake) { quietWake = it; prefs.quietWake = it }
    Text(
        "פועלת במצב נהיגה. עוזי ישן ומתעורר רק כשאומרים \"היי עוזי\" – כל דיבור אחר (רדיו, נוסעים) לא מעיר אותו. " +
            "אפשר גם בבת אחת: \"היי עוזי, מה השעה\". רוצה שקט מלא? כבה, והפעל בכפתור בהגה או במסך.",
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
        "אחרי תשובה עוזי ממשיך להקשיב לשאלה נוספת, בלי \"היי עוזי\". אמור \"תודה\" או \"זהו\" כדי לסיים. " +
            "כשמתנגנת מוזיקה הוא לא ממשיך להקשיב.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    var followDrive by remember { mutableStateOf(prefs.followUpDrive) }
    if (sec > 0) SwitchRow("שיחה רציפה גם בנהיגה", followDrive) { followDrive = it; prefs.followUpDrive = it }
    var barge by remember { mutableStateOf(prefs.bargeIn) }
    SwitchRow("אפשר לקטוע את עוזי באמצע תשובה", barge) { barge = it; prefs.bargeIn = it }
    Text(
        "אמור \"עוזי\" או \"עצור\" מעל הדיבור שלו, או פשוט התחל לשאול. בנהיגה – רק \"עוזי\" או \"עצור\". " +
            "אם הוא נקטע לבד – כבה כאן.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(12.dp))

    SwitchRow("כפתור Play/Pause בהגה מפעיל את עוזי", media) { media = it; prefs.mediaButton = it; onChanged() }
    Text(
        "במצב נהיגה, כשלא מתנגנת מוזיקה. כפתור הקול (🎤) בהגה עובד תמיד: " +
            "בפעם הראשונה הטלפון ישאל באיזו אפליקציה – בחר 'עוזי' ← 'תמיד'.",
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
    val spm = context.getSharedPreferences("nahag", android.content.Context.MODE_PRIVATE)
    var pauseListen by remember { mutableStateOf(spm.getBoolean("pause_music_v2", false)) }
    SwitchRow("⏸️ לעצור את המוזיקה כשאני מדבר עם עוזי (חוזרת לבד)", pauseListen) {
        pauseListen = it; spm.edit().putBoolean("pause_music_v2", it).apply()
    }
    Text(
        "כבוי = המוזיקה רק יורדת בעוצמה כשעוזי מקשיב או מדבר, ולא נעצרת. הקראת הודעות ותזכורות אף פעם לא עוצרת אותה.",
        fontSize = 13.sp, color = Color.LightGray,
    )
    var musicBg by remember { mutableStateOf(Music.background(context)) }
    SwitchRow("🎧 לנגן בלי לפתוח את אפליקציית המוזיקה", musicBg) { musicBg = it; Music.setBackground(context, it) }
    Text(
        if (musicBg) "עוזי נשאר על המסך. רק אם הניגון ברקע לא מצליח – האפליקציה נפתחת ועוזי אומר את זה."
        else "כבוי = עוזי פותח את אפליקציית המוזיקה כדי לנגן.",
        fontSize = 13.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(8.dp))
    var carVolOn by remember { mutableStateOf(CarVolume.enabled(context)) }
    var carVol by remember { mutableStateOf(CarVolume.level(context).toFloat()) }
    SwitchRow("🔊 להעלות עוצמה לבד כשמתחברים לרכב", carVolOn) { carVolOn = it; CarVolume.setEnabled(context, it) }
    if (carVolOn) {
        Text("עוצמה ברכב: ${carVol.toInt()}%", fontSize = 15.sp, color = Color.White)
        Slider(
            value = carVol,
            onValueChange = { carVol = it },
            onValueChangeFinished = { CarVolume.setLevel(context, carVol.toInt()) },
            valueRange = 10f..100f,
        )
        Text(
            "אפשר גם בקול: \"עוצמה 70\", \"תגביר ל-80 אחוז\", או לכוון ידנית ולהגיד \"תשמור את העוצמה לרכב\".",
            fontSize = 13.sp, color = Color.LightGray,
        )
    }
    Spacer(Modifier.height(8.dp))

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
internal fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun Choice(title: String, selected: Boolean, onClick: () -> Unit) {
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
    if (hasGoogle) {
        Text("✓ משתמש בזיהוי של Google (תומך בעברית)", fontSize = 14.sp, color = Color(0xFF81C784))
    } else {
        Text(
            "⚠️ לא נמצא זיהוי דיבור של Google – בלעדיו אין עברית. התקן את \"שירותי דיבור של Google\" " +
                "(Speech Services by Google), ואז סגור ופתח את עוזי:",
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

@Composable
private fun NavSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    var home by remember { mutableStateOf(prefs.homeAddress) }
    var work by remember { mutableStateOf(prefs.workAddress) }
    val access = remember { Hub.hasAccess(ctx) }
    OutlinedTextField(
        value = home,
        onValueChange = { home = it; prefs.homeAddress = it },
        label = { Text("כתובת הבית") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = work,
        onValueChange = { work = it; prefs.workAddress = it },
        label = { Text("כתובת העבודה") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        if (access) "✓ יש גישה להתראות – וואטסאפ, מוזיקה וניווט מוצגים במסך הראשי"
        else "⚠️ אין גישה להתראות – בלעדיה הכרטיסים של וואטסאפ, מוזיקה וניווט ריקים",
        fontSize = 14.sp,
        color = if (access) Color(0xFF81C784) else Color(0xFFFFB74D),
    )
    if (!access) {
        Button(onClick = { Hub.openAccessSettings(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("🔓 אשר גישה להתראות")
        }
        OutlinedButton(onClick = { Hub.openAppInfo(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("לא נותן לאשר? פרטי האפליקציה")
        }
        Text(
            "אם 'עוזי' אפור: פרטי האפליקציה ← ⋮ למעלה ← 'אפשר הגדרות מוגבלות', ואז שוב 'אשר גישה'.",
            fontSize = 13.sp, color = Color.LightGray,
        )
    }
    Text(
        "הנחיות פנייה (חץ ומרחק) מגיעות מההתראה של Google Maps. Waze משתף פחות – יוצג רק מה שבהתראה שלו.",
        fontSize = 13.sp, color = Color.LightGray,
    )
}

@Composable
private fun TodayCard(hasCalendar: Boolean, a: DashActions) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val minute = now.time / 60_000
    val v = Reminders.version
    val items = remember(minute, v, hasCalendar) {
        val nowMs = System.currentTimeMillis()
        val endOfTomorrow = Agenda.dayStart(2)
        val evs = Agenda.events(ctx, Agenda.dayStart(0), Agenda.dayStart(1))
            .filter { it.allDay || it.end > nowMs }
            .map { e -> Triple(if (e.allDay) Long.MIN_VALUE else e.begin, "📅", (if (e.allDay) "כל היום" else Agenda.hm(e.begin)) to e.title) }
        val rems = Reminders.list(ctx).filter { it.at in nowMs until endOfTomorrow }
            .map { r -> Triple(r.at, "⏰", (if (r.at >= Agenda.dayStart(1)) "מחר " + Agenda.hm(r.at) else Agenda.hm(r.at)) to r.text) }
        (evs + rems).sortedBy { it.first }.take(3)
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(DayWarm.copy(alpha = 0.16f), Glass)))
            .border(1.dp, DayWarm.copy(alpha = 0.4f), shape)
            .clickable { a.onAsk("מה יש לי היום") }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📅 היום", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DayWarm)
            Spacer(Modifier.weight(1f))
            Text(
                "☀️ סיכום",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(DayWarm.copy(alpha = 0.25f))
                    .border(1.dp, DayWarm.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .clickable(onClick = a.onMorning)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
            if (!hasCalendar) Spacer(Modifier.width(8.dp))
            if (!hasCalendar) {
                Text(
                    "חבר יומן",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(DayWarm)
                        .clickable(onClick = a.onConnectCalendar)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        if (items.isEmpty()) {
            Text(
                if (hasCalendar) "אין עוד אירועים או תזכורות היום 🎉" else "תזכורות יופיעו כאן. חבר יומן כדי לראות גם פגישות",
                fontSize = 14.sp, color = SubText,
            )
        } else {
            items.forEach { (_, emoji, pair) ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(emoji, fontSize = 15.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(pair.first, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.width(10.dp))
                    Text(pair.second, fontSize = 15.sp, color = Color(0xFFE6E2F5), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}


// ───────────── פתקים ורשימת קניות ─────────────

private val ShopAccent = Color(0xFF4DD0E1)
private val NoteAccent = Color(0xFFFFD54F)

@Composable
private fun ListsRow(a: DashActions) {
    val ctx = LocalContext.current
    val v = Lists.version
    val shop = remember(v) { Lists.open(ctx, ListKind.SHOPPING).size }
    val notes = remember(v) { Lists.open(ctx, ListKind.NOTES).size }
    Row(Modifier.fillMaxWidth()) {
        InfoPill("🛒", if (shop == 0) "רשימת קניות" else "קניות · $shop", ShopAccent, Modifier.weight(1f)) {
            a.onOpenLists(ListKind.SHOPPING)
        }
        Spacer(Modifier.width(10.dp))
        InfoPill("📝", if (notes == 0) "פתקים" else "פתקים · $notes", NoteAccent, Modifier.weight(1f)) {
            a.onOpenLists(ListKind.NOTES)
        }
    }
}

@Composable
fun ListsScreen(initial: ListKind, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(initial) }
    var typed by remember { mutableStateOf("") }
    val v = Lists.version
    val items = remember(v, kind) { Lists.items(ctx, kind) }
    val accent = if (kind == ListKind.SHOPPING) ShopAccent else NoteAccent
    val hasDone = items.any { it.done }

    fun add() {
        val text = typed.trim()
        if (text.isEmpty()) return
        Lists.add(ctx, kind, if (kind == ListKind.SHOPPING) Lists.splitItems(text) else listOf(text))
        typed = ""
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0C0A1F), Color(0xFF141233), Color(0xFF0B1224)))),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה", tint = Color.White)
                }
                Text("הרשימות שלי", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Spacer(Modifier.height(10.dp))

            // לשוניות
            Row(Modifier.fillMaxWidth()) {
                for ((k, label) in listOf(ListKind.SHOPPING to "🛒 קניות", ListKind.NOTES to "📝 פתקים")) {
                    val sel = k == kind
                    val c = if (k == ListKind.SHOPPING) ShopAccent else NoteAccent
                    Text(
                        label,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color.Black else Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (sel) c else c.copy(alpha = 0.12f))
                            .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .clickable { kind = k }
                            .padding(vertical = 12.dp),
                    )
                    if (k == ListKind.SHOPPING) Spacer(Modifier.width(10.dp))
                }
            }
            Spacer(Modifier.height(12.dp))

            // הוספה
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    placeholder = { Text(if (kind == ListKind.SHOPPING) "חלב, לחם, ביצים…" else "פתק חדש…") },
                    singleLine = kind == ListKind.SHOPPING,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable { add() },
                    contentAlignment = Alignment.Center,
                ) { Text("+", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            }
            Spacer(Modifier.height(12.dp))

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                if (items.isEmpty()) {
                    Text(
                        if (kind == ListKind.SHOPPING) "הרשימה ריקה. אפשר גם בקול: \"תוסיף חלב לרשימת הקניות\""
                        else "אין פתקים. אפשר גם בקול: \"תרשום פתק…\"",
                        fontSize = 15.sp, color = SubText,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                items.forEach { item ->
                    key(item.id) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (item.done) Glass else accent.copy(alpha = 0.10f))
                                .border(1.dp, if (item.done) GlassBorder else accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                                .clickable(enabled = kind == ListKind.SHOPPING) { Lists.setDone(ctx, item.id, !item.done) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (kind == ListKind.SHOPPING) {
                                Checkbox(checked = item.done, onCheckedChange = { Lists.setDone(ctx, item.id, it) })
                            } else {
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.text,
                                    fontSize = 18.sp,
                                    color = if (item.done) SubText else Color.White,
                                    style = if (item.done) androidx.compose.ui.text.TextStyle(
                                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                    ) else androidx.compose.ui.text.TextStyle.Default,
                                )
                                if (kind == ListKind.NOTES && item.created > 0) {
                                    Text(
                                        SimpleDateFormat("d.M HH:mm", Locale("he", "IL")).format(Date(item.created)),
                                        fontSize = 12.sp, color = SubText,
                                    )
                                }
                            }
                            TextButton(onClick = { Lists.remove(ctx, item.id) }) {
                                Text("✕", fontSize = 18.sp, color = SubText)
                            }
                        }
                    }
                }
            }

            if (kind == ListKind.SHOPPING && hasDone) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { Lists.clearDone(ctx, kind) }, modifier = Modifier.fillMaxWidth()) {
                    Text("🧹 מחק את מה שסומן", fontSize = 16.sp)
                }
            }
        }
    }
}


// ───────────── פניות סניף ─────────────

private val BranchAccent = Color(0xFFFF7A59)

/** כרטיס קטן בעוזר היומי. מוצג רק כשפניות סניף מותקנת ומחוברת. */
/** עוזר יומי: הודעות + מה פספסתי + כפתורי מועדפים */
@Composable
private fun DailyMessagesCard(hasAccess: Boolean, a: DashActions) {
    val ctx = LocalContext.current
    val favs = remember { Favorites.all(ctx) }
    val latest = Live.messages.firstOrNull()
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(ChatAccent.copy(alpha = 0.14f), Glass)))
            .border(1.dp, ChatAccent.copy(alpha = 0.4f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💬 הודעות", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ChatAccent)
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    !hasAccess -> "צריך לאשר גישה להתראות"
                    Live.unread == 0 -> "אין חדשות"
                    else -> "${Live.unread} שלא נקראו · ${latest?.sender.orEmpty()}"
                },
                fontSize = 14.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            when {
                !hasAccess -> SmallPill("אשר", ChatAccent, a.onGrantAccess)
                latest != null -> SmallPill("מה פספסתי", ChatAccent) { a.onAsk("מה פספסתי") }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (favs.isEmpty()) {
            Text(
                "⭐ הוסף מועדפים (אמא, אשתי…) – ושלח להם בלחיצה",
                fontSize = 14.sp, color = SubText,
                modifier = Modifier.fillMaxWidth().clickable(onClick = a.onOpenSettings).padding(vertical = 4.dp),
            )
        } else {
            Row(Modifier.fillMaxWidth()) {
                favs.take(4).forEachIndexed { i, f ->
                    if (i > 0) Spacer(Modifier.width(8.dp))
                    Text(
                        "⭐ ${f.label}",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ChatAccent.copy(alpha = 0.2f))
                            .border(1.dp, ChatAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .clickable { a.onMessageFavorite(f) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, accent: Color, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun BranchCard(a: DashActions) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Branch.refresh(ctx) }
            delay(60_000)
        }
    }
    val s = Branch.summary ?: return
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(BranchAccent.copy(alpha = 0.16f), Glass)))
            .border(1.dp, BranchAccent.copy(alpha = 0.4f), shape)
            .clickable { a.onAsk("מה הדחוף בסניף") }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🏪 פניות סניף", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = BranchAccent)
            Spacer(Modifier.width(10.dp))
            Text(
                if (s.open == 0) "אין פתוחות 🎉" else "${s.open} פתוחות" +
                    (if (s.complaints > 0) " · 🔴${s.complaints}" else "") +
                    (if (s.faults > 0) " · 🟠${s.faults}" else ""),
                fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "פתח",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(BranchAccent)
                    .clickable(onClick = a.onOpenBranch)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        // אותו לקוח עם כמה פניות – שורה אחת עם מספר
        val groups = s.urgent.groupBy { it.name.trim() }.values.toList()
        groups.take(2).forEach { g ->
            val c = g.first()
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (c.cat) { 3 -> "🔴"; 2 -> "🟠"; 1 -> "🟡"; else -> "⚪" } + (if (c.vip) "⭐" else ""),
                    fontSize = 14.sp,
                )
                Spacer(Modifier.width(8.dp))
                Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (g.size > 1) "${g.size} פניות" else c.catLabel.ifBlank { "פנייה" },
                    fontSize = 13.sp, color = BranchAccent, maxLines = 1,
                )
                c.waitingMin?.let {
                    Spacer(Modifier.width(10.dp))
                    Text("ממתין ${Branch.waitText(it)}", fontSize = 13.sp, color = SubText, maxLines = 1)
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

// ───────────── עוזר יומי: שיחות, מיקום, נא לא להפריע, ווידג'ט ─────────────

@Composable
private fun PersonaSettings() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Persona.enabled(ctx)) }
    var title by remember { mutableStateOf(Persona.title(ctx)) }
    Text(
        "עוזי מנומס, חד ועם הומור יבש – כמו עוזר-העל מסרטי הגיבורים. אומרים: \"דוח מצב\", \"ספירת מזומן\", \"מי אתה?\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    SwitchRow("אישיות עוזר-על", on) { on = it; Persona.setEnabled(ctx, it) }
    if (on) {
        Spacer(Modifier.height(6.dp))
        Text("איך לפנות אליך (ריק = בלי)", fontSize = 14.sp)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it; Persona.setTitle(ctx, it) },
            placeholder = { Text("אדוני / השם שלך") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    var glasses by remember { mutableStateOf(Glasses.enabled(ctx)) }
    Spacer(Modifier.height(6.dp))
    SwitchRow("🕶️ להציג את עוזי במשקפי מסך כשמחוברים", glasses) { glasses = it; Glasses.setEnabled(ctx, it) }
    Text(
        if (Glasses.connected) "✅ מסך חיצוני / משקפיים מחוברים" else "משקפיים לא מחוברים. אם הם רק משכפלים את המסך – אמור \"מצב משקפיים\".",
        fontSize = 13.sp, color = Color.LightGray,
    )
    val last = remember { CashCount.history(ctx).firstOrNull() }
    if (last != null) {
        Spacer(Modifier.height(6.dp))
        Text("💰 " + CashCount.lastText(ctx), fontSize = 13.sp, color = Color.LightGray)
    }
}

@Composable
private fun DailyHelperSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    fun ok(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(ctx, p) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var calls by remember { mutableStateOf(ok(android.Manifest.permission.READ_CALL_LOG)) }
    var fine by remember { mutableStateOf(ok(android.Manifest.permission.ACCESS_FINE_LOCATION)) }
    var dnd by remember { mutableStateOf(prefs.getBool("drive_dnd")) }
    val askCalls = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calls = it }
    val askLoc = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        fine = ok(android.Manifest.permission.ACCESS_FINE_LOCATION)
    }

    Text(
        "אומרים: \"מי התקשר אליי?\", \"תחזיר לו צלצול\", \"תעיר אותי מחר בשש\", \"טיימר לעשר דקות\", " +
            "\"איפה חניתי?\", \"נווט לרכב\", \"סיכום ערב\", \"מה המספר של דני?\", \"תשלח לאמא את המיקום שלי\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(6.dp))
    if (calls) Text("✅ יומן שיחות – \"מי התקשר אליי?\"", fontSize = 14.sp)
    else OutlinedButton(onClick = { askCalls.launch(android.Manifest.permission.READ_CALL_LOG) }) { Text("📞 אשר יומן שיחות") }
    if (fine) Text("✅ מיקום מדויק – \"איפה חניתי?\" נשמר כשיוצאים מהרכב", fontSize = 14.sp)
    else OutlinedButton(onClick = {
        askLoc.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }) { Text("📍 אשר מיקום מדויק (איפה חניתי)") }
    Text(
        "החניה נשמרת כשהבלוטוס של הרכב מתנתק. הכי מדויק כשמסך עוזי או Waze פתוחים בנסיעה. " +
            "אפשר גם לומר: \"חניתי כאן\".",
        fontSize = 13.sp, color = Color.LightGray,
    )
    var track by remember { mutableStateOf(prefs.trackParking) }
    SwitchRow("לשמור איפה חניתי (מיקום בנסיעה)", track) { track = it; prefs.trackParking = it }
    Spacer(Modifier.height(6.dp))
    SwitchRow("נא לא להפריע אוטומטי בנהיגה", dnd) { dnd = it; prefs.setBool("drive_dnd", it) }
    Text(
        "בנהיגה הטלפון עובר ל\"עדיפות בלבד\" – בלי צלצולי התראות, ועוזי מקריא את מה שחשוב. " +
            "ביציאה מהרכב – חוזר לרגיל. צריך גישה להתראות (כבר אישרת לוואטסאפ).",
        fontSize = 13.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(6.dp))
    // סוללה
    var onlyCharging by remember { mutableStateOf(prefs.wakeOnlyCharging) }
    val mins = remember { Power.listeningMinutesToday(ctx) }
    val level = remember { Power.level(ctx) }
    Text("🔋 סוללה", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text(
        "היום \"היי עוזי\" הקשיב $mins דקות" + (if (level >= 0) " · סוללה $level%" else "") +
            ". זה מה שהכי צורך סוללה בעוזי: במצב נהיגה, וגם ביום־יום אם הפעלת \"זיהוי הקול שלי\".",
        fontSize = 13.sp, color = Color.LightGray,
    )
    SwitchRow("\"היי עוזי\" רק כשהטלפון בטעינה", onlyCharging) { onlyCharging = it; prefs.wakeOnlyCharging = it }
    var wakeHome by remember { mutableStateOf(prefs.wakeDaily) }
    val wakeCtx = androidx.compose.ui.platform.LocalContext.current
    SwitchRow("🏠 \"היי עוזי\" גם במצב בית (כשעוזי פתוח על המסך)", wakeHome) {
        wakeHome = it; prefs.wakeDaily = it; Assistant.get(wakeCtx).refreshHandsFree()
    }
    var pauseAudio by remember { mutableStateOf(prefs.wakePauseAudio) }
    SwitchRow("לא להקשיב כשמתנגנת מוזיקה", pauseAudio) { pauseAudio = it; prefs.wakePauseAudio = it }
    Text(
        "כשמתנגן שמע עוזי מתעורר רק מ\"היי עוזי\" מלא. אם הוא עדיין מתעורר מהשיר – הדלק, ואז מפעילים בלחיצה או בכפתור בהגה.",
        fontSize = 13.sp, color = Color.LightGray,
    )
    OutlinedButton(onClick = { Power.openAppBattery(ctx) }) { Text("📊 כמה סוללה עוזי לקח (הגדרות הטלפון)") }
    Spacer(Modifier.height(6.dp))
    Text("📱 ווידג'ט במסך הבית", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text(
        "לחיצה ארוכה על מקום ריק במסך הבית ← ווידג'טים ← עוזי ← גרור למסך. " +
            "שלושה כפתורים: 🎤 דבר עם עוזי, 💬 מה פספסתי, 🚗 איפה חניתי.",
        fontSize = 13.sp, color = Color.LightGray,
    )
}

// ───────────── יומן תקלות ─────────────

@Composable
private fun DiagSettings() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(DiagLog.report(ctx) + "\n" + DiagLog.read().lines().takeLast(40).joinToString("\n")) }
    Text(
        "עוזי רושם כאן כל שאלה (מובנה או AI וכמה זמן לקח), שגיאות וקריסות. נשמר רק בטלפון. " +
            "כשמשהו לא עובד – לחץ \"שתף\" ושלח לי במקום צילום מסך.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text.ifBlank { "אין עדיין רישומים." },
        fontSize = 12.sp, color = Color(0xFFD6D6DE), lineHeight = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x14FFFFFF))
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
    )
    Spacer(Modifier.height(6.dp))
    Row {
        OutlinedButton(onClick = { DiagLog.share(ctx) }) { Text("📤 שתף") }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = {
            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("עוזי", DiagLog.shareText(ctx)))
            android.widget.Toast.makeText(ctx, "הועתק", android.widget.Toast.LENGTH_SHORT).show()
        }) { Text("📋 העתק") }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = { DiagLog.clear(); text = DiagLog.report(ctx) }) { Text("נקה") }
    }
}

// ───────────── הודעות ─────────────

@Composable
private fun MessageSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf(prefs.chatApps) }
    var announce by remember { mutableStateOf(prefs.msgAnnounce) }
    var privacy by remember { mutableStateOf(prefs.msgPrivacy) }
    var quiet by remember { mutableStateOf(prefs.quietEnabled) }
    var from by remember { mutableStateOf(prefs.quietFrom) }
    var to by remember { mutableStateOf(prefs.quietTo) }
    val installed = remember { Messages.installed(ctx) }

    Text(
        "אומרים: \"מה פספסתי?\", \"מה כתב דני?\", \"תגיד לדני שאני בדרך\" (עם זמן הגעה מהניווט), " +
            "\"תענה לו שאני מתקשר עוד מעט\". שום דבר לא נשלח בלי \"כן\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(6.dp))
    Text("מאילו אפליקציות להציג ולהקריא:", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    installed.forEach { (pkg, name) ->
        val checked = pkg in apps
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    apps = if (checked) apps - pkg else apps + pkg
                    prefs.chatApps = apps
                },
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(name, fontSize = 16.sp)
        }
    }
    Spacer(Modifier.height(6.dp))
    var hideGroups by remember { mutableStateOf(prefs.hideGroups) }
    SwitchRow("רק אנשים פרטיים – בלי קבוצות", hideGroups) { hideGroups = it; prefs.hideGroups = it }
    SwitchRow("להקריא הודעה חדשה בנהיגה", announce) { announce = it; prefs.msgAnnounce = it }
    SwitchRow("מצב פרטיות – רק שם השולח", privacy) { privacy = it; prefs.msgPrivacy = it }
    Text(
        if (privacy) "עוזי יגיד רק \"הודעה חדשה מדני\". התוכן – רק כשמבקשים \"מה כתב דני\"."
        else "עוזי מקריא גם את תוכן ההודעה (נוסעים ישמעו).",
        fontSize = 14.sp, color = Color.LightGray,
    )
    var hideCodes by remember { mutableStateOf(prefs.hideCodes) }
    SwitchRow("לא להקריא קודי אימות בנהיגה", hideCodes) { hideCodes = it; prefs.hideCodes = it }
    Text(
        "להשתיק הקראות לזמן קצר: \"שקט לרבע שעה\". לחזור: \"תחזור להקריא\". לשמוע שוב: \"תחזור על זה\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(6.dp))
    SwitchRow("שעות שקטות", quiet) { quiet = it; prefs.quietEnabled = it }
    if (quiet) {
        Text("בלי הקראה ובלי חלון הודעה (גם פניות סניף). ההודעות נשמרות ל\"מה פספסתי\".", fontSize = 14.sp, color = Color.LightGray)
        TimeChips("מ-", from, listOf("20:00", "21:00", "22:00", "23:00", "00:00")) { from = it; prefs.quietFrom = it }
        TimeChips("עד", to, listOf("05:00", "06:00", "07:00", "08:00", "09:00")) { to = it; prefs.quietTo = it }
    }
    Spacer(Modifier.height(10.dp))
    WhatsAppSendSettings()
    Spacer(Modifier.height(10.dp))
    FavoritesSettings(prefs)
}

/** אנשי קשר מועדפים: בחירה מאנשי הקשר, כינוי, הקראה רק ממועדפים, עקיפת שעות שקטות */
@Composable
private fun AutoReplySettings(prefs: Prefs) {
    var on by remember { mutableStateOf(prefs.autoReply) }
    var text by remember { mutableStateOf(prefs.autoReplyText) }
    SwitchRow("🚗 לענות אוטומטית למועדפים כשאני נוהג", on) { on = it; prefs.autoReply = it }
    Text(
        "ההודעה נשלחת לבד, בלי לשאול אותך: רק במצב נהיגה, רק למועדפים ברשימה, פעם אחת לכל אחד בנסיעה, ולא בקבוצות.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    if (on) OutlinedTextField(
        value = text,
        onValueChange = { text = it; prefs.autoReplyText = it },
        label = { Text("מה לשלוח") },
        placeholder = { Text(AutoReply.DEFAULT_TEXT) },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun FavoritesSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    var favs by remember { mutableStateOf(Favorites.all(ctx)) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WhatsApp.Contact>>(emptyList()) }
    var favOnly by remember { mutableStateOf(prefs.favOnlyAnnounce) }
    var favQuiet by remember { mutableStateOf(prefs.favBreakQuiet) }
    LaunchedEffect(query) {
        delay(250)
        results = if (query.trim().length >= 2) WhatsApp.searchContacts(ctx, query) else emptyList()
    }

    Text("⭐ אנשי קשר מועדפים", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text(
        "כינוי = איך אתה קורא להם (\"אמא\", \"אשתי\"). אומרים \"שלח הודעה לאמא\" ועוזי שואל מה לכתוב. " +
            "במסך הנהיגה – כפתור לכל מועדף.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    favs.forEach { f ->
        var nick by remember(f) { mutableStateOf(f.nick) }
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.phone, fontSize = 12.sp, color = Color.LightGray)
            }
            OutlinedTextField(
                value = nick,
                onValueChange = { nick = it; Favorites.setNick(ctx, f, it) },
                label = { Text("כינוי") },
                singleLine = true,
                modifier = Modifier.width(120.dp),
            )
            TextButton(onClick = { Favorites.remove(ctx, f); favs = Favorites.all(ctx) }) { Text("✕") }
        }
    }
    if (favs.isNotEmpty()) AutoReplySettings(prefs)
    if (!adding) {
        OutlinedButton(onClick = { adding = true }) { Text("➕ הוסף מועדף") }
    } else if (!WhatsApp.hasContacts(ctx)) {
        Text("קודם לאשר אנשי קשר (למעלה).", fontSize = 14.sp, color = ErrorRed)
    } else {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("חפש שם באנשי הקשר") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        results.forEach { c ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        Favorites.add(ctx, Favorite(c.name, c.phone))
                        favs = Favorites.all(ctx)
                        query = ""
                        adding = false
                    }
                    .padding(vertical = 8.dp),
            ) {
                Text("⭐ ${c.name}", fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(c.phone, fontSize = 13.sp, color = Color.LightGray)
            }
        }
        TextButton(onClick = { adding = false; query = "" }) { Text("סגור") }
    }
    Spacer(Modifier.height(6.dp))
    SwitchRow("בנהיגה להקריא רק הודעות ממועדפים", favOnly) { favOnly = it; prefs.favOnlyAnnounce = it }
    SwitchRow("מועדפים עוקפים שעות שקטות", favQuiet) { favQuiet = it; prefs.favBreakQuiet = it }
}

/** הודעה חדשה בוואטסאפ: אנשי קשר + שליחה אוטומטית (נגישות) */
@Composable
private fun WhatsAppSendSettings() {
    val ctx = LocalContext.current
    var contacts by remember { mutableStateOf(WhatsApp.hasContacts(ctx)) }
    var auto by remember { mutableStateOf(WhatsApp.autoSendOn(ctx)) }
    fun callOk() = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CALL_PHONE) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var phone by remember { mutableStateOf(callOk()) }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contacts = it }
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { phone = it }
    LaunchedEffect(Unit) {
        while (true) {
            phone = callOk()
            contacts = WhatsApp.hasContacts(ctx)
            auto = WhatsApp.autoSendOn(ctx)
            delay(1500)
        }
    }
    Text("✉️ הודעה חדשה בוואטסאפ", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    var waApp by remember { mutableStateOf(Prefs(ctx).waApp) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("שליחה ושיחות דרך:", fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
        for ((key, label) in listOf("" to "💼 עסקי", "wa" to "💬 רגיל")) {
            val sel = waApp == key || (key == "" && waApp == "w4b")
            Text(
                label, fontSize = 14.sp, color = if (sel) Color.Black else Color.White,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (sel) ChatAccent else Color(0x22FFFFFF))
                    .clickable { waApp = key; Prefs(ctx).waApp = key }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
    Text(
        "גם למי שלא כתב לך: \"שלח הודעה לאמא שאני מאחר\", \"תכתוב בוואטסאפ לדני כהן שאני בדרך\". " +
            "עוזי מוצא את השם באנשי הקשר, מקריא ושואל \"כן או לא?\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    if (contacts) {
        Text("✅ גישה לאנשי קשר", fontSize = 14.sp)
    } else {
        OutlinedButton(onClick = { askContacts.launch(android.Manifest.permission.READ_CONTACTS) }) { Text("👤 אשר אנשי קשר") }
    }
    Text(
        "שיחות: \"תתקשר לאמא\" (טלפון), \"תתקשר לאמא בוואטסאפ\", \"שיחת וידאו עם אמא\" – אחרי \"כן\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    if (phone) {
        Text("✅ חיוג ישיר", fontSize = 14.sp)
    } else {
        OutlinedButton(onClick = { askPhone.launch(android.Manifest.permission.CALL_PHONE) }) { Text("📞 אשר חיוג ישיר") }
    }
    if (auto) {
        Text("✅ שליחה אוטומטית פעילה – עוזי לוחץ \"שלח\" לבד", fontSize = 14.sp)
    } else {
        Text(
            "בלי שליחה אוטומטית – וואטסאפ ייפתח עם ההודעה כתובה ותצטרך ללחוץ שלח. " +
                "להפעלה: לחץ למטה ← \"עוזי – שליחה אוטומטית בוואטסאפ\" ← הפעל. " +
                "אם זה אפור/חסום: \"פרטי האפליקציה\" ← ⋮ למעלה ← \"אפשר הגדרות מוגבלות\", ואז שוב.",
            fontSize = 14.sp, color = Color.LightGray,
        )
        Row {
            OutlinedButton(onClick = { WhatsApp.openAccessibilitySettings(ctx) }) { Text("🤖 הפעל שליחה אוטומטית") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { Hub.openAppInfo(ctx) }) { Text("פרטי האפליקציה") }
        }
    }
}

@Composable
private fun TimeChips(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, modifier = Modifier.width(34.dp))
        for (o in options) {
            val sel = value == o
            Text(
                o,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = if (sel) Color.Black else Color.White,
                modifier = Modifier
                    .weight(1f)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (sel) ChatAccent else Color(0x22FFFFFF))
                    .clickable { onPick(o) }
                    .padding(vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun BranchSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(prefs.branchAnnounce) }
    var all by remember { mutableStateOf(prefs.branchAnnounceAll) }
    Text(
        if (Branch.installed(ctx)) "מחובר לאפליקציית פניות סניף. אפשר לשאול: \"כמה פניות פתוחות?\", \"מה הדחוף בסניף?\", " +
            "\"מה כתב כהן?\", \"תסגור את הפנייה של כהן\", \"תזכיר לי מחר בעשר לחזור לכהן\"."
        else "אפליקציית פניות סניף לא מותקנת.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    SwitchRow("להקריא בנהיגה פנייה חדשה (שם + סוג)", on) { on = it; prefs.branchAnnounce = it }
    if (on) SwitchRow("כל פנייה – לא רק תלונות, תקלות ולקוחות חשובים", all) { all = it; prefs.branchAnnounceAll = it }
}


// ───────────── סיכום בוקר ─────────────

@Composable
private fun MorningSettings(prefs: Prefs, locationGranted: Boolean, onRequestLocation: () -> Unit) {
    val ctx = LocalContext.current
    var onCar by remember { mutableStateOf(prefs.morningOnCar) }
    var time by remember { mutableStateOf(prefs.morningTime) }
    Text(
        "יומן, מזג אוויר, זמן נסיעה לעבודה (בלי פקקים), פניות בסניף ורשימת קניות. " +
            "אפשר לבקש בכל רגע: \"סיכום בוקר\" או \"בוקר טוב\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    SwitchRow("להקריא כשמתחברים לרכב בבוקר (פעם ביום, עד 11:00)", onCar) { onCar = it; prefs.morningOnCar = it }
    Spacer(Modifier.height(6.dp))
    Text("התראה יומית עם הסיכום:", fontSize = 15.sp)
    Row(Modifier.fillMaxWidth()) {
        for ((label, value) in listOf("כבוי" to "", "6:30" to "06:30", "7:00" to "07:00", "7:30" to "07:30", "8:00" to "08:00")) {
            val sel = time == value
            Text(
                label,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = if (sel) Color.Black else Color.White,
                modifier = Modifier
                    .weight(1f)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (sel) Color(0xFFFFB86B) else Color(0x22FFFFFF))
                    .clickable {
                        time = value
                        prefs.morningTime = value
                        Morning.schedule(ctx)
                    }
                    .padding(vertical = 10.dp),
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    if (locationGranted) {
        Text("✅ מיקום מאושר – מזג אוויר וזמן נסיעה לפי איפה שאתה", fontSize = 14.sp, color = Color.LightGray)
    } else {
        Text(
            "בלי מיקום – מזג אוויר לפי כתובת הבית (הגדרות ← ניווט). עדיף לאשר מיקום:",
            fontSize = 14.sp, color = Color.LightGray,
        )
        OutlinedButton(onClick = onRequestLocation) { Text("📍 אשר מיקום") }
    }
    if (prefs.workAddress.isBlank()) {
        Text("לזמן נסיעה לעבודה – שמור כתובת עבודה בהגדרות ← ניווט.", fontSize = 13.sp, color = Color.LightGray)
    }
}


// ───────────── משימות וסדר יום ─────────────

@Composable
fun TasksScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val v = Tasks.version
    var typed by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(0) } // 0 היום, 1 מחר, -1 בלי תאריך
    var important by remember { mutableStateOf(false) }
    val today = remember(v) { Tasks.today(ctx) }
    val tomorrow = remember(v) { Tasks.forDay(ctx, Tasks.dayKey(1)) }
    val later = remember(v) { Tasks.later(ctx) }
    val undated = remember(v) { Tasks.undated(ctx) }

    fun add() {
        val text = typed.trim()
        if (text.isEmpty()) return
        val p = Tasks.parse(text, if (target == -1) "" else Tasks.dayKey(target))
        Tasks.add(ctx, p.text.ifBlank { text }, p.day, p.minute, p.important || important)
        typed = ""
        important = false
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(LuxInk, Color(0xFF111118), Color(0xFF0C0C12))))) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text("המשימות שלי", fontSize = 26.sp, fontWeight = FontWeight.Light, color = Color.White)
                    val open = today.count { !it.done }
                    Text(
                        if (today.isEmpty()) "אין משימות להיום" else "היום: ${today.size - open} מתוך ${today.size} בוצעו",
                        fontSize = 13.sp, color = Gold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // הוספה
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = { Text("משימה חדשה… (אפשר: מחר בעשר להתקשר לבנק)", color = LuxMuted) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold.copy(alpha = 0.7f), unfocusedBorderColor = Gold.copy(alpha = 0.25f),
                    cursorColor = Gold, focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = {
                    Box(
                        Modifier.padding(end = 6.dp).size(38.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFFF0D9A8), Gold, Color(0xFFB08A4E))))
                            .clickable { add() },
                        contentAlignment = Alignment.Center,
                    ) { Text("+", fontSize = 22.sp, color = LuxInk, fontWeight = FontWeight.Bold) }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                for ((k, label) in listOf(0 to "היום", 1 to "מחר", -1 to "בלי תאריך")) {
                    val sel = target == k
                    Text(
                        label, fontSize = 14.sp, color = if (sel) LuxInk else Color(0xFFD6D6DE),
                        modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (sel) Gold else Color.Transparent)
                            .border(1.dp, if (sel) Gold else Hairline, RoundedCornerShape(16.dp))
                            .clickable { target = k }.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
                Text(
                    if (important) "★ חשוב" else "☆ חשוב", fontSize = 14.sp, color = Gold,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { important = !important }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                TaskSection("היום", today, ctx)
                TaskSection("מחר", tomorrow, ctx)
                TaskSection("בהמשך", later, ctx, showDay = true)
                TaskSection("בלי תאריך", undated, ctx)
                if (today.isEmpty() && tomorrow.isEmpty() && later.isEmpty() && undated.isEmpty()) {
                    Text(
                        "אין עדיין משימות. אפשר להקליד למעלה, או לומר לעוזי:\n" +
                            "\"תוסיף משימה להיום ספירת מזומן\"\n\"תוסיף משימה למחר בעשר להתקשר לבנק, חשוב\"\n" +
                            "\"מה סדר היום?\" · \"סיימתי ספירת מזומן\" · \"תעביר את הבנק למחר\"",
                        fontSize = 14.sp, color = LuxMuted, lineHeight = 22.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskSection(title: String, list: List<Task>, ctx: android.content.Context, showDay: Boolean = false) {
    if (list.isEmpty()) return
    Text(title, fontSize = 12.sp, color = LuxMuted, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp))
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(LuxSurface).border(1.dp, Hairline, shape)) {
        list.forEachIndexed { i, t ->
            if (i > 0) Box(Modifier.padding(start = 52.dp).fillMaxWidth().height(1.dp).background(Hairline))
            Row(
                Modifier.fillMaxWidth().clickable { Tasks.setDone(ctx, t.id, !t.done) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(if (t.done) Gold else Color.Transparent)
                        .border(1.5.dp, if (t.done) Gold else Gold.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (t.done) Text("✓", fontSize = 15.sp, color = LuxInk, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                if (t.photo.isNotEmpty()) {
                    PhotoThumb(t, 44)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        t.text, fontSize = 16.sp,
                        color = if (t.done) LuxMuted else Color.White,
                        textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    )
                    val meta = listOfNotNull(
                        if (showDay) Tasks.dayName(t.day) else null,
                        if (t.minute >= 0) Tasks.hm(t.minute) else null,
                        if (Tasks.overdue(t)) "מאתמול" else null,
                        t.photoNote.takeIf { it.isNotEmpty() },
                    )
                    if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 12.sp, color = if (Tasks.overdue(t)) Color(0xFFFFB4A8) else Gold)
                }
                Text(
                    if (t.important) "★" else "☆", fontSize = 18.sp, color = Gold,
                    modifier = Modifier.clip(CircleShape).clickable { Tasks.toggleImportant(ctx, t.id) }.padding(6.dp),
                )
                if (!t.done && t.day != Tasks.dayKey(1)) {
                    Text(
                        "מחר", fontSize = 12.sp, color = LuxMuted,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { Tasks.moveTo(ctx, t.id, Tasks.dayKey(1)) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
                Text(
                    "✕", fontSize = 15.sp, color = LuxMuted,
                    modifier = Modifier.clip(CircleShape).clickable { Tasks.remove(ctx, t.id) }.padding(6.dp),
                )
            }
        }
    }
}


/** תמונה ממוזערת של משימת תמונה (קובץ פרטי, פענוח מוקטן + סיבוב EXIF) */
@Composable
private fun PhotoThumb(t: Task, sizeDp: Int) {
    val ctx = LocalContext.current
    val bmp = remember(t.id, t.photo) {
        try {
            val f = Tasks.photoFile(ctx, t) ?: return@remember null
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
            val raw = android.graphics.BitmapFactory.decodeFile(
                f.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return@remember null
            val rot = when (android.media.ExifInterface(f.absolutePath)
                .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rot == 0f) raw else android.graphics.Bitmap.createBitmap(
                raw, 0, 0, raw.width, raw.height,
                android.graphics.Matrix().apply { postRotate(rot) }, true,
            )
        } catch (e: Exception) { null }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(), contentDescription = "תמונת המשימה",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp).clip(RoundedCornerShape(10.dp))
                .border(1.dp, Gold.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            Modifier.size(sizeDp.dp).clip(RoundedCornerShape(10.dp)).background(Gold.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Text("📌", fontSize = 18.sp) }
    }
}

/** משימות תמונה פתוחות של היום במסך הבית – תמונה, סוג/הערה, מועד וסגירה בלחיצה */
@Composable
private fun PhotoTasksCard(a: DashActions) {
    val ctx = LocalContext.current
    val v = Tasks.version
    val list = remember(v) { Tasks.openPhotoToday(ctx) }
    if (list.isEmpty()) return
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(LuxSurface)
            .border(1.dp, Gold.copy(alpha = 0.4f), shape)
            .clickable(onClick = a.onOpenTasks)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text("📌 משימות תמונה", fontSize = 12.sp, color = Gold, letterSpacing = 1.sp)
        Spacer(Modifier.height(6.dp))
        list.take(3).forEach { t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PhotoThumb(t, 40)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.text, fontSize = 15.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(
                        if (t.minute >= 0) Tasks.hm(t.minute) else null,
                        if (Tasks.overdue(t)) "מאתמול" else null,
                    )
                    if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 12.sp, color = Gold)
                }
                Text(
                    "✓ בוצע", fontSize = 13.sp, color = Gold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .clickable { Tasks.setDone(ctx, t.id, true) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        if (list.size > 3) Text("ועוד ${list.size - 3}…", fontSize = 12.sp, color = LuxMuted)
    }
    Spacer(Modifier.height(10.dp))
}

/** בחירת קול עברי: אוטומטי (הכי ברור שמותקן) או קול מסוים. כל בחירה משמיעה דוגמה. */
@Composable
private fun VoicePicker(onTest: () -> Unit) {
    val ctx = LocalContext.current
    val speaker = remember { Assistant.get(ctx).speaker }
    var chosen by remember { mutableStateOf(speaker.voiceName) }
    var voices by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    Text("קול", fontSize = 15.sp, color = Color.White)
    Text(
        "אם הקול לא ברור – נסה קול אחר. הכי טוב: מנוע \"Speech Services by Google\" עם עברית מותקנת.",
        fontSize = 13.sp, color = LuxMuted,
    )
    if (voices == null) {
        OutlinedButton(onClick = { voices = speaker.hebrewVoices() }) { Text("🎙️ בחר קול") }
    } else {
        Choice("אוטומטי (הכי ברור שמותקן)", chosen.isBlank()) { chosen = ""; speaker.voiceName = ""; onTest() }
        voices.orEmpty().forEach { (name, label) ->
            Choice(label, chosen == name) { chosen = name; speaker.voiceName = name; onTest() }
        }
        if (voices.orEmpty().isEmpty()) Text("לא נמצאו קולות עבריים במנוע ההקראה.", fontSize = 13.sp, color = LuxMuted)
        OutlinedButton(onClick = { HebrewSpeech.openTtsSettings(ctx) }) { Text("⚙️ הגדרות הקראה של הטלפון") }
    }
}

@Composable
private fun MuseSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(prefs.museUrl) }
    var token by remember { mutableStateOf(prefs.museToken) }
    var show by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    Text("אמור \"שאל את מיוז…\" או \"תעביר למיוז…\". מיוז עונה תוך כמה דקות, ועוזי מודיע. \"מה מיוז ענה\" – להקריא.", fontSize = 14.sp, color = Color.LightGray)
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = url, onValueChange = { url = it; prefs.museUrl = it },
        label = { Text("כתובת השרת") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = token, onValueChange = { token = it; prefs.museToken = it },
        label = { Text("טוקן") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    TextButton(onClick = { show = !show }) { Text(if (show) "הסתר טוקן" else "הצג טוקן") }
    Button(onClick = {
        result = "בודק…"
        scope.launch { result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Muse.test(ctx) } }
    }) { Text("בדיקת חיבור") }
    if (result.isNotEmpty()) Text(result, fontSize = 15.sp)
}

// ───────────── היום שלי (יומן עוזי) ─────────────

@Composable
fun DayPlanScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var offset by remember { mutableStateOf(0) }
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis() / 60_000; kotlinx.coroutines.delay(30_000) } }
    val now = System.currentTimeMillis()
    val data = remember(offset, tick) {
        try {
            val st = DayPlan.store(ctx)
            if (!st.available()) null else DayPlan.dayRange(now, offset).let { (a, b) -> st.list(a, b).filter { !it.allDay }.sortedBy { it.begin } }
        } catch (e: Exception) { null }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(LuxInk, Color(0xFF111118), Color(0xFF0C0C12))))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה", tint = Color.White) }
                Text("היום שלי", fontSize = 26.sp, fontWeight = FontWeight.Light, color = Color.White, modifier = Modifier.weight(1f))
                listOf("היום" to 0, "מחר" to 1).forEach { (l, o) ->
                    Text(
                        l, fontSize = 15.sp, color = if (offset == o) LuxInk else Gold,
                        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (offset == o) Gold else Color.Transparent).border(1.dp, Gold, RoundedCornerShape(14.dp))
                            .clickable { offset = o }.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            DayPlanBody(ctx, data, offset, now)
            Spacer(Modifier.height(16.dp))
            Text("בקול: \"תשבץ לי הכנת דוח מחר בבוקר\", \"מה הבלוק הבא\", \"תזיז את הפגישה בשעה\", \"תבטל את הפגישה עם כהן\".", fontSize = 13.sp, color = Color.Gray)
        }
    }
}

@Composable
private fun DayPlanBody(ctx: android.content.Context, data: List<Block>?, offset: Int, now: Long) {
    if (data == null) {
        Text(DayPlan.unavailableText(ctx), fontSize = 16.sp, color = Color.White)
    } else {
        val (cur, next) = if (offset == 0) DayPlan.nowAndNext(data, now) else null to data.firstOrNull()
        if (cur != null) PlanCard("עכשיו", cur, true)
        if (next != null) PlanCard("הבא", next, false)
        DayPlan.crowded(data.filter { it.end > now })?.let { Text("⚠️ היום צפוף: $it", color = Color(0xFFFFB347), fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        val rest = data.filter { it.end > now && it.id != cur?.id && it.id != next?.id }
        if (data.isEmpty()) Text("אין בלוקים ${if (offset == 0) "היום" else "מחר"}.", color = Color.LightGray, fontSize = 16.sp)
        if (rest.isNotEmpty()) {
            Text(if (offset == 0) "מה נשאר היום" else "בהמשך", color = Gold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            rest.forEach { PlanRow(it) }
        }
    }
}

@Composable
private fun PlanCard(label: String, b: Block, strong: Boolean) {
    val col = Color(b.kind.color)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp))
            .background(col.copy(alpha = if (strong) 0.20f else 0.10f)).border(1.dp, col.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Text(label, color = col, fontSize = 13.sp)
        Text(b.title, color = Color.White, fontSize = if (strong) 24.sp else 20.sp)
        Text(DayPlan.span(b) + " · " + b.kind.label, color = Color.LightGray, fontSize = 14.sp)
    }
}

@Composable
private fun PlanRow(b: Block) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(5.dp).height(34.dp).clip(RoundedCornerShape(3.dp)).background(Color(b.kind.color)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(b.title, color = if (b.background) Color.LightGray else Color.White, fontSize = 16.sp)
            Text(DayPlan.span(b), color = Color.Gray, fontSize = 13.sp)
        }
    }
}
