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
import androidx.compose.material.icons.filled.Add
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
import com.mulddae.calendar.domain.CatchAnalysis
import com.mulddae.calendar.domain.DayFishingEval
import com.mulddae.calendar.domain.FeedingTimePlanner
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.FishingWindow
import com.mulddae.calendar.domain.FishingWindowFinder
import com.mulddae.calendar.domain.SunMoonCalculator
import com.mulddae.calendar.domain.ForecastConfidence
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.MulddaeMode
import com.mulddae.calendar.domain.TideNow
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.domain.RainLevel
import com.mulddae.calendar.domain.SpeciesGuide
import com.mulddae.calendar.domain.TargetSpeciesGroup
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.widget.WidgetDataHelper
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

private val BoatColor = OceanColors.Boat
private val RockColor = OceanColors.Rock


@Composable
fun CalendarScreen(
    uiState: MainUiState,
    onSelectPoint: (String) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
    onSyncNow: () -> Unit,
    onSetTimeWindow: (TimeWindow) -> Unit,
    onSetFishingStyle: (FishingStyle) -> Unit,
    onSetTargetSpecies: (TargetSpeciesGroup) -> Unit = {},
    tideProvider: (LocalDate) -> TideDayCache?,
    onOpenDayDetail: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    onAddTrip: (LocalDate) -> Unit = {}
) {
    val seoul = ZoneId.of("Asia/Seoul")
    val today = LocalDate.now(seoul)
    val baseMonth = remember { YearMonth.now(seoul) }
    val initialPage = 120
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 241 })
    val scope = rememberCoroutineScope()
    var showPureMonthPlan by remember { mutableStateOf(false) }
    var showWaterTempSheet by remember { mutableStateOf(false) }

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

    val pureMonthDays = remember(
        uiState.currentMonth,
        uiState.selectedPoint.id,
        uiState.fishingStyle,
        uiState.targetSpecies,
        uiState.marine
    ) {
        FishingAdvisor.bestPureTideDaysForMonth(
            month = uiState.currentMonth,
            today = today,
            mode = mode,
            style = uiState.fishingStyle,
            tideProvider = tideProvider,
            currentStrength = currentStrength,
            species = uiState.targetSpecies
        )
    }

    // 오늘부터 14일 전망 (월 경계와 무관)
    val outlook = remember(
        uiState.selectedPoint.id,
        uiState.timeWindow,
        uiState.targetSpecies,
        uiState.weather,
        uiState.marine,
        uiState.midWeather,
        uiState.warning,
        uiState.extended,
        uiState.tideByDate
    ) {
        (0L..13L).map { i ->
            val d = today.plusDays(i)
            FishingAdvisor.evaluateDay(
                date = d,
                today = today,
                mode = mode,
                window = uiState.timeWindow,
                weather = uiState.weather,
                midWeatherDays = midDays,
                warning = uiState.warning,
                tideDay = tideProvider(d),
                currentStrength = currentStrength,
                isEastSea = isEastSea,
                marine = uiState.marine,
                extended = uiState.extended,
                species = uiState.targetSpecies
            )
        }
    }

    // 내 조과 기록 기반 가산점 (같은 포인트·방식에서 잘 잡았던 물때와 비슷하면 +2~8)
    val personal: Map<LocalDate, Pair<Int, String?>> = remember(outlook, uiState.catchLogs, uiState.fishingStyle, uiState.selectedPoint.id) {
        outlook.associate { ev ->
            val idx = MulddaeCalculator.mulddae(ev.date, mode).index
            ev.date to CatchAnalysis.personalBonus(
                uiState.catchLogs, uiState.selectedPoint.id, uiState.selectedPoint.name, uiState.fishingStyle, idx
            )
        }
    }
    // 선택한 조건(선상/갯바위 × 주간/야간)으로 14일 순위
    val ranking = remember(outlook, uiState.fishingStyle, personal) {
        outlook
            .filter { !it.isNoGo && it.confidence != ForecastConfidence.TIDE_ONLY }
            .sortedWith(
                compareByDescending<DayFishingEval> { it.scoreFor(uiState.fishingStyle) + (personal[it.date]?.first ?: 0) }
                    .thenBy { it.date }
            )
            .take(7)
    }
    val rankMap = remember(ranking) {
        ranking.take(3).mapIndexed { idx, ev -> ev.date to (idx + 1) }.toMap()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
            IconButton(onClick = { onAddTrip(uiState.selectedDate) }) {
                Icon(Icons.Default.Add, contentDescription = "일정 추가")
            }
            IconButton(onClick = onSyncNow, enabled = !uiState.isSyncing) {
                if (uiState.isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "새로고침")
                }
            }
        }

        HeroCard(
            uiState = uiState,
            today = today,
            mode = mode,
            todayEval = outlook.firstOrNull(),
            onClick = { onOpenDayDetail(today) },
            onTapWaterTemp = { showWaterTempSheet = true }
        )

        RecommendationCard(
            uiState = uiState,
            today = today,
            outlook = outlook,
            ranking = ranking,
            personal = personal,
            onSetTimeWindow = onSetTimeWindow,
            onSetFishingStyle = onSetFishingStyle,
            onSetTargetSpecies = onSetTargetSpecies,
            onOpenDay = onOpenDayDetail,
            tideProvider = tideProvider
        )

        MonthTidePlanCard(
            uiState = uiState,
            days = pureMonthDays,
            expanded = showPureMonthPlan,
            onToggle = { showPureMonthPlan = !showPureMonthPlan },
            onOpenDay = onOpenDayDetail
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "${uiState.currentMonth.year}년 ${uiState.currentMonth.monthValue}월",
                    style = MaterialTheme.typography.titleLarge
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

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(460.dp)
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
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
        }
    }

    if (showWaterTempSheet) {
        val resolvedWt = SpeciesGuide.resolveWaterTemp(today, today, uiState.waterTemp, uiState.marine)
        WaterTempSpeciesSheet(
            date = today,
            resolvedTemp = resolvedWt,
            isEastSea = isEastSea,
            style = uiState.fishingStyle,
            window = uiState.timeWindow,
            onDismiss = { showWaterTempSheet = false }
        )
    }
}

