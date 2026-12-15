package com.mulddae.calendar.domain

import com.mulddae.calendar.data.DeeperScan
import com.mulddae.calendar.data.DepthSample
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Fish Deeper 앱/웹에서 내보낸 수심 CSV 파서 (순수 로직, 단위 테스트 대상).
 * 공식 안내 기준 열: 위도, 경도, 수심(m), 시각, (수온). 헤더 유무·구분자(, ; 탭)·열 순서가 달라도
 * 헤더 이름(lat/lon/depth/time/temp, 한글 포함)으로 찾고, 헤더가 없으면 위도·경도·수심 순으로 봅니다.
 */
object DeeperCsv {

    data class RawPoint(
        val lat: Double,
        val lon: Double,
        val depth: Double,
        val epochMs: Long? = null,
        val tempC: Double? = null
    )

    data class Parsed(val points: List<RawPoint>, val skippedLines: Int)

    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    fun parse(text: String): Parsed {
        val lines = text.replace("﻿", "").lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return Parsed(emptyList(), 0)
        val delimiter = listOf(',', ';', '\t').maxByOrNull { d -> lines.take(5).sumOf { l -> l.count { it == d } } } ?: ','

        fun split(line: String) = line.split(delimiter).map { it.trim().trim('"') }

        val first = split(lines.first())
        val hasHeader = first.any { cell -> cell.any { it.isLetter() } && cell.toDoubleOrNull() == null }
        var latIdx = 0
        var lonIdx = 1
        var depthIdx = 2
        var timeIdx = -1
        var tempIdx = -1
        if (hasHeader) {
            val h = first.map { it.lowercase() }
            fun find(vararg keys: String) = h.indexOfFirst { cell -> keys.any { cell.contains(it) } }
            latIdx = find("lat", "위도")
            lonIdx = find("lon", "lng", "경도")
            depthIdx = find("depth", "수심", "깊이")
            timeIdx = find("time", "date", "시각", "시간")
            tempIdx = find("temp", "수온", "온도")
            if (latIdx < 0 || lonIdx < 0 || depthIdx < 0) {
                // 헤더는 있는데 이름을 모르면 기본 순서로
                latIdx = 0; lonIdx = 1; depthIdx = 2
            }
        } else {
            // 헤더 없음: 위도, 경도, 수심, (시각), (수온)
            timeIdx = if (first.size > 3) 3 else -1
            tempIdx = if (first.size > 4) 4 else -1
        }

        val out = ArrayList<RawPoint>(lines.size)
        var skipped = 0
        lines.drop(if (hasHeader) 1 else 0).forEach { line ->
            val c = split(line)
            val lat = c.getOrNull(latIdx)?.toDoubleOrNull()
            val lon = c.getOrNull(lonIdx)?.toDoubleOrNull()
            val depthRaw = c.getOrNull(depthIdx)?.toDoubleOrNull()
            if (lat == null || lon == null || depthRaw == null ||
                lat !in -90.0..90.0 || lon !in -180.0..180.0 || (lat == 0.0 && lon == 0.0)
            ) {
                skipped++
                return@forEach
            }
            val depth = abs(depthRaw)
            if (depth > 300.0) {
                skipped++
                return@forEach
            }
            out += RawPoint(
                lat = lat,
                lon = lon,
                depth = depth,
                epochMs = if (timeIdx >= 0) c.getOrNull(timeIdx)?.let { parseTime(it) } else null,
                tempC = if (tempIdx >= 0) c.getOrNull(tempIdx)?.toDoubleOrNull()?.takeIf { it in -5.0..40.0 } else null
            )
        }
        return Parsed(out, skipped)
    }

    fun parseTime(raw: String): Long? {
        val t = raw.trim()
        t.toDoubleOrNull()?.let { n ->
            return when {
                n > 1e12 -> n.toLong()          // epoch ms
                n > 1e9 -> (n * 1000).toLong()  // epoch s
                else -> null
            }
        }
        runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        runCatching { return java.time.Instant.parse(t).toEpochMilli() }
        val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy.MM.dd HH:mm:ss")
        for (p in patterns) {
            runCatching {
                return LocalDateTime.parse(t.take(p.replace("'", "").length), DateTimeFormatter.ofPattern(p))
                    .atZone(seoul).toInstant().toEpochMilli()
            }
        }
        return null
    }

