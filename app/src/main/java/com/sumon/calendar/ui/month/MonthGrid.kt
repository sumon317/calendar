package com.sumon.calendar.ui.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.rememberHaptics
import java.time.LocalDate

internal fun weekNumberColumnWidth(fontScale: Float): Dp = (22f * fontScale.coerceIn(1f, 1.8f)).dp

/**
 * The month grid: a today ring, per-day event dots (compact) or event bars
 * (full page), optional week numbers, and long-press + drag to select a run
 * of days.
 */
@Composable
fun MonthGrid(
    cells: List<MonthCell>,
    weekNumbers: List<Int?>,
    selectedDay: LocalDate,
    selectedRange: ClosedRange<LocalDate>?,
    today: LocalDate,
    eventsByDay: Map<LocalDate, List<EventInstance>>,
    onSelectDay: (LocalDate) -> Unit,
    onSelectRange: (LocalDate, LocalDate) -> Unit,
    onWeekNumberClick: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    modifier: Modifier = Modifier,
    isFullPage: Boolean = false,
    compactRowHeight: Dp = 46.dp,
) {
    val rows = remember(cells) { cells.chunked(7) }
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    var gridSize by remember { mutableStateOf(Offset.Zero) }
    // The week-number column takes space from the left of the grid.
    val weekColumnWidth = weekNumberColumnWidth(density.fontScale)
    val weekColumnPx = if (weekNumbers.isNotEmpty()) with(density) { weekColumnWidth.toPx() } else 0f

    // Day under the pointer while dragging out a run of days.
    var dragAnchor by remember { mutableStateOf<LocalDate?>(null) }
    var dragCurrent by remember { mutableStateOf<LocalDate?>(null) }
    val dragRange: ClosedRange<LocalDate>? = run {
        val anchor = dragAnchor
        val current = dragCurrent
        when {
            anchor == null || current == null -> null
            anchor <= current -> anchor..current
            else -> current..anchor
        }
    }

    fun dayAt(position: Offset): LocalDate? {
        if (rows.isEmpty() || gridSize.x <= weekColumnPx || gridSize.y <= 0f) return null
        val cellWidth = (gridSize.x - weekColumnPx) / 7f
        val rowHeight = gridSize.y / rows.size
        val column = ((position.x - weekColumnPx) / cellWidth).toInt()
        val row = (position.y / rowHeight).toInt()
        if (column !in 0..6) return null
        return rows.getOrNull(row)?.getOrNull(column)?.date
    }

    val dragModifier = Modifier.pointerInput(rows, gridSize, weekNumbers.size) {
        detectDragGesturesAfterLongPress(
            onDragStart = { position ->
                dayAt(position)?.let {
                    dragAnchor = it
                    dragCurrent = it
                    haptics.tick()
                }
            },
            onDrag = { change, _ ->
                change.consume()
                dayAt(change.position)?.let { dragCurrent = it }
            },
            onDragEnd = {
                val anchor = dragAnchor
                val current = dragCurrent
                dragAnchor = null
                dragCurrent = null
                when {
                    anchor == null || current == null -> Unit
                    anchor == current -> onSelectDay(anchor)
                    anchor < current -> onSelectRange(anchor, current)
                    else -> onSelectRange(current, anchor)
                }
            },
            onDragCancel = {
                dragAnchor = null
                dragCurrent = null
            },
        )
    }

    val gridModifier = modifier
        .onSizeChanged { gridSize = Offset(it.width.toFloat(), it.height.toFloat()) }
        .then(dragModifier)

    // In full-page mode the grid fills its slot; otherwise the week-number
    // column is stretched to the grid's natural height.
    Row(
        modifier = gridModifier.then(
            if (isFullPage) Modifier.fillMaxHeight() else Modifier.height(IntrinsicSize.Min),
        ),
    ) {
        if (weekNumbers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .width(weekColumnWidth)
                    .fillMaxHeight(),
            ) {
                rows.forEachIndexed { index, row ->
                    val number = weekNumbers.getOrNull(index)
                    val firstDay = row.firstNotNullOfOrNull { it.date }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = firstDay != null) { firstDay?.let(onWeekNumberClick) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (number != null) {
                            Text(
                                text = number.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(if (isFullPage) Modifier.fillMaxHeight() else Modifier),
        ) {
            rows.forEach { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isFullPage) Modifier.weight(1f) else Modifier.height(compactRowHeight)),
                    horizontalArrangement = Arrangement.spacedBy(if (isFullPage) 2.dp else 0.dp),
                ) {
                    week.forEach { cell ->
                        val date = cell.date
                        val isSelected = date != null && date == selectedDay
                        val inRange = date != null && (
                            dragRange?.contains(date) == true || selectedRange?.contains(date) == true
                            )
                        val colors = if (date != null) {
                            eventsByDay[date].orEmpty().map { colorFor(it.color) }.distinct()
                        } else {
                            emptyList()
                        }
                        if (isFullPage) {
                            FullPageDayCell(
                                date = date,
                                isSelected = isSelected,
                                isToday = date == today,
                                inRange = inRange,
                                dayEvents = if (date != null) eventsByDay[date].orEmpty() else emptyList(),
                                onSelectDay = onSelectDay,
                                onEventClick = onEventClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        } else {
                            DayCell(
                                date = date,
                                isSelected = isSelected,
                                isToday = date == today,
                                inRange = inRange,
                                eventColors = colors,
                                onSelectDay = onSelectDay,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate?,
    isSelected: Boolean,
    isToday: Boolean,
    inRange: Boolean,
    eventColors: List<Color>,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val circleColor = when {
        isSelected -> colorScheme.primary
        inRange -> colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val dayTextColor = when {
        isSelected -> colorScheme.onPrimary
        inRange -> colorScheme.onPrimaryContainer
        isToday -> colorScheme.primary
        else -> colorScheme.onSurface
    }

    BoxWithConstraints(
        modifier = modifier.clickable(enabled = date != null) { date?.let(onSelectDay) },
        contentAlignment = Alignment.Center,
    ) {
        if (date != null) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val circleSize = minOf(maxWidth, maxHeight).coerceAtLeast(28.dp)
            val showDots = eventColors.isNotEmpty() && maxHeight >= (20f * fontScale).dp + 10.dp
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = circleSize, minHeight = circleSize)
                    .clip(CircleShape)
                    .then(
                        if (isToday && !isSelected) {
                            Modifier.border(width = 2.dp, color = colorScheme.primary, shape = CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .background(circleColor),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = dayTextColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (showDots) {
                        Spacer(Modifier.height(1.dp))
                        EventDots(colors = eventColors, isSelected = isSelected)
                    }
                }
            }
        }
    }
}

@Composable
private fun FullPageDayCell(
    date: LocalDate?,
    isSelected: Boolean,
    isToday: Boolean,
    inRange: Boolean,
    dayEvents: List<EventInstance>,
    onSelectDay: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val cellShape = RoundedCornerShape(8.dp)
    val cellBg = when {
        date == null -> Color.Transparent
        isSelected -> colorScheme.primaryContainer.copy(alpha = 0.4f)
        inRange -> colorScheme.primaryContainer.copy(alpha = 0.22f)
        else -> colorScheme.surfaceVariant.copy(alpha = 0.18f)
    }
    val borderMod = when {
        date == null -> Modifier
        isSelected -> Modifier.border(1.5.dp, colorScheme.primary, cellShape)
        isToday -> Modifier.border(1.5.dp, colorScheme.primary.copy(alpha = 0.75f), cellShape)
        else -> Modifier.border(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.35f), cellShape)
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(cellShape)
            .then(borderMod)
            .background(cellBg)
            .clickable(enabled = date != null) { date?.let(onSelectDay) }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (date != null) {
            // Dynamically compute how many event chips fit inside this cell's height.
            val headerHeight = (22f * fontScale).dp + 4.dp
            val chipHeight = (15f * fontScale).dp
            val overflowHeight = (12.5f * fontScale).dp
            val availableForEvents = (maxHeight - headerHeight - 2.dp).coerceAtLeast(0.dp)
            val totalSlots = (availableForEvents / chipHeight).toInt().coerceAtLeast(0)
            val visibleCount = when {
                dayEvents.size <= totalSlots -> dayEvents.size
                totalSlots <= 1 -> if (availableForEvents >= chipHeight + overflowHeight) 1 else 0
                else -> ((availableForEvents - overflowHeight) / chipHeight).toInt().coerceAtLeast(1)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val badgeBg = when {
                    isSelected -> colorScheme.primary
                    isToday -> colorScheme.primaryContainer
                    else -> Color.Transparent
                }
                val dayTextColor = when {
                    isSelected -> colorScheme.onPrimary
                    isToday -> colorScheme.primary
                    else -> colorScheme.onSurface
                }
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 20.dp, minHeight = 20.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = dayTextColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(1.5.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val visible = dayEvents.take(visibleCount)
                    visible.forEach { event ->
                        val color = colorFor(event.color)
                        Text(
                            text = event.title.ifBlank { "•" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textDecoration = if (event.isCrossedOut) TextDecoration.LineThrough else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(3.dp))
                                .background(color.copy(alpha = 0.24f))
                                .clickable { onEventClick(event) }
                                .padding(start = 4.dp, end = 1.dp, top = 1.dp, bottom = 1.dp),
                        )
                    }
                    if (dayEvents.size > visible.size) {
                        Text(
                            text = "+${dayEvents.size - visible.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One dot per event, in that event's colour. Dots are arranged into balanced
 * rows and shrink gracefully so a busy day still fits inside its cell.
 */
@Composable
private fun EventDots(colors: List<Color>, isSelected: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    val borderModifier = if (isSelected) {
        Modifier.border(0.5.dp, colorScheme.onPrimary.copy(alpha = 0.8f), CircleShape)
    } else {
        Modifier
    }
    val dotSize = when {
        colors.size <= 3 -> 5.dp
        colors.size <= 6 -> 4.dp
        else -> 3.dp
    }
    val shown = colors.take(8)
    val rows = if (shown.size <= 4) listOf(shown) else shown.chunked((shown.size + 1) / 2)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(color)
                            .then(borderModifier),
                    )
                }
            }
        }
    }
}

/** Week numbers for each row of [cells], or an empty list when disabled. */
fun weekNumbersForRows(
    cells: List<MonthCell>,
    mode: com.sumon.calendar.data.settings.WeekNumberMode,
    firstDayOfWeek: java.time.DayOfWeek,
): List<Int?> {
    if (mode == com.sumon.calendar.data.settings.WeekNumberMode.None) return emptyList()
    val locale = java.util.Locale.getDefault()
    return cells.chunked(7).map { week ->
        com.sumon.calendar.domain.WeekNumbers.weekNumberForRow(week.map { it.date }, mode, locale, firstDayOfWeek)
    }
}
