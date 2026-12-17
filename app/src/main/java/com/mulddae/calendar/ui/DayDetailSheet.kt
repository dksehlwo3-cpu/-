package com.mulddae.calendar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.FishingWindowFinder
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.SunMoonCalculator
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.domain.BeginnerMetricTip
import com.mulddae.calendar.domain.FishingWindow
import com.mulddae.calendar.domain.RainLevel
import com.mulddae.calendar.domain.SpeciesGuide
import com.mulddae.calendar.domain.SunMoonInfo
import com.mulddae.calendar.domain.TideCurve
import com.mulddae.calendar.domain.WeatherCodes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos

private data class TimelineCol(
    val date: LocalDate,
    val hour: Int,
    val timeLabel: String,
    val isMidTerm: Boolean,
    val isCurrentHour: Boolean,
    val fitLabel: String,
    val fitColor: Color,
    val skyCode: Int?,
    val ptyCode: Int?,
    val tempText: String,
    val waveText: String,
    val isHighWave: Boolean,
    val windText: String,
    val windDirDeg: Int?,
    val tideHeightNorm: Float?, // 0.0..1.0 for graph only (no numbers)
    val extremeTag: String?,    // "만 10:13" or "간 03:25"
    val confText: String = "●", // 예보 신뢰도 ●높음 ◐보통 ○낮음
    val confColor: Color = Color(0xFF10B981),
    val isExtended: Boolean = false // Open-Meteo 시간별 구간
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetailSheet(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit,
    onToggleFeedingAlarm: (LocalDate, Boolean) -> Unit,
    onDismiss: () -> Unit,
    onAddTrip: (LocalDate) -> Unit = {},
    onEditEvent: (CalendarEventItem) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            DayDetailPage(
                date = date,
                uiState = uiState,
                onSelectDate = onSelectDate,
                onToggleFeedingAlarm = onToggleFeedingAlarm,
                onAddTrip = onAddTrip,
                onEditEvent = onEditEvent
            )
        }
    }
}

