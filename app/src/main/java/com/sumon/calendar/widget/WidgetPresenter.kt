package com.sumon.calendar.widget

import android.content.Context
import com.sumon.calendar.R
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.settings.firstDayOfWeek
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.Formatters
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters

/** One event as a widget row. Times are already formatted for the user's clock setting. */
data class EventRow(
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val title: String,
    val timeText: String,
    val color: Int,
    val location: String?,
    val isAllDay: Boolean,
    val isDimmed: Boolean,
)

/** A day heading followed by its events, for agenda-style widgets. */
data class DaySection(
    val date: LocalDate,
    val label: String,
    val rows: List<EventRow>,
    /** Events left out because the widget is too small for them. */
    val hiddenCount: Int,
)

/** One cell of a month grid. */
data class DaySlot(
    val date: LocalDate,
    val dayOfMonth: Int,
    val isToday: Boolean,
    val isSelected: Boolean,
    val isInMonth: Boolean,
    /** Colours of that day's events, all-day and multi-day ones first, at most [WidgetPresenter.MAX_BARS]. */
    val eventColors: List<Int>,
    val overflow: Int,
)

/** What the countdown widget counts down to. */
data class CountdownInfo(
    val eventId: Long?,
    val beginMillis: Long,
    val endMillis: Long,
    val title: String,
    val whenText: String,
    val remainingText: String,
    val color: Int,
    /** True when the counted-down event is running right now. */
    val isRunning: Boolean,
)

/** Events loaded once per update, shared by every widget kind. */
data class WidgetData(
    val events: List<EventInstance>,
    val hasPermission: Boolean,
    /** True when the calendar filter selects no enabled calendar. */
    val noCalendars: Boolean,
) {
    companion object {
        val EMPTY = WidgetData(emptyList(), hasPermission = true, noCalendars = false)
    }
}

/**
 * Turns raw instances into what each widget draws. Pure functions over the
 * loaded window so the Glance widget and the in-app preview agree.
 */
object WidgetPresenter {

    const val MAX_BARS = 4

    /** Loads the events visible to a widget: the configured calendars, else every enabled one. */
    suspend fun load(context: Context, config: WidgetConfig, from: LocalDate, days: Long): WidgetData {
        val repository = LocalCalendarRepository(context)
        if (!repository.hasPermissions()) return WidgetData(emptyList(), hasPermission = false, noCalendars = false)
        val enabled = runCatching { repository.getCalendars().filter { it.isEnabled }.map { it.id }.toSet() }
            .getOrDefault(emptySet())
        val wanted = if (config.calendarIds.isEmpty()) enabled else enabled.intersect(config.calendarIds)
        if (wanted.isEmpty()) return WidgetData(emptyList(), hasPermission = true, noCalendars = true)
        val zone = ZoneId.systemDefault()
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = from.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = runCatching { repository.getEventInstancesInRange(start, end, null, wanted) }.getOrDefault(emptyList())
        return WidgetData(events, hasPermission = true, noCalendars = false)
    }

    fun is24Hour(context: Context): Boolean {
        val setting = com.sumon.calendar.data.settings.AppSettings(context).timeFormat
        return when (setting) {
            com.sumon.calendar.data.settings.TimeFormatSetting.Hours12 -> false
            com.sumon.calendar.data.settings.TimeFormatSetting.Hours24 -> true
            com.sumon.calendar.data.settings.TimeFormatSetting.System -> android.text.format.DateFormat.is24HourFormat(context)
        }
    }

    fun firstDayOfWeek(context: Context): DayOfWeek =
        com.sumon.calendar.data.settings.AppSettings(context).firstDayOfWeek()

    /** Declined and cancelled events are not shown on the home screen. */
    fun visible(events: List<EventInstance>): List<EventInstance> = events.filterNot { it.isCrossedOut }

