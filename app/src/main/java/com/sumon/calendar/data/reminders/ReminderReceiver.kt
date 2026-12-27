package com.sumon.calendar.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sumon.calendar.MainActivity
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.settings.AlertStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Receives one armed alarm and shows the reminder. */
class ReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_FIRE_REMINDER = "com.sumon.calendar.ACTION_FIRE_REMINDER"
        const val EXTRA_EVENT_ID = "EXTRA_EVENT_ID"
        const val EXTRA_BEGIN_MILLIS = "EXTRA_BEGIN_MILLIS"
        const val EXTRA_END_MILLIS = "EXTRA_END_MILLIS"
        const val EXTRA_MINUTES_BEFORE = "EXTRA_REMINDER_MINUTES"
        const val EXTRA_IS_SNOOZE = "EXTRA_IS_SNOOZE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE_REMINDER) return
        val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        val beginMillis = intent.getLongExtra(EXTRA_BEGIN_MILLIS, 0L)
        val minutesBefore = intent.getIntExtra(EXTRA_MINUTES_BEFORE, 0)
        val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
        if (eventId <= 0) return

        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = LocalCalendarRepository(context)
                if (repo.hasPermissions()) {
                    // The event may have moved or been deleted since the alarm was armed.
                    val instance = repo.findInstance(eventId, beginMillis) ?: return@launch
                    if (instance.declined) return@launch
                    val settings = repo.settings
                    val notification = settings.notificationSettingsFor(instance.calendarId)
                    if (!notification.enabled) return@launch

                    ReminderNotifier.postReminder(
                        context = context,
                        trigger = ReminderTrigger(
                            atMillis = System.currentTimeMillis(),
                            eventId = eventId,
                            beginMillis = instance.beginMillis,
                            endMillis = instance.endMillis,
                            isAllDay = instance.allDay,
                            minutesBefore = minutesBefore,
                        ),
                        isSnooze = isSnooze,
                    )
                    val alarmStyle = notification.fullScreen || settings.alertStyle == AlertStyle.FullScreen
                    if (alarmStyle) {
                        // Alarm-style ringing: the full-screen activity rings while it is
                        // shown; a short ring covers devices without full-screen access.
                        AlarmRingtone.ringOnce(context, settings.alarmSoundUri)
                        if (AppForegroundTracker.isForeground && !isSnooze) {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    putExtra(MainActivity.EXTRA_EVENT_ID, eventId)
                                    putExtra(MainActivity.EXTRA_BEGIN_MILLIS, beginMillis)
                                    putExtra(MainActivity.EXTRA_SHOW_ALARM, true)
                                },
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
                } catch (_: Exception) {
                }
                result.finish()
            }
        }
    }
}
