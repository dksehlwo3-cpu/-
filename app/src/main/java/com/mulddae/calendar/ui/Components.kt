package com.mulddae.calendar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mulddae.calendar.domain.DayFishingEval
import com.mulddae.calendar.domain.DayOutlook
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.ScorePart

fun outlookColor(o: DayOutlook): Color = when (o) {
    DayOutlook.GOOD -> OceanColors.Good
    DayOutlook.FAIR -> OceanColors.Fair
    DayOutlook.POOR -> OceanColors.Poor
    DayOutlook.NO_GO -> OceanColors.NoGo
    DayOutlook.UNKNOWN -> OceanColors.Unknown
}

fun scoreColor(score: Int, noGo: Boolean = false): Color = when {
    noGo -> OceanColors.NoGo
    score >= 70 -> OceanColors.Good
    score >= 55 -> OceanColors.Fair
    score >= 40 -> OceanColors.Poor
    else -> OceanColors.Unknown
}

private val WEEKDAYS = listOf("월", "화", "수", "목", "금", "토", "일")
fun weekdayKo(dayOfWeekValue: Int): String = WEEKDAYS[(dayOfWeekValue - 1).coerceIn(0, 6)]

/** 원형 점수 게이지 */
@Composable
fun ScoreRing(
    score: Int,
    color: Color,
    diameter: Dp = 46.dp,
    strokeWidth: Dp = 5.dp,
    trackColor: Color = MaterialTheme.colorScheme.outline,
    textColor: Color = color
) {
    Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = strokeWidth.toPx()
            val arcSize = Size(size.width - sw, size.height - sw)
            val topLeft = Offset(sw / 2f, sw / 2f)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * (score.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
        Text(
            text = score.toString(),
            fontSize = (diameter.value * 0.34f).sp,
            fontWeight = FontWeight.ExtraBold,
            color = textColor
        )
    }
}

/** 점수 구성 막대 (물흐름·날씨·물돌이·달) */
@Composable
fun ScoreBars(parts: List<ScorePart>, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEach { p ->
            val frac = if (p.max <= 0) 0f else (p.value.toFloat() / p.max).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = p.label,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(58.dp),
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.outline)
                ) {
                    if (frac > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(4.dp))
                                .background(color)
                        )
                    }
                }
                Text(
                    text = "${p.value}/${p.max}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(40.dp)
                )
            }
        }
    }
}

/** 2주 출조 전망 띠 */
@Composable
fun OutlookStrip(
    evals: List<DayFishingEval>,
    style: FishingStyle,
    onClick: (DayFishingEval) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        evals.forEach { ev ->
            val o = ev.outlookFor(style)
            val c = outlookColor(o)
            val wd = weekdayKo(ev.date.dayOfWeek.value)
            val wdColor = when (ev.date.dayOfWeek.value) {
                7 -> sundayColor()
                6 -> saturdayColor()
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.copy(alpha = 0.12f))
                    .border(1.dp, c.copy(alpha = if (o == DayOutlook.GOOD) 0.9f else 0.35f), RoundedCornerShape(12.dp))
                    .clickable { onClick(ev) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(wd, fontSize = 10.sp, color = wdColor, fontWeight = FontWeight.Medium)
                Text(
                    ev.date.dayOfMonth.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(c)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (o == DayOutlook.NO_GO || o == DayOutlook.UNKNOWN) o.label else ev.scoreFor(style).toString(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = c,
                    maxLines = 1
                )
            }
        }
    }
}

/** 히어로 카드 안의 반투명 정보 알약 */
@Composable
fun HeroPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** 카드 제목줄 */
@Composable
fun SectionTitle(title: String, trailing: String? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(text = trailing, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 범례 점 */
@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Spacer(Modifier.width(3.dp))
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 큼직한 2~3단 선택 토글 (선상/갯바위, 주간/야간 등) */
@Composable
fun SegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) accent else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
