package com.mulddae.calendar.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.widget.LargeCalendarWidget
import com.mulddae.calendar.widget.SmallSummaryWidget
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val storage = AppStorage(applicationContext)
        val client = PublicDataClient()
        val points = storage.getPoints()
        val selected = storage.getSelectedPoint()
        val khoaKey = storage.getKhoaApiKey()
        val weatherKey = storage.getKmaWeatherApiKey()
        val warningKey = storage.getKmaWarningApiKey()
        val today = LocalDate.now(ZoneId.of("Asia/Seoul"))

        // 1. 선택 포인트의 단기예보 & 중기해상예보 & 특보 갱신
        if (weatherKey.isNotBlank()) {
            client.fetchVilageWeather(weatherKey, selected.nx, selected.ny)
                .onSuccess { cache -> storage.saveWeather(cache) }
                .onFailure { err ->
                    val prev = storage.getWeather(selected.nx, selected.ny)
                    storage.saveWeather(
                        WeatherCache(
                            nx = selected.nx,
                            ny = selected.ny,
                            forecasts = prev?.forecasts ?: emptyList(),
                            fetchedAtEpochMs = prev?.fetchedAtEpochMs ?: System.currentTimeMillis(),
                            lastError = err.message ?: "날씨 갱신 실패"
                        )
                    )
                }

            val station = KhoaStations.findByCode(selected.stationCode) ?: KhoaStations.ALL.first()
            client.fetchMidSeaForecast(weatherKey, station)
                .onSuccess { storage.saveMidWeather(it) }
        }

        if (warningKey.isNotBlank()) {
            client.fetchWarnings(warningKey, selected.stationCode)
                .onSuccess { storage.saveWarning(it) }
                .onFailure { err ->
                    val prev = storage.getWarning()
                    storage.saveWarning(
                        WarningCache(
                            warnings = prev?.warnings ?: emptyList(),
                            fetchedAtEpochMs = prev?.fetchedAtEpochMs ?: System.currentTimeMillis(),
                            lastError = err.message
                        )
                    )
                }
        }

        // 2. 선택 포인트 수온 & 등록 포인트 조석 예보(30일치 오프라인 캐시)
        if (khoaKey.isNotBlank()) {
            client.fetchLatestWaterTemp(khoaKey, selected.stationCode)
                .onSuccess { storage.saveWaterTemp(it) }

            val orderedStations = (listOf(selected.stationCode) + points.map { it.stationCode }).distinct()
            for (stationCode in orderedStations) {
                for (offset in 0L..31L) {
                    val d = today.plusDays(offset)
                    val existing = storage.getTideDay(stationCode, d)
                    if (existing == null || existing.extremes.isEmpty()) {
                        client.fetchTideDay(khoaKey, stationCode, d)
                            .onSuccess { storage.saveTideDay(it) }
                    }
                }
            }
        }

        // 3. 위젯 갱신
        runCatching { LargeCalendarWidget().updateAll(applicationContext) }
        runCatching { SmallSummaryWidget().updateAll(applicationContext) }

        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "mulddae_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "mulddae_immediate_sync"

        fun schedulePeriodic(context: Context, intervalHours: Int) {
            val hours = intervalHours.coerceIn(1, 6).toLong()
            val req = PeriodicWorkRequestBuilder<SyncWorker>(hours, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun triggerImmediate(context: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