@Composable
private fun DayDetailPage(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit,
    onToggleFeedingAlarm: (LocalDate, Boolean) -> Unit,
    onAddTrip: (LocalDate) -> Unit,
    onEditEvent: (CalendarEventItem) -> Unit
) {
    val context = LocalContext.current
    val seoul = ZoneId.of("Asia/Seoul")
    val now = LocalDateTime.now(seoul)
    val today = now.toLocalDate()
    val mode = uiState.selectedPoint.resolveMulddaeMode(uiState.settings.globalMulddaePref)
    val lunar = MulddaeCalculator.toLunar(date)
    val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
    val moonEmoji = MulddaeCalculator.moonPhaseEmoji(lunar.day)
    val moonName = MulddaeCalculator.moonName(lunar.day)
    val weekNum = MulddaeCalculator.isoWeek(date)
    val hol = MulddaeCalculator.holiday(date)
    val wdNames = listOf("월", "화", "수", "목", "금", "토", "일")
    val wd = wdNames[date.dayOfWeek.value - 1]

    val extremes = if (date == uiState.selectedDate) uiState.selectedDateTide?.extremes.orEmpty() else emptyList()
    val events = uiState.monthEvents[date].orEmpty()
    val forecasts = uiState.weather?.forecasts.orEmpty()
    val midDays = uiState.midWeather?.days.orEmpty()
    val warnings = uiState.warning?.warnings.orEmpty()
    val wtemC = uiState.waterTemp?.waterTempC

    val sunMoon = remember(date, uiState.selectedPoint.id) {
        SunMoonCalculator.calculate(date, uiState.selectedPoint.lat, uiState.selectedPoint.lon, lunar.day)
    }
    val currentStrength = uiState.selectedPoint.resolveCurrentStrength(uiState.marine)
    val isEastSea = uiState.selectedPoint.isEastSea()
    val marineMap = remember(uiState.marine) {
        uiState.marine?.hourly?.associateBy { it.dateTime }.orEmpty()
    }
    val dayEval = remember(date, uiState.selectedPoint.id, uiState.timeWindow, uiState.targetSpecies, uiState.weather, uiState.marine, uiState.midWeather, uiState.warning, extremes, uiState.extended) {
        FishingAdvisor.evaluateDay(
            date = date,
            today = today,
            mode = mode,
            window = uiState.timeWindow,
            weather = uiState.weather,
            midWeatherDays = midDays,
            warning = uiState.warning,
            tideDay = uiState.selectedDateTide,
            currentStrength = currentStrength,
            isEastSea = isEastSea,
            marine = uiState.marine,
            extended = uiState.extended,
            species = uiState.targetSpecies
        )
    }
    val hourCondProvider = remember(date, uiState.weather, uiState.marine, uiState.extended) {
        FishingWindowFinder.conditionsFor(date, uiState.weather, uiState.marine, uiState.extended)
    }
    val bestWindow = remember(date, uiState.selectedPoint.id, uiState.timeWindow, hourCondProvider, extremes) {
        FishingWindowFinder.best(extremes, sunMoon.sunrise, sunMoon.sunset, uiState.timeWindow, hourCondProvider)
    }
    val extHourly = uiState.extended?.hourly.orEmpty()
    val prelim = uiState.warning?.preliminary.orEmpty()

    val datePrefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
    val dayForecasts = forecasts.filter { it.dateTime.startsWith(datePrefix) }
    val turnSummary = FishingAdvisor.buildTideTurnSummary(
        extremes, dayForecasts, if (dayEval.isNoGo) warnings else emptyList()
    )
    val resolvedWt = SpeciesGuide.resolveWaterTemp(date, today, uiState.waterTemp, uiState.marine)
    val wtemTip = FishingAdvisor.waterTempSpeciesTip(resolvedWt?.tempC ?: wtemC, date.monthValue)

    // Notification permission launcher
    var pendingAlarmIsMorning by remember { mutableStateOf<Boolean?>(null) }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val isMorn = pendingAlarmIsMorning
        pendingAlarmIsMorning = null
        if (granted && isMorn != null) {
            onToggleFeedingAlarm(date, isMorn)
        }
    }

    fun triggerAlarmWithPerm(isMorning: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingAlarmIsMorning = isMorning
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onToggleFeedingAlarm(date, isMorning)
    }

    val morningAlarmOn = uiState.feedingAlarms.any { it.key == "${date}_true" }
    val nightAlarmOn = uiState.feedingAlarms.any { it.key == "${date}_false" }

    val tideByDate = uiState.tideByDate

    // 통합 시간축 생성 (단기 + 중기 10일 + Open-Meteo 파고 + 다일 연속 조석 곡선)
    val timelineCols = remember(date, forecasts, midDays, extremes, tideByDate, marineMap, extHourly) {
        val cols = mutableListOf<TimelineCol>()
        val startDate = if (date.isBefore(today)) today else date
        val startBasic = startDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val shortItems = forecasts.filter { it.dateTime.length >= 10 && it.dateTime.substring(0, 8) >= startBasic }
        var lastShortIso = ""

        // 여러 날의 간·만조 시각을 연속 epochMin 타임라인으로 통합
        val allTidePts = buildList {
            val merged = LinkedHashMap<String, List<com.mulddae.calendar.data.TideExtreme>>()
            tideByDate.forEach { (iso, cache) ->
                if (cache.extremes.isNotEmpty()) merged[iso] = cache.extremes
            }
            if (extremes.isNotEmpty()) {
                merged[date.format(DateTimeFormatter.ISO_LOCAL_DATE)] = extremes
            }
            merged.toSortedMap().forEach { (iso, exList) ->
                val d = runCatching { LocalDate.parse(iso, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull() ?: return@forEach
                exList.forEach { ex ->
                    val p = ex.time.split(":")
                    if (p.size == 2) {
                        val hh = p[0].toIntOrNull()?.coerceIn(0, 23) ?: return@forEach
                        val mm = p[1].toIntOrNull()?.coerceIn(0, 59) ?: return@forEach
                        val epochMin = LocalDateTime.of(d, LocalTime.of(hh, mm)).atZone(seoul).toEpochSecond() / 60L
                        add(Triple(epochMin, ex.levelCm.toFloat(), ex))
                    }
                }
            }
        }.sortedBy { it.first }

        val minLv = if (allTidePts.isNotEmpty()) allTidePts.minOf { it.second } else 0f
        val maxLv = if (allTidePts.isNotEmpty()) allTidePts.maxOf { it.second } else 100f
        val span = (maxLv - minLv).coerceAtLeast(10f)

        fun tideNormAt(colDate: LocalDate, hour: Int): Float? {
            if (allTidePts.size < 2) return null
            val targetMin = LocalDateTime.of(colDate, LocalTime.of(hour.coerceIn(0, 23), 0)).atZone(seoul).toEpochSecond() / 60L
            val firstT = allTidePts.first().first
            val lastT = allTidePts.last().first
            if (targetMin < firstT - 180L || targetMin > lastT + 180L) return null
            val norm = when {
                targetMin <= firstT -> (allTidePts.first().second - minLv) / span
                targetMin >= lastT -> (allTidePts.last().second - minLv) / span
                else -> {
                    val idx = allTidePts.indexOfLast { it.first <= targetMin }.coerceIn(0, allTidePts.lastIndex - 1)
                    val (t1, v1, _) = allTidePts[idx]
                    val (t2, v2, _) = allTidePts[idx + 1]
                    val frac = ((targetMin - t1).toFloat() / (t2 - t1).coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val v = v1 + (v2 - v1) * ((1f - cos(PI * frac).toFloat()) / 2f)
                    (v - minLv) / span
                }
            }
            return norm.coerceIn(0.05f, 0.95f)
        }

        shortItems.forEach { w ->
            val d = LocalDate.parse(w.dateTime.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE)
            val hr = w.dateTime.substring(8, 10).toIntOrNull() ?: 0
            lastShortIso = d.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val mHour = marineMap[w.dateTime]
            val realWave = mHour?.waveHeightM ?: w.waveHeightM
            val eastExtra = if (isEastSea) 0.15 else 0.0
            val effWav = (realWave ?: 0.5) + eastExtra
            val wsd = w.windSpeedMs ?: 4.0
            val (fitLbl, fitClr) = when {
                effWav >= 1.45 || wsd >= 10.5 -> "불가" to OceanColors.SunLight
                effWav <= 0.50 && wsd <= 5.0 -> "최고" to Color(0xFF10B981)
                effWav <= 0.80 && wsd <= 7.5 -> "좋음" to Color(0xFF3B82F6)
                else -> "주의" to Color(0xFFF59E0B)
            }
            val normH = tideNormAt(d, hr)
            cols += TimelineCol(
                date = d,
                hour = hr,
                timeLabel = String.format("%02d시", hr),
                isMidTerm = false,
                isCurrentHour = (d == today && hr == now.hour),
                fitLabel = fitLbl,
                fitColor = fitClr,
                skyCode = w.skyCode,
                ptyCode = w.ptyCode,
                tempText = w.tempC?.let { String.format("%.0f°", it) } ?: "-",
                waveText = realWave?.let { String.format("%.1fm", it) } ?: "-",
                isHighWave = effWav >= 0.85,
                windText = w.windSpeedMs?.let { String.format("%.0fm/s", it) } ?: "-",
                windDirDeg = w.windDirDeg,
                tideHeightNorm = normH,
                extremeTag = null
            )
        }

        val startIso = startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)

        // 단기예보 이후 ~10일: Open-Meteo 시간별(3시간 간격) + 모델 신뢰도
        var lastCoveredIso = lastShortIso
        extHourly.filter { e ->
            e.dateTime.length >= 10 && e.dateTime.substring(0, 8) >= startBasic
        }.forEach { e ->
            val d = runCatching { LocalDate.parse(e.dateTime.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull() ?: return@forEach
            val iso = d.format(DateTimeFormatter.ISO_LOCAL_DATE)
            if (lastShortIso.isNotBlank() && iso <= lastShortIso) return@forEach
            val hr = e.dateTime.substring(8, 10).toIntOrNull() ?: return@forEach
            if (hr % 3 != 0) return@forEach
            lastCoveredIso = iso
            val realWave = marineMap[e.dateTime]?.waveHeightM
            val effWav = (realWave ?: 0.5) + (if (isEastSea) 0.15 else 0.0)
            val wsd = e.windMs ?: 4.0
            val (fitLbl, fitClr) = when {
                effWav >= 1.45 || wsd >= 10.5 -> "불가" to OceanColors.NoGo
                effWav <= 0.50 && wsd <= 5.0 -> "최고" to OceanColors.Good
                effWav <= 0.80 && wsd <= 7.5 -> "좋음" to OceanColors.Fair
                else -> "주의" to OceanColors.Poor
            }
            val (skyC, ptyC) = WeatherCodes.toSkyPty(e.weatherCode)
            val level = WeatherCodes.confidenceLevel(e.windSpreadMs)
            cols += TimelineCol(
                date = d,
                hour = hr,
                timeLabel = String.format("%02d시", hr),
                isMidTerm = false,
                isCurrentHour = false,
                fitLabel = fitLbl,
                fitColor = fitClr,
                skyCode = skyC,
                ptyCode = ptyC,
                tempText = e.tempC?.let { String.format("%.0f°", it) } ?: "-",
                waveText = realWave?.let { String.format("%.1fm", it) } ?: "-",
                isHighWave = effWav >= 0.85,
                windText = e.windMs?.let { String.format("%.0fm/s", it) } ?: "-",
                windDirDeg = e.windDirDeg,
                tideHeightNorm = tideNormAt(d, hr),
                extremeTag = null,
                confText = WeatherCodes.confidenceSymbol(level),
                confColor = when (level) {
                    3 -> OceanColors.Good
                    2 -> OceanColors.Poor
                    1 -> OceanColors.NoGo
                    else -> OceanColors.Unknown
                },
                isExtended = true
            )
        }

        midDays.filter { m ->
            m.date >= startIso && (lastCoveredIso.isBlank() || m.date > lastCoveredIso)
        }.forEach { m ->
            val d = LocalDate.parse(m.date, DateTimeFormatter.ISO_LOCAL_DATE)
            val dBasic = d.format(DateTimeFormatter.BASIC_ISO_DATE)
            val hoursRange = when (m.period) {
                "오전" -> 6..11
                "오후" -> 12..17
                else -> 6..17
            }
            val marinePeriodMax = hoursRange.mapNotNull { h ->
                marineMap[dBasic + String.format("%02d00", h)]?.waveHeightM
            }.maxOrNull()
            val realMidWave = marinePeriodMax ?: m.waveMaxM
            val effMidWave = (realMidWave ?: 0.8) + (if (isEastSea) 0.15 else 0.0)
            val (fitLbl, fitClr) = when {
                effMidWave >= 1.65 -> "불가" to OceanColors.SunLight
                effMidWave <= 0.50 -> "최고" to Color(0xFF10B981)
                effMidWave <= 0.85 -> "좋음" to Color(0xFF3B82F6)
                else -> "주의" to Color(0xFFF59E0B)
            }
            val waveStr = when {
                marinePeriodMax != null -> String.format("%.1fm", marinePeriodMax)
                m.waveMinM != null && m.waveMaxM != null && m.waveMinM != m.waveMaxM ->
                    "${String.format("%.1f", m.waveMinM)}~${String.format("%.1f", m.waveMaxM)}"
                m.waveMaxM != null -> String.format("%.1fm", m.waveMaxM)
                else -> "-"
            }
            val maxW = effMidWave
            val (skyC, ptyC) = parseMidSky(m.skyText)
            val midHour = if (m.period == "오전") 9 else 15
            cols += TimelineCol(
                date = d,
                hour = midHour,
                timeLabel = m.period,
                isMidTerm = true,
                isCurrentHour = false,
                fitLabel = fitLbl,
                fitColor = fitClr,
                skyCode = skyC,
                ptyCode = ptyC,
                tempText = "중기",
                waveText = waveStr,
                isHighWave = maxW >= 1.5,
                windText = "-",
                windDirDeg = null,
                tideHeightNorm = tideNormAt(d, midHour),
                extremeTag = null,
                confText = "◐",
                confColor = OceanColors.Poor
            )
        }

        // 각 간·만조를 가장 가까운 단일 열에만 매핑해 중복 라벨 방지
        if (cols.isNotEmpty() && allTidePts.isNotEmpty()) {
            val colEpochMins = cols.map { c ->
                LocalDateTime.of(c.date, LocalTime.of(c.hour.coerceIn(0, 23), 0)).atZone(seoul).toEpochSecond() / 60L
            }
            val assignedTags = mutableMapOf<Int, String>()
            for ((exMin, _, ex) in allTidePts) {
                var bestIdx = -1
                var bestDiff = Long.MAX_VALUE
                colEpochMins.forEachIndexed { idx, cMin ->
                    val diff = kotlin.math.abs(cMin - exMin)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        bestIdx = idx
                    }
                }
                val maxDiff = if (bestIdx >= 0 && cols[bestIdx].isMidTerm) 180L else 55L
                if (bestIdx >= 0 && bestDiff <= maxDiff && !assignedTags.containsKey(bestIdx)) {
                    assignedTags[bestIdx] = "${if (ex.isHigh) "만" else "간"} ${ex.time}"
                }
            }
            assignedTags.forEach { (idx, tag) ->
                cols[idx] = cols[idx].copy(extremeTag = tag)
            }
        }
        cols
    }

    var dragAccum by remember(date) { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 상단 날짜 헤더
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(date) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragAccum > 80f) onSelectDate(date.minusDays(1))
                            else if (dragAccum < -80f) onSelectDate(date.plusDays(1))
                            dragAccum = 0f
                        },
                        onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount }
                    )
                }
        ) {
            IconButton(onClick = { onSelectDate(date.minusDays(1)) }) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "이전 날")
            }
            Text(text = moonEmoji, fontSize = 36.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${date.monthValue}월 ${date.dayOfMonth}일 ($wd) · ${mulddae.name}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = buildString {
                        append("${weekNum}주차 · ${lunar.fullLabel()} · $moonName")
                        if (hol != null) append(" · $hol")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "일출 ${sunMoon.sunriseStr()} · 일몰 ${sunMoon.sunsetStr()} · ${sunMoon.moonBrightnessLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = { onSelectDate(date.plusDays(1)) }) {
                Icon(Icons.Default.ChevronRight, contentDescription = "다음 날")
            }
        }

        var showWtSheet by remember { mutableStateOf(false) }
        var metricPopup by remember { mutableStateOf<Pair<String, BeginnerMetricTip>?>(null) }

        // 모레 이후 날짜에서 현재 발효 중인 특보가 있을 때는 참고 배지로 분리 (금메달 모순 해소)
        if (dayEval.hasActiveWarningRef && !dayEval.isNoGo && warnings.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = OceanColors.Poor.copy(alpha = 0.16f)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "⚠ 참고: 현재(${today.monthValue}/${today.dayOfMonth} 기준) ${warnings.joinToString(", ")} 발효 중 · 출조 전 해제 여부를 확인하세요.",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = OceanColors.Poor,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        // 조과 지수 링 + 물돌이·점수 요약 카드 (목업 스타일)
        val mainScore = if (dayEval.isNoGo) 0 else dayEval.scoreFor(uiState.fishingStyle)
        val ratingLabel = when {
            dayEval.isNoGo -> "불가"
            mainScore >= 80 -> "최적"
            mainScore >= 70 -> "좋음"
            mainScore >= 55 -> "보통"
            else -> "애매"
        }
        val ringColor = scoreColor(mainScore, dayEval.isNoGo)
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (dayEval.isNoGo) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ScoreRing(
                        score = mainScore,
                        color = ringColor,
                        diameter = 62.dp,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        textColor = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ratingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ringColor
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (dayEval.isNoGo) "🚫 ${dayEval.reason}" else turnSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (dayEval.isNoGo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    val curBadge = if (uiState.marine?.maxCurrentMs != null && uiState.selectedPoint.currentPref == com.mulddae.calendar.data.PointCurrentPref.AUTO) {
                        "${currentStrength.label}·최대${String.format("%.2f", uiState.marine.maxCurrentMs)}m/s"
                    } else currentStrength.label
                    Text(
                        text = "물흐름 ${dayEval.flowPercent}%(${dayEval.flowLabel}) · $curBadge",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val skyNow = dayForecasts.firstOrNull { it.dateTime.endsWith("1200") }?.skyText()
                        ?: dayForecasts.firstOrNull()?.skyText()
                    val rainOrSky = when (dayEval.rainLevel) {
                        RainLevel.HEAVY -> "🌧 강한 비"
                        RainLevel.LIGHT -> "🌧 약한 비"
                        RainLevel.NONE -> skyNow ?: "맑음/구름"
                    }
                    val waveTxt = dayEval.maxWaveM?.let { String.format("파고 %.1fm", it) } ?: "파고 -"
                    val windTxt = dayEval.maxWindMs?.let { String.format("풍속 %.0fm/s", it) } ?: "풍속 -"
                    Text(
                        text = "$rainOrSky · $waveTxt · $windTxt (${uiState.fishingStyle.label})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (dayEval.rainLevel != RainLevel.NONE) OceanColors.Fair else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (prelim.isNotEmpty()) {
                        Text(
                            text = "🔔 예비특보: ${prelim.joinToString(" / ")}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = OceanColors.Poor
                        )
                    }
                }
            }
        }

        // 통합 24시간 출조 그래프 (조위 곡선 + 일출/일몰 피딩 + 추천 3시간)
        val tidePts = remember(date, tideByDate, extremes) {
            TideCurve.points(
                tideByDate[date.minusDays(1).toString()],
                uiState.selectedDateTide?.takeIf { it.date == date.toString() } ?: tideByDate[date.toString()],
                tideByDate[date.plusDays(1).toString()]
            )
        }
        if (tidePts.size >= 2) {
            IntegratedDayChart(
                date = date,
                today = today,
                now = now,
                tidePts = tidePts,
                sunMoon = sunMoon,
                bestWindow = bestWindow,
                hourCond = hourCondProvider
            )
        }

        // 초보용 4대 핵심 지표 타일 (수온·기압·물흐름·월령) - 누르면 상세 설명/어종 시트
        val dayExt = extHourly.filter { it.dateTime.startsWith(datePrefix) }
        val midPressure = dayExt.firstOrNull { it.dateTime.endsWith("1200") }?.pressureHpa
            ?: dayExt.mapNotNull { it.pressureHpa }.takeIf { it.isNotEmpty() }?.average()
        val prevPressure = dayExt.firstOrNull { it.dateTime.endsWith("0900") }?.pressureHpa
        val pDelta = if (midPressure != null && prevPressure != null) midPressure - prevPressure else null
        val pTip = SpeciesGuide.pressureTip(midPressure, pDelta)
        val fTip = SpeciesGuide.flowTip(dayEval.flowPercent, currentStrength)
        val mTip = SpeciesGuide.moonTip(lunar.day)

        val skySummary = when (dayEval.rainLevel) {
            RainLevel.HEAVY -> "🌧 강한 비"
            RainLevel.LIGHT -> "🌧 약한 비"
            RainLevel.NONE -> dayForecasts.firstOrNull { it.dateTime.endsWith("1200") }?.skyText()
                ?: dayForecasts.firstOrNull()?.skyText()
                ?: "예보 대기"
        }
        val rainTip = when (dayEval.rainLevel) {
            RainLevel.NONE -> BeginnerMetricTip(
                statusLabel = skySummary,
                shortHint = "비 걱정 없는 날씨",
                detailText = "비 예보가 없어 시야와 채비 관리가 편합니다. 흐린 날에는 오히려 물고기 경계심이 줄어 입질이 활발해지기도 합니다."
            )
            RainLevel.LIGHT -> BeginnerMetricTip(
                statusLabel = "🌧 약한 비 (~1mm)",
                shortHint = "우비 착용 시 출조 가능",
                detailText = "시간당 1mm 안팎의 약한 비는 우비·방수 장갑을 챙기면 충분히 낚시할 수 있습니다. 다만 두족류(문어·오징어)는 물이 흐려지면 입질이 줄 수 있습니다."
            )
            RainLevel.HEAVY -> BeginnerMetricTip(
                statusLabel = "🌧 강한 비 (3mm+)",
                shortHint = "체온 저하·미끄럼 주의",
                detailText = "시간당 3mm 이상의 비는 채비 엉킴, 시야 저하, 갯바위·테트라포드 미끄럼 위험이 커 추천 순위에서 감점됩니다."
            )
        }
        val waveVal = dayEval.maxWaveM
        val windVal = dayEval.maxWindMs
        val waveTip = BeginnerMetricTip(
            statusLabel = waveVal?.let {
                val swellTxt = if (dayEval.isSwellRisk) " · 너울주의" else ""
                String.format("%.1fm · %s$swellTxt", it, windVal?.let { w -> "${w.toInt()}m/s" } ?: "-")
            } ?: "예보 대기",
            shortHint = if (dayEval.isSwellRisk) "장주기 너울 갯바위 위험" else if ((waveVal ?: 0.0) >= 0.9) "선상 멀미·채비 주의" else "무난한 해상 상태",
            detailText = "파고 0.5m 이하는 초보자도 편한 잔잔한 바다입니다. 0.9~1.1m 구간은 선상에서는 멀미와 채비 안착이 불리해 감점되지만, 너울(주기 8초↑)이 없는 갯바위에서는 포말이 생겨 감성돔·방어 입질에 유리할 수 있습니다."
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricGuideTile(
                    title = "날씨 · 강수 ⓘ",
                    value = rainTip.statusLabel,
                    hint = rainTip.shortHint,
                    accent = if (dayEval.rainLevel != RainLevel.NONE) OceanColors.Fair else OceanColors.Good,
                    onClick = { metricPopup = "날씨와 강수" to rainTip },
                    modifier = Modifier.weight(1f)
                )
                MetricGuideTile(
                    title = "파고 · 바람 ⓘ",
                    value = waveTip.statusLabel,
                    hint = waveTip.shortHint,
                    accent = if (dayEval.isSwellRisk) OceanColors.NoGo else OceanColors.Boat,
                    onClick = { metricPopup = "파고와 너울·바람" to waveTip },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val wtVal = resolvedWt?.tempC
                val wtTitle = if (resolvedWt?.isForecast == true) "예상 수온 · 어종 ▸" else "현재 수온 · 어종 ▸"
                val wtLabel = wtVal?.let { String.format("%.1f°C · %s", it, SpeciesGuide.tempBadgeLabel(it).first) } ?: "관측 대기"
                MetricGuideTile(
                    title = wtTitle,
                    value = wtLabel,
                    hint = if (wtVal != null) "눌러서 추천 어종 보기" else "계절 추천 어종 보기",
                    accent = OceanColors.Good,
                    onClick = { showWtSheet = true },
                    modifier = Modifier.weight(1f)
                )
                MetricGuideTile(
                    title = "기압 · 입질 영향 ⓘ",
                    value = pTip.statusLabel,
                    hint = pTip.shortHint,
                    accent = OceanColors.Fair,
                    onClick = { metricPopup = "기압과 입질" to pTip },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricGuideTile(
                    title = "물흐름 · 조류 ⓘ",
                    value = fTip.statusLabel,
                    hint = fTip.shortHint,
                    accent = OceanColors.Boat,
                    onClick = { metricPopup = "물흐름과 채비" to fTip },
                    modifier = Modifier.weight(1f)
                )
                MetricGuideTile(
                    title = "월령 · 달 밝기 ⓘ",
                    value = mTip.statusLabel,
                    hint = mTip.shortHint,
                    accent = OceanColors.Poor,
                    onClick = { metricPopup = "월령과 밤낚시" to mTip },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (showWtSheet) {
            WaterTempSpeciesSheet(
                date = date,
                resolvedTemp = resolvedWt,
                isEastSea = isEastSea,
                style = uiState.fishingStyle,
                window = uiState.timeWindow,
                onDismiss = { showWtSheet = false }
            )
        }
        metricPopup?.let { (title, tip) ->
            AlertDialog(
                onDismissRequest = { metricPopup = null },
                title = { Text("$title (${tip.statusLabel})", style = MaterialTheme.typography.titleMedium) },
                text = { Text(tip.detailText, style = MaterialTheme.typography.bodyMedium) },
                confirmButton = {
                    TextButton(onClick = { metricPopup = null }) { Text("확인") }
                }
            )
        }

        // 점수 구성 + 추천 시간대
        if (!dayEval.isNoGo) {
            val sc = dayEval.scoreFor(uiState.fishingStyle)
            val parts = dayEval.partsFor(uiState.fishingStyle)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ScoreRing(score = sc, color = scoreColor(sc), diameter = 58.dp)
                        Text(
                            text = dayEval.outlookFor(uiState.fishingStyle).label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor(sc)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bestWindow?.let { w ->
                            Text(
                                text = "⭐ 추천 시간대 ${w.label()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (w.reasons.isNotEmpty()) {
                                Text(
                                    text = w.reasons.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (parts.isNotEmpty()) {
                            ScoreBars(parts = parts, color = scoreColor(sc))
                        }
                        if (dayEval.lowConfidence) {
                            Text(
                                text = "○ 예보 모델끼리 차이가 커서 불확실한 날입니다",
                                style = MaterialTheme.typography.labelSmall,
                                color = OceanColors.Poor
                            )
                        }
                    }
                }
            }
        }

        // 피딩타임 가벼운 알람 버튼 2개 (새벽 vs 오후·야간)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = morningAlarmOn,
                onClick = { triggerAlarmWithPerm(true) },
                leadingIcon = {
                    Icon(
                        if (morningAlarmOn) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("새벽·아침 피딩알림", fontSize = 12.sp) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = nightAlarmOn,
                onClick = { triggerAlarmWithPerm(false) },
                leadingIcon = {
                    Icon(
                        if (nightAlarmOn) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("오후·야간 피딩알림", fontSize = 12.sp) },
                modifier = Modifier.weight(1f)
            )
        }

        // 인낚 선상조황(점주) Chrome 바로 열기 + 출조 일정 등록
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { openInChrome(context, "https://innak.kr/bbs/board.php?bo_table=D03_2025") },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("선상조황(인낚)", fontSize = 12.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = { onAddTrip(date) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("일정 추가", fontSize = 12.sp, maxLines = 1)
            }
        }

        // 간·만조 시각 요약 (중복 곡선 그래프 제거)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "간·만조 시각 · ${uiState.selectedPoint.name} (${uiState.selectedPoint.stationName})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (extremes.isEmpty()) {
                    val errText = uiState.tideError?.let { "\n진단 내용: $it" } ?: ""
                    Text(
                        text = "조석 데이터가 없습니다. 설정에서 해양조사원 조석예보(고, 저조) 키를 확인하고 새로고침하세요.$errText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        extremes.forEach { ex ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (ex.isHigh) "만조" else "간조",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ex.isHigh) MaterialTheme.colorScheme.primary else sundayColor()
                                )
                                Text(text = ex.time, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 통합 시간축 (날씨 + 파고 + 바람 + 조석 흐름 그래프 + 현재시각 세로선)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "시간대별 바다예보 10일 (옆으로 드래그)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (timelineCols.isEmpty()) {
                    Text(
                        text = "표시할 날씨 예보가 없습니다. 새로고침을 눌러주세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    UnifiedWeatherAndTideTimeline(cols = timelineCols)
                    Text(
                        text = "파랑 날짜: 기상청 단기(1시간) · 청록: Open-Meteo(3시간) · 주황: 기상청 중기 / 신뢰도 ●높음 ◐보통 ○낮음",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 이날 조과 기록
        val dayCatches = catchesOn(uiState.catchLogs, date)
        if (dayCatches.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("📒 이날 조과", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    dayCatches.forEach { Text(catchSummary(it), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        // 캘린더 일정
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "캘린더 일정",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (!uiState.hasCalendarPermission) {
                    Text(
                        text = "캘린더 읽기 권한이 없습니다. 설정에서 권한을 허용하면 일정이 표시됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (events.isEmpty()) {
                    Text(
                        text = "등록된 일정이 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    events.forEach { ev -> EventRow(ev, onClick = { onEditEvent(ev) }) }
                }
            }
        }
    }
}

@Composable
private fun UnifiedWeatherAndTideTimeline(cols: List<TimelineCol>) {
    val wdNames = listOf("월", "화", "수", "목", "금", "토", "일")
    val colWidth = 58.dp
    val colWidthPx = with(LocalDensity.current) { colWidth.toPx() }
    val scrollState = rememberScrollState()
    val lineColor = MaterialTheme.colorScheme.primary
    val lowColor = sundayColor()
    val nowLineColor = Color(0xFFEF4444)

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(46.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            LabelCell("날짜")
            LabelCell("시간")
            LabelCell("적합도")
            LabelCell("날씨")
            LabelCell("기온")
            LabelCell("파고")
            LabelCell("풍속")
            LabelCell("풍향")
            LabelCell("신뢰도")
            Box(modifier = Modifier.height(64.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = "조석\n흐름",
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState)
        ) {
            val totalWidth = colWidth * cols.size
            Column(modifier = Modifier.width(totalWidth)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    cols.forEachIndexed { idx, c ->
                        val isNewDay = idx == 0 || cols[idx - 1].date != c.date
                        val wd = wdNames[c.date.dayOfWeek.value - 1]
                        val dayHeader = if (isNewDay) "${c.date.monthValue}.${c.date.dayOfMonth}($wd)" else ""

                        Column(
                            modifier = Modifier
                                .width(colWidth)
                                .then(
                                    if (c.isCurrentHour) {
                                        Modifier.background(nowLineColor.copy(alpha = 0.08f))
                                    } else Modifier
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = dayHeader,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        c.isMidTerm -> OceanColors.Rock
                                        c.isExtended -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    maxLines = 1
                                )
                            }
                            DataCell(c.timeLabel, bold = true)
                            DataCell(c.fitLabel, color = c.fitColor, bold = true)
                            Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                                WeatherIcon(skyCode = c.skyCode, ptyCode = c.ptyCode)
                            }
                            DataCell(
                                text = c.tempText,
                                color = if (c.isMidTerm) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            DataCell(
                                text = c.waveText,
                                color = if (c.isHighWave) sundayColor() else MaterialTheme.colorScheme.primary,
                                bold = true
                            )
                            DataCell(c.windText)
                            Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                                val deg = c.windDirDeg
                                if (deg != null) {
                                    Icon(
                                        imageVector = Icons.Default.Navigation,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .size(17.dp)
                                            .rotate((deg + 180).toFloat())
                                    )
                                } else {
                                    Text("-", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            DataCell(text = c.confText, color = c.confColor, bold = true)
                        }
                    }
                }

                // 시간축에 딱 맞춘 조석 곡선 그래프 (물높이 숫자 없이 곡선 + 만조/간조 점만)
                Box(modifier = Modifier.width(totalWidth).height(64.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val h = size.height
                        val padY = 16f
                        val curvePts = cols.mapIndexedNotNull { idx, c ->
                            val norm = c.tideHeightNorm ?: return@mapIndexedNotNull null
                            val x = (idx + 0.5f) * colWidthPx
                            val y = h - padY - norm * (h - padY * 2)
                            Triple(x, y, c)
                        }
                        if (curvePts.size >= 2) {
                            val path = Path()
                            curvePts.forEachIndexed { i, (x, y, _) ->
                                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path = path, color = lineColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
                        }
                        curvePts.forEach { (x, y, c) ->
                            if (c.extremeTag != null) {
                                val isHigh = c.extremeTag.startsWith("만")
                                drawCircle(
                                    color = if (isHigh) lineColor else lowColor,
                                    radius = 7f,
                                    center = Offset(x, y)
                                )
                            }
                        }
                        // 현재 시각 세로 기준선
                        val nowIdx = cols.indexOfFirst { it.isCurrentHour }
                        if (nowIdx >= 0) {
                            val nx = (nowIdx + 0.5f) * colWidthPx
                            drawLine(
                                color = nowLineColor,
                                start = Offset(nx, 0f),
                                end = Offset(nx, h),
                                strokeWidth = 2.5f
                            )
                        }
                    }
                    // 만/간 시각 라벨만 가볍게 표시
                    Row(modifier = Modifier.fillMaxSize()) {
                        cols.forEach { c ->
                            Box(
                                modifier = Modifier.width(colWidth).fillMaxHeight(),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                c.extremeTag?.let { tag ->
                                    Text(
                                        text = tag,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (tag.startsWith("만")) lineColor else lowColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseMidSky(text: String): Pair<Int?, Int?> = when {
    text.contains("눈") && text.contains("비") -> 4 to 2
    text.contains("눈") -> 4 to 3
    text.contains("비") || text.contains("소나기") -> 4 to 1
    text.contains("구름") -> 3 to 0
    text.contains("흐림") -> 4 to 0
    else -> 1 to 0
}

@Composable
private fun LabelCell(text: String) {
    Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DataCell(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun WeatherIcon(skyCode: Int?, ptyCode: Int?) {
    when (ptyCode) {
        1, 4 -> Icon(Icons.Default.WaterDrop, contentDescription = "비", tint = Color(0xFF3B82F6), modifier = Modifier.size(19.dp))
        2, 3 -> Icon(Icons.Default.Grain, contentDescription = "눈/비", tint = Color(0xFF60A5FA), modifier = Modifier.size(19.dp))
        else -> when (skyCode) {
            1 -> Icon(Icons.Default.WbSunny, contentDescription = "맑음", tint = Color(0xFFF59E0B), modifier = Modifier.size(19.dp))
            3 -> Icon(Icons.Default.WbCloudy, contentDescription = "구름많음", tint = Color(0xFF9CA3AF), modifier = Modifier.size(19.dp))
            else -> Icon(Icons.Default.Cloud, contentDescription = "흐림", tint = Color(0xFF6B7280), modifier = Modifier.size(19.dp))
        }
    }
}

private fun openInChrome(context: Context, url: String) {
    val uri = Uri.parse(url)
    val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.android.chrome")
    }
    val opened = runCatching {
        context.startActivity(chromeIntent)
        true
    }.getOrDefault(false)
    if (!opened) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
}


@Composable
private fun EventRow(ev: CalendarEventItem, onClick: () -> Unit) {
    val timeText = if (ev.allDay) {
        "종일"
    } else {
        Instant.ofEpochMilli(ev.startMillis)
            .atZone(ZoneId.of("Asia/Seoul"))
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = ev.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(text = timeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (ev.isRecurring) "반복" else "✎",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


@Composable
private fun MetricGuideTile(
    title: String,
    value: String,
    hint: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
            Text(hint, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun IntegratedDayChart(
    date: LocalDate,
    today: LocalDate,
    now: LocalDateTime,
    tidePts: List<TideCurve.Pt>,
    sunMoon: SunMoonInfo,
    bestWindow: FishingWindow?,
    hourCond: (Int) -> FishingWindowFinder.HourCond? = { null }
) {
    val surfaceBg = MaterialTheme.colorScheme.surface
    val riseColor = OceanColors.Fair
    val fallColor = OceanColors.Good
    val feedColor = OceanColors.Poor
    val outlineColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("24시간 조위 · 피딩 그래프", style = MaterialTheme.typography.titleSmall)
                Text("들물(파랑) · 날물(초록) · 피딩(노랑)", fontSize = 10.sp, color = textColor)
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(132.dp)) {
                val w = size.width
                val h = size.height
                val topPad = 24.dp.toPx()
                val botPad = 18.dp.toPx()
                val chartH = (h - topPad - botPad).coerceAtLeast(20f)

                // 일출·일몰 피딩 밴드 (±45분)
                val srMin = sunMoon.sunrise.toSecondOfDay() / 60f
                val ssMin = sunMoon.sunset.toSecondOfDay() / 60f
                listOf(srMin, ssMin).forEach { center ->
                    val x1 = ((center - 45f).coerceIn(0f, 1440f) / 1440f) * w
                    val x2 = ((center + 45f).coerceIn(0f, 1440f) / 1440f) * w
                    drawRect(
                        color = feedColor.copy(alpha = 0.16f),
                        topLeft = Offset(x1, 0f),
                        size = androidx.compose.ui.geometry.Size((x2 - x1).coerceAtLeast(2f), h - botPad)
                    )
                }

                // 추천 3시간대 하이라이트
                bestWindow?.let { bw ->
                    val x1 = ((bw.startHour * 60f) / 1440f) * w
                    val x2 = ((bw.endHour * 60f) / 1440f) * w
                    drawRect(
                        color = OceanColors.Good.copy(alpha = 0.14f),
                        topLeft = Offset(x1, 0f),
                        size = androidx.compose.ui.geometry.Size((x2 - x1).coerceAtLeast(2f), h - botPad)
                    )
                }

                // 점선 그리드 (06, 12, 18시 + 중앙선)
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                for (hr in listOf(6, 12, 18)) {
                    val gx = (hr * 60f / 1440f) * w
                    drawLine(
                        color = outlineColor.copy(alpha = 0.25f),
                        start = Offset(gx, topPad),
                        end = Offset(gx, h - botPad),
                        strokeWidth = 1f,
                        pathEffect = dash
                    )
                }
                drawLine(
                    color = outlineColor.copy(alpha = 0.2f),
                    start = Offset(0f, topPad + chartH / 2f),
                    end = Offset(w, topPad + chartH / 2f),
                    strokeWidth = 1f,
                    pathEffect = dash
                )
                // 바닥 기준선
                drawLine(outlineColor.copy(alpha = 0.45f), Offset(0f, h - botPad), Offset(w, h - botPad), strokeWidth = 1.2f)

                val minLv = tidePts.minOf { it.level }.toFloat()
                val maxLv = tidePts.maxOf { it.level }.toFloat()
                val span = (maxLv - minLv).coerceAtLeast(10f)

                fun normY(min: Int): Float {
                    val lv = TideCurve.levelAt(tidePts, min)?.toFloat() ?: minLv
                    val n = ((lv - minLv) / span).coerceIn(0f, 1f)
                    return topPad + chartH * (1f - n)
                }

                // 그라데이션 영역 채움
                val fillPath = Path().apply {
                    moveTo(0f, h - botPad)
                    lineTo(0f, normY(0))
                    for (m in 15..1440 step 15) {
                        lineTo((m / 1440f) * w, normY(m))
                    }
                    lineTo(w, h - botPad)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(riseColor.copy(alpha = 0.28f), riseColor.copy(alpha = 0.0f)),
                        startY = topPad,
                        endY = h - botPad
                    )
                )

                var prevX = 0f
                var prevY = normY(0)
                for (m in 15..1440 step 15) {
                    val x = (m / 1440f) * w
                    val y = normY(m)
                    val rising = TideCurve.isRising(tidePts, m) ?: true
                    drawLine(
                        color = if (rising) riseColor else fallColor,
                        start = Offset(prevX, prevY),
                        end = Offset(x, y),
                        strokeWidth = 3.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    prevX = x
                    prevY = y
                }

                // 오늘 간·만조 점 (외곽선 링)
                tidePts.filter { it.minute in 0..1440 }.forEach { pt ->
                    val cx = (pt.minute / 1440f) * w
                    val cy = normY(pt.minute)
                    val ptColor = if (pt.isHigh) riseColor else fallColor
                    drawCircle(color = surfaceBg, radius = 5.5.dp.toPx(), center = Offset(cx, cy))
                    drawCircle(color = ptColor, radius = 3.8.dp.toPx(), center = Offset(cx, cy))
                }

                // 현재 시각 점선
                if (date == today) {
                    val nowX = ((now.hour * 60 + now.minute) / 1440f) * w
                    drawLine(
                        color = Color.White.copy(alpha = 0.7f),
                        start = Offset(nowX, 0f),
                        end = Offset(nowX, h - botPad),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }

                // 차트 위 일출·일몰·최적·간만조 텍스트 라벨
                val labelPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = 9.5.sp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                labelPaint.color = feedColor.toArgb()
                drawContext.canvas.nativeCanvas.drawText(
                    "일출 ${sunMoon.sunriseStr()}",
                    ((srMin / 1440f) * w).coerceIn(28.dp.toPx(), w - 28.dp.toPx()),
                    11.dp.toPx(),
                    labelPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "일몰 ${sunMoon.sunsetStr()}",
                    ((ssMin / 1440f) * w).coerceIn(28.dp.toPx(), w - 28.dp.toPx()),
                    11.dp.toPx(),
                    labelPaint
                )
                bestWindow?.let { bw ->
                    val midX = (((bw.startHour + bw.endHour) / 2f) * 60f / 1440f) * w
                    labelPaint.color = OceanColors.Good.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        "최적 ${bw.label()}",
                        midX.coerceIn(34.dp.toPx(), w - 34.dp.toPx()),
                        21.dp.toPx(),
                        labelPaint
                    )
                }
                tidePts.filter { it.minute in 60..1380 }.forEach { pt ->
                    val cx = ((pt.minute / 1440f) * w).coerceIn(24.dp.toPx(), w - 24.dp.toPx())
                    val cy = normY(pt.minute)
                    val hh = pt.minute / 60
                    val mm = pt.minute % 60
                    val tag = String.format("%s %02d:%02d", if (pt.isHigh) "만" else "간", hh, mm)
                    labelPaint.color = (if (pt.isHigh) riseColor else fallColor).toArgb()
                    val ty = if (pt.isHigh) (cy - 7.dp.toPx()).coerceAtLeast(22.dp.toPx()) else (cy + 13.dp.toPx()).coerceAtMost(h - 4.dp.toPx())
                    drawContext.canvas.nativeCanvas.drawText(tag, cx, ty, labelPaint)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00시", "06시", "12시", "18시", "24시").forEach { lbl ->
                    Text(lbl, fontSize = 10.sp, color = textColor)
                }
            }
            // 시간대별 파고·풍속 미니 바 스트립
            val slotHours = listOf(0, 6, 12, 18, 22)
            val slotConds = slotHours.map { it to hourCond(it) }
            if (slotConds.any { it.second?.waveM != null || it.second?.windMs != null }) {
                HorizontalDivider(color = outlineColor.copy(alpha = 0.18f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    slotConds.forEach { (hr, c) ->
                        val wv = c?.waveM
                        val ws = c?.windMs
                        val barH = ((wv ?: 0.3) / 1.5).coerceIn(0.18, 1.0).toFloat() * 18f
                        val barColor = when {
                            wv == null -> outlineColor.copy(alpha = 0.35f)
                            wv >= 1.1 -> OceanColors.NoGo
                            wv >= 0.8 -> OceanColors.Poor
                            else -> OceanColors.Fair
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height(barH.dp)
                                    .background(barColor.copy(alpha = 0.78f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            )
                            Text(
                                text = wv?.let { String.format("%.1fm", it) } ?: "-",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    if (c?.rain == true) append("🌧")
                                    append(ws?.let { "${it.toInt()}m/s" } ?: "${hr}시")
                                },
                                fontSize = 9.sp,
                                color = if (c?.rain == true) OceanColors.Fair else textColor
                            )
                        }
                    }
                }
            }
        }
    }
}
