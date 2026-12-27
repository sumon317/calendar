package com.sumon.calendar.ui.backup

import androidx.compose.runtime.saveable.Saver
import android.content.Context
import android.net.Uri

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.backup.AutoBackupScheduler
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.ui.common.ClickRow
import com.sumon.calendar.ui.common.SettingsCard
import com.sumon.calendar.ui.common.SettingsDivider
import com.sumon.calendar.ui.common.SwitchRow
import com.sumon.calendar.ui.common.rememberDateFormatter
import com.sumon.calendar.ui.month.CalendarUiState
import com.sumon.calendar.ui.month.CalendarViewModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/** File types offered when picking a calendar to import; mislabelled files are still sniffed. */
val ICS_MIME_TYPES = arrayOf(
    "text/calendar",
    "application/ics",
    "text/x-vcalendar",
    "application/octet-stream",
    "text/plain",
)

/**
 * Export and import of .ics files, the automatic backup and the settings backup.
 */
@Composable
fun BackupSection(
    viewModel: CalendarViewModel,
    state: CalendarUiState,
    showMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = viewModel.settings
    val revision by settings.revisionFlow.collectAsState()
    val exportedMessage = stringResource(R.string.calendar_exported)
    val exportFailedMessage = stringResource(R.string.export_failed, "")
    val importFailedMessage = stringResource(R.string.import_failed, "")
    val settingsExportedMessage = stringResource(R.string.settings_exported)
    val settingsRestoredMessage = stringResource(R.string.settings_restored)

    // What an export should contain: null until the user picks.
    var exportRequest by rememberSaveable(
        stateSaver = Saver<ExportRequest?, ArrayList<String>>(
            save = { req ->
                if (req == null) {
                    arrayListOf()
                } else {
                    arrayListOf(
                        req.fileName,
                        req.calendarIds?.joinToString(",") ?: "*",
                    )
                }
            },
            restore = { list ->
                if (list.size < 2) {
                    null
                } else {
                    val ids = if (list[1] == "*") {
                        null
                    } else {
                        list[1].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    }
                    ExportRequest(ids, list[0])
                }
            },
        ),
    ) { mutableStateOf(null) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var pendingEnableBackup by rememberSaveable { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        val request = exportRequest
        exportRequest = null
        if (uri == null || request == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = viewModel.exportIcs(request.calendarIds)
            val ok = content.isNotBlank() && writeTextToUri(context, uri, content)
            showMessage(if (ok) exportedMessage else exportFailedMessage)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val files = uris.map { uri ->
                com.sumon.calendar.IcsItem.FromUri(uri, com.sumon.calendar.IncomingIntents.displayName(context, uri))
            }
            val contents = readIcsItems(context, files)
            if (contents.isEmpty()) {
                showMessage(importFailedMessage)
            } else {
                viewModel.beginIcsReview(contents)
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            pendingEnableBackup = false
            return@rememberLauncherForActivityResult
        }
        val persisted = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (persisted) {
            settings.autoBackupDirUri = uri.toString()
            if (pendingEnableBackup) {
                settings.autoBackupEnabled = true
                pendingEnableBackup = false
            }
            if (settings.autoBackupEnabled) {
                AutoBackupScheduler.scheduleDaily(context)
                scope.launch { viewModel.runAutoBackup() }
            }
        } else {
            pendingEnableBackup = false
        }
    }

    val settingsExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = writeTextToUri(context, uri, viewModel.exportSettingsJson())
            showMessage(if (ok) settingsExportedMessage else exportFailedMessage)
        }
    }
    val settingsImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = readTextFromUri(context, uri)
            val ok = text != null && viewModel.importSettingsJson(text)
            showMessage(if (ok) settingsRestoredMessage else importFailedMessage)
        }
    }

    SettingsCard(
        title = stringResource(R.string.backup_title),
        description = stringResource(R.string.backup_desc),
    ) {
        ClickRow(
            title = stringResource(R.string.export_ics),
            onClick = {
                exportRequest = ExportRequest(null, "calendar-export.ics")
                exportLauncher.launch("calendar-export.ics")
            },
        )
        ClickRow(
            title = stringResource(R.string.export_selected),
            onClick = { showExportDialog = true },
        )
        ClickRow(
            title = stringResource(R.string.import_ics),
            onClick = { importLauncher.launch(ICS_MIME_TYPES) },
        )

        SettingsDivider()

        val backupOn = settings.autoBackupEnabled
        SwitchRow(
            title = stringResource(R.string.auto_backup),
            description = stringResource(R.string.auto_backup_desc),
            checked = backupOn,
            onCheckedChange = { enabled ->
                if (enabled && settings.autoBackupDirUri == null) {
                    // A backup needs a destination: enable only after the user picks a folder.
                    pendingEnableBackup = true
                    folderLauncher.launch(null)
                } else {
                    settings.autoBackupEnabled = enabled
                    if (enabled) {
                        AutoBackupScheduler.scheduleDaily(context)
                    }
                }
            },
        )
        val folderName = remember(revision, settings.autoBackupDirUri) { folderDisplayName(context, settings.autoBackupDirUri) }
        ClickRow(
            title = stringResource(R.string.auto_backup_folder),
            description = folderName ?: stringResource(R.string.backup_folder_none),
            enabled = true,
            onClick = { folderLauncher.launch(null) },
            trailing = { Text(stringResource(R.string.choose_folder), color = MaterialTheme.colorScheme.primary) },
        )
        SwitchRow(
            title = stringResource(R.string.auto_backup_after_changes),
            checked = settings.autoBackupAfterChanges,
            enabled = backupOn,
            onCheckedChange = {
                settings.autoBackupAfterChanges = it
                if (it && backupOn) viewModel.scheduleAutoBackupAfterChanges()
            },
        )
        val lastBackup = settings.lastAutoBackupMillis
        val lastBackupText = if (lastBackup > 0L) {
            rememberDateFormatter().format(Instant.ofEpochMilli(lastBackup).atZone(ZoneId.systemDefault()).toLocalDateTime())
        } else {
            stringResource(R.string.never_backed_up)
        }
        ClickRow(
            title = stringResource(R.string.backup_now),
            description = if (lastBackup > 0L) stringResource(R.string.last_backup, lastBackupText) else lastBackupText,
            enabled = backupOn && settings.autoBackupDirUri != null,
            onClick = {
                scope.launch {
                    val ok = viewModel.runAutoBackup()
                    showMessage(context.getString(if (ok) R.string.backup_done else R.string.backup_failed))
                }
            },
        )

        SettingsDivider()

        ClickRow(title = stringResource(R.string.export_settings), onClick = { settingsExportLauncher.launch("calendar-settings.txt") })
        ClickRow(title = stringResource(R.string.import_settings), onClick = { settingsImportLauncher.launch(arrayOf("*/*")) })
    }

    // "Export calendars…": choose which ones.
    if (showExportDialog) {
        ExportCalendarsDialog(
            calendars = state.calendars.filter { it.isEnabled },
            onExport = { ids ->
                showExportDialog = false
                exportRequest = ExportRequest(ids, "calendar-export.ics")
                exportLauncher.launch("calendar-export.ics")
            },
            onDismiss = { showExportDialog = false },
        )
    }
}

/** null ids = every enabled calendar. */
private data class ExportRequest(val calendarIds: Set<Long>?, val fileName: String)

@Composable
private fun ExportCalendarsDialog(
    calendars: List<com.sumon.calendar.data.DeviceCalendar>,
    onExport: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by rememberSaveable { mutableStateOf(calendars.map { it.id }.toLongArray()) }
    val selected = selectedIds.toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_selected)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                calendars.forEach { calendar ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIds = (if (calendar.id in selected) selected - calendar.id else selected + calendar.id).toLongArray()
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = calendar.id in selected, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(calendar.displayName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = { onExport(selected) }) {
                Text(stringResource(R.string.export_ics))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The folder's display name for a persisted tree URI. */
private fun folderDisplayName(context: Context, treeUri: String?): String? {
    val uri = treeUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
    val document = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri) ?: return null
    return runCatching { document.name }.getOrNull() ?: uri.lastPathSegment
}
