package com.nahag.app

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** מערכת הניווט: Waze / גוגל מפות, זכירת הבחירה, אישור קולי, אפליקציה שלא מותקנת. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationTest {
    private lateinit var app: Application
    private val no: suspend (String) -> Boolean = { false }
    private val prompts = mutableListOf<String>()
    private val yes: suspend (String) -> Boolean = { prompts += it; true }

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        App.ctx = app
        app.getSharedPreferences("nahag", Context.MODE_PRIVATE).edit().clear().commit()
        Hud.on = false
        prompts.clear()
        shadowOf(app).clearNextStartedActivities()
    }

    private fun ask(s: String, confirm: suspend (String) -> Boolean = no) = runBlocking { LocalCommands.handle(s, app, confirm) }
    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    @Test fun defaultIsWaze() {
        assertEquals(NavigationProvider.WAZE, NavigationManager.lastProvider(app))
    }

    @Test fun saveGoogleMaps() {
        NavigationManager.saveProvider(app, NavigationProvider.GOOGLE_MAPS)
        assertEquals(NavigationProvider.GOOGLE_MAPS, NavigationManager.lastProvider(app))
    }

    @Test fun dashboardButtonFollowsChoice() {
        NavigationManager.saveProvider(app, NavigationProvider.GOOGLE_MAPS)
        assertEquals("מפות", NavigationManager.selected.value!!.shortLabel)
        ask("עבור לוויז")
        assertEquals("Waze", NavigationManager.selected.value!!.shortLabel)
    }

    @Test fun overlayRules() {
        assertTrue(NavOverlay.shouldShow(enabled = true, canDraw = true, hasNav = true, appOnScreen = false, dismissed = false))
        assertTrue(!NavOverlay.shouldShow(true, true, hasNav = false, appOnScreen = false, dismissed = false)) // אין ניווט
        assertTrue(!NavOverlay.shouldShow(true, true, true, appOnScreen = true, dismissed = false)) // עוזי על המסך
        assertTrue(!NavOverlay.shouldShow(true, canDraw = false, hasNav = true, appOnScreen = false, dismissed = false)) // אין הרשאה
        assertTrue(!NavOverlay.shouldShow(true, true, true, false, dismissed = true)) // נסגרה ב-✕
        assertTrue(!NavOverlay.shouldShow(enabled = false, canDraw = true, hasNav = true, appOnScreen = false, dismissed = false))
    }

    @Test fun overlayVoiceToggle() {
        assertTrue(Prefs(app).navOverlay) // ברירת מחדל דלוק
        assertNotNull(ask("תכבה את חלונית הניווט"))
        assertTrue(!Prefs(app).navOverlay)
        assertNotNull(ask("תפעיל חלונית ניווט"))
        assertTrue(Prefs(app).navOverlay)
    }

    @Test fun saveWaze() {
        NavigationManager.saveProvider(app, NavigationProvider.GOOGLE_MAPS)
        NavigationManager.saveProvider(app, NavigationProvider.WAZE)
        assertEquals(NavigationProvider.WAZE, NavigationManager.lastProvider(app))
    }

    @Test fun choiceSurvivesRestart() {
        Prefs(app).navProvider = NavigationProvider.GOOGLE_MAPS
        // "סגירת האפליקציה": אובייקט Prefs חדש קורא מאותו SharedPreferences "nahag"
        assertEquals("google_maps", app.getSharedPreferences("nahag", Context.MODE_PRIVATE).getString("nav_provider", null))
        assertEquals(NavigationProvider.GOOGLE_MAPS, Prefs(app).navProvider)
    }

    @Test fun explicitProviderInVoiceCommand() {
        val r = ask("נווט בגוגל מפות לכתובת הרצל 5 חולון", yes)!!
        assertTrue(prompts.single(), prompts.single().contains("גוגל מפות") && prompts.single().contains("הרצל 5 חולון"))
        val i = started()!!
        assertEquals("com.google.android.apps.maps", i.`package`)
        assertTrue(i.dataString!!.startsWith("google.navigation:q="))
        assertTrue(r.reply, r.reply.contains("גוגל מפות"))
        assertEquals(NavigationProvider.GOOGLE_MAPS, NavigationManager.lastProvider(app)) // נשמר לפעם הבאה

        ask("נווט בווייז לכתובת דיזנגוף 50", yes)
        assertEquals("com.waze", started()!!.`package`)
        assertEquals(NavigationProvider.WAZE, NavigationManager.lastProvider(app))

        ask("נווט לתל אביב בגוגל מפות", yes) // גם בסוף המשפט
        assertEquals("com.google.android.apps.maps", started()!!.`package`)
    }

    @Test fun plainCommandUsesLastProvider() {
        ask("נווט לחיפה", yes)
        assertEquals("com.waze", started()!!.`package`) // ברירת מחדל
        NavigationManager.saveProvider(app, NavigationProvider.GOOGLE_MAPS)
        ask("נווט לחיפה", yes)
        val i = started()!!
        assertEquals("com.google.android.apps.maps", i.`package`)
        assertTrue(prompts.last(), prompts.last().contains("גוגל מפות"))
    }

    @Test fun voiceChoiceWithoutNavigating() {
        assertNotNull(ask("תשתמש בגוגל מפות"))
        assertEquals(NavigationProvider.GOOGLE_MAPS, NavigationManager.lastProvider(app))
        assertNull(started())
        ask("עבור לוויז")
        assertEquals(NavigationProvider.WAZE, NavigationManager.lastProvider(app))
    }

    @Test fun emptyDestination() {
        assertEquals("לאן לנווט?", ask("נווט בוויז", yes)!!.reply)
        assertTrue(prompts.isEmpty())
        assertEquals("לא נאמר יעד", runBlocking { NavigateTool.run(JSONObject().put("destination", "  "), app) })
        var calls = 0
        assertEquals(NavigationManager.Outcome.EMPTY, NavigationManager.open(app, " ", NavigationProvider.WAZE) { calls++ })
        assertEquals(0, calls)
        assertNull(started())
    }

    @Test fun appNotInstalledFallsBackToHttps() {
        val opened = mutableListOf<Intent>()
        val out = NavigationManager.open(app, "הרצל 5", NavigationProvider.GOOGLE_MAPS) {
            if (it.`package` != null) throw ActivityNotFoundException()
            opened += it
        }
        assertEquals(NavigationManager.Outcome.WEB, out)
        assertTrue(opened.single().dataString!!.startsWith("https://www.google.com/maps/dir/"))

        val waze = NavigationManager.open(app, "הרצל 5", NavigationProvider.WAZE) {
            if (it.`package` != null) throw ActivityNotFoundException()
            opened += it
        }
        assertEquals(NavigationManager.Outcome.WEB, waze)
        assertTrue(opened.last().dataString!!.startsWith("https://waze.com/ul?q="))

        // גם דפדפן אין → לא קורס
        val none = NavigationManager.open(app, "הרצל 5", NavigationProvider.WAZE) { throw ActivityNotFoundException() }
        assertEquals(NavigationManager.Outcome.FAILED, none)
    }

    @Test fun cancelledConfirmationOpensNothing() {
        val r = ask("נווט בגוגל מפות לחיפה", no)!!
        assertEquals("בוטל.", r.reply)
        assertNull(started())
        assertEquals(NavigationProvider.WAZE, NavigationManager.lastProvider(app)) // ביטול = לא נשמרת בחירה
    }

    @Test fun toolAlwaysNeedsConfirmation() {
        assertTrue(NavigateTool.needsConfirmation)
        val p = NavigateTool.confirmationPrompt(JSONObject().put("destination", "חיפה").put("app", "waze"))
        assertTrue(p, p.contains("חיפה") && p.contains("Waze"))
    }

    @Test fun hebrewDestinationIsEncoded() {
        val i = NavigationManager.appIntent(NavigationProvider.WAZE, "תל אביב")
        assertTrue(i.dataString!!, i.dataString!!.startsWith("waze://?q=%D7"))
        assertTrue(i.dataString!!.endsWith("&navigate=yes"))
    }
}
