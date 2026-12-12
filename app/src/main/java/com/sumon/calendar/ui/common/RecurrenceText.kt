package com.sumon.calendar.ui.common

import android.content.Context
import com.sumon.calendar.R
import com.sumon.calendar.domain.RecurrenceEnd
import com.sumon.calendar.domain.RecurrenceFreq
import com.sumon.calendar.domain.SimpleRecurrence
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Localised description of a parsed rule, e.g. "weekly on Tuesday, 8 times".
 * The first character is not capitalised; callers do that where a sentence starts.
 */
fun recurrenceText(
    context: Context,
    simple: SimpleRecurrence,
    weekdayName: (DayOfWeek) -> String = Formatters::weekdayLong,
): String {
    val resources = context.resources
    val interval = simple.interval
    val base = when (simple.freq) {
        RecurrenceFreq.Daily -> if (interval == 1) {
            context.getString(R.string.recurrence_daily)
        } else {
            resources.getQuantityString(R.plurals.recurrence_every_days, interval, interval)
        }
        RecurrenceFreq.Weekly -> if (interval == 1) {
            context.getString(R.string.recurrence_weekly)
        } else {
            resources.getQuantityString(R.plurals.recurrence_every_weeks, interval, interval)
        }
        RecurrenceFreq.Monthly -> if (interval == 1) {
            context.getString(R.string.recurrence_monthly)
        } else {
            resources.getQuantityString(R.plurals.recurrence_every_months, interval, interval)
        }
        RecurrenceFreq.Yearly -> if (interval == 1) {
            context.getString(R.string.recurrence_yearly)
        } else {
            resources.getQuantityString(R.plurals.recurrence_every_years, interval, interval)
        }
    }
    val ordinal = simple.monthlyOrdinal
    val freqText = when {
        simple.freq == RecurrenceFreq.Monthly && ordinal != null && simple.byDays.size == 1 ->
            context.getString(R.string.recurrence_monthly_on_nth, base, ordinalText(context, ordinal), weekdayName(simple.byDays.first()))
        simple.byDays.isNotEmpty() -> context.getString(
            R.string.recurrence_on_days,
            base,
            simple.byDays.sortedBy { it.value }.joinToString(", ") { weekdayName(it) },
        )
        else -> base
    }
    return when (val end = simple.end) {
        RecurrenceEnd.Never -> freqText
        is RecurrenceEnd.Until -> context.getString(
            R.string.recurrence_until,
            freqText,
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(end.date),
        )
        is RecurrenceEnd.Count -> resources.getQuantityString(R.plurals.recurrence_count, end.times, freqText, end.times)
    }
}

/** "1st"…"5th" and "last" for monthly-by-position rules (-1 = last), capitalised. */
fun ordinalText(context: Context, ordinal: Int?): String {
    val resources = context.resources
    return when (ordinal) {
        1 -> context.getString(R.string.ordinal_first)
        2 -> context.getString(R.string.ordinal_second)
        3 -> context.getString(R.string.ordinal_third)
        4 -> context.getString(R.string.ordinal_fourth)
        5 -> context.getString(R.string.ordinal_fifth)
        -1 -> context.getString(R.string.ordinal_last)
        else -> context.getString(R.string.ordinal_nth, ordinal ?: 1)
    }
}
