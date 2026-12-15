package com.mulddae.calendar.domain

import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.data.WeatherCache
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** 하루 중 추천 시간대 (예: 06~09시) */
data class FishingWindow(
    val startHour: Int,
    val endHour: Int,
    val score: Int,
    val reasons: List<String>
) {
    fun label(): String = String.format("%02d~%02d시", startHour, endHour)
}

/**
 * 하루 안에서 가장 좋은 연속 3시간을 찾습니다 (순수 로직, 단위 테스트 대상).
 * 시간별 점수(최대 100) = 물때 40 + 빛/피딩 20 + 날씨 40
 *  - 물때: 간·만조 30~120분 전후(물이 살살 움직일 때) 40, 정조(30분 이내) 32, 그 외 20
 *  - 빛: 주간은 일출·일몰 ±60분 피딩 20, 낮 10 / 야간은 일몰 후 15
 *  - 날씨: 파고 ≤0.5m 30, ≤0.8m 20, ≤1.2m 8 + 풍속 ≤5m/s 10, ≤8m/s 5, 초과 -10, 비 -10
 */
object FishingWindowFinder {

    data class HourCond(val waveM: Double?, val windMs: Double?, val rain: Boolean)

    private const val SPAN = 3

    fun best(
        extremes: List<TideExtreme>,
        sunrise: LocalTime,
        sunset: LocalTime,
        window: TimeWindow,
        cond: (Int) -> HourCond?
    ): FishingWindow? {
        val tideMins = extremes.mapNotNull { ex ->
            FeedingTimePlanner.parseLocalTime(ex.time)?.let { it.toSecondOfDay() / 60 to ex.isHigh }
        }.sortedBy { it.first }
        val startRange = when (window) {
            TimeWindow.DAY -> 4..(20 - SPAN)
            TimeWindow.NIGHT -> 17..(24 - SPAN)
        }
        var best: FishingWindow? = null
        for (start in startRange) {
            val hours = (start until start + SPAN)
            val scores = hours.map { h -> hourScore(h, tideMins, sunrise, sunset, window, cond(h)) }
            val avg = scores.average().roundToInt()
            if (best == null || avg > best.score) {
                best = FishingWindow(start, start + SPAN, avg, reasonsFor(start, tideMins, sunrise, sunset, window, cond))
            }
        }
        return best
    }

    internal fun hourScore(
        hour: Int,
        tideMins: List<Pair<Int, Boolean>>,
        sunrise: LocalTime,
        sunset: LocalTime,
        window: TimeWindow,
        c: HourCond?
    ): Int {
        val mid = hour * 60 + 30
        val nearest = tideMins.minOfOrNull { abs(it.first - mid) }
        val tide = when {
            nearest == null -> 25
            nearest < 30 -> 32
            nearest <= 120 -> 40
            else -> 20
        }
        val sr = sunrise.toSecondOfDay() / 60
        val ss = sunset.toSecondOfDay() / 60
        val light = when (window) {
            TimeWindow.DAY -> when {
                abs(mid - sr) <= 60 || abs(mid - ss) <= 60 -> 20
                mid in sr..ss -> 10
                else -> 0
            }
            TimeWindow.NIGHT -> if (mid >= ss) 15 else 5
        }
        val weather = if (c == null) 20 else {
            val wave = when {
                c.waveM == null -> 15
                c.waveM <= 0.5 -> 30
                c.waveM <= 0.8 -> 20
                c.waveM <= 1.2 -> 8
                else -> 0
            }
            val wind = when {
                c.windMs == null -> 5
                c.windMs <= 5.0 -> 10
                c.windMs <= 8.0 -> 5
                else -> -10
            }
            wave + wind - (if (c.rain) 10 else 0)
        }
        return (tide + light + weather).coerceIn(0, 100)
    }

    private fun reasonsFor(
        start: Int,
        tideMins: List<Pair<Int, Boolean>>,
        sunrise: LocalTime,
        sunset: LocalTime,
        window: TimeWindow,
        cond: (Int) -> HourCond?
    ): List<String> {
        val reasons = mutableListOf<String>()
        val midMin = (start + 1) * 60 + 30
        tideMins.firstOrNull { it.first >= midMin }?.let { reasons += if (it.second) "들물" else "날물" }
        val sr = sunrise.toSecondOfDay() / 60
        val range = start * 60..(start + SPAN) * 60
        if (window == TimeWindow.DAY && sr in range) reasons += "일출 피딩"
        if (sunset.toSecondOfDay() / 60 in range) reasons += "일몰 피딩"
        if (tideMins.any { it.first in range }) reasons += "물돌이 포함"
        val cs = (start until start + SPAN).mapNotNull { cond(it) }
        cs.mapNotNull { it.waveM }.maxOrNull()?.let { reasons += "파고 ${String.format("%.1f", it)}m" }
        cs.mapNotNull { it.windMs }.maxOrNull()?.let { reasons += "바람 ${it.roundToInt()}m/s" }
        if (cs.any { it.rain }) reasons += "비"
        return reasons
    }

    /**
     * 날짜의 시간별 조건 조회 함수를 만듭니다.
     * 파고: Open-Meteo 해상 → 기상청 단기 / 바람·비: 기상청 단기 → Open-Meteo 시간별 순으로 사용.
     */
    fun conditionsFor(
        date: LocalDate,
        weather: WeatherCache?,
        marine: MarineCache?,
        extended: ExtendedForecastCache?
    ): (Int) -> HourCond? {
        val prefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val kma = weather?.forecasts.orEmpty().filter { it.dateTime.startsWith(prefix) }.associateBy { it.dateTime.substring(8, 10).toIntOrNull() }
        val mar = marine?.hourly.orEmpty().filter { it.dateTime.startsWith(prefix) }.associateBy { it.dateTime.substring(8, 10).toIntOrNull() }
        val ext = extended?.hourly.orEmpty().filter { it.dateTime.startsWith(prefix) }.associateBy { it.dateTime.substring(8, 10).toIntOrNull() }
        return { h ->
            val k = kma[h]
            val m = mar[h]
            val e = ext[h]
            if (k == null && m == null && e == null) null
            else HourCond(
                waveM = m?.waveHeightM ?: k?.waveHeightM,
                windMs = k?.windSpeedMs ?: e?.windMs,
                rain = ((k?.ptyCode ?: 0) in 1..4) || (k == null && e != null && ((e.precipMm ?: 0.0) >= 1.0 || (e.precipProb ?: 0) >= 60))
            )
        }
    }
}
