package com.sumon.calendar.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.AppLanguage
import com.sumon.calendar.BuildConfig
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.FontChoice
import com.sumon.calendar.data.settings.HourLinesStyle
import com.sumon.calendar.data.settings.LauncherName
import com.sumon.calendar.data.settings.TimeFormatSetting
import com.sumon.calendar.data.settings.WeekNumberMode
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.ui.common.ChoiceRow
import com.sumon.calendar.ui.common.ClickRow
import com.sumon.calendar.ui.common.SegmentedChoice
import com.sumon.calendar.ui.common.SettingsCard
import com.sumon.calendar.ui.common.SettingsLabel
import com.sumon.calendar.ui.common.SliderRow
import com.sumon.calendar.ui.common.SwitchRow
import com.sumon.calendar.ui.common.durationLabel
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.month.CalendarUiState
import com.sumon.calendar.ui.month.viewLabel
import com.sumon.calendar.ui.theme.ColorPalettePreset
import com.sumon.calendar.ui.theme.ThemeMode
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Re-reads settings inside a section. Every setter bumps the revision, so the
 * section recomposes even though `AppSettings` itself is not observable.
 */
@Composable
private fun rememberRevision(settings: AppSettings): Long {
    val revision by settings.revisionFlow.collectAsState()
    return revision
}

// ---- Appearance ----

@Composable
fun AppearanceSection(
    settings: AppSettings,
    themeMode: ThemeMode,
    palette: ColorPalettePreset,
    onSelectMode: (ThemeMode) -> Unit,
    onSelectPalette: (ColorPalettePreset) -> Unit,
) {
    rememberRevision(settings)
    val haptics = rememberHaptics()
    SettingsCard(
        title = stringResource(R.string.settings_appearance),
        description = stringResource(R.string.settings_appearance_desc),
    ) {
        SegmentedChoice(
            options = ThemeMode.entries,
            selected = themeMode,
            label = { stringResource(it.titleRes) },
            onSelect = {
                haptics.tick()
                onSelectMode(it)
            },
        )

        SettingsLabel(stringResource(R.string.theme_palette_title))
        ColorPalettePreset.entries.forEach { preset ->
            val isSelected = preset == palette
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        haptics.tick()
                        onSelectPalette(preset)
                    }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    Swatch(preset.previewLightBackground, MaterialTheme.colorScheme.surface)
                    Swatch(preset.previewDarkBackground, MaterialTheme.colorScheme.surface)
                    Swatch(preset.previewAccent, MaterialTheme.colorScheme.surface)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(preset.titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(preset.subtitleRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RadioButton(selected = isSelected, onClick = { onSelectPalette(preset) })
            }
        }

        ChoiceRow(
            title = stringResource(R.string.font),
            options = FontChoice.entries,
            selected = settings.font,
            label = {
                stringResource(
                    when (it) {
                        FontChoice.System -> R.string.font_system
                        FontChoice.Serif -> R.string.font_serif
                        FontChoice.Monospace -> R.string.font_monospace
                        FontChoice.Condensed -> R.string.font_condensed
                        FontChoice.Cursive -> R.string.font_cursive
                    },
                )
            },
            onSelect = { settings.font = it },
        )
        SwitchRow(
            title = stringResource(R.string.expressive_motion),
            description = stringResource(R.string.expressive_motion_desc),
            checked = settings.expressiveMotion,
            onCheckedChange = { settings.expressiveMotion = it },
        )
        SwitchRow(
            title = stringResource(R.string.haptics),
            checked = settings.hapticsEnabled,
            onCheckedChange = { settings.hapticsEnabled = it },
        )
    }
}

@Composable
private fun Swatch(color: androidx.compose.ui.graphics.Color, ring: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, ring, CircleShape),
    )
}

// ---- Views & navigation ----

