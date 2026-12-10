package com.mulddae.calendar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.TideStrengthCategory
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetailSheet(
    date: LocalDate,
    uiState: MainUiState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val mode = uiState.selectedPoint.resolveMulddaeMode(uiState.settings.globalMulddaePref)
    val lunar = MulddaeCalculator.toLunar(date)
    val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
    val moonEmoji = MulddaeCalculator.moonPhaseEmoji(lunar.day)
    val moonName = MulddaeCalculator.moonName(lunar.day)
    val weekNum = MulddaeCalculator.isoWeek(date)
    val hol = MulddaeCalculator.holiday(date)
    val wdNames = listOf("월", "화", "수", "목", "금", "토", "일")
    val wd = wdNames[date.dayOfWeek.value - 1]

    val extremes = uiState.selectedDateTide?.extremes.orEmpty()
    val events = uiState.monthEvents[date].orEmpty()
    val forecasts = uiState.weather?.forecasts.orEmpty()
    val reportKeyword = uiState.selectedPoint.catchReportKeyword()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = moonEmoji, fontSize = 40.sp)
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
            }

            LinearProgressIndicator(
                progress = { mulddae.strength },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outline
            )

            // 1-Tap Catch Report Links (인낚 · 네이버 최신 조황)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { openCatchReport(context, "https://www.innak.kr/bbs/search.php?stx=", reportKeyword) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("인낚 조황 보기", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = { openCatchReport(context, "https://search.naver.com/search.naver?where=nexearch&query=", "$reportKeyword 조황") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("네이버 최신 조황", fontSize = 13.sp)
                }
            }

            // Tide Extremes + Tide Curve
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val wtemSuffix = uiState.waterTemp?.waterTempC?.let { String.format(" · 수온 %.1f°C", it) } ?: ""
                    Text(
                        text = "조석 예보 · ${uiState.selectedPoint.name} (${uiState.selectedPoint.stationName})$wtemSuffix",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (extremes.isEmpty()) {
                        Text(
                            text = "조석 데이터가 없습니다. 설정에서 해양조사원 API 키를 입력하고 새로고침하세요.",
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
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (ex.isHigh) MaterialTheme.colorScheme.primary else OceanColors.SunLight
                                    )
                                    Text(text = ex.time, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${ex.levelCm}cm",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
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

            // Hourly Weather (오늘~모레)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "시간대별 바다 날씨 (오늘~모레 · ${uiState.selectedPoint.name})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (forecasts.isEmpty()) {
                        Text(
                            text = "기상청 단기예보 데이터가 없습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val todayPrefix = LocalDate.now(ZoneId.of("Asia/Seoul"))
                            .format(DateTimeFormatter.BASIC_ISO_DATE)
                        val list = forecasts.filter { it.dateTime >= todayPrefix }.take(24)
                        list.forEach { w -> WeatherRow(w) }
                    }
                }
            }

            Text(
                text = "· 물때는 음력 날짜로 정하는 전통 표기라 실제 조석과 지역에 따라 차이가 날 수 있습니다. 실제 판단은 조석 예보 시각을 우선하세요.\n· 날씨·파고는 예보값이므로 출조 전 기상특보를 반드시 확인하세요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun openCatchReport(context: Context, baseUrl: String, query: String) {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(baseUrl + encoded))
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

@Composable
private fun WeatherRow(w: HourlyWeather) {
    val dateLabel = "${w.dateTime.substring(4, 6)}/${w.dateTime.substring(6, 8)} ${w.dateTime.substring(8, 10)}시"
    val wave = w.waveHeightM?.let { String.format("%.1fm", it) } ?: "-"
    val wind = w.windSpeedMs?.let { String.format("%s %.0fm/s", w.windDirText(), it) } ?: "-"
    val temp = w.tempC?.let { String.format("%.0f°C", it) } ?: ""
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = dateLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(86.dp))
        Text(text = "파고 $wave", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        Text(text = wind, style = MaterialTheme.typography.bodySmall)
        Text(text = "${w.skyText()} $temp", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
