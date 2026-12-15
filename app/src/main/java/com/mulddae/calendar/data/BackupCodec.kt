package com.mulddae.calendar.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 백업 파일 형식 (JSON). API 키는 보안상 포함하지 않습니다. 조과 사진은 휴대폰 사진첩을 가리키는 링크라
 * 다른 기기에서는 열리지 않을 수 있습니다.
 * 버전 필드로 이후 조과 일지 등이 추가돼도 이전 백업을 읽을 수 있게 합니다.
 */
@Serializable
data class BackupFile(
    val format: String = "mulddae-backup",
    val version: Int = 2,
    val exportedAtEpochMs: Long,
    val appVersion: String = "",
    val points: List<FishingPoint>,
    val settings: AppSettings,
    val feedingAlarms: List<FeedingAlarmEntry> = emptyList(),
    val catchLogs: List<CatchLog> = emptyList(),   // v2: 조과 일지 (사진은 휴대폰 사진 링크라 제외)
    val deeperScans: List<DeeperScan> = emptyList() // v2: 디퍼 스캔
)

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(file)

    fun decode(text: String): BackupFile {
        val file = json.decodeFromString<BackupFile>(text)
        require(file.format == "mulddae-backup") { "물때 달력 백업 파일이 아닙니다" }
        require(file.points.isNotEmpty()) { "백업에 포인트가 없습니다" }
        return file
    }
}
