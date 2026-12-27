package com.sumon.calendar.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.settings.CalendarGroup
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.ui.month.CalendarUiState

/** Identity of an account in the drawer; hidden accounts are stored under this key. */
fun accountKey(accountName: String, accountType: String): String = "$accountName|$accountType"

private fun CalendarViewMode.icon(): ImageVector = when (this) {
    CalendarViewMode.Month -> Icons.Default.ViewModule
    CalendarViewMode.Week -> Icons.Default.ViewWeek
    CalendarViewMode.MultiDay -> Icons.Default.Layers
    CalendarViewMode.Day -> Icons.Default.ViewDay
    CalendarViewMode.Agenda -> Icons.Default.ViewAgenda
}

@Composable
private fun CalendarViewMode.label(multiDayCount: Int): String = when (this) {
    CalendarViewMode.Month -> stringResource(R.string.view_month)
    CalendarViewMode.Week -> stringResource(R.string.view_week)
    CalendarViewMode.MultiDay -> stringResource(R.string.view_multi_day, multiDayCount)
    CalendarViewMode.Day -> stringResource(R.string.view_day)
    CalendarViewMode.Agenda -> stringResource(R.string.view_agenda)
}

/**
 * The navigation drawer: views, jump to date, and the calendar list with
 * accounts, groups, per-view hiding and enable switches.
 */
