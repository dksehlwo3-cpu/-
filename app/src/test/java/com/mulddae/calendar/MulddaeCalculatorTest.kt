package com.mulddae.calendar

import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.KmaGridConverter
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.MulddaeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MulddaeCalculatorTest {

    @Test
    fun `2026-12-09 is lunar 11-01, 7물(서해) and 8물(남해)`() {
        val date = LocalDate.of(2026, 12, 9)
        val lunar = MulddaeCalculator.toLunar(date)
        assertEquals(11, lunar.month)
        assertEquals(1, lunar.day)
        assertFalse(lunar.isLeapMonth)
        assertEquals("7물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.WEST_7).name)
        assertEquals("8물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.SOUTH_EAST_8).name)
    }

    @Test
    fun `2026-12-10 is lunar 11-02, 8물(서해) and 9물(남해)`() {
        val date = LocalDate.of(2026, 12, 10)
        val lunar = MulddaeCalculator.toLunar(date)
        assertEquals(11, lunar.month)
        assertEquals(2, lunar.day)
        assertEquals("8물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.WEST_7).name)
        assertEquals("9물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.SOUTH_EAST_8).name)
    }

    @Test
    fun `2026-12-16 is lunar 11-08, 조금(서해) and 무시(남해)`() {
        val date = LocalDate.of(2026, 12, 16)
        val lunar = MulddaeCalculator.toLunar(date)
        assertEquals(11, lunar.month)
        assertEquals(8, lunar.day)
        assertEquals("조금", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.WEST_7).name)
        assertEquals("무시", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.SOUTH_EAST_8).name)
    }

    @Test
    fun `2025-07-25 is leap 6-01, 7물(서해) and 8물(남해)`() {
        val date = LocalDate.of(2025, 7, 25)
        val lunar = MulddaeCalculator.toLunar(date)
        assertEquals(6, lunar.month)
        assertEquals(1, lunar.day)
        assertTrue(lunar.isLeapMonth)
        assertEquals("7물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.WEST_7).name)
        assertEquals("8물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.SOUTH_EAST_8).name)
    }

    @Test
    fun `2026-02-17 is lunar 1-01 Seollal, 7물(서해) and 8물(남해)`() {
        val date = LocalDate.of(2026, 2, 17)
        val lunar = MulddaeCalculator.toLunar(date)
        assertEquals(1, lunar.month)
        assertEquals(1, lunar.day)
        assertFalse(lunar.isLeapMonth)
        assertEquals("설날", MulddaeCalculator.holiday(date))
        assertEquals("7물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.WEST_7).name)
        assertEquals("8물", MulddaeCalculator.mulddae(lunar.day, MulddaeMode.SOUTH_EAST_8).name)
    }

    @Test
    fun `memoized lunar conversion returns identical results across a year`() {
        var d = LocalDate.of(2026, 1, 1)
        while (d.year == 2026) {
            val first = MulddaeCalculator.toLunar(d)
            val second = MulddaeCalculator.toLunar(d)
            assertEquals(first, second)
            d = d.plusDays(1)
        }
        // 캐시가 결과를 바꾸지 않는지: 기존 기준일 재확인
        assertEquals(1, MulddaeCalculator.toLunar(LocalDate.of(2026, 12, 9)).day)
    }

    @Test
    fun `2026-12-28 is ISO week 53`() {
        val date = LocalDate.of(2026, 12, 28)
        assertEquals(53, MulddaeCalculator.isoWeek(date))
    }

    @Test
    fun `initial points resolve expected stations and grids`() {
        val gridBusan = KmaGridConverter.toGrid(35.0350, 129.0920)
        assertTrue(gridBusan.nx in 90..105 && gridBusan.ny in 70..85)
        assertEquals("DT_0091", KhoaStations.findNearest(36.0850, 129.4150).code)
    }
}
