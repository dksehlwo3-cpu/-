package com.mulddae.calendar

import android.app.Application
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.SyncWorker

class MulddaeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val settings = AppStorage(this).getSettings()
        SyncWorker.schedulePeriodic(this, settings.refreshIntervalHours)
    }
}
