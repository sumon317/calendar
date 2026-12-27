package com.sumon.calendar.ui.month

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumon.calendar.R
import com.sumon.calendar.data.settings.CalendarGroup
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.domain.RecurringWriteScope
import com.sumon.calendar.ui.agenda.AgendaScreen
import com.sumon.calendar.ui.common.LocalHapticsEnabled
import com.sumon.calendar.ui.common.colorFor
import com.sumon.calendar.ui.common.dayLabel
import com.sumon.calendar.ui.common.predictiveBackSurface
import com.sumon.calendar.ui.common.rememberDateFormatter
import com.sumon.calendar.ui.common.rememberHaptics
import com.sumon.calendar.ui.common.rememberTimeFormatter
import com.sumon.calendar.ui.detail.EventDetailScreen
import com.sumon.calendar.ui.drawer.CalendarDrawer
import com.sumon.calendar.ui.drawer.accountKey
import com.sumon.calendar.ui.edit.EventEditScreen
import com.sumon.calendar.ui.search.SearchScreen
import com.sumon.calendar.ui.timeline.TimelineScreen
import com.sumon.calendar.ui.timeline.dateRangeTitle
import com.sumon.calendar.ui.timeline.weekDaysFor
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.launch
import kotlin.math.abs

/** A drag that still needs the user to say which occurrences it applies to. */
private data class PendingMove(
    val instance: EventInstance,
    val newBeginMillis: Long,
    val newEndMillis: Long,
    /** True when an all-day event was dragged into the hour grid. */
    val convertToTimed: Boolean = false,
    /** Set when dropping an all-day event into the grid: the day and minute it landed on. */
    val timedTarget: Pair<LocalDate, Int>? = null,
)

/** A group being created or edited in the drawer. */
private data class GroupEditorState(val group: CalendarGroup)

