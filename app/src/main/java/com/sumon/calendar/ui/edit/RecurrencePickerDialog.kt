@file:OptIn(ExperimentalMaterial3Api::class)

package com.sumon.calendar.ui.edit

import androidx.compose.runtime.saveable.Saver
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.ui.month.ResponsiveDatePickerDialog
import com.sumon.calendar.domain.RecurrenceEnd
import com.sumon.calendar.domain.RecurrenceFreq
import com.sumon.calendar.domain.SimpleRecurrence
import com.sumon.calendar.domain.nextOccurrences
import com.sumon.calendar.ui.common.ordinalText
import com.sumon.calendar.ui.common.recurrenceText
import com.sumon.calendar.domain.toRRule
import com.sumon.calendar.ui.common.Formatters
import com.sumon.calendar.ui.common.pickerMillisToLocalDate
import com.sumon.calendar.ui.common.toPickerMillis
import java.time.DayOfWeek
import java.time.LocalDate

private const val END_NEVER = 0
private const val END_UNTIL = 1
private const val END_COUNT = 2

/** The position of [date]'s weekday within its month: 1–4, or -1 for the last one. */
fun nthWeekdayOfMonth(date: LocalDate): Int {
    val nth = (date.dayOfMonth - 1) / 7 + 1
    return if (date.plusWeeks(1).month != date.month) -1 else nth.coerceAtMost(4)
}

/** What the repeat picker produced. */
sealed interface RecurrenceResult {
    /** No repetition. */
    data object None : RecurrenceResult

    /** Keep a rule the picker cannot model (never silently drop it). */
    data object KeepCustom : RecurrenceResult

    data class Rule(val rule: SimpleRecurrence) : RecurrenceResult
}

/**
 * The repeat picker: presets, custom intervals, weekdays, monthly by date or
 * by weekday position, end conditions, a live summary and the next dates.
 */
