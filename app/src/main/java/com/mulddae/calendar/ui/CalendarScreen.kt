package com.mulddae.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.MulddaeMode
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.widget.WidgetDataHelper
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Composable
fun CalendarScreen(
    uiState: MainUiState,
    onSelectPoint: (String) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
    onSyncNow: () -> Unit,
    onOpenDayDetail: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val seoul = ZoneId.of("Asia/Seoul")
    val today = LocalDate.now(seoul)
    val baseMonth = remember { YearMonth.now(seoul) }
    val initialPage = 120
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 241 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        val m = baseMonth.plusMonths((pagerState.currentPage - initialPage).toLong())
        onMonthChanged(m)
    }

    LaunchedEffect(uiState.currentMonth) {
        val targetPage = initialPage +
            ((uiState.currentMonth.year - baseMonth.year) * 12 +
                (uiState.currentMonth.monthValue - baseMonth.monthValue))
        if (targetPage in 0..240 && targetPage != pagerState.currentPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val mode = uiState.selectedPoint.resolveMulddaeMode(uiState.settings.globalMulddaePref)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uiState.points.forEach { pt ->
                    val selected = pt.id == uiState.selectedPoint.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPoint(pt.id) },
                        label = { Text(pt.name, maxLines = 1) }
                    )
                }
            }
            IconButton(onClick = onSyncNow, enabled = !uiState.isSyncing) {
                if (uiState.isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "새로고침")
                }
            }
        }

        TodaySummaryCard(
            uiState = uiState,
            today = today,
            mode = mode,
            onClick = { onOpenDayDetail(today) }
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "${uiState.currentMonth.year}년 ${uiState.currentMonth.monthValue}월",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${uiState.selectedPoint.name} (${uiState.selectedPoint.stationName}) · ${mode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    scope.launch {
                        if (pagerState.currentPage > 0) pagerState.animateScrollToPage(pagerState.currentPage - 1)
                    }
                }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "이전 달")
                }
                OutlinedButton(
                    onClick = {
                        onSelectDate(today)
                        scope.launch { pagerState.animateScrollToPage(initialPage) }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("오늘", fontSize = 12.sp)
                }
                IconButton(onClick = {
                    scope.launch {
                        if (pagerState.currentPage < 240) pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "다음 달")
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            val month = baseMonth.plusMonths((page - initialPage).toLong())
            MonthGrid(
                month = month,
                today = today,
                selectedDate = uiState.selectedDate,
                weekStartSunday = uiState.settings.weekStartSunday,
                mode = mode,
                eventsMap = uiState.monthEvents,
                onDateClick = { date ->
                    onSelectDate(date)
                    onOpenDayDetail(date)
                }
            )
        }

        uiState.syncMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun TodaySummaryCard(
    uiState: MainUiState,
    today: LocalDate,
    mode: MulddaeMode,
    onClick: () -> Unit
) {
    val lunar = MulddaeCalculator.toLunar(today)
    val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
    val moon = MulddaeCalculator.moonPhaseEmoji(lunar.day)
    val tideText = WidgetDataHelper.formatTideSummary(uiState.todayTide)
    val currentWeather = WidgetDataHelper.currentWeatherForNow(uiState.weather)
    val warnings = uiState.warning?.warnings ?: emptyList()
    val weatherText = WidgetDataHelper.formatWeatherSummary(currentWeather, warnings, uiState.waterTemp)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "오늘 ${mulddae.name} $moon · ${lunar.fullLabel()}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${MulddaeCalculator.isoWeek(today)}주차",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = tideText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = weatherText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (warnings.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate,
    weekStartSunday: Boolean,
    mode: MulddaeMode,
    eventsMap: Map<LocalDate, List<CalendarEventItem>>,
    onDateClick: (LocalDate) -> Unit
) {
    val firstDay = month.atDay(1)
    val startDow = if (weekStartSunday) 7 else 1
    val offset = (firstDay.dayOfWeek.value - startDow + 7) % 7
    val gridStart = firstDay.minusDays(offset.toLong())
    val totalWeeks = ((offset + month.lengthOfMonth() + 6) / 7).coerceAtMost(6)

    Card(
        modifier = Modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    text = "주",
                    modifier = Modifier.width(28.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val labels = if (weekStartSunday) {
                    listOf("일", "월", "화", "수", "목", "금", "토")
                } else {
                    listOf("월", "화", "수", "목", "금", "토", "일")
                }
                labels.forEach { lbl ->
                    val c = when (lbl) {
                        "일" -> OceanColors.SunLight
                        "토" -> OceanColors.SatLight
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = lbl,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = c
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            for (w in 0 until totalWeeks) {
                val rowStart = gridStart.plusDays((w * 7).toLong())
                val monday = (0..6).map { rowStart.plusDays(it.toLong()) }
                    .first { it.dayOfWeek == DayOfWeek.MONDAY }
                val weekNum = MulddaeCalculator.isoWeek(monday)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = weekNum.toString(),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    for (d in 0 until 7) {
                        val cellDate = rowStart.plusDays(d.toLong())
                        val inMonth = cellDate.monthValue == month.monthValue
                        val isToday = cellDate == today
                        val isSelected = cellDate == selectedDate
                        val lunar = MulddaeCalculator.toLunar(cellDate)
                        val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
                        val hol = MulddaeCalculator.holiday(cellDate)
                        val events = eventsMap[cellDate].orEmpty()

                        val dateColor = when {
                            isToday -> MaterialTheme.colorScheme.onPrimary
                            hol != null || cellDate.dayOfWeek == DayOfWeek.SUNDAY -> OceanColors.SunLight
                            cellDate.dayOfWeek == DayOfWeek.SATURDAY -> OceanColors.SatLight
                            else -> MaterialTheme.colorScheme.onSurface
                        }

                        val cellMod = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .alpha(if (inMonth) 1f else 0.35f)
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    Modifier.border(0.3.dp, MaterialTheme.colorScheme.outline)
                                }
                            )
                            .clickable { onDateClick(cellDate) }
                            .padding(3.dp)

                        Column(modifier = cellMod) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isToday) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = cellDate.dayOfMonth.toString(),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = dateColor
                                        )
                                    }
                                } else {
                                    Text(
                                        text = cellDate.dayOfMonth.toString(),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = dateColor
                                    )
                                }
                                Text(
                                    text = lunar.shortLabel(cellDate.dayOfMonth),
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (hol != null) {
                                Text(
                                    text = hol,
                                    fontSize = 8.sp,
                                    color = OceanColors.SunLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            events.take(2).forEach { ev ->
                                Text(
                                    text = ev.title,
                                    fontSize = 8.sp,
                                    lineHeight = 9.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 1.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                            RoundedCornerShape(2.dp)
                                        )
                                        .padding(horizontal = 2.dp)
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val tagBg = when (mulddae.category) {
                                    TideStrengthCategory.SARI -> MaterialTheme.colorScheme.primary
                                    TideStrengthCategory.JOGEUM -> Color.Transparent
                                    TideStrengthCategory.NORMAL -> MaterialTheme.colorScheme.primaryContainer
                                }
                                val tagFg = when (mulddae.category) {
                                    TideStrengthCategory.SARI -> MaterialTheme.colorScheme.onPrimary
                                    TideStrengthCategory.JOGEUM -> MaterialTheme.colorScheme.onSurfaceVariant
                                    TideStrengthCategory.NORMAL -> MaterialTheme.colorScheme.primary
                                }
                                Text(
                                    text = mulddae.name,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tagFg,
                                    modifier = Modifier
                                        .background(tagBg, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 3.dp, vertical = 1.dp),
                                    maxLines = 1
                                )
                                Text(
                                    text = MulddaeCalculator.moonPhaseEmoji(lunar.day),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
