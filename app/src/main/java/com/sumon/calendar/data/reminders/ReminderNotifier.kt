package com.sumon.calendar.data.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sumon.calendar.AlarmActivity
import com.sumon.calendar.MainActivity
import com.sumon.calendar.R
import com.sumon.calendar.data.LocalCalendarRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ReminderNotifier {

    const val CHANNEL_DAILY_SUMMARY = "calendar_daily_summary"
    const val DAILY_SUMMARY_NOTIFICATION_ID = 0x602

    private fun channelIdFor(calendarId: Long): String = "calendar_reminders_cal_$calendarId"

    /** Creates (or re-creates when its sound changed) the channel of a calendar. */
    fun ensureChannel(context: Context, calendarId: Long, calendarName: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = channelIdFor(calendarId)
        val notification = LocalCalendarRepository(context).settings.notificationSettingsFor(calendarId)
        val desiredSound: Uri? = when (val custom = notification.soundUri) {
            null -> Settings.System.DEFAULT_NOTIFICATION_URI
            "" -> null
            else -> Uri.parse(custom)
        }
        val existing = manager.getNotificationChannel(channelId)
        if (existing != null && existing.sound == desiredSound) return
        if (existing != null) manager.deleteNotificationChannel(channelId)

        val channel = NotificationChannel(
            channelId,
            calendarName ?: context.getString(R.string.reminder_channel_fallback),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.reminder_channel_desc)
            enableVibration(true)
            if (desiredSound != null) {
                setSound(
                    desiredSound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            } else {
                setSound(null, null)
            }
        }
        manager.createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Full-screen intents need the user's blessing on Android 14+. */
    private fun canUseFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.USE_FULL_SCREEN_INTENT) ==
            PackageManager.PERMISSION_GRANTED

    /** "Today", "Tomorrow", or a medium date, for the day the event happens. */
    fun dayLabel(context: Context, beginMillis: Long, isAllDay: Boolean): String {
        val zone = ZoneId.systemDefault()
        val day = if (isAllDay) {
            Instant.ofEpochMilli(beginMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        } else {
            Instant.ofEpochMilli(beginMillis).atZone(zone).toLocalDate()
        }
        val today = LocalDate.now(zone)
        return when (day) {
            today -> context.getString(R.string.today)
            today.plusDays(1) -> context.getString(R.string.tomorrow)
            else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        }
    }

    fun timeRangeText(context: Context, beginMillis: Long, endMillis: Long): String {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(beginMillis).atZone(zone)
        val end = Instant.ofEpochMilli(endMillis).atZone(zone)
        val startText = start.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        val endText = end.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        return if (start.toLocalDate() == end.toLocalDate()) {
            context.getString(R.string.notification_time_range, startText, endText)
        } else {
            context.getString(R.string.notification_time_range_other_day, startText, end.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), endText)
        }
    }

    /** How far away the event is, for the "in 25 min" line. */
    fun relativeText(context: Context, nowMillis: Long, beginMillis: Long): String {
        val minutes = ((beginMillis - nowMillis) / 60_000L)
        return when {
            minutes <= 1 -> context.getString(R.string.notification_starting_now)
            minutes < 60 -> context.getString(R.string.notification_in_minutes, minutes)
            minutes < 24 * 60 -> {
                val h = minutes / 60
                context.resources.getQuantityString(R.plurals.notification_in_hours, h.toInt(), h.toInt())
            }
            else -> {
                val d = minutes / (24 * 60)
                context.resources.getQuantityString(R.plurals.notification_in_days, d.toInt(), d.toInt())
            }
        }
    }

    /** Extracts the first http(s) URL from a text, if any. */
    fun firstLink(text: String?): String? =
        text?.let { Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").find(it)?.value }

    suspend fun postReminder(context: Context, trigger: ReminderTrigger, isSnooze: Boolean) =
        withContext(Dispatchers.IO) {
            if (!canPostNotifications(context)) return@withContext
            val repo = LocalCalendarRepository(context)
            val detail = repo.queryEventDetail(trigger.eventId, trigger.beginMillis, trigger.endMillis)
            val calendarId = detail?.instance?.calendarId ?: trigger.eventId
            val settings = repo.settings
            val notificationSettings = settings.notificationSettingsFor(calendarId)
            if (!notificationSettings.enabled) return@withContext

            ensureChannel(context, calendarId, detail?.calendarName)
            val notificationId = ReminderPlanner.notificationId(trigger.eventId, trigger.beginMillis)

            val title = detail?.instance?.title?.ifBlank { null } ?: context.getString(R.string.notification_default_title)
            val location = detail?.instance?.location?.takeIf { it.isNotBlank() }
            val description = detail?.description?.takeIf { it.isNotBlank() }
            val timeText = if (trigger.isAllDay) {
                context.getString(R.string.notification_all_day_at, dayLabel(context, trigger.beginMillis, true))
            } else {
                context.getString(R.string.summary_line, dayLabel(context, trigger.beginMillis, false), timeRangeText(context, trigger.beginMillis, trigger.endMillis))
            }
            val lead = if (isSnooze || trigger.minutesBefore <= 0) {
                relativeText(context, System.currentTimeMillis(), trigger.beginMillis)
            } else {
                leadTimeText(context, trigger.minutesBefore)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_EVENT_ID, trigger.eventId)
                putExtra(MainActivity.EXTRA_BEGIN_MILLIS, trigger.beginMillis)
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            fun actionIntent(action: String, offset: Int, configure: Intent.() -> Unit = {}): PendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    notificationId + offset,
                    Intent(context, ReminderActionReceiver::class.java).apply {
                        this.action = action
                        putExtra(ReminderActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                        putExtra(ReminderReceiver.EXTRA_EVENT_ID, trigger.eventId)
                        putExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, trigger.beginMillis)
                        putExtra(ReminderReceiver.EXTRA_END_MILLIS, trigger.endMillis)
                        configure()
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

            fun viewIntent(uri: Uri, offset: Int): PendingIntent =
                PendingIntent.getActivity(
                    context,
                    notificationId + offset,
                    Intent(Intent.ACTION_VIEW, uri),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

            val builder = NotificationCompat.Builder(context, channelIdFor(calendarId))
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText("$lead · $timeText")
                .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(lead, timeText, location, description).joinToString("\n")))
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(openPendingIntent)
                .addAction(0, context.getString(R.string.dismiss), actionIntent(ReminderActionReceiver.ACTION_DISMISS, 2000))
                .addAction(
                    0,
                    context.getString(R.string.notification_snooze_minutes, settings.defaultSnoozeMinutes),
                    actionIntent(ReminderActionReceiver.ACTION_SNOOZE, 1000),
                )

            location?.let { builder.addAction(0, context.getString(R.string.open_in_maps), viewIntent(Uri.parse("geo:0,0?q=" + Uri.encode(it)), 3000)) }
            firstLink(description)?.let { builder.addAction(0, context.getString(R.string.open_link), viewIntent(Uri.parse(it), 4000)) }
            detail?.calendarName?.let { builder.setSubText(it) }

            val fullScreen = notificationSettings.fullScreen ||
                settings.alertStyle == com.sumon.calendar.data.settings.AlertStyle.FullScreen
            if (fullScreen && canUseFullScreen(context)) {
                val alarmIntent = Intent(context, AlarmActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra(MainActivity.EXTRA_EVENT_ID, trigger.eventId)
                    putExtra(MainActivity.EXTRA_BEGIN_MILLIS, trigger.beginMillis)
                    putExtra(MainActivity.EXTRA_END_MILLIS, trigger.endMillis)
                }
                val alarmPendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.setFullScreenIntent(alarmPendingIntent, true)
                builder.setCategory(NotificationCompat.CATEGORY_ALARM)
            }

            try {
                NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            } catch (_: SecurityException) {}
        }

    private fun leadTimeText(context: Context, minutes: Int): String = when {
        minutes == 0 -> context.getString(R.string.notification_now)
        minutes < 60 -> context.getString(R.string.notification_in_minutes, minutes)
        minutes == 60 -> context.resources.getQuantityString(R.plurals.notification_in_hours, 1, 1)
        minutes < 24 * 60 && minutes % 60 == 0 -> context.resources.getQuantityString(R.plurals.notification_in_hours, minutes / 60, minutes / 60)
        minutes == 24 * 60 -> context.resources.getQuantityString(R.plurals.notification_in_days, 1, 1)
        minutes % (24 * 60) == 0 -> context.resources.getQuantityString(R.plurals.notification_in_days, minutes / (24 * 60), minutes / (24 * 60))
        else -> context.getString(R.string.notification_in_minutes, minutes)
    }

    suspend fun postDailySummary(context: Context) = withContext(Dispatchers.IO) {
        if (!canPostNotifications(context)) return@withContext
        val repo = LocalCalendarRepository(context)
        if (!repo.hasPermissions()) return@withContext
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val instances = repo.getEventInstancesInRange(
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            null,
            repo.getCalendars().filter { it.isEnabled }.map { it.id }.toSet(),
        ).filterNot { it.isCrossedOut }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_DAILY_SUMMARY) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_DAILY_SUMMARY, context.getString(R.string.daily_summary), NotificationManager.IMPORTANCE_LOW).apply {
                        description = context.getString(R.string.daily_summary_channel_desc)
                    },
                )
            }
        }

        val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val lines = instances.sortedBy { it.startEpochMillis }.take(6).map { inst ->
            if (inst.isAllDay) {
                context.getString(R.string.summary_line, context.getString(R.string.all_day), inst.title)
            } else {
                context.getString(R.string.summary_line, Instant.ofEpochMilli(inst.startEpochMillis).atZone(zone).format(timeFormat), inst.title)
            }
        }
        val more = instances.size - lines.size
        val style = NotificationCompat.InboxStyle().setSummaryText(
            when (instances.size) {
                0 -> context.getString(R.string.summary_nothing_scheduled)
                else -> context.resources.getQuantityString(R.plurals.events_count, instances.size, instances.size)
            },
        )
        lines.forEach { style.addLine(it) }
        if (more > 0) style.addLine(context.getString(R.string.summary_more, more))

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.summary_title, today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))))
            .setContentText(if (lines.isEmpty()) context.getString(R.string.summary_no_events) else lines.joinToString(", "))
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0x601,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(DAILY_SUMMARY_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {}
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }
}
