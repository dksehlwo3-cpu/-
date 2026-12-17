package com.mulddae.calendar.domain

import com.mulddae.calendar.data.CurrentStrength
import com.mulddae.calendar.data.ExtHourly
import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.MarineHourly
import com.mulddae.calendar.data.MidSeaDay
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.data.WarningCache
import com.mulddae.calendar.data.WeatherCache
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

/** 점수 구성 요소 (UI 막대 표시용) */
data class ScorePart(val label: String, val value: Int, val max: Int)

enum class DayOutlook(val label: String) {
    GOOD("좋음"),
    FAIR("보통"),
    POOR("애매"),
    NO_GO("불가"),
    UNKNOWN("정보부족")
}

data class DayFishingEval(
    val date: LocalDate,
    val boatScore: Int,
    val rockScore: Int,
    val flowPercent: Int,
    val flowLabel: String,
    val confidence: ForecastConfidence,
    val isNoGo: Boolean,
    val reason: String,
    val boatBreakdown: String,
    val rockBreakdown: String,
    val boatParts: List<ScorePart> = emptyList(),
    val rockParts: List<ScorePart> = emptyList(),
    val lowConfidence: Boolean = false,
    val hasActiveWarningRef: Boolean = false,
    val maxWaveM: Double? = null,
    val maxWindMs: Double? = null,
    val rainLevel: RainLevel = RainLevel.NONE,
    val isSwellRisk: Boolean = false
) {
    fun partsFor(style: FishingStyle): List<ScorePart> = when (style) {
        FishingStyle.BOAT_RAFT -> boatParts
        FishingStyle.ROCK_BREAKWATER -> rockParts
    }

    /** 2주 요약용 등급 */
    fun outlookFor(style: FishingStyle): DayOutlook {
        if (isNoGo) return DayOutlook.NO_GO
        if (confidence == ForecastConfidence.TIDE_ONLY) return DayOutlook.UNKNOWN
        val sc = scoreFor(style)
        return when {
            sc >= 70 -> DayOutlook.GOOD
            sc >= 55 -> DayOutlook.FAIR
            else -> DayOutlook.POOR
        }
    }

    fun scoreFor(style: FishingStyle): Int = when (style) {
        FishingStyle.BOAT_RAFT -> boatScore
        FishingStyle.ROCK_BREAKWATER -> rockScore
    }

    fun breakdownFor(style: FishingStyle): String = when (style) {
        FishingStyle.BOAT_RAFT -> boatBreakdown
        FishingStyle.ROCK_BREAKWATER -> rockBreakdown
    }
}

object FishingAdvisor {

    fun waterFlowPercent(mulddae: MulddaeInfo, tideDay: TideDayCache?): Pair<Int, String> {
        val basePct = (mulddae.strength * 100f).roundToInt().coerceIn(10, 100)
        val extremes = tideDay?.extremes.orEmpty()
        val pct = if (extremes.size >= 2) {
            // 실제 조차(만조-간조)를 70% 반영해 6물이 8물보다 빠른 역전 현상까지 반영
            val rangeCm = (extremes.maxOf { it.levelCm } - extremes.minOf { it.levelCm }).coerceIn(20, 750)
            val rangeNorm = ((rangeCm / 400.0) * 100.0).roundToInt().coerceIn(15, 100)
            ((basePct * 0.30) + (rangeNorm * 0.70)).roundToInt().coerceIn(10, 100)
        } else {
            basePct
        }
        val label = when {
            pct < 25 -> "매우약함"
            pct < 45 -> "약함"
            pct < 68 -> "보통"
            pct < 85 -> "강함"
            else -> "매우강함"
        }
        return pct to label
    }

    fun waterTempSpeciesTip(waterTempC: Double?, month: Int): String {
        if (waterTempC == null) return "수온 정보 없음 (해양조사원 관측 대기)"
        val tStr = String.format("%.1f°C", waterTempC)
        val tip = when {
            waterTempC < 9.0 -> "저수온기 — 대구·도루묵·우럭(깊은 수심) 유리, 감성돔 입질 둔화"
            waterTempC < 12.5 -> "볼락·열기·대구 활성 적정 수온 (감성돔은 예민한 채비 추천)"
            waterTempC <= 17.5 -> "감성돔·볼락·열기·농어 최적 활성 수온대"
            waterTempC <= 22.0 -> "참돔·부시리·무늬오징어·감성돔 모두 활발"
            else -> if (month in 7..9) "고수온기 — 한치·갈치·야간 낚시 유리" else "고수온 — 조류 소통 좋은 곶부리 추천"
        }
        return "현재 수온 $tStr · $tip"
    }

