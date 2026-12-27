package com.sumon.calendar.ui.timeline

import java.time.LocalDate
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TimelineScreensTest {
    private lateinit var previousLocale: Locale

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
    }

    @Test
    fun dateRangeTitle_collapsesSameMonth() {
        val title = dateRangeTitle(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 14))
        assertEquals("Dec 8 – 14, 2026", title)
    }

    @Test
    fun dateRangeTitle_showsBothMonthsWithinSameYear() {
        val title = dateRangeTitle(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 12, 5))
        assertEquals("Nov 29 – Dec 5, 2026", title)
    }

    @Test
    fun dateRangeTitle_showsBothYearsAcrossYearBoundary() {
        val title = dateRangeTitle(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3))
        assertEquals("Dec 28, 2026 – Jan 3, 2027", title)
    }
}
