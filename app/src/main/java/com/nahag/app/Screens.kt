package com.nahag.app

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFF4FC3F7)
private val Listening = Color(0xFF66BB6A)
private val Thinking = Color(0xFFFFB74D)
private val Speaking = Color(0xFFEF5350)
private val ErrorRed = Color(0xFFFF8A80)

@Composable
fun NahagTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Color(0xFF0D1B2A),
            surface = Color(0xFF0D1B2A),
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}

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
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("נהג", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onNewConversation) {
                Icon(Icons.Filled.Refresh, contentDescription = "שיחה חדשה")
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "הגדרות")
            }
        }

        Text(modeLabel, fontSize = 16.sp, color = Color.LightGray, modifier = Modifier.fillMaxWidth())

        if (updateBanner != null) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onUpdate,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32), contentColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(updateBanner, fontSize = 18.sp)
            }
        }

        Spacer(Modifier.height(24.dp))

        val (color, label) = when (state) {
            VoiceState.IDLE -> Accent to "🎤\nדבר"
            VoiceState.LISTENING -> Listening to "מקשיב…\n(לחץ לסיום)"
            VoiceState.THINKING -> Thinking to (status.ifBlank { "חושב…" } + "\n(לחץ לביטול)")
            VoiceState.SPEAKING -> Speaking to "■\nעצור"
        }
        Button(
            onClick = onMainButton,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black),
            modifier = Modifier.size(260.dp),
        ) {
            Text(label, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 38.sp)
        }

        Spacer(Modifier.height(24.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            if (heard.isNotBlank()) {
                Text("אמרת: $heard", fontSize = 18.sp, color = Color.LightGray)
                Spacer(Modifier.height(12.dp))
            }
            if (answer.isNotBlank()) {
                Text(answer, fontSize = 24.sp)
                Spacer(Modifier.height(12.dp))
            }
            if (error != null) {
                Text(error, fontSize = 18.sp, color = ErrorRed)
            }
        }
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
        Text(
            "כדי שזיהוי הדיבור יעבוד גם בלי אינטרנט: הגדרות הטלפון ← Google ← שירותים לחיפוש, " +
                "Assistant וקול (או 'קול') ← זיהוי דיבור אופליין ← הורד עברית.",
            fontSize = 14.sp, color = Color.LightGray,
        )
        Spacer(Modifier.height(16.dp))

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
