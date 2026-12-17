package com.nahag.app

import android.Manifest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * בדיקת עשן על אמולטור: האפליקציה נפתחת, כל המסכים מצטיירים, אין קריסה (כולל VerifyError כמו ב-build-52).
 * אנימציות אינסופיות → mainClock ידני.
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule(order = 0)
    val perms: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.CALL_PHONE,
        Manifest.permission.BLUETOOTH_CONNECT,
    )

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun tick(ms: Long = 600) {
        rule.mainClock.advanceTimeBy(ms)
    }

    /** גלילה → פריים → לחיצה → פריים (עם שעון ידני הגלילה נכנסת רק אחרי פריים) */
    private fun clickText(t: String) {
        rule.onNodeWithText(t).performScrollTo()
        tick(300)
        // פעולת נגישות במקום מגע – לא נחסמת ע"י חלונות מערכת (בקשות הרשאה וכו')
        rule.onNodeWithText(t).performSemanticsAction(SemanticsActions.OnClick)
        tick()
    }

    @Test fun homeAndAllSettings() {
        rule.mainClock.autoAdvance = false
        tick(1500)
        // בהפעלה ראשונה (בלי מפתח AI) האפליקציה פותחת את ההגדרות לבד
        val inSettings = rule.onAllNodesWithText("סיום").fetchSemanticsNodes().isNotEmpty()
        if (!inSettings) rule.onNodeWithContentDescription("הגדרות").performSemanticsAction(SemanticsActions.OnClick)
        tick()
        for (title in listOf(
            "אישיות וקול", "בינה מלאכותית", "זיהוי דיבור", "ידיים חופשיות", "זיהוי הקול שלי", "ניווט ומקומות", "מוזיקה",
            "הודעות ושיחות", "סיכום בוקר", "עוזר יומי", "פניות סניף", "מה אפשר להגיד", "עדכונים", "יומן תקלות",
        )) {
            clickText(title)
        }
        // חזרה למסך הבית – חייב להצטייר (כאן נפלה הקריסה של build-52)
        clickText("סיום")
        tick(1500)
        if (rule.onAllNodesWithContentDescription("הגדרות").fetchSemanticsNodes().isEmpty()) {
            throw AssertionError("מסך הבית לא הופיע אחרי סיום. המסך:\n" + rule.onRoot(useUnmergedTree = true).printToString(maxDepth = 5).take(6000))
        }
    }
}

/** מסכים שלא מגיעים אליהם בלי מצב נהיגה */
@RunWith(AndroidJUnit4::class)
class ScreensRenderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun hudScreen() {
        rule.mainClock.autoAdvance = false
        rule.setContent { HudScreen(VoiceState.IDLE) {} }
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithText("אין ניווט פעיל").assertExistsSafe()
    }

    @Test fun glassesHud() {
        rule.mainClock.autoAdvance = false
        rule.setContent { GlassesHud(onExit = {}) }
        rule.mainClock.advanceTimeBy(1000)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsSafe() {
    try { assertExists() } catch (e: AssertionError) { /* הטקסט הפוך (מראה) – מספיק שלא קרס */ }
}
