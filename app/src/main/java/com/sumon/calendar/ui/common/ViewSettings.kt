package com.sumon.calendar.ui.common

import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.HourLinesStyle
import com.sumon.calendar.data.settings.TimeFormatSetting
import com.sumon.calendar.data.settings.WeekNumberMode
import com.sumon.calendar.domain.CalendarViewMode
import java.time.DayOfWeek
import java.util.Locale

/** Everything the calendar views need to render, derived from the settings store. */
data class ViewSettings(
    val firstDayOfWeek: DayOfWeek,
    val weekNumbers: WeekNumberMode,
    val is24Hour: Boolean,
    val hourHeightDp: Int,
    val fitWholeDay: Boolean,
    val hourLines: HourLinesStyle,
    val visibleStartHour: Int,
    val visibleEndHour: Int,
    val dimPastEvents: Boolean,
    val dragReschedule: Boolean,
    val haptics: Boolean,
    val expressiveMotion: Boolean,
    val multiDayCount: Int,
    val agendaAlwaysToday: Boolean,
    val showTodayInToolbar: Boolean,
    val quickSwitchViews: Set<CalendarViewMode>,
    val defaultDurationMinutes: Int,
    val focusTitleOnNewEvent: Boolean,
) {
    /** Views offered in the quick switcher, in canonical order. */
    val switchableViews: List<CalendarViewMode>
        get() = CalendarViewMode.entries.filter { quickSwitchViews.isEmpty() || it in quickSwitchViews }

    companion object {
        fun from(settings: AppSettings, systemIs24Hour: Boolean): ViewSettings = ViewSettings(
            firstDayOfWeek = settings.weekStartDay?.let { DayOfWeek.of(it) }
                ?: java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek,
            weekNumbers = settings.weekNumbers,
            is24Hour = when (settings.timeFormat) {
                TimeFormatSetting.System -> systemIs24Hour
                TimeFormatSetting.Hours12 -> false
                TimeFormatSetting.Hours24 -> true
            },
            hourHeightDp = settings.hourHeightDp,
            fitWholeDay = settings.fitWholeDay,
            hourLines = settings.hourLines,
            visibleStartHour = settings.visibleHoursStart,
            visibleEndHour = settings.visibleHoursEnd.coerceAtLeast(settings.visibleHoursStart + 1),
            dimPastEvents = settings.dimPastEvents,
            dragReschedule = settings.dragRescheduleEnabled,
            haptics = settings.hapticsEnabled,
            expressiveMotion = settings.expressiveMotion,
            multiDayCount = settings.multiDayCount,
            agendaAlwaysToday = settings.agendaAlwaysToday,
            showTodayInToolbar = settings.showTodayInToolbar,
            quickSwitchViews = settings.quickSwitchViews,
            defaultDurationMinutes = settings.defaultDurationMinutes,
            focusTitleOnNewEvent = settings.focusTitleOnNewEvent,
        )
    }
}
