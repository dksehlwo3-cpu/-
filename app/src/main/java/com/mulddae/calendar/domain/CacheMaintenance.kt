package com.mulddae.calendar.domain

import java.time.LocalDate

/**
 * SharedPreferences 캐시 정리 규칙 (순수 로직).
 * 조석 캐시는 "tide_{관측소}_{yyyy-MM-dd}" 키로 날짜마다 쌓이는데, SharedPreferences는
 * 파일 전체를 메모리에 올리고 저장할 때마다 통째로 다시 쓰므로 오래 쓰면 점점 느려집니다.
 */
object CacheMaintenance {

    const val TIDE_KEEP_PAST_DAYS = 40L

    private val TIDE_KEY = Regex("^tide_.+_(\\d{4}-\\d{2}-\\d{2})$")

    fun tideKeyDate(key: String): LocalDate? {
        val m = TIDE_KEY.find(key) ?: return null
        return runCatching { LocalDate.parse(m.groupValues[1]) }.getOrNull()
    }

    fun staleTideKeys(keys: Collection<String>, today: LocalDate, keepPastDays: Long = TIDE_KEEP_PAST_DAYS): List<String> {
        val cutoff = today.minusDays(keepPastDays)
        return keys.filter { key -> tideKeyDate(key)?.isBefore(cutoff) == true }
    }
}