@Composable
fun RecurrencePickerDialog(
    startDate: LocalDate,
    initial: SimpleRecurrence?,
    custom: Boolean,
    firstDayOfWeek: DayOfWeek,
    onDone: (RecurrenceResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var freq by rememberSaveable(
        stateSaver = Saver<RecurrenceFreq?, String>(
            save = { it?.name ?: "" },
            restore = { it.ifEmpty { null }?.let(RecurrenceFreq::valueOf) },
        ),
    ) { mutableStateOf(initial?.freq) }
    // A custom rule stays until the user explicitly clears it.
    var clearedCustom by rememberSaveable { mutableStateOf(false) }
    val keepsCustom = custom && freq == null && !clearedCustom
    var intervalText by rememberSaveable { mutableStateOf((initial?.interval ?: 1).toString()) }
    var byDays by rememberSaveable(
        stateSaver = Saver<Set<DayOfWeek>, IntArray>(
            save = { set -> set.map { it.value }.toIntArray() },
            restore = { arr -> arr.map(DayOfWeek::of).toSet() },
        ),
    ) { mutableStateOf(initial?.byDays?.takeIf { it.isNotEmpty() } ?: setOf(startDate.dayOfWeek)) }
    var monthlyByWeekday by rememberSaveable { mutableStateOf(initial?.freq == RecurrenceFreq.Monthly && initial.monthlyOrdinal != null) }
    var ordinal by rememberSaveable { mutableIntStateOf(initial?.monthlyOrdinal ?: nthWeekdayOfMonth(startDate)) }
    var monthlyWeekday by rememberSaveable(
        stateSaver = Saver<DayOfWeek, Int>(
            save = { it.value },
            restore = { DayOfWeek.of(it) },
        ),
    ) { mutableStateOf(initial?.byDays?.firstOrNull() ?: startDate.dayOfWeek) }
    var endMode by rememberSaveable {
        mutableIntStateOf(
            when (initial?.end) {
                is RecurrenceEnd.Until -> END_UNTIL
                is RecurrenceEnd.Count -> END_COUNT
                else -> END_NEVER
            },
        )
    }
    var untilDate by rememberSaveable(
        stateSaver = Saver<LocalDate, Long>(
            save = { it.toEpochDay() },
            restore = { LocalDate.ofEpochDay(it) },
        ),
    ) { mutableStateOf((initial?.end as? RecurrenceEnd.Until)?.date ?: startDate.plusYears(1)) }
    var countText by rememberSaveable { mutableStateOf(((initial?.end as? RecurrenceEnd.Count)?.times ?: 10).toString()) }
    var showUntilPicker by rememberSaveable { mutableStateOf(false) }

    val rule: SimpleRecurrence? = freq?.let { selected ->
        SimpleRecurrence(
            freq = selected,
            interval = intervalText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            end = when (endMode) {
                END_UNTIL -> RecurrenceEnd.Until(untilDate)
                END_COUNT -> RecurrenceEnd.Count(countText.toIntOrNull()?.coerceAtLeast(1) ?: 1)
                else -> RecurrenceEnd.Never
            },
            byDays = when (selected) {
                RecurrenceFreq.Weekly -> byDays
                RecurrenceFreq.Monthly -> if (monthlyByWeekday) setOf(monthlyWeekday) else emptySet()
                else -> emptySet()
            },
            monthlyOrdinal = if (selected == RecurrenceFreq.Monthly && monthlyByWeekday) ordinal else null,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repeat)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Frequency presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = freq == null,
                        onClick = {
                            if (freq == null) {
                                // Already on "no repeat": for a custom rule this clears it.
                                if (custom) clearedCustom = !clearedCustom
                            } else {
                                freq = null
                            }
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (keepsCustom) R.string.repeat_rule_custom else R.string.repeat_never,
                                ),
                            )
                        },
                    )
                    RecurrenceFreq.entries.forEach { option ->
                        FilterChip(
                            selected = freq == option,
                            onClick = { freq = option },
                            label = { Text(freqLabel(option)) },
                        )
                    }
                }

                if (keepsCustom) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.repeat_custom_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val selected = freq
                if (selected != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { text -> intervalText = text.filter { it.isDigit() }.take(3) },
                            label = { Text(stringResource(R.string.repeat_every)) },
                            singleLine = true,
                            modifier = Modifier.width(120.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(unitLabel(selected), style = MaterialTheme.typography.bodyLarge)
                    }

                    when (selected) {
                        RecurrenceFreq.Weekly -> {
                            Spacer(Modifier.height(12.dp))
                            WeekdayChips(
                                selected = byDays,
                                firstDayOfWeek = firstDayOfWeek,
                                onToggle = { day ->
                                    byDays = when {
                                        day in byDays && byDays.size > 1 -> byDays - day
                                        day in byDays -> byDays
                                        else -> byDays + day
                                    }
                                },
                            )
                        }

                        RecurrenceFreq.Monthly -> {
                            Spacer(Modifier.height(8.dp))
                            RadioLine(
                                selected = !monthlyByWeekday,
                                onSelect = { monthlyByWeekday = false },
                            ) {
                                Text(stringResource(R.string.repeat_monthly_on_day, startDate.dayOfMonth))
                            }
                            RadioLine(
                                selected = monthlyByWeekday,
                                onSelect = { monthlyByWeekday = true },
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.repeat_monthly_on_the))
                                    DropdownPill(
                                        text = ordinalText(context, ordinal),
                                        options = listOf(1, 2, 3, 4, -1),
                                        optionLabel = { ordinalText(context, it) },
                                        onSelect = { ordinal = it },
                                    )
                                    DropdownPill(
                                        text = Formatters.weekdayLong(monthlyWeekday),
                                        options = (0..6).map { firstDayOfWeek.plus(it.toLong()) },
                                        optionLabel = { Formatters.weekdayLong(it) },
                                        onSelect = { monthlyWeekday = it },
                                    )
                                }
                            }
                        }

                        else -> Unit
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.repeat_ends),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    RadioLine(selected = endMode == END_NEVER, onSelect = { endMode = END_NEVER }) {
                        Text(stringResource(R.string.repeat_never))
                    }
                    RadioLine(selected = endMode == END_UNTIL, onSelect = { endMode = END_UNTIL }) {
                        OutlinedButton(
                            onClick = { showUntilPicker = true },
                            enabled = endMode == END_UNTIL,
                        ) {
                            Text(untilDate.format(Formatters.date(java.time.format.FormatStyle.MEDIUM)))
                        }
                    }
                    RadioLine(selected = endMode == END_COUNT, onSelect = { endMode = END_COUNT }) {
                        OutlinedTextField(
                            value = countText,
                            onValueChange = { text -> countText = text.filter { it.isDigit() }.take(4) },
                            singleLine = true,
                            enabled = endMode == END_COUNT,
                            modifier = Modifier.width(96.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.repeat_occurrences))
                    }

                    // Live summary and preview
                    rule?.let { current ->
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = recurrenceText(context, current)
                                        .replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                val upcoming = nextOccurrences(current.toRRule(), startDate, startDate, 4)
                                if (upcoming.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.repeat_next_dates) + ": " +
                                            upcoming.joinToString(" · ") { it.format(Formatters.pattern("d MMM yy")) },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val current = rule
                onDone(
                    when {
                        current != null -> RecurrenceResult.Rule(current)
                        keepsCustom -> RecurrenceResult.KeepCustom
                        else -> RecurrenceResult.None
                    },
                )
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )

    if (showUntilPicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = untilDate.toPickerMillis())
        ResponsiveDatePickerDialog(
            state = dateState,
            onConfirm = {
                dateState.selectedDateMillis?.let { untilDate = pickerMillisToLocalDate(it) }
                showUntilPicker = false
            },
            onDismiss = { showUntilPicker = false },
        )
    }
}

