package com.mulddae.calendar.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val buildNumber: Int,
    val pageUrl: String,
    val apkUrl: String?
)

/**
 * GitHub Release(자동 빌드)의 최신 버전을 확인합니다.
 * versionCode = 100 + GitHub 실행 번호 규칙이므로, 릴리스 태그 "build-N"의 N과 비교합니다.
 * 저장소가 비공개이면 GitHub API가 404를 주므로 조용히 '업데이트 없음'으로 처리합니다.
 */
object UpdateChecker {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchLatest(repo: String, currentVersionCode: Int): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "mulddae-calendar")
            }
            try {
                if (conn.responseCode == 404) return@runCatching null
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseRelease(body, currentVersionCode)
            } finally {
                conn.disconnect()
            }
        }
    }

    /** 순수 파싱 함수 (단위 테스트 대상): 현재보다 새 빌드면 UpdateInfo, 아니면 null */
    fun parseRelease(body: String, currentVersionCode: Int): UpdateInfo? {
        val root = json.parseToJsonElement(body).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val build = Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val currentBuild = currentVersionCode - 100
        if (build <= currentBuild) return null
        val page = root["html_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val apk = runCatching {
            root["assets"]?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { (it["name"]?.jsonPrimitive?.contentOrNull ?: "").endsWith(".apk") }
                ?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return UpdateInfo(buildNumber = build, pageUrl = page, apkUrl = apk)
    }
}
