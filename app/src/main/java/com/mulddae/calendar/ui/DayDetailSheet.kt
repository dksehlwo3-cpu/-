package com.mulddae.calendar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.SunMoonCalculator
import com.mulddae.calendar.domain.TideStrengthCategory
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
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
    val extremeTag: String?     // "만 10:13" or "간 03:25"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetailSheet(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit,
    onToggleFeedingAlarm: (LocalDate, Boolean) -> Unit,
    onDismiss: () -> Unit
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
                onToggleFeedingAlarm = onToggleFeedingAlarm
            )
        }
    }
}

@Composable
private fun DayDetailPage(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit,
    onToggleFeedingAlarm: (LocalDate, Boolean) -> Unit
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
    val dayEval = remember(date, uiState.selectedPoint.id, uiState.timeWindow, uiState.weather, uiState.midWeather, uiState.warning, extremes) {
        FishingAdvisor.evaluateDay(
            date = date,
            today = today,
            mode = mode,
            window = uiState.timeWindow,
            weather = uiState.weather,
            midWeatherDays = midDays,
            warning = uiState.warning,
            tideDay = uiState.selectedDateTide
        )
    }

    val datePrefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
    val dayForecasts = forecasts.filter { it.dateTime.startsWith(datePrefix) }
    val turnSummary = FishingAdvisor.buildTideTurnSummary(extremes, dayForecasts, warnings)
    val wtemTip = FishingAdvisor.waterTempSpeciesTip(wtemC, date.monthValue)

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

    // 통합 시간축 생성 (단기 + 중기 10일 + 선택일 조석 곡선 매핑)
    val timelineCols = remember(date, forecasts, midDays, extremes) {
        val cols = mutableListOf<TimelineCol>()
        val startDate = if (date.isBefore(today)) today else date
        val startBasic = startDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val shortItems = forecasts.filter { it.dateTime.length >= 10 && it.dateTime.substring(0, 8) >= startBasic }
        var lastShortIso = ""

        // 조석 높이 보간 함수 (선택일 또는 당일 조석 데이터가 있을 때 곡선 높이 계산)
        fun tideCurveAt(colDate: LocalDate, hour: Int): Pair<Float?, String?> {
            if (colDate != date || extremes.size < 2) return null to null
            val pts = extremes.mapNotNull { ex ->
                val p = ex.time.split(":")
                if (p.size != 2) null else Triple((p[0].toIntOrNull() ?: 0) * 60 + (p[1].toIntOrNull() ?: 0), ex.levelCm.toFloat(), ex)
            }
            if (pts.size < 2) return null to null
            val minLv = pts.minOf { it.second }
            val maxLv = pts.maxOf { it.second }
            val span = (maxLv - minLv).coerceAtLeast(10f)
            val targetMin = hour * 60

            val nearEx = pts.minByOrNull { kotlin.math.abs(it.first - targetMin) }
            val tag = if (nearEx != null && kotlin.math.abs(nearEx.first - targetMin) <= 45) {
                "${if (nearEx.third.isHigh) "만" else "간"} ${nearEx.third.time}"
            } else null

            val norm = when {
                targetMin <= pts.first().first -> (pts.first().second - minLv) / span
                targetMin >= pts.last().first -> (pts.last().second - minLv) / span
                else -> {
                    val idx = pts.indexOfLast { it.first <= targetMin }.coerceIn(0, pts.lastIndex - 1)
                    val (t1, v1, _) = pts[idx]
                    val (t2, v2, _) = pts[idx + 1]
                    val frac = ((targetMin - t1).toFloat() / (t2 - t1).coerceAtLeast(1)).coerceIn(0f, 1f)
                    val v = v1 + (v2 - v1) * ((1f - cos(PI * frac).toFloat()) / 2f)
                    (v - minLv) / span
                }
            }
            return norm.coerceIn(0.05f, 0.95f) to tag
        }

        shortItems.forEach { w ->
            val d = LocalDate.parse(w.dateTime.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE)
            val hr = w.dateTime.substring(8, 10).toIntOrNull() ?: 0
            lastShortIso = d.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val wav = w.waveHeightM ?: 0.5
            val wsd = w.windSpeedMs ?: 4.0
            val (fitLbl, fitClr) = when {
                wav >= 2.0 || wsd >= 11.0 -> "불가" to OceanColors.SunLight
                wav <= 0.7 && wsd <= 5.0 -> "최고" to Color(0xFF10B981)
                wav <= 1.2 && wsd <= 7.5 -> "좋음" to Color(0xFF3B82F6)
                else -> "주의" to Color(0xFFF59E0B)
            }
            val (normH, exTag) = tideCurveAt(d, hr)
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
                waveText = w.waveHeightM?.let { String.format("%.1fm", it) } ?: "-",
                isHighWave = wav >= 1.5,
                windText = w.windSpeedMs?.let { String.format("%.0fm/s", it) } ?: "-",
                windDirDeg = w.windDirDeg,
                tideHeightNorm = normH,
                extremeTag = exTag
            )
        }

        val startIso = startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        midDays.filter { m ->
            m.date >= startIso && (lastShortIso.isBlank() || m.date > lastShortIso)
        }.forEach { m ->
            val d = LocalDate.parse(m.date, DateTimeFormatter.ISO_LOCAL_DATE)
            val maxW = m.waveMaxM ?: 1.0
            val (fitLbl, fitClr) = when {
                maxW >= 2.2 -> "불가" to OceanColors.SunLight
                maxW <= 1.0 -> "좋음" to Color(0xFF3B82F6)
                else -> "보통" to Color(0xFFF59E0B)
            }
            val waveStr = when {
                m.waveMinM != null && m.waveMaxM != null && m.waveMinM != m.waveMaxM ->
                    "${String.format("%.1f", m.waveMinM)}~${String.format("%.1f", m.waveMaxM)}"
                m.waveMaxM != null -> String.format("%.1fm", m.waveMaxM)
                else -> "-"
            }
            val (skyC, ptyC) = parseMidSky(m.skyText)
            cols += TimelineCol(
                date = d,
                hour = if (m.period == "오전") 9 else 15,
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
                tideHeightNorm = null,
                extremeTag = null
            )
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

        // 출조불가 경고 또는 물돌이·점수 요약 카드
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (dayEval.isNoGo || warnings.isNotEmpty()) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                }
            ),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = if (dayEval.isNoGo) "🚫 ${dayEval.reason}" else turnSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (dayEval.isNoGo || warnings.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "물흐름 ${dayEval.flowPercent}%(${dayEval.flowLabel}) · ${uiState.fishingStyle.label} ${dayEval.scoreFor(uiState.fishingStyle)}점 (${dayEval.breakdownFor(uiState.fishingStyle)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = wtemTip,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                onClick = { openCalendarInsert(context, date, "${uiState.selectedPoint.name} 출조 (${mulddae.name})") },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("출조 일정 등록", fontSize = 12.sp, maxLines = 1)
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
                                    color = if (ex.isHigh) MaterialTheme.colorScheme.primary else OceanColors.SunLight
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
                    text = "시간대별 통합 바다예보 (옆으로 드래그 · 단기~중기 10일)",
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
                    events.forEach { ev -> EventRow(ev) }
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
    val lowColor = OceanColors.SunLight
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
                                    color = if (c.isMidTerm) Color(0xFFE67E22) else MaterialTheme.colorScheme.primary,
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
                                color = if (c.isHighWave) OceanColors.SunLight else MaterialTheme.colorScheme.primary,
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

private fun openCalendarInsert(context: Context, date: LocalDate, title: String) {
    val seoul = ZoneId.of("Asia/Seoul")
    val startMs = date.atTime(6, 0).atZone(seoul).toInstant().toEpochMilli()
    val endMs = date.atTime(18, 0).atZone(seoul).toInstant().toEpochMilli()
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, title)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
    }
    runCatching { context.startActivity(intent) }
}

@Composable
private fun EventRow(ev: CalendarEventItem) {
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = ev.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(text = timeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}
