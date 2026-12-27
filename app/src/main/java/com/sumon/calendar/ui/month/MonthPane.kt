package com.sumon.calendar.ui.month

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.ViewSettings
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.dayLabel
import com.sumon.calendar.ui.common.rememberDateFormatter
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.common.rememberTimeFormatter
import com.sumon.calendar.ui.timeline.timelinePageSwipe
import java.time.LocalDate
import java.util.Locale

/**
 * The Month view: a swipeable grid (compact with a day list below or beside in
 * landscape, or full page with event bars), week numbers, and long-press to
 * select a run of days.
 */
@Composable
fun MonthPane(
    state: CalendarUiState,
    instances: List<EventInstance>,
    today: LocalDate,
    isFullPage: Boolean,
    viewSettings: ViewSettings,
    onSelectDay: (LocalDate) -> Unit,
    onSelectRange: (LocalDate, LocalDate) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleFullPage: () -> Unit,
    onWeekNumberClick: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onCreateEvent: (LocalDate) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val firstDayOfWeek = viewSettings.firstDayOfWeek
    val cells = remember(state.month, firstDayOfWeek) { buildMonthCells(state.month, firstDayOfWeek) }
    val weekNumbers = remember(cells, viewSettings.weekNumbers, firstDayOfWeek) {
        weekNumbersForRows(cells, viewSettings.weekNumbers, firstDayOfWeek)
    }
    val weekdayNames = remember(firstDayOfWeek) { weekdayLabels(firstDayOfWeek, Locale.getDefault()) }
    val showWeekNumbers = weekNumbers.isNotEmpty()
    val weekCount = (cells.size / 7).coerceAtLeast(1)

    // Every day each event covers, limited to the visible grid.
    val eventsByDay: Map<LocalDate, List<EventInstance>> = remember(instances, cells) {
        val first = cells.firstNotNullOfOrNull { it.date } ?: return@remember emptyMap()
        val last = cells.lastOrNull { it.date != null }?.date ?: first
        val map = mutableMapOf<LocalDate, MutableList<EventInstance>>()
        instances.forEach { instance ->
            val start = instance.startDate()
            if (start.isAfter(last)) return@forEach
            val end = minOf(instance.endDate(), last)
            var day = if (start.isBefore(first)) first else start
            var guard = 0
            while (!day.isAfter(end) && guard < 70) {
                map.getOrPut(day) { mutableListOf() }.add(instance)
                day = day.plusDays(1)
                guard++
            }
        }
        map.values.forEach { list -> list.sortWith(compareBy({ !it.isAllDay }, { it.startEpochMillis })) }
        map
    }
    val dayEvents = remember(instances, state.selectedDay) {
        instances.filter { !it.endDate().isBefore(state.selectedDay) && !it.startDate().isAfter(state.selectedDay) }
            .sortedWith(compareBy({ !it.isAllDay }, { it.startEpochMillis }))
    }
    val allHidden = state.calendars.isNotEmpty() && state.activeCalendarIds.isEmpty()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscapeSplit = !isFullPage && maxWidth >= 580.dp && maxWidth > maxHeight
        val compactRowHeight: Dp = if (isLandscapeSplit) {
            ((maxHeight - 76.dp) / weekCount).coerceIn(28.dp, 54.dp)
        } else {
            ((maxHeight * 0.48f) / weekCount).coerceIn(36.dp, 52.dp)
        }

        val gridContent: @Composable (Modifier) -> Unit = { gridContainerMod ->
            Column(modifier = gridContainerMod) {
                // Full-width weekday header so columns align pixel-for-pixel with MonthGrid.
                WeekdayLabelRow(
                    labels = weekdayNames,
                    leadingGap = showWeekNumbers,
                    modifier = Modifier.fillMaxWidth(),
                )

                AnimatedContent(
                    targetState = state.month,
                    transitionSpec = {
                        if (targetState > initialState) {
                            (slideInHorizontally { width -> width } + fadeIn())
                                .togetherWith(slideOutHorizontally { width -> -width } + fadeOut())
                        } else {
                            (slideInHorizontally { width -> -width } + fadeIn())
                                .togetherWith(slideOutHorizontally { width -> width } + fadeOut())
                        }
                    },
                    modifier = (if (isFullPage) Modifier.weight(1f) else if (isLandscapeSplit) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier)
                        .fillMaxWidth()
                        .timelinePageSwipe(onSwipeLeft = onNextMonth, onSwipeRight = onPreviousMonth),
                    label = "monthSwipeTransition",
                ) { targetMonth ->
                    val targetCells = remember(targetMonth, firstDayOfWeek) { buildMonthCells(targetMonth, firstDayOfWeek) }
                    val targetWeekNumbers = remember(targetCells, viewSettings.weekNumbers, firstDayOfWeek) {
                        weekNumbersForRows(targetCells, viewSettings.weekNumbers, firstDayOfWeek)
                    }
                    val targetEventsByDay = remember(instances, targetCells) {
                        val firstCell = targetCells.firstNotNullOfOrNull { it.date } ?: LocalDate.MIN
                        val lastCell = targetCells.lastOrNull { it.date != null }?.date ?: LocalDate.MAX
                        val map = HashMap<LocalDate, MutableList<EventInstance>>()
                        for (instance in instances) {
                            val start = maxOf(instance.startDate(), firstCell)
                            val end = minOf(instance.endDate(), lastCell)
                            var day = start
                            var guard = 0
                            while (!day.isAfter(end) && guard < 70) {
                                map.getOrPut(day) { mutableListOf() }.add(instance)
                                day = day.plusDays(1)
                                guard++
                            }
                        }
                        map.values.forEach { list -> list.sortWith(compareBy({ !it.isAllDay }, { it.startEpochMillis })) }
                        map
                    }
                    MonthGrid(
                        cells = targetCells,
                        weekNumbers = targetWeekNumbers,
                        selectedDay = state.selectedDay,
                        selectedRange = null,
                        today = today,
                        eventsByDay = targetEventsByDay,
                        onSelectDay = onSelectDay,
                        onSelectRange = onSelectRange,
                        onWeekNumberClick = onWeekNumberClick,
                        onEventClick = onEventClick,
                        isFullPage = isFullPage,
                        compactRowHeight = compactRowHeight,
                    )
                }

                // Month paging arrows flank the layout toggle handle so weekday labels stay aligned.
                MonthHandleBar(
                    isFullPage = isFullPage,
                    selectedDay = state.selectedDay,
                    today = today,
                    dayEventCount = dayEvents.size,
                    onPreviousMonth = onPreviousMonth,
                    onNextMonth = onNextMonth,
                    onToggleFullPage = {
                        haptics.tick()
                        onToggleFullPage()
                    },
                )
            }
        }

        if (isLandscapeSplit) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridContent(Modifier.weight(1f).fillMaxHeight())
                DaySection(
                    date = state.selectedDay,
                    today = today,
                    events = dayEvents,
                    is24Hour = viewSettings.is24Hour,
                    noCalendars = allHidden,
                    onOpenSettings = onOpenSettings,
                    onEventClick = onEventClick,
                    onAddEvent = { onCreateEvent(state.selectedDay) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                gridContent(if (isFullPage) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth())
                if (!isFullPage) {
                    DaySection(
                        date = state.selectedDay,
                        today = today,
                        events = dayEvents,
                        is24Hour = viewSettings.is24Hour,
                        noCalendars = allHidden,
                        onOpenSettings = onOpenSettings,
                        onEventClick = onEventClick,
                        onAddEvent = { onCreateEvent(state.selectedDay) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthHandleBar(
    isFullPage: Boolean,
    selectedDay: LocalDate,
    today: LocalDate,
    dayEventCount: Int,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleFullPage: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPreviousMonth, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.previous_month),
            )
        }
        Surface(
            color = if (isFullPage) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleFullPage),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp, horizontal = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
                )
                if (isFullPage) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        val summary = if (dayEventCount > 0) {
                            pluralStringResource(R.plurals.events_count, dayEventCount, dayEventCount)
                        } else {
                            stringResource(R.string.no_events_hint)
                        }
                        Text(
                            text = "${dayLabel(selectedDay, today)} · $summary",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        IconButton(onClick = onNextMonth, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.next_month),
            )
        }
    }
}

