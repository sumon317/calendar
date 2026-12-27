package com.sumon.calendar.ui.timeline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumon.calendar.R
import androidx.compose.ui.res.stringResource
import com.sumon.calendar.data.settings.HourLinesStyle
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.colorFor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/** One timed event placed in a day column: clipped minutes plus its overlap column. */
internal data class LaidOutEvent(
    val event: EventInstance,
    val startMinute: Int,
    val endMinute: Int,
    val column: Int,
    val columns: Int,
)

private fun minuteOfDay(epochMillis: Long, date: LocalDate, zone: ZoneId): Int {
    val zoned = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDateTime()
    return when {
        zoned.toLocalDate().isBefore(date) -> 0
        zoned.toLocalDate().isAfter(date) -> 24 * 60
        else -> zoned.hour * 60 + zoned.minute
    }
}

private fun overlapsDay(inst: EventInstance, date: LocalDate, zone: ZoneId): Boolean {
    val startDate = inst.startDate(zone)
    val endDate = inst.endDate(zone)
    return !date.isBefore(startDate) && !date.isAfter(endDate)
}

/**
 * Greedy overlap layout: events that overlap in time are grouped, each gets
 * its own column, and the group's width is split evenly between them.
 */
internal fun layoutDayEvents(events: List<EventInstance>, date: LocalDate, zone: ZoneId): List<LaidOutEvent> {
    val sorted = events.filterNot { it.isAllDay }
        .filter { overlapsDay(it, date, zone) }
        .sortedWith(compareBy({ it.startEpochMillis }, { -it.endEpochMillis }))

    val laid = mutableListOf<LaidOutEvent>()
    var group = mutableListOf<Pair<EventInstance, IntRange>>()
    var groupEnd = Int.MIN_VALUE

    fun flush() {
        if (group.isEmpty()) return
        val columnEnds = mutableListOf<Int>()
        val assigned = group.map { (event, range) ->
            var column = columnEnds.indexOfFirst { it <= range.first }
            if (column == -1) {
                column = columnEnds.size
                columnEnds.add(range.last)
            } else {
                columnEnds[column] = range.last
            }
            Triple(event, range, column)
        }
        val columns = columnEnds.size.coerceAtLeast(1)
        assigned.forEach { (event, range, column) ->
            laid.add(LaidOutEvent(event, range.first, range.last, column, columns))
        }
        group = mutableListOf()
    }

    sorted.forEach { event ->
        val start = minuteOfDay(event.startEpochMillis, date, zone)
        val end = minuteOfDay(event.endEpochMillis, date, zone).coerceAtLeast(start + 15)
        if (group.isNotEmpty() && start >= groupEnd) {
            flush()
            groupEnd = Int.MIN_VALUE
        }
        group.add(event to start..end)
        groupEnd = maxOf(groupEnd, end)
    }
    flush()
    return laid
}

