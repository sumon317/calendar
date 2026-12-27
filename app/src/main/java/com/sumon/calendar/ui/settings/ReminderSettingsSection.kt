@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.sumon.calendar.ui.settings

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.TimeFormatSetting
import com.sumon.calendar.ui.month.AdaptiveTimePickerDialog
import com.sumon.calendar.data.reminders.DailySummaryScheduler
import com.sumon.calendar.data.reminders.ReminderAlarmScheduler
import com.sumon.calendar.data.settings.AlertStyle
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.ui.common.ClickRow
import com.sumon.calendar.ui.common.ChoiceRow
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.SettingsCard
import com.sumon.calendar.ui.common.SettingsDivider
import com.sumon.calendar.ui.common.leadTimeLabel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect

private val SNOOZE_CHOICES = listOf(5, 10, 15, 30, 60, 120, 24 * 60)

/**
 * Reminders and notifications: the permissions that decide whether a
 * reminder arrives on time, then snooze, alert style, sound and the daily
 * summary. Per-calendar switches live with each calendar.
 */
@Composable
fun RemindersSection(settings: AppSettings) {
    val revision by settings.revisionFlow.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // System permissions can change behind our back; re-read them on every return.
    var tick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val granted = remember(tick) {
        listOf(
            ReminderPermissions.notificationsGranted(context),
            ReminderPermissions.exactAlarmsAllowed(context),
            ReminderPermissions.batteryOptimizationsIgnored(context),
            ReminderPermissions.fullScreenAllowed(context),
        )
    }
    var showSummaryTime by remember { mutableStateOf(false) }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            settings.alarmSoundUri = uri?.toString()
        }
    }

    SettingsCard(
        title = stringResource(R.string.reminders_settings),
        description = stringResource(R.string.reminders_settings_desc),
    ) {
        PermissionRow(
            title = stringResource(R.string.notification_permission_title),
            description = stringResource(R.string.notification_permission_desc),
            granted = granted[0],
            onClick = { ReminderPermissions.start(context, ReminderPermissions.notificationSettingsIntent(context)) },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PermissionRow(
                title = stringResource(R.string.exact_alarm_permission_title),
                description = stringResource(R.string.exact_alarm_permission_desc),
                granted = granted[1],
                onClick = { ReminderPermissions.start(context, ReminderPermissions.exactAlarmIntent(context)) },
            )
        }
        PermissionRow(
            title = stringResource(R.string.battery_optimization_title),
            description = stringResource(R.string.battery_optimization_desc),
            granted = granted[2],
            grantedLabel = stringResource(R.string.battery_optimization_granted),
            onClick = { ReminderPermissions.start(context, ReminderPermissions.batteryIntent(context)) },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            PermissionRow(
                title = stringResource(R.string.full_screen_permission_title),
                description = stringResource(R.string.full_screen_permission_desc),
                granted = granted[3],
                onClick = { ReminderPermissions.start(context, ReminderPermissions.fullScreenIntent(context)) },
            )
        }

        SettingsDivider()

        ChoiceRow(
            title = stringResource(R.string.snooze_duration),
            options = SNOOZE_CHOICES,
            selected = settings.defaultSnoozeMinutes.takeIf { it in SNOOZE_CHOICES } ?: 10,
            label = { leadTimeLabel(it) },
            onSelect = { settings.defaultSnoozeMinutes = it },
        )
        ChoiceRow(
            title = stringResource(R.string.alert_style),
            options = AlertStyle.entries,
            selected = settings.alertStyle,
            label = {
                stringResource(if (it == AlertStyle.FullScreen) R.string.alert_full_screen else R.string.alert_notification)
            },
            onSelect = {
                settings.alertStyle = it
                scope.launch { ReminderAlarmScheduler.rescheduleUpcomingReminders(context) }
            },
        )
        val soundUri = settings.alarmSoundUri
        val soundTitle = remember(soundUri) {
            when (soundUri) {
                null -> null
                "" -> ""
                else -> runCatching {
                    RingtoneManager.getRingtone(context, Uri.parse(soundUri))?.getTitle(context)
                }.getOrNull()
            }
        }
        ClickRow(
            title = stringResource(R.string.alarm_sound),
            description = when {
                soundUri == null -> stringResource(R.string.sound_default)
                soundUri.isEmpty() -> stringResource(R.string.sound_silent)
                else -> soundTitle ?: soundUri
            },
            onClick = {
                val current = soundUri?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
                    ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ringtoneLauncher.launch(
                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.alarm_sound))
                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM))
                    },
                )
            },
            trailing = {
                if (soundUri != null) {
                    TextButton(onClick = { settings.alarmSoundUri = null }) {
                        Text(stringResource(R.string.default_label))
                    }
                }
            },
        )

        SettingsDivider()

        com.sumon.calendar.ui.common.SwitchRow(
            title = stringResource(R.string.daily_summary),
            description = stringResource(R.string.daily_summary_desc),
            checked = settings.dailySummaryEnabled,
            onCheckedChange = {
                settings.dailySummaryEnabled = it
                DailySummaryScheduler.reschedule(context)
            },
        )
        val is24Hour = when (settings.timeFormat) {
            TimeFormatSetting.Hours12 -> false
            TimeFormatSetting.Hours24 -> true
            TimeFormatSetting.System -> android.text.format.DateFormat.is24HourFormat(context)
        }
        if (settings.dailySummaryEnabled) {
            ClickRow(
                title = stringResource(R.string.daily_summary_time),
                description = stringResource(
                    R.string.daily_summary_at,
                    Formatters.minuteOfDayLabel(settings.dailySummaryTime.hour * 60 + settings.dailySummaryTime.minute, is24Hour),
                ),
                onClick = { showSummaryTime = true },
            )
        }
    }

    if (showSummaryTime) {
        val is24Hour = when (settings.timeFormat) {
            TimeFormatSetting.Hours12 -> false
            TimeFormatSetting.Hours24 -> true
            TimeFormatSetting.System -> android.text.format.DateFormat.is24HourFormat(context)
        }
        val timeState = rememberTimePickerState(
            initialHour = settings.dailySummaryTime.hour,
            initialMinute = settings.dailySummaryTime.minute,
            is24Hour = is24Hour,
        )
        AdaptiveTimePickerDialog(
            state = timeState,
            title = stringResource(R.string.daily_summary_time),
            onConfirm = {
                showSummaryTime = false
                settings.dailySummaryTime = java.time.LocalTime.of(timeState.hour, timeState.minute)
                DailySummaryScheduler.reschedule(context)
            },
            onDismiss = { showSummaryTime = false },
        )
    }
}

/** One permission: what it is for, whether it is granted, and a tap to change it. */
@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    grantedLabel: String = stringResource(R.string.granted),
    onClick: () -> Unit,
) {
    ClickRow(
        title = title,
        description = description,
        onClick = onClick,
        trailing = {
            Text(
                text = if (granted) grantedLabel else stringResource(R.string.grant),
                style = MaterialTheme.typography.labelLarge,
                color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        },
    )
}
