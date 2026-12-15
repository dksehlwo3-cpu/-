package com.mulddae.calendar.domain

/**
 * Open-Meteo WMO 날씨코드 → 기상청식 하늘(SKY)/강수(PTY) 코드 변환.
 * SKY: 1 맑음, 3 구름많음, 4 흐림 / PTY: 0 없음, 1 비, 3 눈, 4 소나기(뇌우 포함)
 */
object WeatherCodes {

    fun toSkyPty(wmo: Int?): Pair<Int?, Int?> = when (wmo) {
        null -> null to null
        0, 1 -> 1 to 0
        2 -> 3 to 0
        3, 45, 48 -> 4 to 0
        in 51..67 -> 4 to 1
        in 71..77, 85, 86 -> 4 to 3
        in 80..82 -> 4 to 4
        in 95..99 -> 4 to 4
        else -> 3 to 0
    }

    fun label(wmo: Int?): String = when (wmo) {
        null -> "-"
        0 -> "맑음"
        1 -> "대체로 맑음"
        2 -> "구름조금"
        3 -> "흐림"
        45, 48 -> "안개"
        in 51..57 -> "이슬비"
        in 61..67 -> "비"
        in 71..77 -> "눈"
        in 80..82 -> "소나기"
        85, 86 -> "눈 소나기"
        in 95..99 -> "뇌우"
        else -> "-"
    }

    /** 모델 간 풍속 차이 → 신뢰도 단계 (3 높음, 2 보통, 1 낮음, 0 알 수 없음) */
    fun confidenceLevel(spreadMs: Double?): Int = when {
        spreadMs == null -> 0
        spreadMs < 2.0 -> 3
        spreadMs < 4.0 -> 2
        else -> 1
    }

    fun confidenceSymbol(level: Int): String = when (level) {
        3 -> "●"
        2 -> "◐"
        1 -> "○"
        else -> "·"
    }
}
