package com.nahag.app

import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** הגדרות "זיהוי הקול שלי" + ההקלטה (VoiceWake) */
@Composable
internal fun VoiceWakeSettings(prefs: Prefs, onRequestOverlay: () -> Unit) {
    val c = LocalContext.current
    var enrolled by remember { mutableStateOf(VoiceWake.enrolled(c)) }
    var recording by remember { mutableStateOf(false) }
    Text(
        "עוזי לומד איך אתה אומר \"היי עוזי\", ומקשיב לזה גם כשהוא סגור. ההקלטות נשארות בטלפון.",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(8.dp))
    if (!VoiceWake.supported()) {
        Text("צריך Android 10 ומעלה.", fontSize = 15.sp)
    } else if (recording || !enrolled) {
        VoiceWakeEnroll(prefs) {
            enrolled = VoiceWake.enrolled(c)
            recording = false
        }
        if (enrolled) OutlinedButton(onClick = { recording = false }) { Text("ביטול") }
    } else {
        VoiceWakeControls(prefs, onRequestOverlay, onAgain = { recording = true }, onDelete = {
            VoiceWake.delete(c)
            enrolled = false
        })
    }
    Spacer(Modifier.height(8.dp))
    Text(
        "ניסיוני. כשהוא פעיל תופיע נקודה ירוקה של מיקרופון, והסוללה תתרוקן מהר יותר. " +
            "כשעוזי הוא העוזר הראשי של הטלפון, ההאזנה חוזרת לבד אחרי הדלקה. אחרת צריך לפתוח את עוזי פעם אחת.",
        fontSize = 13.sp, color = Color.LightGray,
    )
}

