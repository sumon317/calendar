package com.sumon.calendar.widget

import android.content.Context

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.WidgetBackground
import com.sumon.calendar.data.settings.WidgetStyle
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-app rendering of a widget with real data. Used by the configuration
 * screen as its live preview and by Settings → Widgets & tiles.
 */
@Composable
fun WidgetPreview(
    kind: WidgetKind,
    config: WidgetConfig,
    modifier: Modifier = Modifier,
    size: DpSize = DpSize(300.dp, 200.dp),
) {
    val context = LocalContext.current
    var data by remember(kind, config.calendarIds, config.rangeDays, config.monthOffset) { mutableStateOf(WidgetData.EMPTY) }
    LaunchedEffect(kind, config.calendarIds, config.rangeDays, config.monthOffset) {
        val today = LocalDate.now()
        val (from, days) = when (kind) {
            WidgetKind.Month, WidgetKind.MonthDay -> today.withDayOfMonth(1).minusDays(7) to 49L
            WidgetKind.WeekStrip -> today.minusDays(7) to 15L
            WidgetKind.Countdown -> today.minusDays(1) to 90L
            WidgetKind.Agenda -> today to config.rangeDays.toLong()
            WidgetKind.Upcoming -> today to maxOf(config.rangeDays, 14).toLong()
            WidgetKind.Date, WidgetKind.QuickAdd, WidgetKind.Today -> today to 2L
        }
        data = if (kind == WidgetKind.Date || kind == WidgetKind.QuickAdd) {
            WidgetData.EMPTY
        } else {
            withContext(Dispatchers.IO) { WidgetPresenter.load(context, config, from, days) }
        }
    }
    val now = remember { LocalDateTime.now() }
    val palette = remember(config.background, config.opacity, config.theme, config.invertText) {
        WidgetPalette.of(config, WidgetConfig.isSystemDark(context), context)
    }
    val is24Hour = remember { WidgetPresenter.is24Hour(context) }
    val firstDayOfWeek = remember { WidgetPresenter.firstDayOfWeek(context) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .then(if (palette.background != null) Modifier.background(palette.background) else Modifier)
            .padding(if (size.width < 150.dp) 7.dp else 11.dp),
    ) {
        when (kind) {
            WidgetKind.Agenda -> AgendaPreview(config, data, now, palette, is24Hour, context, size)
            WidgetKind.Month -> MonthPreview(config, data, now, palette, firstDayOfWeek, context, size, is24Hour, withList = false)
            WidgetKind.MonthDay -> MonthPreview(config, data, now, palette, firstDayOfWeek, context, size, is24Hour, withList = true)
            WidgetKind.Today -> TodayPreview(config, data, now, palette, is24Hour, context)
            WidgetKind.Upcoming -> UpcomingPreview(config, data, now, palette, is24Hour, context, size)
            WidgetKind.WeekStrip -> WeekStripPreview(data, now, palette, firstDayOfWeek, config)
            WidgetKind.Countdown -> CountdownPreview(config, data, now, palette, is24Hour, context)
            WidgetKind.Date -> DatePreview(now, palette, config)
            WidgetKind.QuickAdd -> QuickAddPreview(palette)
        }
    }
}

@Composable
private fun WText(
    text: String,
    palette: WidgetPalette,
    size: Float,
    scale: Float,
    bold: Boolean = false,
    variant: Boolean = false,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
    color: Color? = null,
) {
    Text(
        text = text,
        color = color ?: if (variant) palette.onBackgroundVariant else palette.onBackground,
        fontSize = (size * scale).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = (size * scale * 1.2f).sp,
        modifier = modifier,
    )
}

@Composable
private fun PreviewHeader(title: String, subtitle: String?, palette: WidgetPalette, scale: Float) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            WText(title, palette, 14f, scale, bold = true)
            if (subtitle != null) WText(subtitle, palette, 11f, scale, variant = true)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size((28 * scale).dp)
                .clip(CircleShape)
                .background(palette.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_widget_add),
                contentDescription = null,
                tint = palette.onAccent,
                modifier = Modifier.size((16 * scale).dp),
            )
        }
    }
}

