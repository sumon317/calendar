package com.sumon.calendar.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.emptyPreferences
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.WidgetStyle
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.floor

/**
 * Base of the nine home-screen widgets: loads what the widget shows, then
 * draws it for its exact size. Subclasses only name their [kind].
 */
abstract class CalendarGlanceWidget(private val widgetKind: WidgetKind) : GlanceAppWidget() {

    override val sizeMode: SizeMode
        get() = SizeMode.Exact

    val kind: WidgetKind
        get() = widgetKind

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = runCatching { getAppWidgetState(context, PreferencesGlanceStateDefinition, id) }
            .getOrDefault(emptyPreferences())
        val config = WidgetConfig.fromPrefs(prefs)
        val now = LocalDateTime.now()
        val (from, days) = window(widgetKind, config, now)
        val data = if (widgetKind == WidgetKind.Date || widgetKind == WidgetKind.QuickAdd) {
            WidgetData.EMPTY
        } else {
            runCatching { WidgetPresenter.load(context, config, from, days) }.getOrDefault(WidgetData.EMPTY)
        }
        val is24Hour = WidgetPresenter.is24Hour(context)
        val firstDayOfWeek = WidgetPresenter.firstDayOfWeek(context)

        provideContent {
            val size = LocalSize.current
            val palette = config.palette(context)
            val compact = size.width < 150.dp || size.height < 90.dp
            WidgetFrame(palette, compact) {
                when (widgetKind) {
                    WidgetKind.Agenda -> AgendaContent(context, config, data, now, size, palette, is24Hour)
                    WidgetKind.Month -> MonthContent(context, config, data, now, size, palette, firstDayOfWeek, showDayList = false, is24Hour = is24Hour)
                    WidgetKind.MonthDay -> MonthContent(context, config, data, now, size, palette, firstDayOfWeek, showDayList = true, is24Hour = is24Hour)
                    WidgetKind.Today -> TodayContent(context, config, data, now, size, palette, is24Hour)
                    WidgetKind.Upcoming -> UpcomingContent(context, config, data, now, size, palette, is24Hour)
                    WidgetKind.WeekStrip -> WeekStripContent(context, config, data, now, size, palette, firstDayOfWeek)
                    WidgetKind.Countdown -> CountdownContent(context, config, data, now, palette, is24Hour)
                    WidgetKind.Date -> DateContent(context, now, size, palette, config)
                    WidgetKind.QuickAdd -> QuickAddContent(context, palette)
                }
            }
        }
    }

    private fun window(kind: WidgetKind, config: WidgetConfig, now: LocalDateTime): Pair<LocalDate, Long> {
        val today = now.toLocalDate()
        return when (kind) {
            WidgetKind.Agenda -> today to config.rangeDays.toLong()
            WidgetKind.Month, WidgetKind.MonthDay -> {
                val month = YearMonth.from(today).plusMonths(config.monthOffset.toLong())
                month.atDay(1).minusDays(7) to (month.lengthOfMonth() + 14).toLong()
            }
            WidgetKind.Today -> today.minusDays(1) to 3L
            WidgetKind.Upcoming -> today to maxOf(config.rangeDays, 14).toLong()
            WidgetKind.WeekStrip -> today.minusDays(7) to 15L
            WidgetKind.Countdown -> today.minusDays(1) to 90L
            WidgetKind.Date, WidgetKind.QuickAdd -> today to 1L
        }
    }
}

// ---- Building blocks ----

/** `actionParametersOf` with a name that reads well next to `params(Key to value)`. */
private fun params(vararg pairs: ActionParameters.Pair<out Any>): ActionParameters = actionParametersOf(*pairs)
private fun WidgetPalette.text(
    size: Float,
    scale: Float,
    bold: Boolean = false,
    variant: Boolean = false,
    dimmed: Boolean = false,
    centered: Boolean = false,
): TextStyle = TextStyle(
    color = ColorProvider((if (variant) onBackgroundVariant else onBackground).let { if (dimmed) it.copy(alpha = 0.55f) else it }),
    fontSize = (size * scale).sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    textAlign = if (centered) androidx.glance.text.TextAlign.Center else androidx.glance.text.TextAlign.Start,
)

