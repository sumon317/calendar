package com.sumon.calendar.ui.agenda

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.dayLabel
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.common.rememberTimeFormatter
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

/** One entry of the agenda list. */
private sealed interface AgendaItem {
    data object LoadEarlier : AgendaItem
    data class Header(val date: LocalDate) : AgendaItem
    data class Event(val day: LocalDate, val instance: EventInstance) : AgendaItem
    data class EmptyDay(val date: LocalDate) : AgendaItem
    data class Footer(val text: String) : AgendaItem
}

/** Days ahead of the anchor the agenda always covers. */
private const val WINDOW_DAYS = 60L

/**
 * A continuous list of days and their events: every day that has events plus
 * today. A button at the top loads earlier days and the list keeps its place
 * while they are inserted above.
 */
@Composable
fun AgendaScreen(
    instances: List<EventInstance>,
    windowStart: LocalDate,
    today: LocalDate,
    is24Hour: Boolean,
    dimPast: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onLoadEarlier: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeFormatter = rememberTimeFormatter(is24Hour)
    val dateFormatter = remember { Formatters.date() }

    val firstDay = minOf(windowStart, today)
    val lastDay = maxOf(windowStart.plusDays(WINDOW_DAYS), today.plusDays(WINDOW_DAYS))

    // Every day each event covers inside the visible agenda window, all-day first then by start time.
    val byDay: Map<LocalDate, List<EventInstance>> = remember(instances, firstDay, lastDay) {
        val map = mutableMapOf<LocalDate, MutableList<EventInstance>>()
        instances.forEach { instance ->
            val start = instance.startDate()
            val end = instance.endDate()
            if (end.isBefore(firstDay) || start.isAfter(lastDay)) return@forEach
            var day = if (start.isBefore(firstDay)) firstDay else start
            val clampedEnd = if (end.isAfter(lastDay)) lastDay else end
            while (!day.isAfter(clampedEnd)) {
                map.getOrPut(day) { mutableListOf() }.add(instance)
                day = day.plusDays(1)
            }
        }
        map.values.forEach { list -> list.sortWith(compareBy({ !it.isAllDay }, { it.startEpochMillis })) }
        map
    }

    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val items: List<AgendaItem> = remember(byDay, firstDay, lastDay, today) {
        buildList {
            add(AgendaItem.LoadEarlier)
            var hasEvents = false
            var day = firstDay
            while (!day.isAfter(lastDay)) {
                val events = byDay[day].orEmpty()
                if (events.isNotEmpty()) {
                    hasEvents = true
                    add(AgendaItem.Header(day))
                    events.forEach { add(AgendaItem.Event(day, it)) }
                } else if (day == today) {
                    add(AgendaItem.Header(day))
                    add(AgendaItem.EmptyDay(day))
                }
                day = day.plusDays(1)
            }
            if (!hasEvents) add(AgendaItem.Footer("none"))
        }
    }

    val listState = rememberLazyListState()

    // Keep the reader's place when earlier days load asynchronously at the top.
    var pendingAnchor by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(items) {
        val anchor = pendingAnchor
        if (anchor != null) {
            val targetIdx = items.indexOfFirst { agendaKey(it, 0) == anchor.first }
            if (targetIdx > 1) {
                listState.scrollToItem(targetIdx, anchor.second)
                pendingAnchor = null
            }
        }
    }

    // Open on today's section once it is available.
    val todayIndex = items.indexOfFirst { it is AgendaItem.Header && it.date == today }
    var openedOnToday by remember { mutableStateOf(false) }
    LaunchedEffect(todayIndex) {
        if (!openedOnToday && todayIndex > 0) {
            listState.scrollToItem(todayIndex)
            openedOnToday = true
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(
            count = items.size,
            key = { index -> agendaKey(items[index], index) },
            contentType = { index -> items[index]::class },
        ) { index ->
            when (val item = items[index]) {
                AgendaItem.LoadEarlier -> TextButton(
                    onClick = {
                        val anchorIdx = listState.firstVisibleItemIndex.coerceAtLeast(1)
                        items.getOrNull(anchorIdx)?.let { anchorItem ->
                            val offset = if (listState.firstVisibleItemIndex == anchorIdx) listState.firstVisibleItemScrollOffset else 0
                            pendingAnchor = agendaKey(anchorItem, anchorIdx) to offset
                        }
                        onLoadEarlier()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(imageVector = Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.agenda_show_earlier))
                }

                is AgendaItem.Header -> AgendaDayHeader(
                    date = item.date,
                    today = today,
                    dateFormatter = dateFormatter,
                    onClick = { onDayClick(item.date) },
                )

                is AgendaItem.EmptyDay -> AgendaEmptyDayRow(onClick = { onDayClick(item.date) })

                is AgendaItem.Event -> AgendaEventRow(
                    event = item.instance,
                    day = item.day,
                    timeFormatter = timeFormatter,
                    dimmed = dimPast && item.instance.endEpochMillis < nowMillis,
                    onClick = { onEventClick(item.instance) },
                )

                is AgendaItem.Footer -> Text(
                    text = stringResource(R.string.agenda_no_more_events, WINDOW_DAYS),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                )
            }
        }
    }
}

private fun agendaKey(item: AgendaItem, index: Int): String = when (item) {
    AgendaItem.LoadEarlier -> "earlier"
    is AgendaItem.Header -> "header-${item.date}"
    is AgendaItem.EmptyDay -> "empty-${item.date}"
    is AgendaItem.Event -> "event-${item.day}-${item.instance.eventId}-${item.instance.startEpochMillis}"
    is AgendaItem.Footer -> "footer-$index"
}

@Composable
private fun AgendaDayHeader(
    date: LocalDate,
    today: LocalDate,
    dateFormatter: DateTimeFormatter,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = dayLabel(date, today),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = dateFormatter.format(date),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AgendaEmptyDayRow(onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Coffee,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.agenda_empty_day),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.add_event),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun AgendaEventRow(
    event: EventInstance,
    day: LocalDate,
    timeFormatter: DateTimeFormatter,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val color = colorFor(event.color)
    val outlined = event.isOutlined
    val timeText = agendaEventTimeLabel(
        event = event,
        day = day,
        timeFormatter = timeFormatter,
        allDayLabel = stringResource(R.string.all_day),
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (outlined) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
        ),
        border = if (outlined) BorderStroke(1.dp, color) else null,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.5f else 1f)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                )
                Spacer(Modifier.height(2.dp))
                val subText = if (!event.location.isNullOrBlank()) "$timeText · ${event.location}" else timeText
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun agendaEventTimeLabel(
    event: EventInstance,
    day: LocalDate,
    timeFormatter: DateTimeFormatter,
    allDayLabel: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (event.isAllDay) return allDayLabel
    val startZoned = event.startInstant().atZone(zone)
    val endZoned = event.endInstant().atZone(zone)
    val startDate = startZoned.toLocalDate()
    val endDate = endZoned.toLocalDate()
    return when {
        startDate == endDate -> "${timeFormatter.format(startZoned.toLocalTime())} – ${timeFormatter.format(endZoned.toLocalTime())}"
        day == startDate -> "${timeFormatter.format(startZoned.toLocalTime())} →"
        day == endDate -> "→ ${timeFormatter.format(endZoned.toLocalTime())}"
        else -> allDayLabel
    }
}
