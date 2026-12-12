package com.sumon.calendar.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.sumon.calendar.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

object Formatters {
    fun time(is24Hour: Boolean): DateTimeFormatter =
        DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault())

    fun date(style: FormatStyle = FormatStyle.MEDIUM): DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(style).withLocale(Locale.getDefault())

    fun pattern(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern, Locale.getDefault())

    /** "13:00" in 24-hour format, "1 PM" in 12-hour format — used by timeline rulers. */
    fun hourLabel(hour: Int, is24Hour: Boolean): String =
        if (is24Hour) String.format(Locale.getDefault(), "%02d:00", hour)
        else "${if (hour % 12 == 0) 12 else hour % 12} ${if (hour < 12) "AM" else "PM"}"

    fun weekdayShort(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    fun weekdayLong(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.getDefault())

    fun monthYear(): DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    fun monthYear(month: YearMonth): String = month.format(monthYear())

    /** 09:00 → "9 AM"/"9:00"; 21:30 → "9:30 PM"/"21:30" from a minute-of-day value. */
    fun minuteOfDayLabel(minuteOfDay: Int, is24Hour: Boolean): String =
        LocalTime.of(minuteOfDay / 60, minuteOfDay % 60).format(time(is24Hour))
}

private const val MILLIS_PER_DAY = 86_400_000L

/** Material date pickers work in whole UTC days. */
fun LocalDate.toPickerMillis(): Long = toEpochDay() * MILLIS_PER_DAY

/** Inverse of [toPickerMillis]. */
fun pickerMillisToLocalDate(millis: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(millis, MILLIS_PER_DAY))

@Composable
fun rememberTimeFormatter(is24Hour: Boolean): DateTimeFormatter = remember(is24Hour) { Formatters.time(is24Hour) }

@Composable
fun rememberDateFormatter(): DateTimeFormatter = remember { Formatters.date() }

/** Default colour used when neither event nor calendar carries one. */
val DefaultEventColor: Color = Color(0xFF4285F4)

fun colorFor(argb: Int?): Color = if (argb != null && argb != 0) Color(argb) else DefaultEventColor

/** Relative day label: Today / Tomorrow / Yesterday / formatted date. */
@Composable
fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> stringResource(R.string.today)
    today.plusDays(1) -> stringResource(R.string.tomorrow)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> date.format(Formatters.date())
}

/** "in 25 min", "in 2 hours", "in 3 days" for a moment in the future. */
@Composable
fun startsInText(now: LocalDateTime, start: LocalDateTime): String {
    val minutes = java.time.Duration.between(now, start).toMinutes()
    return when {
        minutes <= 1 -> stringResource(R.string.alarm_starting)
        minutes < 60 -> stringResource(R.string.widget_in_minutes, minutes.toInt())
        minutes < 24 * 60 -> stringResource(R.string.widget_in_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.widget_in_days, (minutes / (24 * 60)).toInt())
    }
}

/** A minutes-before offset as "10 min", "1 hour", "2 days", "3 weeks". */
@Composable
fun leadTimeLabel(minutes: Int): String {
    val weeks = minutes / (7 * 24 * 60)
    val days = minutes / (24 * 60)
    val hours = minutes / 60
    return when {
        minutes == 0 -> stringResource(R.string.at_time_of_event)
        minutes < 60 -> pluralStringResource(R.plurals.minutes_short, minutes, minutes)
        minutes < 24 * 60 -> pluralStringResource(R.plurals.hours_short, hours, hours) +
            remainderMinutes(minutes % 60)
        weeks > 0 && minutes % (7 * 24 * 60) == 0 ->
            pluralStringResource(R.plurals.weeks_short, weeks, weeks)
        else -> pluralStringResource(R.plurals.days_short, days, days) + remainderMinutes(minutes % (24 * 60))
    }
}

@Composable
private fun remainderMinutes(remaining: Int): String =
    if (remaining == 0) "" else " " + pluralStringResource(R.plurals.minutes_short, remaining, remaining)

/** A duration in minutes as "1 h 30 min". */
@Composable
fun durationLabel(minutes: Long): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        minutes < 60 -> pluralStringResource(R.plurals.minutes_short, minutes.toInt(), minutes.toInt())
        rest == 0L -> pluralStringResource(R.plurals.hours_short, hours.toInt(), hours.toInt())
        else -> pluralStringResource(R.plurals.hours_short, hours.toInt(), hours.toInt()) + " " +
            pluralStringResource(R.plurals.minutes_short, rest.toInt(), rest.toInt())
    }
}
