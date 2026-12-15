package com.mulddae.calendar.domain

import com.ibm.icu.util.Calendar as IcuCalendar
import com.ibm.icu.util.DangiCalendar
import com.ibm.icu.util.TimeZone as IcuTimeZone
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

enum class MulddaeMode(val label: String, val baseLunarDay: Int) {
    WEST_7("서해 (7물때식)", 10),
    SOUTH_EAST_8("남해·동해 (8물때식)", 9)
}

enum class TideStrengthCategory {
    SARI,   // 사리 무렵 (6~9물)
    NORMAL, // 보통
    JOGEUM  // 조금·무시 무렵 (13물, 조금, 무시)
}

data class LunarDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val isLeapMonth: Boolean
) {
    fun shortLabel(solarDay: Int): String =
        if (day == 1 || solarDay == 1) "${if (isLeapMonth) "윤" else ""}$month.$day" else day.toString()

    fun fullLabel(): String =
        "음력 ${if (isLeapMonth) "윤" else ""}${month}월 ${day}일"
}

data class MulddaeInfo(
    val name: String,
    val index: Int,
    val strength: Float,
    val category: TideStrengthCategory
)

object MulddaeCalculator {

    private val SEOUL_TZ: IcuTimeZone = IcuTimeZone.getTimeZone("Asia/Seoul")

    private val CYCLE = listOf(
        "1물", "2물", "3물", "4물", "5물", "6물", "7물",
        "8물", "9물", "10물", "11물", "12물", "13물", "조금", "무시"
    )

    private val STRENGTH = listOf(
        0.35f, 0.50f, 0.65f, 0.78f, 0.88f, 0.95f, 1.00f,
        1.00f, 0.95f, 0.85f, 0.70f, 0.50f, 0.32f, 0.20f, 0.25f
    )

    private val SOLAR_HOLIDAYS = mapOf(
        1 to mapOf(1 to "신정"),
        3 to mapOf(1 to "삼일절"),
        5 to mapOf(5 to "어린이날"),
        6 to mapOf(6 to "현충일"),
        8 to mapOf(15 to "광복절"),
        10 to mapOf(3 to "개천절", 9 to "한글날"),
        12 to mapOf(25 to "성탄절")
    )

    /**
     * 한국 단기력(UTC+9, Asia/Seoul) 기준 음력 날짜 계산.
     * 물때달력.html의 Intl.DateTimeFormat('en-u-ca-dangi', {timeZone:'Asia/Seoul'})와 동일하게
     * KST 정오(12:00) 시각으로 변환합니다.
     */
    // ICU DangiCalendar 생성이 무거워 달력 한 화면(42칸 × 여러 번 호출)에서 버벅임이 생기므로
    // 날짜별 결과를 메모이즈합니다. 음력 변환은 순수 함수라 캐시해도 결과가 바뀌지 않습니다.
    private val lunarCache = ConcurrentHashMap<LocalDate, LunarDate>()
    private const val LUNAR_CACHE_LIMIT = 3000

    fun toLunar(date: LocalDate): LunarDate {
        lunarCache[date]?.let { return it }
        if (lunarCache.size > LUNAR_CACHE_LIMIT) lunarCache.clear()
        val computed = computeLunar(date)
        lunarCache[date] = computed
        return computed
    }

    private fun computeLunar(date: LocalDate): LunarDate {
        // KST 12:00 = UTC 03:00
        val kstNoonMillis = date.toEpochDay() * 86_400_000L + 3L * 3_600_000L
        val cal = DangiCalendar().apply { timeZone = SEOUL_TZ }
        cal.time = Date(kstNoonMillis)
        val extYear = cal.get(IcuCalendar.EXTENDED_YEAR)
        val month = cal.get(IcuCalendar.MONTH) + 1
        val day = cal.get(IcuCalendar.DAY_OF_MONTH)
        val isLeap = cal.get(IcuCalendar.IS_LEAP_MONTH) == 1
        return LunarDate(year = extYear, month = month, day = day, isLeapMonth = isLeap)
    }

    fun mulddae(lunarDay: Int, mode: MulddaeMode): MulddaeInfo {
        val idx = ((lunarDay - mode.baseLunarDay) % 15 + 15) % 15
        val category = when {
            idx in 5..8 -> TideStrengthCategory.SARI
            idx >= 12 -> TideStrengthCategory.JOGEUM
            else -> TideStrengthCategory.NORMAL
        }
        return MulddaeInfo(
            name = CYCLE[idx],
            index = idx,
            strength = STRENGTH[idx],
            category = category
        )
    }

    fun mulddae(date: LocalDate, mode: MulddaeMode): MulddaeInfo =
        mulddae(toLunar(date).day, mode)

    /**
     * ISO 8601 주차 (월요일 시작, 1월 4일이 포함된 주가 1주차).
     */
    fun isoWeek(date: LocalDate): Int =
        date.get(WeekFields.ISO.weekOfWeekBasedYear())

    fun holiday(date: LocalDate): String? {
        SOLAR_HOLIDAYS[date.monthValue]?.get(date.dayOfMonth)?.let { return it }
        val lunar = toLunar(date)
        if (!lunar.isLeapMonth) {
            when {
                lunar.month == 1 && lunar.day == 1 -> return "설날"
                lunar.month == 1 && lunar.day == 2 -> return "설 연휴"
                lunar.month == 4 && lunar.day == 8 -> return "부처님오신날"
                lunar.month == 8 && (lunar.day == 14 || lunar.day == 16) -> return "추석 연휴"
                lunar.month == 8 && lunar.day == 15 -> return "추석"
            }
        }
        val nextLunar = toLunar(date.plusDays(1))
        if (!nextLunar.isLeapMonth && nextLunar.month == 1 && nextLunar.day == 1) {
            return "설 연휴"
        }
        return null
    }

    fun moonPhaseEmoji(lunarDay: Int): String = when {
        lunarDay == 1 || lunarDay >= 29 -> "🌑"
        lunarDay <= 5 -> "🌒"
        lunarDay <= 9 -> "🌓"
        lunarDay <= 13 -> "🌔"
        lunarDay <= 17 -> "🌕"
        lunarDay <= 21 -> "🌖"
        lunarDay <= 24 -> "🌗"
        else -> "🌘"
    }

    fun moonName(lunarDay: Int): String = when {
        lunarDay == 1 -> "삭 (새달)"
        lunarDay <= 6 -> "초승달"
        lunarDay <= 9 -> "상현달"
        lunarDay <= 13 -> "차오르는 달"
        lunarDay <= 17 -> if (lunarDay == 15 || lunarDay == 16) "보름달" else "거의 보름"
        lunarDay <= 21 -> "기우는 달"
        lunarDay <= 24 -> "하현달"
        else -> "그믐달"
    }
}
