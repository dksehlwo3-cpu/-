package com.mulddae.calendar

import com.mulddae.calendar.data.PublicDataClient
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.domain.CacheMaintenance
import com.mulddae.calendar.domain.EventDays
import com.mulddae.calendar.domain.FeedingTimePlanner
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.MarineWarnings
import com.mulddae.calendar.domain.TideNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class MarineWarningsTest {

    private val tongyeong = KhoaStations.findByCode("DT_0014")!!
    private val busan = KhoaStations.findByCode("DT_0005")!!
    private val pohang = KhoaStations.findByCode("DT_0091")!!
    private val incheon = KhoaStations.findByCode("DT_0001")!!

    private val sampleT6 = """
        o 풍랑주의보 : 남해동부먼바다, 동해남부남쪽먼바다
        o 강풍주의보 : 울릉도.독도, 경상남도(통영, 거제,
          남해)
        o 건조주의보 : 강원도(강릉평지)
    """.trimIndent()

    @Test
    fun `t6 parsing keeps only marine warnings and joins wrapped lines`() {
        val active = MarineWarnings.parseActiveStatus(sampleT6)
        assertEquals(2, active.size)
        assertEquals("풍랑주의보", active[0].kind)
        assertTrue(active[1].areas.contains("남해)"))
    }

    @Test
    fun `no active warnings text yields empty list`() {
        assertTrue(MarineWarnings.parseActiveStatus("o 없음").isEmpty())
        assertTrue(MarineWarnings.parseActiveStatus(null).isEmpty())
    }

    @Test
    fun `south-east sea warning matches Tongyeong and Busan but not Incheon`() {
        val active = MarineWarnings.parseActiveStatus(sampleT6)
        val ty = MarineWarnings.matchForStation(active, tongyeong)
        assertTrue(ty.any { it.startsWith("풍랑주의보") && it.contains("남해동부") })
        assertTrue(ty.any { it.startsWith("강풍주의보") && it.contains("통영") })
        assertTrue(MarineWarnings.matchForStation(active, busan).any { it.startsWith("풍랑주의보") })
        assertTrue(MarineWarnings.matchForStation(active, incheon).isEmpty())
    }

    @Test
    fun `east sea south zone matches Pohang`() {
        val active = MarineWarnings.parseActiveStatus(sampleT6)
        assertTrue(MarineWarnings.matchForStation(active, pohang).any { it.contains("동해남부") })
    }

    @Test
    fun `announcement fallback drops warnings lifted later`() {
        val items = listOf(
            "202612140600" to "[특보] 제12-3호 : 2026.12.14.06:00 / 풍랑주의보 발표(*) 남해 해상",
            "202612141800" to "[특보] 제12-9호 : 2026.12.14.18:00 / 풍랑주의보 해제 남해 해상",
            "202612150500" to "[특보] 제12-11호 : 2026.12.15.05:00 / 강풍주의보 발표 해상"
        )
        val active = MarineWarnings.activeFromAnnouncements(items, listOf("남해동부", "남해", "통영"))
        assertEquals(1, active.size)
        assertTrue(active.first().contains("강풍주의보 발표"))
    }

    @Test
    fun `announcement fallback keeps warning re-issued after a lift`() {
        val items = listOf(
            "202612140600" to "풍랑주의보 발표 해상",
            "202612141800" to "풍랑주의보 해제 해상",
            "202612150300" to "풍랑주의보 발표 해상"
        )
        assertEquals(1, MarineWarnings.activeFromAnnouncements(items, emptyList()).size)
    }
}

class FeedingTimePlannerTest {

    private val sunrise = LocalTime.of(7, 30)
    private val sunset = LocalTime.of(17, 20)

    @Test
    fun `morning picks tide turn closest to sunrise, 30 minutes early`() {
        val ex = listOf(
            TideExtreme("05:10", 20, false),
            TideExtreme("08:40", 280, true),
            TideExtreme("14:50", 40, false)
        )
        val plan = FeedingTimePlanner.plan(ex, sunrise, sunset, isMorning = true)
        assertEquals(LocalTime.of(8, 10), plan.time)
        assertTrue(plan.reasonLabel.contains("만조"))
    }

    @Test
    fun `evening falls back to sunset when no tide in window`() {
        val ex = listOf(TideExtreme("03:00", 20, false), TideExtreme("09:00", 200, true))
        val plan = FeedingTimePlanner.plan(ex, sunrise, sunset, isMorning = false)
        assertEquals(LocalTime.of(16, 50), plan.time)
        assertEquals("일몰 피딩", plan.reasonLabel)
    }

    @Test
    fun `malformed times are ignored`() {
        assertNull(FeedingTimePlanner.parseLocalTime("25:99"))
        assertNull(FeedingTimePlanner.parseLocalTime("0830"))
        assertEquals(LocalTime.of(8, 30), FeedingTimePlanner.parseLocalTime(" 08:30 "))
    }
}

class TideNowTest {

    private fun day(date: String, vararg ex: TideExtreme) = TideDayCache("DT_0014", date, ex.toList(), 0L)