    fun row(context: Context, event: EventInstance, now: LocalDateTime, is24Hour: Boolean, relative: Boolean = false): EventRow {
        val zone = ZoneId.systemDefault()
        val start = LocalDateTime.ofInstant(event.startInstant(), zone)
        val end = LocalDateTime.ofInstant(event.endInstant(), zone)
        // An event ending at midnight still reads as the previous day's.
        val sameDay = start.toLocalDate() == end.toLocalDate() ||
            (end.toLocalDate() == start.toLocalDate().plusDays(1) && end.toLocalTime() == LocalTime.MIDNIGHT)
        val timeText = when {
            event.isAllDay -> context.getString(R.string.all_day)
            relative -> relativeDayTime(context, start, now, is24Hour)
            sameDay -> "${formatTime(start, is24Hour)} – ${formatTime(end, is24Hour)}"
            else -> "${shortDate(start.toLocalDate())} ${formatTime(start, is24Hour)} – " +
                "${shortDate(end.toLocalDate())} ${formatTime(end, is24Hour)}"
        }
        return EventRow(
            eventId = event.eventId,
            beginMillis = event.startEpochMillis,
            endMillis = event.endEpochMillis,
            title = event.title.ifBlank { context.getString(R.string.untitled_event) },
            timeText = timeText,
            color = event.color,
            location = event.location?.takeIf { it.isNotBlank() },
            isAllDay = event.isAllDay,
            isDimmed = end.isBefore(now),
        )
    }

    /** "09:00" for today, "Tomorrow 09:00", "Fri 09:00", "12 Dec 09:00" otherwise. */
    fun relativeDayTime(context: Context, start: LocalDateTime, now: LocalDateTime, is24Hour: Boolean): String {
        val today = now.toLocalDate()
        val day = when (start.toLocalDate()) {
            today -> ""
            today.plusDays(1) -> context.getString(R.string.tomorrow) + " "
            else -> if (start.year == today.year && start.toLocalDate().isBefore(today.plusDays(7))) {
                Formatters.weekdayShort(start.dayOfWeek) + " "
            } else {
                shortDate(start.toLocalDate()) + " "
            }
        }
        return day + formatTime(start, is24Hour)
    }

    /** Sections per day for [days] days from [firstDay]; all-day events lead each day. */
    fun agenda(
        context: Context,
        data: WidgetData,
        firstDay: LocalDate,
        days: Int,
        now: LocalDateTime,
        is24Hour: Boolean,
        maxRowsPerDay: Int = Int.MAX_VALUE,
    ): List<DaySection> {
        val events = visible(data.events)
        val today = now.toLocalDate()
        return (0 until days).mapNotNull { offset ->
            val date = firstDay.plusDays(offset.toLong())
            val dayEvents = events.filter { it.occursOn(date) }
                .sortedWith(compareBy({ !it.isAllDay }, { it.startEpochMillis }))
            if (dayEvents.isEmpty() && offset > 0) return@mapNotNull null
            val rows = dayEvents.take(maxRowsPerDay).map { row(context, it, now, is24Hour) }
            DaySection(
                date = date,
                label = dayLabel(context, date, today),
                rows = rows,
                hiddenCount = (dayEvents.size - rows.size).coerceAtLeast(0),
            )
        }
    }

    /** Today's events that have not ended yet, and the first one of tomorrow. */
    fun today(context: Context, data: WidgetData, now: LocalDateTime, is24Hour: Boolean): Pair<List<EventRow>, EventRow?> {
        val events = visible(data.events)
        val today = now.toLocalDate()
        val rows = events.filter { it.occursOn(today) && LocalDateTime.ofInstant(it.endInstant(), ZoneId.systemDefault()).isAfter(now) }
            .sortedWith(compareBy({ !it.isAllDay }, { it.startEpochMillis }))
            .map { row(context, it, now, is24Hour) }
        val tomorrow = today.plusDays(1)
        val firstTomorrow = events.filter { it.occursOn(tomorrow) }
            .minByOrNull { it.startEpochMillis }
            ?.let { row(context, it, now, is24Hour) }
        return rows to firstTomorrow
    }

    /** Events that have not started yet, soonest first. Running all-day events are skipped. */
    fun upcoming(context: Context, data: WidgetData, now: LocalDateTime, is24Hour: Boolean, count: Int): List<EventRow> {
        val nowMillis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return visible(data.events)
            .filter { it.startEpochMillis > nowMillis || (it.isAllDay && it.occursOn(now.toLocalDate())) }
            .sortedBy { it.startEpochMillis }
            .take(count)
            .map { row(context, it, now, is24Hour, relative = true) }
    }

