package com.mulddae.calendar

import com.mulddae.calendar.data.CatchItem
import com.mulddae.calendar.data.CatchLog
import com.mulddae.calendar.data.ConditionSnapshot
import com.mulddae.calendar.data.DepthSample
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.domain.CatchAnalysis
import com.mulddae.calendar.domain.DeeperCsv
import com.mulddae.calendar.domain.DepthAnalysis
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.SnapshotBuilder
import com.mulddae.calendar.domain.TideCurve
import com.mulddae.calendar.domain.TidePhase
import com.mulddae.calendar.domain.TidePhases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TidePhaseTest {

    private val pts = TideCurve.points(
        null,
        TideDayCache("S", "2026-12-20", listOf(
            TideExtreme("03:00", 30, false), TideExtreme("09:00", 270, true),
            TideExtreme("15:00", 40, false), TideExtreme("21:00", 250, true)
        ), 0L),
        null
    )

    @Test
    fun `phases between extremes`() {
        assertEquals(TidePhase.LOW_SLACK, TidePhases.phaseAt(pts, 3 * 60 + 20))
        assertEquals(TidePhase.FLOOD_EARLY, TidePhases.phaseAt(pts, 4 * 60 + 30))
        assertEquals(TidePhase.FLOOD_MID, TidePhases.phaseAt(pts, 6 * 60))
        assertEquals(TidePhase.FLOOD_LATE, TidePhases.phaseAt(pts, 8 * 60))
        assertEquals(TidePhase.HIGH_SLACK, TidePhases.phaseAt(pts, 9 * 60 + 25))
        assertEquals(TidePhase.EBB_MID, TidePhases.phaseAt(pts, 12 * 60))
        assertEquals(TidePhase.UNKNOWN, TidePhases.phaseAt(emptyList(), 600))
    }

    @Test
    fun `nearest extreme label and offset`() {
        val (off, label) = TidePhases.nearestExtreme(pts, 8 * 60 + 40)!!
        assertEquals(-20, off)
        assertEquals("만조 09:00", label)
    }

    @Test
    fun `snapshot fills tide phase without weather`() {
        val today = TideDayCache("S", "2026-12-20", listOf(TideExtreme("03:00", 30, false), TideExtreme("09:00", 270, true)), 0L)
        val snap = SnapshotBuilder.tideAndWeather(LocalDateTime.of(2026, 12, 20, 6, 0), null, today, null, null, null, null)
        assertEquals("FLOOD_MID", snap.tidePhase)
        assertNull(snap.windMs)
    }
}

class CatchAnalysisTest {

    private fun log(id: String, hour: Int, idx: Int, phase: String, n: Int, species: String = "감성돔", temp: Double? = 14.0) = CatchLog(
        id = id,
        epochMs = LocalDateTime.of(2026, 12, 1, hour, 0).atZone(ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli(),
        pointId = "p1",
        placeName = "사량도",
        style = "ROCK_BREAKWATER",
        items = listOf(CatchItem(species, n, 35.0 + n)),
        snapshot = ConditionSnapshot(mulddaeName = "${idx + 1}물", mulddaeIndex = idx, tidePhase = phase, waterTempC = temp)
    )

    private val logs = listOf(
        log("a", 6, 6, "FLOOD_MID", 2),
        log("b", 7, 7, "FLOOD_MID", 1),
        log("c", 15, 12, "EBB_EARLY", 1),
        log("d", 20, 3, "FLOOD_EARLY", 3, species = "볼락", temp = 12.0)
    )

    @Test
    fun `species patterns aggregate counts phases and sizes`() {
        val p = CatchAnalysis.patterns(logs)
        assertEquals("감성돔", p[0].species)
        assertEquals(4, p[0].total)
        assertEquals(3, p[0].trips)
        assertEquals("들물 중반" to 2, p[0].topPhases.first())
        assertEquals(37.0, p[0].bestSizeCm!!, 1e-9)
        assertEquals("06~09시", p[0].bestHours)
        assertEquals("볼락", p[1].species)
    }

    @Test
    fun `personal bonus needs two logs and similar mulddae`() {
        val (bonus, why) = CatchAnalysis.personalBonus(logs, "p1", "사량도", FishingStyle.ROCK_BREAKWATER, 7)
        assertTrue(bonus in 2..8)
        assertTrue(why!!.contains("비슷한 물때"))
        assertEquals(0, CatchAnalysis.personalBonus(logs, "p1", "사량도", FishingStyle.BOAT_RAFT, 7).first)
        assertEquals(0, CatchAnalysis.personalBonus(logs.take(1), "p1", "사량도", FishingStyle.ROCK_BREAKWATER, 6).first)
    }
}

class DeeperCsvTest {