@Composable
fun CalendarDrawer(
    state: CalendarUiState,
    viewMode: CalendarViewMode,
    switchableViews: List<CalendarViewMode>,
    multiDayCount: Int,
    groups: Map<Long, CalendarGroup>,
    hiddenAccounts: Set<String>,
    hiddenInView: Set<Long>,
    onSelectView: (CalendarViewMode) -> Unit,
    onJumpToDate: () -> Unit,
    onToday: () -> Unit,
    onFilterAll: () -> Unit,
    onFilterCalendar: (Long) -> Unit,
    onFilterGroup: (Long) -> Unit,
    onToggleCalendarEnabled: (Long, Boolean) -> Unit,
    onToggleHiddenInView: (Long) -> Unit,
    onSetDefaultCalendar: (Long) -> Unit,
    onToggleAccountHidden: (String) -> Unit,
    onNewGroup: () -> Unit,
    onEditGroup: (CalendarGroup) -> Unit,
    onManageCalendars: () -> Unit,
    onSyncNow: () -> Unit,
    isSyncing: Boolean,
    onOpenSettings: () -> Unit,
) {
    var showHiddenAccounts by rememberSaveable { mutableStateOf(false) }
    val isGoogle = state.calendars.any { it.accountType == "com.google" }

    val maxDrawerWidth = (LocalConfiguration.current.screenWidthDp * 0.85f).dp.coerceAtMost(320.dp)
    ModalDrawerSheet(modifier = Modifier.widthIn(max = maxDrawerWidth)) {
        LazyColumn(
            modifier = Modifier.fillMaxHeight(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
        ) {
            item("title") {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                )
            }

            item("views-header") { DrawerSectionLabel(stringResource(R.string.drawer_views)) }

            items(switchableViews, key = { "view-${it.name}" }) { mode ->
                NavigationDrawerItem(
                    label = { Text(mode.label(multiDayCount)) },
                    icon = { Icon(mode.icon(), contentDescription = null) },
                    selected = mode == viewMode,
                    onClick = { onSelectView(mode) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }

            item("jump") {
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.jump_to_date)) },
                    icon = { Icon(Icons.AutoMirrored.Filled.EventNote, contentDescription = null) },
                    selected = false,
                    onClick = onJumpToDate,
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.today)) },
                    icon = { Icon(Icons.Default.Today, contentDescription = null) },
                    selected = false,
                    onClick = onToday,
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }

            item("calendars-header") { DrawerSectionLabel(stringResource(R.string.drawer_calendars)) }

            item("all") {
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.drawer_all_calendars)) },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    badge = if (state.selectedCalendarId == null && state.selectedGroupId == null) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    selected = state.selectedCalendarId == null && state.selectedGroupId == null,
                    onClick = onFilterAll,
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }

            // Calendar groups
            items(groups.values.sortedBy { it.name.lowercase() }, key = { "group-${it.id}" }) { group ->
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = stringResource(R.string.calendars_enabled_count, group.calendarIds.size, state.calendars.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                    badge = {
                        IconButton(onClick = { onEditGroup(group) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.drawer_edit_groups))
                        }
                    },
                    selected = state.selectedGroupId == group.id,
                    onClick = { onFilterGroup(group.id) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }

            item("new-group") {
                TextButton(
                    onClick = onNewGroup,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.drawer_add_group))
                }
            }

            // Calendars grouped by account
            val visible = state.calendars.filter { accountKey(it.accountName, it.accountType) !in hiddenAccounts }
            val hidden = state.calendars.filter { accountKey(it.accountName, it.accountType) in hiddenAccounts }
            val accounts = visible.map { it.accountName to it.accountType }.distinct()

            accounts.forEach { (name, type) ->
                val key = accountKey(name, type)
                item("account-$key") {
                    AccountHeader(
                        accountName = name,
                        accountType = type,
                        onHide = { onToggleAccountHidden(key) },
                    )
                }
                items(visible.filter { it.accountName == name && it.accountType == type }, key = { "cal-${it.id}" }) { calendar ->
                    CalendarRow(
                        calendar = calendar,
                        selected = state.selectedCalendarId == calendar.id,
                        hiddenInView = calendar.id in hiddenInView,
                        onClick = { onFilterCalendar(calendar.id) },
                        onToggleEnabled = { onToggleCalendarEnabled(calendar.id, it) },
                        onToggleHiddenInView = { onToggleHiddenInView(calendar.id) },
                        onSetDefault = { onSetDefaultCalendar(calendar.id) },
                    )
                }
            }

            if (hidden.isNotEmpty()) {
                item("hidden-toggle") {
                    TextButton(
                        onClick = { showHiddenAccounts = !showHiddenAccounts },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Icon(
                            imageVector = if (showHiddenAccounts) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (showHiddenAccounts) {
                                stringResource(R.string.show_less)
                            } else {
                                stringResource(R.string.drawer_hidden_accounts)
                            },
                        )
                    }
                }
                if (showHiddenAccounts) {
                    items(hidden, key = { "hidden-${it.id}" }) { calendar ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 28.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CalendarRow(
                                calendar = calendar,
                                selected = false,
                                hiddenInView = false,
                                onClick = {},
                                onToggleEnabled = { onToggleCalendarEnabled(calendar.id, it) },
                                onToggleHiddenInView = {},
                                onSetDefault = {},
                                modifier = Modifier.weight(1f),
                                compact = true,
                            )
                            IconButton(onClick = { onToggleAccountHidden(accountKey(calendar.accountName, calendar.accountType)) }) {
                                Icon(
                                    Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        R.string.drawer_show_account,
                                        accountLabel(calendar.accountName, calendar.accountType),
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            item("manage") {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 28.dp))
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.manage_calendars)) },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    selected = false,
                    onClick = onManageCalendars,
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                if (isGoogle) {
                    NavigationDrawerItem(
                        label = { Text(stringResource(R.string.google_sync_now)) },
                        icon = { Icon(Icons.Default.Sync, contentDescription = null) },
                        selected = false,
                        onClick = onSyncNow,
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                    )
                }
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.settings)) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    selected = false,
                    onClick = onOpenSettings,
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun accountLabel(name: String, type: String): String = when {
    type == "com.google" -> name.ifBlank { "Google" }
    name.isBlank() || type == "com.sumon.calendar" || type == android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL ->
        stringResource(R.string.settings_local_account)
    else -> "$name · $type"
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun AccountHeader(accountName: String, accountType: String, onHide: () -> Unit) {
    val label = accountLabel(accountName, accountType)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onHide, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.VisibilityOff,
                contentDescription = stringResource(R.string.drawer_hide_account, label),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One calendar: colour dot, name, enable switch and an overflow menu. */
@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    selected: Boolean,
    hiddenInView: Boolean,
    onClick: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleHiddenInView: () -> Unit,
    onSetDefault: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val dimmed = !calendar.isEnabled || compact

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 1.dp, bottom = 1.dp)
            .clip(MaterialTheme.shapes.large)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(calendar.color).let { if (dimmed) it.copy(alpha = 0.4f) else it }),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (dimmed) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hiddenInView) {
                Text(
                    text = stringResource(R.string.hide_in_this_view),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.calendar_options),
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (hiddenInView) R.string.show_in_this_view else R.string.hide_in_this_view,
                            ),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onToggleHiddenInView()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.set_as_default)) },
                    onClick = {
                        menuOpen = false
                        onSetDefault()
                    },
                )
            }
        }
        Checkbox(
            checked = calendar.isEnabled,
            onCheckedChange = onToggleEnabled,
            modifier = Modifier.size(36.dp),
        )
    }
}
