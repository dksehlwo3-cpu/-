package com.mulddae.calendar

import com.mulddae.calendar.data.ExtHourly
import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.OpenMeteoParser
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.data.UpdateChecker
import com.mulddae.calendar.domain.DayFishingEval
import com.mulddae.calendar.domain.DayOutlook
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.FishingWindowFinder
import com.mulddae.calendar.domain.ForecastConfidence
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.MarineWarnings
import com.mulddae.calendar.domain.TideCurve
import com.mulddae.calendar.domain.TimeWindow
import com.mulddae.calendar.domain.WeatherCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class OpenMeteoParserTest {

    private val forecastJson = """
        {"latitude":34.8,"longitude":128.2,"hourly_units":{"time":"iso8601"},
         "hourly":{"time":["2026-12-20T06:00","2026-12-20T07:00","2026-12-20T08:00"],
           "temperature_2m":[3.2,4.0,null],
           "precipitation_probability":[10,70,null],
           "precipitation":[0.0,1.4,0.0],
           "weather_code":[1,61,3],
           "wind_speed_10m":[3.5,6.1,12.0],
           "wind_direction_10m":[320,315,-10],
           "wind_gusts_10m":[6.0,9.5,18.0],
           "pressure_msl":[1024.1,1023.0,1021.5]}}
    """.trimIndent()

    @Test
    fun `hourly forecast is parsed into basic datetime keys`() {
        val c = OpenMeteoParser.parseForecast(forecastJson, "p1", 0L)
        assertEquals(3, c.hourly.size)
        assertEquals("202612200600", c.hourly[0].dateTime)
        assertEquals(6.1, c.hourly[1].windMs)
        assertEquals(70, c.hourly[1].precipProb)
        assertNull(c.hourly[2].tempC)
        assertEquals(350, c.hourly[2].windDirDeg)
    }

    @Test
    fun `model spread uses max minus min across models`() {
        val spreadJson = """
            {"hourly":{"time":["2026-12-20T06:00","2026-12-20T07:00"],
              "wind_speed_10m_ecmwf_ifs025":[3.0,5.0],
              "wind_speed_10m_gfs_seamless":[4.5,null],
              "wind_speed_10m_icon_seamless":[3.5,9.0]}}
        """.trimIndent()
        val spread = OpenMeteoParser.parseWindSpread(spreadJson)
        assertEquals(1.5, spread["202612200600"]!!, 1e-9)
        assertEquals(4.0, spread["202612200700"]!!, 1e-9)
        val merged = OpenMeteoParser.mergeSpread(OpenMeteoParser.parseForecast(forecastJson, "p1", 0L), spread)
        assertEquals(3, WeatherCodes.confidenceLevel(merged.hourly[0].windSpreadMs))
        assertEquals(1, WeatherCodes.confidenceLevel(merged.hourly[1].windSpreadMs))
        assertEquals(0, WeatherCodes.confidenceLevel(merged.hourly[2].windSpreadMs))
    }

    @Test
    fun `single model response gives no spread`() {
        val json = """{"hourly":{"time":["2026-12-20T06:00"],"wind_speed_10m":[3.0]}}"""
        assertTrue(OpenMeteoParser.parseWindSpread(json).isEmpty())
    }

    @Test
    fun `wmo codes map to kma sky and precipitation`() {
        assertEquals(1 to 0, WeatherCodes.toSkyPty(0))
        assertEquals(4 to 1, WeatherCodes.toSkyPty(63))
        assertEquals(4 to 3, WeatherCodes.toSkyPty(73))
        assertEquals(4 to 4, WeatherCodes.toSkyPty(95))
    }
}

class PreliminaryWarningTest {

    @Test
    fun `preliminary warnings filtered by sea zone`() {
        val t7 = """
            o 풍랑 예비특보 : 12월 17일 새벽(00시~06시) : 남해동부먼바다
            o 강풍 예비특보 : 12월 17일 오전 : 서해중부앞바다
            o 대설 예비특보 : 12월 18일 : 강원산지
        """.trimIndent()
        val tongyeong = KhoaStations.findByCode("DT_0014")!!
        val res = MarineWarnings.parsePreliminary(t7, tongyeong)
        assertEquals(1, res.size)
        assertTrue(res[0].contains("남해동부"))
        assertTrue(MarineWarnings.parsePreliminary("o 없음", tongyeong).isEmpty())
    }
}

class FishingWindowFinderTest {

