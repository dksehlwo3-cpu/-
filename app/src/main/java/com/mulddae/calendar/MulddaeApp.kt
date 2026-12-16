package com.mulddae.calendar

import android.app.Application
import android.content.Context
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.SyncWorker

class MulddaeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        runCatching {
            val settings = AppStorage(this).getSettings()
            SyncWorker.schedulePeriodic(this, settings.refreshIntervalHours)
        }
    }

    private fun installCrashRecorder() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val trace = throwable.stackTraceToString().take(4000)
                getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, trace)
                    .commit()
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val CRASH_PREFS = "mulddae_crash_prefs"
        const val KEY_LAST_CRASH = "last_crash_trace"
    }
}
