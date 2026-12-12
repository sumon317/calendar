package com.sumon.calendar.domain.ics

import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.EventStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class IcsParserWriterTest {

    @Test
    fun testIcsWriteAndParseRoundtrip() {
        val writer = IcsWriter()
        val parser = IcsParser()

        val event = IcsEvent(
            uid = "test-event-12345",
            summary = "Team Architecture Sync",
            startEpochMillis = 1780000000000L,
            endEpochMillis = 1780003600000L,
            isAllDay = false,
            zoneId = "UTC",
            recurrenceRule = "FREQ=WEEKLY;BYDAY=TU",
            location = "Conference Room A",
            description = "Detailed project roadmap discussion.",
            reminderMinutes = listOf(10, 60),
            status = EventStatus.Confirmed,
            availability = Availability.Busy,
        )

        val icsText = writer.writeCalendar(listOf(event), Instant.ofEpochMilli(1780000000000L))
        assertTrue(icsText.contains("BEGIN:VCALENDAR"))
        assertTrue(icsText.contains("BEGIN:VEVENT"))
        assertTrue(icsText.contains("SUMMARY:Team Architecture Sync"))
        assertTrue(icsText.contains("LOCATION:Conference Room A"))
        assertTrue(icsText.contains("END:VCALENDAR"))

        val parsedEvents = parser.parse(icsText)
        assertEquals(1, parsedEvents.size)

        val parsed = parsedEvents.first()
        assertEquals("test-event-12345", parsed.uid)
        assertEquals("Team Architecture Sync", parsed.summary)
        assertEquals("Conference Room A", parsed.location)
        assertEquals("Detailed project roadmap discussion.", parsed.description)
        assertEquals(1780000000000L, parsed.startEpochMillis)
        assertEquals(1780003600000L, parsed.endEpochMillis)
        assertEquals(EventStatus.Confirmed, parsed.status)
        assertEquals(listOf(10, 60), parsed.reminderMinutes)
    }

    @Test
    fun testAllDayEventIcs() {
        val writer = IcsWriter()
        val parser = IcsParser()

        val event = IcsEvent(
            uid = "allday-123",
            summary = "National Holiday",
            startEpochMillis = 1780000000000L,
            endEpochMillis = 1780086400000L,
            isAllDay = true,
            zoneId = "UTC",
        )

        val icsText = writer.writeCalendar(listOf(event))
        assertTrue(icsText.contains("DTSTART;VALUE=DATE:"))

        val parsed = parser.parse(icsText)
        assertEquals(1, parsed.size)
        assertTrue(parsed.first().isAllDay)
        assertEquals("National Holiday", parsed.first().summary)
    }

    private fun utc(month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        java.time.LocalDateTime.of(2026, month, day, hour, minute).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()

    @Test
    fun testExceptionsColoursGuestsAndExtraDatesSurviveARoundTrip() {
        val writer = IcsWriter()
        val parser = IcsParser()
        val series = IcsEvent(
            uid = "series-1",
            summary = "Sprint review",
            startEpochMillis = utc(1, 6, 10),
            endEpochMillis = utc(1, 6, 11),
            isAllDay = false,
            zoneId = "UTC",
            recurrenceRule = "FREQ=WEEKLY;COUNT=5",
            exDates = listOf(utc(1, 20, 10)),
            rDates = listOf(utc(1, 7, 10)),
            attendees = listOf(
                com.sumon.calendar.domain.Attendee(
                    name = "Guest One",
                    email = "guest.one@example.invalid",
                    status = com.sumon.calendar.domain.AttendeeStatus.Accepted,
                ),
                com.sumon.calendar.domain.Attendee(
                    name = "Guest Two",
                    email = "guest.two@example.invalid",
                    status = com.sumon.calendar.domain.AttendeeStatus.Declined,
                ),
            ),
            color = 0xFFFF5722.toInt(),
            reminderMinutes = listOf(30),
        )
        val moved = IcsEvent(
            uid = "series-1",
            summary = "Sprint review (moved)",
            startEpochMillis = utc(1, 14, 13),
            endEpochMillis = utc(1, 14, 14),
            isAllDay = false,
            zoneId = "UTC",
            recurrenceIdMillis = utc(1, 13, 10),
        )
        val cancelled = series.copy(
            startEpochMillis = utc(1, 27, 10),
            endEpochMillis = utc(1, 27, 11),
            recurrenceRule = null,
            exDates = emptyList(),
            rDates = emptyList(),
            attendees = emptyList(),
            reminderMinutes = emptyList(),
            recurrenceIdMillis = utc(1, 27, 10),
            status = EventStatus.Cancelled,
        )

        val text = writer.writeCalendar(listOf(series, moved, cancelled), Instant.ofEpochMilli(utc(1, 1, 0)))
        assertTrue(text.contains("RECURRENCE-ID:20260113T100000Z"))
        assertTrue(text.contains("COLOR:#FF5722"))
        assertTrue(text.contains("X-APPLE-CALENDAR-COLOR:#FF5722FF"))
        // Only the series carries a rule.
        assertEquals(1, Regex("RRULE:").findAll(text).count())

        val parsed = parser.parse(text)
        assertEquals(3, parsed.size)
        val parsedSeries = parsed[0]
        assertEquals(listOf(utc(1, 20, 10)), parsedSeries.exDates)
        assertEquals(listOf(utc(1, 7, 10)), parsedSeries.rDates)
        assertEquals(0xFFFF5722.toInt(), parsedSeries.color)
        assertEquals(listOf(30), parsedSeries.reminderMinutes)
        assertEquals(2, parsedSeries.attendees.size)
        assertEquals("Guest One", parsedSeries.attendees[0].name)
        assertEquals("guest.one@example.invalid", parsedSeries.attendees[0].email)
        assertEquals(com.sumon.calendar.domain.AttendeeStatus.Accepted, parsedSeries.attendees[0].status)
        assertEquals(com.sumon.calendar.domain.AttendeeStatus.Declined, parsedSeries.attendees[1].status)
        assertNull(parsedSeries.recurrenceIdMillis)

        val parsedMoved = parsed[1]
        assertEquals("series-1", parsedMoved.uid)
        assertEquals(utc(1, 13, 10), parsedMoved.recurrenceIdMillis)
        assertFalse(parsedMoved.recurrenceIdAllDay)
        assertNull(parsedMoved.recurrenceRule)
        assertEquals(utc(1, 14, 13), parsedMoved.startEpochMillis)

        val parsedCancelled = parsed[2]
        assertEquals(utc(1, 27, 10), parsedCancelled.recurrenceIdMillis)
        assertEquals(EventStatus.Cancelled, parsedCancelled.status)
    }

    @Test
    fun testAllDayExceptionsUseDates() {
        val exception = IcsEvent(
            uid = "holiday-1",
            summary = "Bridge day",
            startEpochMillis = utc(5, 15),
            endEpochMillis = utc(5, 16),
            isAllDay = true,
            zoneId = "UTC",
            recurrenceIdMillis = utc(5, 14),
            recurrenceIdAllDay = true,
        )
        val text = IcsWriter().writeCalendar(listOf(exception))
        assertTrue(text.contains("RECURRENCE-ID;VALUE=DATE:20260514"))
        val parsed = IcsParser().parse(text).single()
        assertTrue(parsed.recurrenceIdAllDay)
        assertEquals(utc(5, 14), parsed.recurrenceIdMillis)
        assertTrue(parsed.isAllDay)
    }

    @Test
    fun testForeignCalendarsAreReadTolerantly() {
        val text = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//Other//App//EN
            BEGIN:VTIMEZONE
            TZID:Europe/Berlin
            BEGIN:STANDARD
            DTSTART:19701025T030000
            TZOFFSETFROM:+0200
            TZOFFSETTO:+0100
            END:STANDARD
            END:VTIMEZONE
            BEGIN:VEVENT
            UID:foreign-1
            DTSTAMP:20260101T000000Z
            DTSTART;TZID=Europe/Berlin:20260302T093000
            DTEND;TZID=Europe/Berlin:20260302T103000
            SUMMARY:Planning, budget; everything
              else
            DESCRIPTION:Line one\nLine two with a backslash \\ and a semicolon\;
            LOCATION:Room 4
            COLOR:tomato
            ORGANIZER;CN=Organizer:mailto:organizer@example.invalid
            ATTENDEE;CN="Doe, Guest";ROLE=REQ-PARTICIPANT;PARTSTAT=TENTATIVE:mailto:guest@example.invalid
            BEGIN:VALARM
            ACTION:DISPLAY
            DESCRIPTION:Reminder
            TRIGGER:-P1DT9H
            END:VALARM
            BEGIN:VALARM
            ACTION:DISPLAY
            TRIGGER;VALUE=DATE-TIME:20260301T090000Z
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            UID:foreign-2
            DTSTART;VALUE=DATE:20260401
            DURATION:P3D
            SUMMARY:Three days
            X-APPLE-CALENDAR-COLOR:#1E90FF80
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n")

        val events = IcsParser().parse(text)
        assertEquals(2, events.size)
        val planning = events[0]
        assertEquals("Planning, budget; everything else", planning.summary)
        assertEquals("Line one\nLine two with a backslash \\ and a semicolon;", planning.description)
        assertEquals(0xFFFF6347.toInt(), planning.color)
        assertEquals("Europe/Berlin", planning.zoneId)
        // Berlin is on winter time in March: 09:30 there is 08:30 UTC.
        assertEquals(utc(3, 2, 8, 30), planning.startEpochMillis)
        assertEquals(utc(3, 2, 9, 30), planning.endEpochMillis)
        assertEquals(1, planning.attendees.size)
        assertEquals("Doe, Guest", planning.attendees[0].name)
        assertEquals(com.sumon.calendar.domain.AttendeeStatus.Tentative, planning.attendees[0].status)
        // One day and nine hours before, and an absolute trigger 23.5 hours before.
        assertEquals(listOf(23 * 60 + 30, 33 * 60), planning.reminderMinutes)

        val threeDays = events[1]
        assertTrue(threeDays.isAllDay)
        assertEquals(utc(4, 1), threeDays.startEpochMillis)
        assertEquals(utc(4, 4), threeDays.endEpochMillis)
        assertEquals(0x801E90FF.toInt(), threeDays.color)
    }

    @Test
    fun testLongLinesAreFoldedAndJoinedAgain() {
        val summary = "A".repeat(300)
        val text = IcsWriter().writeCalendar(
            listOf(
                IcsEvent(
                    uid = "long",
                    summary = summary,
                    startEpochMillis = utc(1, 1),
                    endEpochMillis = utc(1, 1, 1),
                    isAllDay = false,
                    zoneId = "UTC",
                ),
            ),
        )
        assertTrue(text.lines().all { it.length <= 75 })
        assertEquals(summary, IcsParser().parse(text).single().summary)
    }
}
