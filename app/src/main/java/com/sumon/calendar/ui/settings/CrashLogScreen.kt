package com.sumon.calendar.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.CrashLog
import com.sumon.calendar.ui.common.rememberHaptics
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.FormatStyle

/** The crash reports kept on this device: read them, share them, or delete them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var generation by remember { mutableIntStateOf(0) }
    val logs = remember(generation) { CrashLog.logs(context) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.crash_log)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (logs.isNotEmpty()) {
                        IconButton(onClick = {
                            CrashLog.shareIntent(context)?.let { intent ->
                                runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.crash_log_share))
                        }
                        IconButton(onClick = {
                            haptics.tick()
                            confirmClear = true
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.crash_log_clear))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.crash_log_empty),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.crash_log_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(logs, key = { it.name }) { file ->
                    CrashCard(
                        file = file,
                        onShare = {
                            CrashLog.shareIntent(context, file)?.let { intent ->
                                runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
                            }
                        },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.crash_log_clear)) },
            text = { Text(stringResource(R.string.crash_log_clear_confirm, logs.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    CrashLog.clear(context)
                    generation++
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** One report: when it happened on which device, then the stack trace on request. */
@Composable
private fun CrashCard(file: File, onShare: () -> Unit) {
    val text = remember(file.name) { runCatching { file.readText() }.getOrDefault("") }
    val lines = remember(text) { text.lines() }
    val time = remember(file.name) {
        runCatching {
            java.time.format.DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .format(Instant.ofEpochMilli(file.lastModified()).atZone(ZoneId.systemDefault()))
        }.getOrDefault(file.name)
    }
    // Header lines are "key: value" up to the first blank line.
    val header = lines.takeWhile { it.isNotBlank() && it != "calendar crash log" }
    val app = header.firstOrNull { it.startsWith("app:") }?.removePrefix("app:")?.trim()
    val device = header.firstOrNull { it.startsWith("android:") }?.removePrefix("android:")?.trim()
    val throwable = lines.firstOrNull { it.isNotBlank() && !it.contains(':') && !it.startsWith(" ") && !it.startsWith("at ") }
    var expanded by remember(file.name) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(time, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = listOfNotNull(app, device).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (throwable != null) {
                        Text(
                            text = throwable,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = if (expanded) Int.MAX_VALUE else 2,
                        )
                    }
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.crash_log_share))
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}
