package com.mulddae.calendar.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Open-Meteo 예보 응답 파서 (순수 로직, 단위 테스트 대상).
 * 응답 형식: {"hourly": {"time": ["2026-12-15T00:00", ...], "wind_speed_10m": [3.1, ...], ...}}
 * 다중 모델 요청 시 키에 모델명이 붙습니다: "wind_speed_10m_ecmwf_ifs025"
 */
object OpenMeteoParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseForecast(body: String, pointId: String, nowEpochMs: Long): ExtendedForecastCache {
        val hourly = hourlyObj(body)
        val times = hourly["time"]?.jsonArray.orEmpty()
        fun arr(key: String): JsonArray = hourly[key] as? JsonArray ?: JsonArray(emptyList())
        val temp = arr("temperature_2m")
        val pProb = arr("precipitation_probability")
        val precip = arr("precipitation")
        val code = arr("weather_code")
        val wind = arr("wind_speed_10m")
        val dir = arr("wind_direction_10m")
        val gust = arr("wind_gusts_10m")
        val press = arr("pressure_msl")

        val list = times.mapIndexedNotNull { i, t ->
            val dt = toBasic(t.jsonPrimitive.contentOrNull) ?: return@mapIndexedNotNull null
            ExtHourly(
                dateTime = dt,
                tempC = num(temp, i)?.takeIf { it in -50.0..60.0 },
                precipProb = num(pProb, i)?.toInt()?.coerceIn(0, 100),
                precipMm = num(precip, i)?.takeIf { it >= 0.0 },
                weatherCode = num(code, i)?.toInt(),
                windMs = num(wind, i)?.takeIf { it in 0.0..80.0 },
                windDirDeg = num(dir, i)?.toInt()?.mod(360),
                gustMs = num(gust, i)?.takeIf { it in 0.0..100.0 },
                pressureHpa = num(press, i)?.takeIf { it in 850.0..1100.0 }
            )
        }
        if (list.isEmpty()) error("Open-Meteo 시간별 예보 없음")
        return ExtendedForecastCache(pointId = pointId, hourly = list, fetchedAtEpochMs = nowEpochMs)
    }

    /** 모델별 풍속을 모아 시간별 (최대-최소) 차이를 계산. 모델이 2개 미만인 시간은 제외. */
    fun parseWindSpread(body: String): Map<String, Double> {
        val hourly = hourlyObj(body)
        val times = hourly["time"]?.jsonArray.orEmpty()
        val modelArrays = hourly.entries
            .filter { (k, v) -> k.startsWith("wind_speed_10m_") && v is JsonArray }
            .map { it.value as JsonArray }
        if (modelArrays.size < 2) return emptyMap()
        val result = HashMap<String, Double>()
        times.forEachIndexed { i, t ->
            val dt = toBasic(t.jsonPrimitive.contentOrNull) ?: return@forEachIndexed
            val values = modelArrays.mapNotNull { num(it, i) }
            if (values.size >= 2) result[dt] = values.max() - values.min()
        }
        return result
    }

    fun mergeSpread(cache: ExtendedForecastCache, spread: Map<String, Double>): ExtendedForecastCache =
        if (spread.isEmpty()) cache
        else cache.copy(hourly = cache.hourly.map { h -> h.copy(windSpreadMs = spread[h.dateTime]) })

    private fun hourlyObj(body: String): JsonObject {
        val root = json.parseToJsonElement(body).jsonObject
        root["reason"]?.jsonPrimitive?.contentOrNull?.let { if (root["error"] != null) error("Open-Meteo: $it") }
        return root["hourly"]?.jsonObject ?: error("Open-Meteo hourly 없음")
    }

    private fun num(arr: JsonArray, i: Int): Double? =
        arr.getOrNull(i)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

    /** "2026-12-15T09:00" → "202612150900" */
    fun toBasic(raw: String?): String? {
        if (raw == null) return null
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 12) digits.substring(0, 12) else null
    }
}
