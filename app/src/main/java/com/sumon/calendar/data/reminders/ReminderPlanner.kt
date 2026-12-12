package com.sumon.calendar.data.reminders

import com.sumon.calendar.data.settings.CalendarDefaults
import com.sumon.calendar.data.settings.CalendarNotificationSettings
import com.sumon.calendar.domain.SetTimeReminder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One upcoming occurrence with its configured reminder minutes. */
data class UpcomingEvent(
    val eventId: Long,
    val calendarId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val isDeclined: Boolean = false,
    val reminderMinutes: List<Int> = emptyList(),
)

/** A concrete moment at which a reminder should fire. */
data class ReminderTrigger(
    val atMillis: Long,
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    /** Minutes before the event, or a negative tag for set-time / default triggers. */
    val minutesBefore: Int,
)

/**
 * Pure computation of upcoming reminder triggers:
 *  - several reminders per event,
 *  - exact set-time rules ("1 day before at 20:00") in place of their
 *    approximated provider minutes,
 *  - a default reminder when an event has none (10 minutes before, or the
 *    calendar's all-day time for all-day events),
 *  - no reminders for declined events or calendars with notifications off.
 */
object ReminderPlanner {

    const val DEFAULT_MINUTES = 10
    const val DEFAULT_ALL_DAY_MINUTE_OF_DAY = 9 * 60
    const val DEFAULT_TAG = -1000
    const val SET_TIME_TAG = -2000

    /** How many upcoming triggers are armed at once. */
    const val WINDOW = 15

    fun plan(
        events: List<UpcomingEvent>,
        now: Long,
        zone: ZoneId,
        disabledCalendarIds: Set<Long> = emptySet(),
        notifications: Map<Long, CalendarNotificationSettings> = emptyMap(),
        setTimeRules: Map<Long, List<SetTimeReminder>> = emptyMap(),
        calendarDefaults: Map<Long, CalendarDefaults> = emptyMap(),
    ): List<ReminderTrigger> {
        val triggers = mutableListOf<ReminderTrigger>()

        events.forEach { event ->
            if (event.calendarId in disabledCalendarIds || event.isDeclined) return@forEach
            if (notifications[event.calendarId]?.enabled == false) return@forEach

            val start = Instant.ofEpochMilli(event.beginMillis).atZone(zone)
            val startMinuteOfDay = start.hour * 60 + start.minute
            val rules = if (event.isAllDay) emptyList() else setTimeRules[event.eventId].orEmpty()

            // Provider rows that merely approximate a set-time rule.
            val approximated = rules.map { it.toApproximateMinutes(startMinuteOfDay) }.toSet()
            event.reminderMinutes.filter { it >= 0 && it !in approximated }.forEach { minutes ->
                triggers.add(
                    ReminderTrigger(
                        atMillis = event.beginMillis - minutes * 60_000L,
                        eventId = event.eventId,
                        beginMillis = event.beginMillis,
                        endMillis = event.endMillis,
                        isAllDay = event.isAllDay,
                        minutesBefore = minutes,
                    ),
                )
            }

            // Exact set-time triggers, on the wall-clock day they name.
            rules.forEach { rule ->
                val at = start.toLocalDate().minusDays(rule.daysBefore.toLong())
                    .atTime(rule.atTime).atZone(zone).toInstant().toEpochMilli()
                triggers.add(
                    ReminderTrigger(
                        atMillis = at,
                        eventId = event.eventId,
                        beginMillis = event.beginMillis,
                        endMillis = event.endMillis,
                        isAllDay = false,
                        minutesBefore = SET_TIME_TAG,
                    ),
                )
            }

            val hasReminder = event.reminderMinutes.any { it >= 0 } || rules.isNotEmpty()
            if (!hasReminder) {
                val at = if (event.isAllDay) {
                    val minuteOfDay = calendarDefaults[event.calendarId]?.allDayReminderMinuteOfDay
                        ?: DEFAULT_ALL_DAY_MINUTE_OF_DAY
                    // All-day instants are UTC midnights; remind on the local day.
                    val localDay: LocalDate = Instant.ofEpochMilli(event.beginMillis)
                        .atZone(java.time.ZoneOffset.UTC).toLocalDate()
                    localDay.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli()
                } else {
                    event.beginMillis - DEFAULT_MINUTES * 60_000L
                }
                triggers.add(
                    ReminderTrigger(
                        atMillis = at,
                        eventId = event.eventId,
                        beginMillis = event.beginMillis,
                        endMillis = event.endMillis,
                        isAllDay = event.isAllDay,
                        minutesBefore = DEFAULT_TAG,
                    ),
                )
            }
        }

        return triggers
            .filter { it.atMillis > now }
            .distinctBy { Triple(it.eventId, it.beginMillis, it.minutesBefore) }
            .sortedBy { it.atMillis }
    }

    /** Stable notification identity: one notification per event occurrence. */
    fun notificationId(eventId: Long, beginMillis: Long): Int =
        31 * eventId.hashCode() + java.lang.Long.hashCode(beginMillis)
}
