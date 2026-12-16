package com.mulddae.calendar.data

import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.KmaGridConverter
import com.mulddae.calendar.domain.MulddaeMode
import kotlinx.serialization.Serializable

@Serializable
enum class PointMulddaePref {
    AUTO,
    WEST_7,
    SOUTH_EAST_8
}

@Serializable
enum class PointCurrentPref(val label: String) {
    AUTO("자동 판별"),
    WEAK("약함·내만"),
    NORMAL("보통"),
    STRONG("빠름·외해")
}

enum class CurrentStrength(val label: String) {
    WEAK("약조류·내만"),
    NORMAL("보통조류"),
    STRONG("강조류·외해")
}

@Serializable
enum class GlobalMulddaePref {
    POINT_AUTO,
    FORCE_WEST_7,
    FORCE_SOUTH_EAST_8
}

@Serializable
data class FishingPoint(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val stationCode: String,
    val stationName: String,
    val nx: Int,
    val ny: Int,
    val mulddaePref: PointMulddaePref = PointMulddaePref.AUTO,
    val currentPref: PointCurrentPref = PointCurrentPref.AUTO
) {
    fun resolveCurrentStrength(marine: MarineCache?): CurrentStrength = when (currentPref) {
        PointCurrentPref.WEAK -> CurrentStrength.WEAK
        PointCurrentPref.NORMAL -> CurrentStrength.NORMAL
        PointCurrentPref.STRONG -> CurrentStrength.STRONG
        PointCurrentPref.AUTO -> {
            val maxCur = marine?.maxCurrentMs
            when {
                // 뚜렷한 외해/내만 해역 좌표는 광역 해류가 약하게 잡혀도 지형 특성을 우선 반영
                name.contains("영일만") || lon >= 129.15 -> CurrentStrength.WEAK
                name.contains("홍도") || name.contains("생도") || name.contains("사량도(남쪽)") -> CurrentStrength.STRONG
                // 남해 먼바다·외해 도서 (위도 34.72 미만 남해 외해)
                lat < 34.72 && lon in 126.85..129.15 -> CurrentStrength.STRONG
                // 서해 외해 도서 (어청도·격렬비열도 등 경도 126.25 미만)
                lat >= 35.0 && lon < 126.25 -> CurrentStrength.STRONG
                // 남해 내만 깊숙한 곳 (진해만·사천만·광양만 등)
                lat >= 34.92 && lon in 127.6..128.75 -> CurrentStrength.WEAK
                maxCur != null && maxCur < 0.30 -> CurrentStrength.WEAK
                maxCur != null && maxCur <= 0.65 -> CurrentStrength.NORMAL
                maxCur != null -> CurrentStrength.STRONG
                else -> CurrentStrength.NORMAL
            }
        }
    }

    fun isEastSea(): Boolean = name.contains("영일만") || lon >= 129.2
    fun resolveMulddaeMode(globalPref: GlobalMulddaePref): MulddaeMode = when (globalPref) {
        GlobalMulddaePref.FORCE_WEST_7 -> MulddaeMode.WEST_7
        GlobalMulddaePref.FORCE_SOUTH_EAST_8 -> MulddaeMode.SOUTH_EAST_8
        GlobalMulddaePref.POINT_AUTO -> when (mulddaePref) {
            PointMulddaePref.WEST_7 -> MulddaeMode.WEST_7
            PointMulddaePref.SOUTH_EAST_8 -> MulddaeMode.SOUTH_EAST_8
            PointMulddaePref.AUTO -> KhoaStations.inferMulddaeMode(lat, lon)
        }
    }

    fun catchReportKeyword(): String = when {
        name.contains("사량도") -> "사량도"
        name.contains("홍도") -> "홍도 선상"
        name.contains("지심도") -> "지심도"
        name.contains("생도") -> "부산 생도"
        name.contains("영일만") -> "영일만 선상"
        else -> name
    }

    companion object {
        fun create(
            id: String,
            name: String,
            lat: Double,
            lon: Double,
            stationCodeOverride: String? = null,
            mulddaePref: PointMulddaePref = PointMulddaePref.AUTO,
            currentPref: PointCurrentPref = PointCurrentPref.AUTO
        ): FishingPoint {
            val station = stationCodeOverride?.let { KhoaStations.findByCode(it) }
                ?: KhoaStations.findNearest(lat, lon)
            val grid = KmaGridConverter.toGrid(lat, lon)
            return FishingPoint(
                id = id,
                name = name,
                lat = lat,
                lon = lon,
                stationCode = station.code,
                stationName = station.name,
                nx = grid.nx,
                ny = grid.ny,
                mulddaePref = mulddaePref,
                currentPref = currentPref
            )
        }

        fun defaults(): List<FishingPoint> = listOf(
            create(
                id = "saryang_neungyang",
                name = "사량도(능양항 앞)",
                lat = 34.8190,
                lon = 128.2210,
                stationCodeOverride = "DT_0014"
            ),
            create(
                id = "saryang_south",
                name = "사량도(남쪽)",
                lat = 34.8140,
                lon = 128.1980,
                stationCodeOverride = "DT_0014"
            ),
            create(
                id = "hongdo_12km",
                name = "홍도 남동 12km",
                lat = 34.4590,
                lon = 128.8255,
                stationCodeOverride = "DT_0029"
            ),
            create(
                id = "jisimdo_west",
                name = "지심도 서쪽",
                lat = 34.9470,
                lon = 128.7450,
                stationCodeOverride = "DT_0029"
            ),
            create(
                id = "saengdo",
                name = "생도",
                lat = 35.0350,
                lon = 129.0920,
                stationCodeOverride = "DT_0005"
            ),
            create(
                id = "yeongilman_3km",
                name = "영일만항 3km",
                lat = 36.0980,
                lon = 129.4650,
                stationCodeOverride = "DT_0091"
            )
        )
    }
}

