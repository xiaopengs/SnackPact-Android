package com.snackpact.app

import android.app.Application
import com.snackpact.app.worker.NightReminderScheduler
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class SnackPactApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NightReminderScheduler.scheduleDailyReminder(this)
    }
}
