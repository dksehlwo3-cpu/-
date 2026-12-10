package com.mulddae.calendar.data

import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.TideStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class PublicDataClient {

    private val json = Json { ignoreUnknownKeys = true }
    private val seoulZone = ZoneId.of("Asia/Seoul")

    private fun encodeServiceKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        return if (trimmed.contains("%")) trimmed else URLEncoder.encode(trimmed, "UTF-8")
    }

    private suspend fun httpGet(urlStr: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json, application/xml, text/xml")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    error("HTTP $code: ${body.take(100)}")
                }
                body
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * 국립해양조사원 조석예보(고, 저조) 조회
     * Endpoint: https://apis.data.go.kr/1192136/tideFcstHghLw/GetTideFcstHghLwApiService
     */
    suspend fun fetchTideDay(
        apiKey: String,
        stationCode: String,
        date: LocalDate
    ): Result<TideDayCache> {
        if (apiKey.isBlank()) return Result.failure(IllegalStateException("해양조사원 API 키 미입력"))
        val res = fetchTideDayInternal(apiKey, stationCode, date)
        if (stationCode == "DT_0091" && res.getOrNull()?.extremes.isNullOrEmpty()) {
            val fallback = fetchTideDayInternal(apiKey, "DT_0009", date)
            if (!fallback.getOrNull()?.extremes.isNullOrEmpty()) {
                return fallback.map { it.copy(stationCode = stationCode) }
            }
        }
        return res
    }

    private suspend fun fetchTideDayInternal(
        apiKey: String,
        stationCode: String,
        date: LocalDate
    ): Result<TideDayCache> {
        val ymd = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val encodedKey = encodeServiceKey(apiKey)
        val url = "https://apis.data.go.kr/1192136/tideFcstHghLw/GetTideFcstHghLwApiService" +
            "?serviceKey=$encodedKey&obsCode=$stationCode&reqDate=$ymd&type=json&resultType=json&numOfRows=10&pageNo=1"

        return httpGet(url).mapCatching { body ->
            val trimmed = body.trimStart()
            val extremes = if (trimmed.startsWith("<")) {
                parseTideXml(trimmed)
            } else {
                val root = json.parseToJsonElement(trimmed).jsonObject
                checkGatewayError(root)
                val items = extractItems(root)
                val rawList = items.mapNotNull { el ->
                    val obj = el.jsonObject
                    val rawTime = obj.str("tphTime")
                        ?: obj.str("predcDt")
                        ?: obj.str("tph_time")
                        ?: obj.str("record_time")
                        ?: return@mapNotNull null
                    val hhmm = extractHhmm(rawTime) ?: return@mapNotNull null
                    val level = (obj.str("tphLevel")
                        ?: obj.str("predcTdlvVl")
                        ?: obj.str("tph_level")
                        ?: obj.str("tide_level"))
                        ?.toDoubleOrNull()?.toInt() ?: 0
                    val hl = obj.str("hlCode")
                        ?: obj.str("extrSe")
                        ?: obj.str("hl_code")
                        ?: obj.str("tide_type")
                        ?: ""
                    Triple(hhmm, level, hl)
                }
                normalizeTideExtremes(rawList)
            }

            if (extremes.isEmpty()) {
                val preview = trimmed.replace(Regex("\\s+"), " ").take(140)
                error("빈 응답($stationCode): $preview")
            }

            TideDayCache(
                stationCode = stationCode,
                date = date.format(DateTimeFormatter.ISO_LOCAL_DATE),
                extremes = extremes,
                fetchedAtEpochMs = System.currentTimeMillis()
            )
        }
    }

    private fun parseTideXml(xml: String): List<TideExtreme> {
        val errMatch = Regex("<returnReasonCode>([^<]+)</returnReasonCode>|<resultCode>([^<]+)</resultCode>").find(xml)
        val errCode = errMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
        if (errCode != null && errCode != "00" && errCode != "0" && errCode != "03") {
            val msg = Regex("<errMsg>([^<]+)</errMsg>|<resultMsg>([^<]+)</resultMsg>").find(xml)
                ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() } ?: "API 오류"
            error("$msg($errCode)")
        }
        val itemRegex = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        val rawList = itemRegex.findAll(xml).mapNotNull { m ->
            val block = m.groupValues[1]
            val rawTime = xmlTag(block, "tphTime")
                ?: xmlTag(block, "predcDt")
                ?: xmlTag(block, "tph_time")
                ?: xmlTag(block, "record_time")
                ?: return@mapNotNull null
            val hhmm = extractHhmm(rawTime) ?: return@mapNotNull null
            val level = (xmlTag(block, "tphLevel")
                ?: xmlTag(block, "predcTdlvVl")
                ?: xmlTag(block, "tph_level")
                ?: xmlTag(block, "tide_level"))
                ?.toDoubleOrNull()?.toInt() ?: 0
            val hl = xmlTag(block, "hlCode")
                ?: xmlTag(block, "extrSe")
                ?: xmlTag(block, "hl_code")
                ?: xmlTag(block, "tide_type")
                ?: ""
            Triple(hhmm, level, hl)
        }.toList()
        return normalizeTideExtremes(rawList)
    }

    private fun normalizeTideExtremes(raw: List<Triple<String, Int, String>>): List<TideExtreme> {
        val sorted = raw.sortedBy { it.first }
        if (sorted.isEmpty()) return emptyList()
        val hasDistinctLevels = sorted.size >= 2 && sorted.any { it.second != sorted.first().second }
        val maxIdx = if (hasDistinctLevels) sorted.indices.maxByOrNull { sorted[it].second } ?: 0 else 0
        return sorted.mapIndexed { idx, (hhmm, level, hl) ->
            val explicitHigh = when {
                hl.contains("고") || hl.equals("H", ignoreCase = true) -> true
                hl.contains("저") || hl.equals("L", ignoreCase = true) -> false
                else -> null
            }
            val isHigh = explicitHigh ?: if (hasDistinctLevels) {
                (idx - maxIdx).mod(2) == 0
            } else {
                hl == "1" || hl == "3"
            }
            TideExtreme(time = hhmm, levelCm = level, isHigh = isHigh)
        }
    }

    private fun xmlTag(block: String, tag: String): String? =
        Regex("<$tag>([^<]*)</$tag>").find(block)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    /**
     * 국립해양조사원 조위관측소 최신 관측데이터(수온 등) 조회
     * Endpoint: https://apis.data.go.kr/1192136/dtRecent/GetDTRecentApiService
     */
    suspend fun fetchLatestWaterTemp(
        apiKey: String,
        stationCode: String
    ): Result<WaterTempCache> {
        if (apiKey.isBlank()) return Result.failure(IllegalStateException("해양조사원 API 키 미입력"))
        val encodedKey = encodeServiceKey(apiKey)
        val url = "https://apis.data.go.kr/1192136/dtRecent/GetDTRecentApiService" +
            "?serviceKey=$encodedKey&obsCode=$stationCode&type=json&resultType=json&numOfRows=5&pageNo=1"

        return httpGet(url).mapCatching { body ->
            val trimmed = body.trimStart()
            var wtem: Double? = null
            var obsTime: String? = null
            if (trimmed.startsWith("<")) {
                val itemBlock = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).find(trimmed)?.groupValues?.get(1) ?: trimmed
                wtem = (xmlTag(itemBlock, "wtem") ?: xmlTag(itemBlock, "obsWtem") ?: xmlTag(itemBlock, "waterTemp"))
                    ?.toDoubleOrNull()?.takeIf { it in -5.0..40.0 }
                obsTime = xmlTag(itemBlock, "obsrvnDt") ?: xmlTag(itemBlock, "record_time")
            } else {
                val root = json.parseToJsonElement(trimmed).jsonObject
                checkGatewayError(root)
                val items = extractItems(root)
                val latest = items.firstOrNull()?.jsonObject
                wtem = (latest?.str("wtem")
                    ?: latest?.str("obsWtem")
                    ?: latest?.str("waterTemp")
                    ?: latest?.str("water_temp"))
                    ?.toDoubleOrNull()
                    ?.takeIf { it in -5.0..40.0 }
                obsTime = latest?.str("obsrvnDt") ?: latest?.str("record_time")
            }

            WaterTempCache(
                stationCode = stationCode,
                waterTempC = wtem,
                observedAt = obsTime,
                fetchedAtEpochMs = System.currentTimeMillis()
            )
        }
    }

    /**
     * 기상청 단기예보 조회서비스 2.0 (파고 WAV, 풍속 WSD, 풍향 VEC, 하늘 SKY, 강수 PTY, 기온 TMP)
     */
    suspend fun fetchVilageWeather(
        apiKey: String,
        nx: Int,
        ny: Int
    ): Result<WeatherCache> {
        if (apiKey.isBlank()) return Result.failure(IllegalStateException("기상청 API 키 미입력"))
        val (baseDate, baseTime) = latestKmaBaseDateTime(LocalDateTime.now(seoulZone))
        val encodedKey = encodeServiceKey(apiKey)
        val url = "https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0/getVilageFcst" +
            "?serviceKey=$encodedKey&pageNo=1&numOfRows=1000&dataType=JSON" +
            "&base_date=$baseDate&base_time=$baseTime&nx=$nx&ny=$ny"

        return httpGet(url).mapCatching { body ->
            val root = json.parseToJsonElement(body).jsonObject
            checkGatewayError(root)
            val items = extractItems(root)

            val grouped = linkedMapOf<String, MutableMap<String, String>>()
            for (el in items) {
                val obj = el.jsonObject
                val fcstDate = obj.str("fcstDate") ?: continue
                val fcstTime = obj.str("fcstTime") ?: continue
                val cat = obj.str("category") ?: continue
                val valStr = obj.str("fcstValue") ?: continue
                val key = fcstDate + fcstTime
                grouped.getOrPut(key) { mutableMapOf() }[cat] = valStr
            }

            val forecasts = grouped.entries.map { (dt, map) ->
                val wav = map["WAV"]?.toDoubleOrNull()?.takeIf { it in 0.0..50.0 }
                val wsd = map["WSD"]?.toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                val vec = map["VEC"]?.toDoubleOrNull()?.toInt()?.takeIf { it in 0..360 }
                val sky = map["SKY"]?.toIntOrNull()
                val pty = map["PTY"]?.toIntOrNull()
                val tmp = map["TMP"]?.toDoubleOrNull()?.takeIf { it in -50.0..60.0 }
                HourlyWeather(
                    dateTime = dt,
                    waveHeightM = wav,
                    windSpeedMs = wsd,
                    windDirDeg = vec,
                    skyCode = sky,
                    ptyCode = pty,
                    tempC = tmp
                )
            }.sortedBy { it.dateTime }

            WeatherCache(
                nx = nx,
                ny = ny,
                forecasts = forecasts,
                fetchedAtEpochMs = System.currentTimeMillis(),
                lastError = null
            )
        }
    }

    /**
     * 기상청 중기해상예보 조회 (4~10일 후 해상 파고·날씨)
     */
    suspend fun fetchMidSeaForecast(
        apiKey: String,
        station: TideStation
    ): Result<MidWeatherCache> {
        if (apiKey.isBlank()) return Result.failure(IllegalStateException("기상청 API 키 미입력"))
        val regId = midSeaRegId(station)
        val now = LocalDateTime.now(seoulZone)
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val candidates = buildList {
            if (now.hour >= 18) add(today to "1800")
            if (now.hour >= 6) add(today to "0600")
            add(yesterday to "1800")
            add(yesterday to "0600")
        }

        val encodedKey = encodeServiceKey(apiKey)
        var lastErr: Throwable? = null
        for ((baseDate, hhmm) in candidates) {
            val tmFc = baseDate.format(DateTimeFormatter.BASIC_ISO_DATE) + hhmm
            val url = "https://apis.data.go.kr/1360000/MidFcstInfoService/getMidSeaFcst" +
                "?serviceKey=$encodedKey&pageNo=1&numOfRows=10&dataType=JSON&regId=$regId&tmFc=$tmFc"
            val res = httpGet(url).mapCatching { body ->
                val trimmed = body.trimStart()
                val days = if (trimmed.startsWith("<")) {
                    parseMidSeaXml(trimmed, baseDate)
                } else {
                    val root = json.parseToJsonElement(trimmed).jsonObject
                    checkGatewayError(root)
                    val obj = extractItems(root).firstOrNull()?.jsonObject ?: error("중기예보 데이터 없음")
                    parseMidSeaFromMap(baseDate) { key -> obj.str(key) }
                }
                if (days.isEmpty()) error("중기예보 항목 없음")
                MidWeatherCache(
                    regionCode = regId,
                    days = days,
                    fetchedAtEpochMs = System.currentTimeMillis(),
                    lastError = null
                )
            }
            if (res.isSuccess) return res
            lastErr = res.exceptionOrNull()
        }
        return Result.failure(lastErr ?: IllegalStateException("중기예보 조회 실패"))
    }

    private fun parseMidSeaXml(xml: String, baseDate: LocalDate): List<MidSeaDay> {
        val itemBlock = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1) ?: return emptyList()
        return parseMidSeaFromMap(baseDate) { tag -> xmlTag(itemBlock, tag) }
    }

    private fun parseMidSeaFromMap(baseDate: LocalDate, get: (String) -> String?): List<MidSeaDay> {
        val list = mutableListOf<MidSeaDay>()
        for (d in 3..7) {
            val targetDate = baseDate.plusDays(d.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            val wfAm = get("wf${d}Am")
            val whAAm = get("wh${d}AAm")?.toDoubleOrNull()
            val whBAm = get("wh${d}BAm")?.toDoubleOrNull()
            if (wfAm != null || whAAm != null || whBAm != null) {
                list += MidSeaDay(
                    date = targetDate,
                    period = "오전",
                    waveMinM = whAAm,
                    waveMaxM = whBAm ?: whAAm,
                    skyText = wfAm ?: "구름많음"
                )
            }
            val wfPm = get("wf${d}Pm")
            val whAPm = get("wh${d}APm")?.toDoubleOrNull()
            val whBPm = get("wh${d}BPm")?.toDoubleOrNull()
            if (wfPm != null || whAPm != null || whBPm != null) {
                list += MidSeaDay(
                    date = targetDate,
                    period = "오후",
                    waveMinM = whAPm,
                    waveMaxM = whBPm ?: whAPm,
                    skyText = wfPm ?: "구름많음"
                )
            }
        }
        for (d in 8..10) {
            val targetDate = baseDate.plusDays(d.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            val wf = get("wf$d")
            val whA = get("wh${d}A")?.toDoubleOrNull()
            val whB = get("wh${d}B")?.toDoubleOrNull()
            if (wf != null || whA != null || whB != null) {
                list += MidSeaDay(
                    date = targetDate,
                    period = "종일",
                    waveMinM = whA,
                    waveMaxM = whB ?: whA,
                    skyText = wf ?: "구름많음"
                )
            }
        }
        return list
    }

    /**
     * 기상청 기상특보 조회서비스
     */
    suspend fun fetchWarnings(
        apiKey: String,
        stationCode: String
    ): Result<WarningCache> {
        if (apiKey.isBlank()) return Result.failure(IllegalStateException("기상특보 API 키 미입력"))
        val today = LocalDate.now(seoulZone)
        val yesterday = today.minusDays(1)
        val fromStr = yesterday.format(DateTimeFormatter.BASIC_ISO_DATE)
        val toStr = today.format(DateTimeFormatter.BASIC_ISO_DATE)
        val encodedKey = encodeServiceKey(apiKey)
        val url = "https://apis.data.go.kr/1360000/WthrWrnInfoService/getWthrWrnList" +
            "?ServiceKey=$encodedKey&pageNo=1&numOfRows=30&dataType=JSON" +
            "&fromTmFc=$fromStr&toTmFc=$toStr"

        val station = KhoaStations.findByCode(stationCode)
        val areaKeywords = listOfNotNull(station?.seaRegion, station?.warningAreaKeyword)

        return httpGet(url).mapCatching { body ->
            val root = json.parseToJsonElement(body).jsonObject
            checkGatewayError(root)
            val items = extractItems(root)
            val marineKeywords = listOf("풍랑", "강풍", "태풍", "폭풍해일")
            val matched = items.mapNotNull { el ->
                val title = el.jsonObject.str("title") ?: return@mapNotNull null
                val isMarine = marineKeywords.any { title.contains(it) }
                val isArea = areaKeywords.isEmpty() || areaKeywords.any { title.contains(it) } || title.contains("해상")
                if (isMarine && isArea && !title.contains("해제")) title else null
            }.distinct().take(3)

            WarningCache(
                warnings = matched,
                fetchedAtEpochMs = System.currentTimeMillis(),
                lastError = null
            )
        }
    }

    /**
     * Open-Meteo Marine API (API 키 불필요, 시간별 파고·너울·파주기·해류유속 10일)
     */
    suspend fun fetchOpenMeteoMarine(point: FishingPoint): Result<MarineCache> {
        val url = "https://marine-api.open-meteo.com/v1/marine" +
            "?latitude=${point.lat}&longitude=${point.lon}" +
            "&hourly=wave_height,swell_wave_height,wave_period,ocean_current_velocity" +
            "&timezone=Asia%2FSeoul&forecast_days=10"
        return httpGet(url).mapCatching { body ->
            val root = json.parseToJsonElement(body).jsonObject
            val hourlyObj = root["hourly"]?.jsonObject ?: error("Marine hourly 없음")
            val times = hourlyObj["time"]?.jsonArray.orEmpty()
            val waves = hourlyObj["wave_height"]?.jsonArray.orEmpty()
            val swells = hourlyObj["swell_wave_height"]?.jsonArray.orEmpty()
            val periods = hourlyObj["wave_period"]?.jsonArray.orEmpty()
            val currents = hourlyObj["ocean_current_velocity"]?.jsonArray.orEmpty()

            val list = times.mapIndexedNotNull { idx, tEl ->
                val rawTime = tEl.jsonPrimitive.contentOrNull ?: return@mapIndexedNotNull null
                // "2026-12-10T21:00" -> "202612102100"
                val dt = rawTime.replace("-", "").replace("T", "").replace(":", "")
                if (dt.length < 12) return@mapIndexedNotNull null
                val w = waves.getOrNull(idx)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.takeIf { it in 0.0..30.0 }
                val sw = swells.getOrNull(idx)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.takeIf { it in 0.0..30.0 }
                val pr = periods.getOrNull(idx)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.takeIf { it in 0.0..40.0 }
                val cur = currents.getOrNull(idx)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.takeIf { it in 0.0..10.0 }
                MarineHourly(
                    dateTime = dt.substring(0, 12),
                    waveHeightM = w,
                    swellHeightM = sw,
                    wavePeriodSec = pr,
                    currentVelocityMs = cur
                )
            }
            val maxCur = list.mapNotNull { it.currentVelocityMs }.maxOrNull()
            MarineCache(
                pointId = point.id,
                hourly = list,
                maxCurrentMs = maxCur,
                fetchedAtEpochMs = System.currentTimeMillis(),
                lastError = null
            )
        }
    }

    private fun checkGatewayError(root: JsonObject) {
        val header = root["response"]?.jsonObject?.get("header")?.jsonObject
            ?: root["header"]?.jsonObject
            ?: root["cmmMsgHeader"]?.jsonObject
        if (header != null) {
            val code = header.str("resultCode") ?: header.str("returnReasonCode") ?: "00"
            if (code != "00" && code != "0" && code != "03") {
                val msg = header.str("resultMsg") ?: header.str("errMsg") ?: "API 오류"
                val friendly = when (code) {
                    "22" -> "호출 한도 초과(22)"
                    "30" -> "인증키 오류(30)"
                    "20" -> "API 권한 없음(20)"
                    else -> "$msg($code)"
                }
                error(friendly)
            }
        }
    }

    private fun extractItems(root: JsonObject): List<JsonElement> {
        val bodyObj = root["response"]?.jsonObject?.get("body")?.jsonObject
            ?: root["body"]?.jsonObject
        val itemsEl = bodyObj?.get("items")
        if (itemsEl is JsonObject) {
            val item = itemsEl["item"] ?: return emptyList()
            return when (item) {
                is JsonArray -> item.toList()
                is JsonObject -> listOf(item)
                else -> emptyList()
            }
        }
        if (itemsEl is JsonArray) return itemsEl.toList()

        val legacyData = root["result"]?.jsonObject?.get("data")
        if (legacyData is JsonArray) return legacyData.toList()
        return emptyList()
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    private fun extractHhmm(raw: String): String? {
        val match = Regex("(\\d{2}:\\d{2})").find(raw)
        return match?.groupValues?.get(1)
    }

    companion object {
        fun midSeaRegId(station: TideStation): String = when (station.seaRegion) {
            "남해" -> if (station.lon >= 127.8) "12B20000" else "12B10000"
            "동해" -> if (station.lat < 37.0) "12C10000" else "12C20000"
            "제주" -> "12B10500"
            else -> if (station.lat < 36.2) "12A20000" else "12A30000"
        }

        fun latestKmaBaseDateTime(now: LocalDateTime): Pair<String, String> {
            val baseHours = listOf(2, 5, 8, 11, 14, 17, 20, 23)
            val adjusted = now.minusMinutes(15)
            val h = adjusted.hour
            val chosenHour = baseHours.lastOrNull { it <= h }
            return if (chosenHour != null) {
                val d = adjusted.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)
                val t = String.format("%02d00", chosenHour)
                d to t
            } else {
                val d = adjusted.toLocalDate().minusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)
                d to "2300"
            }
        }
    }
}
