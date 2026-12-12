package com.sumon.calendar.ui.timeline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.ViewSettings
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.FormatStyle

/**
 * A paged hour grid: Day (one day), Multi-day (N days from the selected day)
 * and Week (the week containing the selected day) all use this screen. The
 * date itself is shown by the top bar; this page keeps the arrows and, when
 * there is one, a subtitle such as the week number.
 */
@Composable
fun TimelineScreen(
    days: List<LocalDate>,
    subtitle: String?,
    selectedDay: LocalDate,
    instances: List<EventInstance>,
    settings: ViewSettings,
    today: LocalDate,
    onEventClick: (EventInstance) -> Unit,
    onTimeSlotClick: (LocalDate, LocalTime) -> Unit,
    onTimeRangeSelected: (LocalDate, Int, Int) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onEventMoved: (EventInstance, Long, Long) -> Unit,
    onAllDayMoved: (EventInstance, Int) -> Unit,
    onAllDayToTimed: (EventInstance, LocalDate, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // Page header: previous · subtitle · next
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.previous_day),
                )
            }
            Text(
                text = subtitle.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = if (today in days) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.next_day),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .timelinePageSwipe(onSwipeLeft = onNext, onSwipeRight = onPrevious),
        ) {
            TimelineView(
                days = days,
                instances = instances,
                baseHourHeight = settings.hourHeightDp.dp,
                fitWholeDay = settings.fitWholeDay,
                visibleStartHour = settings.visibleStartHour,
                visibleEndHour = settings.visibleEndHour,
                hourLines = settings.hourLines,
                is24Hour = settings.is24Hour,
                dimPast = settings.dimPastEvents,
                dragEnabled = settings.dragReschedule,
                selectedDay = selectedDay,
                today = today,
                onSelectDay = onSelectDay,
                onEventClick = onEventClick,
                onTimeSlotClick = onTimeSlotClick,
                onTimeRangeSelected = onTimeRangeSelected,
                onEventMoved = onEventMoved,
                onAllDayMoved = onAllDayMoved,
                onAllDayToTimed = onAllDayToTimed,
            )
        }
    }
}

/** "Mon 8 – Sun 14 Dec 2026", collapsing the repeated month and year. */
fun dateRangeTitle(first: LocalDate, last: LocalDate): String {
    val monthDay = Formatters.pattern("MMM d")
    val full = Formatters.date(FormatStyle.MEDIUM)
    return when {
        first.month == last.month && first.year == last.year ->
            "${first.format(monthDay)} – ${last.format(monthDay)}, ${last.year}"
        first.year == last.year ->
            "${first.format(monthDay)} – ${last.format(monthDay)}, ${last.year}"
        else -> "${first.format(full)} – ${last.format(full)}"
    }
}

/** The seven days of the week containing [date], starting on [firstDayOfWeek]. */
fun weekDaysFor(date: LocalDate, firstDayOfWeek: java.time.DayOfWeek): List<LocalDate> {
    val start = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(firstDayOfWeek))
    return (0..6).map { start.plusDays(it.toLong()) }
}

/** End of a slot created from an empty-hour tap, kept on the same day. */
fun slotEnd(start: LocalTime, durationMinutes: Int): LocalTime {
    val latest = LocalTime.of(23, 59)
    val end = start.plusMinutes(durationMinutes.toLong())
    return if (end.isAfter(start)) minOf(end, latest) else latest
}
