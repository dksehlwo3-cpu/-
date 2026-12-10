package com.mulddae.calendar.domain

import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.MidSeaDay
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.data.WarningCache
import com.mulddae.calendar.data.WeatherCache
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class FishingStyle(val label: String) {
    BOAT_RAFT("선상·좌대"),
    ROCK_BREAKWATER("갯바위·방파제")
}

enum class TimeWindow(val label: String) {
    DAY("주간 ☀️"),
    NIGHT("야간 🌙")
}

enum class ForecastConfidence(val label: String) {
    CONFIRMED("확정·단기"),
    TENTATIVE("예비·중기"),
    TIDE_ONLY("물때참고")
}

data class DayFishingEval(
    val date: LocalDate,
    val boatScore: Int,
    val rockScore: Int,
    val confidence: ForecastConfidence,
    val hasWarning: Boolean,
    val reason: String
) {
    fun scoreFor(style: FishingStyle): Int = when (style) {
        FishingStyle.BOAT_RAFT -> boatScore
        FishingStyle.ROCK_BREAKWATER -> rockScore
    }
}

object FishingAdvisor {

    fun seasonalGuide(
        month: Int,
        point: FishingPoint,
        window: TimeWindow
    ): String {
        val isEast = point.name.contains("영일만") || point.lon >= 129.2
        return when (month) {
            12, 1, 2 -> when {
                isEast && window == TimeWindow.DAY -> "겨울 동해 주간: 감성돔·대구·방어·학공치 (물돌이 전후 공략)"
                isEast && window == TimeWindow.NIGHT -> "겨울 동해 야간: 볼락·열기·도루묵·호래기 (잔잔한 밤 추천)"
                window == TimeWindow.DAY -> "겨울 남해 주간: 감성돔·열기·대구·우럭 (조류 완만한 시간 집중)"
                else -> "겨울 남해 야간: 볼락·호래기·갈치·농어 (야간 파고·바람 필수 확인)"
            }
            3, 4, 5 -> if (window == TimeWindow.DAY) {
                "봄 주간: 도다리·봄 감성돔·참돔·우럭 (수온 상승기)"
            } else {
                "봄 야간: 볼락·갑오징어·호래기·농어"
            }
            6, 7, 8 -> if (window == TimeWindow.DAY) {
                "여름 주간: 참돔·부시리·벤자리·돌돔·문어"
            } else {
                "여름 야간: 한치·갈치·무늬오징어·고등어"
            }
            else -> if (window == TimeWindow.DAY) {
                "가을 주간: 주꾸미·갑오징어·참돔·감성돔·부시리"
            } else {
                "가을 야간: 갈치·무늬오징어·볼락·삼치"
            }
        }
    }

    fun evaluateDay(
        date: LocalDate,
        today: LocalDate,
        mode: MulddaeMode,
        window: TimeWindow,
        weather: WeatherCache?,
        midWeatherDays: List<MidSeaDay>,
        warning: WarningCache?,
        tideDay: TideDayCache?
    ): DayFishingEval {
        val lunar = MulddaeCalculator.toLunar(date)
        val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
        val isWeekendOrHol = date.dayOfWeek == DayOfWeek.SATURDAY ||
            date.dayOfWeek == DayOfWeek.SUNDAY ||
            MulddaeCalculator.holiday(date) != null

        val hasActiveWarning = warning?.warnings?.isNotEmpty() == true &&
            (date == today || date == today.plusDays(1))
        if (hasActiveWarning) {
            return DayFishingEval(
                date = date,
                boatScore = 0,
                rockScore = 0,
                confidence = ForecastConfidence.CONFIRMED,
                hasWarning = true,
                reason = "기상특보 발효(${warning?.warnings?.firstOrNull().orEmpty()})"
            )
        }

        // 1. 물때 기본 점수
        val boatTideScore = when {
            mulddae.strength <= 0.35f -> 38 // 조금·무시·1~3물·12~13물
            mulddae.strength <= 0.58f -> 24
            mulddae.strength <= 0.78f -> 12
            else -> 4
        }
        val rockTideScore = when {
            mulddae.strength in 0.35f..0.78f -> 38 // 3~7물 적당한 조류
            mulddae.strength in 0.22f..0.88f -> 24
            else -> 12
        }

        // 2. 시간대별 단기예보 또는 중기예보 매칭
        val dateBasic = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val nextBasic = date.plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)
        val hourlyMatches = selectWindowForecasts(weather?.forecasts.orEmpty(), dateBasic, nextBasic, window)
        val dateIso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val midMatches = midWeatherDays.filter { it.date == dateIso }