/** Rounded container with the configured background; the system's widget corner radius wins where it has one. */
@Composable
@GlanceComposable
private fun WidgetFrame(palette: WidgetPalette, compact: Boolean, content: @Composable () -> Unit) {
    val background = palette.background
    var modifier = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .cornerRadius(if (compact) 16.dp else 22.dp)
    if (background != null) modifier = modifier.background(ColorProvider(background))
    Box(modifier = modifier, contentAlignment = Alignment.TopStart) {
        Box(modifier = GlanceModifier.fillMaxSize().padding(if (compact) 7.dp else 11.dp)) {
            content()
        }
    }
}

/** Title line with the widget's name, a subtitle and a "+" that starts a new event. */
@Composable
@GlanceComposable
private fun WidgetHeader(
    title: String,
    subtitle: String?,
    palette: WidgetPalette,
    scale: Float,
    context: Context,
) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(text = title, style = palette.text(14f, scale, bold = true), maxLines = 1)
            if (subtitle != null) {
                Text(text = subtitle, style = palette.text(11f, scale, variant = true), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.width(6.dp))
        AddButton(palette, scale, context)
    }
}
/** A round "+" that opens the editor. */
@Composable
@GlanceComposable
private fun AddButton(palette: WidgetPalette, scale: Float, context: Context) {
    val side = (28 * scale).dp
    Box(
        modifier = GlanceModifier
            .size(side)
            .cornerRadius(side / 2)
            .background(ColorProvider(palette.accent))
            .clickable(actionStartActivity(WidgetIntents.newEvent(context))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_add),
            contentDescription = context.getString(R.string.widget_add_event),
            modifier = GlanceModifier.size(side * 0.55f),
            colorFilter = androidx.glance.ColorFilter.tint(ColorProvider(palette.onAccent)),
        )
    }
}

@Composable
@GlanceComposable
private fun MessageText(text: String, palette: WidgetPalette, scale: Float, onClick: Action? = null) {
    val base = GlanceModifier.fillMaxWidth().padding(vertical = 6.dp)
    Text(
        text = text,
        modifier = if (onClick != null) base.clickable(onClick) else base,
        style = palette.text(12f, scale, variant = true),
        maxLines = 3,
    )
}

/** One event: a colour bar, the title and its time. */
@Composable
@GlanceComposable
private fun EventRowItem(
    row: EventRow,
    palette: WidgetPalette,
    config: WidgetConfig,
    context: Context,
) {
    val scale = config.textScale
    val card = config.style == com.sumon.calendar.data.settings.WidgetStyle.Cards
    var modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(WidgetIntents.openEvent(context, row)))
    modifier = if (card) {
        modifier.background(ColorProvider(palette.card)).cornerRadius(10.dp).padding(horizontal = 7.dp, vertical = 5.dp)
    } else {
        modifier.padding(vertical = 3.dp)
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier
                .width(3.dp)
                .height((24 * scale).dp)
                .cornerRadius(1.5.dp)
                .background(ColorProvider(Color(row.color).let { if (row.isDimmed) it.copy(alpha = 0.55f) else it })),
        ) {}
        Spacer(GlanceModifier.width(7.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(text = row.title, style = palette.text(13f, scale, bold = true, dimmed = row.isDimmed), maxLines = 1)
            Text(text = row.timeText, style = palette.text(11f, scale, variant = true, dimmed = row.isDimmed), maxLines = 1)
        }
    }
}

@Composable
@GlanceComposable
private fun SectionLabel(text: String, palette: WidgetPalette, scale: Float, onClick: Action? = null) {
    val base = GlanceModifier.fillMaxWidth().padding(top = 4.dp, bottom = 1.dp)
    Text(
        text = text,
        modifier = if (onClick != null) base.clickable(onClick) else base,
        style = palette.text(11f, scale, bold = true, variant = true),
        maxLines = 1,
    )
}