@Serializable
data class TideExtreme(
    val time: String, // "HH:mm"
    val levelCm: Int,
    val isHigh: Boolean
)

@Serializable
data class TideDayCache(
    val stationCode: String,
    val date: String, // "yyyy-MM-dd"
    val extremes: List<TideExtreme>,
    val fetchedAtEpochMs: Long
)

@Serializable
data class WaterTempCache(
    val stationCode: String,
    val waterTempC: Double?,
    val observedAt: String?,
    val fetchedAtEpochMs: Long
)

@Serializable
data class HourlyWeather(
    val dateTime: String, // "yyyyMMddHHmm"
    val waveHeightM: Double?, // WAV
    val windSpeedMs: Double?, // WSD
    val windDirDeg: Int?,     // VEC
    val skyCode: Int?,        // SKY: 1 맑음, 3 구름많음, 4 흐림
    val ptyCode: Int?,        // PTY: 0 없음, 1 비, 2 비/눈, 3 눈, 4 소나기
    val tempC: Double?        // TMP
) {
    fun windDirText(): String {
        val d = windDirDeg ?: return "-"
        val dirs = listOf("북", "북동", "동", "남동", "남", "남서", "서", "북서")
        val idx = (((d + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        return dirs[idx]
    }

    fun skyText(): String = when (ptyCode) {
        1 -> "비"
        2 -> "비/눈"
        3 -> "눈"
        4 -> "소나기"
        else -> when (skyCode) {
            1 -> "맑음"
            3 -> "구름많음"
            4 -> "흐림"
            else -> "맑음"
        }
    }
}

@Serializable
data class WeatherCache(
    val nx: Int,
    val ny: Int,
    val forecasts: List<HourlyWeather>,
    val fetchedAtEpochMs: Long,
    val lastError: String? = null
)

@Serializable
data class MidSeaDay(
    val date: String, // "yyyy-MM-dd"
    val period: String, // "오전", "오후", "종일"
    val waveMinM: Double?,
    val waveMaxM: Double?,
    val skyText: String
)

@Serializable
data class MidWeatherCache(
    val regionCode: String,
    val days: List<MidSeaDay>,
    val fetchedAtEpochMs: Long,
    val lastError: String? = null
)

@Serializable
data class WarningCache(
    val warnings: List<String>,
    val fetchedAtEpochMs: Long,
    val lastError: String? = null,
    val preliminary: List<String> = emptyList() // 예비특보 (출조불가 판정에는 쓰지 않고 안내만)
)

/** Open-Meteo 시간별 날씨 (4~10일 구간을 시간 단위로 채우기 위함) */
@Serializable
data class ExtHourly(
    val dateTime: String, // "yyyyMMddHHmm"
    val tempC: Double? = null,
    val precipProb: Int? = null,
    val precipMm: Double? = null,
    val weatherCode: Int? = null,
    val windMs: Double? = null,
    val windDirDeg: Int? = null,
    val gustMs: Double? = null,
    val pressureHpa: Double? = null,
    val windSpreadMs: Double? = null // 예보 모델 간 풍속 차이 (클수록 불확실)
)

@Serializable
data class ExtendedForecastCache(
    val pointId: String,
    val hourly: List<ExtHourly>,
    val fetchedAtEpochMs: Long,
    val lastError: String? = null
)

@Serializable
data class FeedingAlarmEntry(
    val key: String, // "${date}_${isMorning}"
    val date: String,
    val pointName: String,
    val isMorning: Boolean,
    val triggerAtEpochMs: Long,
    val message: String,
    val title: String = "" // 재부팅 후 재등록 시 알림 제목 복원용 (구버전 데이터는 빈 값)
)

@Serializable
data class AppSettings(
    val selectedPointId: String = "saryang_neungyang",
    val globalMulddaePref: GlobalMulddaePref = GlobalMulddaePref.POINT_AUTO,
    val weekStartSunday: Boolean = true,
    val refreshIntervalHours: Int = 0, // 0 = 앱 열 때만 갱신 (배터리 절약)
    val selectedCalendarIds: Set<Long> = emptySet(),
    val widgetDisplayMonth: String = "",
    val writeCalendarId: Long = -1L, // 출조 일정을 저장할 캘린더 (-1 = 자동: 삼성 계정 캘린더 우선)
    val fishingStyle: String = "BOAT_RAFT", // 추천 조건 기억 (FishingStyle 이름)
    val timeWindow: String = "DAY",         // 추천 조건 기억 (TimeWindow 이름)
    val seaMapOverlay: Boolean = true,      // 지도에 바다지도(등대·부표) 겹치기
    val targetSpecies: String = "ALL",      // 추천 타깃 어종 계열 (TargetSpeciesGroup 이름)
    val widgetTapQuickAdd: Boolean = true   // 대형 위젯 날짜 클릭 시 바로 일정 등록
)

data class CalendarEventItem(
    val id: Long,
    val calendarId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val isRecurring: Boolean = false
)

@Serializable
data class MarineHourly(
    val dateTime: String, // "yyyyMMddHHmm"
    val waveHeightM: Double?,
    val swellHeightM: Double?,
    val wavePeriodSec: Double?,
    val currentVelocityMs: Double?,
    val seaSurfaceTempC: Double? = null
)

@Serializable
data class MarineCache(
    val pointId: String,
    val hourly: List<MarineHourly>,
    val maxCurrentMs: Double?,
    val fetchedAtEpochMs: Long,
    val lastError: String? = null
)