    /**
     * Weeks of [month], each with seven slots. [events] may reach beyond the
     * month; leading and trailing days come from the neighbouring months.
     */
    fun monthGrid(
        data: WidgetData,
        month: YearMonth,
        firstDayOfWeek: DayOfWeek,
        today: LocalDate,
        selected: LocalDate?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<List<DaySlot>> {
        val first = month.atDay(1)
        val gridStart = first.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val cells = (0 until 42).map { gridStart.plusDays(it.toLong()) }
            .take(((month.atEndOfMonth().toEpochDay() - gridStart.toEpochDay()) / 7 + 1).toInt() * 7)
        val events = visible(data.events)
        return cells.chunked(7).map { week ->
            week.map { date ->
                val dayEvents = events.filter { it.occursOn(date) }
                    .sortedWith(compareBy({ !it.isAllDay }, { it.startEpochMillis }))
                DaySlot(
                    date = date,
                    dayOfMonth = date.dayOfMonth,
                    isToday = date == today,
                    isSelected = date == selected,
                    isInMonth = YearMonth.from(date) == month,
                    eventColors = dayEvents.take(MAX_BARS).map { it.color },
                    overflow = (dayEvents.size - MAX_BARS).coerceAtLeast(0),
                )
            }
        }
    }

    /** Seven days from [start]. */
    fun weekDays(start: LocalDate, firstDayOfWeek: DayOfWeek): List<LocalDate> {
        val weekStart = start.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        return (0..6).map { weekStart.plusDays(it.toLong()) }
    }

    /**
     * The countdown target: the next event to start, or the chosen event's
     * next occurrence. [skip] steps past the first events for a widget that
     * offers a "show the one after" button.
     */
    fun countdown(
        context: Context,
        data: WidgetData,
        now: LocalDateTime,
        target: String,
        is24Hour: Boolean,
        skip: Int = 0,
    ): CountdownInfo? {
        val events = visible(data.events)
        val nowMillis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val chosenId = target.toLongOrNull()
        val candidates = if (chosenId != null) {
            events.filter { it.eventId == chosenId && it.endEpochMillis > nowMillis }.sortedBy { it.startEpochMillis }
        } else {
            events.filter { it.startEpochMillis > nowMillis }.sortedBy { it.startEpochMillis }
        }
        val event = candidates.getOrNull(skip.coerceAtLeast(0)) ?: candidates.lastOrNull() ?: return null

        val start = LocalDateTime.ofInstant(event.startInstant(), ZoneId.systemDefault())
        val running = !event.isAllDay && event.startEpochMillis <= nowMillis
        return CountdownInfo(
            eventId = event.eventId,
            beginMillis = event.startEpochMillis,
            endMillis = event.endEpochMillis,
            title = event.title.ifBlank { context.getString(R.string.untitled_event) },
            whenText = relativeDayTime(context, start, now, is24Hour),
            remainingText = if (running) {
                context.getString(R.string.widget_countdown_now)
            } else {
                remainingLabel(context, Duration.between(now, if (event.isAllDay) start.toLocalDate().atStartOfDay() else start))
            },
            color = event.color,
            isRunning = running,
        )
    }

    /** "2 d 3 h", "45 min", "1 h 5 min". */
    fun remainingLabel(context: Context, duration: Duration): String {
        val minutes = duration.toMinutes().coerceAtLeast(0)
        val days = minutes / (24 * 60)
        val hours = (minutes % (24 * 60)) / 60
        val mins = minutes % 60
        return when {
            days > 0 -> context.getString(R.string.widget_remaining_days, days.toInt(), hours.toInt())
            hours > 0 -> context.getString(R.string.widget_remaining_hours, hours.toInt(), mins.toInt())
            else -> context.getString(R.string.widget_in_minutes, mins.toInt())
        }
    }

    fun dayLabel(context: Context, date: LocalDate, today: LocalDate): String = when (date) {
        today -> context.getString(R.string.today)
        today.plusDays(1) -> context.getString(R.string.tomorrow)
        else -> Formatters.weekdayLong(date.dayOfWeek) + ", " + shortDate(date)
    }

    fun shortDate(date: LocalDate): String = date.format(Formatters.pattern("d MMM"))

    fun longDate(date: LocalDate): String = date.format(Formatters.date(FormatStyle.FULL))

    fun monthTitle(month: YearMonth): String = Formatters.monthYear(month)

    fun formatTime(time: LocalDateTime, is24Hour: Boolean): String =
        time.toLocalTime().format(Formatters.time(is24Hour))

    fun weekdayNarrow(date: LocalDate): String = Formatters.weekdayShort(date.dayOfWeek).take(2)

    /** Whether an instance covers [date] (all-day ends are exclusive). */
    private fun EventInstance.occursOn(date: LocalDate): Boolean =
        !startDate().isAfter(date) && !endDate().isBefore(date)
}
