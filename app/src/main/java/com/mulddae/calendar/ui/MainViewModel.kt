package com.mulddae.calendar.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mulddae.calendar.BuildConfig
import com.mulddae.calendar.data.AppSettings
import com.mulddae.calendar.data.BackupCodec
import com.mulddae.calendar.data.BackupFile
import com.mulddae.calendar.data.CatchLog
import com.mulddae.calendar.data.ConditionSnapshot
import com.mulddae.calendar.data.DeeperScan
import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.TripEventDraft
import com.mulddae.calendar.data.UpdateChecker
import com.mulddae.calendar.data.UpdateInfo
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.data.CalendarRepository
import com.mulddae.calendar.data.DeviceCalendarInfo
import com.mulddae.calendar.data.FeedingAlarmEntry
import com.mulddae.calendar.data.FeedingAlarmScheduler
import com.mulddae.calendar.data.FeedingToggleResult
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.MidWeatherCache
import com.mulddae.calendar.data.PointCurrentPref
import com.mulddae.calendar.data.PointMulddaePref
import com.mulddae.calendar.data.PublicDataClient
import com.mulddae.calendar.data.SyncWorker
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.WarningCache
import com.mulddae.calendar.data.WaterTempCache
import com.mulddae.calendar.data.WeatherCache
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.FishingWindow
import com.mulddae.calendar.domain.DeeperCsv
import com.mulddae.calendar.domain.FishingWindowFinder
import com.mulddae.calendar.domain.SnapshotBuilder
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.SunMoonCalculator
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.domain.TripTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val tideByDate: Map<String, TideDayCache> = emptyMap(),
    val tideError: String? = null,
    val waterTemp: WaterTempCache? = null,
    val weather: WeatherCache? = null,
    val marine: MarineCache? = null,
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
    val syncMessage: String? = null,
    val extended: ExtendedForecastCache? = null,
    val hasCalendarWritePermission: Boolean = false,
    val writeCalendar: DeviceCalendarInfo? = null,
    val updateInfo: UpdateInfo? = null,
    val catchLogs: List<CatchLog> = emptyList(),
    val deeperScans: List<DeeperScan> = emptyList(),
    val pendingTab: Int? = null,      // 공유받기 등으로 이동할 탭
    val pendingScanId: String? = null // 가져온 직후 열 디퍼 스캔
)

/** 일정 시트에서 포인트를 골랐을 때 자동으로 채울 정보 */
data class TripInfo(
    val title: String,
    val description: String,
    val sunriseMin: Int,
    val sunsetMin: Int,
    val bestWindow: FishingWindow?
)

fun parseFishingStyle(name: String): FishingStyle =
    FishingStyle.entries.firstOrNull { it.name == name } ?: FishingStyle.BOAT_RAFT

