package com.sumon.calendar.data.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import com.sumon.calendar.data.LocalCalendarRepository
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Arms one exact alarm per upcoming reminder trigger. Alarms fire
 * [ReminderReceiver], which posts the notification and calls back here so the
 * window of armed triggers always reaches [ReminderPlanner.WINDOW] ahead.
 */
object ReminderAlarmScheduler {

    private const val HORIZON_MILLIS = 7 * 24 * 3600_000L

    private fun requestCodeFor(eventId: Long, beginMillis: Long, minutesBefore: Int): Int {
        var h = eventId.hashCode()
        h = 31 * h + java.lang.Long.hashCode(beginMillis)
        h = 31 * h + minutesBefore
        return h and 0x7FFFFFFF
    }

    private fun fireIntent(context: Context, eventId: Long, beginMillis: Long, minutesBefore: Int): Intent =
        Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderReceiver.EXTRA_EVENT_ID, eventId)
            putExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, beginMillis)
            putExtra(ReminderReceiver.EXTRA_MINUTES_BEFORE, minutesBefore)
        }

    fun scheduleTrigger(context: Context, trigger: ReminderTrigger) {
        setAlarm(context, trigger.atMillis, fireIntent(context, trigger.eventId, trigger.beginMillis, trigger.minutesBefore))
    }

    /** Re-fires a reminder [snoozeMinutes] from now. */
    fun scheduleSnooze(context: Context, eventId: Long, beginMillis: Long, snoozeMinutes: Int) {
        val at = System.currentTimeMillis() + snoozeMinutes * 60_000L
        val intent = fireIntent(context, eventId, beginMillis, SNOOZE_TAG).apply {
            putExtra(ReminderReceiver.EXTRA_IS_SNOOZE, true)
        }
        setAlarm(context, at, intent, requestCodeFor(eventId, beginMillis, SNOOZE_TAG))
    }

    /** Negative tag reserved for snoozed re-fires. */
    const val SNOOZE_TAG = -9000

    private fun setAlarm(
        context: Context,
        triggerAtMillis: Long,
        intent: Intent,
        requestCode: Int = requestCodeFor(
            intent.getLongExtra(ReminderReceiver.EXTRA_EVENT_ID, 0L),
            intent.getLongExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, 0L),
            intent.getIntExtra(ReminderReceiver.EXTRA_MINUTES_BEFORE, 0),
        ),
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                // Without the exact-alarm permission the system batches alarms
                // in doze; still far better than missing the reminder.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } catch (_: Exception) {}
        }
    }

    suspend fun rescheduleUpcomingReminders(context: Context) = withContext(Dispatchers.IO) {
        val repo = LocalCalendarRepository(context)
        if (repo.hasPermissions()) {
            val settings = repo.settings
            val now = System.currentTimeMillis()
            val upcoming = queryUpcoming(context, repo, now, now + HORIZON_MILLIS)
            val triggers = ReminderPlanner.plan(
                events = upcoming,
                now = now,
                zone = ZoneId.systemDefault(),
                disabledCalendarIds = settings.getDisabledCalendarIds(),
                notifications = settings.perCalendarNotifications,
                setTimeRules = settings.setTimeReminders,
                calendarDefaults = settings.perCalendarDefaults,
            )
            triggers.take(ReminderPlanner.WINDOW).forEach { scheduleTrigger(context, it) }
        }
        DailySummaryScheduler.reschedule(context)
    }

    /** Instances starting inside the window, each with its reminder minutes. */
    private suspend fun queryUpcoming(
        context: Context,
        repo: LocalCalendarRepository,
        fromMillis: Long,
        toMillis: Long,
    ): List<UpcomingEvent> {
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, fromMillis)
        ContentUris.appendId(builder, toMillis)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.ORIGINAL_ID,
        )
        val reminderCache = mutableMapOf<Long, List<Int>>()
        val result = mutableListOf<UpcomingEvent>()

        try {
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
                val beginCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                val calCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
                val selfCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.SELF_ATTENDEE_STATUS)
                val origCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ORIGINAL_ID)

                while (cursor.moveToNext()) {
                    val eventId = cursor.getLong(idCol)
                    // A modified occurrence keeps the master's reminders.
                    val originalId = if (!cursor.isNull(origCol)) cursor.getLong(origCol) else eventId
                    val masterMinutes = reminderCache.getOrPut(originalId) {
                        repo.getReminderMinutesList(originalId)
                    }
                    val ownMinutes = if (originalId == eventId) emptyList() else {
                        reminderCache.getOrPut(eventId) { repo.getReminderMinutesList(eventId) }
                    }
                    result.add(
                        UpcomingEvent(
                            eventId = eventId,
                            calendarId = cursor.getLong(calCol),
                            beginMillis = cursor.getLong(beginCol),
                            endMillis = cursor.getLong(endCol),
                            isAllDay = cursor.getInt(allDayCol) == 1,
                            isDeclined = cursor.getInt(selfCol) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
                            reminderMinutes = (masterMinutes + ownMinutes).distinct(),
                        ),
                    )
                }
            }
        } catch (_: Exception) {}
        return result
    }
}

/** Arms the once-a-day "today's events" summary. */
object DailySummaryScheduler {
    private const val REQUEST_CODE = 0x51CE

    fun reschedule(context: Context) {
        val settings = LocalCalendarRepository(context).settings
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, DailySummaryReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!settings.dailySummaryEnabled) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val zone = ZoneId.systemDefault()
        var next = java.time.LocalDate.now(zone).atTime(settings.dailySummaryTime).atZone(zone).toInstant().toEpochMilli()
        if (next <= System.currentTimeMillis()) {
            next = java.time.LocalDate.now(zone).plusDays(1).atTime(settings.dailySummaryTime)
                .atZone(zone).toInstant().toEpochMilli()
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pendingIntent)
            }
        } catch (_: SecurityException) {}
    }
}