/**
 * The calendar: a navigation drawer around the five views, with search, the
 * event details and the editor as full-screen overlays.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val viewSettings by viewModel.viewSettings.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val isFullPage by viewModel.isFullPageCalendar.collectAsStateWithLifecycle()
    val activeDetail by viewModel.activeDetail.collectAsStateWithLifecycle()
    val isSearchOpen by viewModel.isSearchOpen.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val editingForm by viewModel.editingForm.collectAsStateWithLifecycle()
    val originalForm by viewModel.originalForm.collectAsStateWithLifecycle()
    val isEditOpen by viewModel.isEditOpen.collectAsStateWithLifecycle()
    val undoable by viewModel.undoable.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbar.collectAsStateWithLifecycle()
    val groups by viewModel.calendarGroups.collectAsStateWithLifecycle()
    val hiddenAccounts by viewModel.hiddenAccounts.collectAsStateWithLifecycle()
    val hiddenByView by viewModel.hiddenCalendarsByView.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = rememberHaptics()
    val undoLabel = stringResource(R.string.undo)

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.onPermissionResult(results.values.all { it })
    }

    var showJumpToDate by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<PendingMove?>(null) }
    var groupEditor by remember { mutableStateOf<GroupEditorState?>(null) }

    // Instances of the current view, after per-view calendar hiding.
    val instances = remember(state.allInstances, hiddenByView, viewMode) {
        val hidden = hiddenByView[viewMode].orEmpty()
        if (hidden.isEmpty()) state.allInstances else state.allInstances.filterNot { it.calendarId in hidden }
    }

    fun openInstance(instance: EventInstance) {
        viewModel.openEventDetail(instance.eventId, instance.startEpochMillis, instance.endEpochMillis)
    }

    /** Drag result: non-recurring events move right away, series ask first. */
    fun onEventMoved(instance: EventInstance, newBegin: Long, newEnd: Long) {
        if (instance.isRecurring) {
            pendingMove = PendingMove(instance, newBegin, newEnd)
        } else {
            viewModel.rescheduleWithUndo(
                eventId = instance.eventId,
                originalBeginMillis = instance.startEpochMillis,
                newBeginMillis = newBegin,
                newEndMillis = newEnd,
                scope = RecurringWriteScope.AllEvents,
                occurrenceBeginMillis = instance.startEpochMillis,
            )
        }
    }

    LaunchedEffect(undoable) {
        val current = undoable ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = current.label,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.performUndo() else viewModel.clearUndo()
    }
    LaunchedEffect(snackbarMessage) {
        val message = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalHapticsEnabled provides viewSettings.haptics) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    CalendarDrawer(
                        state = state,
                        viewMode = viewMode,
                        switchableViews = viewSettings.switchableViews,
                        multiDayCount = viewSettings.multiDayCount,
                        groups = groups,
                        hiddenAccounts = hiddenAccounts,
                        hiddenInView = hiddenByView[viewMode].orEmpty(),
                        onSelectView = { mode ->
                            viewModel.setViewMode(mode)
                            scope.launch { drawerState.close() }
                        },
                        onJumpToDate = {
                            scope.launch { drawerState.close() }
                            showJumpToDate = true
                        },
                        onToday = {
                            viewModel.goToToday()
                            scope.launch { drawerState.close() }
                        },
                        onFilterAll = {
                            viewModel.filterByCalendar(null)
                            scope.launch { drawerState.close() }
                        },
                        onFilterCalendar = { id ->
                            viewModel.filterByCalendar(id)
                            scope.launch { drawerState.close() }
                        },
                        onFilterGroup = { id ->
                            viewModel.filterByGroup(id)
                            scope.launch { drawerState.close() }
                        },
                        onToggleCalendarEnabled = viewModel::toggleCalendarEnabled,
                        onToggleHiddenInView = { viewModel.toggleCalendarHiddenInView(it, viewMode) },
                        onSetDefaultCalendar = { viewModel.setColorDefaultCalendar(it) },
                        onToggleAccountHidden = viewModel::toggleAccountHidden,
                        onNewGroup = {
                            groupEditor = GroupEditorState(CalendarGroup(viewModel.settings.nextGroupId(), "", emptySet()))
                        },
                        onEditGroup = { groupEditor = GroupEditorState(it) },
                        onManageCalendars = {
                            scope.launch { drawerState.close() }
                            onOpenSettings()
                        },
                        onSyncNow = {
                            viewModel.syncWithGoogle()
                            scope.launch { drawerState.close() }
                        },
                        isSyncing = state.isSyncing,
                        onOpenSettings = {
                            scope.launch { drawerState.close() }
                            onOpenSettings()
                        },
                    )
                },
            ) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (state.hasPermission) {
                            val onToday = state.selectedDay == today && state.month == java.time.YearMonth.from(today)
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                if (!onToday && !viewSettings.showTodayInToolbar) {
                                    ExtendedFloatingActionButton(onClick = viewModel::goToToday) {
                                        Text(stringResource(R.string.today_with_date, today.dayOfMonth))
                                    }
                                }
                                FloatingActionButton(onClick = {
                                    haptics.tick()
                                    viewModel.openCreateEvent(state.selectedDay, null)
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.add_event),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(innerPadding),
                    ) {
                        CalendarTopBar(
                            onToday = state.selectedDay == today,
                            showTodayInToolbar = viewSettings.showTodayInToolbar,
                            isSyncing = state.isSyncing,
                            onMenu = { scope.launch { drawerState.open() } },
                            onTodayClick = viewModel::goToToday,
                            onSearch = viewModel::openSearch,
                            onJumpToDate = { showJumpToDate = true },
                            onRefresh = {
                                viewModel.refresh()
                                viewModel.syncWithGoogle()
                            },
                            onOpenSettings = onOpenSettings,
                        ) {
                            DateTitle(
                                viewMode = viewMode,
                                state = state,
                                today = today,
                                firstDayOfWeek = viewSettings.firstDayOfWeek,
                                multiDayCount = viewSettings.multiDayCount,
                                viewModel = viewModel,
                                onJumpToDate = { showJumpToDate = true },
                            )
                        }

                        if (viewSettings.switchableViews.size > 1) {
                            ViewSwitcher(
                                current = viewMode,
                                views = viewSettings.switchableViews,
                                multiDayCount = viewSettings.multiDayCount,
                                onSelect = viewModel::setViewMode,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }

                        if (!state.hasPermission) {
                            PermissionBanner(
                                onRequestPermission = {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            android.Manifest.permission.READ_CALENDAR,
                                            android.Manifest.permission.WRITE_CALENDAR,
                                        ),
                                    )
                                },
                            )
                        } else {
                            val motion = viewSettings.expressiveMotion
                            AnimatedContent(
                                targetState = viewMode,
                                transitionSpec = {
                                    if (motion) {
                                        // Material 3 Expressive: a springy settle rather than a fixed curve.
                                        val enter = spring<Float>(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        )
                                        (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                                            scaleIn(initialScale = 0.94f, animationSpec = enter))
                                            .togetherWith(
                                                fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                                                    scaleOut(targetScale = 1.03f, animationSpec = spring(stiffness = Spring.StiffnessMedium)),
                                            )
                                            .using(SizeTransform(clip = false) { _, _ -> spring(stiffness = Spring.StiffnessMediumLow) })
                                    } else {
                                        fadeIn(tween(180))
                                            .togetherWith(fadeOut(tween(110)))
                                            .using(SizeTransform(clip = false))
                                    }
                                },
                                contentKey = { it },
                                label = "viewMorph",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) { mode ->
                                when (mode) {
                                    CalendarViewMode.Month -> MonthPane(
                                        state = state,
                                        instances = instances,
                                        today = today,
                                        isFullPage = isFullPage,
                                        viewSettings = viewSettings,
                                        onSelectDay = viewModel::select,
                                        onSelectRange = viewModel::selectRange,
                                        onPreviousMonth = viewModel::previousMonth,
                                        onNextMonth = viewModel::nextMonth,
                                        onToggleFullPage = viewModel::toggleFullPageCalendar,
                                        onWeekNumberClick = { date ->
                                            viewModel.select(date)
                                            viewModel.setViewMode(CalendarViewMode.Week)
                                        },
                                        onEventClick = ::openInstance,
                                        onCreateEvent = { date -> viewModel.openCreateEvent(date, null) },
                                        onOpenSettings = onOpenSettings,
                                    )

                                    CalendarViewMode.Week -> {
                                        val days = weekDaysFor(state.selectedDay, viewSettings.firstDayOfWeek)
                                        val weekNumber = com.sumon.calendar.domain.WeekNumbers.weekNumber(
                                            state.selectedDay,
                                            viewSettings.weekNumbers,
                                            java.util.Locale.getDefault(),
                                            viewSettings.firstDayOfWeek,
                                        )
                                        TimelineScreen(
                                            days = days,
                                            subtitle = weekNumber?.let { stringResource(R.string.week_number, it) },
                                            selectedDay = state.selectedDay,
                                            instances = instances,
                                            settings = viewSettings,
                                            today = today,
                                            onEventClick = ::openInstance,
                                            onTimeSlotClick = { date, time -> viewModel.openCreateEvent(date, time) },
                                            onTimeRangeSelected = { date, start, end ->
                                                viewModel.openCreateEvent(
                                                    presetDate = date,
                                                    presetStartTime = LocalTime.of(start / 60, start % 60),
                                                    presetEndDate = date,
                                                    presetEndTime = LocalTime.of(end / 60, end % 60),
                                                )
                                            },
                                            onSelectDay = viewModel::select,
                                            onPrevious = viewModel::previousWeek,
                                            onNext = viewModel::nextWeek,
                                            onEventMoved = ::onEventMoved,
                                            onAllDayMoved = { instance, dayShift ->
                                                val shift = dayShift * 86_400_000L
                                                onEventMoved(instance, instance.startEpochMillis + shift, instance.endEpochMillis + shift)
                                            },
                                            onAllDayToTimed = { instance, date, minute ->
                                                if (instance.isRecurring) {
                                                    pendingMove = PendingMove(instance, 0L, 0L, convertToTimed = true, timedTarget = date to minute)
                                                } else {
                                                    viewModel.convertAllDayToTimed(instance, date, minute)
                                                }
                                            },
                                        )
                                    }

                                    CalendarViewMode.MultiDay -> {
                                        val days = (0 until viewSettings.multiDayCount).map { state.selectedDay.plusDays(it.toLong()) }
                                        TimelineScreen(
                                            days = days,
                                            subtitle = null,
                                            selectedDay = state.selectedDay,
                                            instances = instances,
                                            settings = viewSettings,
                                            today = today,
                                            onEventClick = ::openInstance,
                                            onTimeSlotClick = { date, time -> viewModel.openCreateEvent(date, time) },
                                            onTimeRangeSelected = { date, start, end ->
                                                viewModel.openCreateEvent(
                                                    presetDate = date,
                                                    presetStartTime = LocalTime.of(start / 60, start % 60),
                                                    presetEndDate = date,
                                                    presetEndTime = LocalTime.of(end / 60, end % 60),
                                                )
                                            },
                                            onSelectDay = viewModel::select,
                                            onPrevious = viewModel::previousMultiDay,
                                            onNext = viewModel::nextMultiDay,
                                            onEventMoved = ::onEventMoved,
                                            onAllDayMoved = { instance, dayShift ->
                                                val shift = dayShift * 86_400_000L
                                                onEventMoved(instance, instance.startEpochMillis + shift, instance.endEpochMillis + shift)
                                            },
                                            onAllDayToTimed = { instance, date, minute ->
                                                if (instance.isRecurring) {
                                                    pendingMove = PendingMove(instance, 0L, 0L, convertToTimed = true, timedTarget = date to minute)
                                                } else {
                                                    viewModel.convertAllDayToTimed(instance, date, minute)
                                                }
                                            },
                                        )
                                    }

                                    CalendarViewMode.Day -> TimelineScreen(
                                        days = listOf(state.selectedDay),
                                        subtitle = state.selectedDay.format(rememberDateFormatter()),
                                        selectedDay = state.selectedDay,
                                        instances = instances,
                                        settings = viewSettings,
                                        today = today,
                                        onEventClick = ::openInstance,
                                        onTimeSlotClick = { date, time -> viewModel.openCreateEvent(date, time) },
                                        onTimeRangeSelected = { date, start, end ->
                                            viewModel.openCreateEvent(
                                                presetDate = date,
                                                presetStartTime = LocalTime.of(start / 60, start % 60),
                                                presetEndDate = date,
                                                presetEndTime = LocalTime.of(end / 60, end % 60),
                                            )
                                        },
                                        onSelectDay = viewModel::select,
                                        onPrevious = viewModel::previousDay,
                                        onNext = viewModel::nextDay,
                                        onEventMoved = ::onEventMoved,
                                        onAllDayMoved = { instance, dayShift ->
                                            val shift = dayShift * 86_400_000L
                                            onEventMoved(instance, instance.startEpochMillis + shift, instance.endEpochMillis + shift)
                                        },
                                        onAllDayToTimed = { instance, date, minute ->
                                            if (instance.isRecurring) {
                                                pendingMove = PendingMove(instance, 0L, 0L, convertToTimed = true, timedTarget = date to minute)
                                            } else {
                                                viewModel.convertAllDayToTimed(instance, date, minute)
                                            }
                                        },
                                    )

                                    CalendarViewMode.Agenda -> {
                                        // "Always show today": the agenda opens on today whichever day is selected.
                                        LaunchedEffect(viewSettings.agendaAlwaysToday, state.selectedDay) {
                                            val anchor = if (viewSettings.agendaAlwaysToday) today else state.selectedDay
                                            viewModel.setAgendaAnchor(anchor)
                                        }
                                        AgendaScreen(
                                            instances = instances,
                                            windowStart = state.agendaStart,
                                            today = today,
                                            is24Hour = viewSettings.is24Hour,
                                            dimPast = viewSettings.dimPastEvents,
                                            onEventClick = ::openInstance,
                                            onDayClick = { date ->
                                                viewModel.select(date)
                                                viewModel.setViewMode(CalendarViewMode.Day)
                                            },
                                            onLoadEarlier = { viewModel.extendAgendaBack() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- Full-screen overlays, topmost last ----
        if (isSearchOpen) {
            OverlaySurface(onBack = viewModel::closeSearch) {
                SearchScreen(
                    query = searchQuery,
                    results = searchResults,
                    is24Hour = viewSettings.is24Hour,
                    onQueryChanged = viewModel::onSearchQueryChanged,
                    onEventClick = ::openInstance,
                    onDeleteSelected = viewModel::deleteSearchResults,
                    onBack = viewModel::closeSearch,
                )
            }
        }
        val detail = activeDetail
        if (detail != null) {
            OverlaySurface(onBack = viewModel::closeEventDetail) {
                EventDetailScreen(
                    detail = detail,
                    calendars = state.calendars,
                    is24Hour = viewSettings.is24Hour,
                    onBack = viewModel::closeEventDetail,
                    onEdit = { viewModel.openEditEvent(detail) },
                    onDelete = { scopeType ->
                        viewModel.deleteEventScoped(
                            detail.instance.eventId,
                            scopeType,
                            detail.instance.startEpochMillis,
                        )
                    },
                    onDuplicate = { viewModel.duplicateEvent(detail.instance.eventId) },
                    onMoveToCalendar = { viewModel.moveEventToCalendar(detail.instance.eventId, it) },
                    onCopyToCalendar = { viewModel.copyEventToCalendar(detail.instance.eventId, it) },
                    onReply = { status ->
                        viewModel.setSelfAttendeeStatus(
                            detail.instance.eventId,
                            status,
                            detail.instance.startEpochMillis,
                            detail.instance.endEpochMillis,
                        )
                    },
                    onShareIcs = { file -> viewModel.shareIcsFile(file) },
                    buildIcs = { viewModel.shareEventIcs(detail.instance.eventId, detail.instance.startEpochMillis) },
                )
            }
        }
        val form = editingForm
        if (isEditOpen && form != null) {
            OverlaySurface(onBack = viewModel::closeEditEvent) {
                EventEditScreen(
                    initialForm = form,
                    originalForm = originalForm ?: form,
                    calendars = state.calendars,
                    settings = viewModel.settings,
                    is24Hour = viewSettings.is24Hour,
                    firstDayOfWeek = viewSettings.firstDayOfWeek,
                    onDraftChange = viewModel::updateDraft,
                    onDismiss = viewModel::closeEditEvent,
                    onSave = { updated, scopeType -> viewModel.saveEventForm(updated, scopeType) },
                    onCheckConflict = { eventId, loadedDtStart -> viewModel.hasExternalChange(eventId, loadedDtStart) },
                )
            }
        }
    }

    if (showJumpToDate) {
        JumpToDateDialog(
            initial = state.selectedDay,
            onSelect = { date ->
                showJumpToDate = false
                viewModel.jumpToDate(date)
            },
            onDismiss = { showJumpToDate = false },
        )
    }

    pendingMove?.let { move ->
        MoveScopeDialog(
            convertToTimed = move.convertToTimed,
            onDismiss = { pendingMove = null },
            onSelect = { scopeType ->
                pendingMove = null
                val instance = move.instance
                if (move.convertToTimed) {
                    val target = move.timedTarget ?: return@MoveScopeDialog
                    viewModel.convertAllDayToTimed(instance, target.first, target.second, scopeType)
                } else {
                    viewModel.rescheduleWithUndo(
                        eventId = instance.eventId,
                        originalBeginMillis = instance.startEpochMillis,
                        newBeginMillis = move.newBeginMillis,
                        newEndMillis = move.newEndMillis,
                        scope = scopeType,
                        occurrenceBeginMillis = instance.startEpochMillis,
                    )
                }
            },
        )
    }

    groupEditor?.let { editor ->
        GroupEditorDialog(
            group = editor.group,
            calendars = state.calendars,
            onSave = { group ->
                groupEditor = null
                if (group == null) viewModel.deleteGroup(editor.group.id) else viewModel.saveGroup(group)
            },
            onDismiss = { groupEditor = null },
        )
    }
}

/** Full-screen overlay that shrinks during the predictive back gesture. */
@Composable
private fun OverlaySurface(onBack: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .predictiveBackSurface(enabled = true, onBack = onBack)
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
    }
}

@Composable
private fun DateTitle(
    viewMode: CalendarViewMode,
    state: CalendarUiState,
    today: LocalDate,
    firstDayOfWeek: java.time.DayOfWeek,
    multiDayCount: Int,
    viewModel: CalendarViewModel,
    onJumpToDate: () -> Unit,
) {
    val haptics = rememberHaptics()
    var pickingMonth by remember { mutableStateOf(false) }
    var pickingYear by remember { mutableStateOf(false) }

    when (viewMode) {
        CalendarViewMode.Month -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.month.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        haptics.tick()
                        pickingMonth = true
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            Text(
                text = state.month.year.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        haptics.tick()
                        pickingYear = true
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        CalendarViewMode.Week -> {
            val days = weekDaysFor(state.selectedDay, firstDayOfWeek)
            SimpleTitle(dateRangeTitle(days.first(), days.last()), onJumpToDate)
        }

        CalendarViewMode.MultiDay -> {
            val last = state.selectedDay.plusDays((multiDayCount - 1).toLong())
            SimpleTitle(dateRangeTitle(state.selectedDay, last), onJumpToDate)
        }

        CalendarViewMode.Day -> SimpleTitle(dayLabel(state.selectedDay, today), onJumpToDate)

        CalendarViewMode.Agenda -> SimpleTitle(stringResource(R.string.view_agenda), onJumpToDate)
    }

    if (pickingMonth) {
        MonthPickerDialog(
            selectedMonth = state.month.monthValue,
            onSelect = { month ->
                viewModel.selectMonth(month)
                pickingMonth = false
            },
            onDismiss = { pickingMonth = false },
        )
    }
    if (pickingYear) {
        YearPickerDialog(
            selectedYear = state.month.year,
            onSelect = { year ->
                viewModel.selectYear(year)
                pickingYear = false
            },
            onDismiss = { pickingYear = false },
        )
    }
}

@Composable
private fun SimpleTitle(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** "Only this event / This and following / All events" for dragging a series. */
@Composable
private fun MoveScopeDialog(
    convertToTimed: Boolean,
    onDismiss: () -> Unit,
    onSelect: (RecurringWriteScope) -> Unit,
) {
    var selected by remember { mutableStateOf(RecurringWriteScope.ThisEvent) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_recurring_title)) },
        text = {
            Column {
                Text(stringResource(R.string.move_recurring_message))
                Spacer(Modifier.height(8.dp))
                val options = buildList {
                    add(RecurringWriteScope.ThisEvent)
                    if (!convertToTimed) add(RecurringWriteScope.ThisAndFollowing)
                    add(RecurringWriteScope.AllEvents)
                }
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == option, onClick = { selected = option })
                        Spacer(Modifier.width(8.dp))
                        Text(scopeLabel(option))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(selected) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
fun scopeLabel(scope: RecurringWriteScope): String = when (scope) {
    RecurringWriteScope.ThisEvent -> stringResource(R.string.only_this_event)
    RecurringWriteScope.ThisAndFollowing -> stringResource(R.string.this_and_following)
    RecurringWriteScope.AllEvents -> stringResource(R.string.all_events)
}
