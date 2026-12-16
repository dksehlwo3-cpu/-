package com.mulddae.calendar

import android.app.Application
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.SyncWorker
import com.mulddae.calendar.domain.CrashReport
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MulddaeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        runCatching {
            val settings = AppStorage(this).getSettings()
            SyncWorker.schedulePeriodic(this, settings.refreshIntervalHours)
        }
    }

    /**
     * 비정상 종료 시 원인을 파일로 남겨, 다음 실행 때 오류 화면(CrashReportActivity)에서 보여줍니다.
     * 기존 처리기(시스템의 '앱이 종료됨' 안내)는 그대로 이어서 호출합니다.
     */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                File(filesDir, CrashReport.FILE_NAME).writeText(
                    CrashReport.format(error, BuildConfig.VERSION_NAME, time, thread.name)
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
