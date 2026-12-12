package com.sumon.calendar.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sumon.calendar.data.backup.AutoBackupScheduler
import com.sumon.calendar.widget.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Re-arms everything the system forgets across a restart or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> CoroutineScope(Dispatchers.IO).launch {
                ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
                runCatching { DailySummaryScheduler.reschedule(context) }
                runCatching { AutoBackupScheduler.scheduleDaily(context) }
                WidgetRefresher.schedulePeriodicRefresh(context)
                WidgetRefresher.updateNow(context)
            }
            // Reminders are armed against absolute instants, but "today" and the
            // daily summary time are wall-clock values and have to be recomputed.
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> CoroutineScope(Dispatchers.IO).launch {
                runCatching { DailySummaryScheduler.reschedule(context) }
                WidgetRefresher.updateNow(context)
            }
        }
    }
}
