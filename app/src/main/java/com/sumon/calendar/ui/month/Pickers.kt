package com.sumon.calendar.ui.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_month)) },
        text = {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = (selectedMonth - 1).coerceIn(0, 11),
            )
            LazyColumn(state = listState, modifier = Modifier.height(320.dp)) {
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_year)) },
        text = {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex =
                    (selectedYear - FIRST_YEAR).coerceIn(0, years.lastIndex),
            )
            LazyColumn(state = listState, modifier = Modifier.height(320.dp)) {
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
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val picked = dateState.selectedDateMillis?.let { pickerMillisToLocalDate(it) }
                    if (picked != null) onSelect(picked) else onDismiss()
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        DatePicker(state = dateState)
    }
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
    var members by remember(group.id) { mutableStateOf(group.calendarIds) }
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
                                members = if (calendar.id in members) members - calendar.id else members + calendar.id
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = calendar.id in members,
                            onCheckedChange = { checked ->
                                members = if (checked) members + calendar.id else members - calendar.id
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
