package com.sumon.calendar.ui.settings

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.ui.backup.ICS_MIME_TYPES
import com.sumon.calendar.ui.backup.readIcsItems
import com.sumon.calendar.ui.common.SegmentedChoice
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.month.CalendarViewModel
import com.sumon.calendar.ui.month.viewLabel
import kotlinx.coroutines.launch

private const val STEP_WELCOME = 0
private const val STEP_ACCESS = 1
private const val STEP_REMINDERS = 2
private const val STEP_CONTACTS = 3
private const val STEP_RESTORE = 4
private const val STEP_START_VIEW = 5
private const val STEP_COUNT = 6

/**
 * First-run wizard: permissions → reminders → contacts → restore a backup →
 * starting view. Every step can be skipped; nothing is required to use the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    viewModel: CalendarViewModel,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val settings = viewModel.settings
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(STEP_WELCOME) }
    var startView by rememberSaveable { mutableStateOf(CalendarViewMode.Month) }

    var calendarGranted by remember { mutableStateOf(viewModel.repository.hasPermissions()) }
    var notificationsGranted by remember { mutableStateOf(ReminderPermissions.notificationsGranted(context)) }
    var exactAlarms by remember { mutableStateOf(ReminderPermissions.exactAlarmsAllowed(context)) }
    var batteryIgnored by remember { mutableStateOf(ReminderPermissions.batteryOptimizationsIgnored(context)) }
    var contactsGranted by remember { mutableStateOf(ReminderPermissions.contactsGranted(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                calendarGranted = viewModel.repository.hasPermissions()
                notificationsGranted = ReminderPermissions.notificationsGranted(context)
                exactAlarms = ReminderPermissions.exactAlarmsAllowed(context)
                batteryIgnored = ReminderPermissions.batteryOptimizationsIgnored(context)
                contactsGranted = ReminderPermissions.contactsGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val ok = result.values.all { it }
        calendarGranted = ok
        viewModel.onPermissionResult(ok)
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsGranted = ReminderPermissions.notificationsGranted(context)
    }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (granted) {
            settings.contactEventsEnabled = true
            viewModel.syncContactEvents()
        }
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        exactAlarms = ReminderPermissions.exactAlarmsAllowed(context)
        batteryIgnored = ReminderPermissions.batteryOptimizationsIgnored(context)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val files = uris.map { uri -> com.sumon.calendar.IcsItem.FromUri(uri, com.sumon.calendar.IncomingIntents.displayName(context, uri)) }
            val contents = readIcsItems(context, files)
            if (contents.isNotEmpty()) viewModel.beginIcsReview(contents)
        }
    }

    fun finish() {
        settings.setupCompleted = true
        viewModel.setViewMode(startView)
        onFinished()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_step, step + 1, STEP_COUNT)) },
                actions = {
                    if (step != STEP_COUNT - 1) {
                        TextButton(onClick = { finish() }) { Text(stringResource(R.string.setup_skip)) }
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (step > STEP_WELCOME) {
                    OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.back))
                    }
                }
                val isLast = step == STEP_COUNT - 1
                Button(
                    onClick = {
                        haptics.tick()
                        if (isLast) finish() else step++
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(if (isLast) R.string.setup_finish else R.string.setup_next))
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (step) {
                STEP_WELCOME -> SetupStep(
                    icon = Icons.Default.WavingHand,
                    title = stringResource(R.string.setup_welcome_title),
                    description = stringResource(R.string.setup_welcome_desc),
                )

                STEP_ACCESS -> SetupStep(
                    icon = Icons.Default.EventAvailable,
                    title = stringResource(R.string.setup_access_title),
                    description = stringResource(R.string.setup_access_desc),
                ) {
                    PermissionAction(
                        granted = calendarGranted,
                        label = stringResource(R.string.grant_permission),
                        onClick = {
                            calendarLauncher.launch(
                                arrayOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR),
                            )
                        },
                    )
                }

                STEP_REMINDERS -> SetupStep(
                    icon = Icons.Default.Notifications,
                    title = stringResource(R.string.setup_notifications_title),
                    description = stringResource(R.string.setup_notifications_desc),
                ) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        PermissionAction(
                            granted = notificationsGranted,
                            label = stringResource(R.string.notification_permission_title),
                            onClick = { notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
                        )
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        PermissionAction(
                            granted = exactAlarms,
                            label = stringResource(R.string.exact_alarm_permission_title),
                            onClick = {
                                ReminderPermissions.exactAlarmIntent(context)?.let { settingsLauncher.launch(it) }
                            },
                        )
                    }
                    PermissionAction(
                        granted = batteryIgnored,
                        label = stringResource(R.string.battery_optimization_title),
                        onClick = { settingsLauncher.launch(ReminderPermissions.batteryIntent(context)) },
                    )
                }

                STEP_CONTACTS -> SetupStep(
                    icon = Icons.Default.Contacts,
                    title = stringResource(R.string.setup_contacts_title),
                    description = stringResource(R.string.setup_contacts_desc),
                ) {
                    PermissionAction(
                        granted = contactsGranted,
                        label = stringResource(R.string.contacts_events),
                        onClick = { contactsLauncher.launch(android.Manifest.permission.READ_CONTACTS) },
                    )
                }

                STEP_RESTORE -> SetupStep(
                    icon = Icons.Default.Restore,
                    title = stringResource(R.string.setup_backup_title),
                    description = stringResource(R.string.setup_backup_desc),
                ) {
                    OutlinedButton(onClick = { restoreLauncher.launch(ICS_MIME_TYPES) }) {
                        Text(stringResource(R.string.setup_restore_ics))
                    }
                }

                else -> SetupStep(
                    icon = Icons.Default.ViewAgenda,
                    title = stringResource(R.string.setup_start_view_title),
                    description = stringResource(R.string.setup_start_view_desc),
                ) {
                    SegmentedChoice(
                        options = CalendarViewMode.entries,
                        selected = startView,
                        label = { viewLabel(it, settings.multiDayCount) },
                        onSelect = { startView = it },
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.setup_all_set_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** One wizard page: an icon, a title, a description and the page's actions. */
@Composable
private fun SetupStep(
    icon: ImageVector,
    title: String,
    description: String,
    content: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content()
        }
    }
}

/** A grant button that turns into a confirmation once the permission is given. */
@Composable
private fun PermissionAction(granted: Boolean, label: String, onClick: () -> Unit) {
    if (granted) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.granted) + " · " + label,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    } else {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
}
