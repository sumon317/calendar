package com.sumon.calendar.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.WidgetBackground
import com.sumon.calendar.data.settings.WidgetStyle
import com.sumon.calendar.data.settings.WidgetTextSize
import com.sumon.calendar.data.settings.WidgetTheme
import com.sumon.calendar.ui.common.ChoiceRow
import com.sumon.calendar.ui.common.SegmentedChoice
import com.sumon.calendar.ui.common.SettingsCard
import com.sumon.calendar.ui.common.SliderRow
import com.sumon.calendar.ui.common.SwitchRow
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.theme.CalendarTheme
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings of one widget: shown by the launcher when the widget is placed
 * (if it asks), and again later from Settings → Widgets & tiles.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        // Leaving without saving must cancel adding the widget.
        setResult(Activity.RESULT_CANCELED, result)

        val kind = CalendarWidgetRegistry.kindOfWidgetId(this, appWidgetId)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || kind == null) {
            finish()
            return
        }

        lifecycleScope.launch {
            val appContext = applicationContext
            val glanceId = GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId)
            val stored = runCatching { getAppWidgetState(appContext, PreferencesGlanceStateDefinition, glanceId) }.getOrNull()
            val initial = stored?.let { WidgetConfig.fromPrefs(it) } ?: WidgetConfig()
            val repository = LocalCalendarRepository(appContext)
            val calendars = if (repository.hasPermissions()) {
                runCatching { repository.getCalendars() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val settings = AppSettings(appContext)

            setContent {
                CalendarTheme(palette = settings.colorPalette, themeMode = settings.themeMode, font = settings.font) {
                    WidgetConfigScreen(
                        kind = kind,
                        initial = initial,
                        calendars = calendars,
                        onSave = { next ->
                            lifecycleScope.launch {
                                save(appContext, glanceId, kind, initial, next)
                                setResult(Activity.RESULT_OK, result)
                                finish()
                            }
                        },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        suspend fun save(
            context: Context,
            glanceId: androidx.glance.GlanceId,
            kind: WidgetKind,
            previous: WidgetConfig,
            next: WidgetConfig,
        ) {
            updateAppWidgetState(context, glanceId) { prefs -> WidgetConfig.applyTo(previous, next, prefs) }
            CalendarWidgetRegistry.entry(kind).factory().update(context, glanceId)
        }
    }
}

/** Background and text-size labels shared with the settings list. */
@Composable
fun WidgetBackground.label(): String = stringResource(
    when (this) {
        WidgetBackground.Tinted -> R.string.widget_tinted
        WidgetBackground.Solid -> R.string.widget_solid
        WidgetBackground.Transparent -> R.string.widget_transparent
    },
)

@Composable
fun WidgetTheme.label(): String = stringResource(
    when (this) {
        WidgetTheme.System -> R.string.widget_theme_system
        WidgetTheme.Light -> R.string.widget_theme_light
        WidgetTheme.Dark -> R.string.widget_theme_dark
    },
)

@Composable
fun WidgetTextSize.label(): String = stringResource(
    when (this) {
        WidgetTextSize.Small -> R.string.text_small
        WidgetTextSize.Medium -> R.string.text_medium
        WidgetTextSize.Large -> R.string.text_large
    },
)

@Composable
fun WidgetStyle.label(): String = stringResource(
    when (this) {
        WidgetStyle.Cards -> R.string.style_card
        WidgetStyle.Lines -> R.string.style_classic
    },
)

/** Kinds that show a list of events and therefore honour range and style. */
private val LIST_KINDS = setOf(
    WidgetKind.Agenda,
    WidgetKind.Today,
    WidgetKind.Upcoming,
    WidgetKind.MonthDay,
    WidgetKind.WeekStrip,
    WidgetKind.Countdown,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetConfigScreen(
    kind: WidgetKind,
    initial: WidgetConfig,
    calendars: List<DeviceCalendar>,
    onSave: (WidgetConfig) -> Unit,
    onCancel: () -> Unit,
) {
    var config by remember { mutableStateOf(initial) }
    val entry = CalendarWidgetRegistry.entry(kind)
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val hasContent = kind in LIST_KINDS
    val hasCalendars = kind != WidgetKind.Date && kind != WidgetKind.QuickAdd
    val hasRange = kind == WidgetKind.Agenda || kind == WidgetKind.Upcoming
    val hasStyle = kind == WidgetKind.Agenda || kind == WidgetKind.Today || kind == WidgetKind.Upcoming
    val previewHeight = (entry.rows * 62).dp.coerceAtMost(300.dp)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.widget_configuration)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            haptics.tick()
                            onSave(config)
                        },
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.save))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = innerPadding.let {
                androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = it.calculateTopPadding() + 12.dp,
                    bottom = it.calculateBottomPadding() + 24.dp,
                )
            },
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "preview") {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(14.dp),
                ) {
                    WidgetPreview(
                        kind = kind,
                        config = config,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(previewHeight),
                        size = DpSize(maxWidth, previewHeight),
                    )
                }
            }

            item(key = "appearance") {
                SettingsCard(title = stringResource(R.string.widget_background)) {
                    SegmentedChoice(
                        options = WidgetBackground.entries,
                        selected = config.background,
                        label = { it.label() },
                        onSelect = { config = config.copy(background = it) },
                    )
                    if (config.background == WidgetBackground.Transparent) {
                        SwitchRow(
                            title = stringResource(R.string.widget_invert_text),
                            checked = config.invertText,
                            onCheckedChange = { config = config.copy(invertText = it) },
                        )
                    } else {
                        SliderRow(
                            title = stringResource(R.string.widget_opacity),
                            value = config.opacity,
                            valueRange = 0f..1f,
                            onValueChange = { config = config.copy(opacity = it) },
                            valueLabel = { stringResource(R.string.widget_opacity_value, (it * 100).roundToInt()) },
                        )
                    }
                    ChoiceRow(
                        title = stringResource(R.string.widget_theme),
                        options = WidgetTheme.entries,
                        selected = config.theme,
                        label = { it.label() },
                        onSelect = { config = config.copy(theme = it) },
                    )
                    ChoiceRow(
                        title = stringResource(R.string.widget_text_size),
                        options = WidgetTextSize.entries,
                        selected = config.textSize,
                        label = { it.label() },
                        onSelect = { config = config.copy(textSize = it) },
                    )
                }
            }

            if (hasContent && (hasRange || hasStyle)) {
                item(key = "content") {
                    SettingsCard(title = stringResource(R.string.widget_range)) {
                        if (hasRange) {
                            SliderRow(
                                title = stringResource(R.string.widget_range),
                                value = config.rangeDays.toFloat(),
                                valueRange = 1f..WidgetConfig.MAX_RANGE_DAYS.toFloat(),
                                onValueChange = { config = config.copy(rangeDays = it.roundToInt()) },
                                valueLabel = { stringResource(R.string.days_value, it.roundToInt()) },
                                steps = WidgetConfig.MAX_RANGE_DAYS - 2,
                            )
                        }
                        if (hasStyle) {
                            ChoiceRow(
                                title = stringResource(R.string.widget_style),
                                options = WidgetStyle.entries,
                                selected = config.style,
                                label = { it.label() },
                                onSelect = { config = config.copy(style = it) },
                            )
                        }
                    }
                }
            }

            if (kind == WidgetKind.Countdown) {
                item(key = "countdown") {
                    SettingsCard(
                        title = stringResource(R.string.widget_countdown_target),
                        description = stringResource(R.string.widget_countdown_desc),
                    ) {
                        CountdownTargetPicker(
                            selected = config.countdownTarget,
                            onSelect = { config = config.copy(countdownTarget = it, countdownSkip = 0) },
                        )
                    }
                }
            }

            if (hasCalendars) {
                item(key = "calendars") {
                    SettingsCard(
                        title = stringResource(R.string.widget_calendars),
                        description = if (config.calendarIds.isEmpty()) stringResource(R.string.widget_all_calendars) else null,
                    ) {
                        if (calendars.isEmpty()) {
                            Text(
                                text = stringResource(R.string.widget_no_calendars),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        calendars.forEach { calendar ->
                            val checked = config.calendarIds.isEmpty() || calendar.id in config.calendarIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        // Ticking one calendar of an "all" widget narrows the list to it.
                                        val current = config.calendarIds.ifEmpty { calendars.map { it.id }.toSet() }
                                        val next = if (calendar.id in current) current - calendar.id else current + calendar.id
                                        config = config.copy(
                                            calendarIds = if (next.size == calendars.size) emptySet() else next,
                                        )
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(colorFor(calendar.color)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(calendar.displayName, style = MaterialTheme.typography.bodyLarge)
                                    if (calendar.accountName.isNotBlank()) {
                                        Text(
                                            calendar.accountName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bottom") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** "Next event", or one specific upcoming event, for the countdown widget. */
@Composable
private fun CountdownTargetPicker(selected: String, onSelect: (String) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val rows by produceState(initialValue = emptyList<com.sumon.calendar.widget.EventRow>(), key1 = Unit) {
        value = withContext(Dispatchers.IO) {
            val now = LocalDateTime.now()
            val is24Hour = WidgetPresenter.is24Hour(appContext)
            val data = WidgetPresenter.load(appContext, WidgetConfig(), LocalDate.now(), 90)
            WidgetPresenter.upcoming(appContext, data, now, is24Hour, 20)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        TargetRow(
            label = stringResource(R.string.countdown_next_event),
            checked = selected == WidgetConfig.COUNTDOWN_NEXT,
            onClick = { onSelect(WidgetConfig.COUNTDOWN_NEXT) },
        )
        rows.forEach { row ->
            TargetRow(
                label = "${row.title} · ${row.timeText}",
                checked = selected == row.eventId.toString(),
                onClick = { onSelect(row.eventId.toString()) },
            )
        }
    }
}

@Composable
private fun TargetRow(label: String, checked: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = checked, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
    }
}