fun parseTimeWindow(name: String): TimeWindow =
    TimeWindow.entries.firstOrNull { it.name == name } ?: TimeWindow.DAY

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
        checkForUpdate(force = false)
    }

    // ---------- 새 버전 확인 (GitHub Release) ----------
    fun checkForUpdate(force: Boolean) {
        val settings = storage.getSettings()
        val elapsed = System.currentTimeMillis() - settings.lastUpdateCheckEpochMs
        if (!force && elapsed < 6 * 60 * 60 * 1000L) return
        viewModelScope.launch {
            UpdateChecker.fetchLatest(BuildConfig.UPDATE_REPO, BuildConfig.VERSION_CODE)
                .onSuccess { info ->
                    storage.saveSettings(storage.getSettings().copy(lastUpdateCheckEpochMs = System.currentTimeMillis()))
                    _uiState.update { it.copy(updateInfo = info) }
                    if (force) {
                        val msg = if (info != null) "새 버전(빌드 ${info.buildNumber})이 있습니다." else "최신 버전입니다."
                        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure {
                    if (force) Toast.makeText(getApplication(), "업데이트 확인 실패: ${it.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun dismissUpdate() {
        _uiState.update { it.copy(updateInfo = null) }
    }

    // ---------- 출조 일정 (삼성 캘린더) ----------
    /** 날짜·포인트 기준 물때 메모 + 일출/일몰 + 추천 시간대 (현재 선택된 주간/야간 기준) */
    fun tripInfo(date: LocalDate, point: FishingPoint): TripInfo {
        val settings = _uiState.value.settings
        val mode = point.resolveMulddaeMode(settings.globalMulddaePref)
        val lunar = MulddaeCalculator.toLunar(date)
        val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
        val sun = SunMoonCalculator.calculate(date, point.lat, point.lon, lunar.day)
        val extremes = storage.getTideDay(point.stationCode, date)?.extremes.orEmpty()
        val cond = FishingWindowFinder.conditionsFor(
            date, storage.getWeather(point.nx, point.ny), storage.getMarine(point.id), storage.getExtended(point.id)
        )
        val best = FishingWindowFinder.best(extremes, sun.sunrise, sun.sunset, _uiState.value.timeWindow, cond)
        val hours = (5..19).mapNotNull { cond(it) }
        val forecastLine = if (hours.isEmpty()) null else buildString {
            hours.mapNotNull { it.waveM }.maxOrNull()?.let { append("최대 파고 ${String.format("%.1f", it)}m ") }
            hours.mapNotNull { it.windMs }.maxOrNull()?.let { append("· 최대 풍속 ${it.toInt()}m/s ") }
            if (hours.any { it.rain }) append("· 비 예보")
        }.trim().takeIf { it.isNotBlank() }
        return TripInfo(
            title = "🎣 ${point.name} 출조 (${mulddae.name})",
            description = TripTemplates.description(
                date, point.name, point.stationName, mulddae.name, lunar.fullLabel(),
                extremes, sun.sunrise, sun.sunset, best, forecastLine
            ),
            sunriseMin = sun.sunrise.toSecondOfDay() / 60,
            sunsetMin = sun.sunset.toSecondOfDay() / 60,
            bestWindow = best
        )
    }

    fun eventDetails(eventId: Long): Pair<String?, String?> = calendarRepo.getEventDetails(eventId)

    /** 출조 일정 저장 (startMin/endMin은 date 0시 기준 분, 1440 이상이면 다음날) */
    fun saveTrip(
        eventId: Long?,
        date: LocalDate,
        title: String,
        description: String?,
        location: String?,
        startMin: Int,
        endMin: Int,
        allDay: Boolean,
        onDone: (Boolean) -> Unit = {}
    ) {
        val target = calendarRepo.resolveWriteCalendar(storage.getSettings().writeCalendarId)
        if (target == null) {
            Toast.makeText(getApplication(), "쓰기 가능한 캘린더가 없습니다. 삼성 캘린더 계정을 확인하세요.", Toast.LENGTH_LONG).show()
            onDone(false)
            return
        }
        val (startMs, endMs) = if (allDay) {
            val utc = ZoneId.of("UTC")
            date.atStartOfDay(utc).toInstant().toEpochMilli() to date.plusDays(1).atStartOfDay(utc).toInstant().toEpochMilli()
        } else {
            val base = date.atStartOfDay(seoulZone)
            val safeEnd = if (endMin <= startMin) startMin + 60 else endMin
            base.plusMinutes(startMin.toLong()).toInstant().toEpochMilli() to
                base.plusMinutes(safeEnd.toLong()).toInstant().toEpochMilli()
        }
        val draft = TripEventDraft(
            eventId = eventId,
            title = title.trim().ifBlank { "일정" },
            description = description,
            startMillis = startMs,
            endMillis = endMs,
            allDay = allDay,
            location = location?.trim()?.takeIf { it.isNotBlank() }
        )
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { calendarRepo.saveEvent(target.id, draft) }
            val ok = id != null
            Toast.makeText(
                getApplication(),
                if (ok) "${target.displayName}에 ${if (eventId == null) "저장" else "수정"}했습니다." else "일정 저장에 실패했습니다.",
                Toast.LENGTH_SHORT
            ).show()
            refreshEvents()
            onDone(ok)
        }
    }

    fun deleteTrip(eventId: Long, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { calendarRepo.deleteEvent(eventId) }
            Toast.makeText(getApplication(), if (ok) "일정을 삭제했습니다." else "일정 삭제에 실패했습니다.", Toast.LENGTH_SHORT).show()
            refreshEvents()
            onDone(ok)
        }
    }

    private fun refreshEvents() {
        val st = _uiState.value
        _uiState.update {
            it.copy(
                monthEvents = calendarRepo.getEventsForMonth(st.currentMonth, st.settings.selectedCalendarIds),
                hasCalendarPermission = calendarRepo.hasReadPermission(),
                hasCalendarWritePermission = calendarRepo.hasWritePermission()
            )
        }
        updateWidgets()
    }

    // ---------- 조과 일지 ----------
    /** 기록 시각의 물때·조위 국면·바람·파고·수온을 캐시에서 찾아 자동 기록 */
    fun snapshotFor(epochMs: Long, point: FishingPoint?): ConditionSnapshot {
        val p = point ?: _uiState.value.selectedPoint
        val mode = p.resolveMulddaeMode(storage.getSettings().globalMulddaePref)
        val date = java.time.Instant.ofEpochMilli(epochMs).atZone(seoulZone).toLocalDate()
        val water = storage.getWaterTemp(p.stationCode)?.takeIf {
            // 관측 수온은 '지금' 값이므로 기록 시각과 하루 이상 차이나면 쓰지 않음
            kotlin.math.abs(it.fetchedAtEpochMs - epochMs) < 24 * 60 * 60 * 1000L
        }?.waterTempC
        return SnapshotBuilder.build(
            epochMs = epochMs,
            mode = mode,
            tideYesterday = storage.getTideDay(p.stationCode, date.minusDays(1)),
            tideToday = storage.getTideDay(p.stationCode, date),
            tideTomorrow = storage.getTideDay(p.stationCode, date.plusDays(1)),
            weather = storage.getWeather(p.nx, p.ny),
            marine = storage.getMarine(p.id),
            extended = storage.getExtended(p.id),
            waterTempC = water
        )
    }

    fun saveCatch(log: CatchLog) {
        val list = storage.getCatchLogs().filterNot { it.id == log.id } + log
        storage.saveCatchLogs(list)
        _uiState.update { it.copy(catchLogs = storage.getCatchLogs()) }
        Toast.makeText(getApplication(), "조과를 기록했습니다.", Toast.LENGTH_SHORT).show()
    }

    fun deleteCatch(id: String) {
        storage.saveCatchLogs(storage.getCatchLogs().filterNot { it.id == id })
        _uiState.update { it.copy(catchLogs = storage.getCatchLogs()) }
        Toast.makeText(getApplication(), "조과 기록을 삭제했습니다.", Toast.LENGTH_SHORT).show()
    }

    // ---------- 디퍼 스캔 ----------
    fun importDeeper(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val app = getApplication<Application>()
                    val name = runCatching {
                        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull()?.substringBeforeLast('.') ?: "디퍼 스캔"
                    val text = app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 40 * 1024 * 1024) { "파일이 너무 큽니다(40MB 초과)" }
                        bytes.toString(Charsets.UTF_8)
                    } ?: error("파일을 열 수 없음")
                    importDeeperTextInternal(text, name)
                }
            }
            onDeeperImported(res)
        }
    }

    fun importDeeperText(text: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { importDeeperTextInternal(text, "디퍼 스캔") } }
            onDeeperImported(res)
        }
    }

    private fun importDeeperTextInternal(text: String, name: String): DeeperScan {
        val parsed = DeeperCsv.parse(text)
        val id = "scan_${System.currentTimeMillis()}"
        val scan = DeeperCsv.summarize(id, name, parsed, System.currentTimeMillis())
            ?: error("수심 데이터를 찾지 못했습니다. Fish Deeper에서 '스캔 데이터 CSV 내보내기'로 만든 파일인지 확인하세요. (보트/연안 GPS 모드 기록만 위치가 있습니다)")
        storage.saveDeeperScan(scan)
        return scan
    }

    private fun onDeeperImported(res: Result<DeeperScan>) {
        res.onSuccess { scan ->
            Toast.makeText(
                getApplication(),
                "디퍼 스캔을 가져왔습니다: 측정점 ${scan.totalPoints}개 · 수심 ${scan.minDepth}~${scan.maxDepth}m",
                Toast.LENGTH_LONG
            ).show()
            _uiState.update { it.copy(deeperScans = storage.getDeeperScans(), pendingTab = 1, pendingScanId = scan.id) }
        }.onFailure {
            Toast.makeText(getApplication(), "가져오기 실패: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun deleteScan(id: String) {
        storage.deleteDeeperScan(id)
        _uiState.update { it.copy(deeperScans = storage.getDeeperScans()) }
    }

    fun addPointFromScan(scan: DeeperScan, name: String) {
        addOrUpdatePoint(
            existingId = null,
            name = name.ifBlank { scan.name },
            lat = scan.centerLat,
            lon = scan.centerLon,
            stationCodeOverride = null,
            mulddaePref = PointMulddaePref.AUTO
        )
        Toast.makeText(getApplication(), "'${name.ifBlank { scan.name }}' 포인트로 등록했습니다.", Toast.LENGTH_SHORT).show()
    }

    fun consumeNavigation() {
        _uiState.update { it.copy(pendingTab = null, pendingScanId = null) }
    }

    // ---------- 백업·복원 ----------
    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val file = BackupFile(
                        exportedAtEpochMs = System.currentTimeMillis(),
                        appVersion = BuildConfig.VERSION_NAME,
                        points = storage.getPoints(),
                        settings = storage.getSettings(),
                        feedingAlarms = storage.getFeedingAlarms(),
                        catchLogs = storage.getCatchLogs(),
                        deeperScans = storage.getDeeperScans()
                    )
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(BackupCodec.encode(file).toByteArray(Charsets.UTF_8))
                    } ?: error("파일을 열 수 없음")
                }
            }
            val msg = if (ok.isSuccess) "백업 파일을 저장했습니다. (API 키는 제외)" else "백업 실패: ${ok.exceptionOrNull()?.message}"
            Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("파일을 열 수 없음")
                    val file = BackupCodec.decode(text)
                    storage.savePoints(file.points)
                    storage.saveSettings(file.settings.copy(lastUpdateCheckEpochMs = 0L))
                    storage.saveFeedingAlarms(file.feedingAlarms)
                    if (file.catchLogs.isNotEmpty()) storage.saveCatchLogs(file.catchLogs)
                    file.deeperScans.forEach { storage.saveDeeperScan(it) }
                    FeedingAlarmScheduler.rescheduleAll(getApplication(), storage)
                    file.points.size
                }
            }
            val msg = res.fold(
                onSuccess = { "복원 완료: 포인트 ${it}개 · 설정 · 피딩 알림 · 조과 일지" },
                onFailure = { "복원 실패: ${it.message}" }
            )
            Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
            reloadAll()
            updateWidgets()
            SyncWorker.schedulePeriodic(getApplication(), storage.getSettings().refreshIntervalHours)
        }
    }

    // 달력 42칸이 다시 그려질 때마다 JSON 디코딩을 반복하지 않도록 조석 캐시를 메모리에 보관
    // (모두 메인 스레드에서 접근하며, 저장·재로딩 시 비웁니다)
    private val tideMemo = HashMap<String, TideDayCache>()

    fun getCachedTideDay(date: LocalDate): TideDayCache? {
        val stationCode = _uiState.value.selectedPoint.stationCode
        val memoKey = "${stationCode}_$date"
        tideMemo[memoKey]?.let { return it }
        val loaded = storage.getTideDay(stationCode, date) ?: return null
        if (tideMemo.size > 400) tideMemo.clear()
        tideMemo[memoKey] = loaded
        return loaded
    }

    private fun loadTideMap(stationCode: String, today: LocalDate, anchor: LocalDate): Map<String, TideDayCache> {
        val map = linkedMapOf<String, TideDayCache>()
        val dates = ((-1L..11L).map { today.plusDays(it) } + (-1L..11L).map { anchor.plusDays(it) }).distinct()
        for (d in dates) {
            val cached = storage.getTideDay(stationCode, d)
            if (cached != null && cached.extremes.isNotEmpty()) {
                map[cached.date] = cached
            }
        }
        return map
    }

    fun setTimeWindow(window: TimeWindow) {
        val s = storage.getSettings().copy(timeWindow = window.name)
        storage.saveSettings(s)
        _uiState.update { it.copy(timeWindow = window, settings = s) }
        updateWidgets()
    }

    fun setFishingStyle(style: FishingStyle) {
        val s = storage.getSettings().copy(fishingStyle = style.name)
        storage.saveSettings(s)
        _uiState.update { it.copy(fishingStyle = style, settings = s) }
        updateWidgets()
    }

    fun toggleFeedingAlarm(date: LocalDate, isMorning: Boolean) {
        val point = _uiState.value.selectedPoint
        val msg = when (val res = FeedingAlarmScheduler.toggleAlarm(getApplication(), storage, date, point, isMorning)) {
            is FeedingToggleResult.Scheduled -> "${res.entry.message}이 설정되었습니다."
            is FeedingToggleResult.Cancelled -> "피딩 알림을 해제했습니다."
            is FeedingToggleResult.AlreadyPassed -> "피딩 시각(${res.timeLabel})이 이미 지나 알림을 설정하지 않았습니다."
        }
        // 상세 시트가 달력 화면을 덮고 있어 하단 메시지가 안 보이므로 토스트로도 알림
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
        _uiState.update { it.copy(feedingAlarms = storage.getFeedingAlarms(), syncMessage = msg) }
    }

    fun syncIfStale() {
        if (_uiState.value.isSyncing) return
        val point = storage.getSelectedPoint()
        val needMarine = storage.getMarine(point.id) == null
        val hasKeys = storage.getKhoaApiKey().isNotBlank() || storage.getKmaWeatherApiKey().isNotBlank()
        if (!hasKeys && !needMarine) return
        val elapsed = System.currentTimeMillis() - storage.getLastSyncEpochMs()
        if (elapsed >= 30 * 60 * 1000L) {
            syncCurrentPoint()
        }
    }

    fun reloadAll() {
        tideMemo.clear()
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
                tideByDate = loadTideMap(selected.stationCode, today, selDate),
                waterTemp = storage.getWaterTemp(selected.stationCode),
                weather = storage.getWeather(selected.nx, selected.ny),
                marine = storage.getMarine(selected.id),
                midWeather = storage.getMidWeather(midRegion),
                warning = storage.getWarning(),
                monthEvents = calendarRepo.getEventsForMonth(month, settings.selectedCalendarIds),
                deviceCalendars = calendarRepo.getDeviceCalendars(),
                hasCalendarPermission = hasPerm,
                feedingAlarms = storage.getFeedingAlarms(),
                khoaKey = storage.getKhoaApiKey(),
                kmaWeatherKey = storage.getKmaWeatherApiKey(),
                kmaWarningKey = storage.getKmaWarningApiKey(),
                extended = storage.getExtended(selected.id),
                fishingStyle = parseFishingStyle(settings.fishingStyle),
                catchLogs = storage.getCatchLogs(),
                deeperScans = storage.getDeeperScans(),
                timeWindow = parseTimeWindow(settings.timeWindow),
                hasCalendarWritePermission = calendarRepo.hasWritePermission(),
                writeCalendar = calendarRepo.resolveWriteCalendar(settings.writeCalendarId)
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
        val today = LocalDate.now(seoulZone)
        _uiState.update {
            it.copy(
                selectedDate = date,
                currentMonth = month,
                selectedDateTide = storage.getTideDay(point.stationCode, date),
                tideByDate = loadTideMap(point.stationCode, today, date),
                tideError = null,
                monthEvents = if (monthChanged) {
                    calendarRepo.getEventsForMonth(month, it.settings.selectedCalendarIds)
                } else it.monthEvents
            )
        }
        val khoaKey = storage.getKhoaApiKey()
        if (khoaKey.isNotBlank()) {
            val needed = (-1L..3L).map { date.plusDays(it) }.filter { d ->
                val c = storage.getTideDay(point.stationCode, d)
                c == null || c.extremes.isEmpty()
            }
            if (needed.isNotEmpty()) {
                viewModelScope.launch {
                    for (d in needed) {
                        client.fetchTideDay(khoaKey, point.stationCode, d)
                            .onSuccess { cache ->
                                storage.saveTideDay(cache)
                                tideMemo.clear()
                                _uiState.update { st ->
                                    if (st.selectedPoint.stationCode == point.stationCode) {
                                        st.copy(
                                            selectedDateTide = if (st.selectedDate == date) storage.getTideDay(point.stationCode, date) else st.selectedDateTide,
                                            tideByDate = loadTideMap(point.stationCode, today, st.selectedDate),
                                            tideError = if (d == date) null else st.tideError
                                        )
                                    } else st
                                }
                            }
                            .onFailure { err ->
                                if (d == date) {
                                    _uiState.update { st ->
                                        if (st.selectedDate == date) st.copy(tideError = err.message) else st
                                    }
                                }
                            }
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
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, syncMessage = null, tideError = null) }
            val errors = mutableListOf<String>()
            val today = LocalDate.now(seoulZone)

            // Open-Meteo 해상 파고·너울·유속 (API 키 불필요)
            client.fetchOpenMeteoMarine(point)
                .onSuccess { storage.saveMarine(it) }
            // Open-Meteo 10일 시간별 날씨 + 모델 신뢰도 (API 키 불필요)
            client.fetchExtendedForecast(point)
                .onSuccess { storage.saveExtended(it) }
                .onFailure { err -> errors += "10일예보(${err.message})" }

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

                val selDate = _uiState.value.selectedDate
                val targetDates = ((0L..9L).map { today.plusDays(it) } + selDate).distinct()
                for (d in targetDates) {
                    val isCore = (d == today || d == selDate)
                    val existing = storage.getTideDay(point.stationCode, d)
                    if (!isCore && existing != null && existing.extremes.isNotEmpty()) continue
                    client.fetchTideDay(khoaKey, point.stationCode, d)
                        .onSuccess { storage.saveTideDay(it) }
                        .onFailure { err ->
                            if (isCore) {
                                errors += "조석(${err.message})"
                                _uiState.update { it.copy(tideError = err.message) }
                            }
                        }
                }
                SyncWorker.triggerTidePrefetch(getApplication())
            }

            runCatching { storage.pruneOldCaches(today) }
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
        mulddaePref: PointMulddaePref,
        currentPref: PointCurrentPref = PointCurrentPref.AUTO
    ) {
        val current = storage.getPoints().toMutableList()
        val id = existingId ?: "pt_${System.currentTimeMillis()}"
        val newPoint = FishingPoint.create(
            id = id,
            name = name.trim(),
            lat = lat,
            lon = lon,
            stationCodeOverride = stationCodeOverride,
            mulddaePref = mulddaePref,
            currentPref = currentPref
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
