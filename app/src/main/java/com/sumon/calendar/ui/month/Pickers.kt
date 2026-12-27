package com.sumon.calendar.ui.month

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.settings.CalendarGroup
import com.sumon.calendar.ui.common.pickerMillisToLocalDate
import com.sumon.calendar.ui.common.toPickerMillis
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Scroll-and-tap month chooser, showing the twelve months of the currently
 * displayed year. Opens pre-scrolled to [selectedMonth] (1–12).
 */
@Composable
fun MonthPickerDialog(
    selectedMonth: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val monthNames = remember {
        Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.getDefault()) }
    }
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.45f).dp.coerceIn(160.dp, 320.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_month)) },
        text = {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = (selectedMonth - 1).coerceIn(0, 11),
            )
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = maxListHeight)) {
                itemsIndexed(monthNames) { index, name ->
                    SelectRow(
                        label = name,
                        isSelected = index + 1 == selectedMonth,
                        onClick = { onSelect(index + 1) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Years the pickers and views span. */
const val FIRST_YEAR = 1600
const val LAST_YEAR = 2399

/**
 * Scroll-and-tap year chooser spanning [FIRST_YEAR]–[LAST_YEAR], opened
 * pre-scrolled to [selectedYear].
 */
@Composable
fun YearPickerDialog(
    selectedYear: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val years = remember { (FIRST_YEAR..LAST_YEAR).toList() }
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.45f).dp.coerceIn(160.dp, 320.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_year)) },
        text = {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex =
                    (selectedYear - FIRST_YEAR).coerceIn(0, years.lastIndex),
            )
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = maxListHeight)) {
                items(years) { year ->
                    SelectRow(
                        label = year.toString(),
                        isSelected = year == selectedYear,
                        onClick = { onSelect(year) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Free date jump: a Material date picker seeded with [initial]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JumpToDateDialog(
    initial: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    // The provider stores years far outside the default 1900–2100 range.
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toPickerMillis(),
        yearRange = FIRST_YEAR..LAST_YEAR,
    )
    ResponsiveDatePickerDialog(
        state = dateState,
        onConfirm = {
            val picked = dateState.selectedDateMillis?.let { pickerMillisToLocalDate(it) }
            if (picked != null) onSelect(picked) else onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** DatePickerDialog wrapped in a scrollable container so it remains usable in landscape. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResponsiveDatePickerDialog(
    state: DatePickerState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        BoxWithConstraints {
            if (maxWidth < 328.dp) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Box(modifier = Modifier.width(328.dp)) {
                        DatePicker(state = state)
                    }
                }
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DatePicker(state = state)
                }
            }
        }
    }
}

/**
 * Time picker dialog that automatically defaults to compact keyboard input on short/landscape
 * screens and lets the user toggle between dial and keyboard input without clipping.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveTimePickerDialog(
    state: TimePickerState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
    confirmLabel: String = stringResource(R.string.ok),
    confirmEnabled: Boolean = true,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val isShortScreen = LocalConfiguration.current.screenHeightDp < 540
    var useInput by rememberSaveable { mutableStateOf(isShortScreen) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title ?: stringResource(R.string.reminder_time_of_day),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { useInput = !useInput }) {
                    Icon(
                        imageVector = if (useInput) Icons.Default.AccessTime else Icons.Default.Keyboard,
                        contentDescription = stringResource(
                            if (useInput) R.string.switch_to_clock_input else R.string.switch_to_text_input,
                        ),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                extraContent?.invoke()
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    if (useInput) {
                        TimeInput(state = state)
                    } else {
                        TimePicker(state = state)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun SelectRow(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/**
 * Creates or edits a calendar group: a name plus the calendars it contains.
 * [onSave] receives null to delete the group.
 */
@Composable
fun GroupEditorDialog(
    group: CalendarGroup,
    calendars: List<DeviceCalendar>,
    onSave: (CalendarGroup?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(group.id) { mutableStateOf(group.name) }
    var memberIds by rememberSaveable(group.id) { mutableStateOf(group.calendarIds.toLongArray()) }
    val members = memberIds.toSet()
    val isNew = group.name.isBlank() && group.calendarIds.isEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (isNew) R.string.drawer_add_group else R.string.drawer_edit_groups))
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.group_name)) },
                    singleLine = true,
                    isError = name.isBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.group_members),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                calendars.forEach { calendar ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                memberIds = (if (calendar.id in members) members - calendar.id else members + calendar.id).toLongArray()
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = calendar.id in members,
                            onCheckedChange = { checked ->
                                memberIds = (if (checked) members + calendar.id else members - calendar.id).toLongArray()
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(calendar.displayName, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && members.isNotEmpty(),
                onClick = { onSave(group.copy(name = name.trim(), calendarIds = members)) },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) {
                    TextButton(onClick = { onSave(null) }) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
