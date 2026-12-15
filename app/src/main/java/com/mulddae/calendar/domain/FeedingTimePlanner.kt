package com.mulddae.calendar.domain

import com.mulddae.calendar.data.TideExtreme
import java.time.LocalTime
import kotlin.math.abs

/**
 * 피딩타임 알림 시각 계산 (순수 로직, 단위 테스트 대상).
 * 오전: 05:00~11:30 사이 간·만조 중 일출에 가장 가까운 물돌이 30분 전, 없으면 일출 30분 전.
 * 오후: 14:00~20:30 사이 간·만조 중 일몰에 가장 가까운 물돌이 30분 전, 없으면 일몰 30분 전.
 */
object FeedingTimePlanner {

    data class Plan(val time: LocalTime, val reasonLabel: String)

    private val MORNING_RANGE = LocalTime.of(5, 0)..LocalTime.of(11, 30)
    private val EVENING_RANGE = LocalTime.of(14, 0)..LocalTime.of(20, 30)

    fun plan(
        extremes: List<TideExtreme>,
        sunrise: LocalTime,
        sunset: LocalTime,
        isMorning: Boolean
    ): Plan {
        val range = if (isMorning) MORNING_RANGE else EVENING_RANGE
        val anchor = if (isMorning) sunrise else sunset
        val chosen = extremes
            .mapNotNull { ex -> parseLocalTime(ex.time)?.let { ex to it } }
            .filter { (_, t) -> t in range }
            .minByOrNull { (_, t) -> abs(t.toSecondOfDay() - anchor.toSecondOfDay()) }

        return if (chosen != null) {
            val (ex, t) = chosen
            val kind = if (ex.isHigh) "만조" else "간조"
            Plan(t.minusMinutes(30), "${if (isMorning) "오전" else "오후"} $kind 물돌이 피딩")
        } else {
            Plan(anchor.minusMinutes(30), if (isMorning) "새벽 일출 피딩" else "일몰 피딩")
        }
    }

    fun parseLocalTime(hhmm: String): LocalTime? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(h, m) }.getOrNull()
    }
}
