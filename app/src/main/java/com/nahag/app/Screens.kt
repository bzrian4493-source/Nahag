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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
fun SettingsScreen(prefs: Prefs, onTestVoice: (Float) -> Unit, onBack: () -> Unit) {
    var apiKey by remember { mutableStateOf(prefs.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(prefs.model) }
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

        Text("מפתח Claude API", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("יוצרים ב-console.anthropic.com ← API Keys. נשמר רק בטלפון.", fontSize = 14.sp, color = Color.LightGray)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it; prefs.apiKey = it },
            placeholder = { Text("sk-ant-…") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "הסתר מפתח" else "הצג מפתח") }

        Spacer(Modifier.height(16.dp))
        Text("מודל", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Prefs.MODELS.forEach { (id, title) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = model == id, onClick = { model = id; prefs.model = id })
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(selected = model == id, onClick = { model = id; prefs.model = id })
                Text(title, fontSize = 16.sp)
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
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("סיום", fontSize = 20.sp)
        }
    }
}
