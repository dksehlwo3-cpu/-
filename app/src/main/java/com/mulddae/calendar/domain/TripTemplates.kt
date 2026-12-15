package com.mulddae.calendar.domain

import com.mulddae.calendar.data.TideExtreme
import java.time.LocalDate
import java.time.LocalTime

/** 원탭 출조 일정 템플릿 */
enum class TripTemplate(val label: String, val shortName: String) {
    BOAT_DAWN("선상 새벽", "선상"),
    BOAT_AFTERNOON("선상 오후", "선상 오후"),
    ROCK_DAY("갯바위 종일", "갯바위"),
    NIGHT("야간", "야간"),
    ALL_DAY("종일(시간 없음)", "출조")
}

/**
 * 출조 일정 시간·제목·메모 자동 작성 (순수 로직, 단위 테스트 대상).
 * 시각은 '그날 0시 기준 분'으로 다루며, 1440 이상이면 다음날로 넘어간 것입니다.
 */
object TripTemplates {

    data class TripTime(val startMin: Int, val endMin: Int)

    fun timesFor(t: TripTemplate, sunrise: LocalTime, sunset: LocalTime): TripTime? {
        val sr = sunrise.toSecondOfDay() / 60
        val ss = sunset.toSecondOfDay() / 60
        return when (t) {
            TripTemplate.BOAT_DAWN -> floor30(sr - 90).let { TripTime(it, it + 8 * 60) }
            TripTemplate.BOAT_AFTERNOON -> TripTime(12 * 60, ceil30(ss + 60))
            TripTemplate.ROCK_DAY -> TripTime(floor30(sr - 60), ceil30(ss))
            TripTemplate.NIGHT -> floor30(ss - 30).let { TripTime(it, it + 6 * 60) }
            TripTemplate.ALL_DAY -> null
        }
    }

    fun title(pointName: String, t: TripTemplate, mulddaeName: String): String =
        "🎣 $pointName ${t.shortName} ($mulddaeName)"

    fun description(
        date: LocalDate,
        pointName: String,
        stationName: String,
        mulddaeName: String,
        lunarLabel: String,
        extremes: List<TideExtreme>,
        sunrise: LocalTime,
        sunset: LocalTime,
        bestWindow: FishingWindow?,
        forecastLine: String?
    ): String = buildString {
        appendLine("📍 $pointName (조석: $stationName)")
        appendLine("🌊 $mulddaeName · $lunarLabel")
        if (extremes.isNotEmpty()) {
            appendLine("⏱ " + extremes.joinToString("  ") { "${if (it.isHigh) "만조" else "간조"} ${it.time}" })
        }
        appendLine("☀ 일출 ${fmt(sunrise)} · 일몰 ${fmt(sunset)}")
        bestWindow?.let { appendLine("⭐ 추천 시간대 ${it.label()} (${it.reasons.take(3).joinToString(", ")})") }
        forecastLine?.let { appendLine("🌬 $it") }
        append("— 물때 달력에서 생성 (${date})")
    }

    fun formatMin(min: Int): String {
        val norm = ((min % 1440) + 1440) % 1440
        val prefix = if (min >= 1440) "다음날 " else ""
        return prefix + String.format("%02d:%02d", norm / 60, norm % 60)
    }

    private fun fmt(t: LocalTime) = String.format("%02d:%02d", t.hour, t.minute)
    private fun floor30(m: Int) = Math.floorDiv(m, 30) * 30
    private fun ceil30(m: Int) = -Math.floorDiv(-m, 30) * 30
}
