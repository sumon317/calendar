package com.sumon.calendar

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.reminders.AlarmRingtone
import com.sumon.calendar.data.reminders.ReminderActionReceiver
import com.sumon.calendar.data.reminders.ReminderNotifier
import com.sumon.calendar.data.reminders.ReminderPlanner
import com.sumon.calendar.data.reminders.ReminderReceiver
import com.sumon.calendar.ui.alarm.AlarmScreen
import com.sumon.calendar.data.settings.TimeFormatSetting
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.theme.CalendarTheme
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/**
 * Full-screen alarm-style reminder. Launched by the reminder notification's
 * full-screen intent while the device is locked; rings until dismissed.
 */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val eventId = intent.getLongExtra(MainActivity.EXTRA_EVENT_ID, -1L)
        val beginMillis = intent.getLongExtra(MainActivity.EXTRA_BEGIN_MILLIS, 0L)
        val endMillis = intent.getLongExtra(MainActivity.EXTRA_END_MILLIS, beginMillis + 3600_000L)
        ReminderNotifier.cancelNotification(this, ReminderPlanner.notificationId(eventId, beginMillis))

        val repo = LocalCalendarRepository(this)
        val settings = repo.settings
        if (savedInstanceState == null) {
            AlarmRingtone.ring(this, settings.alarmSoundUri)
        }

        // A ringing alarm must be dismissed explicitly, not by a stray back press.
        onBackPressedDispatcher.addCallback(this) {}

        val is24Hour = when (settings.timeFormat) {
            TimeFormatSetting.Hours12 -> false
            TimeFormatSetting.Hours24 -> true
            TimeFormatSetting.System -> android.text.format.DateFormat.is24HourFormat(this)
        }
        val initialTimeText = if (beginMillis > 0L) {
            val zoned = Instant.ofEpochMilli(beginMillis).atZone(ZoneId.systemDefault())
            "${zoned.toLocalDate().format(Formatters.date(FormatStyle.MEDIUM))} · ${zoned.toLocalTime().format(Formatters.time(is24Hour))}"
        } else {
            ""
        }
        var alarmTitle by mutableStateOf(getString(R.string.alarm_event))
        var alarmTimeText by mutableStateOf(initialTimeText)
        var alarmLocation by mutableStateOf<String?>(null)

        setContent {
            CalendarTheme(palette = settings.colorPalette, themeMode = settings.themeMode, font = settings.font) {
                AlarmScreen(
                    title = alarmTitle,
                    timeText = alarmTimeText,
                    location = alarmLocation,
                    snoozeMinutes = settings.defaultSnoozeMinutes,
                    onSnooze = {
                        AlarmRingtone.stop(this@AlarmActivity)
                        sendBroadcast(
                            Intent(this@AlarmActivity, ReminderActionReceiver::class.java).apply {
                                action = ReminderActionReceiver.ACTION_SNOOZE
                                putExtra(ReminderActionReceiver.EXTRA_NOTIFICATION_ID, -1)
                                putExtra(ReminderReceiver.EXTRA_EVENT_ID, eventId)
                                putExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, beginMillis)
                            },
                        )
                        finish()
                    },
                    onDismiss = {
                        AlarmRingtone.stop(this@AlarmActivity)
                        finish()
                    },
                )
            }
        }

        lifecycleScope.launch {
            val detail = if (eventId > 0L && repo.hasPermissions()) repo.queryEventDetail(eventId, beginMillis, endMillis) else null
            detail?.instance?.title?.ifBlank { null }?.let { alarmTitle = it }
            alarmLocation = detail?.instance?.location?.takeIf { it.isNotBlank() }
            if (detail?.instance?.isAllDay == true && beginMillis > 0L) {
                alarmTimeText = Instant.ofEpochMilli(beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
            }
        }
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            AlarmRingtone.stop(this)
        }
        super.onDestroy()
    }
}
