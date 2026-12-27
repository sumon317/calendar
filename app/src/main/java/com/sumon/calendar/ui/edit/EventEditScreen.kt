package com.sumon.calendar.ui.edit

import androidx.compose.foundation.layout.imePadding
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.contacts.ContactLookup
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.domain.AccessLevel
import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.domain.AttendeeRelationship
import com.sumon.calendar.domain.AttendeeStatus
import com.sumon.calendar.domain.AttendeeType
import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.EventForm
import com.sumon.calendar.domain.EventStatus
import com.sumon.calendar.domain.RecurringWriteScope
import com.sumon.calendar.domain.SetTimeReminder
import com.sumon.calendar.domain.parseSimpleRecurrence
import com.sumon.calendar.ui.common.recurrenceText
import com.sumon.calendar.domain.toRRule
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.ColorPickerDialog
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.leadTimeLabel
import com.sumon.calendar.ui.common.pickerMillisToLocalDate
import com.sumon.calendar.ui.common.rememberDateFormatter
import com.sumon.calendar.ui.common.rememberTimeFormatter
import com.sumon.calendar.ui.common.toPickerMillis
import com.sumon.calendar.ui.month.AdaptiveTimePickerDialog
import com.sumon.calendar.ui.month.FIRST_YEAR
import com.sumon.calendar.ui.month.ResponsiveDatePickerDialog
import com.sumon.calendar.ui.month.LAST_YEAR
import com.sumon.calendar.ui.month.scopeLabel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.launch

/** Reminder presets: minutes before, up to three weeks. */
private val REMINDER_PRESETS = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 4320, 5760, 7200, 10080, 20160, 30240)

