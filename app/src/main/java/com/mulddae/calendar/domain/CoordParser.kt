package com.mulddae.calendar.domain

import java.net.URLDecoder

/**
 * 붙여넣은 문자열에서 위도·경도를 찾아냅니다 (순수 로직, 단위 테스트 대상).
 * 지원: "34.819, 128.221" · 구글 지도 링크(@lat,lon / q=lat,lon) · 도분초(34°49'08.4"N 128°13'15.6"E)
 * 한반도 주변 해역 범위만 인정하며, 경도·위도 순서가 바뀌어 있어도 바로잡습니다.
 */
object CoordParser {

    val LAT_RANGE = 32.0..39.5
    val LON_RANGE = 124.0..132.0

    fun parse(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val text = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        parseDms(text)?.let { return it }
        val nums = Regex("-?\\d{1,3}\\.\\d+").findAll(text).mapNotNull { it.value.toDoubleOrNull() }.toList()
        for (i in 0 until nums.size - 1) {
            normalize(nums[i], nums[i + 1])?.let { return it }
        }
        return null
    }

    fun normalize(a: Double, b: Double): Pair<Double, Double>? = when {
        a in LAT_RANGE && b in LON_RANGE -> a to b
        b in LAT_RANGE && a in LON_RANGE -> b to a
        else -> null
    }

    private val DMS = Regex(
        "(\\d{1,3})\\s*[°º˚]\\s*(\\d{1,2})\\s*['′’]\\s*(\\d{1,2}(?:\\.\\d+)?)?\\s*(?:\"|″|”|'')?\\s*([NSEWnsew])"
    )

    private fun parseDms(text: String): Pair<Double, Double>? {
        val found = DMS.findAll(text).toList()
        if (found.size < 2) return null
        var lat: Double? = null
        var lon: Double? = null
        for (m in found) {
            val deg = m.groupValues[1].toDouble()
            val min = m.groupValues[2].toDouble()
            val sec = m.groupValues[3].toDoubleOrNull() ?: 0.0
            val hemi = m.groupValues[4].uppercase()
            val sign = if (hemi == "S" || hemi == "W") -1 else 1
            val value = sign * (deg + min / 60.0 + sec / 3600.0)
            if (hemi == "N" || hemi == "S") lat = value else lon = value
        }
        val la = lat ?: return null
        val lo = lon ?: return null
        return normalize(la, lo)
    }
}