    /** 스캔 요약 + 지도용 측정점 줄이기(최대 maxSamples개) */
    fun summarize(id: String, name: String, parsed: Parsed, nowEpochMs: Long, maxSamples: Int = 1500): DeeperScan? {
        val pts = parsed.points
        if (pts.size < 3) return null
        val stride = ((pts.size + maxSamples - 1) / maxSamples).coerceAtLeast(1)
        val samples = pts.filterIndexed { i, _ -> i % stride == 0 }.map { DepthSample(it.lat, it.lon, round1(it.depth)) }
        val times = pts.mapNotNull { it.epochMs }
        val temps = pts.mapNotNull { it.tempC }
        return DeeperScan(
            id = id,
            name = name,
            importedAtEpochMs = nowEpochMs,
            startEpochMs = times.minOrNull(),
            endEpochMs = times.maxOrNull(),
            totalPoints = pts.size,
            minDepth = round1(pts.minOf { it.depth }),
            maxDepth = round1(pts.maxOf { it.depth }),
            avgDepth = round1(pts.sumOf { it.depth } / pts.size),
            centerLat = pts.sumOf { it.lat } / pts.size,
            centerLon = pts.sumOf { it.lon } / pts.size,
            avgTempC = if (temps.isEmpty()) null else round1(temps.average()),
            samples = samples
        )
    }

    private fun round1(v: Double) = Math.round(v * 10.0) / 10.0
}

/** 수심 지도 분석: 급경사(드롭오프) 찾기 */
object DepthAnalysis {

    data class DropOff(
        val lat: Double,
        val lon: Double,
        val shallow: Double,
        val deep: Double,
        val distanceM: Double
    ) {
        val diff: Double get() = deep - shallow
        val slopePct: Int get() = ((diff / distanceM.coerceAtLeast(1.0)) * 100).toInt()
    }

    /**
     * 측정점을 cellM 격자로 묶어 평균 수심을 구한 뒤, 이웃 칸과의 수심 차가 큰 곳을 급경사로 봅니다.
     * 수심 차 minDiff(m) 이상만, 서로 cellM*3 이상 떨어진 상위 top개.
     */
    fun dropOffs(samples: List<DepthSample>, cellM: Double = 15.0, minDiff: Double = 1.5, top: Int = 3): List<DropOff> {
        if (samples.size < 10) return emptyList()
        val lat0 = samples.map { it.lat }.average()
        val mPerLat = 111_320.0
        val mPerLon = 111_320.0 * cos(Math.toRadians(lat0))
        val minLat = samples.minOf { it.lat }
        val minLon = samples.minOf { it.lon }
        data class Cell(val x: Int, val y: Int)
        val cells = samples.groupBy {
            Cell(floor((it.lon - minLon) * mPerLon / cellM).toInt(), floor((it.lat - minLat) * mPerLat / cellM).toInt())
        }.mapValues { (_, v) -> v.map { it.depth }.average() }

        val candidates = mutableListOf<DropOff>()
        for ((cell, depth) in cells) {
            for (dx in -1..1) for (dy in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nd = cells[Cell(cell.x + dx, cell.y + dy)] ?: continue
                if (nd - depth >= minDiff) {
                    val dist = cellM * sqrt((dx * dx + dy * dy).toDouble())
                    val lat = minLat + (cell.y + 0.5 + dy / 2.0) * cellM / mPerLat
                    val lon = minLon + (cell.x + 0.5 + dx / 2.0) * cellM / mPerLon
                    candidates += DropOff(lat, lon, depth, nd, dist)
                }
            }
        }
        val picked = mutableListOf<DropOff>()
        for (c in candidates.sortedByDescending { it.diff / it.distanceM }) {
            val farEnough = picked.all { p ->
                KhoaStations.haversineKm(p.lat, p.lon, c.lat, c.lon) * 1000 >= cellM * 3
            }
            if (farEnough) picked += c
            if (picked.size >= top) break
        }
        return picked
    }
}
