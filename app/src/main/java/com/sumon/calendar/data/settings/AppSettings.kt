package com.sumon.calendar.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.domain.SetTimeReminder
import com.sumon.calendar.ui.theme.ColorPalettePreset
import com.sumon.calendar.ui.theme.ThemeMode
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Typed, SharedPreferences-backed app settings. Getters are cheap and safe to
 * call from any thread; every setter bumps [revision] so flows built with
 * [observe] re-emit.
 */
class AppSettings(context: Context) {

    internal val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val revision = MutableStateFlow(0L)

    /** Bumped on every change; lets UI rebuild derived state. */
    val revisionFlow: StateFlow<Long> = revision.asStateFlow()

    private fun changed() {
        revision.value = revision.value + 1
    }

    /** Re-emits [getter]'s value whenever any setting changes. */
    fun <T> observe(getter: AppSettings.() -> T): Flow<T> =
        revision.map { getter() }.onStart { emit(getter()) }.distinctUntilChanged()

    private inline fun write(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit { block() }
        changed()
    }

    // ---- Theme ----
    var themeMode: ThemeMode
        get() = prefs.getString("theme_mode", null)?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.SYSTEM
        set(value) = write { putString("theme_mode", value.name) }

    var colorPalette: ColorPalettePreset
        get() = ColorPalettePreset.fromNameOrDefault(prefs.getString("color_palette", null))
        set(value) = write { putString("color_palette", value.name) }

    // ---- Views & navigation ----
    /** View the app opens on; null = remember the last one. */
    var defaultView: CalendarViewMode?
        get() = prefs.getString("default_view", null)?.let {
            runCatching { CalendarViewMode.valueOf(it) }.getOrNull()
        }
        set(value) = write { putString("default_view", value?.name) }

    /** View used when another app asks to show a date; null = [defaultView]. */
    var externalDateView: CalendarViewMode?
        get() = prefs.getString("external_date_view", null)?.let {
            runCatching { CalendarViewMode.valueOf(it) }.getOrNull()
        }
        set(value) = write { putString("external_date_view", value?.name) }

    /** The view in use when the app was last left; restored when no default view is set. */
    var lastView: CalendarViewMode?
        get() = prefs.getString("last_view", null)?.let {
            runCatching { CalendarViewMode.valueOf(it) }.getOrNull()
        }
        set(value) = write { putString("last_view", value?.name) }

    var multiDayCount: Int
        get() = prefs.getInt("multi_day_count", 3).coerceIn(2, 7)
        set(value) = write { putInt("multi_day_count", value.coerceIn(2, 7)) }

    /** [DayOfWeek.getValue] 1–7, or null to follow the device locale. */
    var weekStartDay: Int?
        get() = prefs.getInt("week_start_day", -1).takeIf { it in 1..7 }
        set(value) = write { putInt("week_start_day", value ?: -1) }

    var weekNumbers: WeekNumberMode
        get() = WeekNumberMode.fromKey(prefs.getString("week_numbers", null))
        set(value) = write { putString("week_numbers", value.key) }

    var visibleHoursStart: Int
        get() = prefs.getInt("visible_hours_start", 0).coerceIn(0, 23)
        set(value) = write { putInt("visible_hours_start", value.coerceIn(0, 23)) }

    var visibleHoursEnd: Int
        get() = prefs.getInt("visible_hours_end", 24).coerceIn(1, 24)
        set(value) = write { putInt("visible_hours_end", value.coerceIn(1, 24)) }

    var hourHeightDp: Int
        get() = prefs.getInt("hour_height_dp", 60).coerceIn(28, 160)
        set(value) = write { putInt("hour_height_dp", value.coerceIn(28, 160)) }

    /** Fit the whole (visible) day on one screen, ignoring [hourHeightDp]. */
    var fitWholeDay: Boolean
        get() = prefs.getBoolean("fit_whole_day", false)
        set(value) = write { putBoolean("fit_whole_day", value) }

