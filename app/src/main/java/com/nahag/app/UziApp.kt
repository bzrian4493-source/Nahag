package com.nahag.app

import android.app.Application

/**
 * יוצר את כל מצבי ה-Compose הגלובליים (`mutableStateOf` בתוך `object`) ב-main, לפני כל מסך ו-thread.
 * אחרת thread רקע (ווידג'ט, פניות סניף) יוצר אותם באמצע ציור המסך → קריסה בפתיחה:
 * "Reading a state that was created after the snapshot was taken". object חדש עם mutableStateOf → להוסיף כאן.
 */
class UziApp : Application() {
    override fun onCreate() {
        super.onCreate()
        App.ctx = this
        DiagLog.init(this)
        touchStates()
    }

    companion object {
        /** קריאה לשדה אחד מאתחלת את כל ה-object */
        fun touchStates(): List<Any?> = listOf(
            Tasks.version, Reminders.version, Lists.version, CashCount.version, Branch.summary, Live.connected,
            Hud.on, Glasses.connected, NavigationManager.selected.value, VoiceWake.status,
        )
    }
}
