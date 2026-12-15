package com.mulddae.calendar.data

import kotlinx.serialization.Serializable

/** 잡은 어종 한 줄 */
@Serializable
data class CatchItem(
    val species: String,
    val count: Int = 1,
    val maxSizeCm: Double? = null
)

/** 조과 기록 시점의 바다 조건 (저장 순간 자동으로 채움) */
@Serializable
data class ConditionSnapshot(
    val mulddaeName: String = "",
    val mulddaeIndex: Int = -1,
    val lunarDay: Int = 0,
    val moonEmoji: String = "",
    val tidePhase: String = "UNKNOWN", // TidePhase 이름
    val minutesFromExtreme: Int? = null, // 가장 가까운 간·만조와의 차이(분, 음수=전)
    val nearestExtreme: String? = null, // "만조 09:10"
    val waterTempC: Double? = null,
    val waveM: Double? = null,
    val windMs: Double? = null,
    val windDir: String? = null,
    val pressureHpa: Double? = null,
    val sky: String? = null
)

/** 조과 일지 한 건 */
@Serializable
data class CatchLog(
    val id: String,
    val epochMs: Long,
    val pointId: String? = null,
    val placeName: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val style: String = "BOAT_RAFT", // FishingStyle 이름
    val items: List<CatchItem> = emptyList(),
    val bait: String = "",
    val memo: String = "",
    val photoUris: List<String> = emptyList(),
    val snapshot: ConditionSnapshot = ConditionSnapshot(),
    val deeperScanId: String? = null,
    val depthNote: String? = null
) {
    val totalCount: Int get() = items.sumOf { it.count }
}

/** 디퍼 수심 측정점 */
@Serializable
data class DepthSample(val lat: Double, val lon: Double, val depth: Double)

/** 디퍼 스캔 1회 (CSV 가져오기 결과, 측정점은 지도용으로 줄여서 보관) */
@Serializable
data class DeeperScan(
    val id: String,
    val name: String,
    val importedAtEpochMs: Long,
    val startEpochMs: Long? = null,
    val endEpochMs: Long? = null,
    val totalPoints: Int,
    val minDepth: Double,
    val maxDepth: Double,
    val avgDepth: Double,
    val centerLat: Double,
    val centerLon: Double,
    val avgTempC: Double? = null,
    val samples: List<DepthSample>
)
