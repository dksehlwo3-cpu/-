package com.mulddae.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.domain.DayFishingEval
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.ForecastConfidence
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.MulddaeMode
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.widget.WidgetDataHelper
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val BoatColor = Color(0xFF1D6FA3)
private val RockColor = Color(0xFFE67E22)

@Composable
fun CalendarScreen(
    uiState: MainUiState,
    onSelectPoint: (String) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
    onSyncNow: () -> Unit,
    onSetTimeWindow: (TimeWindow) -> Unit,
    onSetFishingStyle: (FishingStyle) -> Unit,
    tideProvider: (LocalDate) -> TideDayCache?,
    onOpenDayDetail: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val seoul = ZoneId.of("Asia/Seoul")
    val today = LocalDate.now(seoul)
    val baseMonth = remember { YearMonth.now(seoul) }
    val initialPage = 120
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 241 })
    val scope = rememberCoroutineScope()
    var showAdvisorCard by remember { mutableStateOf(false) }
    var showPureMonthPlan by remember { mutableStateOf(false) }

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
    val currentStrength = uiState.selectedPoint.resolveCurrentStrength(uiState.marine)
    val isEastSea = uiState.selectedPoint.isEastSea()
    val midDays = uiState.midWeather?.days.orEmpty()

    val bestDays = remember(
        uiState.currentMonth,
        uiState.selectedPoint.id,
        uiState.timeWindow,
        uiState.fishingStyle,
        uiState.weather,
        uiState.marine,
        uiState.midWeather,
        uiState.warning
    ) {
        FishingAdvisor.bestDaysForMonth(
            month = uiState.currentMonth,
            today = today,
            mode = mode,
            style = uiState.fishingStyle,
            window = uiState.timeWindow,
            weather = uiState.weather,
            midWeatherDays = midDays,
            warning = uiState.warning,
            tideProvider = tideProvider,
            currentStrength = currentStrength,
            isEastSea = isEastSea,
            marine = uiState.marine
        )
    }

    val pureMonthDays = remember(
        uiState.currentMonth,
        uiState.selectedPoint.id,
        uiState.fishingStyle,
        uiState.marine
    ) {
        FishingAdvisor.bestPureTideDaysForMonth(
            month = uiState.currentMonth,
            today = today,
            mode = mode,
            style = uiState.fishingStyle,
            tideProvider = tideProvider,
            currentStrength = currentStrength
        )
    }

    val rankMap = remember(bestDays, pureMonthDays, showPureMonthPlan) {
        val list = if (showPureMonthPlan) pureMonthDays.take(3) else bestDays
        list.mapIndexed { idx, ev -> ev.date to (idx + 1) }.toMap()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp)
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

        Spacer(Modifier.height(6.dp))

        BestFishingAdvisorCard(
            uiState = uiState,
            bestDays = bestDays,
            pureMonthDays = pureMonthDays,
            showPureMonthPlan = showPureMonthPlan,
            onTogglePureMonth = { showPureMonthPlan = it },
            expanded = showAdvisorCard,
            onToggleExpand = { showAdvisorCard = !showAdvisorCard },
            onSetTimeWindow = onSetTimeWindow,
            onSetFishingStyle = onSetFishingStyle,
            onOpenDay = onOpenDayDetail
        )

        Spacer(Modifier.height(6.dp))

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
                .height(440.dp)
        ) { page ->
            val month = baseMonth.plusMonths((page - initialPage).toLong())
            MonthGrid(
                month = month,
                today = today,
                selectedDate = uiState.selectedDate,
                weekStartSunday = uiState.settings.weekStartSunday,
                mode = mode,
                uiState = uiState,
                rankMap = rankMap,
                tideProvider = tideProvider,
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
private fun BestFishingAdvisorCard(
    uiState: MainUiState,
    bestDays: List<DayFishingEval>,
    pureMonthDays: List<DayFishingEval>,
    showPureMonthPlan: Boolean,
    onTogglePureMonth: (Boolean) -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSetTimeWindow: (TimeWindow) -> Unit,
    onSetFishingStyle: (FishingStyle) -> Unit,
    onOpenDay: (LocalDate) -> Unit
) {
    val guide = FishingAdvisor.seasonalGuide(
        month = uiState.currentMonth.monthValue,
        point = uiState.selectedPoint,
        window = uiState.timeWindow
    )
    val wtemTip = FishingAdvisor.waterTempSpeciesTip(
        waterTempC = uiState.waterTemp?.waterTempC,
        month = uiState.currentMonth.monthValue
    )
    val styleColor = if (uiState.fishingStyle == FishingStyle.BOAT_RAFT) BoatColor else RockColor

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val top1 = (if (showPureMonthPlan) pureMonthDays else bestDays).firstOrNull()
                val top1Text = if (!expanded && top1 != null) {
                    " · 🥇${top1.date.monthValue}/${top1.date.dayOfMonth}(${top1.scoreFor(uiState.fishingStyle)}점)"
                } else ""
                Text(
                    text = "${uiState.currentMonth.monthValue}월 추천 · ${uiState.fishingStyle.label}$top1Text",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (expanded) "접기" else "펼치기",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showPureMonthPlan,
                        onClick = { onTogglePureMonth(false) },
                        label = { Text("단기·중기 종합 TOP3", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = showPureMonthPlan,
                        onClick = { onTogglePureMonth(true) },
                        label = { Text("한달 순수 물흐름", fontSize = 11.sp) }
                    )
                    TimeWindow.entries.forEach { w ->
                        FilterChip(
                            selected = uiState.timeWindow == w,
                            onClick = { onSetTimeWindow(w) },
                            label = { Text(w.label, fontSize = 11.sp) }
                        )
                    }
                    FishingStyle.entries.forEach { st ->
                        val c = if (st == FishingStyle.BOAT_RAFT) BoatColor else RockColor
                        FilterChip(
                            selected = uiState.fishingStyle == st,
                            onClick = { onSetFishingStyle(st) },
                            label = { Text(st.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.copy(alpha = 0.18f),
                                selectedLabelColor = c
                            )
                        )
                    }
                }

                Text(
                    text = "$guide\n$wtemTip",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 3.dp)
                )

                val displayList = if (showPureMonthPlan) pureMonthDays else bestDays
                if (displayList.isEmpty()) {
                    Text(
                        text = "예보된 기간 내 추천일이 없거나 기상특보·악천후가 예정되어 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayList.forEachIndexed { idx, eval ->
                            val medal = when (idx) {
                                0 -> "🥇"
                                1 -> "🥈"
                                2 -> "🥉"
                                else -> "•"
                            }
                            val isConfirmed = eval.confidence == ForecastConfidence.CONFIRMED
                            val bgAlpha = if (isConfirmed || showPureMonthPlan) 0.18f else 0.08f
                            val wd = listOf("월", "화", "수", "목", "금", "토", "일")[eval.date.dayOfWeek.value - 1]
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(styleColor.copy(alpha = bgAlpha))
                                    .border(1.dp, styleColor.copy(alpha = if (isConfirmed) 1f else 0.45f), RoundedCornerShape(10.dp))
                                    .clickable { onOpenDay(eval.date) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "$medal ${eval.date.monthValue}/${eval.date.dayOfMonth}($wd) · ${eval.scoreFor(uiState.fishingStyle)}점",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = styleColor
                                )
                                Text(
                                    text = if (showPureMonthPlan) {
                                        "물흐름 ${eval.flowPercent}%(${eval.flowLabel})"
                                    } else {
                                        "${eval.confidence.label} · ${eval.reason}"
                                    },
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                if (!showPureMonthPlan) {
                                    Text(
                                        text = eval.breakdownFor(uiState.fishingStyle),
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        Column(modifier = Modifier.padding(10.dp)) {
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
            Spacer(Modifier.height(2.dp))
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
    uiState: MainUiState,
    rankMap: Map<LocalDate, Int>,
    tideProvider: (LocalDate) -> TideDayCache?,
    eventsMap: Map<LocalDate, List<CalendarEventItem>>,
    onDateClick: (LocalDate) -> Unit
) {
    val firstDay = month.atDay(1)
    val startDow = if (weekStartSunday) 7 else 1
    val offset = (firstDay.dayOfWeek.value - startDow + 7) % 7
    val gridStart = firstDay.minusDays(offset.toLong())
    val totalWeeks = ((offset + month.lengthOfMonth() + 6) / 7).coerceAtMost(6)
    val midDays = uiState.midWeather?.days.orEmpty()
    val currentStrength = uiState.selectedPoint.resolveCurrentStrength(uiState.marine)
    val isEastSea = uiState.selectedPoint.isEastSea()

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
                        val rank = rankMap[cellDate]

                        val eval = if (inMonth && !cellDate.isBefore(today)) {
                            FishingAdvisor.evaluateDay(
                                date = cellDate,
                                today = today,
                                mode = mode,
                                window = uiState.timeWindow,
                                weather = uiState.weather,
                                midWeatherDays = midDays,
                                warning = uiState.warning,
                                tideDay = tideProvider(cellDate),
                                currentStrength = currentStrength,
                                isEastSea = isEastSea,
                                marine = uiState.marine
                            )
                        } else null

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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (eval?.isNoGo == true) {
                                        Text(
                                            text = "불가",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OceanColors.SunLight
                                        )
                                    } else if (rank != null) {
                                        val medal = when (rank) {
                                            1 -> "🥇"
                                            2 -> "🥈"
                                            else -> "🥉"
                                        }
                                        Text(text = medal, fontSize = 10.sp)
                                    } else {
                                        Text(
                                            text = lunar.shortLabel(cellDate.dayOfMonth),
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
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
