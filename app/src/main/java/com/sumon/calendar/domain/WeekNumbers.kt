package com.sumon.calendar.domain

import com.sumon.calendar.data.settings.WeekNumberMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/** Week numbering per the user's setting: Automatic, ISO 8601 or US. */
object WeekNumbers {

    fun weekFields(mode: WeekNumberMode, locale: Locale, firstDayOfWeek: DayOfWeek?): WeekFields = when (mode) {
        WeekNumberMode.None, WeekNumberMode.Automatic ->
            // An explicit "start week on" choice defines the numbering too.
            if (firstDayOfWeek != null) WeekFields.of(firstDayOfWeek, 1) else WeekFields.of(locale)
        WeekNumberMode.Iso -> WeekFields.ISO
        WeekNumberMode.Us -> WeekFields.of(DayOfWeek.SUNDAY, 1)
    }

    /** The week number of the week containing [date], or null when numbers are off. */
    fun weekNumber(
        date: LocalDate,
        mode: WeekNumberMode,
        locale: Locale,
        firstDayOfWeek: DayOfWeek? = null,
    ): Int? {
        if (mode == WeekNumberMode.None) return null
        return date.get(weekFields(mode, locale, firstDayOfWeek).weekOfWeekBasedYear())
    }

    /** The week number to print for a month row: the one of its first real day. */
    fun weekNumberForRow(
        dates: List<LocalDate?>,
        mode: WeekNumberMode,
        locale: Locale,
        firstDayOfWeek: DayOfWeek? = null,
    ): Int? {
        val first = dates.filterNotNull().minOrNull() ?: return null
        return weekNumber(first, mode, locale, firstDayOfWeek)
    }
}
