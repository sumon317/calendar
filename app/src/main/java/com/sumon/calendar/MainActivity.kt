package com.sumon.calendar

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.reminders.AlarmRingtone
import com.sumon.calendar.data.reminders.ReminderActionReceiver
import com.sumon.calendar.data.reminders.ReminderNotifier
import com.sumon.calendar.data.reminders.ReminderPlanner
import com.sumon.calendar.data.reminders.ReminderReceiver
import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.ui.alarm.AlarmScreen
import com.sumon.calendar.ui.backup.ImportReviewScreen
import com.sumon.calendar.ui.backup.readIcsItems
import com.sumon.calendar.ui.month.CalendarScreen
import com.sumon.calendar.ui.month.AppScreen
import com.sumon.calendar.ui.month.CalendarViewModel
import com.sumon.calendar.ui.settings.CrashLogScreen
import com.sumon.calendar.ui.settings.LicensesScreen
import com.sumon.calendar.ui.settings.SettingsScreen
import com.sumon.calendar.ui.settings.SetupScreen
import com.sumon.calendar.ui.theme.CalendarTheme
import com.sumon.calendar.ui.widgets.WidgetsScreen
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val appViewModelFactory = viewModelFactory {
        initializer {
            val app = requireNotNull(this[APPLICATION_KEY]) { "Application must be provided by CreationExtras" }
            CalendarViewModel(
                repository = LocalCalendarRepository(app.applicationContext),
                appContext = app.applicationContext,
            )
        }
    }

    private val calendarViewModel: CalendarViewModel by viewModels { appViewModelFactory }

    /** The action parsed from the latest intent, waiting for the UI to act on it. */
    private val incoming = mutableStateOf<IncomingAction?>(null)

    /** Set while an editor opened by `ACTION_INSERT` is up, so its caller gets a result. */
    private var insertResultPending = false
    private var savedWhenInsertOpened = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            val themeMode by calendarViewModel.themeMode.collectAsStateWithLifecycle()
            val colorPalette by calendarViewModel.colorPalette.collectAsStateWithLifecycle()
            val font by calendarViewModel.font.collectAsStateWithLifecycle()

            CalendarTheme(
                palette = colorPalette,
                themeMode = themeMode,
                font = font,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val action = IncomingIntents.parse(intent, this) ?: return
        // A ringing alarm must win over whatever was pending before it.
        if (action is IncomingAction.ShowAlarm || incoming.value !is IncomingAction.ShowAlarm) {
            incoming.value = action
        }
    }

    @Composable
    private fun AppRoot() {
        val viewModel = calendarViewModel
        var screenName by rememberSaveable { mutableStateOf<String?>(null) }
        val screen = screenName?.let { saved -> AppScreen.entries.firstOrNull { it.name == saved } }
            ?: if (viewModel.settings.setupCompleted) AppScreen.Calendar else AppScreen.Setup
        val navigate: (AppScreen) -> Unit = { screenName = it.name }

        var alarm by remember { mutableStateOf<IncomingAction.ShowAlarm?>(null) }

        val action = incoming.value
        LaunchedEffect(action) {
            val current = action ?: return@LaunchedEffect
            incoming.value = null
            when (current) {
                is IncomingAction.OpenEvent -> {
                    navigate(AppScreen.Calendar)
                    if (current.beginMillis > 0L) {
                        viewModel.openEventDetail(current.eventId, current.beginMillis, current.endMillis)
                    } else {
                        viewModel.openEventById(current.eventId)
                    }
                }
                is IncomingAction.ShowAlarm -> alarm = current
                is IncomingAction.ShowDate -> {
                    navigate(AppScreen.Calendar)
                    viewModel.showDateFromOutside(current.date)
                }
                is IncomingAction.NewEvent -> {
                    navigate(AppScreen.Calendar)
                    viewModel.openCreateEvent(presetText = current.text)
                }
                is IncomingAction.EditEvent -> {
                    navigate(AppScreen.Calendar)
                    viewModel.openEditEventById(current.eventId)
                }
                is IncomingAction.InsertEvent -> {
                    navigate(AppScreen.Calendar)
                    insertResultPending = true
                    savedWhenInsertOpened = viewModel.savedCount.value
                    openDraft(current.draft)
                }
                is IncomingAction.ImportIcs -> {
                    val contents = readIcsItems(this@MainActivity, current.items)
                    if (contents.isEmpty()) {
                        viewModel.showSnackbar(getString(R.string.import_unreadable))
                    } else {
                        viewModel.beginIcsReview(contents)
                    }
                }
            }
        }

        // "Add to calendar" callers get a result once the pre-filled editor is closed again.
        val isEditOpen by viewModel.isEditOpen.collectAsStateWithLifecycle()
        LaunchedEffect(isEditOpen) {
            if (insertResultPending && !isEditOpen) {
                setResult(if (viewModel.savedCount.value > savedWhenInsertOpened) Activity.RESULT_OK else Activity.RESULT_CANCELED)
                insertResultPending = false
            }
        }

        BackHandler(enabled = screen != AppScreen.Calendar && alarm == null) {
            when (screen) {
                AppScreen.Setup -> if (viewModel.settings.setupCompleted) navigate(AppScreen.Settings) else finish()
                AppScreen.Settings -> navigate(AppScreen.Calendar)
                else -> navigate(AppScreen.Settings)
            }
        }

        when (screen) {
            AppScreen.Calendar -> CalendarScreen(
                viewModel = viewModel,
                onOpenSettings = { navigate(AppScreen.Settings) },
            )
            AppScreen.Settings -> SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navigate(AppScreen.Calendar) },
                onOpenLicenses = { navigate(AppScreen.Licenses) },
                onOpenWidgets = { navigate(AppScreen.Widgets) },
                onOpenCrashLog = { navigate(AppScreen.CrashLog) },
                onOpenSetup = { navigate(AppScreen.Setup) },
            )
            AppScreen.Setup -> SetupScreen(
                viewModel = viewModel,
                onFinished = { navigate(AppScreen.Calendar) },
            )
            AppScreen.Licenses -> LicensesScreen(onBack = { navigate(AppScreen.Settings) })
            AppScreen.CrashLog -> CrashLogScreen(onBack = { navigate(AppScreen.Settings) })
            AppScreen.Widgets -> WidgetsScreen(onBack = { navigate(AppScreen.Settings) })
            // The import review is an overlay driven by the view model, not a place to navigate to.
            AppScreen.ImportReview -> Unit
        }

        val review by viewModel.icsReview.collectAsStateWithLifecycle()
        if (review != null) {
            ImportReviewScreen(viewModel = viewModel, onClose = viewModel::dismissIcsReview)
        }

        alarm?.let { current ->
            InAppAlarm(
                alarm = current,
                onSnooze = { snooze(current) },
                onDismiss = { alarm = null },
            )
        }
    }

    private fun openDraft(draft: InsertDraft) {
        val zone = ZoneId.systemDefault()
        fun local(millis: Long?) = millis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
        val begin = local(draft.beginMillis)
        val end = local(draft.endMillis)
        calendarViewModel.openCreateEvent(
            presetDate = begin?.toLocalDate(),
            presetStartTime = begin?.toLocalTime()?.takeIf { !draft.allDay },
            presetEndDate = end?.toLocalDate(),
            presetEndTime = end?.toLocalTime()?.takeIf { !draft.allDay },
            allDay = draft.allDay,
            presetTitle = draft.title,
            presetDescription = draft.description,
            presetLocation = draft.location,
            presetRrule = draft.rrule,
            presetAttendees = draft.emails.map { email -> Attendee(name = email.substringBefore('@'), email = email) },
        )
    }

    /** Hands the snooze to the same receiver the notification buttons use. */
    private fun snooze(alarm: IncomingAction.ShowAlarm) {
        sendBroadcast(
            Intent(this, ReminderActionReceiver::class.java).apply {
                action = ReminderActionReceiver.ACTION_SNOOZE
                putExtra(ReminderActionReceiver.EXTRA_NOTIFICATION_ID, -1)
                putExtra(ReminderReceiver.EXTRA_EVENT_ID, alarm.eventId)
                putExtra(ReminderReceiver.EXTRA_BEGIN_MILLIS, alarm.beginMillis)
            },
        )
    }

    override fun onResume() {
        super.onResume()
        calendarViewModel.onResumed()
    }

    companion object {
        const val EXTRA_EVENT_ID = "EXTRA_EVENT_ID"
        const val EXTRA_BEGIN_MILLIS = "EXTRA_BEGIN_MILLIS"
        const val EXTRA_END_MILLIS = "EXTRA_END_MILLIS"
        const val EXTRA_SHOW_ALARM = "EXTRA_SHOW_ALARM"
        const val ACTION_NEW_EVENT = "com.sumon.calendar.action.NEW_EVENT"

        /** Epoch millis of a date a widget or deep link wants the app to open on. */
        const val EXTRA_SHOW_DATE_MILLIS = "EXTRA_SHOW_DATE_MILLIS"
    }
}

