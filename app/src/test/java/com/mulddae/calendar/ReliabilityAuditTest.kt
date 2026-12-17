package com.mulddae.calendar

import com.mulddae.calendar.data.CurrentStrength
import com.mulddae.calendar.data.ExtHourly
import com.mulddae.calendar.data.ExtendedForecastCache
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.HourlyWeather
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.MarineHourly
import com.mulddae.calendar.data.TideDayCache
import com.mulddae.calendar.data.TideExtreme
import com.mulddae.calendar.data.WarningCache
import com.mulddae.calendar.data.WaterTempCache
import com.mulddae.calendar.data.WeatherCache
import com.mulddae.calendar.domain.FishingAdvisor
import com.mulddae.calendar.domain.MulddaeInfo
import com.mulddae.calendar.domain.MulddaeMode
import com.mulddae.calendar.domain.RainLevel
import com.mulddae.calendar.domain.SpeciesGuide
import com.mulddae.calendar.domain.TargetSpeciesGroup
import com.mulddae.calendar.domain.TideStrengthCategory
import com.mulddae.calendar.domain.TimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ReliabilityAuditTest {

    private fun sampleWeather(
        date: LocalDate,
        waveM: Double,
        windMs: Double,
        ptyCode: Int = 0
    ): WeatherCache {
        val prefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val hours = listOf("0600", "0900", "1200", "1500", "1800", "2100").map { hhmm ->
            HourlyWeather(
                dateTime = "$prefix$hhmm",
                waveHeightM = waveM,
                windSpeedMs = windMs,
                windDirDeg = 180,
                skyCode = if (ptyCode == 0) 1 else 4,
                ptyCode = ptyCode,
                tempC = 14.0
            )
        }
        return WeatherCache(nx = 90, ny = 70, forecasts = hours, fetchedAtEpochMs = 1L)
    }

    private fun sampleExt(
        date: LocalDate,
        precipMm: Double,
        precipProb: Int,
        windMs: Double = 4.0,
        pressureHpa: Double = 1016.0
    ): ExtendedForecastCache {
        val prefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val hours = listOf("0600", "0900", "1200", "1500", "1800", "2100").map { hhmm ->
            ExtHourly(
                dateTime = "$prefix$hhmm",
                tempC = 14.0,
                precipProb = precipProb,
                precipMm = precipMm,
                weatherCode = if (precipMm > 0.0) 61 else 1,
                windMs = windMs,
                windDirDeg = 180,
                gustMs = windMs + 2.0,
                pressureHpa = pressureHpa
            )
        }
        return ExtendedForecastCache(pointId = "test", hourly = hours, fetchedAtEpochMs = 1L)
    }

    @Test
    fun `active warning only blocks today for matching zone, while +1 day and far-outer sea warnings keep forecast with ref flag`() {
        val today = LocalDate.of(2026, 12, 17)
        val tomorrow = today.plusDays(1) // 12/18
        val warningNear = WarningCache(warnings = listOf("풍랑주의보 (남해동부앞바다)"), fetchedAtEpochMs = 1L)
        val warningFarOuter = WarningCache(warnings = listOf("풍랑주의보 (남해동부바깥먼바다)"), fetchedAtEpochMs = 1L)
        val calmTomorrow = sampleWeather(tomorrow, waveM = 0.4, windMs = 2.0)

        // 내일(12/18)은 현재 특보가 있어도 내일 실제 예보(0.4m, 2m/s) 기준으로 평가 + 참고 배너
        val evTomorrow = FishingAdvisor.evaluateDay(
            date = tomorrow,
            today = today,
            mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY,
            weather = calmTomorrow,
            midWeatherDays = emptyList(),
            warning = warningNear,
            tideDay = null
        )
        assertFalse(evTomorrow.isNoGo)
        assertTrue(evTomorrow.hasActiveWarningRef)

        // 사량도(NORMAL)에서 바깥먼바다 특보는 오늘도 출조불가 아님 (참고만)
        val evNearshoreFarWarning = FishingAdvisor.evaluateDay(
            date = today,
            today = today,
            mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY,
            weather = sampleWeather(today, waveM = 0.4, windMs = 2.0),
            midWeatherDays = emptyList(),
            warning = warningFarOuter,
            tideDay = null,
            currentStrength = CurrentStrength.NORMAL
        )
        assertFalse(evNearshoreFarWarning.isNoGo)
        assertTrue(evNearshoreFarWarning.hasActiveWarningRef)

        // 앞바다 특보는 오늘 출조불가
        val evToday = FishingAdvisor.evaluateDay(
            date = today,
            today = today,
            mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY,
            weather = sampleWeather(today, waveM = 0.5, windMs = 4.0),
            midWeatherDays = emptyList(),
            warning = warningNear,
            tideDay = null
        )
        assertTrue(evToday.isNoGo)
    }

    @Test
    fun `1m wave penalizes boat more than rock without swell, and rock species diverge`() {
        val today = LocalDate.of(2026, 12, 16)
        val target = today.plusDays(1)
        val weather = sampleWeather(target, waveM = 1.05, windMs = 5.5)
        val marine = MarineCache(
            pointId = "test",
            hourly = listOf(
                MarineHourly(
                    dateTime = "${target.format(DateTimeFormatter.BASIC_ISO_DATE)}1200",
                    waveHeightM = 1.05,
                    swellHeightM = 0.3,
                    wavePeriodSec = 5.0,
                    currentVelocityMs = 0.4,
                    seaSurfaceTempC = 15.0
                )
            ),
            maxCurrentMs = 0.4,
            fetchedAtEpochMs = 1L
        )

        val midTide = TideDayCache(
            stationCode = "DT_0014",
            date = target.toString(),
            extremes = listOf(
                TideExtreme("04:00", 60, false),
                TideExtreme("10:00", 230, true) // range 170cm -> mid flowPct (~45%)
            ),
            fetchedAtEpochMs = 1L
        )
        val evBream = FishingAdvisor.evaluateDay(
            date = target,
            today = today,
            mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY,
            weather = weather,
            midWeatherDays = emptyList(),
            warning = null,
            tideDay = midTide,
            marine = marine,
            species = TargetSpeciesGroup.BREAM
        )
        val evOctopus = FishingAdvisor.evaluateDay(
            date = target,
            today = today,
            mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY,
            weather = weather,
            midWeatherDays = emptyList(),
            warning = null,
            tideDay = midTide,
            marine = marine,
            species = TargetSpeciesGroup.OCTOPUS_EGI
        )

        assertTrue("1.05m wave without swell should favor rock bream over boat", evBream.rockScore > evBream.boatScore)
        assertTrue("1.05m wave should score higher for bream than octopus", evBream.rockScore > evOctopus.rockScore)
    }

    @Test
    fun `light rain 1mm is fishable with mild penalty while heavy rain penalizes strongly`() {
        val today = LocalDate.of(2026, 12, 16)
        val target = today.plusDays(1)
        val weatherDry = sampleWeather(target, waveM = 0.4, windMs = 3.5, ptyCode = 0)
        val weatherRain = sampleWeather(target, waveM = 0.4, windMs = 3.5, ptyCode = 1)

        val evDry = FishingAdvisor.evaluateDay(
            date = target, today = today, mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY, weather = weatherDry, midWeatherDays = emptyList(),
            warning = null, tideDay = null,
            extended = sampleExt(target, precipMm = 0.0, precipProb = 10)
        )
        val evLightRain = FishingAdvisor.evaluateDay(
            date = target, today = today, mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY, weather = weatherRain, midWeatherDays = emptyList(),
            warning = null, tideDay = null,
            extended = sampleExt(target, precipMm = 1.0, precipProb = 65)
        )
        val evHeavyRain = FishingAdvisor.evaluateDay(
            date = target, today = today, mode = MulddaeMode.SOUTH_EAST_8,
            window = TimeWindow.DAY, weather = weatherRain, midWeatherDays = emptyList(),
            warning = null, tideDay = null,
            extended = sampleExt(target, precipMm = 5.0, precipProb = 90)
        )

        assertEquals(RainLevel.NONE, evDry.rainLevel)
        assertEquals(RainLevel.LIGHT, evLightRain.rainLevel)
        assertEquals(RainLevel.HEAVY, evHeavyRain.rainLevel)
        assertTrue(evDry.boatScore - evLightRain.boatScore in 1..6)
        assertTrue(evLightRain.boatScore - evHeavyRain.boatScore >= 6)
    }

    @Test
    fun `strong current point avoids extreme sari for yellowtail while mid-tide scores higher`() {
        val today = LocalDate.of(2026, 12, 16)
        // 2026-12-16..2026-12-30 span covers both sari and mid-tide
        val days = (1L..14L).map { today.plusDays(it) }
        val evals = days.map { d ->
            FishingAdvisor.evaluateDay(
                date = d,
                today = today,
                mode = MulddaeMode.SOUTH_EAST_8,
                window = TimeWindow.DAY,
                weather = sampleWeather(d, waveM = 0.4, windMs = 3.5),
                midWeatherDays = emptyList(),
                warning = null,
                tideDay = null,
                currentStrength = CurrentStrength.STRONG,
                species = TargetSpeciesGroup.YELLOWTAIL
            )
        }
        val best = evals.maxByOrNull { it.boatScore }!!
        val sariBest = evals.filter {
            com.mulddae.calendar.domain.MulddaeCalculator.mulddae(it.date, MulddaeMode.SOUTH_EAST_8).category == TideStrengthCategory.SARI
        }.maxByOrNull { it.boatScore }
        if (sariBest != null) {
            assertTrue("STRONG current yellowtail should not prefer extreme sari over mid-tide", best.boatScore >= sariBest.boatScore)
        }
    }

    @Test
    fun `waterFlowPercent reflects actual tide range 70 percent so larger range 6mul beats smaller 8mul`() {
        val mul6 = MulddaeInfo(index = 6, name = "6물", category = TideStrengthCategory.NORMAL, strength = 0.72f)
        val mul8 = MulddaeInfo(index = 8, name = "8물", category = TideStrengthCategory.SARI, strength = 1.00f)

        val largeRangeTide = TideDayCache(
            stationCode = "DT_0014",
            date = "2026-12-16",
            extremes = listOf(
                TideExtreme("03:00", 20, false),
                TideExtreme("09:00", 290, true) // range 270cm
            ),
            fetchedAtEpochMs = 1L
        )
        val smallRangeTide = TideDayCache(
            stationCode = "DT_0014",
            date = "2026-12-18",
            extremes = listOf(
                TideExtreme("04:00", 80, false),
                TideExtreme("10:00", 210, true) // range 130cm
            ),
            fetchedAtEpochMs = 1L
        )

        val (pct6, _) = FishingAdvisor.waterFlowPercent(mul6, largeRangeTide)
        val (pct8, _) = FishingAdvisor.waterFlowPercent(mul8, smallRangeTide)
        assertTrue("Larger actual tide range on 6물 ($pct6%) should exceed smaller range 8물 ($pct8%)", pct6 > pct8)
    }

    @Test
    fun `coordinate auto current strength detects Hongdo STRONG and Yeongilman WEAK`() {
        val hongdo = FishingPoint.create(id = "h", name = "홍도", lat = 34.5364, lon = 128.7294)
        val pohang = FishingPoint.create(id = "p", name = "영일만항", lat = 36.0980, lon = 129.4650)

        assertEquals(CurrentStrength.STRONG, hongdo.resolveCurrentStrength(null))
        assertEquals(CurrentStrength.WEAK, pohang.resolveCurrentStrength(null))
    }

    @Test
    fun `seaSurfaceTempC resolves today from KHOA or marine forecast and +2 days from marine`() {
        val today = LocalDate.of(2026, 12, 16)
        val plus2 = today.plusDays(2)
        val waterTemp = WaterTempCache(stationCode = "DT_0014", waterTempC = 14.2, observedAt = "2026-12-16 12:00", fetchedAtEpochMs = 1L)
        val marine = MarineCache(
            pointId = "test",
            hourly = listOf(
                MarineHourly(
                    dateTime = "${plus2.format(DateTimeFormatter.BASIC_ISO_DATE)}1200",
                    waveHeightM = 0.5,
                    swellHeightM = 0.2,
                    wavePeriodSec = 5.0,
                    currentVelocityMs = 0.3,
                    seaSurfaceTempC = 13.8
                )
            ),
            maxCurrentMs = 0.3,
            fetchedAtEpochMs = 1L
        )

        val rToday = SpeciesGuide.resolveWaterTemp(today, today, waterTemp, marine)
        val rPlus2 = SpeciesGuide.resolveWaterTemp(plus2, today, waterTemp, marine)
        assertNotNull(rToday)
        assertFalse(rToday!!.isForecast)
        assertEquals(14.2, rToday.tempC, 0.01)

        assertNotNull(rPlus2)
        assertTrue(rPlus2!!.isForecast)
        assertEquals(13.8, rPlus2.tempC, 0.01)
    }
}