@Composable
private fun PreviewRow(row: EventRow, palette: WidgetPalette, config: WidgetConfig) {
    val scale = config.textScale
    val card = config.style == WidgetStyle.Cards
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (card) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                } else {
                    Modifier.padding(vertical = 3.dp)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height((24 * scale).dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(Color(row.color)),
        )
        Spacer(Modifier.width(7.dp))
        Column {
            WText(row.title, palette, 13f, scale, bold = true)
            WText(row.timeText, palette, 11f, scale, variant = true)
        }
    }
}

@Composable
private fun PreviewNotice(context: Context, data: WidgetData, palette: WidgetPalette, scale: Float): Boolean {
    val message = when {
        !data.hasPermission -> context.getString(R.string.widget_no_permission)
        data.noCalendars -> context.getString(R.string.widget_no_calendars)
        else -> return false
    }
    WText(message, palette, 12f, scale, variant = true, maxLines = 3)
    return true
}

@Composable
private fun AgendaPreview(
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    palette: WidgetPalette,
    is24Hour: Boolean,
    context: Context,
    size: DpSize,
) {
    val scale = config.textScale
    val today = now.toLocalDate()
    Column(modifier = Modifier.fillMaxSize()) {
        PreviewHeader(context.getString(R.string.widget_agenda), WidgetPresenter.longDate(today), palette, scale)
        if (PreviewNotice(context, data, palette, scale)) return@Column
        val sections = WidgetPresenter.agenda(context, data, today, config.rangeDays, now, is24Hour)
        if (sections.all { it.rows.isEmpty() }) {
            Spacer(Modifier.height(6.dp))
            WText(context.getString(R.string.widget_no_events), palette, 12f, scale, variant = true, maxLines = 3)
            return@Column
        }
        val rowHeight = ((if (config.style == WidgetStyle.Cards) 38 else 32) * scale).dp
        val sectionHeight = (20 * scale).dp
        var budget = size.height - 22.dp - 26.dp * scale
        val visible = mutableListOf<Pair<DaySection, Int>>()
        for (section in sections) {
            if (budget < sectionHeight + rowHeight) break
            budget -= sectionHeight
            val fit = minOf(section.rows.size, floor((budget / rowHeight).toDouble()).toInt())
            visible += section to fit
            budget -= rowHeight * fit
        }
        val hidden = sections.sumOf { it.rows.size } - visible.sumOf { (section, fit) -> minOf(fit, section.rows.size) }
        visible.forEach { (section, fit) ->
            WText(section.label, palette, 11f, scale, bold = true, variant = true, modifier = Modifier.padding(top = 4.dp))
            section.rows.take(fit).forEach { row -> PreviewRow(row, palette, config) }
        }
        if (hidden > 0) {
            WText(context.getString(R.string.widget_more, hidden), palette, 11f, scale, variant = true)
        }
    }
}

