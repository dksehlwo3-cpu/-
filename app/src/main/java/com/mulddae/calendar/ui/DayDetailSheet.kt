package com.mulddae.calendar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.TideStrengthCategory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos

private data class WeatherTimelineCol(
    val date: LocalDate,
    val timeLabel: String,
    val isMidTerm: Boolean,
    val skyCode: Int?,
    val ptyCode: Int?,
    val skyText: String,
    val tempText: String,
    val waveText: String,
    val isHighWave: Boolean,
    val windText: String,
    val windDirDeg: Int?,
    val windDirText: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetailSheet(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit,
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
                onSelectDate = onSelectDate
            )
        }
    }
}

@Composable
private fun DayDetailPage(
    date: LocalDate,
    uiState: MainUiState,
    onSelectDate: (LocalDate) -> Unit
) {
    val context = LocalContext.current
    val seoul = ZoneId.of("Asia/Seoul")
    val today = LocalDate.now(seoul)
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

    val datePrefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
    val dayForecasts = forecasts.filter { it.dateTime.startsWith(datePrefix) }
    val turnSummary = FishingAdvisor.buildTideTurnSummary(extremes, dayForecasts, warnings)

    // 연속 10일 바다날씨 타임라인 (단기 시간별 + 중기 오전/오후)
    val timelineCols = remember(date, forecasts, midDays) {
        val cols = mutableListOf<WeatherTimelineCol>()
        val startDate = if (date.isBefore(today)) today else date
        val startBasic = startDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val shortItems = forecasts.filter { it.dateTime.length >= 10 && it.dateTime.substring(0, 8) >= startBasic }
        var lastShortIso = ""
        shortItems.forEach { w ->
            val d = LocalDate.parse(w.dateTime.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE)
            lastShortIso = d.format(DateTimeFormatter.ISO_LOCAL_DATE)
            cols += WeatherTimelineCol(
                date = d,
                timeLabel = "${w.dateTime.substring(8, 10)}시",
                isMidTerm = false,
                skyCode = w.skyCode,
                ptyCode = w.ptyCode,
                skyText = w.skyText(),
                tempText = w.tempC?.let { String.format("%.0f°", it) } ?: "-",
                waveText = w.waveHeightM?.let { String.format("%.1fm", it) } ?: "-",
                isHighWave = (w.waveHeightM ?: 0.0) >= 1.5,
                windText = w.windSpeedMs?.let { String.format("%.0fm/s", it) } ?: "-",
                windDirDeg = w.windDirDeg,
                windDirText = w.windDirText()
            )
        }
        val startIso = startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        midDays.filter { m ->
            m.date >= startIso && (lastShortIso.isBlank() || m.date > lastShortIso)
        }.forEach { m ->
            val d = LocalDate.parse(m.date, DateTimeFormatter.ISO_LOCAL_DATE)
            val waveStr = when {
                m.waveMinM != null && m.waveMaxM != null && m.waveMinM != m.waveMaxM ->
                    "${String.format("%.1f", m.waveMinM)}~${String.format("%.1f", m.waveMaxM)}"
                m.waveMaxM != null -> String.format("%.1fm", m.waveMaxM)
                else -> "-"
            }
            val (skyC, ptyC) = parseMidSky(m.skyText)
            cols += WeatherTimelineCol(
                date = d,
                timeLabel = m.period,
                isMidTerm = true,
                skyCode = skyC,
                ptyCode = ptyC,
                skyText = m.skyText,
                tempText = "중기",
                waveText = waveStr,
                isHighWave = (m.waveMaxM ?: 0.0) >= 1.5,
                windText = "-",
                windDirDeg = null,
                windDirText = "-"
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 상단 날짜 헤더 (좌우 버튼 + 헤더 영역 스와이프 지원 — 하단 표 스크롤과 충돌 없음)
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
            Text(text = moonEmoji, fontSize = 38.sp)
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
                val kindDesc = when (mulddae.category) {
                    TideStrengthCategory.SARI -> "사리 무렵 · 조차가 크고 물살이 셈"
                    TideStrengthCategory.JOGEUM -> "조금 무렵 · 조차가 작고 물살이 약함"
                    TideStrengthCategory.NORMAL -> "보통 물때"
                }
                Text(
                    text = kindDesc,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = { onSelectDate(date.plusDays(1)) }) {
                Icon(Icons.Default.ChevronRight, contentDescription = "다음 날")
            }
        }

        // 물돌이 · 핵심 한 줄 요약
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (warnings.isNotEmpty()) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                }
            ),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = turnSummary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (warnings.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        LinearProgressIndicator(
            progress = { mulddae.strength },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outline
        )

        // 인낚 선상조황(점주) Chrome 바로 열기 + 출조 일정 원터치 등록
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { openInChrome(context, "https://innak.kr/bbs/board.php?bo_table=D03_2025") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("인낚 선상조황(점주)", fontSize = 13.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = { openCalendarInsert(context, date, "${uiState.selectedPoint.name} 출조 (${mulddae.name})") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("출조 일정 등록", fontSize = 13.sp, maxLines = 1)
            }
        }

        // Tide Extremes + Tide Curve
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val wtemSuffix = wtemC?.let { String.format(" · 현재 수온 %.1f°C", it) } ?: ""
                Text(
                    text = "조석 예보 · ${uiState.selectedPoint.name} (${uiState.selectedPoint.stationName})$wtemSuffix",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (extremes.isEmpty()) {
                    val errText = uiState.tideError?.let { "\n오류 내용: $it" } ?: ""
                    Text(
                        text = "조석 데이터가 없습니다. 설정에서 해양조사원 조석예보(고, 저조) 키를 확인하고 새로고침하세요.$errText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    TideCurveChart(extremes = extremes, modifier = Modifier.fillMaxWidth().height(90.dp))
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
                                Text(
                                    text = "${ex.levelCm}cm",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 연속 10일 바다날씨 가로 드래그 표
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "바다 날씨 (단기~중기 10일 · 옆으로 밀어 다음날 보기)",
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
                    ContinuousWeatherTable(cols = timelineCols, waterTempC = wtemC)
                }
            }
        }

        // Calendar Events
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
                        text = "캘린더 읽기 권한이 없습니다. 설정에서 권한을 허용하면 삼성·구글 캘린더 일정이 표시됩니다.",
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

        Text(
            text = "· 물때는 음력 날짜로 정하는 전통 표기라 실제 조석과 지역에 따라 차이가 날 수 있습니다.\n· 중기예보(4~10일)는 오전/오후 단위 해상 파고이며, 출조 전 단기예보와 기상특보를 반드시 재확인하세요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ContinuousWeatherTable(
    cols: List<WeatherTimelineCol>,
    waterTempC: Double?
) {
    val wdNames = listOf("월", "화", "수", "목", "금", "토", "일")
    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(46.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            LabelCell("날짜")
            LabelCell("시간")
            LabelCell("날씨")
            LabelCell("기온")
            LabelCell("파고")
            LabelCell("풍속")
            LabelCell("풍향")
            if (waterTempC != null) LabelCell("수온")
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            cols.forEachIndexed { idx, c ->
                val isNewDay = idx == 0 || cols[idx - 1].date != c.date
                val wd = wdNames[c.date.dayOfWeek.value - 1]
                val dayHeader = if (isNewDay) "${c.date.monthValue}.${c.date.dayOfMonth}($wd)" else ""

                if (isNewDay && idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(235.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    )
                }

                Column(
                    modifier = Modifier.width(56.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(modifier = Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = dayHeader,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (c.isMidTerm) Color(0xFFE67E22) else MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    DataCell(c.timeLabel, bold = true)
                    Box(modifier = Modifier.height(24.dp), contentAlignment = Alignment.Center) {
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
                    Box(modifier = Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                        val deg = c.windDirDeg
                        if (deg != null) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = c.windDirText,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .size(18.dp)
                                    .rotate((deg + 180).toFloat())
                            )
                        } else {
                            Text("-", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (waterTempC != null) {
                        DataCell(if (c.isMidTerm) "-" else String.format("%.1f°", waterTempC))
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
    Box(modifier = Modifier.height(24.dp), contentAlignment = Alignment.CenterStart) {
        Text(
            text = text,
            fontSize = 12.sp,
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
    Box(modifier = Modifier.height(24.dp), contentAlignment = Alignment.Center) {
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
        1, 4 -> Icon(Icons.Default.WaterDrop, contentDescription = "비", tint = Color(0xFF3B82F6), modifier = Modifier.size(20.dp))
        2, 3 -> Icon(Icons.Default.Grain, contentDescription = "눈/비", tint = Color(0xFF60A5FA), modifier = Modifier.size(20.dp))
        else -> when (skyCode) {
            1 -> Icon(Icons.Default.WbSunny, contentDescription = "맑음", tint = Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
            3 -> Icon(Icons.Default.WbCloudy, contentDescription = "구름많음", tint = Color(0xFF9CA3AF), modifier = Modifier.size(20.dp))
            else -> Icon(Icons.Default.Cloud, contentDescription = "흐림", tint = Color(0xFF6B7280), modifier = Modifier.size(20.dp))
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
private fun TideCurveChart(
    extremes: List<TideExtreme>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val dotHigh = MaterialTheme.colorScheme.primary
    val dotLow = OceanColors.SunLight

    val points = extremes.mapNotNull { ex ->
        val parts = ex.time.split(":")
        if (parts.size != 2) return@mapNotNull null
        val mins = (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
        Triple(mins.toFloat(), ex.levelCm.toFloat(), ex.isHigh)
    }

    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minLv = points.minOf { it.second }
        val maxLv = points.maxOf { it.second }
        val span = (maxLv - minLv).coerceAtLeast(10f)
        val w = size.width
        val h = size.height
        val padY = 14f

        fun toX(mins: Float) = (mins / 1440f) * w
        fun toY(cm: Float) = h - padY - ((cm - minLv) / span) * (h - padY * 2)

        val path = Path()
        for (i in 0 until points.size - 1) {
            val (t1, v1, _) = points[i]
            val (t2, v2, _) = points[i + 1]
            val steps = 16
            for (s in 0..steps) {
                val frac = s / steps.toFloat()
                val t = t1 + (t2 - t1) * frac
                val v = v1 + (v2 - v1) * ((1f - cos(PI * frac).toFloat()) / 2f)
                val x = toX(t)
                val y = toY(v)
                if (i == 0 && s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 4f, cap = StrokeCap.Round))

        points.forEach { (t, v, isHigh) ->
            drawCircle(
                color = if (isHigh) dotHigh else dotLow,
                radius = 7f,
                center = Offset(toX(t), toY(v))
            )
        }
    }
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
