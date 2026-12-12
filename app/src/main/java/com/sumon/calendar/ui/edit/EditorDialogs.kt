@file:OptIn(ExperimentalMaterial3Api::class)

package com.sumon.calendar.ui.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.domain.SetTimeReminder
import com.sumon.calendar.ui.common.Formatters
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

private val REMINDER_UNITS = listOf(1, 60, 24 * 60, 7 * 24 * 60)

@Composable
private fun unitName(unitMinutes: Int): String = when (unitMinutes) {
    1 -> stringResource(R.string.unit_minutes)
    60 -> stringResource(R.string.unit_hours)
    24 * 60 -> stringResource(R.string.unit_days)
    else -> stringResource(R.string.unit_weeks)
}

/** A reminder an arbitrary number of minutes, hours, days or weeks before. */
@Composable
fun CustomReminderDialog(
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var amountText by rememberSaveable { mutableStateOf("45") }
    var unit by remember { mutableIntStateOf(1) }
    val amount = amountText.toIntOrNull()?.coerceAtLeast(1)
    // Resolved here: the pill's label lambdas are not composable.
    val unitLabels = REMINDER_UNITS.associateWith { unitName(it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminder_custom)) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }.take(4) },
                    singleLine = true,
                    isError = amount == null,
                    modifier = Modifier.width(110.dp),
                )
                Spacer(Modifier.width(10.dp))
                DropdownPill(
                    text = unitLabels.getValue(unit),
                    options = REMINDER_UNITS,
                    optionLabel = { unitLabels.getValue(it) },
                    onSelect = { unit = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount != null,
                onClick = { amount?.let { onPick(it * unit) } },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** "N days before at HH:mm", e.g. the evening before an all-day event. */
@Composable
fun SetTimeReminderDialog(
    initial: SetTimeReminder?,
    is24Hour: Boolean,
    onPick: (SetTimeReminder) -> Unit,
    onDismiss: () -> Unit,
) {
    var daysText by rememberSaveable { mutableStateOf((initial?.daysBefore ?: 1).toString()) }
    val timeState = rememberTimePickerState(
        initialHour = initial?.atTime?.hour ?: 20,
        initialMinute = initial?.atTime?.minute ?: 0,
        is24Hour = is24Hour,
    )
    val days = daysText.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminder_set_time)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = daysText,
                        onValueChange = { daysText = it.filter { c -> c.isDigit() }.take(2) },
                        singleLine = true,
                        isError = days == null,
                        modifier = Modifier.width(90.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.reminder_days_before))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reminder_time_of_day),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                TimePicker(state = timeState)
            }
        },
        confirmButton = {
            TextButton(
                enabled = days != null,
                onClick = {
                    days?.let { onPick(SetTimeReminder(it, java.time.LocalTime.of(timeState.hour, timeState.minute))) }
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** "1 day before at 20:00" */
@Composable
fun setTimeReminderLabel(rule: SetTimeReminder, is24Hour: Boolean): String = stringResource(
    R.string.reminder_at_time_summary,
    Formatters.minuteOfDayLabel(rule.atTime.hour * 60 + rule.atTime.minute, is24Hour),
    rule.daysBefore,
)

/** Searchable list of the device's time zones with their current offsets. */
@Composable
fun TimeZonePickerDialog(
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val now = remember { LocalDateTime.now() }
    val zones = remember {
        ZoneId.getAvailableZoneIds()
            .filter { it.contains('/') && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
            .sorted()
            .map { ZoneId.of(it) }
    }
    val filtered = remember(query, zones) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            zones
        } else {
            zones.filter { zone ->
                zone.id.lowercase().contains(needle) ||
                    zone.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()).lowercase().contains(needle)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.time_zone)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_time_zone)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(filtered, key = { it.id }) { zone ->
                        val offset = zone.rules.getOffset(now)
                        val offsetText = runCatching {
                            java.time.format.DateTimeFormatter.ofPattern("xxx", Locale.US).format(offset)
                        }.getOrDefault("")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(zone.id) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(zone.id.replace('_', ' '), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "GMT$offsetText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (zone.id == current) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Adds a guest by e-mail, or from the device's contacts. */
@Composable
fun AddGuestDialog(
    onPickContact: () -> Unit,
    onAdd: (name: String, email: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    val valid = email.trim().matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_guest)) },
        text = {
            Column {
                OutlinedButton(onClick = onPickContact, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Contacts, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pick_contact))
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.guest_email)) },
                    singleLine = true,
                    isError = email.isNotBlank() && !valid,
                    supportingText = if (email.isNotBlank() && !valid) {
                        { Text(stringResource(R.string.guest_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.guest_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onAdd(name.trim().ifBlank { email.trim().substringBefore('@') }, email.trim()) },
            ) { Text(stringResource(R.string.add_guest)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The display name of a zone id, for compact rows. */
fun zoneLabel(zoneId: String): String =
    runCatching { ZoneId.of(zoneId).id.replace('_', ' ') }.getOrDefault(zoneId)