    @Test
    fun `header csv with named columns and iso time`() {
        val csv = """
            latitude,longitude,depth,timestamp,water_temp
            34.81900,128.22100,12.4,2026-12-14T06:30:00+09:00,14.1
            34.81910,128.22110,13.0,2026-12-14T06:30:05+09:00,14.0
            34.81920,128.22120,15.6,2026-12-14T06:30:10+09:00,13.9
            bad,line,here
        """.trimIndent()
        val p = DeeperCsv.parse(csv)
        assertEquals(3, p.points.size)
        assertEquals(1, p.skippedLines)
        assertEquals(15.6, p.points[2].depth, 1e-9)
        assertTrue(p.points[0].epochMs != null)
        val scan = DeeperCsv.summarize("s1", "테스트", p, 0L)!!
        assertEquals(12.4, scan.minDepth, 1e-9)
        assertEquals(15.6, scan.maxDepth, 1e-9)
        assertEquals(14.0, scan.avgTempC!!, 1e-9)
    }

    @Test
    fun `headerless semicolon csv uses lat lon depth order and epoch seconds`() {
        val csv = "34.8;128.2;10.5;1765676400\n34.8001;128.2001;-11.0;1765676405\n34.8002;128.2002;12.0;1765676410"
        val p = DeeperCsv.parse(csv)
        assertEquals(3, p.points.size)
        assertEquals(11.0, p.points[1].depth, 1e-9) // 음수 수심은 절댓값
        assertEquals(1765676400000L, p.points[0].epochMs)
    }

    @Test
    fun `korean headers in different order`() {
        val csv = "시간,수심,경도,위도\n2026-12-14 06:30:00,8.0,128.2,34.8\n2026-12-14 06:30:05,9.0,128.2001,34.8001\n2026-12-14 06:30:10,9.5,128.2002,34.8002"
        val p = DeeperCsv.parse(csv)
        assertEquals(3, p.points.size)
        assertEquals(34.8, p.points[0].lat, 1e-9)
        assertEquals(8.0, p.points[0].depth, 1e-9)
    }

    @Test
    fun `too few points gives no scan`() {
        assertNull(DeeperCsv.summarize("x", "x", DeeperCsv.parse("34.8,128.2,10"), 0L))
    }

    @Test
    fun `drop-off is found at a steep edge`() {
        // 동쪽으로 갈수록 5m → 15m 로 급하게 깊어지는 가상 스캔
        val samples = mutableListOf<DepthSample>()
        for (i in 0 until 12) for (j in 0 until 6) {
            val lat = 34.8 + j * 0.0001
            val lon = 128.2 + i * 0.00012
            samples += DepthSample(lat, lon, if (i < 6) 5.0 else 15.0)
        }
        val d = DepthAnalysis.dropOffs(samples)
        assertTrue(d.isNotEmpty())
        assertTrue(d.first().diff >= 9.0)
        assertTrue(d.first().lon in 128.2005..128.2009)
    }
}

class CrashReportTest {

    @Test
    fun `report shows root cause and app frames first`() {
        val inner = IllegalStateException("tide cache broken")
        val outer = RuntimeException("wrapper", inner)
        val text = com.mulddae.calendar.domain.CrashReport.format(outer, "1.2.0", "2026-12-16 21:40:00", "main")
        assertTrue(text.contains("■ 원인"))
        assertTrue(text.contains("java.lang.IllegalStateException: tide cache broken"))
        assertTrue(text.contains("■ 앱 코드 위치"))
        assertTrue(text.contains("CrashReportTest"))
        assertEquals(inner, com.mulddae.calendar.domain.CrashReport.rootCause(outer))
    }
}