    private val sunrise = LocalTime.of(7, 30)
    private val sunset = LocalTime.of(17, 20)

    @Test
    fun `calm morning with tide turn near sunrise wins`() {
        val extremes = listOf(TideExtreme("08:40", 280, true), TideExtreme("14:50", 40, false))
        val calm = FishingWindowFinder.HourCond(0.4, 3.0, false)
        val rough = FishingWindowFinder.HourCond(1.3, 10.0, true)
        val w = FishingWindowFinder.best(extremes, sunrise, sunset, TimeWindow.DAY) { h -> if (h < 12) calm else rough }!!
        assertTrue("start=${w.startHour}", w.startHour in 5..8)
        assertTrue(w.reasons.contains("들물") || w.reasons.contains("물돌이 포함"))
        assertTrue(w.label().matches(Regex("\\d{2}~\\d{2}시")))
    }

    @Test
    fun `night window stays within evening hours`() {
        val w = FishingWindowFinder.best(emptyList(), sunrise, sunset, TimeWindow.NIGHT) { null }!!
        assertTrue(w.startHour >= 17 && w.endHour <= 24)
    }

    @Test
    fun `conditions prefer kma wind then open-meteo`() {
        val ext = ExtendedForecastCache(
            "p", listOf(ExtHourly("202612200600", windMs = 4.0, precipProb = 80)), 0L
        )
        val cond = FishingWindowFinder.conditionsFor(LocalDate.of(2026, 12, 20), null, null, ext)
        val c = cond(6)!!
        assertEquals(4.0, c.windMs)
        assertTrue(c.rain)
        assertNull(cond(7))
    }
}

class OutlookTest {

    private fun eval(score: Int, noGo: Boolean = false, conf: ForecastConfidence = ForecastConfidence.CONFIRMED) =
        DayFishingEval(LocalDate.of(2026, 12, 20), score, score, 50, "보통", conf, noGo, "", "", "")

    @Test
    fun `outlook grades`() {
        assertEquals(DayOutlook.GOOD, eval(75).outlookFor(FishingStyle.BOAT_RAFT))
        assertEquals(DayOutlook.FAIR, eval(60).outlookFor(FishingStyle.BOAT_RAFT))
        assertEquals(DayOutlook.POOR, eval(40).outlookFor(FishingStyle.BOAT_RAFT))
        assertEquals(DayOutlook.NO_GO, eval(0, noGo = true).outlookFor(FishingStyle.BOAT_RAFT))
        assertEquals(DayOutlook.UNKNOWN, eval(80, conf = ForecastConfidence.TIDE_ONLY).outlookFor(FishingStyle.BOAT_RAFT))
    }
}

class TideCurveTest {

    private fun day(d: String, vararg ex: TideExtreme) = TideDayCache("S", d, ex.toList(), 0L)

    @Test
    fun `curve passes through extremes and is continuous across midnight`() {
        val pts = TideCurve.points(
            day("2026-12-19", TideExtreme("21:00", 250, true)),
            day("2026-12-20", TideExtreme("03:00", 30, false), TideExtreme("09:10", 270, true), TideExtreme("15:20", 40, false), TideExtreme("21:30", 240, true)),
            day("2026-12-21", TideExtreme("03:40", 35, false))
        )
        assertEquals(6, pts.size)
        assertEquals(30.0, TideCurve.levelAt(pts, 180)!!, 1e-6)
        assertEquals(270.0, TideCurve.levelAt(pts, 9 * 60 + 10)!!, 1e-6)
        val mid = TideCurve.levelAt(pts, 0)!!
        assertTrue(mid in 30.0..250.0)
        assertEquals(97, TideCurve.sampleDay(pts).size)
        assertEquals(true, TideCurve.isRising(pts, 300))
        assertEquals(false, TideCurve.isRising(pts, 600))
    }

    @Test
    fun `no data gives empty curve`() {
        assertTrue(TideCurve.sampleDay(TideCurve.points(null, null, null)).isEmpty())
    }
}

class UpdateCheckerTest {

    private val release = """
        {"tag_name":"build-57","html_url":"https://github.com/o/r/releases/tag/build-57",
         "assets":[{"name":"mulddae-calendar-57.apk","browser_download_url":"https://github.com/o/r/releases/download/build-57/mulddae-calendar-57.apk"}]}
    """.trimIndent()

