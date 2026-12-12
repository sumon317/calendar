package com.sumon.calendar.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Posts the daily "today's events" summary and re-arms itself for tomorrow. */
class DailySummaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderNotifier.postDailySummary(context)
            } finally {
                try {
                    DailySummaryScheduler.reschedule(context)
                } catch (_: Exception) {
                }
                result.finish()
            }
        }
    }
}
