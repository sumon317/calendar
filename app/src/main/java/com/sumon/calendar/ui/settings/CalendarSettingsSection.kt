@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.sumon.calendar.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.CalendarDefaults
import com.sumon.calendar.data.settings.CalendarNotificationSettings
import com.sumon.calendar.ui.common.ChoiceRow
import com.sumon.calendar.ui.common.ColorPickerDialog
import com.sumon.calendar.ui.common.durationLabel
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.SettingsCard
import com.sumon.calendar.ui.common.SettingsDivider
import com.sumon.calendar.ui.common.SettingsLabel
import com.sumon.calendar.ui.common.SwitchRow
import com.sumon.calendar.ui.common.leadTimeLabel
import com.sumon.calendar.ui.common.rememberHaptics

private val DEFAULT_REMINDER_CHOICES = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2 * 1440, 3 * 1440, 5 * 1440, 7 * 1440, 14 * 1440, 21 * 1440)
private val DURATION_CHOICES = listOf(15, 30, 45, 60, 90, 120, 180, 240)

/**
 * Google account sync: accounts found on the device, sync now, sign in.
 */
@Composable
fun SyncSection(
    accountCount: Int,
    accountNames: List<String>,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onSignInGoogle: () -> Unit,
    onOpenSyncSettings: () -> Unit,
) {
    SettingsCard(
        title = stringResource(R.string.google_accounts_title),
        description = stringResource(R.string.settings_accounts_sync_desc),
    ) {
        if (accountNames.isEmpty()) {
            Text(
                text = stringResource(R.string.google_no_accounts),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.google_connected_accounts, accountCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            accountNames.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(androidx.compose.ui.graphics.Color(0xFF34A853)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Button(onClick = onSyncNow, enabled = !isSyncing, modifier = Modifier.fillMaxWidth()) {
            if (isSyncing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.google_syncing))
            } else {
                Icon(Icons.Default.Sync, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.google_sync_now))
            }
        }
        OutlinedButton(onClick = onSignInGoogle, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.google_add_account))
        }
        TextButton(onClick = onOpenSyncSettings, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.google_sync_settings))
        }
    }
}

/**
 * Every calendar on the device: visibility app-wide, colour, default calendar,
 * per-calendar defaults and notifications, plus local calendar creation and
 * contact dates.
 */
