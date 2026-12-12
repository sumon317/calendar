package com.sumon.calendar.data.backup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sumon.calendar.data.LocalCalendarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Writes the automatic .ics backup. Scheduled shortly after event changes and
 * once a day; a plain alarm avoids pulling in a work-manager dependency.
 */
object AutoBackupScheduler {
    private const val REQUEST_CODE = 0xBAC5

    /** Runs the backup in the near future, coalescing bursts of changes. */
    fun scheduleAfterChange(context: Context) {
        val repo = LocalCalendarRepository(context)
        val settings = repo.settings
        if (!settings.autoBackupEnabled || !settings.autoBackupAfterChanges) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val at = System.currentTimeMillis() + 30_000L
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, AutoBackupReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {}
    }

    /** Ensures a daily backup even without changes. */
    fun scheduleDaily(context: Context) {
        val repo = LocalCalendarRepository(context)
        val settings = repo.settings
        if (!settings.autoBackupEnabled) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, AutoBackupReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val dayMillis = 24 * 3600_000L
        val next = (settings.lastAutoBackupMillis + dayMillis).coerceAtLeast(System.currentTimeMillis() + 60_000L)
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        } catch (_: SecurityException) {}
    }
}

class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = LocalCalendarRepository(context)
                if (repo.hasPermissions()) {
                    repo.runAutoBackupToChosenFolder()
                    AutoBackupScheduler.scheduleDaily(context)
                }
            } catch (_: Exception) {
            } finally {
                result.finish()
            }
        }
    }
}
