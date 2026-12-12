package com.sumon.calendar.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumon.calendar.R
import com.sumon.calendar.ui.backup.BackupSection
import com.sumon.calendar.ui.common.ClickRow
import com.sumon.calendar.ui.month.CalendarViewModel
import com.sumon.calendar.ui.month.PermissionBanner
import kotlinx.coroutines.launch

/** Everything the user can tune, grouped in cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: CalendarViewModel,
    onNavigateBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenCrashLog: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val colorPalette by viewModel.colorPalette.collectAsStateWithLifecycle()
    val viewSettings by viewModel.viewSettings.collectAsStateWithLifecycle()
    val settings = viewModel.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val localCalendarCreated = stringResource(R.string.local_calendar_created)
    val contactsNeeded = stringResource(R.string.contacts_permission_needed)
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // Messages raised by the view model (contact sync, import) show here too.
    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { message ->
            if (message != null) {
                showMessage(message)
                viewModel.consumeSnackbar()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.onPermissionResult(
            results[Manifest.permission.READ_CALENDAR] == true && results[Manifest.permission.WRITE_CALENDAR] == true,
        )
    }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.syncContactEvents() else showMessage(contactsNeeded)
    }
    val googleLoginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refresh()
        viewModel.syncWithGoogle()
    }
    val syncSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refresh()
        viewModel.syncWithGoogle()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!state.hasPermission) {
                item(key = "permission") {
                    PermissionBanner(
                        onRequestPermission = {
                            permissionLauncher.launch(
                                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                            )
                        },
                    )
                }
            }
            item(key = "appearance") {
                AppearanceSection(
                    settings = settings,
                    themeMode = themeMode,
                    palette = colorPalette,
                    onSelectMode = viewModel::setThemeMode,
                    onSelectPalette = viewModel::setColorPalette,
                )
            }
            item(key = "views") { ViewsSection(settings, state, viewSettings) }
            item(key = "timeline") { TimelineSection(settings, viewSettings) }
            item(key = "events") { EventsSection(settings, state) }
            item(key = "reminders") { RemindersSection(settings) }
            item(key = "calendars") {
                CalendarsSection(
                    settings = settings,
                    calendars = state.calendars,
                    onToggleEnabled = viewModel::toggleCalendarEnabled,
                    onEnableAll = viewModel::enableAllCalendars,
                    onDisableAll = viewModel::disableAllCalendars,
                    onSetColor = viewModel::setCalendarColor,
                    onSetDefault = viewModel::setColorDefaultCalendar,
                    onCreateLocal = { name, color ->
                        scope.launch {
                            if (viewModel.createLocalCalendar(name, color) > 0) showMessage(localCalendarCreated)
                        }
                    },
                    onContactEvents = { enabled ->
                        if (enabled && !ReminderPermissions.contactsGranted(context)) {
                            // Remember the choice; the sync starts once the permission is given.
                            settings.contactEventsEnabled = true
                            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                        } else {
                            viewModel.setContactEventsEnabled(enabled)
                        }
                    },
                    onSyncContacts = {
                        if (ReminderPermissions.contactsGranted(context)) {
                            viewModel.syncContactEvents()
                        } else {
                            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    onContactCalendar = viewModel::setContactEventsCalendar,
                )
            }
            item(key = "sync") {
                SyncSection(
                    accountCount = state.googleAccounts.size,
                    accountNames = state.googleAccounts.map { it.name },
                    isSyncing = state.isSyncing,
                    onSyncNow = { viewModel.syncWithGoogle() },
                    onSignInGoogle = { googleLoginLauncher.launch(viewModel.createGoogleLoginIntent()) },
                    onOpenSyncSettings = { syncSettingsLauncher.launch(viewModel.createSyncSettingsIntent()) },
                )
            }
            item(key = "widgets") {
                ClickRow(
                    title = stringResource(R.string.widgets_title),
                    description = stringResource(R.string.widgets_desc),
                    onClick = onOpenWidgets,
                )
            }
            item(key = "backup") { BackupSection(viewModel, state, showMessage) }
            item(key = "general") {
                GeneralSection(
                    settings = settings,
                    onOpenLicenses = onOpenLicenses,
                    onOpenCrashLog = onOpenCrashLog,
                    onOpenSetup = onOpenSetup,
                )
            }
            item(key = "about") { AboutSection() }
        }
    }
}