    fun seasonalGuide(
        month: Int,
        point: FishingPoint,
        window: TimeWindow
    ): String {
        val isEast = point.name.contains("영일만") || point.lon >= 129.2
        return when (month) {
            12, 1, 2 -> when {
                isEast && window == TimeWindow.DAY -> "겨울 동해 주간: 감성돔·대구·방어·학공치"
                isEast && window == TimeWindow.NIGHT -> "겨울 동해 야간: 볼락·열기·도루묵·호래기"
                window == TimeWindow.DAY -> "겨울 남해 주간: 감성돔·열기·대구·우럭"
                else -> "겨울 남해 야간: 볼락·호래기·갈치·농어"
            }
            3, 4, 5 -> if (window == TimeWindow.DAY) "봄 주간: 도다리·감성돔·참돔" else "봄 야간: 볼락·갑오징어·호래기"
            6, 7, 8 -> if (window == TimeWindow.DAY) "여름 주간: 참돔·부시리·벤자리·문어" else "여름 야간: 한치·갈치·무늬오징어"
            else -> if (window == TimeWindow.DAY) "가을 주간: 주꾸미·갑오징어·참돔·감성돔" else "가을 야간: 갈치·무늬오징어·볼락"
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
        tideDay: TideDayCache?,
        currentStrength: CurrentStrength = CurrentStrength.NORMAL,
        isEastSea: Boolean = false,
        marine: MarineCache? = null,
        extended: ExtendedForecastCache? = null,
        species: TargetSpeciesGroup = TargetSpeciesGroup.ALL
    ): DayFishingEval {
        val lunar = MulddaeCalculator.toLunar(date)
        val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
        val (flowPct, flowLbl) = waterFlowPercent(mulddae, tideDay)

        val activeWarnings = warning?.warnings.orEmpty()
        val hasAnyWarning = activeWarnings.isNotEmpty()
        val isOuterPoint = currentStrength == CurrentStrength.STRONG
        val blockingWarnings = activeWarnings.filter { w ->
            val isFarOuter = w.contains("바깥먼바다") || (w.contains("먼바다") && !isOuterPoint)
            !isFarOuter
        }
        val hasBlockingToday = blockingWarnings.isNotEmpty() && date == today
        if (hasBlockingToday) {
            val wTitle = blockingWarnings.first()
            return DayFishingEval(
                date = date,
                boatScore = 0,
                rockScore = 0,
                flowPercent = flowPct,
                flowLabel = flowLbl,
                confidence = ForecastConfidence.CONFIRMED,
                isNoGo = true,
                reason = "출조불가 ($wTitle)",
                boatBreakdown = "기상특보 발효로 출조 제외",
                rockBreakdown = "기상특보 발효로 출조 제외",
                hasActiveWarningRef = true
            )
        }

        // 1. 물때 · 물흐름 점수 (최대 35점) - 포인트 조류 성향 × 어종 선호 반영
        val boatTide = tideScoreFor(flowPct, currentStrength, FishingStyle.BOAT_RAFT, species)
        val rockTide = tideScoreFor(flowPct, currentStrength, FishingStyle.ROCK_BREAKWATER, species)

        // 2. 날씨 점수 (최대 45점) - 선상 vs 갯바위 vs 어종별 파고/너울/바람/비 차별화
        val dateBasic = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val nextBasic = date.plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)
        val hourlyMatches = selectWindowForecasts(weather?.forecasts.orEmpty(), dateBasic, nextBasic, window)
        val marineMatches = selectWindowMarine(marine?.hourly.orEmpty(), dateBasic, nextBasic, window)
        val extMatches = selectWindowExt(extended?.hourly.orEmpty(), dateBasic, nextBasic, window)
        val dateIso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val midMatches = midWeatherDays.filter { it.date == dateIso }

        var confidence = ForecastConfidence.TIDE_ONLY
        var boatWeather = 24
        var rockWeather = 24
        var lowConfidence = false
        var maxWaveOut: Double? = null
        var maxWindOut: Double? = null
        var rainLevel = RainLevel.NONE
        var isSwellRisk = false
        val reasons = mutableListOf("${mulddae.name}(물흐름 $flowPct%)")
        val eastPenalty = if (isEastSea) 0.15 else 0.0

        if (hourlyMatches.isNotEmpty() && !date.isBefore(today)) {
            confidence = ForecastConfidence.CONFIRMED
            val marineWave = marineMatches.mapNotNull { it.waveHeightM }.maxOrNull()
            val kmaWave = hourlyMatches.mapNotNull { it.waveHeightM }.maxOrNull()
            val maxWave = marineWave ?: kmaWave
            val maxPeriod = marineMatches.mapNotNull { it.wavePeriodSec }.maxOrNull() ?: 0.0
            val maxWind = hourlyMatches.mapNotNull { it.windSpeedMs }.maxOrNull() ?: 4.0
            val hasRain = hourlyMatches.any { (it.ptyCode ?: 0) in 1..4 }
            val hasHeavyShower = hourlyMatches.any { it.ptyCode == 4 }
            val maxPrecip = extMatches.mapNotNull { it.precipMm }.maxOrNull() ?: 0.0
            val maxProb = extMatches.mapNotNull { it.precipProb }.maxOrNull() ?: 0
            rainLevel = when {
                hasHeavyShower || maxPrecip >= 3.0 || (hasRain && maxProb >= 80) -> RainLevel.HEAVY
                hasRain || maxPrecip >= 0.3 || maxProb >= 50 -> RainLevel.LIGHT
                else -> RainLevel.NONE
            }
            maxWaveOut = maxWave
            maxWindOut = maxWind

            isSwellRisk = maxPeriod >= 8.0 && (maxWave ?: 0.0) >= 0.70
            val swellExtra = if (isSwellRisk) 0.20 else 0.0
            val effBoatWave = (maxWave ?: 0.5) + eastPenalty
            val effRockWave = (maxWave ?: 0.5) + eastPenalty + swellExtra

            if (effBoatWave >= 1.45 || effRockWave >= 1.50 || maxWind >= 10.5) {
                val wDisp = maxWave?.let { String.format("%.1f", it) } ?: "-"
                return DayFishingEval(
                    date = date,
                    boatScore = 0,
                    rockScore = 0,
                    flowPercent = flowPct,
                    flowLabel = flowLbl,
                    confidence = confidence,
                    isNoGo = true,
                    reason = "출조불가 (파고 ${wDisp}m·풍속 ${maxWind.roundToInt()}m/s)",
                    boatBreakdown = "기상 악화로 출조 제외",
                    rockBreakdown = "기상 악화로 출조 제외",
                    hasActiveWarningRef = hasAnyWarning,
                    maxWaveM = maxWave,
                    maxWindMs = maxWind,
                    rainLevel = rainLevel,
                    isSwellRisk = isSwellRisk
                )
            }
            boatWeather = calcWeatherScore(
                wave = maxWave,
                effWave = effBoatWave,
                wind = maxWind,
                rainLevel = rainLevel,
                isSwellRisk = false,
                style = FishingStyle.BOAT_RAFT,
                window = window,
                species = species
            )
            rockWeather = calcWeatherScore(
                wave = maxWave,
                effWave = effRockWave,
                wind = maxWind,
                rainLevel = rainLevel,
                isSwellRisk = isSwellRisk,
                style = FishingStyle.ROCK_BREAKWATER,
                window = window,
                species = species
            )

            maxWave?.let { reasons += "파고 ${String.format("%.1f", it)}m" }
            reasons += "풍속 ${maxWind.roundToInt()}m/s"
            if (isSwellRisk) reasons += "너울주의"
            if (rainLevel != RainLevel.NONE) reasons += rainLevel.label
        } else if ((midMatches.isNotEmpty() || marineMatches.isNotEmpty() || extMatches.isNotEmpty()) && !date.isBefore(today)) {
            confidence = ForecastConfidence.TENTATIVE
            val marineWave = marineMatches.mapNotNull { it.waveHeightM }.maxOrNull()
            val midWave = midMatches.mapNotNull { it.waveMaxM }.maxOrNull()
            val maxWave = marineWave ?: midWave ?: 0.8
            val maxPeriod = marineMatches.mapNotNull { it.wavePeriodSec }.maxOrNull() ?: 0.0
            isSwellRisk = maxPeriod >= 8.0 && maxWave >= 0.70
            val swellExtra = if (isSwellRisk) 0.20 else 0.0
            val effBoatWave = maxWave + eastPenalty
            val effRockWave = maxWave + eastPenalty + swellExtra

            val extWind = extMatches.mapNotNull { it.windMs }.maxOrNull()
            val maxPrecip = extMatches.mapNotNull { it.precipMm }.maxOrNull() ?: 0.0
            val maxProb = extMatches.mapNotNull { it.precipProb }.maxOrNull() ?: 0
            val midRain = midMatches.any { it.skyText.contains("비") || it.skyText.contains("눈") }
            rainLevel = when {
                maxPrecip >= 3.0 || maxProb >= 80 -> RainLevel.HEAVY
                maxPrecip >= 0.3 || maxProb >= 50 || midRain -> RainLevel.LIGHT
                else -> RainLevel.NONE
            }
            maxWaveOut = maxWave
            maxWindOut = extWind

            val avgSpread = extMatches.mapNotNull { it.windSpreadMs }.takeIf { it.isNotEmpty() }?.average()
            lowConfidence = avgSpread != null && avgSpread >= 4.0
            if (effBoatWave >= 1.65 || effRockWave >= 1.65 || (extWind != null && extWind >= 11.0)) {
                val windTxt = extWind?.let { "·풍속 ${it.roundToInt()}m/s" } ?: ""
                return DayFishingEval(
                    date = date,
                    boatScore = 0,
                    rockScore = 0,
                    flowPercent = flowPct,
                    flowLabel = flowLbl,
                    confidence = confidence,
                    isNoGo = true,
                    reason = "출조불가 (예상 파고 ${String.format("%.1f", maxWave)}m$windTxt)",
                    boatBreakdown = "예상 기상 악화",
                    rockBreakdown = "예상 기상 악화",
                    lowConfidence = lowConfidence,
                    hasActiveWarningRef = hasAnyWarning,
                    maxWaveM = maxWave,
                    maxWindMs = extWind,
                    rainLevel = rainLevel,
                    isSwellRisk = isSwellRisk
                )
            }
            boatWeather = calcWeatherScore(
                wave = maxWave,
                effWave = effBoatWave,
                wind = extWind ?: 4.5,
                rainLevel = rainLevel,
                isSwellRisk = false,
                style = FishingStyle.BOAT_RAFT,
                window = window,
                species = species
            )
            rockWeather = calcWeatherScore(
                wave = maxWave,
                effWave = effRockWave,
                wind = extWind ?: 4.5,
                rainLevel = rainLevel,
                isSwellRisk = isSwellRisk,
                style = FishingStyle.ROCK_BREAKWATER,
                window = window,
                species = species
            )

            reasons += "예상파고 ${String.format("%.1f", maxWave)}m"
            extWind?.let { reasons += "예상풍속 ${it.roundToInt()}m/s" }
            if (isSwellRisk) reasons += "너울주의"
            if (rainLevel != RainLevel.NONE) reasons += rainLevel.label
            if (lowConfidence) reasons += "예보 불확실"
        }

        // 3. 물돌이 타이밍 (10점) - 감성돔/참돔은 물돌이 비중 소폭 가산
        val hasTurn = hasTideTurnInWindow(tideDay?.extremes.orEmpty(), window)
        val turnScore = when {
            hasTurn && species == TargetSpeciesGroup.BREAM -> 10
            hasTurn -> 9
            species == TargetSpeciesGroup.BREAM -> 3
            else -> 4
        }

        // 4. 달 밝기 (10점) - 갈치·한치·야간낚시 차별화
        val isDarkMoon = lunar.day in 1..4 || lunar.day in 26..30
        val isBrightMoon = lunar.day in 12..18
        val moonScore = when {
            species == TargetSpeciesGroup.HAIRTAIL_SQUID && window == TimeWindow.NIGHT -> when {
                isDarkMoon -> 10
                isBrightMoon -> 1
                else -> 6
            }
            window == TimeWindow.NIGHT -> when {
                isDarkMoon -> 10
                isBrightMoon -> 3
                else -> 7
            }
            else -> 7
        }

        val boatTotal = (boatTide + boatWeather + turnScore + moonScore).coerceIn(0, 100)
        val rockTotal = (rockTide + rockWeather + turnScore + moonScore).coerceIn(0, 100)

        val boatBreak = "물흐름 $boatTide + 날씨 $boatWeather + 물돌이 $turnScore + 달 $moonScore"
        val rockBreak = "물흐름 $rockTide + 날씨 $rockWeather + 물돌이 $turnScore + 달 $moonScore"

        val boatWeatherPart = ScorePart(
            if (confidence == ForecastConfidence.TIDE_ONLY) "날씨(미정)" else "날씨",
            boatWeather.coerceIn(0, 45),
            45
        )
        val rockWeatherPart = ScorePart(
            if (confidence == ForecastConfidence.TIDE_ONLY) "날씨(미정)" else "날씨",
            rockWeather.coerceIn(0, 45),
            45
        )
        val tailParts = listOf(ScorePart("물돌이", turnScore, 10), ScorePart("달", moonScore, 10))

        return DayFishingEval(
            date = date,
            boatScore = boatTotal,
            rockScore = rockTotal,
            flowPercent = flowPct,
            flowLabel = flowLbl,
            confidence = confidence,
            isNoGo = false,
            reason = reasons.joinToString(" · "),
            boatBreakdown = boatBreak,
            rockBreakdown = rockBreak,
            boatParts = listOf(ScorePart("물흐름", boatTide, 35), boatWeatherPart) + tailParts,
            rockParts = listOf(ScorePart("물흐름", rockTide, 35), rockWeatherPart) + tailParts,
            lowConfidence = lowConfidence,
            hasActiveWarningRef = hasAnyWarning,
            maxWaveM = maxWaveOut,
            maxWindMs = maxWindOut,
            rainLevel = rainLevel,
            isSwellRisk = isSwellRisk
        )
    }

