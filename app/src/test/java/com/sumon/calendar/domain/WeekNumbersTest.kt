package com.sumon.calendar.domain

import com.sumon.calendar.data.settings.WeekNumberMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekNumbersTest {

    private val germany = Locale.GERMANY
    private val us = Locale.US

    @Test
    fun `iso weeks belong to the year of their thursday`() {
        // 1 January 2026 is a Thursday: ISO week 1 of 2026.
        assertEquals(1, WeekNumbers.weekNumber(LocalDate.of(2026, 1, 1), WeekNumberMode.Iso, us))
        // 1 January 2027 is a Friday and still part of ISO week 53 of 2026.
        assertEquals(53, WeekNumbers.weekNumber(LocalDate.of(2027, 1, 1), WeekNumberMode.Iso, us))
        assertEquals(1, WeekNumbers.weekNumber(LocalDate.of(2027, 1, 4), WeekNumberMode.Iso, us))
    }

    @Test
    fun `us weeks count from january first`() {
        assertEquals(1, WeekNumbers.weekNumber(LocalDate.of(2027, 1, 1), WeekNumberMode.Us, germany))
        assertEquals(2, WeekNumbers.weekNumber(LocalDate.of(2027, 1, 3), WeekNumberMode.Us, germany))
    }

    @Test
    fun `the numbering follows the locale or an explicit first weekday`() {
        val sunday = LocalDate.of(2026, 12, 27)
        // US weeks start on Sunday: 27 December opens week 1 of 2027 in the US, Germany keeps counting.
        assertEquals(1, WeekNumbers.weekNumber(sunday, WeekNumberMode.Automatic, us))
        assertEquals(52, WeekNumbers.weekNumber(sunday, WeekNumberMode.Automatic, germany))
        // "Start week on Sunday" defines the numbering as well.
        assertEquals(1, WeekNumbers.weekNumber(sunday, WeekNumberMode.Automatic, germany, DayOfWeek.SUNDAY))
        assertEquals(52, WeekNumbers.weekNumber(sunday, WeekNumberMode.Automatic, germany, DayOfWeek.MONDAY))
    }

    @Test
    fun `numbers are off unless asked for`() {
        assertNull(WeekNumbers.weekNumber(LocalDate.of(2026, 6, 1), WeekNumberMode.None, germany))
        assertNull(WeekNumbers.weekNumberForRow(listOf(null, null), WeekNumberMode.Iso, germany))
    }

    @Test
    fun `a month row is numbered by its first real day`() {
        val row = listOf(null, null, null, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2))
        assertEquals(40, WeekNumbers.weekNumberForRow(row, WeekNumberMode.Iso, us))
    }
}