@Composable
private fun MonthPreview(
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    palette: WidgetPalette,
    firstDayOfWeek: DayOfWeek,
    context: Context,
    size: DpSize,
    is24Hour: Boolean,
    withList: Boolean,
) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val month = YearMonth.from(today).plusMonths(config.monthOffset.toLong())
    val selected = if (withList) today else null
    val weeks = WidgetPresenter.monthGrid(data, month, firstDayOfWeek, today, selected)
    val gridHeight = if (withList) size.height * 0.56f else (size.height - 62.dp).coerceAtLeast(100.dp)
    val withBars = size.width >= 230.dp && gridHeight / weeks.size >= 30.dp

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WText("‹", palette, 18f, scale, bold = true, color = palette.accent, modifier = Modifier.padding(horizontal = 4.dp))
            WText(
                WidgetPresenter.monthTitle(month),
                palette,
                14f,
                scale,
                bold = true,
                align = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            WText("›", palette, 18f, scale, bold = true, color = palette.accent, modifier = Modifier.padding(horizontal = 4.dp))
            Icon(
                painter = painterResource(R.drawable.ic_widget_add),
                contentDescription = null,
                tint = palette.onAccent,
                modifier = Modifier
                    .size((24 * scale).dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .padding(4.dp),
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            (0..6).forEach { offset ->
                WText(
                    WidgetPresenter.weekdayNarrow(LocalDate.of(2000, 1, 3).with(java.time.temporal.TemporalAdjusters.nextOrSame(firstDayOfWeek.plus(offset.toLong())))),
                    palette,
                    10f,
                    scale,
                    variant = true,
                    align = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Column(modifier = if (withList) Modifier.fillMaxWidth().height(gridHeight) else Modifier.fillMaxWidth().weight(1f)) {
            weeks.forEach { week ->
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    week.forEach { slot ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(1.dp)
                                .then(
                                    if (slot.isSelected && !slot.isToday) {
                                        Modifier.clip(RoundedCornerShape(8.dp)).background(palette.card)
                                    } else {
                                        Modifier
                                    },
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size((22 * scale).dp)
                                    .clip(CircleShape)
                                    .then(if (slot.isToday) Modifier.background(palette.accent) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = slot.dayOfMonth.toString(),
                                    color = when {
                                        slot.isToday -> palette.onAccent
                                        slot.isInMonth -> palette.onBackground
                                        else -> palette.onBackgroundVariant.copy(alpha = 0.6f)
                                    },
                                    fontSize = (11 * scale).sp,
                                    fontWeight = if (slot.isToday) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                            if (withBars) {
                                slot.eventColors.take(3).forEach { argb ->
                                    Spacer(Modifier.height(1.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(Color(argb)),
                                    )
                                }
                            } else if (slot.eventColors.isNotEmpty()) {
                                Row(modifier = Modifier.padding(top = 2.dp)) {
                                    slot.eventColors.take(4).forEach { argb ->
                                        Box(
                                            modifier = Modifier
                                                .size((4 * scale).dp)
                                                .clip(CircleShape)
                                                .background(Color(argb)),
                                        )
                                        Spacer(Modifier.width((1.5 * scale).dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (withList) {
            val rows = WidgetPresenter.agenda(context, data, today, 1, now, is24Hour).firstOrNull()?.rows.orEmpty()
            WText(
                text = WidgetPresenter.dayLabel(context, today, today) + " · " +
                    context.resources.getQuantityString(R.plurals.events_count, rows.size, rows.size),
                palette = palette,
                size = 11f,
                scale = scale,
                bold = true,
                variant = true,
                modifier = Modifier.padding(top = 4.dp),
            )
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                rows.take(3).forEach { row -> PreviewRow(row, palette, config) }
                if (rows.isEmpty()) {
                    WText(context.getString(R.string.widget_no_events), palette, 12f, scale, variant = true)
                }
            }
        }
    }
}

@Composable
private fun TodayPreview(
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    palette: WidgetPalette,
    is24Hour: Boolean,
    context: Context,
) {
    val scale = config.textScale
    val (rows, tomorrow) = WidgetPresenter.today(context, data, now, is24Hour)
    Column(modifier = Modifier.fillMaxSize()) {
        PreviewHeader(context.getString(R.string.today), WidgetPresenter.longDate(now.toLocalDate()), palette, scale)
        if (PreviewNotice(context, data, palette, scale)) return@Column
        if (rows.isEmpty()) {
            WText(
                context.getString(R.string.widget_nothing_left),
                palette,
                15f,
                scale,
                bold = true,
                maxLines = 2,
                modifier = Modifier.padding(top = 8.dp),
            )
            WText(
                text = tomorrow?.let { context.getString(R.string.widget_tomorrow_first, "${it.timeText} ${it.title}") }
                    ?: context.getString(R.string.widget_tomorrow_none),
                palette = palette,
                size = 12f,
                scale = scale,
                variant = true,
                maxLines = 2,
                modifier = Modifier.padding(top = 2.dp),
            )
        } else {
            rows.take(4).forEach { row -> PreviewRow(row, palette, config) }
        }
    }
}

@Composable
private fun UpcomingPreview(
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    palette: WidgetPalette,
    is24Hour: Boolean,
    context: Context,
    size: DpSize,
) {
    val scale = config.textScale
    Column(modifier = Modifier.fillMaxSize()) {
        PreviewHeader(context.getString(R.string.widget_upcoming), null, palette, scale)
        if (PreviewNotice(context, data, palette, scale)) return@Column
        val rowHeight = ((if (config.style == WidgetStyle.Cards) 38 else 32) * scale).dp
        val fit = floor(((size.height - 22.dp - 34.dp * scale) / rowHeight).toDouble()).toInt().coerceAtLeast(1)
        val rows = WidgetPresenter.upcoming(context, data, now, is24Hour, fit)
        if (rows.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            WText(context.getString(R.string.widget_no_events), palette, 12f, scale, variant = true, maxLines = 3)
        } else {
            rows.forEach { row -> PreviewRow(row, palette, config) }
        }
    }
}

@Composable
private fun WeekStripPreview(data: WidgetData, now: LocalDateTime, palette: WidgetPalette, firstDayOfWeek: DayOfWeek, config: WidgetConfig) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val events = WidgetPresenter.visible(data.events)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WidgetPresenter.weekDays(today, firstDayOfWeek).forEach { date ->
            val isToday = date == today
            val colors = events.filter { !it.startDate().isAfter(date) && !it.endDate().isBefore(date) }.map { it.color }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                WText(
                    WidgetPresenter.weekdayNarrow(date),
                    palette,
                    10f,
                    scale,
                    bold = isToday,
                    align = TextAlign.Center,
                    color = if (isToday) palette.accent else null,
                )
                Box(
                    modifier = Modifier
                        .size((26 * scale).dp)
                        .clip(CircleShape)
                        .then(if (isToday) Modifier.background(palette.accent) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = date.dayOfMonth.toString(),
                        color = if (isToday) palette.onAccent else palette.onBackground,
                        fontSize = (14 * scale).sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                Row(modifier = Modifier.height((4 * scale).dp).padding(top = 0.dp)) {
                    colors.take(4).forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size((4 * scale).dp)
                                .clip(CircleShape)
                                .background(Color(argb)),
                        )
                        Spacer(Modifier.width((1.5 * scale).dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownPreview(config: WidgetConfig, data: WidgetData, now: LocalDateTime, palette: WidgetPalette, is24Hour: Boolean, context: Context) {
    val scale = config.textScale
    val info = WidgetPresenter.countdown(context, data, now, config.countdownTarget, is24Hour, config.countdownSkip)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (info == null) {
            WText(context.getString(R.string.widget_countdown_none), palette, 14f, scale, bold = true, align = TextAlign.Center, maxLines = 3)
            return@Column
        }
        WText(info.remainingText, palette, 24f, scale, bold = true, align = TextAlign.Center, color = palette.accent)
        WText(info.title, palette, 14f, scale, bold = true, align = TextAlign.Center, maxLines = 2)
        WText(info.whenText, palette, 12f, scale, variant = true, align = TextAlign.Center)
    }
}

@Composable
private fun DatePreview(now: LocalDateTime, palette: WidgetPalette, config: WidgetConfig) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val weekday = today.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.getDefault())
    val month = today.month.getDisplayName(JavaTextStyle.SHORT, Locale.getDefault())
    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        WText(today.dayOfMonth.toString(), palette, 30f, scale, bold = true, color = palette.accent)
        Spacer(Modifier.width(8.dp))
        Column {
            WText(weekday, palette, 13f, scale, bold = true)
            WText(month, palette, 12f, scale, variant = true)
        }
    }
}

@Composable
private fun QuickAddPreview(palette: WidgetPalette) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(palette.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_widget_add),
                contentDescription = stringResource(R.string.widget_add_event),
                tint = palette.onAccent,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}
