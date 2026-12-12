package com.sumon.calendar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class RecurrenceTest {

    private val testZone = ZoneId.of("UTC")

    @Test
    fun testDailyRecurrenceToRRule() {
        val recurrence = SimpleRecurrence(
            freq = RecurrenceFreq.Daily,
            interval = 2,
            end = RecurrenceEnd.Never,
        )
        val rrule = recurrence.toRRule(testZone)
        assertEquals("FREQ=DAILY;INTERVAL=2", rrule)

        val parsed = parseSimpleRecurrence(rrule, testZone)
        assertNotNull(parsed)
        assertEquals(RecurrenceFreq.Daily, parsed!!.freq)
        assertEquals(2, parsed.interval)
        assertEquals(RecurrenceEnd.Never, parsed.end)
    }

    @Test
    fun testWeeklyRecurrenceWithDays() {
        val recurrence = SimpleRecurrence(
            freq = RecurrenceFreq.Weekly,
            interval = 1,
            end = RecurrenceEnd.Never,
            byDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
        )
        val rrule = recurrence.toRRule(testZone)
        assertEquals("FREQ=WEEKLY;BYDAY=TU,TH", rrule)

        val parsed = parseSimpleRecurrence(rrule, testZone)
        assertNotNull(parsed)
        assertEquals(RecurrenceFreq.Weekly, parsed!!.freq)
        assertEquals(1, parsed.interval)
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), parsed.byDays)
    }

    @Test
    fun testRecurrenceWithCountEnd() {
        val recurrence = SimpleRecurrence(
            freq = RecurrenceFreq.Monthly,
            interval = 1,
            end = RecurrenceEnd.Count(10),
        )
        val rrule = recurrence.toRRule(testZone)
        assertEquals("FREQ=MONTHLY;COUNT=10", rrule)

        val parsed = parseSimpleRecurrence(rrule, testZone)
        assertNotNull(parsed)
        assertEquals(RecurrenceFreq.Monthly, parsed!!.freq)
        assertEquals(RecurrenceEnd.Count(10), parsed.end)
    }

    @Test
    fun testRecurrenceWithUntilEnd() {
        val untilDate = LocalDate.of(2026, 12, 31)
        val recurrence = SimpleRecurrence(
            freq = RecurrenceFreq.Yearly,
            interval = 1,
            end = RecurrenceEnd.Until(untilDate),
        )
        val rrule = recurrence.toRRule(testZone)
        assertTrue(rrule.startsWith("FREQ=YEARLY;UNTIL=20261231T235959Z"))

        val parsed = parseSimpleRecurrence(rrule, testZone)
        assertNotNull(parsed)
        assertEquals(RecurrenceFreq.Yearly, parsed!!.freq)
        assertTrue(parsed.end is RecurrenceEnd.Until)
        assertEquals(untilDate, (parsed.end as RecurrenceEnd.Until).date)
    }

    @Test
    fun testRruleTruncatedAt() {
        val originalRrule = "FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,WE;COUNT=20"
        val untilMillis = 1780000000000L // arbitrary timestamp
        val truncated = rruleTruncatedAt(originalRrule, untilMillis)

        assertTrue(truncated.contains("FREQ=WEEKLY"))
        assertTrue(truncated.contains("BYDAY=MO,WE"))
        assertTrue(truncated.contains("UNTIL="))
        assertTrue(!truncated.contains("COUNT="))
    }

    @Test
    fun testRecurrenceToHumanReadable() {
        val dailyRule = "FREQ=DAILY;INTERVAL=1"
        assertEquals("Repeats daily", recurrenceToHumanReadable(dailyRule))

        val weeklyRule = "FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH"
        assertEquals("Repeats every 2 weeks on Tuesday, Thursday", recurrenceToHumanReadable(weeklyRule))

        val countRule = "FREQ=MONTHLY;COUNT=5"
        assertEquals("Repeats monthly, 5 times", recurrenceToHumanReadable(countRule))

        val lastFriday = "FREQ=MONTHLY;BYDAY=-1FR;UNTIL=20261231T235959Z"
        assertEquals("Repeats monthly on the last Friday until 2026-12-31", recurrenceToHumanReadable(lastFriday, testZone))
    }

    @Test
    fun testMonthlyByWeekdayRoundTrip() {
        val secondTuesday = SimpleRecurrence(
            freq = RecurrenceFreq.Monthly,
            interval = 1,
            end = RecurrenceEnd.Never,
            byDays = setOf(DayOfWeek.TUESDAY),
            monthlyOrdinal = 2,
        )
        assertEquals("FREQ=MONTHLY;BYDAY=2TU", secondTuesday.toRRule(testZone))
        val parsed = parseSimpleRecurrence("FREQ=MONTHLY;BYDAY=2TU", testZone)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.monthlyOrdinal)
        assertEquals(setOf(DayOfWeek.TUESDAY), parsed.byDays)

        val lastFriday = SimpleRecurrence(
            freq = RecurrenceFreq.Monthly,
            interval = 1,
            end = RecurrenceEnd.Never,
            byDays = setOf(DayOfWeek.FRIDAY),
            monthlyOrdinal = -1,
        )
        assertEquals("FREQ=MONTHLY;BYDAY=-1FR", lastFriday.toRRule(testZone))
        assertEquals(-1, parseSimpleRecurrence("FREQ=MONTHLY;BYDAY=-1FR", testZone)!!.monthlyOrdinal)

        // January 2026: Tuesdays are the 6th, 13th, 20th and 27th; Fridays the 2nd, 9th, 16th, 23rd, 30th.
        val january6 = LocalDate.of(2026, 1, 6)
        assertEquals(
            listOf(LocalDate.of(2026, 1, 13), LocalDate.of(2026, 2, 10), LocalDate.of(2026, 3, 10)),
            nextOccurrences("FREQ=MONTHLY;BYDAY=2TU", LocalDate.of(2026, 1, 13), count = 3),
        )
        assertEquals(
            listOf(LocalDate.of(2026, 1, 30), LocalDate.of(2026, 2, 27), LocalDate.of(2026, 3, 27)),
            nextOccurrences("FREQ=MONTHLY;BYDAY=-1FR", january6, count = 3),
        )
    }

    @Test
    fun testNextOccurrencesHonoursCountUntilAndStart() {
        val start = LocalDate.of(2026, 1, 6)
        assertEquals(
            listOf(start, LocalDate.of(2026, 1, 8), LocalDate.of(2026, 1, 13)),
            nextOccurrences("FREQ=WEEKLY;BYDAY=TU,TH", start, count = 3),
        )
        assertEquals(
            listOf(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 2)),
            nextOccurrences("FREQ=DAILY;COUNT=33", LocalDate.of(2026, 1, 1), from = LocalDate.of(2026, 2, 1)),
        )
        assertEquals(
            2,
            nextOccurrences("FREQ=DAILY;UNTIL=20260107T000000Z", start, count = 10).size,
        )
        assertEquals(emptyList<LocalDate>(), nextOccurrences("FREQ=DAILY", start, count = 0))
        assertEquals(emptyList<LocalDate>(), nextOccurrences("FREQ=DAILY;BYSETPOS=1", start))
    }

    @Test
    fun testSplittingASeriesKeepsTheRemainingCount() {
        val start = LocalDate.of(2026, 1, 1)
        assertEquals(
            "FREQ=DAILY;COUNT=7",
            rruleFromOccurrenceOnward("FREQ=DAILY;COUNT=10", start, LocalDate.of(2026, 1, 4)),
        )
        assertEquals("FREQ=DAILY;COUNT=1", rruleFromOccurrenceOnward("FREQ=DAILY;COUNT=10", start, LocalDate.of(2026, 1, 20)))
        assertEquals(
            "FREQ=WEEKLY;BYDAY=MO",
            rruleFromOccurrenceOnward("FREQ=WEEKLY;BYDAY=MO", start, LocalDate.of(2026, 1, 4)),
        )
    }

    @Test
    fun testUnsupportedRulesStayUntouched() {
        assertNull(parseSimpleRecurrence("FREQ=MONTHLY;BYDAY=MO;BYSETPOS=1", testZone))
        assertNull(parseSimpleRecurrence("FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU", testZone))
        assertNull(parseSimpleRecurrence("not a rule", testZone))
        assertEquals("FREQ=MONTHLY;BYSETPOS=1", rruleTruncatedAt("FREQ=MONTHLY;BYSETPOS=1", 1_800_000_000_000L).substringBefore(";UNTIL="))
    }

    @Test
    fun testSetTimeReminderApproximation() {
        // "One day before at 20:00" for a 10:00 event is 14 hours before it.
        val reminder = SetTimeReminder(daysBefore = 1, atTime = java.time.LocalTime.of(20, 0))
        assertEquals(14 * 60, reminder.toApproximateMinutes(10 * 60))
        assertEquals(2 * 60, SetTimeReminder(daysBefore = 0, atTime = java.time.LocalTime.of(8, 0)).toApproximateMinutes(10 * 60))
        // A rule after the event would mean a negative lead: clamp to the start.
        assertEquals(0, SetTimeReminder(daysBefore = 0, atTime = java.time.LocalTime.of(12, 0)).toApproximateMinutes(10 * 60))
    }
}
