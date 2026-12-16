package com.mulddae.calendar.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.SyncWorker
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.WaterTempCache
import com.mulddae.calendar.data.WeatherCache
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object WidgetDataHelper {

    private val seoulZone = ZoneId.of("Asia/Seoul")

    fun currentWeatherForNow(cache: WeatherCache?): HourlyWeather? {
        if (cache == null || cache.forecasts.isEmpty()) return null
        val nowStr = LocalDateTime.now(seoulZone)
            .format(DateTimeFormatter.ofPattern("yyyyMMddHH")) + "00"
        // 예보 범위를 모두 지난 오래된 캐시는 '현재 날씨'로 보여주지 않음 (며칠 전 값 오표시 방지)
        return cache.forecasts.firstOrNull { it.dateTime >= nowStr }
    }

    fun formatTideSummary(tideDay: TideDayCache?): String {
        if (tideDay == null || tideDay.extremes.isEmpty()) {
            return "간조·만조 데이터 없음"
        }
        val low = tideDay.extremes.filter { !it.isHigh }.joinToString("/") { it.time }
        val high = tideDay.extremes.filter { it.isHigh }.joinToString("/") { it.time }
        val lowPart = if (low.isNotEmpty()) "간조 $low" else ""
        val highPart = if (high.isNotEmpty()) "만조 $high" else ""
        return listOf(lowPart, highPart).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun formatWeatherSummary(
        weather: HourlyWeather?,
        warnings: List<String>,
        waterTemp: WaterTempCache? = null
    ): String {
        val wtemPart = waterTemp?.waterTempC?.let { String.format("수온 %.1f°C", it) }
        val weatherPart = if (weather != null) {
            val wave = weather.waveHeightM?.let { String.format("파고 %.1fm", it) } ?: "파고 -"
            val wind = weather.windSpeedMs?.let { String.format("%s %.0fm/s", weather.windDirText(), it) } ?: "바람 -"
            val skyLabel = when (weather.ptyCode) {
                1, 4 -> "🌧 ${weather.skyText()}"
                2 -> "🌨 ${weather.skyText()}"
                3 -> "❄ ${weather.skyText()}"
                else -> weather.skyText()
            }
            listOfNotNull(wave, wtemPart, wind, skyLabel).joinToString(" · ")
        } else {
            listOfNotNull("날씨 정보 없음", wtemPart).joinToString(" · ")
        }
        val warnPart = if (warnings.isEmpty()) "특보없음" else "⚠ ${warnings.first()}"
        return "$weatherPart · $warnPart"
    }

    fun formatUpdatedLabel(
        epochMs: Long?,
        error: String?,
        hasKeys: Boolean
    ): String {
        if (!hasKeys) return "설정에서 API 키를 입력하세요"
        val timeStr = epochMs?.let {
            Instant.ofEpochMilli(it).atZone(seoulZone)
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        } ?: "--:--"
        return if (!error.isNullOrBlank()) {
            "$error · $timeStr 기준"
        } else {
            "$timeStr 기준 · 출조 전 기상특보 확인"
        }
    }
}

class CyclePointAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        AppStorage(context).cycleSelectedPoint()
        SyncWorker.triggerImmediate(context)
        LargeCalendarWidget().updateAll(context)
        SmallSummaryWidget().updateAll(context)
    }
}

class PrevMonthAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val storage = AppStorage(context)
        val settings = storage.getSettings()
        val current = parseYearMonth(settings.widgetDisplayMonth)
        val prev = current.minusMonths(1)
        storage.saveSettings(settings.copy(widgetDisplayMonth = prev.toString()))
        LargeCalendarWidget().updateAll(context)
    }
}

class NextMonthAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val storage = AppStorage(context)
        val settings = storage.getSettings()
        val current = parseYearMonth(settings.widgetDisplayMonth)
        val next = current.plusMonths(1)
        storage.saveSettings(settings.copy(widgetDisplayMonth = next.toString()))
        LargeCalendarWidget().updateAll(context)
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        SyncWorker.triggerImmediate(context)
        LargeCalendarWidget().updateAll(context)
        SmallSummaryWidget().updateAll(context)
    }
}

class CurrentMonthAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val storage = AppStorage(context)
        storage.saveSettings(storage.getSettings().copy(widgetDisplayMonth = ""))
        LargeCalendarWidget().updateAll(context)
    }
}

fun parseYearMonth(raw: String): YearMonth =
    runCatching {
        if (raw.isNotBlank()) YearMonth.parse(raw) else YearMonth.now(ZoneId.of("Asia/Seoul"))
    }.getOrElse { YearMonth.now(ZoneId.of("Asia/Seoul")) }