@Composable
private fun HeroCard(
    uiState: MainUiState,
    today: LocalDate,
    mode: MulddaeMode,
    todayEval: DayFishingEval?,
    onClick: () -> Unit,
    onTapWaterTemp: () -> Unit
) {
    val lunar = MulddaeCalculator.toLunar(today)
    val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
    val moon = MulddaeCalculator.moonPhaseEmoji(lunar.day)
    val tideText = WidgetDataHelper.formatTideSummary(uiState.todayTide)
    val nowKst = LocalDateTime.now(ZoneId.of("Asia/Seoul"))
    val nextTide = TideNow.next(uiState.todayTide, uiState.tideByDate[today.plusDays(1).toString()], nowKst)
    val nextTideText = nextTide?.let { n ->
        val t = FeedingTimePlanner.parseLocalTime(n.extreme.time)
        val until = t?.let { TideNow.untilLabel(it, nowKst, n.isTomorrow) }
        if (until != null) "${n.label()} · $until" else n.label()
    }
    val current = WidgetDataHelper.currentWeatherForNow(uiState.weather)
    val warnings = uiState.warning?.warnings.orEmpty()
    val prelim = uiState.warning?.preliminary.orEmpty()
    val white = Color.White

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(heroBrush())
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📍 ${uiState.selectedPoint.name}",
                        color = white,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${uiState.selectedPoint.stationName} 관측소 · ${mode.label}",
                        color = white.copy(alpha = 0.65f),
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = "${today.monthValue}/${today.dayOfMonth} (${weekdayKo(today.dayOfWeek.value)}) · ${MulddaeCalculator.isoWeek(today)}주차",
                    color = white.copy(alpha = 0.7f),
                    fontSize = 11.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = moon, fontSize = 40.sp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = mulddae.name, color = white, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${lunar.fullLabel()} · ${MulddaeCalculator.moonName(lunar.day)}",
                        color = white.copy(alpha = 0.75f),
                        fontSize = 12.sp
                    )
                }
                if (todayEval != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val sc = todayEval.scoreFor(uiState.fishingStyle)
                        ScoreRing(
                            score = if (todayEval.isNoGo) 0 else sc,
                            color = scoreColor(sc, todayEval.isNoGo),
                            diameter = 54.dp,
                            trackColor = white.copy(alpha = 0.18f),
                            textColor = white
                        )
                        Text(
                            text = if (todayEval.isNoGo) "출조불가" else "오늘 점수",
                            color = white.copy(alpha = 0.75f),
                            fontSize = 10.sp
                        )
                    }
                }
            }

            if (nextTideText != null) {
                Text(text = "⏱ $nextTideText", color = white, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Text(text = tideText, color = white.copy(alpha = 0.75f), fontSize = 12.sp)

            val resolvedWt = SpeciesGuide.resolveWaterTemp(today, today, uiState.waterTemp, uiState.marine)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 큼직한 수온 타일 (탭하면 수온별 추천 어종 시트 열림)
                val wtVal = resolvedWt?.tempC
                val wtColor = when {
                    wtVal == null -> OceanColors.Unknown
                    wtVal < 11.0 -> Color(0xFF60A5FA)
                    wtVal <= 19.0 -> OceanColors.Good
                    else -> Color(0xFFF59E0B)
                }
                val wtBadge = wtVal?.let { SpeciesGuide.tempBadgeLabel(it).first } ?: "대기"
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(wtColor.copy(alpha = 0.22f))
                        .border(1.dp, wtColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onTapWaterTemp)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (resolvedWt?.isForecast == true) "예상 수온 · 어종 ▸" else "현재 수온 · 어종 ▸",
                        color = white.copy(alpha = 0.78f),
                        fontSize = 10.sp
                    )
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = wtVal?.let { String.format("%.1f°C", it) } ?: "-°C",
                            color = white,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = wtBadge,
                            color = wtColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (current != null) {
                        current.waveHeightM?.let { HeroPill("🌊 ${String.format("%.1f", it)}m") }
                        current.windSpeedMs?.let { HeroPill("💨 ${current.windDirText()} ${it.toInt()}m/s") }
                        HeroPill(if ((current.ptyCode ?: 0) in 1..4) "🌧 ${current.skyText()}" else "☁ ${current.skyText()}")
                    } else {
                        HeroPill("날씨 대기 · ↻")
                    }
                }
            }

            if (warnings.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OceanColors.NoGo.copy(alpha = 0.9f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("⚠ 특보 발효: ${warnings.joinToString(", ")}", color = white, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (prelim.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OceanColors.Poor.copy(alpha = 0.9f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("🔔 예비특보: ${prelim.joinToString(" / ")}", color = Color(0xFF1F1300), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun RecommendationCard(
    uiState: MainUiState,
    today: LocalDate,
    outlook: List<DayFishingEval>,
    ranking: List<DayFishingEval>,
    personal: Map<LocalDate, Pair<Int, String?>>,
    onSetTimeWindow: (TimeWindow) -> Unit,
    onSetFishingStyle: (FishingStyle) -> Unit,
    onSetTargetSpecies: (TargetSpeciesGroup) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    tideProvider: (LocalDate) -> TideDayCache?
) {
    val style = uiState.fishingStyle
    val styleColor = if (style == FishingStyle.BOAT_RAFT) BoatColor else RockColor
    val guide = FishingAdvisor.seasonalGuide(today.monthValue, uiState.selectedPoint, uiState.timeWindow)
    val wtemTip = FishingAdvisor.waterTempSpeciesTip(uiState.waterTemp?.waterTempC, today.monthValue)

    // 순위에 든 날마다 '그날의 추천 시간대'
    val windows: Map<LocalDate, FishingWindow?> = remember(ranking, uiState.weather, uiState.marine, uiState.extended, uiState.timeWindow) {
        val pt = uiState.selectedPoint
        ranking.associate { ev ->
            val lunarDay = MulddaeCalculator.toLunar(ev.date).day
            val sun = SunMoonCalculator.calculate(ev.date, pt.lat, pt.lon, lunarDay)
            val cond = FishingWindowFinder.conditionsFor(ev.date, uiState.weather, uiState.marine, uiState.extended)
            ev.date to FishingWindowFinder.best(
                tideProvider(ev.date)?.extremes.orEmpty(), sun.sunrise, sun.sunset, uiState.timeWindow, cond
            )
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(title = "출조 추천", trailing = "앞으로 2주 · ${uiState.selectedPoint.name}")

            SegmentedToggle(
                options = listOf("🚤 선상·좌대", "🪨 갯바위·방파제"),
                selectedIndex = if (style == FishingStyle.BOAT_RAFT) 0 else 1,
                onSelect = { onSetFishingStyle(if (it == 0) FishingStyle.BOAT_RAFT else FishingStyle.ROCK_BREAKWATER) },
                accent = styleColor
            )
            SegmentedToggle(
                options = listOf("☀️ 주간", "🌙 야간"),
                selectedIndex = if (uiState.timeWindow == TimeWindow.DAY) 0 else 1,
                onSelect = { onSetTimeWindow(if (it == 0) TimeWindow.DAY else TimeWindow.NIGHT) }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TargetSpeciesGroup.entries.forEach { sp ->
                    FilterChip(
                        selected = uiState.targetSpecies == sp,
                        onClick = { onSetTargetSpecies(sp) },
                        label = { Text(sp.shortLabel, fontSize = 12.sp) }
                    )
                }
            }
            SpeciesGuide.targetTempWarning(uiState.targetSpecies, uiState.waterTemp?.waterTempC)?.let { warn ->
                Text(
                    text = "💡 $warn",
                    fontSize = 11.sp,
                    color = OceanColors.Poor
                )
            }

            if (ranking.isEmpty()) {
                Text(
                    text = "예보가 있는 기간 중 출조 가능한 날이 없거나, 아직 예보가 없습니다. 새로고침 후 다시 확인하세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ranking.forEachIndexed { idx, eval ->
                        val sc = eval.scoreFor(style)
                        val win = windows[eval.date]
                        val dDay = java.time.temporal.ChronoUnit.DAYS.between(today, eval.date)
                        val dLabel = when (dDay) {
                            0L -> "오늘"
                            1L -> "내일"
                            else -> "D-$dDay"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (idx < 3) styleColor.copy(alpha = 0.08f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (idx < 3) styleColor.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onOpenDay(eval.date) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (idx) {
                                    0 -> "🥇"
                                    1 -> "🥈"
                                    2 -> "🥉"
                                    else -> "${idx + 1}"
                                },
                                fontSize = if (idx < 3) 20.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(28.dp)
                            )
                            ScoreRing(score = sc, color = scoreColor(sc), diameter = 42.dp, strokeWidth = 4.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${eval.date.monthValue}/${eval.date.dayOfMonth}(${weekdayKo(eval.date.dayOfWeek.value)})",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(dLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (win != null) {
                                        Spacer(Modifier.width(6.dp))
                                        Text("⭐ ${win.label()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = styleColor)
                                    }
                                }
                                val rainIcon = when (eval.rainLevel) {
                                    RainLevel.HEAVY -> "🌧강한비 · "
                                    RainLevel.LIGHT -> "🌧비 · "
                                    RainLevel.NONE -> ""
                                }
                                Text(
                                    text = "$rainIcon${eval.confidence.label} · ${eval.reason}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                win?.takeIf { it.reasons.isNotEmpty() }?.let {
                                    Text(
                                        text = it.reasons.joinToString(" · "),
                                        fontSize = 10.sp,
                                        color = styleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                personal[eval.date]?.takeIf { it.first > 0 }?.let { (b, why) ->
                                    Text(
                                        text = "📒 +$b ${why ?: "내 조과 기록"}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OceanColors.Good,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text("2주 전망", style = MaterialTheme.typography.labelMedium)
            OutlookStrip(evals = outlook, style = style, onClick = { ev -> onOpenDay(ev.date) })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot(OceanColors.Good, "좋음")
                LegendDot(OceanColors.Fair, "보통")
                LegendDot(OceanColors.Poor, "애매")
                LegendDot(OceanColors.NoGo, "불가")
                LegendDot(OceanColors.Unknown, "정보부족")
            }
            Text(
                text = "$guide\n$wtemTip",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 날씨와 무관하게 이번 달 물때(물흐름)만으로 본 계획용 목록 */
@Composable
private fun MonthTidePlanCard(
    uiState: MainUiState,
    days: List<DayFishingEval>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenDay: (LocalDate) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${uiState.currentMonth.monthValue}월 물때 계획 (날씨 제외)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "접기" else "펼치기",
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                if (days.isEmpty()) {
                    Text("남은 날이 없습니다.", style = MaterialTheme.typography.bodySmall)
                }
                days.forEach { ev ->
                    val sc = ev.scoreFor(uiState.fishingStyle)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDay(ev.date) }
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${ev.date.monthValue}/${ev.date.dayOfMonth}(${weekdayKo(ev.date.dayOfWeek.value)})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(78.dp)
                        )
                        Text(
                            text = "물흐름 ${ev.flowPercent}% (${ev.flowLabel})",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${sc}점", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = scoreColor(sc))
                    }
                }
            }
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
    val sunC = sundayColor()
    val satC = saturdayColor()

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
                        "일" -> sunC
                        "토" -> satC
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
                                marine = uiState.marine,
                                extended = uiState.extended,
                                species = uiState.targetSpecies
                            )
                        } else null

                        val dateColor = when {
                            isToday -> MaterialTheme.colorScheme.onPrimary
                            hol != null || cellDate.dayOfWeek == DayOfWeek.SUNDAY -> sunC
                            cellDate.dayOfWeek == DayOfWeek.SATURDAY -> satC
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
                                            color = sunC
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
                                    color = sunC,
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
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // 예보가 있는 날은 출조 등급 색 점 (초록 좋음 · 파랑 보통 · 주황 애매 · 빨강 불가)
                                    if (eval != null && eval.rainLevel != RainLevel.NONE) {
                                        Text("🌧", fontSize = 8.sp)
                                        Spacer(Modifier.width(1.dp))
                                    }
                                    if (eval != null && eval.confidence != ForecastConfidence.TIDE_ONLY) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(outlookColor(eval.outlookFor(uiState.fishingStyle)))
                                        )
                                        Spacer(Modifier.width(2.dp))
                                    }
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
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaterTempSpeciesSheet(
    date: LocalDate,
    resolvedTemp: com.mulddae.calendar.domain.ResolvedWaterTemp?,
    isEastSea: Boolean,
    style: FishingStyle,
    window: TimeWindow,
    onDismiss: () -> Unit
) {
    val recs = SpeciesGuide.recommendForTemp(
        tempC = resolvedTemp?.tempC,
        month = date.monthValue,
        isEastSea = isEastSea,
        style = style,
        window = window
    )
    val badge = resolvedTemp?.tempC?.let { SpeciesGuide.tempBadgeLabel(it) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (resolvedTemp != null) {
                            "${if (resolvedTemp.isForecast) "예상" else "현재"} 수온 ${String.format("%.1f", resolvedTemp.tempC)}°C 추천 어종"
                        } else {
                            "${date.monthValue}월 계절 추천 어종"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = badge?.let { "${it.first} · ${it.second}" } ?: "수온 관측 대기 · 계절 기준 안내",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            recs.forEach { rec ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (rec.isCaution) {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rec.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (rec.isCaution) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "★".repeat(rec.stars) + "☆".repeat(5 - rec.stars) + " · 적정 ${rec.optimalTemp}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (rec.isCaution) OceanColors.Poor else OceanColors.Good
                            )
                        }
                        Text(
                            text = rec.tip,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