/** Shown instead of the content when there is nothing to show. */
@Composable
@GlanceComposable
private fun NoticeIfNeeded(context: Context, data: WidgetData, palette: WidgetPalette, scale: Float): Boolean {
    return when {
        !data.hasPermission -> {
            MessageText(
                context.getString(R.string.widget_no_permission),
                palette,
                scale,
                onClick = actionStartActivity(WidgetIntents.openToday(context)),
            )
            true
        }
        data.noCalendars -> {
            MessageText(context.getString(R.string.widget_no_calendars), palette, scale)
            true
        }
        else -> false
    }
}

/** How many rows of [rowHeight] fit into [available], at least one. */
private fun rowsThatFit(available: Dp, rowHeight: Dp): Int = floor((available / rowHeight).toDouble()).toInt().coerceAtLeast(1)

// ---- Agenda ----

@Composable
@GlanceComposable
private fun AgendaContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    size: DpSize,
    palette: WidgetPalette,
    is24Hour: Boolean,
) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val card = config.style == WidgetStyle.Cards
    val rowHeight = ((if (card) 38 else 32) * scale).dp
    val sectionHeight = (20 * scale).dp

    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(
            title = context.getString(R.string.widget_agenda),
            subtitle = WidgetPresenter.longDate(today),
            palette = palette,
            scale = scale,
            context = context,
        )
        if (NoticeIfNeeded(context, data, palette, scale)) return@Column

        val sections = WidgetPresenter.agenda(context, data, today, config.rangeDays, now, is24Hour)
        if (sections.all { it.rows.isEmpty() }) {
            MessageText(context.getString(R.string.widget_no_events), palette, scale)
            return@Column
        }

        // Fill from the top until the widget is full; the rest becomes "+N".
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
            SectionLabel(section.label, palette, scale, onClick = actionStartActivity(WidgetIntents.openDate(context, section.date)))
            if (section.rows.isEmpty()) {
                MessageText(context.getString(R.string.widget_no_events), palette, scale)
            }
            section.rows.take(fit).forEach { row -> EventRowItem(row, palette, config, context) }
        }
        if (hidden > 0) {
            Text(
                text = context.getString(R.string.widget_more, hidden),
                style = palette.text(11f, scale, variant = true),
                maxLines = 1,
            )
        }
    }
}

// ---- Month, Month + day ----

