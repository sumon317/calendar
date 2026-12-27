package com.sumon.calendar.ui.agenda

import com.sumon.calendar.domain.EventInstance
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class AgendaScreenTest {

    private val fmt = DateTimeFormatter.ofPattern("HH:mm")
    private val utc = ZoneOffset.UTC

    private fun instance(
        start: LocalDateTime,
        end: LocalDateTime,
        allDay: Boolean = false,
    ) = EventInstance(
        instanceId = 1L,
        eventId = 1L,
        calendarId = 1L,
        title = "Event",
        location = null,
        startEpochMillis = start.toInstant(utc).toEpochMilli(),
        endEpochMillis = end.toInstant(utc).toEpochMilli(),
        isAllDay = allDay,
        color = 0xFF4285F4.toInt(),
    )

    @Test
    fun allDayEvent_showsAllDayLabel() {
        val event = instance(
            LocalDateTime.of(2026, 12, 10, 0, 0),
            LocalDateTime.of(2026, 12, 11, 0, 0),
            allDay = true,
        )
        assertEquals("All day", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 10), fmt, "All day", utc))
    }

    @Test
    fun singleDayTimedEvent_showsStartAndEnd() {
        val event = instance(
            LocalDateTime.of(2026, 12, 10, 9, 30),
            LocalDateTime.of(2026, 12, 10, 11, 0),
        )
        assertEquals("09:30 – 11:00", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 10), fmt, "All day", utc))
    }

    @Test
    fun multiDayTimedEvent_formatsStartMiddleAndEndDaysDistinctly() {
        val event = instance(
            LocalDateTime.of(2026, 12, 10, 22, 0),
            LocalDateTime.of(2026, 12, 12, 2, 15),
        )
        assertEquals("22:00 →", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 10), fmt, "All day", utc))
        assertEquals("All day", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 11), fmt, "All day", utc))
        assertEquals("→ 02:15", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 12), fmt, "All day", utc))
    }

    @Test
    fun timedEventEndingAtMidnight_staysOnPreviousAgendaDay() {
        val event = instance(
            LocalDateTime.of(2026, 12, 10, 22, 0),
            LocalDateTime.of(2026, 12, 11, 0, 0),
        )
        assertEquals(LocalDate.of(2026, 12, 10), event.endDate(utc))
        assertEquals("22:00 – 00:00", agendaEventTimeLabel(event, LocalDate.of(2026, 12, 10), fmt, "All day", utc))
    }
}