@Composable
private fun VoiceWakeControls(prefs: Prefs, onRequestOverlay: () -> Unit, onAgain: () -> Unit, onDelete: () -> Unit) {
    val c = LocalContext.current
    var on by remember { mutableStateOf(prefs.voiceWake) }
    var sens by remember { mutableStateOf(prefs.voiceWakeSensitivity) }
    var mode by remember { mutableStateOf(prefs.voiceWakeMode) }
    var full by remember { mutableStateOf(prefs.lockedFull) }
    var drive by remember { mutableStateOf(prefs.voiceWakeDrive) }
    SwitchRow("להקשיב ל\"היי עוזי\" בקול שלי", on) { on = it; prefs.voiceWake = it; VoiceWake.sync(c) }
    if (on) {
        if (VoiceWake.status.isNotEmpty()) Text(VoiceWake.status, fontSize = 15.sp)
        if (VoiceWake.last.isNotEmpty()) Text("אחרון: ${VoiceWake.last}", fontSize = 15.sp)
    }
    if (!Settings.canDrawOverlays(c)) {
        Text("כדי שהחלון של עוזי יעלה מעל אפליקציות אחרות צריך אישור. בלעדיו הוא יענה רק בקול.", fontSize = 14.sp, color = Color.LightGray)
        OutlinedButton(onClick = onRequestOverlay) { Text("אשר הצגה מעל אפליקציות") }
    }
    Spacer(Modifier.height(8.dp))
    Text("רגישות", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    listOf(2 to "גבוהה – אם הוא מפספס אותך", 1 to "רגילה", 0 to "נמוכה – אם הוא מתעורר סתם").forEach { (v, t) ->
        Choice(t, sens == v) { sens = v; prefs.voiceWakeSensitivity = v }
    }
    Spacer(Modifier.height(8.dp))
    Text("מתי להקשיב", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    listOf(
        WakePolicy.BALANCED to "מאוזן – כשהמסך דלוק, ובטעינה גם כשהוא כבוי",
        WakePolicy.OPEN_ONLY to "חסכוני – רק כשהטלפון פתוח",
        WakePolicy.ALWAYS to "תמיד – גם במסך כבוי בלי טעינה (הרבה יותר סוללה)",
    ).forEach { (v, t) -> Choice(t, mode == v) { mode = v; prefs.voiceWakeMode = v } }
    Text("תמיד נעצר ב־15% סוללה, בשיחה, וכשאפליקציה אחרת מקליטה.", fontSize = 13.sp, color = Color.LightGray)
    Spacer(Modifier.height(8.dp))
    SwitchRow("לענות על הכול גם כשהטלפון נעול", full) { full = it; prefs.lockedFull = it }
    Text(
        "כבוי: במסך נעול רק שעה, מוזיקה, פנס, טיימר ומזג אוויר. דלוק: מי שיעיר את עוזי יוכל לשמוע גם הודעות.",
        fontSize = 13.sp, color = Color.LightGray,
    )
    SwitchRow("גם בנהיגה, במקום הזיהוי הרגיל", drive) {
        drive = it; prefs.voiceWakeDrive = it; Assistant.get(c).refreshHandsFree()
    }
    Text("כבוי: בנהיגה הוא נכנס רק כגיבוי, אם הזיהוי הרגיל נכשל. ברעש של רכב הוא מדייק פחות.", fontSize = 13.sp, color = Color.LightGray)
    Spacer(Modifier.height(8.dp))
    Text(
        if (prefs.voiceWakeVerify.isEmpty()) "ℹ️ בטלפון הזה אין אימות נוסף, ולכן עוזי מחמיר יותר. אפשר לומר \"היי עוזי\", לחכות לצליל ואז לדבר."
        else "✅ כל התעוררות מאומתת בזיהוי הדיבור. אפשר לומר ברצף: \"היי עוזי, מה השעה\".",
        fontSize = 14.sp, color = Color.LightGray,
    )
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onAgain) { Text("הקלט מחדש") }
    OutlinedButton(onClick = onDelete) { Text("מחק את ההקלטות") }
}

@Composable
private fun VoiceWakeEnroll(prefs: Prefs, onDone: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val assistant = remember { Assistant.get(c) }
    var clips by remember { mutableStateOf(listOf<ShortArray>()) }
    var note by remember { mutableStateOf("במקום שקט, בקול רגיל, כמו שתדבר אליו ביום־יום.") }
    var busy by remember { mutableStateOf(false) }
    // בזמן ההקלטה "היי עוזי" לא תופס את המיקרופון
    DisposableEffect(Unit) {
        assistant.holdMic(true)
        onDispose { assistant.holdMic(false) }
    }

    suspend fun step() {
        if (!assistant.hasMic()) {
            note = "⚠️ אין הרשאת מיקרופון. פתח את מסך הבית של עוזי ולחץ על המיקרופון"
            return
        }
        VoiceWake.awaitReleased()
        kotlinx.coroutines.delay(300) // שההקשבה הקודמת תשתחרר
        note = "🔴 עכשיו: \"היי עוזי\""
        val x = withContext(Dispatchers.IO) { VoiceWake.record() }
        if (x == null) {
            note = "⚠️ המיקרופון תפוס. סגור אפליקציות שמקליטות ונסה שוב"
            return
        }
        val bad = withContext(Dispatchers.Default) {
            Kws.problem(x) ?: if (clips.size < 2) null else KwsModel(c).use { m ->
                val t = Kws.template(x, m)
                val others = clips.mapNotNull { Kws.template(it, m) }
                if (t == null) "לא שמעתי ברור. נסה שוב"
                else if (Kws.consistency(t, others) > 0.42) "זה נשמע אחרת מהקודמות. אמור בדיוק \"היי עוזי\""
                else null
            }
        }
        if (bad != null) {
            note = "⚠️ $bad"
            return
        }
        val all = clips + x
        clips = all
        if (all.size < VoiceWake.SAMPLES) {
            note = "✅ מצוין. עוד ${VoiceWake.SAMPLES - all.size}"
            return
        }
        note = "בודק… כמה שניות של שקט בבקשה"
        val mode = assistant.testVerify(all)
        withContext(Dispatchers.IO) { VoiceWake.save(c, all) }
        prefs.voiceWakeVerify = mode
        prefs.voiceWake = true
        VoiceWakeService.restart(c)
        onDone()
    }

    if (clips.isNotEmpty()) LinearProgressIndicator(progress = clips.size / VoiceWake.SAMPLES.toFloat(), modifier = Modifier.fillMaxWidth())
    Text(note, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    Button(
        enabled = !busy,
        onClick = {
            busy = true
            scope.launch {
                try {
                    step()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) { // גם אם המנוע לא נטען – לא קורסים
                    DiagLog.log("❌ הקלטת קול", "${e.javaClass.simpleName}: ${e.message}")
                    note = "⚠️ ההקלטה נכשלה. שלח לי את יומן התקלות"
                } finally {
                    busy = false
                }
            }
        },
    ) { Text("🎤 הקלטה ${(clips.size + 1).coerceAtMost(VoiceWake.SAMPLES)} מתוך ${VoiceWake.SAMPLES}") }
    Text("לחץ, ואמור \"היי עוזי\" כשמופיע העיגול האדום.", fontSize = 14.sp, color = Color.LightGray)
}