/** Two-finger pinch that leaves single-finger scrolling and dragging alone. */
private suspend fun PointerInputScope.detectPinchZoom(onZoom: (Float) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                val zoom = event.calculateZoom()
                if (zoom != 1f) {
                    onZoom(zoom)
                    event.changes.forEach { it.consume() }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * The shared hour grid behind the Day, Multi-day and Week views: visible
 * hours, hour lines or grid, pinch-to-zoom hour height, a live current-time
 * line, dimmed past events, and long-press drag to move or resize events.
 */
@Composable
fun TimelineView(
    days: List<LocalDate>,
    instances: List<EventInstance>,
    baseHourHeight: Dp,
    fitWholeDay: Boolean,
    visibleStartHour: Int,
    visibleEndHour: Int,
    hourLines: HourLinesStyle,
    is24Hour: Boolean,
    dimPast: Boolean,
    dragEnabled: Boolean,
    selectedDay: LocalDate,
    today: LocalDate,
    onSelectDay: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onTimeSlotClick: (LocalDate, LocalTime) -> Unit,
    onTimeRangeSelected: (LocalDate, Int, Int) -> Unit,
    onEventMoved: (EventInstance, Long, Long) -> Unit,
    onAllDayMoved: (EventInstance, Int) -> Unit,
    onAllDayToTimed: (EventInstance, LocalDate, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zone = remember { ZoneId.systemDefault() }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            kotlinx.coroutines.delay(30_000)
        }
    }

    // Session zoom, reset whenever the setting changes.
    var zoom by remember(baseHourHeight, fitWholeDay) { mutableFloatStateOf(1f) }

    val startHour = visibleStartHour.coerceIn(0, 23)
    val endHour = visibleEndHour.coerceIn(startHour + 1, 24)
    val singleDay = days.size == 1
    val fontScale = density.fontScale.coerceIn(1f, 2.0f)
    val rulerWidth = when {
        singleDay -> (52f * fontScale).dp
        days.size >= 5 -> ((if (is24Hour) 36f else 46f) * fontScale).dp
        else -> (46f * fontScale).dp
    }

    // Drag-to-draft selection on an empty slot
    var draft by remember { mutableStateOf<DraftSelection?>(null) }

    val measuredHourPx = remember { floatArrayOf(with(density) { baseHourHeight.toPx() }) }
    val perDay: Map<LocalDate, List<EventInstance>> = remember(days, instances, zone) {
        days.associateWith { date -> instances.filter { overlapsDay(it, date, zone) } }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DayHeaderRow(
            days = days,
            selectedDay = selectedDay,
            today = today,
            rulerWidth = rulerWidth,
            onSelectDay = onSelectDay,
        )

        AllDayRow(
            days = days,
            allDayPerDay = perDay.mapValues { (_, list) -> list.filter { it.isAllDay } },
            rulerWidth = rulerWidth,
            dragEnabled = dragEnabled,
            onEventClick = onEventClick,
            onAllDayMoved = onAllDayMoved,
            onAllDayToTimed = { event, day, minute -> onAllDayToTimed(event, day, minute) },
            hourPxProvider = { measuredHourPx[0] },
        )

        // Events that fall outside the visible hours stay reachable here.
        OutsideHoursStrip(
            days = days,
            perDay = perDay,
            zone = zone,
            startHour = startHour,
            endHour = endHour,
            rulerWidth = rulerWidth,
            isBefore = true,
            onEventClick = onEventClick,
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val viewportHeight = maxHeight
            val hourHeight: Dp = if (fitWholeDay) {
                (viewportHeight / (endHour - startHour)).coerceIn(20.dp, 160.dp)
            } else {
                (baseHourHeight * zoom).coerceIn(24.dp, 160.dp)
            }
            val hourPx = with(density) { hourHeight.toPx() }
            val contentOverflows = hourHeight * (endHour - startHour) > viewportHeight
            SideEffect { measuredHourPx[0] = hourPx }
            val columnWidth: Dp = ((maxWidth - rulerWidth) / days.size.coerceAtLeast(1)).coerceAtLeast(24.dp)
            val columnWidthPx = with(density) { columnWidth.toPx() }

            // Scroll so the relevant part of the day is in view when the page changes.
            LaunchedEffect(days, fitWholeDay) {
                val now = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone)
                val targetHour = when {
                    fitWholeDay -> startHour
                    now.toLocalDate() in days -> (now.hour - 1).coerceAtLeast(startHour)
                    startHour > 0 -> startHour
                    else -> 8
                }
                val hourOffset = if (fitWholeDay) 0f else 0.25f
                scrollState.scrollTo(((targetHour - hourOffset) * measuredHourPx[0]).toInt().coerceAtLeast(0))
            }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, enabled = !fitWholeDay || contentOverflows)
                        .pointerInput(fitWholeDay) { if (!fitWholeDay) detectPinchZoom { zoom *= it } }
                        .pointerInput(days, hourPx, rulerWidth) {
                            detectTapGestures { offset ->
                                slotAt(offset.x, offset.y, rulerWidth.toPx(), columnWidthPx, hourPx, days.size)?.let { (index, minute) ->
                                    days.getOrNull(index)?.let { day ->
                                        onTimeSlotClick(day, LocalTime.of(minute / 60, minute % 60))
                                    }
                                }
                            }
                        }
                        .pointerInput(days, hourPx, rulerWidth, dragEnabled) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset ->
                                    slotAt(offset.x, offset.y, rulerWidth.toPx(), columnWidthPx, hourPx, days.size)?.let { (index, minute) ->
                                        val snapped = minute / 30 * 30
                                        draft = DraftSelection(index, snapped, snapped + 30)
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val current = draft
                                    if (current != null) {
                                        val end = minuteAt(change.position.y, hourPx).coerceAtLeast(current.startMinute + 15)
                                        draft = current.copy(endMinute = end)
                                    }
                                },
                                onDragEnd = {
                                    draft?.let { selection ->
                                        days.getOrNull(selection.dayIndex)?.let { day ->
                                            onTimeRangeSelected(day, selection.startMinute, selection.endMinute)
                                        }
                                    }
                                    draft = null
                                },
                                onDragCancel = { draft = null },
                            )
                        },
                ) {
                    // Hour ruler + lines
                    Column(modifier = Modifier.fillMaxWidth()) {
                        for (hour in 0..23) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(hourHeight),
                            ) {
                                if (hour > 0) {
                                    val inVisible = hour in startHour until endHour
                                    HorizontalDivider(
                                        color = DividerDefaults.color.copy(
                                            alpha = when {
                                                hourLines == HourLinesStyle.Grid -> 0.34f
                                                inVisible -> 0.28f
                                                else -> 0.14f
                                            },
                                        ),
                                        modifier = Modifier.padding(start = rulerWidth),
                                    )
                                    if (hourLines == HourLinesStyle.Grid && inVisible) {
                                        HorizontalDivider(
                                            color = DividerDefaults.color.copy(alpha = 0.14f),
                                            modifier = Modifier
                                                .padding(start = rulerWidth)
                                                .offset(y = hourHeight / 2),
                                        )
                                    }
                                }
                                Text(
                                    text = Formatters.hourLabel(hour, is24Hour),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = if (singleDay) 11.sp else 9.sp,
                                    ),
                                    color = if (hour in startHour until endHour) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .width(rulerWidth)
                                        .padding(start = 4.dp, top = 2.dp),
                                )
                            }
                        }
                    }

                    // Day columns
                    Row(modifier = Modifier.padding(start = rulerWidth)) {
                        days.forEach { day ->
                            key(day) {
                                TimelineDayColumn(
                                    date = day,
                                    instances = perDay[day].orEmpty(),
                                    hourHeight = hourHeight,
                                    width = columnWidth,
                                    startHour = startHour,
                                    endHour = endHour,
                                    dimPast = dimPast,
                                    nowMillis = nowMillis,
                                    zone = zone,
                                    isToday = day == today,
                                    dragEnabled = dragEnabled,
                                    columnWidthPx = columnWidthPx,
                                    is24Hour = is24Hour,
                                    onEventClick = onEventClick,
                                    onEventMoved = onEventMoved,
                                    modifier = Modifier.width(columnWidth),
                                )
                            }
                        }
                    }

                    // Draft selection highlight
                    draft?.let { selection ->
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = rulerWidth + columnWidth * selection.dayIndex,
                                    y = hourHeight * (selection.startMinute / 60f),
                                )
                                .width(columnWidth)
                                .height(hourHeight * ((selection.endMinute - selection.startMinute) / 60f))
                                .padding(horizontal = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)),
                        )
                    }
                }
            }

        OutsideHoursStrip(
            days = days,
            perDay = perDay,
            zone = zone,
            startHour = startHour,
            endHour = endHour,
            rulerWidth = rulerWidth,
            isBefore = false,
            onEventClick = onEventClick,
        )
    }
}

