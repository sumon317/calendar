package com.sumon.calendar.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.domain.AccessLevel
import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.domain.AttendeeRelationship
import com.sumon.calendar.domain.AttendeeStatus
import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.EventDetail
import com.sumon.calendar.domain.EventStatus
import com.sumon.calendar.domain.RecurringWriteScope
import com.sumon.calendar.domain.parseSimpleRecurrence
import com.sumon.calendar.ui.common.recurrenceText
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.durationLabel
import com.sumon.calendar.ui.common.leadTimeLabel
import com.sumon.calendar.ui.common.rememberTimeFormatter
import com.sumon.calendar.ui.common.richText
import com.sumon.calendar.ui.common.startsInText
import com.sumon.calendar.ui.edit.setTimeReminderLabel
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

private enum class CalendarChoice { Move, Copy }

/**
 * Read view of one event. Everything textual can be long-pressed to copy;
 * places open Maps, descriptions carry working web / phone / e-mail links.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EventDetailScreen(
    detail: EventDetail,
    calendars: List<DeviceCalendar>,
    is24Hour: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (RecurringWriteScope) -> Unit,
    onDuplicate: () -> Unit,
    onMoveToCalendar: (Long) -> Unit,
    onCopyToCalendar: (Long) -> Unit,
    onReply: (AttendeeStatus) -> Unit,
    onShareIcs: (File) -> Unit,
    buildIcs: suspend () -> File?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.copied_to_clipboard)
    var showDeleteDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var calendarChoice by remember { mutableStateOf<CalendarChoice?>(null) }

    val instance = detail.instance
    val eventColor = colorFor(instance.color)
    val otherCalendars = calendars.filter { it.id != instance.calendarId }
    val span = remember(instance.startEpochMillis, instance.endEpochMillis, instance.isAllDay, is24Hour) {
        timeSpanLines(detail, is24Hour)
    }
    // How long the event runs: whole days for all-day events, hours otherwise.
    val lengthLine = if (instance.isAllDay) {
        val days = (instance.endDate().toEpochDay() - instance.startDate().toEpochDay() + 1).toInt()
        if (days > 1) stringResource(R.string.all_day_days, days) else stringResource(R.string.all_day)
    } else {
        val minutes = java.time.Duration.between(instance.startInstant(), instance.endInstant()).toMinutes()
        stringResource(R.string.duration) + ": " + durationLabel(minutes)
    }
    val recurrence = detail.rrule?.takeIf { it.isNotBlank() }

    fun copy(text: String) {
        copyToClipboard(context, text)
        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { shareEventText(context, detail, span) }) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.share))
                    }
                    if (detail.canModify) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_event_ics)) },
                                leadingIcon = { Icon(Icons.Default.Event, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    scope.launch {
                                        val file = buildIcs()
                                        if (file != null) onShareIcs(file)
                                    }
                                },
                            )
                            if (detail.canModify) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.duplicate_event)) },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onDuplicate()
                                    },
                                )
                                if (otherCalendars.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.move_to_calendar)) },
                                        leadingIcon = { Icon(Icons.Default.FileCopy, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            calendarChoice = CalendarChoice.Move
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.copy_to_calendar)) },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            calendarChoice = CalendarChoice.Copy
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Title & calendar
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(eventColor),
                    )
                    Text(
                        text = detail.calendarName ?: stringResource(R.string.calendar),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!detail.canModify) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = stringResource(R.string.read_only),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = instance.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (instance.isCrossedOut) TextDecoration.LineThrough else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .copyOnLongPress(onLongClick = { copy(instance.title) }),
                )
                if (detail.status == EventStatus.Cancelled) {
                    Text(
                        text = stringResource(R.string.status_cancelled),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // Invitation reply
            if (detail.selfStatus != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            text = stringResource(R.string.reply_question),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReplyChip(stringResource(R.string.reply_going), detail.selfStatus == AttendeeStatus.Accepted) {
                                onReply(AttendeeStatus.Accepted)
                            }
                            ReplyChip(stringResource(R.string.reply_not_going), detail.selfStatus == AttendeeStatus.Declined) {
                                onReply(AttendeeStatus.Declined)
                            }
                            ReplyChip(stringResource(R.string.reply_maybe), detail.selfStatus == AttendeeStatus.Tentative) {
                                onReply(AttendeeStatus.Tentative)
                            }
                        }
                    }
                }
            }

            // Date & time
            val start = instance.startInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()
            val now = LocalDateTime.now()
            val upcoming = start.isAfter(now)
            DetailCard(
                icon = Icons.Default.Schedule,
                title = span.first,
                subtitle = span.second,
                footnote = lengthLine,
                onLongClick = { copy(listOfNotNull(span.first, span.second).joinToString("\n")) },
            ) {
                if (upcoming) {
                    Text(
                        text = startsInText(now, start),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Recurrence
            if (recurrence != null) {
                val simple = parseSimpleRecurrence(recurrence)
                DetailCard(
                    icon = Icons.Default.Repeat,
                    title = if (simple != null) {
                        stringResource(R.string.repeats_prefix, recurrenceText(LocalContext.current, simple))
                    } else {
                        stringResource(R.string.repeat_custom_summary)
                    },
                    subtitle = detail.exDates.takeIf { it.isNotEmpty() }?.let {
                        pluralStringResource(R.plurals.excluded_dates, it.size, it.size)
                    },
                )
            }

            // Reminders
            if (detail.reminders.isNotEmpty() || detail.setTimeReminders.isNotEmpty()) {
                val labels = buildList {
                    detail.reminders.forEach { add(leadTimeLabel(it.minutes)) }
                    detail.setTimeReminders.forEach { add(setTimeReminderLabel(it, is24Hour)) }
                }
                DetailCard(
                    icon = Icons.Default.Notifications,
                    title = labels.joinToString(", "),
                    subtitle = stringResource(R.string.reminders),
                )
            }

            // Location
            val location = instance.location
            if (!location.isNullOrBlank()) {
                DetailCard(
                    icon = Icons.Default.Place,
                    title = location,
                    subtitle = stringResource(R.string.tap_to_open_in_maps),
                    onClick = { openInMaps(context, location) },
                    onLongClick = { copy(location) },
                )
            }

            // Description
            val description = detail.description
            if (!description.isNullOrBlank()) {
                val linkColor = MaterialTheme.colorScheme.primary
                // Web links open in the browser, phone numbers in the dialler, addresses in the mail app.
                val annotated = remember(description, linkColor) {
                    richText(description, linkColor) { link -> openLink(context, link) }
                }
                DetailCard(
                    icon = Icons.AutoMirrored.Filled.Notes,
                    onLongClick = { copy(description) },
                ) {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Guests
            if (detail.attendees.isNotEmpty()) {
                AttendeesCard(attendees = detail.attendees)
            }

            // Organiser, visibility, availability
            val extraRows = mutableListOf<Triple<ImageVector, String, String>>()
            detail.organizer?.takeIf { it.isNotBlank() }?.let {
                extraRows.add(Triple(Icons.Default.Person, stringResource(R.string.organizer), it))
            }
            if (detail.accessLevel != AccessLevel.Default) {
                extraRows.add(
                    Triple(
                        Icons.Default.Visibility,
                        stringResource(R.string.access_level),
                        when (detail.accessLevel) {
                            AccessLevel.Public -> stringResource(R.string.visibility_public)
                            AccessLevel.Private -> stringResource(R.string.visibility_private)
                            AccessLevel.Confidential -> stringResource(R.string.visibility_confidential)
                            AccessLevel.Default -> stringResource(R.string.visibility_default)
                        },
                    ),
                )
            }
            extraRows.add(
                Triple(
                    Icons.Default.RadioButtonUnchecked,
                    stringResource(R.string.show_as),
                    when (detail.availability) {
                        Availability.Free -> stringResource(R.string.availability_free)
                        Availability.Tentative -> stringResource(R.string.availability_tentative)
                        Availability.Busy -> stringResource(R.string.availability_busy)
                    },
                ),
            )
            detail.eventTimezone
                ?.takeIf { !instance.isAllDay && it != "UTC" && it != ZoneId.systemDefault().id }
                ?.let { zoneId ->
                    val zone = runCatching { ZoneId.of(zoneId) }.getOrNull()
                    if (zone != null) {
                        val formatter = rememberTimeFormatter(is24Hour)
                        val startThere = instance.startInstant().atZone(zone).toLocalDateTime()
                        val endThere = instance.endInstant().atZone(zone).toLocalDateTime()
                        extraRows.add(
                            Triple(
                                Icons.Default.Public,
                                stringResource(R.string.time_zone_label),
                                stringResource(
                                    R.string.event_zone_time,
                                    "${formatter.format(startThere.toLocalTime())} – ${formatter.format(endThere.toLocalTime())}",
                                    zoneLabel(zone),
                                ),
                            ),
                        )
                    }
                }
            if (extraRows.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        extraRows.forEach { (icon, label, value) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .copyOnLongPress(
                                        onLongClick = {
                                            copyToClipboard(context, value)
                                            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        DeleteEventDialog(
            isRecurring = instance.isRecurring,
            isException = detail.isException,
            onDismiss = { showDeleteDialog = false },
            onConfirm = { scopeType ->
                showDeleteDialog = false
                onDelete(scopeType)
            },
        )
    }

    calendarChoice?.let { choice ->
        CalendarChoiceDialog(
            title = stringResource(if (choice == CalendarChoice.Move) R.string.move_to_calendar else R.string.copy_to_calendar),
            calendars = otherCalendars,
            onPick = { id ->
                calendarChoice = null
                if (choice == CalendarChoice.Move) onMoveToCalendar(id) else onCopyToCalendar(id)
            },
            onDismiss = { calendarChoice = null },
        )
    }
}

/** Date line and time line of an event's schedule, in the device zone. */
private fun timeSpanLines(detail: EventDetail, is24Hour: Boolean): Pair<String, String?> {
    val instance = detail.instance
    val locale = java.util.Locale.getDefault()
    val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    val short = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val time = Formatters.time(is24Hour)
    return if (instance.isAllDay) {
        val startDate = instance.startDate()
        val endDate = instance.endDate()
        val dateLine = if (startDate == endDate) full.format(startDate) else "${short.format(startDate)} – ${short.format(endDate)}"
        dateLine to null
    } else {
        val start = instance.startInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()
        val end = instance.endInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()
        if (start.toLocalDate() == end.toLocalDate()) {
            full.format(start.toLocalDate()) to "${time.format(start.toLocalTime())} – ${time.format(end.toLocalTime())}"
        } else {
            "${short.format(start.toLocalDate())}, ${time.format(start.toLocalTime())} –" to
                "${short.format(end.toLocalDate())}, ${time.format(end.toLocalTime())}"
        }
    }
}

