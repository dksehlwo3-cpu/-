package com.mulddae.calendar.domain

import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.*

data class SunMoonInfo(
    val sunrise: LocalTime,
    val sunset: LocalTime,
    val moonBrightnessLabel: String,
    val isDarkNight: Boolean
) {
    fun sunriseStr(): String = String.format("%02d:%02d", sunrise.hour, sunrise.minute)
    fun sunsetStr(): String = String.format("%02d:%02d", sunset.hour, sunset.minute)
}

object SunMoonCalculator {

    fun calculate(date: LocalDate, lat: Double, lon: Double, lunarDay: Int): SunMoonInfo {
        val sunrise = calcSunTime(date, lat, lon, isSunrise = true)
        val sunset = calcSunTime(date, lat, lon, isSunrise = false)
        val (brightLabel, isDark) = when (lunarDay) {
            in 1..4, in 26..30 -> "그믐·초승(어두운 밤)" to true
            in 12..18 -> "보름 무렵(달 밝음)" to false
            else -> "반달 무렵(보통)" to false
        }
        return SunMoonInfo(
            sunrise = sunrise,
            sunset = sunset,
            moonBrightnessLabel = brightLabel,
            isDarkNight = isDark
        )
    }

    private fun calcSunTime(date: LocalDate, lat: Double, lon: Double, isSunrise: Boolean): LocalTime {
        val n = date.dayOfYear.toDouble()
        val zenith = 90.8333
        val lngHour = lon / 15.0
        val t = if (isSunrise) n + ((6.0 - lngHour) / 24.0) else n + ((18.0 - lngHour) / 24.0)

        val m = (0.9856 * t) - 3.289
        var l = m + (1.916 * sin(Math.toRadians(m))) + (0.020 * sin(Math.toRadians(2 * m))) + 282.634
        l = ((l % 360.0) + 360.0) % 360.0

        var ra = Math.toDegrees(atan(0.91764 * tan(Math.toRadians(l))))
        ra = ((ra % 360.0) + 360.0) % 360.0
        val lQuad = floor(l / 90.0) * 90.0
        val raQuad = floor(ra / 90.0) * 90.0
        ra = (ra + (lQuad - raQuad)) / 15.0

        val sinDec = 0.39782 * sin(Math.toRadians(l))
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(Math.toRadians(zenith)) - (sinDec * sin(Math.toRadians(lat)))) /
            (cosDec * cos(Math.toRadians(lat)))

        if (cosH > 1.0 || cosH < -1.0) {
            return if (isSunrise) LocalTime.of(6, 30) else LocalTime.of(17, 30)
        }

        var h = if (isSunrise) 360.0 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))
        h /= 15.0

        val localT = h + ra - (0.06571 * t) - 6.622
        var ut = localT - lngHour
        ut = ((ut % 24.0) + 24.0) % 24.0
        val kst = (ut + 9.0) % 24.0

        val totalMinutes = (kst * 60.0).roundToInt().coerceIn(0, 1439)
        return LocalTime.of(totalMinutes / 60, totalMinutes % 60)
    }
}