/** Long-press drag on empty space: the slot being drafted. */
private data class DraftSelection(val dayIndex: Int, val startMinute: Int, val endMinute: Int)

/** Maps a tap in the grid to (day index, minute of day snapped to 15 minutes). */
private fun slotAt(
    x: Float,
    y: Float,
    rulerPx: Float,
    columnWidthPx: Float,
    hourPx: Float,
    dayCount: Int,
): Pair<Int, Int>? {
    if (x < rulerPx || columnWidthPx <= 0f) return null
    val index = ((x - rulerPx) / columnWidthPx).toInt().coerceIn(0, dayCount - 1)
    return index to minuteAt(y, hourPx)
}

private fun minuteAt(y: Float, hourPx: Float): Int {
    if (hourPx <= 0f) return 0
    val minutes = (y / hourPx * 60f).roundToInt()
    return (minutes / 15 * 15).coerceIn(0, 24 * 60 - 15)
}

@Composable
private fun DayHeaderRow(
    days: List<LocalDate>,
    selectedDay: LocalDate,
    today: LocalDate,
    rulerWidth: Dp,
    onSelectDay: (LocalDate) -> Unit,
) {
    val compact = days.size >= 5
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!compact) {
            val first = days.first()
            Text(
                text = first.format(Formatters.pattern("MMM\nyyyy")),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 12.sp,
                modifier = Modifier.width(rulerWidth),
            )
        } else {
            Spacer(Modifier.width(rulerWidth))
        }
        days.forEach { date ->
            val isToday = date == today
            val isSelected = date == selectedDay
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectDay(date) }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = Formatters.weekdayShort(date.dayOfWeek).take(if (compact) 1 else 3).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 9.sp else 11.sp),
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    shape = CircleShape,
                    color = when {
                        isToday -> MaterialTheme.colorScheme.primary
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> Color.Transparent
                    },
                    modifier = Modifier.sizeIn(
                        minWidth = if (compact) 24.dp else 30.dp,
                        minHeight = if (compact) 24.dp else 30.dp,
                    ),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = (if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge).copy(
                                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = when {
                                isToday -> MaterialTheme.colorScheme.onPrimary
                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** All-day events; long-press drags them between days or down into the grid. */
@Composable
private fun AllDayRow(
    days: List<LocalDate>,
    allDayPerDay: Map<LocalDate, List<EventInstance>>,
    rulerWidth: Dp,
    dragEnabled: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onAllDayMoved: (EventInstance, Int) -> Unit,
    onAllDayToTimed: (EventInstance, LocalDate, Int) -> Unit,
    hourPxProvider: () -> Float,
) {
    val haptics = LocalHapticFeedback.current
    val hasAllDay = allDayPerDay.values.any { it.isNotEmpty() }
    if (!hasAllDay) return

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(
                text = stringResource(R.string.all_day_stacked),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(rulerWidth),
            )
            days.forEachIndexed { dayIndex, date ->
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 1.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    allDayPerDay[date].orEmpty().take(3).forEach { event ->
                        key(event.eventId, event.startEpochMillis, date) {
                            var dragX by remember { mutableFloatStateOf(0f) }
                            var dragY by remember { mutableFloatStateOf(0f) }
                            Card(
                                shape = RoundedCornerShape(4.dp),
                                colors = CardDefaults.cardColors(containerColor = colorFor(event.color).copy(alpha = 0.35f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (dragX != 0f || dragY != 0f) 6.dp else 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { translationX = dragX; translationY = dragY }
                                    .clickable { onEventClick(event) }
                                    .then(
                                        if (dragEnabled) {
                                            Modifier.pointerInput(event.eventId, event.startEpochMillis, date) {
                                                var columnPx = 1f
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        columnPx = size.width.toFloat().coerceAtLeast(1f)
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragX += dragAmount.x
                                                        dragY += dragAmount.y
                                                    },
                                                    onDragEnd = {
                                                        val dayShift = (dragX / columnPx).roundToInt()
                                                        val dropY = dragY
                                                        dragX = 0f
                                                        dragY = 0f
                                                        when {
                                                            // Pulled into the grid: becomes a timed event.
                                                            dropY > 72.dp.toPx() -> {
                                                                val minute = minuteAt(dropY, hourPxProvider()).coerceIn(0, 23 * 60)
                                                                onAllDayToTimed(event, date.plusDays(dayShift.toLong()), minute)
                                                            }
                                                            dayShift != 0 -> onAllDayMoved(event, dayShift)
                                                        }
                                                    },
                                                    onDragCancel = { dragX = 0f; dragY = 0f },
                                                )
                                            }
                                        } else Modifier,
                                    ),
                            ) {
                                Text(
                                    text = event.title.ifBlank { "Event" },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val overflow = allDayPerDay[date].orEmpty().size - 3
                    if (overflow > 0) {
                        Text(
                            text = "+$overflow",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Pinned strip listing timed events that start before (or after) the visible hours. */
@Composable
private fun OutsideHoursStrip(
    days: List<LocalDate>,
    perDay: Map<LocalDate, List<EventInstance>>,
    zone: ZoneId,
    startHour: Int,
    endHour: Int,
    rulerWidth: Dp,
    isBefore: Boolean,
    onEventClick: (EventInstance) -> Unit,
) {
    if (startHour == 0 && endHour == 24) return
    val perDayOutside: Map<LocalDate, List<EventInstance>> = remember(perDay, startHour, endHour, isBefore) {
        perDay.mapValues { (date, list) ->
            layoutDayEvents(list, date, zone).filter { laid ->
                if (isBefore) laid.startMinute < startHour * 60 else laid.startMinute >= endHour * 60
            }.map { it.event }
        }
    }
    if (perDayOutside.values.all { it.isEmpty() }) return

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(rulerWidth),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isBefore) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            days.forEach { date ->
                val events = perDayOutside[date].orEmpty()
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 1.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    events.take(2).forEach { event ->
                        Text(
                            text = event.title.ifBlank { "Event" },
                            style = MaterialTheme.typography.labelSmall,
                            color = colorFor(event.color),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onEventClick(event) }
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                    }
                    if (events.size > 2) {
                        Text(
                            text = "+${events.size - 2}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineDayColumn(
    date: LocalDate,
    instances: List<EventInstance>,
    hourHeight: Dp,
    width: Dp,
    startHour: Int,
    endHour: Int,
    dimPast: Boolean,
    nowMillis: Long,
    zone: ZoneId,
    isToday: Boolean,
    dragEnabled: Boolean,
    columnWidthPx: Float,
    is24Hour: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onEventMoved: (EventInstance, Long, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val laid = remember(instances, date, zone) { layoutDayEvents(instances, date, zone) }
    val scrim = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)

    Box(modifier = modifier.height(hourHeight * 24)) {
        VerticalDivider(
            color = DividerDefaults.color.copy(alpha = 0.16f),
            modifier = Modifier.align(Alignment.CenterEnd),
        )

        // Events, side by side when they overlap
        laid.forEach { laidOut ->
            key(laidOut.event.eventId, laidOut.event.startEpochMillis) {
                TimelineEventBlock(
                    laidOut = laidOut,
                    hourHeight = hourHeight,
                    blockWidth = width / laidOut.columns,
                    dimPast = dimPast,
                    nowMillis = nowMillis,
                    dragEnabled = dragEnabled,
                    columnWidthPx = columnWidthPx,
                    zone = zone,
                    is24Hour = is24Hour,
                    onEventClick = onEventClick,
                    onEventMoved = onEventMoved,
                    modifier = Modifier.offset(x = width / laidOut.columns * laidOut.column),
                )
            }
        }

        // Hours outside the visible range are shaded, not hidden.
        if (startHour > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hourHeight * startHour)
                    .background(scrim),
            )
        }
        if (endHour < 24) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hourHeight * (24 - endHour))
                    .offset(y = hourHeight * endHour)
                    .background(scrim),
            )
        }

        // Current-time line
        if (isToday) {
            val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
            val nowOffset = hourHeight * ((now.hour * 60 + now.minute) / 60f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = nowOffset - 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.primary,
                    thickness = 2.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TimelineEventBlock(
    laidOut: LaidOutEvent,
    hourHeight: Dp,
    blockWidth: Dp,
    dimPast: Boolean,
    nowMillis: Long,
    dragEnabled: Boolean,
    columnWidthPx: Float,
    zone: ZoneId,
    is24Hour: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onEventMoved: (EventInstance, Long, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val event = laidOut.event
    val durationMinutes = laidOut.endMinute - laidOut.startMinute
    val topOffset = hourHeight * (laidOut.startMinute / 60f)
    val blockHeight = (hourHeight * (durationMinutes / 60f)).coerceAtLeast(18.dp)
    val eventColor = colorFor(event.color)
    val outlined = event.isOutlined
    val isPast = event.endEpochMillis < nowMillis
    val timeFormatter = remember(is24Hour) { Formatters.time(is24Hour) }

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var resizeDelta by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val moveMinutes = (dragY / with(density) { hourHeight.toPx() } * 60f / 15f).roundToInt() * 15
    val shownHeight = if (resizeDelta != 0f) {
        (blockHeight + with(density) { resizeDelta.toDp() }).coerceAtLeast(18.dp)
    } else blockHeight

    Card(
        shape = RoundedCornerShape(6.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (outlined) MaterialTheme.colorScheme.surface else eventColor.copy(alpha = 0.26f),
        ),
        border = BorderStroke(if (outlined) 1.5.dp else 0.dp, if (outlined) eventColor else Color.Transparent),
        modifier = modifier
            .width((blockWidth - 2.dp).coerceAtLeast(4.dp))
            .offset(y = topOffset)
            .height(shownHeight)
            .graphicsLayer {
                translationX = dragX
                translationY = dragY
            }
            .alpha(
                when {
                    dragging -> 0.82f
                    dimPast && isPast -> 0.45f
                    else -> 1f
                },
            )
            .clickable { onEventClick(event) }
            .then(
                if (dragEnabled) {
                    Modifier.pointerInput(event.eventId, event.startEpochMillis, hourHeight) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragging = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragX += dragAmount.x
                                dragY += dragAmount.y
                            },
                            onDragEnd = {
                                val minutes = (dragY / hourHeight.toPx() * 60f / 15f).roundToInt() * 15
                                val dayShift = (dragX / columnWidthPx.coerceAtLeast(1f)).roundToInt()
                                val shiftMillis = minutes * 60_000L + dayShift * 86_400_000L
                                dragging = false
                                dragX = 0f
                                dragY = 0f
                                if (shiftMillis != 0L) {
                                    onEventMoved(event, event.startEpochMillis + shiftMillis, event.endEpochMillis + shiftMillis)
                                }
                            },
                            onDragCancel = {
                                dragging = false
                                dragX = 0f
                                dragY = 0f
                            },
                        )
                    }
                } else Modifier,
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 3.dp, end = 2.dp, top = 1.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(2.dp))
                        .background(eventColor),
                )
                Column(modifier = Modifier.weight(1f).padding(start = 3.dp)) {
                    if (dragging) {
                        val start = Instant.ofEpochMilli(event.startEpochMillis + moveMinutes * 60_000L).atZone(zone)
                        Text(
                            text = start.format(timeFormatter),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = event.title.ifBlank { "Event" },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (shownHeight >= 56.dp) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                    )
                    if (!dragging && shownHeight >= 34.dp) {
                        val start = Instant.ofEpochMilli(event.startEpochMillis).atZone(zone)
                        Text(
                            text = start.format(timeFormatter),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (dragEnabled && blockHeight >= 36.dp) {
                // Resize handle: drag the bottom edge to change the end time.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .pointerInput(event.eventId, event.endEpochMillis, hourHeight) {
                            detectVerticalDragGestures(
                                onDragStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    resizeDelta += amount
                                },
                                onDragEnd = {
                                    val minutes = (resizeDelta / hourHeight.toPx() * 60f / 15f).roundToInt() * 15
                                    resizeDelta = 0f
                                    if (minutes != 0) {
                                        val minEnd = event.startEpochMillis + 15 * 60_000L
                                        onEventMoved(event, event.startEpochMillis, (event.endEpochMillis + minutes * 60_000L).coerceAtLeast(minEnd))
                                    }
                                },
                                onDragCancel = { resizeDelta = 0f },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(eventColor.copy(alpha = 0.7f)),
                    )
                }
            }
        }
    }
}

/** Horizontal page swipe for the timeline; vertical scrolling is left to the grid. */
@Composable
fun Modifier.timelinePageSwipe(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
): Modifier {
    val currentLeft by rememberUpdatedState(onSwipeLeft)
    val currentRight by rememberUpdatedState(onSwipeRight)
    return pointerInput(Unit) {
        val threshold = 72.dp.toPx()
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { total = 0f },
            onHorizontalDrag = { change, amount ->
                change.consume()
                total += amount
            },
            onDragEnd = {
                if (abs(total) > threshold) {
                    if (total < 0f) currentLeft() else currentRight()
                }
                total = 0f
            },
        )
    }
}