@Composable
private fun ReplyChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

/** Tapping runs [onClick]; a long press runs [onLongClick] (copy). */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.copyOnLongPress(onLongClick: () -> Unit, onClick: (() -> Unit)? = null): Modifier =
    combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailCard(
    icon: ImageVector,
    title: String? = null,
    subtitle: String? = null,
    footnote: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (footnote != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content?.invoke()
            }
        }
    }
}

@Composable
private fun AttendeesCard(attendees: List<Attendee>) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.People,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = pluralStringResource(R.plurals.guests_count, attendees.size, attendees.size),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }

            attendees.forEach { guest ->
                val isOrganizer = guest.relationship == AttendeeRelationship.Organizer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = guest.name.trim().firstOrNull()?.uppercase() ?: "?",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = guest.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val email = guest.email
                        val second = when {
                            isOrganizer -> stringResource(R.string.attendee_organizer)
                            email != null && !email.equals(guest.name, ignoreCase = true) -> email
                            else -> null
                        }
                        if (second != null) {
                            Text(
                                text = second,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!isOrganizer) {
                        val (label, color) = when (guest.status) {
                            AttendeeStatus.Accepted -> stringResource(R.string.attendee_accepted) to Color(0xFF2E7D32)
                            AttendeeStatus.Declined -> stringResource(R.string.attendee_declined) to MaterialTheme.colorScheme.error
                            AttendeeStatus.Tentative -> stringResource(R.string.attendee_tentative) to MaterialTheme.colorScheme.tertiary
                            AttendeeStatus.NeedsAction, AttendeeStatus.Unknown ->
                                stringResource(R.string.attendee_pending) to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(text = label, style = MaterialTheme.typography.labelMedium, color = color)
                    }
                }
            }
        }
    }
}