@Composable
@GlanceComposable
private fun MonthContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    size: DpSize,
    palette: WidgetPalette,
    firstDayOfWeek: java.time.DayOfWeek,
    showDayList: Boolean,
    is24Hour: Boolean,
) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val month = YearMonth.from(today).plusMonths(config.monthOffset.toLong())
    val selected = if (showDayList) config.selectedDate ?: today else null
    val weeks = WidgetPresenter.monthGrid(data, month, firstDayOfWeek, today, selected)
    val narrow = size.width < 230.dp
    // Short widgets show dots; the grid needs about 36 dp per week to carry bars.
    val gridHeight = if (showDayList) size.height * 0.5f else (size.height - 62.dp).coerceAtLeast(80.dp)
    val withBars = !narrow && gridHeight / weeks.size >= 34.dp

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PageArrow(context.getString(R.string.previous_month), "‹", palette, scale) {
                actionRunCallback<MonthPageAction>(params(MonthPageAction.DELTA to -1))
            }
            Text(
                text = WidgetPresenter.monthTitle(month),
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(WidgetIntents.openDate(context, month.atDay(1)))),
                style = palette.text(14f, scale, bold = true, centered = true),
                maxLines = 1,
            )
            PageArrow(context.getString(R.string.next_month), "›", palette, scale) {
                actionRunCallback<MonthPageAction>(params(MonthPageAction.DELTA to 1))
            }
            Spacer(GlanceModifier.width(4.dp))
            AddButton(palette, scale * 0.9f, context)
        }

        Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp)) {
            (0..6).forEach { offset ->
                val day = firstDayOfWeek.plus(offset.toLong())
                Text(
                    text = WidgetPresenter.weekdayNarrow(LocalDate.of(2000, 1, 3).with(java.time.temporal.TemporalAdjusters.nextOrSame(day))),
                    modifier = GlanceModifier.defaultWeight(),
                    style = palette.text(10f, scale, variant = true, centered = true),
                    maxLines = 1,
                )
            }
        }

        val gridModifier = if (showDayList) {
            GlanceModifier.fillMaxWidth().height(gridHeight)
        } else {
            GlanceModifier.fillMaxWidth().defaultWeight()
        }
        Column(modifier = gridModifier) {
            weeks.forEach { week ->
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    week.forEach { slot ->
                        DayCell(
                            slot = slot,
                            palette = palette,
                            scale = scale,
                            withBars = withBars,
                            tall = gridHeight / weeks.size >= 40.dp,
                            onClick = if (showDayList) {
                                actionRunCallback<SelectDayAction>(params(SelectDayAction.EPOCH_DAY to slot.date.toEpochDay()))
                            } else {
                                actionStartActivity(WidgetIntents.openDate(context, slot.date))
                            },
                        )
                    }
                }
            }
        }

        if (showDayList && selected != null) {
            val dayEvents = WidgetPresenter.agenda(context, data, selected, 1, now, is24Hour).firstOrNull()
            SectionLabel(
                text = WidgetPresenter.dayLabel(context, selected, today) + " · " +
                    context.resources.getQuantityString(R.plurals.events_count, dayEvents?.rows?.size ?: 0, dayEvents?.rows?.size ?: 0),
                palette = palette,
                scale = scale,
                onClick = actionStartActivity(WidgetIntents.openDate(context, selected)),
            )
            val listHeight = (size.height - 62.dp - gridHeight - 20.dp * scale).coerceAtLeast(0.dp)
            val rowHeight = ((if (config.style == WidgetStyle.Cards) 38 else 32) * scale).dp
            val fit = rowsThatFit(listHeight, rowHeight)
            val rows = dayEvents?.rows.orEmpty()
            if (rows.isEmpty()) {
                MessageText(context.getString(R.string.widget_no_events), palette, scale)
            } else {
                rows.take(fit).forEach { row -> EventRowItem(row, palette, config, context) }
                if (rows.size > fit) {
                    Text(
                        text = context.getString(R.string.widget_more, rows.size - fit),
                        style = palette.text(11f, scale, variant = true),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** One day of a month grid: the number, today's highlight, and bars or dots for its events. */
@Composable
@GlanceComposable
private fun RowScope.DayCell(
slot: DaySlot,
palette: WidgetPalette,
scale: Float,
withBars: Boolean,
tall: Boolean,
onClick: Action,
) {
var modifier = GlanceModifier
        .defaultWeight()
        .fillMaxHeight()
        .padding(1.dp)
        .clickable(onClick)
    if (slot.isSelected && !slot.isToday) {
        modifier = modifier.background(ColorProvider(palette.card)).cornerRadius(8.dp)
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val numberStyle = if (slot.isToday) {
            TextStyle(
                color = ColorProvider(palette.onAccent),
                fontSize = (11 * scale).sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.glance.text.TextAlign.Center,
            )
        } else {
            TextStyle(
                color = ColorProvider(
                    if (slot.isInMonth) palette.onBackground else palette.onBackgroundVariant.copy(alpha = 0.6f),
                ),
                fontSize = (11 * scale).sp,
                fontWeight = FontWeight.Normal,
                textAlign = androidx.glance.text.TextAlign.Center,
            )
        }
        val numberBox = (22 * scale).dp
        val numberModifier = GlanceModifier
            .size(numberBox)
            .cornerRadius(numberBox / 2)
            .then(if (slot.isToday) GlanceModifier.background(ColorProvider(palette.accent)) else GlanceModifier)
        Box(modifier = numberModifier, contentAlignment = Alignment.Center) {
            Text(text = slot.dayOfMonth.toString(), style = numberStyle, maxLines = 1)
        }
        if (withBars) {
            slot.eventColors.take(if (tall) 4 else 3).forEach { argb ->
                Spacer(GlanceModifier.height(1.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .cornerRadius(1.dp)
                        .background(ColorProvider(Color(argb))),
                ) {}
            }
            if (slot.overflow > 0) {
                Text(text = "+${slot.overflow}", style = palette.text(8f, scale, variant = true), maxLines = 1)
            }
        } else if (slot.eventColors.isNotEmpty()) {
            Row(modifier = GlanceModifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                slot.eventColors.take(4).forEach { argb ->
                    Box(
                        modifier = GlanceModifier
                            .size((4 * scale).dp)
                            .cornerRadius((2 * scale).dp)
                            .background(ColorProvider(Color(argb))),
                    ) {}
                    Spacer(GlanceModifier.width((1.5 * scale).dp))
                }
            }
        }
    }
}

@Composable
@GlanceComposable
private fun PageArrow(description: String, glyph: String, palette: WidgetPalette, scale: Float, action: () -> Action) {
    Box(
        modifier = GlanceModifier
            .size((26 * scale).dp)
            .cornerRadius((13 * scale).dp)
            .clickable(action()),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            style = TextStyle(color = ColorProvider(palette.accent), fontSize = (18 * scale).sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

// ---- Today ----

@Composable
@GlanceComposable
private fun TodayContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    size: DpSize,
    palette: WidgetPalette,
    is24Hour: Boolean,
) {
    val scale = config.textScale
    val (rows, tomorrow) = WidgetPresenter.today(context, data, now, is24Hour)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(
            title = context.getString(R.string.today),
            subtitle = WidgetPresenter.longDate(now.toLocalDate()),
            palette = palette,
            scale = scale,
            context = context,
        )
        if (NoticeIfNeeded(context, data, palette, scale)) return@Column
        if (rows.isEmpty()) {
            Text(
                text = context.getString(R.string.widget_nothing_left),
                modifier = GlanceModifier.fillMaxWidth().padding(top = 8.dp),
                style = palette.text(15f, scale, bold = true),
                maxLines = 2,
            )
            val first = tomorrow
            Text(
                text = if (first != null) {
                    context.getString(R.string.widget_tomorrow_first, "${first.timeText} ${first.title}")
                } else {
                    context.getString(R.string.widget_tomorrow_none)
                },
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .then(if (first != null) GlanceModifier.clickable(actionStartActivity(WidgetIntents.openEvent(context, first))) else GlanceModifier),
                style = palette.text(12f, scale, variant = true),
                maxLines = 2,
            )
        } else {
            val rowHeight = ((if (config.style == WidgetStyle.Cards) 38 else 32) * scale).dp
            val fit = rowsThatFit(size.height - 22.dp - 34.dp * scale, rowHeight)
            rows.take(fit).forEach { row -> EventRowItem(row, palette, config, context) }
            if (rows.size > fit) {
                Text(
                    text = context.getString(R.string.widget_more, rows.size - fit),
                    style = palette.text(11f, scale, variant = true),
                    maxLines = 1,
                )
            }
        }
    }
}

// ---- Upcoming ----

@Composable
@GlanceComposable
private fun UpcomingContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    size: DpSize,
    palette: WidgetPalette,
    is24Hour: Boolean,
) {
    val scale = config.textScale
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(
            title = context.getString(R.string.widget_upcoming),
            subtitle = null,
            palette = palette,
            scale = scale,
            context = context,
        )
        if (NoticeIfNeeded(context, data, palette, scale)) return@Column
        val rowHeight = ((if (config.style == WidgetStyle.Cards) 38 else 32) * scale).dp
        val fit = rowsThatFit(size.height - 22.dp - 34.dp * scale, rowHeight)
        val rows = WidgetPresenter.upcoming(context, data, now, is24Hour, fit + 1)
        if (rows.isEmpty()) {
            MessageText(context.getString(R.string.widget_no_events), palette, scale)
        } else {
            rows.take(fit).forEach { row -> EventRowItem(row, palette, config, context) }
            val more = WidgetPresenter.upcoming(context, data, now, is24Hour, 50).size - fit
            if (more > 0 && size.height > 140.dp) {
                Text(
                    text = context.getString(R.string.widget_more, more),
                    style = palette.text(11f, scale, variant = true),
                    maxLines = 1,
                )
            }
        }
    }
}

// ---- Week strip ----

@Composable
@GlanceComposable
private fun WeekStripContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    size: DpSize,
    palette: WidgetPalette,
    firstDayOfWeek: java.time.DayOfWeek,
) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val days = WidgetPresenter.weekDays(today, firstDayOfWeek)
    val events = WidgetPresenter.visible(data.events)
    val tall = size.height >= 90.dp

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            days.forEach { date ->
                val isToday = date == today
                val colors = events.filter { event -> !event.startDate().isAfter(date) && !event.endDate().isBefore(date) }
                    .sortedWith(compareBy({ !it.isAllDay }, { it.startEpochMillis }))
                    .map { it.color }
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .padding(horizontal = 1.dp)
                        .clickable(actionStartActivity(WidgetIntents.openDate(context, date))),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = WidgetPresenter.weekdayNarrow(date),
                        style = palette.text(10f, scale, variant = !isToday).let {
                            if (isToday) TextStyle(color = ColorProvider(palette.accent), fontSize = (10 * scale).sp, fontWeight = FontWeight.Bold) else it
                        },
                        maxLines = 1,
                    )
                    val circle = (26 * scale).dp
                    Box(
                        modifier = GlanceModifier
                            .size(circle)
                            .cornerRadius(circle / 2)
                            .then(if (isToday) GlanceModifier.background(ColorProvider(palette.accent)) else GlanceModifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = if (isToday) {
                                TextStyle(
                                    color = ColorProvider(palette.onAccent),
                                    fontSize = (14 * scale).sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = androidx.glance.text.TextAlign.Center,
                                )
                            } else {
                                palette.text(14f, scale, centered = true)
                            },
                            maxLines = 1,
                        )
                    }
                    if (tall && colors.isNotEmpty()) {
                        Row(modifier = GlanceModifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            colors.take(4).forEach { argb ->
                                Box(
                                    modifier = GlanceModifier
                                        .size((4 * scale).dp)
                                        .cornerRadius((2 * scale).dp)
                                        .background(ColorProvider(Color(argb))),
                                ) {}
                                Spacer(GlanceModifier.width((1.5 * scale).dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Countdown ----

@Composable
@GlanceComposable
private fun CountdownContent(
    context: Context,
    config: WidgetConfig,
    data: WidgetData,
    now: LocalDateTime,
    palette: WidgetPalette,
    is24Hour: Boolean,
) {
    val scale = config.textScale
    val info = if (!data.hasPermission || data.noCalendars) {
        null
    } else {
        WidgetPresenter.countdown(context, data, now, config.countdownTarget, is24Hour, config.countdownSkip)
    }
    Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(
                    if (info != null) {
                        actionStartActivity(WidgetIntents.openEvent(context, info.eventId ?: 0L, info.beginMillis, info.endMillis))
                    } else {
                        actionStartActivity(WidgetIntents.openToday(context))
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!data.hasPermission) {
                Text(text = context.getString(R.string.widget_no_permission), style = palette.text(12f, scale, variant = true), maxLines = 3)
                return@Column
            }
            if (info == null) {
                Text(
                    text = context.getString(R.string.widget_countdown_none),
                    style = palette.text(14f, scale, bold = true, centered = true),
                    maxLines = 3,
                )
                return@Column
            }
            Text(
                text = info.remainingText,
                style = TextStyle(
                    color = ColorProvider(palette.accent),
                    fontSize = (24 * scale).sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.glance.text.TextAlign.Center,
                ),
                maxLines = 1,
            )
            Text(
                text = info.title,
                style = palette.text(14f, scale, bold = true, centered = true),
                maxLines = 2,
            )
            Text(
                text = info.whenText,
                style = palette.text(12f, scale, variant = true, centered = true),
                maxLines = 1,
            )
        }
        // Step through the next events; only useful when counting to "next".
        if (info != null && config.countdownTarget == WidgetConfig.COUNTDOWN_NEXT && !data.noCalendars) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(GlanceModifier.defaultWeight())
                PageArrow(context.getString(R.string.next_month), "›", palette, scale * 0.85f) {
                    actionRunCallback<CountdownNextAction>(params(CountdownNextAction.RESET to false))
                }
            }
        }
    }
}

// ---- Date ----

@Composable
@GlanceComposable
private fun DateContent(context: Context, now: LocalDateTime, size: DpSize, palette: WidgetPalette, config: WidgetConfig) {
    val scale = config.textScale
    val today = now.toLocalDate()
    val weekday = WidgetPresenter.weekdayNarrow(today).replaceFirstChar { it.uppercase() }
    val month = today.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
    val dayStyle = TextStyle(
        color = ColorProvider(palette.accent),
        fontSize = (30 * scale).sp,
        fontWeight = FontWeight.Bold,
        textAlign = androidx.glance.text.TextAlign.Center,
    )
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity(WidgetIntents.openToday(context))),
        contentAlignment = Alignment.Center,
    ) {
        if (size.width >= 110.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = today.dayOfMonth.toString(), style = dayStyle, maxLines = 1)
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Text(text = weekday, style = palette.text(13f, scale, bold = true), maxLines = 1)
                    Text(text = month, style = palette.text(12f, scale, variant = true), maxLines = 1)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = weekday, style = palette.text(11f, scale, variant = true, centered = true), maxLines = 1)
                Text(text = today.dayOfMonth.toString(), style = dayStyle, maxLines = 1)
                Text(text = month, style = palette.text(11f, scale, variant = true, centered = true), maxLines = 1)
            }
        }
    }
}

