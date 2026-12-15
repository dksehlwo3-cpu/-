package com.mulddae.calendar.domain

import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import java.time.LocalDateTime
import java.time.LocalTime

/** "지금 기준 다음 물때" 계산 (위젯·요약용 순수 로직) */
object TideNow {

    data class Next(val extreme: TideExtreme, val isTomorrow: Boolean) {
        fun label(): String {
            val kind = if (extreme.isHigh) "만조" else "간조"
            return if (isTomorrow) "다음 $kind 내일 ${extreme.time}" else "다음 $kind ${extreme.time}"
        }

        /** 커버 화면 위젯처럼 폭이 좁은 곳용 */
        fun shortLabel(): String {
            val kind = if (extreme.isHigh) "만조" else "간조"
            return if (isTomorrow) "내일 $kind ${extreme.time}" else "$kind ${extreme.time}"
        }
    }

    fun next(today: TideDayCache?, tomorrow: TideDayCache?, now: LocalDateTime): Next? {
        val nowTime = now.toLocalTime()
        val todayNext = today?.extremes.orEmpty()
            .mapNotNull { ex -> FeedingTimePlanner.parseLocalTime(ex.time)?.let { ex to it } }
            .sortedBy { it.second }
            .firstOrNull { (_, t) -> t.isAfter(nowTime) || t == nowTime }
        if (todayNext != null) return Next(todayNext.first, isTomorrow = false)
        val tomorrowFirst = tomorrow?.extremes.orEmpty()
            .mapNotNull { ex -> FeedingTimePlanner.parseLocalTime(ex.time)?.let { ex to it } }
            .minByOrNull { it.second }
        return tomorrowFirst?.let { Next(it.first, isTomorrow = true) }
    }

    /** 다음 물때까지 남은 시간을 "1시간 20분 후" 형태로 */
    fun untilLabel(target: LocalTime, now: LocalDateTime, isTomorrow: Boolean): String {
        var mins = (target.toSecondOfDay() - now.toLocalTime().toSecondOfDay()) / 60
        if (isTomorrow) mins += 24 * 60
        if (mins <= 0) return "지금"
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0 -> "${m}분 후"
            m == 0 -> "${h}시간 후"
            else -> "${h}시간 ${m}분 후"
        }
    }
}