/**
 * The event editor: every field the provider stores (guests, colour, time
 * zone, availability, visibility, status), a full recurrence picker,
 * reminders at a set time, and a guard against overwriting an event that
 * changed elsewhere while it was open.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EventEditScreen(
    initialForm: EventForm,
    originalForm: EventForm,
    calendars: List<DeviceCalendar>,
    settings: AppSettings,
    is24Hour: Boolean,
    firstDayOfWeek: DayOfWeek,
    onDraftChange: (EventForm) -> Unit,
    onDismiss: () -> Unit,
    onSave: (EventForm, RecurringWriteScope) -> Unit,
    onCheckConflict: suspend (Long, Long) -> Boolean,
) {
    var form by remember { mutableStateOf(initialForm) }
    fun update(next: EventForm) {
        form = next
        onDraftChange(next)
    }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val dateFormatter = rememberDateFormatter()
    val timeFormatter = rememberTimeFormatter(is24Hour)
    val isNew = originalForm.eventId == null || originalForm.eventId <= 0
    val isRecurringSeries = originalForm.isRecurring && !originalForm.isException
    val dirty = form != originalForm
    val defaultDuration = settings.defaultDurationMinutes

    var showStartPicker by rememberSaveable { mutableStateOf(false) }
    var showEndPicker by rememberSaveable { mutableStateOf(false) }
    var showStartTimePicker by rememberSaveable { mutableStateOf(false) }
    var showEndTimePicker by rememberSaveable { mutableStateOf(false) }
    var showCalendarMenu by remember { mutableStateOf(false) }
    var showRecurrence by rememberSaveable { mutableStateOf(false) }
    var showReminderMenu by remember { mutableStateOf(false) }
    var showCustomReminder by rememberSaveable { mutableStateOf(false) }
    var showSetTimeReminder by rememberSaveable { mutableStateOf(false) }
    var showColorPicker by rememberSaveable { mutableStateOf(false) }
    var showTimeZonePicker by rememberSaveable { mutableStateOf(false) }
    var showAddGuest by rememberSaveable { mutableStateOf(false) }
    var showScopeDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<Pair<EventForm, RecurringWriteScope>?>(null) }
    var showConflict by rememberSaveable { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var contactMessage by remember { mutableStateOf<String?>(null) }
    var showMore by rememberSaveable {
        mutableStateOf(
            originalForm.availability != Availability.Busy ||
                originalForm.accessLevel != AccessLevel.Default ||
                originalForm.status != EventStatus.Confirmed,
        )
    }

    // New events open ready to type.
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (isNew && settings.focusTitleOnNewEvent) runCatching { titleFocus.requestFocus() }
    }

    fun requestDismiss() {
        if (dirty) showDiscardDialog = true else onDismiss()
    }
    BackHandler(onBack = ::requestDismiss)

    val startDate = form.startDateTime.toLocalDate()
    val startTime = form.startDateTime.toLocalTime()
    val endDate = form.endDateTime.toLocalDate()
    val endTime = form.endDateTime.toLocalTime()
    val currentRule = form.rrule?.let { parseSimpleRecurrence(it) }
    val customRule = form.rrule != null && currentRule == null
    val calendar = calendars.firstOrNull { it.id == form.calendarId }
    val endInvalid = !form.isAllDay && !form.endDateTime.isAfter(form.startDateTime)

    /** The form as saved: all-day events carry whole days only. */
    fun normalized(): EventForm {
        if (!form.isAllDay) {
            return if (form.endDateTime.isAfter(form.startDateTime)) {
                form
            } else {
                form.copy(endDateTime = form.startDateTime.plusMinutes(defaultDuration.toLong()))
            }
        }
        val start = startDate
        val end = if (endDate.isBefore(start)) start else endDate
        return form.copy(
            title = form.title.trim(),
            startDateTime = start.atStartOfDay(),
            endDateTime = end.atStartOfDay(),
            timezone = "UTC",
        )
    }

    fun save(scopeType: RecurringWriteScope) {
        val built = normalized()
        val eventId = originalForm.eventId
        if (eventId == null || eventId <= 0) {
            onSave(built, scopeType)
            return
        }
        // The stored start when the editor opened; a mismatch means another app changed it.
        val loadedStart = if (originalForm.isAllDay) {
            originalForm.startDateTime.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        } else {
            val zone = runCatching { ZoneId.of(originalForm.timezone) }.getOrDefault(ZoneId.systemDefault())
            originalForm.startDateTime.atZone(zone).toInstant().toEpochMilli()
        }
        checking = true
        scope.launch {
            val conflict = onCheckConflict(eventId, loadedStart)
            checking = false
            if (conflict) {
                pendingSave = built to scopeType
                showConflict = true
            } else {
                onSave(built, scopeType)
            }
        }
    }

    // Contact picker for guests (needs READ_CONTACTS to read the address)
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            scope.launch {
                val contact = ContactLookup.read(context, uri)
                val email = contact?.email
                if (contact == null || email == null) {
                    contactMessage = context.getString(R.string.guest_no_email)
                } else {
                    update(form.copy(attendees = form.attendees + Attendee(name = contact.name.ifBlank { email }, email = email)))
                }
            }
        }
    }
    val contactPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pickContact.launch(null)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(if (isNew) R.string.new_event else R.string.edit_event),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::requestDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            if (isRecurringSeries) showScopeDialog = true else save(RecurringWriteScope.AllEvents)
                        },
                        enabled = form.title.isNotBlank() && !checking,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        if (checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.save))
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = form.title,
                onValueChange = { update(form.copy(title = it)) },
                label = { Text(stringResource(R.string.title_label)) },
                placeholder = { Text(stringResource(R.string.add_title)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocus),
                shape = RoundedCornerShape(12.dp),
            )

            // Calendar
            Box(modifier = Modifier.fillMaxWidth()) {
                EditorRow(
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(colorFor(calendar?.color)),
                        )
                    },
                    title = calendar?.displayName ?: stringResource(R.string.calendar),
                    subtitle = calendar?.accountName?.takeIf { it.isNotBlank() },
                    trailing = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                    onClick = { showCalendarMenu = true },
                )
                val options = buildList {
                    addAll(calendars.filter { it.isEnabled })
                    calendar?.takeIf { current -> current.isEnabled.not() && none { it.id == current.id } }?.let { add(0, it) }
                }
                DropdownMenu(expanded = showCalendarMenu, onDismissRequest = { showCalendarMenu = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(colorFor(option.color)),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(option.displayName, fontWeight = FontWeight.Medium)
                                        if (option.accountName.isNotBlank()) {
                                            Text(option.accountName, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            },
                            onClick = {
                                showCalendarMenu = false
                                update(form.copy(calendarId = option.id))
                            },
                        )
                    }
                }
            }

            // All day
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EditorIcon(Icons.Default.Schedule)
                Text(stringResource(R.string.all_day_switch), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(
                    checked = form.isAllDay,
                    onCheckedChange = { checked ->
                        update(
                            if (checked) {
                                form.copy(
                                    isAllDay = true,
                                    startDateTime = startDate.atStartOfDay(),
                                    endDateTime = (if (endDate.isBefore(startDate)) startDate else endDate).atStartOfDay(),
                                )
                            } else {
                                val start = LocalTime.of(9, 0)
                                form.copy(
                                    isAllDay = false,
                                    startDateTime = LocalDateTime.of(startDate, start),
                                    endDateTime = LocalDateTime.of(
                                        if (endDate.isAfter(startDate)) endDate else startDate,
                                        start.plusMinutes(defaultDuration.toLong()),
                                    ),
                                    timezone = if (form.timezone == "UTC") ZoneId.systemDefault().id else form.timezone,
                                )
                            },
                        )
                    },
                )
            }

            // Start / end
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val compactButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.starts),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 48.dp),
                    )
                    OutlinedButton(
                        onClick = { showStartPicker = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = compactButtonPadding,
                    ) {
                        Text(dateFormatter.format(startDate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!form.isAllDay) {
                        OutlinedButton(
                            onClick = { showStartTimePicker = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = compactButtonPadding,
                        ) {
                            Text(timeFormatter.format(startTime), maxLines = 1, softWrap = false)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.ends),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (endInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 48.dp),
                    )
                    OutlinedButton(
                        onClick = { showEndPicker = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = compactButtonPadding,
                    ) {
                        Text(dateFormatter.format(endDate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!form.isAllDay) {
                        OutlinedButton(
                            onClick = { showEndTimePicker = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = compactButtonPadding,
                        ) {
                            Text(timeFormatter.format(endTime), maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (endInvalid) {
                    Text(
                        text = stringResource(R.string.end_before_start),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 56.dp),
                    )
                }
            }

            // Time zone (timed events only)
            if (!form.isAllDay) {
                EditorRow(
                    icon = { EditorIcon(Icons.Default.Public) },
                    title = zoneLabel(form.timezone),
                    subtitle = stringResource(R.string.time_zone),
                    onClick = { showTimeZonePicker = true },
                )
            }

            // Repeat
            EditorRow(
                icon = { EditorIcon(Icons.Default.Repeat) },
                title = when {
                    currentRule != null -> recurrenceText(LocalContext.current, currentRule)
                        .replaceFirstChar { it.uppercase() }
                    customRule -> stringResource(R.string.repeat_rule_custom)
                    else -> stringResource(R.string.does_not_repeat)
                },
                subtitle = if (form.rrule != null) stringResource(R.string.repeat) else null,
                trailing = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                onClick = { showRecurrence = true },
            )

            // Reminders
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EditorIcon(Icons.Default.Notifications)
                    Text(stringResource(R.string.reminders), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    form.reminders.forEach { minutes ->
                        InputChip(
                            selected = true,
                            onClick = { update(form.copy(reminders = form.reminders - minutes)) },
                            label = { Text(leadTimeLabel(minutes)) },
                            trailingIcon = {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.remove_reminder), modifier = Modifier.size(16.dp))
                            },
                        )
                    }
                    form.setTimeReminders.forEach { rule ->
                        InputChip(
                            selected = true,
                            onClick = { update(form.copy(setTimeReminders = form.setTimeReminders - rule)) },
                            label = { Text(setTimeReminderLabel(rule, is24Hour)) },
                            leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            trailingIcon = {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.remove_reminder), modifier = Modifier.size(16.dp))
                            },
                        )
                    }
                    Box {
                        AssistChip(
                            onClick = { showReminderMenu = true },
                            label = { Text(stringResource(R.string.add_reminder)) },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                        DropdownMenu(expanded = showReminderMenu, onDismissRequest = { showReminderMenu = false }) {
                            REMINDER_PRESETS.filter { it !in form.reminders }.forEach { minutes ->
                                DropdownMenuItem(
                                    text = { Text(leadTimeLabel(minutes)) },
                                    onClick = {
                                        showReminderMenu = false
                                        update(form.copy(reminders = (form.reminders + minutes).sorted()))
                                    },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reminder_custom)) },
                                onClick = {
                                    showReminderMenu = false
                                    showCustomReminder = true
                                },
                            )
                            if (!form.isAllDay) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reminder_set_time)) },
                                    onClick = {
                                        showReminderMenu = false
                                        showSetTimeReminder = true
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Colour
            EditorRow(
                icon = {
                    if (form.color != null) {
                        Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(form.color!!)))
                    } else {
                        EditorIcon(Icons.Default.Palette)
                    }
                },
                title = stringResource(R.string.color),
                subtitle = stringResource(if (form.color == null) R.string.calendar_color else R.string.custom_color),
                trailing = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                onClick = { showColorPicker = true },
            )

            // Guests
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EditorIcon(Icons.Default.People)
                    Text(stringResource(R.string.guests), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showAddGuest = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.add_guest))
                    }
                }
                contactMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                form.attendees.forEach { guest ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = guest.name.take(1).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (guest.relationship == AttendeeRelationship.Organizer) {
                                    "${guest.name} · ${stringResource(R.string.attendee_organizer)}"
                                } else {
                                    guest.name
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val email = guest.email
                            if (!email.isNullOrBlank() && !email.equals(guest.name, ignoreCase = true)) {
                                Text(
                                    text = email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (guest.relationship != AttendeeRelationship.Organizer) {
                            IconButton(onClick = { update(form.copy(attendees = form.attendees - guest)) }) {
                                Icon(Icons.Default.PersonRemove, contentDescription = stringResource(R.string.remove_guest))
                            }
                        }
                    }
                }
            }

            // Location & description
            OutlinedTextField(
                value = form.location,
                onValueChange = { update(form.copy(location = it)) },
                label = { Text(stringResource(R.string.location_label)) },
                placeholder = { Text(stringResource(R.string.add_location)) },
                leadingIcon = { Icon(Icons.Default.Place, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )
            OutlinedTextField(
                value = form.description,
                onValueChange = { update(form.copy(description = it)) },
                label = { Text(stringResource(R.string.description_label)) },
                placeholder = { Text(stringResource(R.string.add_notes)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )

            // Availability / visibility / status
            EditorRow(
                icon = { EditorIcon(Icons.Default.Tune) },
                title = stringResource(R.string.more_options),
                subtitle = "${availabilityLabel(form.availability)} · ${visibilityLabel(form.accessLevel)} · ${statusLabel(form.status)}",
                trailing = {
                    Icon(if (showMore) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                },
                onClick = { showMore = !showMore },
            )
            if (showMore) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 34.dp)) {
                    LabeledChoice(
                        label = stringResource(R.string.availability),
                        options = Availability.entries,
                        selected = form.availability,
                        optionLabel = { availabilityLabel(it) },
                        onSelect = { update(form.copy(availability = it)) },
                    )
                    LabeledChoice(
                        label = stringResource(R.string.visibility),
                        options = AccessLevel.entries,
                        selected = form.accessLevel,
                        optionLabel = { visibilityLabel(it) },
                        onSelect = { update(form.copy(accessLevel = it)) },
                    )
                    LabeledChoice(
                        label = stringResource(R.string.status),
                        options = EventStatus.entries,
                        selected = form.status,
                        optionLabel = { statusLabel(it) },
                        onSelect = { update(form.copy(status = it)) },
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    // ---- Pickers ----
    if (showStartPicker) {
        DatePickerSheet(
            initial = startDate,
            onPick = { picked ->
                showStartPicker = false
                val durationMinutes = java.time.Duration.between(form.startDateTime, form.endDateTime).toMinutes()
                    .takeIf { it > 0 } ?: defaultDuration.toLong()
                update(
                    if (form.isAllDay) {
                        // Keep the number of days the event spans.
                        val span = (endDate.toEpochDay() - startDate.toEpochDay()).coerceAtLeast(0)
                        form.copy(
                            startDateTime = picked.atStartOfDay(),
                            endDateTime = picked.plusDays(span).atStartOfDay(),
                        )
                    } else {
                        // Moving the start moves the end with it, keeping the duration.
                        form.copy(
                            startDateTime = LocalDateTime.of(picked, startTime),
                            endDateTime = LocalDateTime.of(picked, startTime).plusMinutes(durationMinutes),
                        )
                    },
                )
            },
            onDismiss = { showStartPicker = false },
        )
    }
    if (showEndPicker) {
        DatePickerSheet(
            initial = endDate,
            onPick = { picked ->
                showEndPicker = false
                update(
                    form.copy(
                        endDateTime = if (form.isAllDay) picked.atStartOfDay() else LocalDateTime.of(picked, endTime),
                    ),
                )
            },
            onDismiss = { showEndPicker = false },
        )
    }
    if (showStartTimePicker) {
        TimePickerSheet(
            initial = startTime,
            is24Hour = is24Hour,
            onPick = { picked ->
                showStartTimePicker = false
                val durationMinutes = java.time.Duration.between(form.startDateTime, form.endDateTime).toMinutes()
                    .takeIf { it > 0 } ?: defaultDuration.toLong()
                val start = LocalDateTime.of(startDate, picked)
                update(form.copy(startDateTime = start, endDateTime = start.plusMinutes(durationMinutes)))
            },
            onDismiss = { showStartTimePicker = false },
        )
    }
    if (showEndTimePicker) {
        TimePickerSheet(
            initial = endTime,
            is24Hour = is24Hour,
            onPick = { picked ->
                showEndTimePicker = false
                update(form.copy(endDateTime = LocalDateTime.of(endDate, picked)))
            },
            onDismiss = { showEndTimePicker = false },
        )
    }
    if (showRecurrence) {
        RecurrencePickerDialog(
            startDate = startDate,
            initial = currentRule,
            firstDayOfWeek = firstDayOfWeek,
            custom = customRule,
            onDone = { result ->
                showRecurrence = false
                when (result) {
                    RecurrenceResult.KeepCustom -> Unit
                    RecurrenceResult.None -> update(form.copy(rrule = null))
                    is RecurrenceResult.Rule -> update(form.copy(rrule = result.rule.toRRule()))
                }
            },
            onDismiss = { showRecurrence = false },
        )
    }
    if (showCustomReminder) {
        CustomReminderDialog(
            onPick = { minutes ->
                showCustomReminder = false
                update(form.copy(reminders = (form.reminders + minutes).distinct().sorted()))
            },
            onDismiss = { showCustomReminder = false },
        )
    }
    if (showSetTimeReminder) {
        SetTimeReminderDialog(
            initial = null,
            is24Hour = is24Hour,
            onPick = { rule ->
                showSetTimeReminder = false
                update(form.copy(setTimeReminders = (form.setTimeReminders + rule).distinct()))
            },
            onDismiss = { showSetTimeReminder = false },
        )
    }
    if (showColorPicker) {
        ColorPickerDialog(
            title = stringResource(R.string.color),
            current = form.color,
            recent = settings.recentEventColors,
            noneLabel = stringResource(R.string.calendar_color),
            onPickNone = {
                showColorPicker = false
                update(form.copy(color = null))
            },
            onPick = { color ->
                showColorPicker = false
                update(form.copy(color = color))
            },
            onDismiss = { showColorPicker = false },
        )
    }
    if (showTimeZonePicker) {
        TimeZonePickerDialog(
            current = form.timezone,
            onPick = { zone ->
                showTimeZonePicker = false
                // Same wall-clock time, read in the new zone.
                update(form.copy(timezone = zone))
            },
            onDismiss = { showTimeZonePicker = false },
        )
    }
    if (showAddGuest) {
        AddGuestDialog(
            onPickContact = {
                showAddGuest = false
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                    pickContact.launch(null)
                } else {
                    contactPermission.launch(Manifest.permission.READ_CONTACTS)
                }
            },
            onAdd = { name, email ->
                showAddGuest = false
                if (form.attendees.none { it.email.equals(email, ignoreCase = true) }) {
                    update(
                        form.copy(
                            attendees = form.attendees + Attendee(
                                name = name,
                                email = email,
                                status = AttendeeStatus.NeedsAction,
                                relationship = AttendeeRelationship.Attendee,
                                type = AttendeeType.Required,
                            ),
                        ),
                    )
                }
            },
            onDismiss = { showAddGuest = false },
        )
    }
    if (showScopeDialog) {
        ScopeDialog(
            title = stringResource(R.string.save_recurring_title),
            message = stringResource(R.string.save_recurring_message),
            onDismiss = { showScopeDialog = false },
            onSelect = { chosen ->
                showScopeDialog = false
                save(chosen)
            },
        )
    }
    if (showConflict) {
        AlertDialog(
            onDismissRequest = { showConflict = false },
            title = { Text(stringResource(R.string.conflict_title)) },
            text = { Text(stringResource(R.string.conflict_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showConflict = false
                    pendingSave?.let { (formToSave, scopeType) -> onSave(formToSave, scopeType) }
                }) { Text(stringResource(R.string.overwrite)) }
            },
            dismissButton = {
                TextButton(onClick = { showConflict = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.discard_changes)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onDismiss()
                }) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
}

/** Icon / texts row used throughout the editor; tappable when [onClick] is set. */
@Composable
fun EditorRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun EditorIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
}

/** A short label with a row of single-choice chips. */
@Composable
fun <T> LabeledChoice(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                FilterChipLike(text = optionLabel(option), selected = option == selected, onClick = { onSelect(option) })
            }
        }
    }
}

@Composable
private fun FilterChipLike(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
fun availabilityLabel(value: Availability): String = when (value) {
    Availability.Busy -> stringResource(R.string.availability_busy)
    Availability.Free -> stringResource(R.string.availability_free)
    Availability.Tentative -> stringResource(R.string.availability_tentative)
}

@Composable
fun visibilityLabel(value: AccessLevel): String = when (value) {
    AccessLevel.Default -> stringResource(R.string.visibility_default)
    AccessLevel.Public -> stringResource(R.string.visibility_public)
    AccessLevel.Private -> stringResource(R.string.visibility_private)
    AccessLevel.Confidential -> stringResource(R.string.visibility_confidential)
}

@Composable
fun statusLabel(value: EventStatus): String = when (value) {
    EventStatus.Confirmed -> stringResource(R.string.status_confirmed)
    EventStatus.Tentative -> stringResource(R.string.status_tentative)
    EventStatus.Cancelled -> stringResource(R.string.status_cancelled)
}

/** "Only this event / This and following / All events". */
@Composable
fun ScopeDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onSelect: (RecurringWriteScope) -> Unit,
) {
    var chosen by remember { mutableStateOf(RecurringWriteScope.ThisEvent) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(message)
                Spacer(Modifier.height(8.dp))
                RecurringWriteScope.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { chosen = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = chosen == option, onClick = { chosen = option })
                        Spacer(Modifier.width(8.dp))
                        Text(scopeLabel(option))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(chosen) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerSheet(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The provider stores years far outside the picker's default 1900–2100 range.
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toPickerMillis(),
        yearRange = FIRST_YEAR..LAST_YEAR,
    )
    ResponsiveDatePickerDialog(
        state = dateState,
        onConfirm = {
            dateState.selectedDateMillis?.let { onPick(pickerMillisToLocalDate(it)) } ?: onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerSheet(initial: LocalTime, is24Hour: Boolean, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val timeState = androidx.compose.material3.rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = is24Hour,
    )
    AdaptiveTimePickerDialog(
        state = timeState,
        onConfirm = { onPick(LocalTime.of(timeState.hour, timeState.minute)) },
        onDismiss = onDismiss,
    )
}
