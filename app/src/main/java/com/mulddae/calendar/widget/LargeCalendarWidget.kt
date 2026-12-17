package com.mulddae.calendar.widget

import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.mulddae.calendar.MainActivity
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.data.CalendarRepository
import com.mulddae.calendar.data.PublicDataClient
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.domain.CatchAnalysis
import com.mulddae.calendar.domain.DayFishingEval
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.ForecastConfidence
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.RainLevel
import com.mulddae.calendar.domain.TargetSpeciesGroup
import com.mulddae.calendar.domain.TideCurve
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.ui.parseFishingStyle
import com.mulddae.calendar.ui.parseTimeWindow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class LargeCalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LargeCalendarWidget()
}

class LargeCalendarWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val storage = AppStorage(context)
        val calendarRepo = CalendarRepository(context)
        val settings = storage.getSettings()
        val point = storage.getSelectedPoint()
        val mode = point.resolveMulddaeMode(settings.globalMulddaePref)

        val seoul = ZoneId.of("Asia/Seoul")
        val today = LocalDate.now(seoul)
        val displayMonth = parseYearMonth(settings.widgetDisplayMonth)
        val tideToday = storage.getTideDay(point.stationCode, today)
        val waterTemp = storage.getWaterTemp(point.stationCode)
        val weatherCache = storage.getWeather(point.nx, point.ny)
        val station = KhoaStations.findByCode(point.stationCode) ?: KhoaStations.ALL.first()
        val midWeatherCache = storage.getMidWeather(PublicDataClient.midSeaRegId(station))
        val warningCache = storage.getWarning()
        val eventsMap = calendarRepo.getEventsForMonth(displayMonth, settings.selectedCalendarIds)
        val hasKeys = storage.getKhoaApiKey().isNotBlank() || storage.getKmaWeatherApiKey().isNotBlank()
        // 앱 화면과 같은 기준으로 추천일을 계산하도록 조류 성향·동해 보정·Open-Meteo 파고를 함께 사용
        val marineCache = storage.getMarine(point.id)
        val currentStrength = point.resolveCurrentStrength(marineCache)
        val isEastSea = point.isEastSea()
        val isCurrentMonth = displayMonth == YearMonth.from(today)
        val tideByDate = HashMap<LocalDate, TideDayCache?>()
        val tideOf: (LocalDate) -> TideDayCache? = { d ->
            tideByDate.getOrPut(d) { storage.getTideDay(point.stationCode, d) }
        }

        // 오늘 조위 곡선 (어제 마지막·내일 첫 물때 포함해 자정 전후가 끊기지 않게)
        val nowKst = java.time.LocalDateTime.now(seoul)
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val tidePts = TideCurve.points(tideOf(today.minusDays(1)), tideToday, tideOf(today.plusDays(1)))
        val tideGraph = runCatching {
            TideGraphRenderer.render(tidePts, nowKst.hour * 60 + nowKst.minute, isDark)
        }.getOrNull()
        val risingNow = TideCurve.isRising(tidePts, nowKst.hour * 60 + nowKst.minute)
        val extendedCache = storage.getExtended(point.id)

        val midDays = midWeatherCache?.days.orEmpty()
        // 앱과 같은 조건(선상/갯바위 × 주간/야간)·같은 방식(앞으로 14일 순위)으로 🥇🥈🥉
        val style = parseFishingStyle(settings.fishingStyle)
        val catchLogs = storage.getCatchLogs()
        val window = parseTimeWindow(settings.timeWindow)
        val species = TargetSpeciesGroup.of(settings.targetSpecies)
        val bestRankMap = (0L..13L).map { today.plusDays(it) }.map { d ->
            FishingAdvisor.evaluateDay(
                date = d,
                today = today,
                mode = mode,
                window = window,
                weather = weatherCache,
                midWeatherDays = midDays,
                warning = warningCache,
                tideDay = tideOf(d),
                currentStrength = currentStrength,
                isEastSea = isEastSea,
                marine = marineCache,
                extended = extendedCache,
                species = species
            )
        }
            .filter { !it.isNoGo && it.confidence != ForecastConfidence.TIDE_ONLY }
            .sortedWith(
                compareByDescending<DayFishingEval> {
                    // 앱과 동일하게 내 조과 기록 가산점 반영
                    it.scoreFor(style) + CatchAnalysis.personalBonus(
                        catchLogs, point.id, point.name, style, MulddaeCalculator.mulddae(it.date, mode).index
                    ).first
                }.thenBy { it.date }
            )
            .take(3)
            .mapIndexed { idx, ev -> ev.date to (idx + 1) }
            .toMap()

        provideContent {
            val size = LocalSize.current
            val isHuge = size.height >= 340.dp || size.width >= 320.dp
            val isLarge = size.height >= 260.dp
            val showMoon = size.height >= 210.dp
            val showEventTitles = isLarge

            val headerSp = if (isHuge) 17.sp else if (isLarge) 15.sp else 14.sp
            val pointSp = if (isHuge) 13.sp else 12.sp
            val wdSp = if (isHuge) 12.sp else 10.sp
            val daySp = if (isHuge) 15.sp else if (isLarge) 13.sp else 11.sp
            val mulddaeSp = if (isHuge) 12.sp else if (isLarge) 10.sp else 9.sp
            val moonSp = if (isHuge) 11.sp else 9.sp
            val eventSp = if (isHuge) 10.sp else 9.sp
            val footerSp = if (isHuge) 13.sp else if (isLarge) 12.sp else 11.sp

            // OLED 배터리 절전 다크 톤
            val bg = ColorProvider(day = Color(0xFFF8FAFC), night = Color(0xFF0A0F14))
            val ink = ColorProvider(day = Color(0xFF15232D), night = Color(0xFFDCE4EC))
            val sub = ColorProvider(day = Color(0xFF6B7B86), night = Color(0xFF7B8B96))
            val sea = ColorProvider(day = Color(0xFF1D6FA3), night = Color(0xFF5FB0E3))
            val seaLight = ColorProvider(day = Color(0xFFE3F0F8), night = Color(0xFF10202C))
            val eventBg = ColorProvider(day = Color(0xFFE8F2FA), night = Color(0xFF132736))
            val sun = ColorProvider(day = Color(0xFFD64545), night = Color(0xFFFF7B7B))
            val sat = ColorProvider(day = Color(0xFF2F6BD6), night = Color(0xFF7FA8FF))
            val todayBg = ColorProvider(day = Color(0xFF0F2A3D), night = Color(0xFF5FB0E3))
            val todayFg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF0A0F14))
            val rainBg = ColorProvider(day = Color(0xFFE1F0FC), night = Color(0xFF10283B))
            val rainFg = ColorProvider(day = Color(0xFF1A73E8), night = Color(0xFF6BB8FF))
            val cardBg = ColorProvider(day = Color(0xFFF0F5FA), night = Color(0xFF111B24))
            val divider = ColorProvider(day = Color(0xFFE3E9EE), night = Color(0xFF1D2B36))

            val firstDay = displayMonth.atDay(1)
            val startDow = if (settings.weekStartSunday) 7 else 1
            val firstOffset = (firstDay.dayOfWeek.value - startDow + 7) % 7
            val gridStart = firstDay.minusDays(firstOffset.toLong())
            val totalWeeks = ((firstOffset + displayMonth.lengthOfMonth() + 6) / 7).coerceAtMost(6)
            val currentWeek = MulddaeCalculator.isoWeek(today)

            val todayMulddae = MulddaeCalculator.mulddae(today, mode)
            val todayLunar = MulddaeCalculator.toLunar(today)
            val todayMoon = MulddaeCalculator.moonPhaseEmoji(todayLunar.day)
            val currentWeather = WidgetDataHelper.currentWeatherForNow(weatherCache)
            val warnings = warningCache?.warnings ?: emptyList()

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bg)
                    .cornerRadius(16.dp)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 다른 달을 보고 있으면 제목을 눌러 이번 달로 복귀, 이번 달이면 앱 열기
                    Text(
                        text = if (isCurrentMonth) {
                            "${displayMonth.monthValue}월 · ${currentWeek}주차"
                        } else {
                            "${displayMonth.monthValue}월 · 오늘로"
                        },
                        style = TextStyle(color = if (isCurrentMonth) ink else sea, fontSize = headerSp, fontWeight = FontWeight.Bold),
                        modifier = if (isCurrentMonth) {
                            GlanceModifier.clickable(
                                actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
                            )
                        } else {
                            GlanceModifier.clickable(actionRunCallback<CurrentMonthAction>())
                        }
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = "‹",
                        style = TextStyle(color = sub, fontSize = headerSp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            .clickable(actionRunCallback<PrevMonthAction>())
                    )
                    Text(
                        text = "›",
                        style = TextStyle(color = sub, fontSize = headerSp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            .clickable(actionRunCallback<NextMonthAction>())
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .background(seaLight)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .clickable(actionRunCallback<CyclePointAction>())
                    ) {
                        Text(
                            text = "📍${point.name} ▸",
                            style = TextStyle(color = sea, fontSize = pointSp, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(2.dp))
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    // 출조 일정 바로 추가 알약 버튼
                    Box(
                        modifier = GlanceModifier
                            .background(seaLight)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .clickable(
                                actionStartActivity(
                                    Intent(LocalContext.current, MainActivity::class.java).apply {
                                        action = "com.mulddae.calendar.WIDGET_QUICK_ADD"
                                        putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_QUICK_ADD)
                                        putExtra("extra_date", today.toString())
                                    }
                                )
                            )
                    ) {
                        Text(
                            text = "+일정",
                            style = TextStyle(color = sea, fontSize = eventSp, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "↻",
                        style = TextStyle(color = sub, fontSize = headerSp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            .clickable(actionRunCallback<RefreshWidgetAction>())
                    )
                }

                Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 2.dp)) {
                    Text(
                        text = "주",
                        style = TextStyle(color = sub, fontSize = wdSp, textAlign = TextAlign.Center),
                        modifier = GlanceModifier.width(24.dp)
                    )
                    val wdLabels = if (settings.weekStartSunday) {
                        listOf("일", "월", "화", "수", "목", "금", "토")
                    } else {
                        listOf("월", "화", "수", "목", "금", "토", "일")
                    }
                    for (label in wdLabels) {
                        val c = when (label) {
                            "일" -> sun
                            "토" -> sat
                            else -> sub
                        }
                        Text(
                            text = label,
                            style = TextStyle(color = c, fontSize = wdSp, textAlign = TextAlign.Center),
                            modifier = GlanceModifier.defaultWeight()
                        )
                    }
                }

                for (w in 0 until totalWeeks) {
                    val rowStart = gridStart.plusDays((w * 7).toLong())
                    val monday = (0..6).map { rowStart.plusDays(it.toLong()) }
                        .first { it.dayOfWeek == DayOfWeek.MONDAY }
                    val weekNum = MulddaeCalculator.isoWeek(monday)

                    Row(
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = weekNum.toString(),
                            style = TextStyle(color = sub, fontSize = wdSp, textAlign = TextAlign.Center),
                            modifier = GlanceModifier.width(24.dp)
                        )
                        for (d in 0 until 7) {
                            val cellDate = rowStart.plusDays(d.toLong())
                            val inMonth = cellDate.monthValue == displayMonth.monthValue
                            val isToday = cellDate == today
                            val lunar = MulddaeCalculator.toLunar(cellDate)
                            val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
                            val hol = MulddaeCalculator.holiday(cellDate)
                            val dayEvents = eventsMap[cellDate].orEmpty()
                            val rank = bestRankMap[cellDate]

                            val eval = if (inMonth && !cellDate.isBefore(today)) {
                                FishingAdvisor.evaluateDay(
                                    date = cellDate,
                                    today = today,
                                    mode = mode,
                                    window = window,
                                    weather = weatherCache,
                                    midWeatherDays = midDays,
                                    warning = warningCache,
                                    tideDay = tideOf(cellDate),
                                    currentStrength = currentStrength,
                                    isEastSea = isEastSea,
                                    marine = marineCache,
                                    extended = extendedCache,
                                    species = species
                                )
                            } else null

                            val dayColor = when {
                                isToday -> todayFg
                                !inMonth -> sub
                                hol != null || cellDate.dayOfWeek == DayOfWeek.SUNDAY -> sun
                                cellDate.dayOfWeek == DayOfWeek.SATURDAY -> sat
                                else -> ink
                            }
                            val tideColor = when (mulddae.category) {
                                TideStrengthCategory.SARI -> sea
                                TideStrengthCategory.JOGEUM -> sub
                                TideStrengthCategory.NORMAL -> ink
                            }
                            val tideWeight = if (mulddae.category == TideStrengthCategory.SARI) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            }

                            val isRainy = eval?.rainLevel == RainLevel.LIGHT || eval?.rainLevel == RainLevel.HEAVY
                            val openDayIntent = Intent(LocalContext.current, MainActivity::class.java).apply {
                                action = "com.mulddae.calendar.WIDGET_DAY_$cellDate"
                                putExtra("extra_date", cellDate.toString())
                                if (settings.widgetTapQuickAdd) {
                                    putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_QUICK_ADD)
                                }
                            }

                            val cellMod = GlanceModifier
                                .defaultWeight()
                                .let { m -> if (isRainy && !isToday) m.background(rainBg).cornerRadius(6.dp) else m }
                                .padding(horizontal = 1.dp, vertical = 1.dp)
                                .clickable(actionStartActivity(openDayIntent))

                            Column(
                                modifier = cellMod,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isToday) {
                                        Box(
                                            modifier = GlanceModifier
                                                .background(todayBg)
                                                .cornerRadius(8.dp)
                                                .padding(horizontal = 5.dp)
                                        ) {
                                            Text(
                                                text = cellDate.dayOfMonth.toString(),
                                                style = TextStyle(
                                                    color = dayColor,
                                                    fontSize = daySp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = cellDate.dayOfMonth.toString(),
                                            style = TextStyle(
                                                color = dayColor,
                                                fontSize = daySp,
                                                fontWeight = if (inMonth) FontWeight.Bold else FontWeight.Normal
                                            )
                                        )
                                    }
                                    if (eval?.isNoGo == true) {
                                        Text(
                                            text = if (isRainy) "!🌧" else "!",
                                            style = TextStyle(color = sun, fontSize = moonSp, fontWeight = FontWeight.Bold),
                                            maxLines = 1
                                        )
                                    } else {
                                        if (rank != null) {
                                            val medal = when (rank) {
                                                1 -> "🥇"
                                                2 -> "🥈"
                                                else -> "🥉"
                                            }
                                            Text(
                                                text = medal,
                                                style = TextStyle(fontSize = moonSp),
                                                maxLines = 1
                                            )
                                        }
                                        if (isRainy) {
                                            Text(
                                                text = "🌧",
                                                style = TextStyle(color = rainFg, fontSize = moonSp, fontWeight = FontWeight.Bold),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                val mulddaeMoon = if (showMoon) {
                                    "${mulddae.name}${MulddaeCalculator.moonPhaseEmoji(lunar.day)}"
                                } else {
                                    mulddae.name
                                }
                                Text(
                                    text = mulddaeMoon,
                                    style = TextStyle(
                                        color = tideColor,
                                        fontSize = mulddaeSp,
                                        fontWeight = tideWeight
                                    ),
                                    maxLines = 1
                                )

                                if (showEventTitles && dayEvents.isNotEmpty()) {
                                    val maxEv = if (isHuge) 2 else 1
                                    dayEvents.take(maxEv).forEach { ev ->
                                        Box(
                                            modifier = GlanceModifier
                                                .fillMaxWidth()
                                                .background(eventBg)
                                                .cornerRadius(4.dp)
                                                .padding(horizontal = 2.dp)
                                        ) {
                                            Text(
                                                text = ev.title,
                                                style = TextStyle(color = sea, fontSize = eventSp, fontWeight = FontWeight.Medium),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = GlanceModifier.height(4.dp))
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(cardBg)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    if (tideGraph != null && size.height >= 280.dp) {
                        Image(
                            provider = ImageProvider(tideGraph),
                            contentDescription = "오늘 조위 곡선",
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier.fillMaxWidth().height(if (isHuge) 56.dp else 44.dp)
                        )
                        Spacer(modifier = GlanceModifier.height(4.dp))
                    }

                    val tideStr = WidgetDataHelper.formatTideSummary(tideToday)
                    val flowNow = when (risingNow) {
                        true -> "들물↑ "
                        false -> "날물↓ "
                        null -> ""
                    }
                    Text(
                        text = "오늘 ${todayMulddae.name} $todayMoon · $flowNow$tideStr",
                        style = TextStyle(color = ink, fontSize = footerSp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )

                    val weatherStr = WidgetDataHelper.formatWeatherSummary(currentWeather, warnings, waterTemp)
                    val isNowRain = (currentWeather?.ptyCode ?: 0) in 1..4
                    val weatherColor = when {
                        warnings.isNotEmpty() -> sun
                        isNowRain -> rainFg
                        else -> sea
                    }
                    Text(
                        text = weatherStr,
                        style = TextStyle(color = weatherColor, fontSize = footerSp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )

                    val updatedEpoch = weatherCache?.fetchedAtEpochMs ?: tideToday?.fetchedAtEpochMs
                    val updatedStr = WidgetDataHelper.formatUpdatedLabel(
                        epochMs = updatedEpoch,
                        error = weatherCache?.lastError,
                        hasKeys = hasKeys
                    )
                    val filterTag = buildString {
                        append(style.label)
                        append("·")
                        append(if (window == TimeWindow.DAY) "주간" else "야간")
                        if (species != TargetSpeciesGroup.ALL) {
                            append("·")
                            append(species.shortLabel)
                        }
                    }
                    Text(
                        text = "$filterTag | $updatedStr",
                        style = TextStyle(color = sub, fontSize = eventSp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