@Composable
fun freqLabel(freq: RecurrenceFreq): String = when (freq) {
    RecurrenceFreq.Daily -> stringResource(R.string.repeat_daily)
    RecurrenceFreq.Weekly -> stringResource(R.string.repeat_weekly)
    RecurrenceFreq.Monthly -> stringResource(R.string.repeat_monthly)
    RecurrenceFreq.Yearly -> stringResource(R.string.repeat_yearly)
}

@Composable
private fun unitLabel(freq: RecurrenceFreq): String = when (freq) {
    RecurrenceFreq.Daily -> stringResource(R.string.unit_days)
    RecurrenceFreq.Weekly -> stringResource(R.string.unit_weeks)
    RecurrenceFreq.Monthly -> stringResource(R.string.unit_months)
    RecurrenceFreq.Yearly -> stringResource(R.string.unit_years)
}

/** Weekday toggles starting on the user's first day of the week. */
@Composable
fun WeekdayChips(
    selected: Set<DayOfWeek>,
    firstDayOfWeek: DayOfWeek,
    onToggle: (DayOfWeek) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (0..6).map { firstDayOfWeek.plus(it.toLong()) }.forEach { day ->
            val isSelected = day in selected
            Surface(
                shape = CircleShape,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .sizeIn(maxWidth = 38.dp, maxHeight = 38.dp)
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .clickable { onToggle(day) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = Formatters.weekdayShort(day).take(1),
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** A radio button followed by arbitrary content; the whole line is tappable. */
@Composable
fun RadioLine(
    selected: Boolean,
    onSelect: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(Modifier.width(4.dp))
        content()
    }
}

/** Compact text button that opens a list of choices. */
@Composable
fun <T> DropdownPill(
    text: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
            Text(text, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.height(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/** The seven weekdays starting from [firstDayOfWeek]. */
fun orderedWeek(firstDayOfWeek: DayOfWeek): List<DayOfWeek> = (0..6).map { firstDayOfWeek.plus(it.toLong()) }