    var hourLines: HourLinesStyle
        get() = HourLinesStyle.fromKey(prefs.getString("hour_lines", null))
        set(value) = write { putString("hour_lines", value.key) }

    var dimPastEvents: Boolean
        get() = prefs.getBoolean("dim_past_events", false)
        set(value) = write { putBoolean("dim_past_events", value) }

    var agendaAlwaysToday: Boolean
        get() = prefs.getBoolean("agenda_always_today", true)
        set(value) = write { putBoolean("agenda_always_today", value) }

    var showTodayInToolbar: Boolean
        get() = prefs.getBoolean("show_today_in_toolbar", true)
        set(value) = write { putBoolean("show_today_in_toolbar", value) }

    /** Views shown in the quick-switch pill; empty = all of them. */
    var quickSwitchViews: Set<CalendarViewMode>
        get() = prefs.getStringSet("quick_switch_views", null)
            ?.mapNotNull { raw -> runCatching { CalendarViewMode.valueOf(raw) }.getOrNull() }
            ?.toSet()
            ?: emptySet()
        set(value) = write {
            putStringSet("quick_switch_views", value.map { it.name }.toSet().ifEmpty { null })
        }

    // ---- Events ----
    var defaultDurationMinutes: Int
        get() = prefs.getInt("default_duration_minutes", 60).coerceIn(5, 24 * 60)
        set(value) = write { putInt("default_duration_minutes", value.coerceIn(5, 24 * 60)) }

    var perCalendarDefaults: Map<Long, CalendarDefaults>
        get() = PrefCodec.decodeLongMap(prefs.getString("per_calendar_defaults", null))
            .mapValues { CalendarDefaults.decode(it.value) }
        set(value) = write {
            putString(
                "per_calendar_defaults",
                PrefCodec.encodeLongMap(value.mapValues { it.value.encode() }).ifBlank { null },
            )
        }

    var defaultCalendarId: Long?
        get() = prefs.getLong("default_calendar_id", -1L).takeIf { it > 0 }
        set(value) = write { putLong("default_calendar_id", value ?: -1L) }

    var focusTitleOnNewEvent: Boolean
        get() = prefs.getBoolean("focus_title_on_new_event", true)
        set(value) = write { putBoolean("focus_title_on_new_event", value) }

    var dragRescheduleEnabled: Boolean
        get() = prefs.getBoolean("drag_reschedule_enabled", true)
        set(value) = write { putBoolean("drag_reschedule_enabled", value) }

    // ---- Calendars ----

    /** Calendars hidden in a specific view: view name -> ids. */
    var hiddenCalendarsByView: Map<CalendarViewMode, Set<Long>>
        get() = PrefCodec.decodeStringSets(prefs.getString("hidden_calendars_by_view", null))
            .mapNotNull { (key, ids) ->
                runCatching { CalendarViewMode.valueOf(key) }.getOrNull()?.let { it to ids }
            }
            .toMap()
        set(value) = write {
            putString(
                "hidden_calendars_by_view",
                PrefCodec.encodeStringSets(value.entries.associate { (view, ids) -> view.name to ids }).ifBlank { null },
            )
        }

    /** Hidden accounts, as "accountName|accountType". */
    var hiddenAccounts: Set<String>
        get() = prefs.getStringSet("hidden_accounts", null) ?: emptySet()
        set(value) = write { putStringSet("hidden_accounts", value.ifEmpty { null }) }

    var calendarGroups: Map<Long, CalendarGroup>
        get() = PrefCodec.decodeLongMap(prefs.getString("calendar_groups", null))
            .mapNotNull { (id, raw) -> CalendarGroup.decode(id, raw)?.let { id to it } }
            .toMap()
        set(value) = write {
            putString(
                "calendar_groups",
                PrefCodec.encodeLongMap(value.mapValues { it.value.encode() }).ifBlank { null },
            )
        }