    /** 포인트 조류 세기 × 어종별 조류 선호도 (최대 35점) */
    private fun tideScoreFor(
        flowPct: Int,
        strength: CurrentStrength,
        style: FishingStyle,
        species: TargetSpeciesGroup
    ): Int {
        return when (species) {
            // 문어·무늬·쭈꾸미: 포인트 상관없이 약한 물이 최우선, 사리는 대폭 감점
            TargetSpeciesGroup.OCTOPUS_EGI -> when {
                flowPct <= 42 -> 35
                flowPct <= 56 -> 22
                flowPct <= 70 -> 10
                else -> 2
            }
            // 방어·부시리: 내만은 사리 최적, 보통은 중물~사리, 외해(홍도 등)는 중물 최적·극사리는 채비 흘러가 감점
            TargetSpeciesGroup.YELLOWTAIL -> when (strength) {
                CurrentStrength.WEAK -> when {
                    flowPct in 55..92 -> 35
                    flowPct in 40..54 || flowPct > 92 -> 24
                    else -> 10
                }
                CurrentStrength.NORMAL -> when {
                    flowPct in 45..78 -> 35
                    flowPct in 32..44 || flowPct in 79..90 -> 24
                    else -> 12
                }
                CurrentStrength.STRONG -> when {
                    flowPct in 36..64 -> 35
                    flowPct in 24..35 || flowPct in 65..78 -> 23
                    else -> 11
                }
            }
            // 갈치·한치·오징어: 약~중물 선호
            TargetSpeciesGroup.HAIRTAIL_SQUID -> when {
                flowPct <= 55 -> 35
                flowPct <= 72 -> 21
                else -> 8
            }
            // 볼락·열기·우럭: 약~보통 물흐름 선호
            TargetSpeciesGroup.ROCKFISH -> when (strength) {
                CurrentStrength.WEAK -> if (flowPct in 40..78) 35 else 22
                CurrentStrength.NORMAL -> if (flowPct <= 60) 35 else if (flowPct <= 76) 20 else 9
                CurrentStrength.STRONG -> if (flowPct <= 45) 35 else if (flowPct <= 62) 20 else 6
            }
            // 전갱이: 보통 흐름
            TargetSpeciesGroup.HORSE_MACKEREL -> when {
                flowPct in 35..70 -> 35
                flowPct in 22..82 -> 23
                else -> 12
            }
            // 감성돔·참돔 및 전체(기본): 선상/갯바위 × 포인트 조류
            TargetSpeciesGroup.BREAM, TargetSpeciesGroup.ALL -> if (style == FishingStyle.BOAT_RAFT) {
                when (strength) {
                    CurrentStrength.WEAK -> when {
                        flowPct in 55..90 -> 35
                        flowPct in 35..54 || flowPct > 90 -> 22
                        else -> 10
                    }
                    CurrentStrength.NORMAL -> when {
                        flowPct <= 52 -> 35
                        flowPct <= 68 -> 22
                        flowPct <= 82 -> 12
                        else -> 5
                    }
                    CurrentStrength.STRONG -> when {
                        flowPct <= 42 -> 35
                        flowPct <= 58 -> 20
                        flowPct <= 74 -> 9
                        else -> 3
                    }
                }
            } else {
                when (strength) {
                    CurrentStrength.WEAK -> when {
                        flowPct in 58..92 -> 35
                        flowPct in 38..57 || flowPct > 92 -> 23
                        else -> 10
                    }
                    CurrentStrength.NORMAL -> when {
                        flowPct in 38..74 -> 35
                        flowPct in 22..84 -> 22
                        else -> 10
                    }
                    CurrentStrength.STRONG -> when {
                        flowPct <= 48 -> 35
                        flowPct <= 65 -> 22
                        flowPct <= 80 -> 10
                        else -> 4
                    }
                }
            }
        }
    }

