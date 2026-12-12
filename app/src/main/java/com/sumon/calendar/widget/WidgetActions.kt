package com.sumon.calendar.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import com.sumon.calendar.R
import android.os.Build
import android.os.SystemClock
import com.sumon.calendar.MainActivity
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Intents that take the user from a widget into the app. */
object WidgetIntents {

    private const val SCHEME = "calendar"

    /** Opens one event. The data URI keeps the PendingIntents of a list apart. */
    fun openEvent(context: Context, row: EventRow): Intent = openEvent(context, row.eventId, row.beginMillis, row.endMillis)

    fun openEvent(context: Context, eventId: Long, beginMillis: Long, endMillis: Long): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("$SCHEME://event/$eventId/$beginMillis")
            putExtra(MainActivity.EXTRA_EVENT_ID, eventId)
            putExtra(MainActivity.EXTRA_BEGIN_MILLIS, beginMillis)
            putExtra(MainActivity.EXTRA_END_MILLIS, endMillis)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    /** Opens the app on a date. */
    fun openDate(context: Context, date: LocalDate): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("$SCHEME://date/${date.toEpochDay()}")
            putExtra(MainActivity.EXTRA_SHOW_DATE_MILLIS, date.toEpochDay() * 86_400_000L)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    /** Opens the app on today. */
    fun openToday(context: Context): Intent = openDate(context, LocalDate.now())

    /** Starts a new event. */
    fun newEvent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_NEW_EVENT
            data = Uri.parse("$SCHEME://new")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
}

/** Pages a month widget by one month in either direction. */
class MonthPageAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[DELTA] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            val current = prefs[WidgetConfig.Keys.MONTH_OFFSET] ?: 0
            // Keep the paging within what a calendar can reasonably show.
            prefs[WidgetConfig.Keys.MONTH_OFFSET] = (current + delta).coerceIn(-600, 600)
        }
        CalendarWidgetRegistry.widgetForGlanceId(context, glanceId).update(context, glanceId)
    }

    companion object {
        val DELTA = ActionParameters.Key<Int>("month_delta")
    }
}

/** Selects the day shown under the grid of the month-and-day widget. */
class SelectDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val epochDay = parameters[EPOCH_DAY] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[WidgetConfig.Keys.SELECTED_DAY] = epochDay
        }
        CalendarWidgetRegistry.widgetForGlanceId(context, glanceId).update(context, glanceId)
    }

    companion object {
        val EPOCH_DAY = ActionParameters.Key<Long>("epoch_day")
    }
}

/** Steps the countdown widget through the next few upcoming events. */
class CountdownNextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            val current = prefs[WidgetConfig.Keys.COUNTDOWN_SKIP] ?: 0
            prefs[WidgetConfig.Keys.COUNTDOWN_SKIP] = if (parameters[RESET] == true) 0 else current + 1
        }
        CalendarWidgetRegistry.widgetForGlanceId(context, glanceId).update(context, glanceId)
    }

    companion object {
        val RESET = ActionParameters.Key<Boolean>("reset")
    }
}

/**
 * Every widget type with its receiver, launcher size and translatable name.
 * The manifest declares one receiver per entry.
 */
object CalendarWidgetRegistry {

    class Entry(
        val kind: WidgetKind,
        val titleRes: Int,
        val descriptionRes: Int,
        val receiverClass: Class<out GlanceAppWidgetReceiver>,
        /** Launcher cells. */
        val columns: Int,
        val rows: Int,
        val factory: () -> GlanceAppWidget,
    )