    fun nextGroupId(): Long = (calendarGroups.keys.maxOrNull() ?: 0L) + 1L

    /** Calendars whose colour the app overrides locally (synced calendars refuse writes). */
    var localCalendarColors: Map<Long, Int>
        get() = PrefCodec.decodeLongMap(prefs.getString("local_calendar_colors", null))
            .mapNotNull { (id, raw) -> raw.toIntOrNull()?.let { id to it } }
            .toMap()
        set(value) = write {
            putString(
                "local_calendar_colors",
                PrefCodec.encodeLongMap(value.mapValues { it.value.toString() }).ifBlank { null },
            )
        }

    var recentCalendarColors: List<Int>
        get() = prefs.getString("recent_calendar_colors", null)
            ?.split(',')?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        set(value) = write { putString("recent_calendar_colors", value.take(12).joinToString(",")) }

    var recentEventColors: List<Int>
        get() = prefs.getString("recent_event_colors", null)
            ?.split(',')?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        set(value) = write { putString("recent_event_colors", value.take(12).joinToString(",")) }

    // ---- Contacts ----
    var contactEventsEnabled: Boolean
        get() = prefs.getBoolean("contact_events_enabled", false)
        set(value) = write { putBoolean("contact_events_enabled", value) }

    var contactEventsCalendarId: Long?
        get() = prefs.getLong("contact_events_calendar_id", -1L).takeIf { it > 0 }
        set(value) = write { putLong("contact_events_calendar_id", value ?: -1L) }

    // ---- Reminders ----
    var defaultSnoozeMinutes: Int
        get() = prefs.getInt("default_snooze_minutes", 10).coerceIn(1, 24 * 60)
        set(value) = write { putInt("default_snooze_minutes", value.coerceIn(1, 24 * 60)) }

    var alertStyle: AlertStyle
        get() = AlertStyle.fromKey(prefs.getString("alert_style", null))
        set(value) = write { putString("alert_style", value.key) }

    /** Alarm sound used by full-screen reminders; null = the device alarm sound. */
    var alarmSoundUri: String?
        get() = prefs.getString("alarm_sound_uri", null)
        set(value) = write { putString("alarm_sound_uri", value) }

    var dailySummaryEnabled: Boolean
        get() = prefs.getBoolean("daily_summary_enabled", false)
        set(value) = write { putBoolean("daily_summary_enabled", value) }

    var dailySummaryTime: LocalTime
        get() = LocalTime.ofSecondOfDay(prefs.getInt("daily_summary_time_seconds", 8 * 3600).coerceIn(0, 86399).toLong())
        set(value) = write { putInt("daily_summary_time_seconds", value.toSecondOfDay()) }

    /** Only calendars with an entry deviate from the defaults. */
    var perCalendarNotifications: Map<Long, CalendarNotificationSettings>
        get() = PrefCodec.decodeLongMap(prefs.getString("per_calendar_notifications", null))
            .mapValues { CalendarNotificationSettings.decode(it.value) }
        set(value) = write {
            putString(
                "per_calendar_notifications",
                PrefCodec.encodeLongMap(value.mapValues { it.value.encode() }).ifBlank { null },
            )
        }

    fun notificationSettingsFor(calendarId: Long): CalendarNotificationSettings =
        perCalendarNotifications[calendarId] ?: CalendarNotificationSettings.Default

    /** Exact set-time rules, keyed by event id. */
    var setTimeReminders: Map<Long, List<SetTimeReminder>>
        get() = PrefCodec.decodeLongMap(prefs.getString("set_time_reminders", null))
            .mapValues { (_, raw) -> raw.split(';').mapNotNull { SetTimeReminder.decode(it) } }
        set(value) = write {
            putString(
                "set_time_reminders",
                PrefCodec.encodeLongMap(
                    value.filterValues { it.isNotEmpty() }
                        .mapValues { (_, rules) -> rules.joinToString(";") { it.encode() } },
                ).ifBlank { null },
            )
        }

