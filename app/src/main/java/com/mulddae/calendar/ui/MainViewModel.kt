package com.mulddae.calendar.ui

import android.app.Application
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mulddae.calendar.data.AppSettings
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.data.CalendarRepository
import com.mulddae.calendar.data.DeviceCalendarInfo
import com.mulddae.calendar.data.FeedingAlarmEntry
import com.mulddae.calendar.data.FeedingAlarmScheduler
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.MidWeatherCache
import com.mulddae.calendar.data.PointMulddaePref
import com.mulddae.calendar.data.PublicDataClient
import com.mulddae.calendar.data.SyncWorker
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.WarningCache
import com.mulddae.calendar.data.WaterTempCache
import com.mulddae.calendar.data.WeatherCache
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.widget.LargeCalendarWidget
import com.mulddae.calendar.widget.SmallSummaryWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class MainUiState(
    val points: List<FishingPoint> = emptyList(),
    val selectedPoint: FishingPoint = FishingPoint.defaults().first(),
    val settings: AppSettings = AppSettings(),
    val selectedDate: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul")),
    val currentMonth: YearMonth = YearMonth.now(ZoneId.of("Asia/Seoul")),
    val todayTide: TideDayCache? = null,
    val selectedDateTide: TideDayCache? = null,
    val tideError: String? = null,
    val waterTemp: WaterTempCache? = null,
    val weather: WeatherCache? = null,
    val midWeather: MidWeatherCache? = null,
    val warning: WarningCache? = null,
    val monthEvents: Map<LocalDate, List<CalendarEventItem>> = emptyMap(),
    val deviceCalendars: List<DeviceCalendarInfo> = emptyList(),
    val hasCalendarPermission: Boolean = false,
    val feedingAlarms: List<FeedingAlarmEntry> = emptyList(),
    val khoaKey: String = "",
    val kmaWeatherKey: String = "",
    val kmaWarningKey: String = "",
    val timeWindow: TimeWindow = TimeWindow.DAY,
    val fishingStyle: FishingStyle = FishingStyle.BOAT_RAFT,
    val isSyncing: Boolean = false,
    val syncMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = AppStorage(application)
    private val calendarRepo = CalendarRepository(application)
    private val client = PublicDataClient()
    private val seoulZone = ZoneId.of("Asia/Seoul")

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        reloadAll()
        SyncWorker.schedulePeriodic(application, storage.getSettings().refreshIntervalHours)
    }

    fun getCachedTideDay(date: LocalDate): TideDayCache? {
        val stationCode = _uiState.value.selectedPoint.stationCode
        return storage.getTideDay(stationCode, date)
    }

    fun setTimeWindow(window: TimeWindow) {
        _uiState.update { it.copy(timeWindow = window) }
    }

    fun setFishingStyle(style: FishingStyle) {
        _uiState.update { it.copy(fishingStyle = style) }
    }

    fun toggleFeedingAlarm(date: LocalDate, isMorning: Boolean) {
        val point = _uiState.value.selectedPoint
        val res = FeedingAlarmScheduler.toggleAlarm(getApplication(), storage, date, point, isMorning)
        val msg = if (res != null) "${res.message}이 설정되었습니다." else "피딩 알림을 해제했습니다."
        _uiState.update { it.copy(feedingAlarms = storage.getFeedingAlarms(), syncMessage = msg) }
    }

    fun syncIfStale() {
        val hasKeys = storage.getKhoaApiKey().isNotBlank() || storage.getKmaWeatherApiKey().isNotBlank()
        if (!hasKeys || _uiState.value.isSyncing) return
        val elapsed = System.currentTimeMillis() - storage.getLastSyncEpochMs()
        if (elapsed >= 30 * 60 * 1000L) {
            syncCurrentPoint()
        }
    }

    fun reloadAll() {
        val points = storage.getPoints()
        val settings = storage.getSettings()
        val selected = points.find { it.id == settings.selectedPointId } ?: points.first()
        val today = LocalDate.now(seoulZone)
        val selDate = _uiState.value.selectedDate
        val month = _uiState.value.currentMonth
        val hasPerm = calendarRepo.hasReadPermission()
        val station = KhoaStations.findByCode(selected.stationCode) ?: KhoaStations.ALL.first()
        val midRegion = PublicDataClient.midSeaRegId(station)

        _uiState.update {
            it.copy(
                points = points,
                selectedPoint = selected,
                settings = settings,
                todayTide = storage.getTideDay(selected.stationCode, today),
                selectedDateTide = storage.getTideDay(selected.stationCode, selDate),
                waterTemp = storage.getWaterTemp(selected.stationCode),
                weather = storage.getWeather(selected.nx, selected.ny),
                midWeather = storage.getMidWeather(midRegion),
                warning = storage.getWarning(),
                monthEvents = calendarRepo.getEventsForMonth(month, settings.selectedCalendarIds),
                deviceCalendars = calendarRepo.getDeviceCalendars(),
                hasCalendarPermission = hasPerm,
                feedingAlarms = storage.getFeedingAlarms(),
                khoaKey = storage.getKhoaApiKey(),
                kmaWeatherKey = storage.getKmaWeatherApiKey(),
                kmaWarningKey = storage.getKmaWarningApiKey()
            )
        }
    }

    fun selectPoint(pointId: String) {
        val s = storage.getSettings().copy(selectedPointId = pointId)
        storage.saveSettings(s)
        reloadAll()
        updateWidgets()
        syncCurrentPoint()
    }

    fun selectDate(date: LocalDate) {
        val point = _uiState.value.selectedPoint
        val month = YearMonth.from(date)
        val monthChanged = month != _uiState.value.currentMonth
        _uiState.update {
            it.copy(
                selectedDate = date,
                currentMonth = month,
                selectedDateTide = storage.getTideDay(point.stationCode, date),
                tideError = null,
                monthEvents = if (monthChanged) {
                    calendarRepo.getEventsForMonth(month, it.settings.selectedCalendarIds)
                } else it.monthEvents
            )
        }
        val cached = storage.getTideDay(point.stationCode, date)
        if ((cached == null || cached.extremes.isEmpty()) && storage.getKhoaApiKey().isNotBlank()) {
            viewModelScope.launch {
                client.fetchTideDay(storage.getKhoaApiKey(), point.stationCode, date)
                    .onSuccess { cache ->
                        storage.saveTideDay(cache)
                        _uiState.update { st ->
                            if (st.selectedDate == date && st.selectedPoint.stationCode == point.stationCode) {
                                st.copy(selectedDateTide = cache, tideError = null)
                            } else st
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { st ->
                            if (st.selectedDate == date) st.copy(tideError = err.message) else st
                        }
                    }
            }
        }
    }

    fun setCurrentMonth(month: YearMonth) {
        if (month == _uiState.value.currentMonth) return
        val settings = storage.getSettings()
        _uiState.update {
            it.copy(
                currentMonth = month,
                monthEvents = calendarRepo.getEventsForMonth(month, settings.selectedCalendarIds)
            )
        }
    }

    fun syncCurrentPoint() {
        val point = storage.getSelectedPoint()
        val khoaKey = storage.getKhoaApiKey()
        val weatherKey = storage.getKmaWeatherApiKey()
        val warningKey = storage.getKmaWarningApiKey()
        if (khoaKey.isBlank() && weatherKey.isBlank() && warningKey.isBlank()) {
            _uiState.update { it.copy(syncMessage = "설정에서 공공데이터포털 API 키를 입력해 주세요.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, syncMessage = null, tideError = null) }
            val errors = mutableListOf<String>()
            val today = LocalDate.now(seoulZone)

            if (weatherKey.isNotBlank()) {
                client.fetchVilageWeather(weatherKey, point.nx, point.ny)
                    .onSuccess { storage.saveWeather(it) }
                    .onFailure { err ->
                        errors += "단기날씨(${err.message})"
                        val prev = storage.getWeather(point.nx, point.ny)
                        storage.saveWeather(
                            WeatherCache(
                                nx = point.nx,
                                ny = point.ny,
                                forecasts = prev?.forecasts ?: emptyList(),
                                fetchedAtEpochMs = prev?.fetchedAtEpochMs ?: System.currentTimeMillis(),
                                lastError = err.message
                            )
                        )
                    }

                val station = KhoaStations.findByCode(point.stationCode) ?: KhoaStations.ALL.first()
                client.fetchMidSeaForecast(weatherKey, station)
                    .onSuccess { storage.saveMidWeather(it) }
            }

            if (warningKey.isNotBlank()) {
                client.fetchWarnings(warningKey, point.stationCode)
                    .onSuccess { storage.saveWarning(it) }
                    .onFailure { err -> errors += "특보(${err.message})" }
            }

            if (khoaKey.isNotBlank()) {
                client.fetchLatestWaterTemp(khoaKey, point.stationCode)
                    .onSuccess { storage.saveWaterTemp(it) }

                val targetDates = listOf(today, _uiState.value.selectedDate).distinct()
                for (d in targetDates) {
                    client.fetchTideDay(khoaKey, point.stationCode, d)
                        .onSuccess { storage.saveTideDay(it) }
                        .onFailure { err ->
                            errors += "조석(${err.message})"
                            _uiState.update { it.copy(tideError = err.message) }
                        }
                }
                SyncWorker.triggerImmediate(getApplication())
            }

            storage.setLastSyncEpochMs(System.currentTimeMillis())
            reloadAll()
            updateWidgets()
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    syncMessage = if (errors.isEmpty()) "최신 정보로 갱신했습니다." else "일부 갱신 실패: ${errors.distinct().joinToString(", ")}"
                )
            }
        }
    }

    fun addOrUpdatePoint(
        existingId: String?,
        name: String,
        lat: Double,
        lon: Double,
        stationCodeOverride: String?,
        mulddaePref: PointMulddaePref
    ) {
        val current = storage.getPoints().toMutableList()
        val id = existingId ?: "pt_${System.currentTimeMillis()}"
        val newPoint = FishingPoint.create(
            id = id,
            name = name.trim(),
            lat = lat,
            lon = lon,
            stationCodeOverride = stationCodeOverride,
            mulddaePref = mulddaePref
        )
        val idx = current.indexOfFirst { it.id == id }
        if (idx >= 0) current[idx] = newPoint else current.add(newPoint)
        storage.savePoints(current)
        reloadAll()
        updateWidgets()
    }

    fun movePoint(pointId: String, direction: Int) {
        val list = storage.getPoints().toMutableList()
        val idx = list.indexOfFirst { it.id == pointId }
        if (idx < 0) return
        val newIdx = (idx + direction).coerceIn(0, list.lastIndex)
        if (idx == newIdx) return
        val item = list.removeAt(idx)
        list.add(newIdx, item)
        storage.savePoints(list)
        reloadAll()
        updateWidgets()
    }

    fun deletePoint(pointId: String) {
        val list = storage.getPoints().filterNot { it.id == pointId }
        if (list.isEmpty()) return
        storage.savePoints(list)
        val settings = storage.getSettings()
        if (settings.selectedPointId == pointId) {
            storage.saveSettings(settings.copy(selectedPointId = list.first().id))
        }
        reloadAll()
        updateWidgets()
    }

    fun saveApiKeys(khoa: String, kmaWeather: String, kmaWarning: String) {
        storage.saveApiKeys(khoa, kmaWeather, kmaWarning)
        reloadAll()
        syncCurrentPoint()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(storage.getSettings())
        storage.saveSettings(updated)
        SyncWorker.schedulePeriodic(getApplication(), updated.refreshIntervalHours)
        reloadAll()
        updateWidgets()
    }

    private fun updateWidgets() {
        viewModelScope.launch {
            runCatching { LargeCalendarWidget().updateAll(getApplication()) }
            runCatching { SmallSummaryWidget().updateAll(getApplication()) }
        }
    }
}