@Composable
fun CalendarsSection(
    settings: AppSettings,
    calendars: List<DeviceCalendar>,
    onToggleEnabled: (Long, Boolean) -> Unit,
    onEnableAll: () -> Unit,
    onDisableAll: () -> Unit,
    onSetColor: (Long, Int) -> Unit,
    onSetDefault: (Long?) -> Unit,
    onCreateLocal: (String, Int) -> Unit,
    onContactEvents: (Boolean) -> Unit,
    onSyncContacts: () -> Unit,
    onContactCalendar: (Long?) -> Unit,
) {
    val revision by settings.revisionFlow.collectAsState()
    val context = LocalContext.current
    var colorTarget by remember { mutableStateOf<DeviceCalendar?>(null) }
    var optionsTarget by remember { mutableStateOf<DeviceCalendar?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }

    // Grouped by account: local calendars first, then each account.
    val sections = remember(calendars) {
        calendars
            .groupBy { it.accountName to it.accountType }
            .toList()
            .sortedWith(compareBy({ !it.first.second.equals("local", ignoreCase = true) && it.first.first.isNotBlank() }, { it.first.first.lowercase() }))
    }

    SettingsCard(
        title = stringResource(R.string.calendars),
        description = stringResource(R.string.settings_section_calendars_desc),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { showCreate = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.create_local_calendar))
            }
        }

        sections.forEach { (account, members) ->
            val (accountName, accountType) = account
            val label = when {
                accountType == "local" || accountName.isBlank() -> stringResource(R.string.settings_local_account)
                else -> accountName
            }
            Spacer(Modifier.size(4.dp))
            SettingsLabel(label)
            members.forEach { calendar ->
                CalendarRow(
                    calendar = calendar,
                    isDefault = settings.defaultCalendarId == calendar.id,
                    notifications = settings.notificationSettingsFor(calendar.id),
                    onToggleEnabled = { onToggleEnabled(calendar.id, it) },
                    onColor = { colorTarget = calendar },
                    onOptions = { optionsTarget = calendar },
                )
            }
        }

        SettingsDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onEnableAll) { Text(stringResource(R.string.settings_enable_all)) }
            TextButton(onClick = onDisableAll) { Text(stringResource(R.string.settings_disable_all)) }
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.calendars_enabled_count, calendars.count { it.isEnabled }, calendars.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        Text(
            text = stringResource(R.string.hide_in_view_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SettingsCard(
        title = stringResource(R.string.contacts_events),
        description = stringResource(R.string.contacts_events_desc),
    ) {
        val contactsGranted = ReminderPermissions.contactsGranted(context)
        SwitchRow(
            title = stringResource(R.string.contacts_events),
            checked = settings.contactEventsEnabled,
            onCheckedChange = onContactEvents,
        )
        if (settings.contactEventsEnabled) {
            val target = calendars.firstOrNull { it.id == settings.contactEventsCalendarId }
            Text(
                text = stringResource(R.string.contact_events_calendar_choice) + ": " +
                    (target?.displayName ?: stringResource(R.string.default_calendar_auto)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                calendars.filter { it.canModifyContents }.forEach { calendar ->
                    val selected = calendar.id == settings.contactEventsCalendarId
                    FilterChip(
                        selected = selected,
                        onClick = { onContactCalendar(calendar.id) },
                        label = { Text(calendar.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            OutlinedButton(onClick = onSyncContacts, enabled = contactsGranted, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (contactsGranted) R.string.sync_contacts_now else R.string.contacts_permission_needed))
            }
        }
    }

    colorTarget?.let { calendar ->
        ColorPickerDialog(
            title = stringResource(R.string.change_color) + " · " + calendar.displayName,
            current = settings.localCalendarColors[calendar.id] ?: calendar.color,
            recent = settings.recentCalendarColors,
            onPick = { color ->
                onSetColor(calendar.id, color)
                colorTarget = null
            },
            onDismiss = { colorTarget = null },
        )
    }

    optionsTarget?.let { calendar ->
        CalendarOptionsDialog(
            calendar = calendar,
            settings = settings,
            isDefault = settings.defaultCalendarId == calendar.id,
            onSetDefault = { onSetDefault(if (it) calendar.id else null) },
            onDismiss = { optionsTarget = null },
        )
    }

    if (showCreate) {
        CreateCalendarDialog(
            recentColors = settings.recentCalendarColors,
            onCreate = { name, color ->
                showCreate = false
                onCreateLocal(name, color)
            },
            onDismiss = { showCreate = false },
        )
    }
}

@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    isDefault: Boolean,
    notifications: CalendarNotificationSettings,
    onToggleEnabled: (Boolean) -> Unit,
    onColor: () -> Unit,
    onOptions: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOptions)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(onClick = onColor)
                .padding(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(com.sumon.calendar.ui.common.colorFor(calendar.color)),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val tags = buildList {
                if (isDefault) add(stringResource(R.string.default_calendar))
                if (!calendar.canModifyContents) add(stringResource(R.string.read_only))
                if (!notifications.enabled) add(stringResource(R.string.notifications_enabled) + ": " + stringResource(R.string.off))
            }
            if (tags.isNotEmpty()) {
                Text(
                    text = tags.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (calendar.canModifyContents) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(checked = calendar.isEnabled, onCheckedChange = onToggleEnabled)
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.calendar_options))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.change_color)) },
                    onClick = {
                        menuOpen = false
                        onColor()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.calendar_options)) },
                    onClick = {
                        menuOpen = false
                        onOptions()
                    },
                )
            }
        }
    }
}