    val entries: List<Entry> = listOf(
        Entry(WidgetKind.Agenda, R.string.widget_agenda, R.string.widget_agenda_desc, AgendaWidgetReceiver::class.java, 4, 3) { AgendaWidget() },
        Entry(WidgetKind.Month, R.string.widget_month, R.string.widget_month_desc, MonthWidgetReceiver::class.java, 4, 4) { MonthWidget() },
        Entry(WidgetKind.MonthDay, R.string.widget_month_day, R.string.widget_month_day_desc, MonthDayWidgetReceiver::class.java, 4, 4) { MonthDayWidget() },
        Entry(WidgetKind.Today, R.string.widget_today, R.string.widget_today_desc, TodayWidgetReceiver::class.java, 4, 2) { TodayWidget() },
        Entry(WidgetKind.Upcoming, R.string.widget_upcoming, R.string.widget_upcoming_desc, UpcomingWidgetReceiver::class.java, 2, 2) { UpcomingWidget() },
        Entry(WidgetKind.WeekStrip, R.string.widget_week_strip, R.string.widget_week_strip_desc, WeekStripWidgetReceiver::class.java, 4, 1) { WeekStripWidget() },
        Entry(WidgetKind.Countdown, R.string.widget_countdown, R.string.widget_countdown_desc, CountdownWidgetReceiver::class.java, 2, 2) { CountdownWidget() },
        Entry(WidgetKind.Date, R.string.widget_date, R.string.widget_date_desc, DateWidgetReceiver::class.java, 1, 1) { DateWidget() },
        Entry(WidgetKind.QuickAdd, R.string.widget_quick_add, R.string.widget_quick_add_desc, QuickAddWidgetReceiver::class.java, 1, 1) { QuickAddWidget() },
    )

    fun entry(kind: WidgetKind): Entry = entries.first { it.kind == kind }

    fun entryForReceiver(className: String?): Entry? = entries.firstOrNull { it.receiverClass.name == className }

    /** The widget instance behind a Glance id, for re-rendering after an action. */
    fun widgetForGlanceId(context: Context, glanceId: GlanceId): GlanceAppWidget {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val provider = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className }.getOrNull()
        return (entryForReceiver(provider) ?: entries.first()).factory()
    }

    /** Ids of the placed widgets of one kind. */
    fun placedWidgetIds(context: Context, entry: Entry): IntArray = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, entry.receiverClass))
    }.getOrDefault(IntArray(0))

    fun kindOfWidgetId(context: Context, appWidgetId: Int): WidgetKind? {
        val provider = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className }.getOrNull()
        return entryForReceiver(provider)?.kind
    }

    /** Whether the launcher lets the app ask to place a widget. */
    fun canRequestPin(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }.getOrDefault(false)

    /** Asks the launcher to show its "add widget" confirmation. */
    fun requestPin(context: Context, entry: Entry): Boolean {
        if (!canRequestPin(context)) return false
        return runCatching {
            AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, entry.receiverClass), null, null)
        }.getOrDefault(false)
    }
}

/** Re-renders every widget; called when events change or time passes. */
object WidgetRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pending = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Coalesces bursts of changes (a sync touching many events) into one redraw. */
    fun requestUpdateAll(context: Context) {
        if (!pending.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        scope.launch {
            delay(750)
            pending.set(false)
            updateAll(appContext)
        }
    }

    suspend fun updateAll(context: Context) {
        CalendarWidgetRegistry.entries.forEach { entry ->
            runCatching { entry.factory().updateAll(context) }
        }
    }

    /** Right after a change, without waiting for the debounce. */
    suspend fun updateNow(context: Context) = updateAll(context.applicationContext)

    /**
     * A cheap inexact alarm so "in 25 min" stays roughly true between the
     * system's own 30-minute widget updates. The system may batch it.
     */
    fun schedulePeriodicRefresh(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, WidgetRefreshReceiver::class.java).setAction(WidgetRefreshReceiver.ACTION_REFRESH)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_PERIODIC,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            manager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + REFRESH_INTERVAL_MILLIS,
                REFRESH_INTERVAL_MILLIS,
                pendingIntent,
            )
        }
    }

    private const val REQUEST_PERIODIC = 7301
    private const val REFRESH_INTERVAL_MILLIS = 15 * 60_000L
}

/** Receives the periodic tick and redraws the widgets. */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REFRESH) return
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                WidgetRefresher.updateAll(context)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.sumon.calendar.action.REFRESH_WIDGETS"
    }
}

/** Redraws the widgets shortly after the calendar store changes, whoever changed it. */
class WidgetCalendarObserver(private val context: Context) : android.database.ContentObserver(null) {
    override fun onChange(selfChange: Boolean) {
        WidgetRefresher.requestUpdateAll(context)
    }

    fun register() {
        runCatching {
            context.contentResolver.registerContentObserver(
                android.provider.CalendarContract.Events.CONTENT_URI,
                true,
                this,
            )
        }
    }
}