@Composable
fun ViewsSection(settings: AppSettings, state: CalendarUiState, viewSettings: com.sumon.calendar.ui.common.ViewSettings) {
    rememberRevision(settings)
    SettingsCard(
        title = stringResource(R.string.views),
        description = stringResource(R.string.settings_section_views_desc),
    ) {
        ChoiceRow(
            title = stringResource(R.string.default_view),
            options = listOf<CalendarViewMode?>(null) + CalendarViewMode.entries,
            selected = settings.defaultView,
            label = { mode -> mode?.let { viewLabel(it, settings.multiDayCount) } ?: stringResource(R.string.remember_last_view) },
            onSelect = { settings.defaultView = it },
        )
        ChoiceRow(
            title = stringResource(R.string.external_date_view),
            options = listOf<CalendarViewMode?>(null) + CalendarViewMode.entries,
            selected = settings.externalDateView,
            label = { mode -> mode?.let { viewLabel(it, settings.multiDayCount) } ?: stringResource(R.string.same_as_default) },
            onSelect = { settings.externalDateView = it },
        )
        SliderRow(
            title = stringResource(R.string.multi_day_count),
            value = settings.multiDayCount.toFloat(),
            valueRange = 2f..7f,
            steps = 4,
            onValueChange = { settings.multiDayCount = it.toInt() },
            valueLabel = { stringResource(R.string.view_multi_day, it.toInt()) },
        )

        SettingsLabel(stringResource(R.string.quick_switch_views))
        Text(
            text = stringResource(R.string.quick_switch_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CalendarViewMode.entries.forEach { mode ->
                val enabled = settings.quickSwitchViews.isEmpty() || mode in settings.quickSwitchViews
                FilterChip(
                    selected = enabled,
                    onClick = {
                        // An empty selection means "all"; the last visible view cannot be removed.
                        val current = settings.quickSwitchViews.ifEmpty { CalendarViewMode.entries.toSet() }
                        val next = if (mode in current) current - mode else current + mode
                        if (next.isNotEmpty()) {
                            settings.quickSwitchViews = if (next.size == CalendarViewMode.entries.size) emptySet() else next
                        }
                    },
                    label = { Text(viewLabel(mode, settings.multiDayCount), maxLines = 1) },
                )
            }
        }

        SwitchRow(
            title = stringResource(R.string.today_in_toolbar),
            checked = settings.showTodayInToolbar,
            onCheckedChange = { settings.showTodayInToolbar = it },
        )
        SwitchRow(
            title = stringResource(R.string.agenda_always_today),
            description = stringResource(R.string.agenda_always_today_desc),
            checked = settings.agendaAlwaysToday,
            onCheckedChange = { settings.agendaAlwaysToday = it },
        )
        SwitchRow(
            title = stringResource(R.string.dim_past_events),
            description = stringResource(R.string.dim_past_events_desc),
            checked = settings.dimPastEvents,
            onCheckedChange = { settings.dimPastEvents = it },
        )
        SwitchRow(
            title = stringResource(R.string.drag_reschedule),
            description = stringResource(R.string.drag_reschedule_desc),
            checked = settings.dragRescheduleEnabled,
            onCheckedChange = { settings.dragRescheduleEnabled = it },
        )
    }
}

// ---- Timeline ----

@Composable
fun TimelineSection(settings: AppSettings, viewSettings: com.sumon.calendar.ui.common.ViewSettings) {
    rememberRevision(settings)
    SettingsCard(
        title = stringResource(R.string.timeline),
        description = stringResource(R.string.settings_section_timeline_desc),
    ) {
        SwitchRow(
            title = stringResource(R.string.fit_whole_day),
            checked = settings.fitWholeDay,
            onCheckedChange = { settings.fitWholeDay = it },
        )
        SliderRow(
            title = stringResource(R.string.hour_height),
            value = settings.hourHeightDp.toFloat(),
            valueRange = 28f..160f,
            steps = 32,
            enabled = !settings.fitWholeDay,
            onValueChange = { settings.hourHeightDp = (it / 4f).toInt() * 4 },
            valueLabel = { stringResource(R.string.hour_height_value, ((it / 4f).toInt() * 4)) },
        )
        ChoiceRow(
            title = stringResource(R.string.hour_lines),
            options = HourLinesStyle.entries,
            selected = settings.hourLines,
            label = {
                stringResource(if (it == HourLinesStyle.Grid) R.string.hour_lines_grid else R.string.hour_lines_lines)
            },
            onSelect = { settings.hourLines = it },
        )
        val hours = (0..23).toList()
        ChoiceRow(
            title = stringResource(R.string.visible_from),
            options = hours,
            selected = settings.visibleHoursStart,
            label = { hourLabel(viewSettings.is24Hour, it) },
            onSelect = {
                settings.visibleHoursStart = it
                if (settings.visibleHoursEnd <= it) settings.visibleHoursEnd = it + 1
            },
        )
        ChoiceRow(
            title = stringResource(R.string.visible_until),
            options = ((settings.visibleHoursStart + 1)..24).toList(),
            selected = settings.visibleHoursEnd,
            label = { hourLabel(viewSettings.is24Hour, it) },
            onSelect = { settings.visibleHoursEnd = it },
        )
    }
}

@Composable
private fun hourLabel(is24Hour: Boolean, hour: Int): String = com.sumon.calendar.ui.common.Formatters.hourLabel(hour % 24, is24Hour)

// ---- Events ----

@Composable
fun EventsSection(settings: AppSettings, state: CalendarUiState) {
    rememberRevision(settings)
    SettingsCard(
        title = stringResource(R.string.events),
        description = stringResource(R.string.settings_section_events_desc),
    ) {
        SliderRow(
            title = stringResource(R.string.default_duration),
            value = settings.defaultDurationMinutes.toFloat(),
            valueRange = 5f..240f,
            steps = 46,
            onValueChange = { settings.defaultDurationMinutes = (it / 5f).toInt() * 5 },
            valueLabel = { durationLabel(((it / 5f).toInt() * 5).toLong()) },
        )
        val writable = state.calendars.filter { it.isEnabled && it.canModifyContents }
        ChoiceRow(
            title = stringResource(R.string.default_calendar),
            options = listOf<Long?>(null) + writable.map { it.id },
            selected = settings.defaultCalendarId?.takeIf { id -> writable.any { it.id == id } },
            label = { id ->
                if (id == null) {
                    stringResource(R.string.default_calendar_auto)
                } else {
                    writable.firstOrNull { it.id == id }?.displayName ?: stringResource(R.string.calendar)
                }
            },
            onSelect = { settings.defaultCalendarId = it },
        )
        SwitchRow(
            title = stringResource(R.string.title_focus),
            description = stringResource(R.string.title_focus_desc),
            checked = settings.focusTitleOnNewEvent,
            onCheckedChange = { settings.focusTitleOnNewEvent = it },
        )
    }
}

// ---- General ----

@Composable
fun GeneralSection(
    settings: AppSettings,
    onOpenLicenses: () -> Unit,
    onOpenCrashLog: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    rememberRevision(settings)
    val context = LocalContext.current
    val weekDays = listOf<DayOfWeek?>(null) + DayOfWeek.entries

    SettingsCard(
        title = stringResource(R.string.general),
        description = stringResource(R.string.settings_section_general_desc),
    ) {
        ChoiceRow(
            title = stringResource(R.string.time_format),
            options = TimeFormatSetting.entries,
            selected = settings.timeFormat,
            label = {
                stringResource(
                    when (it) {
                        TimeFormatSetting.System -> R.string.system_default
                        TimeFormatSetting.Hours12 -> R.string.format_12h
                        TimeFormatSetting.Hours24 -> R.string.format_24h
                    },
                )
            },
            onSelect = { settings.timeFormat = it },
        )
        ChoiceRow(
            title = stringResource(R.string.week_start),
            options = weekDays,
            selected = settings.weekStartDay?.let { DayOfWeek.of(it) },
            label = { day ->
                if (day == null) {
                    stringResource(R.string.locale_default)
                } else {
                    day.getDisplayName(TextStyle.FULL, Locale.getDefault())
                }
            },
            onSelect = { settings.weekStartDay = it?.value },
        )
        ChoiceRow(
            title = stringResource(R.string.week_numbers),
            options = WeekNumberMode.entries,
            selected = settings.weekNumbers,
            label = {
                stringResource(
                    when (it) {
                        WeekNumberMode.None -> R.string.off
                        WeekNumberMode.Automatic -> R.string.automatic
                        WeekNumberMode.Iso -> R.string.week_number_iso
                        WeekNumberMode.Us -> R.string.week_number_us
                    },
                )
            },
            onSelect = { settings.weekNumbers = it },
        )

        if (AppLanguage.isSupported) {
            ChoiceRow(
                title = stringResource(R.string.app_language),
                description = stringResource(R.string.language_desc),
                options = listOf<String?>(null) + AppLanguage.offeredTags,
                selected = AppLanguage.current(context) ?: settings.appLanguage,
                label = { tag -> if (tag == null) stringResource(R.string.system_default) else stringResource(R.string.app_language_english) },
                onSelect = { tag ->
                    settings.appLanguage = tag
                    AppLanguage.apply(context, tag)
                },
            )
        }

        ChoiceRow(
            title = stringResource(R.string.launcher_name),
            description = stringResource(R.string.launcher_restart_hint),
            options = LauncherName.entries,
            selected = settings.launcherName,
            label = {
                stringResource(
                    when (it) {
                        LauncherName.Calendar -> R.string.launcher_name_calendar
                        LauncherName.Capitalized -> R.string.launcher_name_capitalized
                        LauncherName.MyCalendar -> R.string.launcher_name_my_calendar
                        LauncherName.Agenda -> R.string.launcher_name_agenda
                        LauncherName.Planner -> R.string.launcher_name_planner
                    },
                )
            },
            onSelect = {
                settings.launcherName = it
                com.sumon.calendar.LauncherAppearance.apply(context, it, settings.plainLauncherIcon)
            },
        )
        ChoiceRow(
            title = stringResource(R.string.launcher_icon),
            options = listOf(false, true),
            selected = settings.plainLauncherIcon,
            label = { plain -> stringResource(if (plain) R.string.launcher_plain_icon else R.string.launcher_normal_icon) },
            onSelect = {
                settings.plainLauncherIcon = it
                com.sumon.calendar.LauncherAppearance.apply(context, settings.launcherName, it)
            },
        )

        ClickRow(
            title = stringResource(R.string.default_calendar_app),
            description = stringResource(R.string.default_app_hint),
            onClick = {
                ReminderPermissions.start(context, android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                    || ReminderPermissions.start(
                        context,
                        android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:${context.packageName}"),
                        ),
                    )
            },
        )
        SwitchRow(
            title = stringResource(R.string.crash_log),
            description = stringResource(R.string.crash_log_desc),
            checked = settings.crashLogEnabled,
            onCheckedChange = { settings.crashLogEnabled = it },
        )
        ClickRow(
            title = stringResource(R.string.crash_log),
            description = stringResource(
                if (com.sumon.calendar.data.CrashLog.logs(context).isEmpty()) R.string.crash_log_empty else R.string.crash_log_view,
            ),
            onClick = onOpenCrashLog,
        )
        ClickRow(title = stringResource(R.string.licenses), onClick = onOpenLicenses)
        ClickRow(
            title = stringResource(R.string.rerun_setup),
            description = stringResource(R.string.setup_wizard),
            onClick = onOpenSetup,
        )
    }
}

/** Version and licence line at the end of the settings. */
@Composable
fun AboutSection() {
    SettingsCard(
        title = stringResource(R.string.settings_about),
        description = stringResource(R.string.settings_about_desc),
    ) {
        Text(
            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(R.string.settings_license),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