/** Per-calendar defaults and notifications. */
@Composable
private fun CalendarOptionsDialog(
    calendar: DeviceCalendar,
    settings: AppSettings,
    isDefault: Boolean,
    onSetDefault: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val revision by settings.revisionFlow.collectAsState()
    val context = LocalContext.current
    val defaults = settings.perCalendarDefaults[calendar.id] ?: CalendarDefaults()
    val notifications = settings.notificationSettingsFor(calendar.id)
    val is24Hour = com.sumon.calendar.ui.common.ViewSettings.from(settings, android.text.format.DateFormat.is24HourFormat(context)).is24Hour
    var showReminders by remember { mutableStateOf(false) }
    var showAllDayTime by remember { mutableStateOf(false) }

    fun updateDefaults(transform: (CalendarDefaults) -> CalendarDefaults) {
        settings.perCalendarDefaults = settings.perCalendarDefaults + (calendar.id to transform(defaults))
    }

    fun updateNotifications(transform: (CalendarNotificationSettings) -> CalendarNotificationSettings) {
        settings.perCalendarNotifications = settings.perCalendarNotifications + (calendar.id to transform(notifications))
        com.sumon.calendar.data.reminders.ReminderNotifier.ensureChannel(context, calendar.id, calendar.displayName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(calendar.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (!calendar.canModifyContents) {
                    Text(
                        text = stringResource(R.string.read_only),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(
                    title = stringResource(R.string.default_calendar),
                    checked = isDefault,
                    onCheckedChange = onSetDefault,
                )

                SettingsDivider()
                SettingsLabel(stringResource(R.string.reminders))
                ChoiceRow(
                    title = stringResource(R.string.default_duration),
                    options = listOf<Int?>(null) + DURATION_CHOICES,
                    selected = defaults.durationMinutes,
                    label = { minutes -> minutes?.let { durationLabel(it.toLong()) } ?: stringResource(R.string.default_label) },
                    onSelect = { minutes -> updateDefaults { it.copy(durationMinutes = minutes) } },
                )
                val reminderSummary = defaults.reminders
                    ?.takeIf { it.isNotEmpty() }
                    ?.map { leadTimeLabel(it) }
                    ?.joinToString(", ")
                    ?: stringResource(R.string.default_label)
                com.sumon.calendar.ui.common.ClickRow(
                    title = stringResource(R.string.default_reminders),
                    description = reminderSummary,
                    onClick = { showReminders = true },
                )
                com.sumon.calendar.ui.common.ClickRow(
                    title = stringResource(R.string.all_day_reminder_time),
                    description = defaults.allDayReminderMinuteOfDay?.let { Formatters.minuteOfDayLabel(it, is24Hour) }
                        ?: stringResource(R.string.default_label),
                    onClick = { showAllDayTime = true },
                )

                SettingsDivider()
                SettingsLabel(stringResource(R.string.calendar_notifications))
                SwitchRow(
                    title = stringResource(R.string.notifications_enabled),
                    checked = notifications.enabled,
                    onCheckedChange = { value -> updateNotifications { it.copy(enabled = value) } },
                )
                SwitchRow(
                    title = stringResource(R.string.full_screen),
                    checked = notifications.fullScreen,
                    enabled = notifications.enabled,
                    onCheckedChange = { value -> updateNotifications { it.copy(fullScreen = value) } },
                )
                SwitchRow(
                    title = stringResource(R.string.sound_none),
                    checked = notifications.soundUri == "",
                    enabled = notifications.enabled,
                    onCheckedChange = { silent -> updateNotifications { it.copy(soundUri = if (silent) "" else null) } },
                )
                Text(
                    text = stringResource(R.string.open_channel_settings),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable {
                            ReminderPermissions.start(context, ReminderPermissions.channelIntent(context, ReminderPermissions.channelFor(calendar.id)))
                        },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )

    if (showReminders) {
        DefaultRemindersDialog(
            selected = defaults.reminders,
            onPick = { reminders ->
                showReminders = false
                updateDefaults { it.copy(reminders = reminders) }
            },
            onDismiss = { showReminders = false },
        )
    }
    if (showAllDayTime) {
        AllDayTimeDialog(
            current = defaults.allDayReminderMinuteOfDay,
            is24Hour = is24Hour,
            onPick = { minute ->
                showAllDayTime = false
                updateDefaults { it.copy(allDayReminderMinuteOfDay = minute) }
            },
            onDismiss = { showAllDayTime = false },
        )
    }
}

/** Default reminders of a calendar: several can be ticked; none ticked means the global default. */
@Composable
private fun DefaultRemindersDialog(
    selected: List<Int>?,
    onPick: (List<Int>?) -> Unit,
    onDismiss: () -> Unit,
) {
    var current by remember { mutableStateOf(selected.orEmpty().toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.default_reminders)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                DEFAULT_REMINDER_CHOICES.forEach { minutes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                current = if (minutes in current) current - minutes else current + minutes
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = minutes in current, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(leadTimeLabel(minutes), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current.sorted().takeIf { it.isNotEmpty() }) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The time of day at which all-day events of a calendar remind. */
@Composable
private fun AllDayTimeDialog(
    current: Int?,
    is24Hour: Boolean,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = androidx.compose.material3.rememberTimePickerState(
        initialHour = (current ?: 9 * 60) / 60,
        initialMinute = (current ?: 9 * 60) % 60,
        is24Hour = is24Hour,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.all_day_reminder_time)) },
        text = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                androidx.compose.material3.TimePicker(state = state)
                TextButton(onClick = { onPick(null) }) { Text(stringResource(R.string.default_label)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Name and colour for a new on-device calendar. */
@Composable
private fun CreateCalendarDialog(
    recentColors: List<Int>,
    onCreate: (String, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var showColor by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(com.sumon.calendar.ui.common.PresetColors[4].toArgbInt()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_local_calendar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.calendar_name)) },
                    singleLine = true,
                    isError = name.isBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showColor = true }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(color)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.color))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onCreate(name.trim(), color) },
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )

    if (showColor) {
        ColorPickerDialog(
            title = stringResource(R.string.color),
            current = color,
            recent = recentColors,
            onPick = {
                color = it
                showColor = false
            },
            onDismiss = { showColor = false },
        )
    }
}

private fun Color.toArgbInt(): Int = toArgb()
