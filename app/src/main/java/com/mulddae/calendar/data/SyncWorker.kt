package com.mulddae.calendar.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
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
        // 앱에서 방금 날씨·특보를 받았다면 조석 선행 다운로드만 수행 (API 중복 호출 방지)
        val tidesOnly = inputData.getBoolean(KEY_TIDES_ONLY, false)

        runCatching { storage.pruneOldCaches(today) }

        if (!tidesOnly) {
            // Open-Meteo 해상 파고·너울·유속 (키 불필요) — 위젯 추천일 계산에도 사용
            client.fetchOpenMeteoMarine(selected)
                .onSuccess { storage.saveMarine(it) }
            client.fetchExtendedForecast(selected)
                .onSuccess { storage.saveExtended(it) }
        }

        if (!tidesOnly && weatherKey.isNotBlank()) {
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

        if (!tidesOnly && warningKey.isNotBlank()) {
            client.fetchWarnings(warningKey, selected.stationCode)
                .onSuccess { storage.saveWarning(it) }
        }

        if (khoaKey.isNotBlank()) {
            if (!tidesOnly) {
                client.fetchLatestWaterTemp(khoaKey, selected.stationCode)
                    .onSuccess { storage.saveWaterTemp(it) }
            }

            val orderedStations = (listOf(selected.stationCode) + points.map { it.stationCode }).distinct()
            // 키 오류·한도 초과 등으로 계속 실패하면 수백 건을 헛되이 호출하지 않도록 중단
            var totalFailures = 0
            stationLoop@ for (stationCode in orderedStations) {
                var stationFailures = 0
                for (offset in 0L..31L) {
                    if (totalFailures >= MAX_TOTAL_FAILURES) break@stationLoop
                    if (stationFailures >= MAX_STATION_FAILURES) continue@stationLoop
                    val d = today.plusDays(offset)
                    val existing = storage.getTideDay(stationCode, d)
                    if (existing == null || existing.extremes.isEmpty()) {
                        client.fetchTideDay(khoaKey, stationCode, d)
                            .onSuccess {
                                storage.saveTideDay(it)
                                stationFailures = 0
                            }
                            .onFailure {
                                stationFailures++
                                totalFailures++
                            }
                    }
                }
            }
        }

        if (!tidesOnly) storage.setLastSyncEpochMs(System.currentTimeMillis())
        runCatching { LargeCalendarWidget().updateAll(applicationContext) }
        runCatching { SmallSummaryWidget().updateAll(applicationContext) }

        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "mulddae_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "mulddae_immediate_sync"
        private const val TIDE_PREFETCH_WORK_NAME = "mulddae_tide_prefetch"
        const val KEY_TIDES_ONLY = "tides_only"
        private const val MAX_STATION_FAILURES = 3
        private const val MAX_TOTAL_FAILURES = 10

        fun schedulePeriodic(context: Context, intervalHours: Int) {
            runCatching {
                if (intervalHours <= 0) {
                    WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
                    return
                }
                val hours = intervalHours.coerceIn(1, 12).toLong()
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val req = PeriodicWorkRequestBuilder<SyncWorker>(hours, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    req
                )
            }
        }

        private val networkConstraint: Constraints
            get() = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        /** 전체 갱신 (위젯 ↻ 버튼, 포인트 전환 등) */
        fun triggerImmediate(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(networkConstraint)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req
                )
            }
        }

        /** 조석 32일치 선행 다운로드만 (앱에서 날씨·특보를 이미 받은 직후) */
        fun triggerTidePrefetch(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(networkConstraint)
                    .setInputData(workDataOf(KEY_TIDES_ONLY to true))
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    TIDE_PREFETCH_WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    req
                )
            }
        }
    }
}
