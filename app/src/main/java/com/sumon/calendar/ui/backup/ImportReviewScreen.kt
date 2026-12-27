package com.sumon.calendar.ui.backup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.ImportPreview
import com.sumon.calendar.domain.EventStatus
import com.sumon.calendar.domain.ics.IcsParser
import com.sumon.calendar.domain.ics.ParsedIcsEvent
import com.sumon.calendar.domain.parseSimpleRecurrence
import com.sumon.calendar.ui.common.recurrenceText
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.common.leadTimeLabel
import com.sumon.calendar.ui.common.rememberTimeFormatter
import com.sumon.calendar.ui.month.CalendarViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.FormatStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * Review before importing: what the files contain, what is already there,
 * and which calendar the events go into.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportReviewScreen(
    viewModel: CalendarViewModel,
    onClose: () -> Unit,
) {
    val reviewState = viewModel.icsReview.collectAsStateWithLifecycle()
    val review = reviewState.value
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val is24Hour = viewModel.viewSettings.collectAsStateWithLifecycle().value.is24Hour
    val nothingMessage = stringResource(R.string.import_none)

    // Nothing to review (e.g. after a configuration change consumed it): leave.
    if (review == null) {
        androidx.activity.compose.BackHandler { onClose() }
        return
    }

    val parsed = remember(review.content) { runCatching { IcsParser().parse(review.content) }.getOrDefault(emptyList()) }
    val targets = state.calendars.filter { it.isEnabled && it.canModifyContents }
    val defaultTarget = viewModel.settings.defaultCalendarId?.takeIf { id -> targets.any { it.id == id } }
        ?: targets.firstOrNull()?.id
    var targetId by rememberSaveable { mutableStateOf(defaultTarget) }
    var skipDuplicates by rememberSaveable { mutableStateOf(true) }
    var calendarMenu by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val preview by produceState<ImportPreview?>(initialValue = null, key1 = review.content, key2 = targetId) {
        value = targetId?.let { viewModel.previewIcs(it) }
    }
    val newCount = (preview?.total ?: parsed.size) - (if (skipDuplicates) preview?.duplicates ?: 0 else 0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_review_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    status?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                    }
                    Button(
                        enabled = !importing && targetId != null && newCount > 0,
                        onClick = {
                            val target = targetId ?: return@Button
                            importing = true
                            haptics.tick()
                            scope.launch {
                                val count = viewModel.importReviewed(target, skipDuplicates)
                                importing = false
                                if (count > 0) {
                                    viewModel.showSnackbar(context.getString(R.string.imported_events_to_calendar, count))
                                    onClose()
                                } else {
                                    status = nothingMessage
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (importing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text(stringResource(R.string.import_button) + " · " + pluralStringResource(R.plurals.events_count, newCount, newCount))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") {
                Column {
                    Text(
                        text = review.displayName(context.getString(R.string.import_files_count, review.files.size)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.import_review_count, parsed.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    preview?.let { p ->
                        if (p.duplicates > 0) {
                            Text(
                                text = stringResource(R.string.import_duplicates_will_skip, p.duplicates),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (review.files.size > 1) {
                        Spacer(Modifier.height(4.dp))
                        review.files.forEach { file ->
                            val count = remember(file.content) { runCatching { IcsParser().parse(file.content).size }.getOrDefault(0) }
                            Text(
                                text = "${file.name.orEmpty().ifBlank { "calendar.ics" }} · " +
                                    pluralStringResource(R.plurals.events_count, count, count),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // A single event gets a proper review card instead of a one-row list.
            if (parsed.size == 1) {
                item(key = "single") {
                    SingleEventReview(parsed.first(), is24Hour)
                }
            }

            item(key = "target") {
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { calendarMenu = true }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.import_target), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val target = targets.firstOrNull { it.id == targetId }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(colorFor(target?.color)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = target?.displayName ?: stringResource(R.string.calendar),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = calendarMenu, onDismissRequest = { calendarMenu = false }) {
                        targets.forEach { calendar ->
                            DropdownMenuItem(
                                text = { Text(calendar.displayName) },
                                onClick = {
                                    calendarMenu = false
                                    targetId = calendar.id
                                },
                            )
                        }
                    }
                }
            }

            item(key = "duplicates") {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.import_skip_duplicates), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = stringResource(R.string.import_duplicates_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = skipDuplicates, onCheckedChange = { skipDuplicates = it })
                }
            }

            if (parsed.size > 1) {
                itemsIndexed(parsed.take(100), key = { index, it -> "$index-${it.uid}-${it.startEpochMillis}-${it.summary}" }) { _, event ->
                    EventReviewRow(event, is24Hour)
                }
                if (parsed.size > 100) {
                    item(key = "more") {
                        Text(
                            text = stringResource(R.string.widget_more, parsed.size - 100),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** The one event of a single-event import, with everything that will be kept. */
@Composable
private fun SingleEventReview(event: ParsedIcsEvent, is24Hour: Boolean) {
    val timeFormatter = rememberTimeFormatter(is24Hour)
    val dateFormatter = remember { Formatters.date(FormatStyle.FULL) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(event.summary.ifBlank { stringResource(R.string.untitled_event) }, style = MaterialTheme.typography.titleLarge)
            val zone = if (event.isAllDay) java.time.ZoneOffset.UTC else ZoneId.systemDefault()
            val start = Instant.ofEpochMilli(event.startEpochMillis).atZone(zone).toLocalDateTime()
            val end = Instant.ofEpochMilli(event.endEpochMillis).atZone(zone).toLocalDateTime()
            Text(
                text = if (event.isAllDay) {
                    dateFormatter.format(start.toLocalDate())
                } else {
                    "${dateFormatter.format(start.toLocalDate())} · ${timeFormatter.format(start.toLocalTime())} – ${timeFormatter.format(end.toLocalTime())}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            event.recurrenceRule?.takeIf { it.isNotBlank() }?.let { rule ->
                val simple = parseSimpleRecurrence(rule)
                Text(
                    text = if (simple != null) {
                        stringResource(R.string.repeats_prefix, recurrenceText(LocalContext.current, simple))
                    } else {
                        stringResource(R.string.repeat_custom_summary)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            event.location?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (event.attendees.isNotEmpty()) {
                Text(
                    text = pluralStringResource(R.plurals.guests_count, event.attendees.size, event.attendees.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (event.reminderMinutes.isNotEmpty()) {
                // Resolved outside joinToString, which is not an inline (composable-capable) lambda.
                val reminders = event.reminderMinutes.map { leadTimeLabel(it) }
                Text(
                    text = reminders.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (event.exDates.isNotEmpty()) {
                Text(
                    text = pluralStringResource(R.plurals.excluded_dates, event.exDates.size, event.exDates.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EventReviewRow(event: ParsedIcsEvent, is24Hour: Boolean) {
    val timeFormatter = rememberTimeFormatter(is24Hour)
    val dateFormatter = remember { Formatters.date(java.time.format.FormatStyle.MEDIUM) }
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(colorFor(event.color)),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.summary.ifBlank { stringResource(R.string.untitled_event) },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.recurrenceIdMillis != null) {
                Text(
                    text = stringResource(
                        if (event.status == EventStatus.Cancelled) R.string.import_exception_cancelled else R.string.import_exception_changed,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val zone = if (event.isAllDay) java.time.ZoneOffset.UTC else ZoneId.systemDefault()
            val start = Instant.ofEpochMilli(event.startEpochMillis).atZone(zone).toLocalDateTime()
            Text(
                text = dateFormatter.format(start.toLocalDate()) +
                    if (event.isAllDay) "" else " · " + timeFormatter.format(start.toLocalTime()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (event.recurrenceRule != null) {
            Text(stringResource(R.string.repeat), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}