    @Test
    fun `next extreme later today`() {
        val today = day("2026-12-15", TideExtreme("04:00", 10, false), TideExtreme("10:20", 250, true))
        val next = TideNow.next(today, null, LocalDateTime.of(2026, 12, 15, 9, 0))!!
        assertEquals("10:20", next.extreme.time)
        assertEquals("다음 만조 10:20", next.label())
        assertEquals("1시간 20분 후", TideNow.untilLabel(LocalTime.of(10, 20), LocalDateTime.of(2026, 12, 15, 9, 0), false))
    }

    @Test
    fun `rolls over to tomorrow after last extreme`() {
        val today = day("2026-12-15", TideExtreme("04:00", 10, false))
        val tomorrow = day("2026-12-16", TideExtreme("05:30", 12, false), TideExtreme("11:40", 240, true))
        val next = TideNow.next(today, tomorrow, LocalDateTime.of(2026, 12, 15, 23, 0))!!
        assertTrue(next.isTomorrow)
        assertEquals("05:30", next.extreme.time)
        assertEquals("6시간 30분 후", TideNow.untilLabel(LocalTime.of(5, 30), LocalDateTime.of(2026, 12, 15, 23, 0), true))
    }

    @Test
    fun `no data returns null`() {
        assertNull(TideNow.next(null, null, LocalDateTime.of(2026, 12, 15, 9, 0)))
    }
}

class EventDaysTest {

    private val seoul = ZoneId.of("Asia/Seoul")
    private val winStart = LocalDate.of(2026, 11, 24)
    private val winEnd = LocalDate.of(2027, 1, 7)

    private fun utcMidnight(d: LocalDate) = d.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()

    @Test
    fun `three-day all-day trip spans three dates`() {
        val begin = utcMidnight(LocalDate.of(2026, 12, 19))
        val end = utcMidnight(LocalDate.of(2026, 12, 22)) // 종료는 미포함
        val days = EventDays.datesFor(begin, end, true, seoul, winStart, winEnd)
        assertEquals(listOf(19, 20, 21), days.map { it.dayOfMonth })
    }

    @Test
    fun `timed event ending exactly at midnight stays on one day`() {
        val begin = LocalDate.of(2026, 12, 19).atTime(20, 0).atZone(seoul).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 20).atStartOfDay(seoul).toInstant().toEpochMilli()
        assertEquals(listOf(LocalDate.of(2026, 12, 19)), EventDays.datesFor(begin, end, false, seoul, winStart, winEnd))
    }

    @Test
    fun `overnight fishing trip shows on both days`() {
        val begin = LocalDate.of(2026, 12, 19).atTime(22, 0).atZone(seoul).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 20).atTime(6, 0).atZone(seoul).toInstant().toEpochMilli()
        assertEquals(2, EventDays.datesFor(begin, end, false, seoul, winStart, winEnd).size)
    }

    @Test
    fun `dates are clipped to the query window`() {
        val begin = utcMidnight(LocalDate.of(2026, 11, 1))
        val end = utcMidnight(LocalDate.of(2026, 11, 30))
        val days = EventDays.datesFor(begin, end, true, seoul, winStart, winEnd)
        assertEquals(LocalDate.of(2026, 11, 24), days.first())
        assertEquals(LocalDate.of(2026, 11, 29), days.last())
    }
}

class CacheMaintenanceTest {

    @Test
    fun `only tide keys older than the keep window are pruned`() {
        val today = LocalDate.of(2026, 12, 15)
        val keys = listOf(
            "tide_DT_0014_2026-10-01",
            "tide_DT_0014_2026-11-10",
            "tide_DT_0014_2026-12-20",
            "weather_93_70",
            "app_settings_v3",
            "tide_DT_0014_broken"
        )
        assertEquals(listOf("tide_DT_0014_2026-10-01"), CacheMaintenance.staleTideKeys(keys, today))
        assertNull(CacheMaintenance.tideKeyDate("tide_DT_0014_broken"))
    }
}

class KmaBaseTimeTest {

    @Test
    fun `base time steps back while the latest forecast is not yet published`() {
        assertEquals("20261214" to "2300", PublicDataClient.latestKmaBaseDateTime(LocalDateTime.of(2026, 12, 15, 1, 0)))
        assertEquals("20261214" to "2300", PublicDataClient.latestKmaBaseDateTime(LocalDateTime.of(2026, 12, 15, 2, 10)))
        assertEquals("20261215" to "0200", PublicDataClient.latestKmaBaseDateTime(LocalDateTime.of(2026, 12, 15, 2, 20)))
        assertEquals("20261215" to "2300", PublicDataClient.latestKmaBaseDateTime(LocalDateTime.of(2026, 12, 15, 23, 59)))
    }

    @Test
    fun `mid-sea region follows station sea area`() {
        assertEquals("12B20000", PublicDataClient.midSeaRegId(KhoaStations.findByCode("DT_0014")!!))
        assertEquals("12C10000", PublicDataClient.midSeaRegId(KhoaStations.findByCode("DT_0091")!!))
        assertEquals("12A30000", PublicDataClient.midSeaRegId(KhoaStations.findByCode("DT_0001")!!))
    }
}
