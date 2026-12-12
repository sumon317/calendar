package com.sumon.calendar.data.reminders

import com.sumon.calendar.data.settings.CalendarDefaults
import com.sumon.calendar.data.settings.CalendarNotificationSettings
import com.sumon.calendar.domain.SetTimeReminder
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlannerTest {

    private val zone = ZoneOffset.UTC

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, month, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun timed(
        eventId: Long = 1L,
        begin: Long,
        reminders: List<Int> = emptyList(),
        declined: Boolean = false,
        allDay: Boolean = false,
    ) = UpcomingEvent(
        eventId = eventId,
        calendarId = 5L,
        beginMillis = begin,
        endMillis = begin + 3_600_000L,
        isAllDay = allDay,
        isDeclined = declined,
        reminderMinutes = reminders,
    )

    @Test
    fun `every reminder of an event is armed in time order`() {
        val begin = at(6, 2, 10)
        val triggers = ReminderPlanner.plan(listOf(timed(begin = begin, reminders = listOf(10, 60, 10))), now = at(6, 1, 8), zone = zone)

        assertEquals(listOf(at(6, 2, 9), at(6, 2, 9, 50)), triggers.map { it.atMillis })
        assertEquals(listOf(60, 10), triggers.map { it.minutesBefore })
        assertTrue(triggers.all { it.eventId == 1L && it.beginMillis == begin && !it.isAllDay })
    }

    @Test
    fun `triggers in the past are left out`() {
        val begin = at(6, 1, 10)
        val triggers = ReminderPlanner.plan(listOf(timed(begin = begin, reminders = listOf(10, 60))), now = at(6, 1, 9, 30), zone = zone)
        assertEquals(listOf(at(6, 1, 9, 50)), triggers.map { it.atMillis })
    }

    @Test
    fun `an event without reminders gets the default one`() {
        val begin = at(6, 2, 10)
        val trigger = ReminderPlanner.plan(listOf(timed(begin = begin)), now = at(6, 1, 8), zone = zone).single()
        assertEquals(begin - ReminderPlanner.DEFAULT_MINUTES * 60_000L, trigger.atMillis)
        assertEquals(ReminderPlanner.DEFAULT_TAG, trigger.minutesBefore)
    }

    @Test
    fun `all-day events remind at the calendar's time on the local day`() {
        // All-day instants are UTC midnights: 2 June everywhere.
        val begin = LocalDateTime.of(2026, 6, 2, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val event = timed(begin = begin, allDay = true)

        val default = ReminderPlanner.plan(listOf(event), now = at(6, 1, 8), zone = zone).single()
        assertEquals(at(6, 2, 9), default.atMillis)
        assertTrue(default.isAllDay)

        // The calendar's own time, on the day itself.
        val own = ReminderPlanner.plan(
            listOf(event),
            now = at(6, 1, 8),
            zone = zone,
            calendarDefaults = mapOf(5L to CalendarDefaults(allDayReminderMinuteOfDay = 20 * 60 + 30)),
        ).single()
        assertEquals(at(6, 2, 20, 30), own.atMillis)
    }

    @Test
    fun `a set-time rule fires exactly and replaces its approximated minutes`() {
        val begin = at(6, 2, 10)
        val rule = SetTimeReminder(daysBefore = 1, atTime = LocalTime.of(20, 0))
        // The provider row approximates "1 day before at 20:00" as 14 hours before.
        val event = timed(begin = begin, reminders = listOf(rule.toApproximateMinutes(10 * 60), 30))

        val triggers = ReminderPlanner.plan(listOf(event), now = at(6, 1, 8), zone = zone, setTimeRules = mapOf(1L to listOf(rule)))

        assertEquals(listOf(at(6, 1, 20), at(6, 2, 9, 30)), triggers.map { it.atMillis })
        assertEquals(listOf(ReminderPlanner.SET_TIME_TAG, 30), triggers.map { it.minutesBefore })
    }

    @Test
    fun `declined events and muted calendars stay quiet`() {
        val begin = at(6, 2, 10)
        val now = at(6, 1, 8)
        assertTrue(ReminderPlanner.plan(listOf(timed(begin = begin, reminders = listOf(10), declined = true)), now, zone).isEmpty())
        assertTrue(
            ReminderPlanner.plan(
                listOf(timed(begin = begin, reminders = listOf(10))),
                now,
                zone,
                disabledCalendarIds = setOf(5L),
            ).isEmpty(),
        )
        assertTrue(
            ReminderPlanner.plan(
                listOf(timed(begin = begin, reminders = listOf(10))),
                now,
                zone,
                notifications = mapOf(5L to CalendarNotificationSettings(enabled = false)),
            ).isEmpty(),
        )
        // A calendar that only changed its sound still reminds.
        assertEquals(
            1,
            ReminderPlanner.plan(
                listOf(timed(begin = begin, reminders = listOf(10))),
                now,
                zone,
                notifications = mapOf(5L to CalendarNotificationSettings(soundUri = "")),
            ).size,
        )
    }

    @Test
    fun `several events are merged into one time line`() {
        val first = timed(eventId = 1L, begin = at(6, 2, 10), reminders = listOf(10))
        val second = timed(eventId = 2L, begin = at(6, 1, 12), reminders = listOf(30))
        val triggers = ReminderPlanner.plan(listOf(first, second), now = at(6, 1, 8), zone = zone)
        assertEquals(listOf(2L, 1L), triggers.map { it.eventId })
    }

    @Test
    fun `one notification per occurrence`() {
        assertEquals(ReminderPlanner.notificationId(7L, 1234L), ReminderPlanner.notificationId(7L, 1234L))
        assertTrue(ReminderPlanner.notificationId(7L, 1234L) != ReminderPlanner.notificationId(7L, 1235L))
        assertTrue(ReminderPlanner.notificationId(7L, 1234L) != ReminderPlanner.notificationId(8L, 1234L))
    }
}
