package com.sumon.calendar

import android.app.Application
import android.content.Context
import com.sumon.calendar.data.CrashLog
import com.sumon.calendar.data.backup.AutoBackupScheduler
import com.sumon.calendar.data.reminders.AppForegroundTracker
import com.sumon.calendar.data.reminders.DailySummaryScheduler
import com.sumon.calendar.data.reminders.ReminderAlarmScheduler
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.widget.WidgetCalendarObserver
import com.sumon.calendar.widget.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CalendarApp : Application() {
    val appScope = CoroutineScope(Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        AppForegroundTracker.install(this)
        CrashLog.install(this)
        // Alarms do not survive reboots or process death on their own; re-arm on every start.
        appScope.launch(Dispatchers.IO) {
            runCatching { ReminderAlarmScheduler.rescheduleUpcomingReminders(this@CalendarApp) }
        }
        // The launcher name and icon follow the settings, also right after an update.
        runCatching { LauncherAppearance.apply(this) }
        runCatching { AppLanguage.apply(this, AppSettings(this).appLanguage) }
        // Widgets follow the calendar store and the clock.
        WidgetCalendarObserver(this).register()
        WidgetRefresher.schedulePeriodicRefresh(this)
        runCatching { AutoBackupScheduler.scheduleDaily(this) }
        runCatching { DailySummaryScheduler.reschedule(this) }
    }

    companion object {
        fun from(context: Context): CalendarApp =
            context.applicationContext as CalendarApp
    }
}
