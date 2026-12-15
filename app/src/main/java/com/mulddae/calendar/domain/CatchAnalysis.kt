package com.mulddae.calendar.domain

import com.mulddae.calendar.data.CatchLog
import com.mulddae.calendar.data.ConditionSnapshot
import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.WeatherCache
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** 물때 국면 (들물·날물을 초반/중반/끝으로 나눔) */
enum class TidePhase(val label: String) {
    FLOOD_EARLY("들물 초반"),
    FLOOD_MID("들물 중반"),
    FLOOD_LATE("들물 끝"),
    HIGH_SLACK("만조 정조"),
    EBB_EARLY("날물 초반"),
    EBB_MID("날물 중반"),
    EBB_LATE("날물 끝"),
    LOW_SLACK("간조 정조"),
    UNKNOWN("모름");

    companion object {
        fun of(name: String): TidePhase = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

object TidePhases {

    /** minute: 오늘 0시 기준 분. 간·만조 ±30분은 정조로 봅니다. */
    fun phaseAt(pts: List<TideCurve.Pt>, minute: Int): TidePhase {
        val prev = pts.lastOrNull { it.minute <= minute }
        val next = pts.firstOrNull { it.minute > minute }
        val nearest = listOfNotNull(prev, next).minByOrNull { abs(it.minute - minute) } ?: return TidePhase.UNKNOWN
        if (abs(nearest.minute - minute) <= 30) {
            return if (nearest.isHigh) TidePhase.HIGH_SLACK else TidePhase.LOW_SLACK
        }
        if (prev == null || next == null) return TidePhase.UNKNOWN
        val f = (minute - prev.minute).toDouble() / (next.minute - prev.minute).coerceAtLeast(1)
        val rising = next.isHigh
        return when {
            f < 1.0 / 3 -> if (rising) TidePhase.FLOOD_EARLY else TidePhase.EBB_EARLY
            f < 2.0 / 3 -> if (rising) TidePhase.FLOOD_MID else TidePhase.EBB_MID
            else -> if (rising) TidePhase.FLOOD_LATE else TidePhase.EBB_LATE
        }
    }

    /** 가장 가까운 간·만조와의 차이 (분, 음수면 간·만조 전) + 라벨 */
    fun nearestExtreme(pts: List<TideCurve.Pt>, minute: Int): Pair<Int, String>? {
        val n = pts.minByOrNull { abs(it.minute - minute) } ?: return null
        val norm = ((n.minute % 1440) + 1440) % 1440
        val label = String.format("%s %02d:%02d", if (n.isHigh) "만조" else "간조", norm / 60, norm % 60)
        return (minute - n.minute) to label
    }
}

/** 저장 순간의 조건 스냅샷 만들기 */
object SnapshotBuilder {

    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    fun build(
        epochMs: Long,
        mode: MulddaeMode,
        tideYesterday: TideDayCache?,
        tideToday: TideDayCache?,
        tideTomorrow: TideDayCache?,
        weather: WeatherCache?,
        marine: MarineCache?,
        extended: ExtendedForecastCache?,
        waterTempC: Double?
    ): ConditionSnapshot {
        val dt = Instant.ofEpochMilli(epochMs).atZone(seoul).toLocalDateTime()
        val lunar = MulddaeCalculator.toLunar(dt.toLocalDate())
        val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
        return tideAndWeather(dt, tideYesterday, tideToday, tideTomorrow, weather, marine, extended).copy(
            mulddaeName = mulddae.name,
            mulddaeIndex = mulddae.index,
            lunarDay = lunar.day,
            moonEmoji = MulddaeCalculator.moonPhaseEmoji(lunar.day),
            waterTempC = waterTempC
        )
    }

    /** 음력 없이 계산 가능한 부분 (단위 테스트 대상) */
    fun tideAndWeather(
        dt: LocalDateTime,
        tideYesterday: TideDayCache?,
        tideToday: TideDayCache?,
        tideTomorrow: TideDayCache?,
        weather: WeatherCache?,
        marine: MarineCache?,
        extended: ExtendedForecastCache?
    ): ConditionSnapshot {
        val minute = dt.hour * 60 + dt.minute
        val pts = TideCurve.points(tideYesterday, tideToday, tideTomorrow)
        val phase = TidePhases.phaseAt(pts, minute)
        val near = TidePhases.nearestExtreme(pts, minute)
        val key = dt.format(DateTimeFormatter.ofPattern("yyyyMMddHH")) + "00"
        val kma: HourlyWeather? = weather?.forecasts?.firstOrNull { it.dateTime == key }
        val mar = marine?.hourly?.firstOrNull { it.dateTime == key }
        val ext = extended?.hourly?.firstOrNull { it.dateTime == key }
        val windDeg = kma?.windDirDeg ?: ext?.windDirDeg
        return ConditionSnapshot(
            tidePhase = phase.name,
            minutesFromExtreme = near?.first,
            nearestExtreme = near?.second,
            waveM = mar?.waveHeightM ?: kma?.waveHeightM,
            windMs = kma?.windSpeedMs ?: ext?.windMs,
            windDir = windDeg?.let { dirText(it) },
            pressureHpa = ext?.pressureHpa,
            sky = kma?.skyText() ?: ext?.weatherCode?.let { WeatherCodes.label(it) }
        )
    }

    fun dirText(deg: Int): String {
        val dirs = listOf("북", "북동", "동", "남동", "남", "남서", "서", "북서")
        return dirs[(((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)]
    }
}

/** 내 조과 기록에서 패턴 찾기 */
object CatchAnalysis {

    data class SpeciesPattern(
        val species: String,
        val trips: Int,
        val total: Int,
        val bestSizeCm: Double?,
        val topPhases: List<Pair<String, Int>>,
        val mulddaeRange: String?,
        val tempRange: String?,
        val bestHours: String?,
        val topPlaces: List<Pair<String, Int>>
    )

    fun patterns(logs: List<CatchLog>): List<SpeciesPattern> {
        val bySpecies = logs.flatMap { log -> log.items.filter { it.count > 0 }.map { it.species to log } }
            .groupBy({ it.first }, { it.second })
        return bySpecies.map { (species, speciesLogs) ->
            val uniqueLogs = speciesLogs.distinctBy { it.id }
            val total = uniqueLogs.sumOf { l -> l.items.filter { it.species == species }.sumOf { it.count } }
            val best = uniqueLogs.flatMap { l -> l.items.filter { it.species == species }.mapNotNull { it.maxSizeCm } }.maxOrNull()
            val phases = uniqueLogs.map { TidePhase.of(it.snapshot.tidePhase) }
                .filter { it != TidePhase.UNKNOWN }
                .groupingBy { it.label }.eachCount()
                .entries.sortedByDescending { it.value }.take(2).map { it.key to it.value }
            val idx = uniqueLogs.map { it.snapshot }.filter { it.mulddaeIndex >= 0 }
            val mulddaeRange = if (idx.isEmpty()) null else {
                val names = idx.groupingBy { it.mulddaeName }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
                names.joinToString("·")
            }
            val temps = uniqueLogs.mapNotNull { it.snapshot.waterTempC }
            val tempRange = if (temps.isEmpty()) null else String.format("%.0f~%.0f°C", temps.min(), temps.max())
            val hours = uniqueLogs.map { Instant.ofEpochMilli(it.epochMs).atZone(ZoneId.of("Asia/Seoul")).hour }
            val bestHours = if (hours.isEmpty()) null else {
                val h = hours.groupingBy { it / 3 * 3 }.eachCount().maxByOrNull { it.value }!!.key
                String.format("%02d~%02d시", h, h + 3)
            }
            val places = uniqueLogs.groupingBy { it.placeName }.eachCount()
                .entries.sortedByDescending { it.value }.take(2).map { it.key to it.value }
            SpeciesPattern(species, uniqueLogs.size, total, best, phases, mulddaeRange, tempRange, bestHours, places)
        }.sortedByDescending { it.total }
    }

    /**
     * 추천 개인화: 같은 포인트·같은 방식으로 잡았던 날들의 물때(몇물)와 비슷하면 가산점.
     * 기록이 2건 이상일 때만 적용, 최대 +8점.
     */
    fun personalBonus(
        logs: List<CatchLog>,
        pointId: String,
        placeName: String,
        style: FishingStyle,
        mulddaeIndex: Int
    ): Pair<Int, String?> {
        val relevant = logs.filter {
            (it.pointId == pointId || it.placeName == placeName) &&
                it.style == style.name && it.totalCount > 0 && it.snapshot.mulddaeIndex >= 0
        }
        if (relevant.size < 2 || mulddaeIndex < 0) return 0 to null
        val close = relevant.count { cyclicDistance(it.snapshot.mulddaeIndex, mulddaeIndex) <= 1 }
        if (close == 0) return 0 to null
        val ratio = close.toDouble() / relevant.size
        val bonus = (ratio * 8).roundToInt().coerceIn(2, 8)
        return bonus to "내 조과 ${relevant.size}회 중 ${close}회가 비슷한 물때"
    }

    private fun cyclicDistance(a: Int, b: Int): Int {
        val d = abs(a - b) % 15
        return minOf(d, 15 - d)
    }
}
