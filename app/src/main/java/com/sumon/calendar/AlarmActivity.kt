package com.sumon.calendar

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.reminders.AlarmRingtone
import com.sumon.calendar.data.reminders.ReminderActionReceiver
import com.sumon.calendar.data.reminders.ReminderNotifier
import com.sumon.calendar.data.reminders.ReminderPlanner
import com.sumon.calendar.data.reminders.ReminderReceiver
import com.sumon.calendar.ui.alarm.AlarmScreen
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
        AlarmRingtone.ring(this, settings.alarmSoundUri)

        // A ringing alarm must be dismissed explicitly, not by a stray back press.
        onBackPressedDispatcher.addCallback(this) {}

        lifecycleScope.launch {
            val detail = if (repo.hasPermissions()) repo.queryEventDetail(eventId, beginMillis, endMillis) else null
            val timeText = if (detail?.instance?.isAllDay == true) {
                Instant.ofEpochMilli(beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
            } else {
                Instant.ofEpochMilli(beginMillis).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
            }

            setContent {
                CalendarTheme(palette = settings.colorPalette, themeMode = settings.themeMode) {
                    AlarmScreen(
                        title = detail?.instance?.title?.ifBlank { null } ?: getString(R.string.alarm_event),
                        timeText = timeText,
                        location = detail?.instance?.location?.takeIf { it.isNotBlank() },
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
        }
    }

    override fun onDestroy() {
        AlarmRingtone.stop(this)
        super.onDestroy()
    }
}