// ---- Quick add ----

@Composable
@GlanceComposable
private fun QuickAddContent(context: Context, palette: WidgetPalette) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity(WidgetIntents.newEvent(context))),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .size(46.dp)
                .cornerRadius(23.dp)
                .background(ColorProvider(palette.accent)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_add),
                contentDescription = context.getString(R.string.widget_add_event),
                modifier = GlanceModifier.size(26.dp),
                colorFilter = androidx.glance.ColorFilter.tint(ColorProvider(palette.onAccent)),
            )
        }
    }
}

// ---- Widget and receiver classes ----

class AgendaWidget : CalendarGlanceWidget(WidgetKind.Agenda)
class MonthWidget : CalendarGlanceWidget(WidgetKind.Month)
class MonthDayWidget : CalendarGlanceWidget(WidgetKind.MonthDay)
class TodayWidget : CalendarGlanceWidget(WidgetKind.Today)
class UpcomingWidget : CalendarGlanceWidget(WidgetKind.Upcoming)
class WeekStripWidget : CalendarGlanceWidget(WidgetKind.WeekStrip)
class CountdownWidget : CalendarGlanceWidget(WidgetKind.Countdown)
class DateWidget : CalendarGlanceWidget(WidgetKind.Date)
class QuickAddWidget : CalendarGlanceWidget(WidgetKind.QuickAdd)

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()
}

class MonthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()
}

class MonthDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthDayWidget()
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

class UpcomingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpcomingWidget()
}

class WeekStripWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekStripWidget()
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}

class DateWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DateWidget()
}

class QuickAddWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickAddWidget()
}