/** "Delete only this event, this and following, or all?" for series; a plain confirm otherwise. */
@Composable
fun DeleteEventDialog(
    isRecurring: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (RecurringWriteScope) -> Unit,
    isException: Boolean = false,
) {
    var selectedScope by remember { mutableStateOf(RecurringWriteScope.ThisEvent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.delete_event)) },
        text = {
            if (isRecurring) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.delete_recurring_message))
                    Spacer(Modifier.height(4.dp))
                    ScopeOption(stringResource(R.string.only_this_event), RecurringWriteScope.ThisEvent, selectedScope) {
                        selectedScope = it
                    }
                    // A detached occurrence has no "following" ones of its own.
                    if (!isException) {
                        ScopeOption(stringResource(R.string.this_and_following), RecurringWriteScope.ThisAndFollowing, selectedScope) {
                            selectedScope = it
                        }
                    }
                    ScopeOption(stringResource(R.string.all_events), RecurringWriteScope.AllEvents, selectedScope) {
                        selectedScope = it
                    }
                }
            } else {
                Text(stringResource(R.string.delete_single_message))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (isRecurring) selectedScope else RecurringWriteScope.AllEvents) },
            ) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ScopeOption(
    label: String,
    scope: RecurringWriteScope,
    selected: RecurringWriteScope,
    onSelect: (RecurringWriteScope) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(scope) },
    ) {
        RadioButton(selected = selected == scope, onClick = { onSelect(scope) })
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun CalendarChoiceDialog(
    title: String,
    calendars: List<DeviceCalendar>,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                calendars.forEach { calendar ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(calendar.id) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(colorFor(calendar.color)),
                        )
                        Column {
                            Text(calendar.displayName, style = MaterialTheme.typography.bodyLarge)
                            if (calendar.accountName.isNotBlank()) {
                                Text(
                                    calendar.accountName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun zoneLabel(zone: ZoneId): String =
    zone.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
        .ifBlank { zone.id.replace('_', ' ') }

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("event", text))
}

private fun openInMaps(context: Context, location: String) {
    try {
        val uri = Uri.parse("geo:0,0?q=" + Uri.encode(location))
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: Exception) {
        try {
            val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(location))
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        } catch (_: Exception) {}
    }
}

/** Opens a link from a description: web, mail, phone or anything the system understands. */
fun openLink(context: Context, url: String) {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
    val action = when (uri.scheme?.lowercase()) {
        "tel" -> Intent.ACTION_DIAL
        "mailto" -> Intent.ACTION_SENDTO
        else -> Intent.ACTION_VIEW
    }
    try {
        context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

private fun shareEventText(context: Context, detail: EventDetail, span: Pair<String, String?>) {
    val text = buildString {
        appendLine(detail.instance.title)
        appendLine(span.first)
        span.second?.let { appendLine(it) }
        if (!detail.instance.location.isNullOrBlank()) {
            appendLine(detail.instance.location)
        }
        val rule = detail.rrule
        if (!rule.isNullOrBlank()) {
            val simple = parseSimpleRecurrence(rule)
            appendLine(
                if (simple != null) {
                    context.getString(R.string.repeats_prefix, recurrenceText(context, simple))
                } else {
                    context.getString(R.string.repeat_custom_summary)
                },
            )
        }
        if (!detail.description.isNullOrBlank()) {
            appendLine()
            appendLine(detail.description)
        }
    }
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, detail.instance.title)
        putExtra(Intent.EXTRA_TEXT, text.trimEnd())
    }
    try {
        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_event)))
    } catch (_: Exception) {}
}