    /** 선상 vs 갯바위 × 어종별 날씨 점수 (최대 45점) */
    private fun calcWeatherScore(
        wave: Double?,
        effWave: Double,
        wind: Double,
        rainLevel: RainLevel,
        isSwellRisk: Boolean,
        style: FishingStyle,
        window: TimeWindow,
        species: TargetSpeciesGroup
    ): Int {
        // 1. 파고 점수 (최대 28점)
        val waveScore = if (wave == null) {
            16
        } else if (style == FishingStyle.BOAT_RAFT) {
            // 선상은 0.9m 이상부터 멀미·채비 컨트롤 감점 확대 (두족류는 더 민감)
            if (species == TargetSpeciesGroup.OCTOPUS_EGI) {
                when {
                    effWave <= 0.40 -> 28
                    effWave <= 0.65 -> 18
                    effWave <= 0.90 -> 6
                    else -> 0
                }
            } else {
                when {
                    effWave <= 0.50 -> 28
                    effWave <= 0.75 -> 19
                    effWave <= 1.00 -> 10
                    effWave <= 1.25 -> 3
                    else -> 0
                }
            }
        } else {
            // 갯바위: 너울이 없으면 0.6~1.0m 적당한 포말은 감성돔·방어·전갱이 등에서 입질에 유리!
            val likesFoam = species in setOf(
                TargetSpeciesGroup.BREAM,
                TargetSpeciesGroup.YELLOWTAIL,
                TargetSpeciesGroup.HORSE_MACKEREL,
                TargetSpeciesGroup.ALL
            )
            when {
                isSwellRisk -> if (effWave <= 0.85) 10 else 0
                species == TargetSpeciesGroup.OCTOPUS_EGI -> when {
                    effWave <= 0.45 -> 28
                    effWave <= 0.70 -> 17
                    else -> 5
                }
                likesFoam && effWave in 0.50..1.00 -> 26
                effWave <= 0.50 -> 28
                effWave <= 0.75 -> 21
                effWave <= 1.05 -> 14
                effWave <= 1.25 -> 4
                else -> 0
            }
        }

        // 2. 풍속 점수 (최대 14점) - 야간은 체감 바람 감점 소폭 확대
        val windPenalty = if (window == TimeWindow.NIGHT && wind > 6.5) 2 else 0
        val windScore = (when {
            wind <= 4.5 -> 14
            wind <= 6.5 -> 10
            wind <= 8.5 -> if (style == FishingStyle.BOAT_RAFT) 4 else 6
            else -> 1
        } - windPenalty).coerceAtLeast(0)

        // 3. 강수(비) 점수 - 약한 비 1mm는 우비 입고 가능(-3), 두족류/강한 비는 감점 확대
        val rainScore = when (rainLevel) {
            RainLevel.NONE -> 3
            RainLevel.LIGHT -> if (species == TargetSpeciesGroup.OCTOPUS_EGI) -7 else -3
            RainLevel.HEAVY -> -12
        }

        return (waveScore + windScore + rainScore).coerceIn(0, 45)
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
        tideProvider: (LocalDate) -> TideDayCache?,
        currentStrength: CurrentStrength = CurrentStrength.NORMAL,
        isEastSea: Boolean = false,
        marine: MarineCache? = null,
        extended: ExtendedForecastCache? = null,
        species: TargetSpeciesGroup = TargetSpeciesGroup.ALL
    ): List<DayFishingEval> {
        val startDay = if (month == YearMonth.from(today)) today.dayOfMonth else 1
        return (startDay..month.lengthOfMonth()).map { day ->
            val d = month.atDay(day)
            evaluateDay(
                date = d,
                today = today,
                mode = mode,
                window = window,
                weather = weather,
                midWeatherDays = midWeatherDays,
                warning = warning,
                tideDay = tideProvider(d),
                currentStrength = currentStrength,
                isEastSea = isEastSea,
                marine = marine,
                extended = extended,
                species = species
            )
        }
            .filter { !it.isNoGo && it.confidence != ForecastConfidence.TIDE_ONLY && it.scoreFor(style) >= 60 }
            .sortedWith(
                compareByDescending<DayFishingEval> { it.scoreFor(style) }
                    .thenByDescending { it.confidence == ForecastConfidence.CONFIRMED }
            )
            .take(3)
    }