/** The ringing reminder shown on top of the app when it was in the foreground. */
@Composable
private fun InAppAlarm(
    alarm: IncomingAction.ShowAlarm,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { LocalCalendarRepository(context).settings }
    var title by remember(alarm) { mutableStateOf(context.getString(R.string.alarm_event)) }
    var location by remember(alarm) { mutableStateOf<String?>(null) }
    var timeText by remember(alarm) { mutableStateOf("") }

    LaunchedEffect(alarm) {
        AlarmRingtone.ring(context, settings.alarmSoundUri)
        ReminderNotifier.cancelNotification(context, ReminderPlanner.notificationId(alarm.eventId, alarm.beginMillis))
        val end = if (alarm.endMillis > alarm.beginMillis) alarm.endMillis else alarm.beginMillis + 3_600_000L
        val detail = withContext(Dispatchers.IO) {
            LocalCalendarRepository(context).takeIf { it.hasPermissions() }
                ?.queryEventDetail(alarm.eventId, alarm.beginMillis, end)
        }
        val instance = detail?.instance
        if (instance != null) {
            title = instance.title.ifBlank { context.getString(R.string.alarm_event) }
            location = instance.location?.takeIf { it.isNotBlank() }
        }
        timeText = if (instance?.isAllDay == true) {
            Instant.ofEpochMilli(alarm.beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        } else {
            Instant.ofEpochMilli(alarm.beginMillis).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        }
    }
    // Ringing stops with the overlay, however it is closed.
    DisposableEffect(alarm) {
        onDispose { AlarmRingtone.stop(context) }
    }

    // A ringing alarm must be dismissed explicitly, not by a stray back press.
    BackHandler {}

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AlarmScreen(
            title = title,
            timeText = timeText,
            location = location,
            snoozeMinutes = settings.defaultSnoozeMinutes,
            onSnooze = onSnooze,
            onDismiss = onDismiss,
        )
    }
}
