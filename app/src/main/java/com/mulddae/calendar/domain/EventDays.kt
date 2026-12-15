package com.mulddae.calendar.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 캘린더 일정이 걸쳐 있는 날짜 목록 계산 (여러 날 일정을 모든 날짜에 표시하기 위함).
 * - 종일 일정: 안드로이드 캘린더는 UTC 자정 기준으로 저장하며 종료는 '다음날 0시'(미포함)입니다.
 * - 시간 일정: 서울 시간 기준, 종료 시각 직전까지 포함합니다.
 */
object EventDays {

    private const val MAX_SPAN_DAYS = 62L

    fun datesFor(
        beginMs: Long,
        endMs: Long,
        allDay: Boolean,
        zone: ZoneId,
        windowStart: LocalDate,
        windowEnd: LocalDate
    ): List<LocalDate> {
        val tz = if (allDay) ZoneOffset.UTC else zone
        val start = Instant.ofEpochMilli(beginMs).atZone(tz).toLocalDate()
        val lastInclusive = if (endMs > beginMs) {
            Instant.ofEpochMilli(endMs - 1).atZone(tz).toLocalDate()
        } else start
        val last = minOf(
            if (lastInclusive.isBefore(start)) start else lastInclusive,
            start.plusDays(MAX_SPAN_DAYS)
        )
        val result = mutableListOf<LocalDate>()
        var d = maxOf(start, windowStart)
        while (!d.isAfter(last) && !d.isAfter(windowEnd)) {
            result += d
            d = d.plusDays(1)
        }
        return result
    }
}