    /**
     * 한 달 계획용: 날씨 제외 순수 물때·물흐름 추천 (월 전체)
     */
    fun bestPureTideDaysForMonth(
        month: YearMonth,
        today: LocalDate,
        mode: MulddaeMode,
        style: FishingStyle,
        tideProvider: (LocalDate) -> TideDayCache?,
        currentStrength: CurrentStrength = CurrentStrength.NORMAL,
        species: TargetSpeciesGroup = TargetSpeciesGroup.ALL
    ): List<DayFishingEval> {
        val startDay = if (month == YearMonth.from(today)) today.dayOfMonth else 1
        return (startDay..month.lengthOfMonth()).map { day ->
            val d = month.atDay(day)
            evaluateDay(
                date = d,
                today = today,
                mode = mode,
                window = TimeWindow.DAY,
                weather = null,
                midWeatherDays = emptyList(),
                warning = null,
                tideDay = tideProvider(d),
                currentStrength = currentStrength,
                species = species
            )
        }
            .sortedByDescending { it.scoreFor(style) }
            .take(5)
    }

    fun buildTideTurnSummary(
        extremes: List<TideExtreme>,
        dayForecasts: List<HourlyWeather>,
        warnings: List<String>
    ): String {
        if (warnings.isNotEmpty()) {
            return "⚠️ 기상특보: ${warnings.first()} (출조 자제)"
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

    private fun selectWindowMarine(
        hourly: List<MarineHourly>,
        dateBasic: String,
        nextBasic: String,
        window: TimeWindow
    ): List<MarineHourly> {
        if (hourly.isEmpty()) return emptyList()
        return hourly.filter { m ->
            if (m.dateTime.length < 10) return@filter false
            val d = m.dateTime.substring(0, 8)
            val h = m.dateTime.substring(8, 10).toIntOrNull() ?: return@filter false
            when (window) {
                TimeWindow.DAY -> d == dateBasic && h in 6..17
                TimeWindow.NIGHT -> (d == dateBasic && h >= 18) || (d == nextBasic && h <= 5)
            }
        }
    }

    private fun selectWindowExt(
        hourly: List<ExtHourly>,
        dateBasic: String,
        nextBasic: String,
        window: TimeWindow
    ): List<ExtHourly> {
        if (hourly.isEmpty()) return emptyList()
        return hourly.filter { m ->
            if (m.dateTime.length < 10) return@filter false
            val d = m.dateTime.substring(0, 8)
            val h = m.dateTime.substring(8, 10).toIntOrNull() ?: return@filter false
            when (window) {
                TimeWindow.DAY -> d == dateBasic && h in 6..17
                TimeWindow.NIGHT -> (d == dateBasic && h >= 18) || (d == nextBasic && h <= 5)
            }
        }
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