    @Test
    fun `newer build is reported with apk link`() {
        val info = UpdateChecker.parseRelease(release, currentVersionCode = 150)!!
        assertEquals(57, info.buildNumber)
        assertTrue(info.apkUrl!!.endsWith(".apk"))
    }

    @Test
    fun `same or older build is ignored`() {
        assertNull(UpdateChecker.parseRelease(release, currentVersionCode = 157))
        assertNull(UpdateChecker.parseRelease(release, currentVersionCode = 200))
    }
}

class TripTemplatesTest {

    private val sunrise = java.time.LocalTime.of(7, 28)
    private val sunset = java.time.LocalTime.of(17, 21)

    @Test
    fun `boat dawn starts 90 minutes before sunrise rounded down to 30`() {
        val t = com.mulddae.calendar.domain.TripTemplates.timesFor(com.mulddae.calendar.domain.TripTemplate.BOAT_DAWN, sunrise, sunset)!!
        assertEquals(5 * 60 + 30, t.startMin)
        assertEquals(13 * 60 + 30, t.endMin)
    }

    @Test
    fun `night trip can cross midnight and all-day has no times`() {
        val t = com.mulddae.calendar.domain.TripTemplates.timesFor(com.mulddae.calendar.domain.TripTemplate.NIGHT, sunrise, sunset)!!
        assertEquals(16 * 60 + 30, t.startMin)
        assertEquals("22:30", com.mulddae.calendar.domain.TripTemplates.formatMin(t.endMin))
        assertEquals("다음날 01:00", com.mulddae.calendar.domain.TripTemplates.formatMin(25 * 60))
        assertNull(com.mulddae.calendar.domain.TripTemplates.timesFor(com.mulddae.calendar.domain.TripTemplate.ALL_DAY, sunrise, sunset))
    }

    @Test
    fun `afternoon boat ends an hour after sunset rounded up`() {
        val t = com.mulddae.calendar.domain.TripTemplates.timesFor(com.mulddae.calendar.domain.TripTemplate.BOAT_AFTERNOON, sunrise, sunset)!!
        assertEquals(12 * 60, t.startMin)
        assertEquals(18 * 60 + 30, t.endMin)
    }

    @Test
    fun `description lists tides and best window`() {
        val d = com.mulddae.calendar.domain.TripTemplates.description(
            java.time.LocalDate.of(2026, 12, 20), "사량도", "통영", "9물", "음력 11월 12일",
            listOf(TideExtreme("08:40", 280, true)), sunrise, sunset,
            com.mulddae.calendar.domain.FishingWindow(6, 9, 80, listOf("들물")), "최대 파고 0.4m"
        )
        assertTrue(d.contains("만조 08:40"))
        assertTrue(d.contains("06~09시"))
        assertTrue(d.contains("최대 파고 0.4m"))
    }
}

class CoordParserTest {

    private fun near(expected: Pair<Double, Double>, actual: Pair<Double, Double>?) {
        assertTrue("null result", actual != null)
        assertEquals(expected.first, actual!!.first, 1e-4)
        assertEquals(expected.second, actual.second, 1e-4)
    }

    @Test
    fun `plain decimal pair with or without space`() {
        near(34.819 to 128.221, com.mulddae.calendar.domain.CoordParser.parse("34.819, 128.221"))
        near(34.819 to 128.221, com.mulddae.calendar.domain.CoordParser.parse("34.819,128.221"))
    }

    @Test
    fun `swapped order is corrected`() {
        near(34.819 to 128.221, com.mulddae.calendar.domain.CoordParser.parse("128.221 34.819"))
    }

    @Test
    fun `google maps links`() {
        near(34.819 to 128.221, com.mulddae.calendar.domain.CoordParser.parse("https://www.google.com/maps/place/x/@34.8190,128.2210,15z"))
        near(35.035 to 129.092, com.mulddae.calendar.domain.CoordParser.parse("https://maps.google.com/?q=35.035%2C129.092"))
    }

    @Test
    fun `degrees minutes seconds`() {
        near(34.8190 to 128.2210, com.mulddae.calendar.domain.CoordParser.parse("34°49'08.4\"N 128°13'15.6\"E"))
    }

    @Test
    fun `out of korean waters or garbage gives null`() {
        assertNull(com.mulddae.calendar.domain.CoordParser.parse("37.7749, -122.4194"))
        assertNull(com.mulddae.calendar.domain.CoordParser.parse("사량도 능양항"))
        assertNull(com.mulddae.calendar.domain.CoordParser.parse(""))
    }
}