    fun setTimeRemindersFor(eventId: Long): List<SetTimeReminder> = setTimeReminders[eventId].orEmpty()

    // ---- Backup ----
    var autoBackupEnabled: Boolean
        get() = prefs.getBoolean("auto_backup_enabled", false)
        set(value) = write { putBoolean("auto_backup_enabled", value) }

    /** SAF tree uri of the backup folder. */
    var autoBackupDirUri: String?
        get() = prefs.getString("auto_backup_dir_uri", null)
        set(value) = write { putString("auto_backup_dir_uri", value) }

    /** Also write a backup shortly after each change, not only once a day. */
    var autoBackupAfterChanges: Boolean
        get() = prefs.getBoolean("auto_backup_after_changes", true)
        set(value) = write { putBoolean("auto_backup_after_changes", value) }

    var lastAutoBackupMillis: Long
        get() = prefs.getLong("last_auto_backup_millis", 0L)
        set(value) = write { putLong("last_auto_backup_millis", value) }

    // ---- General ----
    var timeFormat: TimeFormatSetting
        get() = TimeFormatSetting.fromKey(prefs.getString("time_format", null))
        set(value) = write { putString("time_format", value.key) }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics_enabled", true)
        set(value) = write { putBoolean("haptics_enabled", value) }

    /** Spring-based Material 3 Expressive motion for transitions. */
    var expressiveMotion: Boolean
        get() = prefs.getBoolean("expressive_motion", true)
        set(value) = write { putBoolean("expressive_motion", value) }

    var font: FontChoice
        get() = FontChoice.fromKey(prefs.getString("font_family", null))
        set(value) = write { putString("font_family", value.key) }

    var plainLauncherIcon: Boolean
        get() = prefs.getBoolean("plain_launcher_icon", false)
        set(value) = write { putBoolean("plain_launcher_icon", value) }

    var launcherName: LauncherName
        get() = LauncherName.fromKey(prefs.getString("launcher_name", null))
        set(value) = write { putString("launcher_name", value.key) }

    /** BCP-47 tag, or null for the system language (Android 13+). */
    var appLanguage: String?
        get() = prefs.getString("app_language", null)
        set(value) = write { putString("app_language", value) }

    var crashLogEnabled: Boolean
        get() = prefs.getBoolean("crash_log_enabled", false)
        set(value) = write { putBoolean("crash_log_enabled", value) }

    var setupCompleted: Boolean
        get() = prefs.getBoolean("setup_completed", false)
        set(value) = write { putBoolean("setup_completed", value) }

    // ---- Calendars disabled app-wide (shared key with LocalCalendarRepository) ----
    fun getDisabledCalendarIds(): Set<Long> =
        prefs.getStringSet("disabled_calendar_ids", null)
            ?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()

    fun setDisabledCalendarIds(ids: Set<Long>) {
        write { putStringSet("disabled_calendar_ids", ids.map { it.toString() }.toSet()) }
    }

    // ---- Settings backup ----

    /** Every user-editable key with its raw value, for backup/restore. */
    fun exportAll(): Map<String, Any?> = prefs.all.toMap()

    fun importAll(from: Map<String, *>) {
        prefs.edit {
            from.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Collection<*> -> putStringSet(key, value.map { it.toString() }.toSet())
                }
            }
        }
        changed()
    }

    companion object {
        const val PREFS_NAME = "calendar_settings"
    }
}

/** The first day of the week to use: the setting, else the locale default. */
fun AppSettings.firstDayOfWeek(locale: java.util.Locale = java.util.Locale.getDefault()): DayOfWeek =
    weekStartDay?.let { DayOfWeek.of(it) }
        ?: java.time.temporal.WeekFields.of(locale).firstDayOfWeek
