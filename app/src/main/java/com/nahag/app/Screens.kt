package com.nahag.app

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
    driveMode: Boolean,
    wakeWordOn: Boolean,
    wakeStatus: String,
    onToggleDrive: () -> Unit,
    giant: Boolean,
) {
    val (color, label) = when (state) {
        VoiceState.IDLE -> Accent to (if (driveMode && wakeWordOn) "🎤\nדבר\nאו אמור \"היי נהג\"" else "🎤\nדבר")
        VoiceState.LISTENING -> Listening to (status.ifBlank { "מקשיב…" } + "\n(לחץ לסיום)")
        VoiceState.THINKING -> Thinking to (status.ifBlank { "חושב…" } + "\n(לחץ לביטול)")
        VoiceState.SPEAKING -> Speaking to "■\nעצור"
    }
    val textColor = if (giant) Color.Black else Color.Unspecified

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (giant) Modifier.background(color).clickable(onClick = onMainButton) else Modifier
            )
            .systemBarsPadding()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("נהג", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = textColor, modifier = Modifier.weight(1f))
            IconButton(onClick = onNewConversation) {
                Icon(Icons.Filled.Refresh, contentDescription = "שיחה חדשה", tint = if (giant) Color.Black else LocalContentColor.current)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "הגדרות", tint = if (giant) Color.Black else LocalContentColor.current)
            }
        }

        if (!giant) Text(modeLabel, fontSize = 16.sp, color = Color.LightGray, modifier = Modifier.fillMaxWidth())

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

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onToggleDrive,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (driveMode) Color(0xFF1B5E20) else Color(0xFF263238),
                contentColor = Color.White,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (driveMode) "🚗 מצב נהיגה פעיל – לחץ לכיבוי" else "🚗 הפעל מצב נהיגה", fontSize = 18.sp)
        }
        if (driveMode && wakeStatus.isNotBlank()) {
            Text(wakeStatus, fontSize = 16.sp, color = if (giant) Color.Black else Color.LightGray, modifier = Modifier.fillMaxWidth())
        }

        if (giant) {
            // כל המסך הוא כפתור – לוחצים בכל מקום
            Spacer(Modifier.weight(1f))
            Text(label, fontSize = 52.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 62.sp, color = Color.Black)
            Spacer(Modifier.weight(1f))
            if (answer.isNotBlank()) {
                Text(answer, fontSize = 24.sp, color = Color.Black, maxLines = 4, modifier = Modifier.fillMaxWidth())
            }
            if (error != null) {
                Text(error, fontSize = 18.sp, color = Color(0xFF8B0000), maxLines = 3, modifier = Modifier.fillMaxWidth())
            }
        } else {
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onMainButton,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black),
            modifier = Modifier.size(260.dp),
        ) {
            Text(label, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 36.sp)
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
        "פועלת במצב נהיגה. חינם. בלי אינטרנט – צריך עברית אופליין (הוראות למעלה). " +
            "אפשר גם בבת אחת: \"היי נהג, מה השעה\".",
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
    Text("אמור \"תודה\" או \"זהו\" כדי לסיים.", fontSize = 14.sp, color = Color.LightGray)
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
