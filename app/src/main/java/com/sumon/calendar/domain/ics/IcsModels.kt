package com.sumon.calendar.domain.ics

import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.EventStatus

data class IcsEvent(
    val uid: String,
    val summary: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val isAllDay: Boolean,
    val zoneId: String,
    val recurrenceRule: String? = null,
    /** UTC epoch millis of excluded occurrences (RECURRING_ID style). */
    val exDates: List<Long> = emptyList(),
    /** UTC epoch millis of additionally included occurrences. */
    val rDates: List<Long> = emptyList(),
    /** Set for one changed or cancelled occurrence of a series: its original start (`RECURRENCE-ID`). */
    val recurrenceIdMillis: Long? = null,
    val recurrenceIdAllDay: Boolean = false,
    val attendees: List<Attendee> = emptyList(),
    val location: String? = null,
    val description: String? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val status: EventStatus = EventStatus.Confirmed,
    val availability: Availability = Availability.Busy,
    val calendarName: String? = null,
    val color: Int? = null,
)

data class ParsedIcsEvent(
    val uid: String?,
    val summary: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val isAllDay: Boolean,
    val zoneId: String,
    val recurrenceRule: String? = null,
    val exDates: List<Long> = emptyList(),
    val rDates: List<Long> = emptyList(),
    /** Set for one changed or cancelled occurrence of a series: its original start (`RECURRENCE-ID`). */
    val recurrenceIdMillis: Long? = null,
    val recurrenceIdAllDay: Boolean = false,
    val attendees: List<Attendee> = emptyList(),
    val location: String? = null,
    val description: String? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val status: EventStatus = EventStatus.Confirmed,
    val availability: Availability = Availability.Busy,
    val calendarName: String? = null,
    val color: Int? = null,
)
