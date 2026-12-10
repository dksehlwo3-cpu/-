package com.mulddae.calendar.domain

import kotlin.math.*

data class GridPoint(val nx: Int, val ny: Int)

/**
 * 기상청 단기예보(VilageFcstInfoService_2.0) 위경도 → 격자(nx, ny) 변환기.
 * 기상청 공식 LCC(Lambert Conformal Conic) 투영 파라미터 사용.
 */
object KmaGridConverter {
    private const val RE = 6371.00877 // 지구 반경(km)
    private const val GRID = 5.0      // 격자 간격(km)
    private const val SLAT1 = 30.0    // 투영 위도1(degree)
    private const val SLAT2 = 60.0    // 투영 위도2(degree)
    private const val OLON = 126.0    // 기준점 경도(degree)
    private const val OLAT = 38.0     // 기준점 위도(degree)
    private const val XO = 43.0       // 기준점 X좌표(GRID)
    private const val YO = 136.0      // 기준점 Y좌표(GRID)

    private val DEGRAD = PI / 180.0
    private val re = RE / GRID
    private val slat1 = SLAT1 * DEGRAD
    private val slat2 = SLAT2 * DEGRAD
    private val olon = OLON * DEGRAD
    private val olat = OLAT * DEGRAD

    private val sn: Double
    private val sf: Double
    private val ro: Double

    init {
        val snTmp = tan(PI * 0.25 + slat2 * 0.5) / tan(PI * 0.25 + slat1 * 0.5)
        sn = ln(cos(slat1) / cos(slat2)) / ln(snTmp)
        val sfTmp = tan(PI * 0.25 + slat1 * 0.5)
        sf = sfTmp.pow(sn) * cos(slat1) / sn
        val roTmp = tan(PI * 0.25 + olat * 0.5)
        ro = re * sf / roTmp.pow(sn)
    }

    fun toGrid(lat: Double, lon: Double): GridPoint {
        var ra = tan(PI * 0.25 + lat * DEGRAD * 0.5)
        ra = re * sf / ra.pow(sn)
        var theta = lon * DEGRAD - olon
        if (theta > PI) theta -= 2.0 * PI
        if (theta < -PI) theta += 2.0 * PI
        theta *= sn
        val nx = floor(ra * sin(theta) + XO + 0.5).toInt()
        val ny = floor(ro - ra * cos(theta) + YO + 0.5).toInt()
        return GridPoint(nx, ny)
    }
}