@Composable
private fun DaySection(
    date: LocalDate,
    today: LocalDate,
    events: List<EventInstance>,
    is24Hour: Boolean,
    noCalendars: Boolean,
    onOpenSettings: () -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onAddEvent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeFormatter = rememberTimeFormatter(is24Hour)
    val dateFormatter = rememberDateFormatter()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${dayLabel(date, today)} · ${date.format(dateFormatter)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (events.isNotEmpty()) {
                Text(
                    text = pluralStringResource(R.plurals.events_count, events.size, events.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }

        if (noCalendars) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.all_calendars_disabled_hint),
                    textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.manage_calendars))
                }
            }
        } else if (events.isEmpty()) {
            Text(
                text = stringResource(R.string.no_events_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAddEvent)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                items(events, key = { "${it.eventId}-${it.startEpochMillis}" }) { event ->
                    EventCard(event = event, timeFormatter = timeFormatter, onClick = { onEventClick(event) })
                }
            }
        }
    }
}

@Composable
private fun EventCard(
    event: EventInstance,
    timeFormatter: java.time.format.DateTimeFormatter,
    onClick: () -> Unit,
) {
    val accent = colorFor(event.color)
    val zone = remember { java.time.ZoneId.systemDefault() }
    val timeText = if (event.isAllDay) {
        stringResource(R.string.all_day)
    } else {
        val start = event.startInstant().atZone(zone).toLocalTime()
        val end = event.endInstant().atZone(zone).toLocalTime()
        "${timeFormatter.format(start)} – ${timeFormatter.format(end)}"
    }

    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        border = if (event.isOutlined) {
            BorderStroke(1.dp, accent)
        } else {
            CardDefaults.outlinedCardBorder()
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(accent),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = event.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (!event.location.isNullOrBlank()) {
                        Text(
                            text = event.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionBanner(onRequestPermission: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(R.string.permission_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(onClick = onRequestPermission, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.grant_permission))
            }
        }
    }
}
