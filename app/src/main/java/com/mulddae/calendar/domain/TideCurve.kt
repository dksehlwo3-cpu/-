package com.mulddae.calendar.domain

import com.mulddae.calendar.data.TideDayCache
import kotlin.math.PI
import kotlin.math.cos

/**
 * 간·만조 시각/조위로 하루 조위 곡선을 근사합니다 (코사인 보간, 순수 로직).
 * 자정 전후 곡선이 끊기지 않도록 어제 마지막·내일 첫 물때도 함께 사용합니다.
 */
object TideCurve {

    /** minute: 오늘 0시 기준 분 (어제는 음수, 내일은 1440 이상) */
    data class Pt(val minute: Int, val level: Double, val isHigh: Boolean)

    fun points(yesterday: TideDayCache?, today: TideDayCache?, tomorrow: TideDayCache?): List<Pt> {
        fun conv(c: TideDayCache?, offset: Int): List<Pt> = c?.extremes.orEmpty().mapNotNull { ex ->
            FeedingTimePlanner.parseLocalTime(ex.time)?.let { t ->
                Pt(t.toSecondOfDay() / 60 + offset, ex.levelCm.toDouble(), ex.isHigh)
            }
        }
        val prev = conv(yesterday, -1440).maxByOrNull { it.minute }
        val next = conv(tomorrow, 1440).minByOrNull { it.minute }
        return (listOfNotNull(prev) + conv(today, 0) + listOfNotNull(next)).sortedBy { it.minute }
    }

    fun levelAt(pts: List<Pt>, minute: Int): Double? {
        if (pts.size < 2) return null
        if (minute < pts.first().minute || minute > pts.last().minute) return null
        val idx = pts.indexOfLast { it.minute <= minute }.coerceIn(0, pts.lastIndex - 1)
        val a = pts[idx]
        val b = pts[idx + 1]
        val span = (b.minute - a.minute).coerceAtLeast(1)
        val frac = ((minute - a.minute).toDouble() / span).coerceIn(0.0, 1.0)
        return a.level + (b.level - a.level) * (1 - cos(PI * frac)) / 2
    }

    /** 0~1440분을 step 간격으로 샘플링. 데이터가 없는 구간은 제외. */
    fun sampleDay(pts: List<Pt>, stepMin: Int = 15): List<Pair<Int, Double>> =
        (0..1440 step stepMin).mapNotNull { m -> levelAt(pts, m)?.let { m to it } }

    /** 지금이 들물(상승)인지 */
    fun isRising(pts: List<Pt>, minute: Int): Boolean? {
        val next = pts.firstOrNull { it.minute > minute } ?: return null
        return next.isHigh
    }
}