        var confidence = ForecastConfidence.TIDE_ONLY
        var weatherScore = 24 // 중립 기본값 (11일 이후)
        val reasons = mutableListOf(mulddae.name)

        if (hourlyMatches.isNotEmpty() && !date.isBefore(today)) {
            confidence = ForecastConfidence.CONFIRMED
            val maxWave = hourlyMatches.mapNotNull { it.waveHeightM }.maxOrNull() ?: 0.5
            val maxWind = hourlyMatches.mapNotNull { it.windSpeedMs }.maxOrNull() ?: 4.0
            val hasRain = hourlyMatches.any { (it.ptyCode ?: 0) in 1..4 }

            if (maxWave >= 2.0 || maxWind >= 11.0) {
                return DayFishingEval(
                    date = date,
                    boatScore = 10,
                    rockScore = 10,
                    confidence = confidence,
                    hasWarning = false,
                    reason = "파고 ${String.format("%.1f", maxWave)}m·풍속 ${maxWind.roundToInt()}m/s 주의"
                )
            }
            weatherScore = when {
                maxWave <= 0.7 -> 36
                maxWave <= 1.1 -> 24
                maxWave <= 1.5 -> 12
                else -> 2
            } + when {
                maxWind <= 5.0 -> 18
                maxWind <= 7.5 -> 10
                else -> 2
            } + (if (hasRain) -12 else 4)

            reasons += "파고 ${String.format("%.1f", maxWave)}m"
            reasons += "풍속 ${maxWind.roundToInt()}m/s"
        } else if (midMatches.isNotEmpty() && !date.isBefore(today)) {
            confidence = ForecastConfidence.TENTATIVE
            val maxWave = midMatches.mapNotNull { it.waveMaxM }.maxOrNull() ?: 1.0
            val hasRain = midMatches.any { it.skyText.contains("비") || it.skyText.contains("눈") }
            if (maxWave >= 2.5) {
                return DayFishingEval(
                    date = date,
                    boatScore = 12,
                    rockScore = 12,
                    confidence = confidence,
                    hasWarning = false,
                    reason = "중기 파고 ${String.format("%.1f", maxWave)}m 높음"
                )
            }
            weatherScore = when {
                maxWave <= 1.0 -> 36
                maxWave <= 1.5 -> 24
                maxWave <= 2.0 -> 10
                else -> 2
            } + (if (hasRain) -10 else 6)
            reasons += "예상파고 ${String.format("%.1f", maxWave)}m"
        }

        // 3. 주간/야간 물돌이 보너스 + 주말 보너스
        val tideTurnBonus = if (hasTideTurnInWindow(tideDay?.extremes.orEmpty(), window)) 6 else 0
        val weekendBonus = if (isWeekendOrHol) 6 else 0

        val boatTotal = (boatTideScore + weatherScore + tideTurnBonus + weekendBonus).coerceIn(0, 100)
        val rockTotal = (rockTideScore + weatherScore + tideTurnBonus + weekendBonus).coerceIn(0, 100)

