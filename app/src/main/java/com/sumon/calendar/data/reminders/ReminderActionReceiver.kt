package com.sumon.calendar.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sumon.calendar.data.LocalCalendarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the Dismiss and Snooze buttons on reminder notifications. */
class ReminderActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_DISMISS = "com.sumon.calendar.ACTION_REMINDER_DISMISS"
        const val ACTION_SNOOZE = "com.sumon.calendar.ACTION_REMINDER_SNOOZE"
        const val EXTRA_NOTIFICATION_ID = "EXTRA_NOTIFICATION_ID"
        const val EXTRA_SNOOZE_MINUTES = "EXTRA_SNOOZE_MINUTES"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        AlarmRingtone.stop(context)

        if (intent.action == ACTION_SNOOZE) {
            val eventId = intent.getLongExtra(ReminderReceiver.EXTRA_EVENT_ID, -1L)
            val beginMillis = intent.getLongExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, 0L)
            val requested = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, -1)
            val settings = LocalCalendarRepository(context).settings
            val minutes = if (requested > 0) requested else settings.defaultSnoozeMinutes
            if (eventId > 0) {
                ReminderAlarmScheduler.scheduleSnooze(context, eventId, beginMillis, minutes)
            }
        }

        if (notificationId != -1) {
            ReminderNotifier.cancelNotification(context, notificationId)
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
            } finally {
                result.finish()
            }
        }
    }
}
