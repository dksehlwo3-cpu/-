package com.mulddae.calendar.domain

import kotlin.math.*

data class TideStation(
    val code: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val seaRegion: String,
    val warningAreaKeyword: String
)

object KhoaStations {
    val ALL: List<TideStation> = listOf(
        // 남해·제주
        TideStation("DT_0014", "통영", 34.8277, 128.4347, "남해", "통영"),
        TideStation("DT_0005", "부산", 35.0964, 129.0353, "남해", "부산"),
        TideStation("DT_0061", "삼천포", 34.9242, 128.0697, "남해", "사천"),
        TideStation("DT_0029", "거제도", 34.8015, 128.6990, "남해", "거제"),
        TideStation("DT_0016", "여수", 34.7473, 127.7660, "남해", "여수"),
        TideStation("DT_0026", "고흥(발포)", 34.4811, 127.3430, "남해", "고흥"),
        TideStation("DT_0031", "거문도", 34.0284, 127.3090, "남해", "여수"),
        TideStation("DT_0027", "완도", 34.3155, 126.7600, "남해", "완도"),
        TideStation("DT_0028", "진도", 34.3777, 126.3090, "남해", "진도"),
        TideStation("DT_0004", "제주", 33.5275, 126.5431, "제주", "제주"),
        TideStation("DT_0010", "서귀포", 33.2400, 126.5617, "제주", "제주"),
        TideStation("DT_0022", "성산포", 33.4747, 126.9280, "제주", "제주"),
        TideStation("DT_0023", "모슬포", 33.2143, 126.2510, "제주", "제주"),
        // 동해
        TideStation("DT_0091", "포항", 36.0472, 129.3839, "동해", "포항"),
        TideStation("DT_0020", "울산", 35.5018, 129.3870, "동해", "울산"),
        TideStation("DT_0011", "후포", 36.6776, 129.4530, "동해", "울진"),
        TideStation("DT_0006", "묵호", 37.5503, 129.1164, "동해", "동해"),
        TideStation("DT_0057", "동해항", 37.4947, 129.1440, "동해", "동해"),
        TideStation("DT_0012", "속초", 38.2071, 128.5940, "동해", "속초"),
        TideStation("DT_0013", "울릉도", 37.4915, 130.9140, "동해", "울릉"),
        // 서해
        TideStation("DT_0007", "목포", 34.7797, 126.3756, "서해", "목포"),
        TideStation("DT_0003", "영광", 35.4261, 126.4206, "서해", "영광"),
        TideStation("DT_0030", "위도", 35.6181, 126.3020, "서해", "부안"),
        TideStation("DT_0018", "군산", 35.9755, 126.5630, "서해", "군산"),
        TideStation("DT_0037", "어청도", 36.1172, 125.9847, "서해", "군산"),
        TideStation("DT_0025", "보령", 36.4064, 126.4860, "서해", "보령"),
        TideStation("DT_0034", "안흥", 36.6737, 126.1320, "서해", "태안"),
        TideStation("DT_0017", "대산", 37.0075, 126.3530, "서해", "서산"),
        TideStation("DT_0002", "평택", 36.9669, 126.8230, "서해", "평택"),
        TideStation("DT_0008", "안산", 37.1922, 126.6472, "서해", "안산"),
        TideStation("DT_0043", "영흥도", 37.2386, 126.4286, "서해", "옹진"),
        TideStation("DT_0001", "인천", 37.4520, 126.5920, "서해", "인천"),
        TideStation("DT_0044", "영종도", 37.5455, 126.5840, "서해", "인천")
    )

    fun findByCode(code: String): TideStation? = ALL.find { it.code == code }

    fun findNearest(lat: Double, lon: Double): TideStation =
        ALL.minByOrNull { haversineKm(lat, lon, it.lat, it.lon) } ?: ALL.first()

    fun inferMulddaeMode(lat: Double, lon: Double): MulddaeMode {
        // 서해안(목포~인천~백령도): 위도 34.4 이상, 경도 126.85 미만
        return if (lat >= 34.4 && lon < 126.85) MulddaeMode.WEST_7 else MulddaeMode.SOUTH_EAST_8
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