        return DayFishingEval(
            date = date,
            boatScore = boatTotal,
            rockScore = rockTotal,
            confidence = confidence,
            hasWarning = false,
            reason = reasons.joinToString(" · ")
        )
    }

    fun bestDaysForMonth(
        month: YearMonth,
        today: LocalDate,
        mode: MulddaeMode,
        style: FishingStyle,
        window: TimeWindow,
        weather: WeatherCache?,
        midWeatherDays: List<MidSeaDay>,
        warning: WarningCache?,
        tideProvider: (LocalDate) -> TideDayCache?
    ): List<DayFishingEval> {
        val startDay = if (month == YearMonth.from(today)) today.dayOfMonth else 1
        val evals = (startDay..month.lengthOfMonth()).map { day ->
            val d = month.atDay(day)
            evaluateDay(
                date = d,
                today = today,
                mode = mode,
                window = window,
                weather = weather,
                midWeatherDays = midWeatherDays,
                warning = warning,
                tideDay = tideProvider(d)
            )
        }
        return evals
            .filter { !it.hasWarning && it.scoreFor(style) >= 62 }
            .sortedWith(
                compareByDescending<DayFishingEval> { it.confidence == ForecastConfidence.CONFIRMED }
                    .thenByDescending { it.confidence == ForecastConfidence.TENTATIVE }
                    .thenByDescending { it.scoreFor(style) }
            )
            .take(3)
    }

    fun buildTideTurnSummary(
        extremes: List<TideExtreme>,
        dayForecasts: List<HourlyWeather>,
        warnings: List<String>
    ): String {
        if (warnings.isNotEmpty()) {
            return "⚠️ 기상특보: ${warnings.first()}"
        }
        val high = extremes.firstOrNull { it.isHigh }
        val target = high ?: extremes.firstOrNull()
        val tidePart = if (target != null) {
            val kind = if (target.isHigh) "만조" else "간조"
            val mins = toMinutes(target.time)
            val turnWindow = if (mins != null) {
                "${formatMinutes(mins - 30)}~${formatMinutes(mins + 30)}"
            } else target.time
            "$kind ${target.time} (물돌이 $turnWindow)"
        } else {
            "간·만조 정보 대기"
        }
        val maxWave = dayForecasts.mapNotNull { it.waveHeightM }.maxOrNull()
        val maxWind = dayForecasts.mapNotNull { it.windSpeedMs }.maxOrNull()
        val weatherPart = if (maxWave != null || maxWind != null) {
            val wStr = maxWave?.let { "파고 ${String.format("%.1f", it)}m" } ?: ""
            val vStr = maxWind?.let { "풍속 ${it.roundToInt()}m/s" } ?: ""
            listOf(wStr, vStr).filter { it.isNotBlank() }.joinToString(" · ")
        } else ""

        return if (weatherPart.isNotBlank()) "$tidePart · $weatherPart" else tidePart
    }

    private fun selectWindowForecasts(
        forecasts: List<HourlyWeather>,
        dateBasic: String,
        nextBasic: String,
        window: TimeWindow
    ): List<HourlyWeather> {
        if (forecasts.isEmpty()) return emptyList()
        return forecasts.filter { w ->
            if (w.dateTime.length < 10) return@filter false
            val d = w.dateTime.substring(0, 8)
            val h = w.dateTime.substring(8, 10).toIntOrNull() ?: return@filter false
            when (window) {
                TimeWindow.DAY -> d == dateBasic && h in 6..17
                TimeWindow.NIGHT -> (d == dateBasic && h >= 18) || (d == nextBasic && h <= 5)
            }
        }
    }

    private fun hasTideTurnInWindow(extremes: List<TideExtreme>, window: TimeWindow): Boolean {
        return extremes.any { ex ->
            val h = ex.time.substringBefore(":").toIntOrNull() ?: return@any false
            when (window) {
                TimeWindow.DAY -> h in 6..17
                TimeWindow.NIGHT -> h >= 18 || h <= 5
            }
        }
    }

    private fun toMinutes(hhmm: String): Int? {
        val parts = hhmm.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun formatMinutes(total: Int): String {
        val norm = ((total % 1440) + 1440) % 1440
        return String.format("%02d:%02d", norm / 60, norm % 60)
    }
}
