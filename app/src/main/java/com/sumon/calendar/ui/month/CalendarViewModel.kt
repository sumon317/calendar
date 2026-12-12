package com.sumon.calendar.ui.month

import android.accounts.Account
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumon.calendar.R
import com.sumon.calendar.data.DeviceCalendar
import com.sumon.calendar.data.Event
import com.sumon.calendar.data.ImportPreview
import com.sumon.calendar.data.LocalCalendarRepository
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.CalendarDefaults
import com.sumon.calendar.data.settings.CalendarGroup
import com.sumon.calendar.data.settings.CalendarNotificationSettings
import com.sumon.calendar.data.settings.FontChoice
import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.domain.AttendeeStatus
import com.sumon.calendar.domain.CalendarSource
import com.sumon.calendar.domain.CalendarViewMode
import com.sumon.calendar.domain.EventDetail
import com.sumon.calendar.domain.EventForm
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.domain.RecurringWriteScope
import com.sumon.calendar.domain.ReminderMethod
import com.sumon.calendar.ui.common.ViewSettings
import com.sumon.calendar.ui.theme.ColorPalettePreset
import com.sumon.calendar.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Top-level destinations of the single-activity app. */
enum class AppScreen {
    Calendar,
    Settings,
    Setup,
    Licenses,
    ImportReview,
    Widgets,
    CrashLog,
}

/** A reversible change; the snackbar offers it for a few seconds. */
data class Undoable(
    val label: String,
    val perform: suspend () -> Unit,
)

/** Files picked, shared or opened for the .ics review/import flow. */
data class IcsReview(
    val files: List<IcsFile>,
) {
    /** All files as one stream; the parser simply collects every VEVENT it meets. */
    val content: String get() = files.joinToString("\n") { it.content }

    /** The name to show: the single file's, or how many were opened. */
    fun displayName(manyLabel: String): String =
        if (files.size == 1) files.first().name.orEmpty().ifBlank { "calendar.ics" } else manyLabel
}

data class IcsFile(
    val content: String,
    val name: String?,
)

class CalendarViewModel(
    val repository: LocalCalendarRepository,
    private val appContext: Context? = null,
) : ViewModel() {

    val settings = AppSettings(appContext ?: emptyContext)

    private val month = MutableStateFlow(YearMonth.now())
    private val selectedDay = MutableStateFlow(LocalDate.now())
    private val selectedRange = MutableStateFlow<Pair<LocalDate, LocalDate>?>(null)
    private val agendaStart = MutableStateFlow(LocalDate.now())
    private val hasPermission = MutableStateFlow(repository.hasPermissions())
    private val selectedCalendarId = MutableStateFlow<Long?>(null)
    private val selectedGroupId = MutableStateFlow<Long?>(null)
    private val refreshTrigger = MutableStateFlow(0L)

    private val _viewMode = MutableStateFlow(initialViewMode())
    val viewMode: StateFlow<CalendarViewMode> = _viewMode.asStateFlow()

    private val _isFullPageCalendar = MutableStateFlow(false)
    val isFullPageCalendar: StateFlow<Boolean> = _isFullPageCalendar.asStateFlow()

    private val _themeMode = MutableStateFlow(settings.themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _colorPalette = MutableStateFlow(settings.colorPalette)
    val colorPalette: StateFlow<ColorPalettePreset> = _colorPalette.asStateFlow()

    private val _font = MutableStateFlow(settings.font)
    val font: StateFlow<FontChoice> = _font.asStateFlow()

    /** Re-evaluated whenever any setting changes (and once at start). */
    val viewSettings: StateFlow<ViewSettings> = settings.observe {
        ViewSettings.from(this, repository.isSystem24HourFormat())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ViewSettings.from(settings, repository.isSystem24HourFormat()))

    val calendarGroups: StateFlow<Map<Long, CalendarGroup>> = settings.observe { calendarGroups }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val hiddenAccounts: StateFlow<Set<String>> = settings.observe { hiddenAccounts }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val hiddenCalendarsByView: StateFlow<Map<CalendarViewMode, Set<Long>>> = settings.observe { hiddenCalendarsByView }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _activeDetail = MutableStateFlow<EventDetail?>(null)
    val activeDetail: StateFlow<EventDetail?> = _activeDetail.asStateFlow()

    private val _isSearchOpen = MutableStateFlow(false)
    val isSearchOpen: StateFlow<Boolean> = _isSearchOpen.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<EventInstance>>(emptyList())
    val searchResults: StateFlow<List<EventInstance>> = _searchResults.asStateFlow()

    private val _isEditOpen = MutableStateFlow(false)

    /** How many events were saved in this process; lets an inserting caller learn that something was stored. */
    private val _savedCount = MutableStateFlow(0)
    val savedCount: StateFlow<Int> = _savedCount.asStateFlow()
    val isEditOpen: StateFlow<Boolean> = _isEditOpen.asStateFlow()

    private val _editingForm = MutableStateFlow<EventForm?>(null)
    val editingForm: StateFlow<EventForm?> = _editingForm.asStateFlow()

    /** The form as it was opened, to detect unsaved edits and external changes. */
    private val _originalForm = MutableStateFlow<EventForm?>(null)
    val originalForm: StateFlow<EventForm?> = _originalForm.asStateFlow()

    private val _occurrenceBeginMillis = MutableStateFlow(0L)

    private val _undoable = MutableStateFlow<Undoable?>(null)
    val undoable: StateFlow<Undoable?> = _undoable.asStateFlow()

    private val _icsReview = MutableStateFlow<IcsReview?>(null)
    val icsReview: StateFlow<IcsReview?> = _icsReview.asStateFlow()

    private val _snackbar = MutableStateFlow<String?>(null)
    val snackbar: StateFlow<String?> = _snackbar.asStateFlow()

    private val _uiState = MutableStateFlow(
        CalendarUiState(
            month = month.value,
            selectedDay = selectedDay.value,
            hasPermission = hasPermission.value,
        ),
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    init {
        checkPermissions()
        observeCalendar()
        observeClock()
        observeSettings()
    }

    private fun observeClock() {
        viewModelScope.launch {
            while (true) {
                _today.value = LocalDate.now()
                delay(60_000)
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settings.revisionFlow.collect {
                _themeMode.value = settings.themeMode
                _colorPalette.value = settings.colorPalette
                _font.value = settings.font
                // Disabled calendars and groups change what is queried.
                refreshTrigger.update { value -> value + 1 }
            }
        }
    }

    /** Re-reads settings that depend on the system (clock format) after resume. */
    fun onResumed() {
        checkPermissions()
        refreshTrigger.update { it + 1 }
    }

    /** The fixed default view, else the one in use when the app was last closed. */
    private fun initialViewMode(): CalendarViewMode =
        settings.defaultView ?: settings.lastView ?: CalendarViewMode.Month

    // ---- View mode, navigation ----

    fun setViewMode(mode: CalendarViewMode) {
        _viewMode.value = mode
        settings.lastView = mode
        if (mode != CalendarViewMode.Month) _isFullPageCalendar.value = false
    }

    /** Shows [date] for another app's request, in the view chosen for such requests. */
    fun showDateFromOutside(date: LocalDate) {
        jumpToDate(date)
        setViewMode(settings.externalDateView ?: initialViewMode())
    }

    fun setFullPageCalendar(fullPage: Boolean) {
        _isFullPageCalendar.value = fullPage
    }

    fun toggleFullPageCalendar() {
        _isFullPageCalendar.update { !it }
    }

    fun setMultiDayCount(count: Int) {
        settings.multiDayCount = count
    }

    fun checkPermissions() {
        val granted = repository.hasPermissions()
        hasPermission.value = granted
        _uiState.update { it.copy(hasPermission = granted) }
    }

    fun onPermissionResult(isGranted: Boolean) {
        hasPermission.value = isGranted
        _uiState.update { it.copy(hasPermission = isGranted) }
        if (isGranted) refresh()
    }

    private fun observeCalendar() {
        viewModelScope.launch {
            val calendarChanges = repository.observeCalendarChanges()

            val baseParams = combine(
                hasPermission,
                month,
                selectedDay,
                selectedCalendarId,
                selectedGroupId,
                agendaStart,
                selectedRange,
            ) { values ->
                CalendarQueryParameters(
                    hasPermission = values[0] as Boolean,
                    month = values[1] as YearMonth,
                    selectedDay = values[2] as LocalDate,
                    calendarFilter = values[3] as Long?,
                    selectedGroup = values[4] as Long?,
                    agendaStart = values[5] as LocalDate,
                    selectedRange = values[6] as Pair<LocalDate, LocalDate>?,
                )
            }.distinctUntilChanged()

            combine(baseParams, calendarChanges, refreshTrigger) { params, _, _ -> params }
                .collect { params ->
                    if (!params.hasPermission) {
                        _uiState.update {
                            it.copy(
                                month = params.month,
                                selectedDay = params.selectedDay,
                                selectedRange = params.selectedRange,
                                monthEvents = emptyList(),
                                dayEvents = emptyList(),
                                allInstances = emptyList(),
                                calendars = emptyList(),
                                calendarSources = emptyList(),
                                googleAccounts = emptyList(),
                                selectedCalendarId = params.calendarFilter,
                                selectedGroupId = params.selectedGroup,
                                hasPermission = false,
                                isLoading = false,
                            )
                        }
                        return@collect
                    }

                    _uiState.update { it.copy(isLoading = true) }

                    val calendars = repository.getCalendars()
                    val calendarSources = repository.getCalendarSources()
                    val googleAccounts = repository.getGoogleAccounts()
                    val enabledCalendarIds = calendars.filter { it.isEnabled }.map { it.id }.toSet()
                    val groups = settings.calendarGroups

                    // What to query: one calendar (even when disabled), a group, or all enabled calendars.
                    val idsToQuery: Set<Long> = when {
                        params.selectedGroup != null -> groups[params.selectedGroup]?.calendarIds ?: emptySet()
                        params.calendarFilter != null -> setOf(params.calendarFilter)
                        else -> enabledCalendarIds
                    }

                    val firstDay = minOf(params.month.atDay(1), params.selectedDay, params.agendaStart)
                    val lastDay = maxOf(
                        params.month.atEndOfMonth(),
                        params.selectedDay,
                        params.agendaStart.plusDays(60),
                        params.selectedRange?.second ?: params.selectedDay,
                    )
                    val rangeStart = firstDay.minusDays(45).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val rangeEnd = lastDay.plusDays(90).atTime(LocalTime.MAX).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                    val instances = repository.getEventInstancesInRange(rangeStart, rangeEnd, null, idsToQuery)

                    val monthFirst = params.month.atDay(1).minusDays(7)
                    val monthLast = params.month.atEndOfMonth().plusDays(7)
                    val monthEvents = instances
                        .filter { !it.endDate().isBefore(monthFirst) && !it.startDate().isAfter(monthLast) }
                        .map { repository.toEvent(it) }
                    val dayEvents = instances
                        .filter { !it.endDate().isBefore(params.selectedDay) && !it.startDate().isAfter(params.selectedDay) }
                        .sortedBy { it.startEpochMillis }
                        .map { repository.toEvent(it) }

                    _uiState.update {
                        it.copy(
                            month = params.month,
                            selectedDay = params.selectedDay,
                            selectedRange = params.selectedRange,
                            agendaStart = params.agendaStart,
                            monthEvents = monthEvents,
                            dayEvents = dayEvents,
                            allInstances = instances,
                            calendars = calendars,
                            calendarSources = calendarSources,
                            googleAccounts = googleAccounts,
                            selectedCalendarId = params.calendarFilter,
                            selectedGroupId = params.selectedGroup,
                            activeCalendarIds = idsToQuery,
                            hasPermission = true,
                            isLoading = false,
                        )
                    }
                }
        }
    }

    /** Instances visible in [view] after per-view calendar hiding. */
    fun instancesForView(state: CalendarUiState, view: CalendarViewMode): List<EventInstance> {
        val hidden = settings.hiddenCalendarsByView[view].orEmpty()
        return if (hidden.isEmpty()) state.allInstances else state.allInstances.filterNot { it.calendarId in hidden }
    }

    /** Events for the month grid in [view] after per-view calendar hiding. */
    fun monthEventsForView(state: CalendarUiState, view: CalendarViewMode): List<Event> {
        val hidden = settings.hiddenCalendarsByView[view].orEmpty()
        return if (hidden.isEmpty()) state.monthEvents else state.monthEvents.filterNot { it.calendarId in hidden }
    }

    /** Days the multi-day view shows, starting at the selected day. */
    fun multiDayDays(state: CalendarUiState, count: Int): List<LocalDate> =
        (0 until count.coerceIn(1, 14)).map { state.selectedDay.plusDays(it.toLong()) }

    /** Loads earlier days into the agenda window. */
    fun extendAgendaBack(days: Long = 30) {
        agendaStart.update { it.minusDays(days) }
    }

    /** The earliest day the agenda currently shows. */
    val agendaStartDay: StateFlow<LocalDate> = agendaStart.asStateFlow()

    /** Moves the agenda anchor; never shrinks the already-loaded window. */
    fun setAgendaAnchor(date: LocalDate) {
        if (date.isBefore(agendaStart.value)) agendaStart.value = date
    }

    /** Turns an all-day event dragged into the hour grid into a timed one. */
    fun convertAllDayToTimed(
        inst: EventInstance,
        date: LocalDate,
        minuteOfDay: Int,
        scope: RecurringWriteScope = RecurringWriteScope.AllEvents,
    ) = viewModelScope.launch {
        val zone = ZoneId.systemDefault()
        val start = date.atTime(minuteOfDay / 60, minuteOfDay % 60)
        val duration = settings.defaultDurationMinutes.toLong()
        val end = start.plusMinutes(duration).takeIf { it.toLocalDate() == date } ?: date.atTime(23, 59)
        val ok = repository.convertToTimed(
            eventId = inst.eventId,
            occurrenceBeginMillis = inst.startEpochMillis,
            newBeginMillis = start.atZone(zone).toInstant().toEpochMilli(),
            newEndMillis = end.atZone(zone).toInstant().toEpochMilli(),
            scope = scope,
        )
        if (ok) {
            _undoable.value = null
            refresh()
        }
    }

    fun refresh() {
        checkPermissions()
        refreshTrigger.update { it + 1 }
    }

    fun syncWithGoogle(account: Account? = null) = viewModelScope.launch {
        _uiState.update { it.copy(isSyncing = true) }
        repository.syncGoogleCalendar(account)
        refresh()
        _uiState.update { it.copy(isSyncing = false) }
    }

    fun createGoogleLoginIntent(): Intent = repository.createGoogleLoginIntent()
    fun createSyncSettingsIntent(): Intent = repository.createSyncSettingsIntent()
    fun createAppSettingsIntent(): Intent = repository.createAppSettingsIntent()

    // ---- Date navigation ----

    fun previousMonth() = month.update { it.minusMonths(1) }
    fun nextMonth() = month.update { it.plusMonths(1) }
    fun selectMonth(monthValue: Int) = month.update { it.withMonth(monthValue) }
    fun selectYear(year: Int) = month.update { it.withYear(year) }

    fun previousDay() = moveSelectedDay(-1)
    fun nextDay() = moveSelectedDay(1)

    fun previousMultiDay() = moveSelectedDay(-settings.multiDayCount)
    fun nextMultiDay() = moveSelectedDay(settings.multiDayCount)

    fun previousWeek() = moveSelectedDay(-7)
    fun nextWeek() = moveSelectedDay(7)

    private fun moveSelectedDay(days: Int) {
        val target = selectedDay.value.plusDays(days.toLong())
        selectedDay.value = target
        selectedRange.value = null
        month.update { YearMonth.from(target) }
    }

    fun goToToday() {
        val today = LocalDate.now()
        selectedDay.value = today
        selectedRange.value = null
        month.update { YearMonth.from(today) }
    }

    fun jumpToDate(date: LocalDate) {
        selectedDay.value = date
        selectedRange.value = null
        month.update { YearMonth.from(date) }
    }

    /** Selects [start]…[end] (e.g. from dragging across month cells) and opens them. */
    fun selectRange(start: LocalDate, end: LocalDate) {
        val (first, second) = if (start.isAfter(end)) end to start else start to end
        selectedRange.value = first to second
        selectedDay.value = first
        month.update { YearMonth.from(first) }
        setViewMode(CalendarViewMode.MultiDay)
        settings.multiDayCount = (second.toEpochDay() - first.toEpochDay() + 1).toInt().coerceIn(2, 7)
    }

    fun select(day: LocalDate) {
        selectedDay.value = day
        selectedRange.value = null
        if (YearMonth.from(day) != month.value) {
            month.value = YearMonth.from(day)
        }
    }

    fun filterByCalendar(calendarId: Long?) {
        selectedCalendarId.value = calendarId
        selectedGroupId.value = null
    }

    fun filterByGroup(groupId: Long?) {
        selectedGroupId.value = groupId
        selectedCalendarId.value = null
    }

    // ---- Theme ----

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
        _themeMode.value = mode
    }

    fun setColorPalette(preset: ColorPalettePreset) {
        settings.colorPalette = preset
        _colorPalette.value = preset
    }

    // ---- Calendar management ----

    fun toggleCalendarEnabled(calendarId: Long, isEnabled: Boolean) {
        repository.setCalendarEnabled(calendarId, isEnabled)
        _uiState.update { current ->
            val updated = current.calendars.map {
                if (it.id == calendarId) it.copy(isEnabled = isEnabled) else it
            }
            val enabledIds = updated.filter { it.isEnabled }.map { it.id }.toSet()
            val effectiveFilter = if (current.selectedCalendarId != null && current.selectedCalendarId in enabledIds) {
                current.selectedCalendarId
            } else null
            current.copy(
                calendars = updated,
                selectedCalendarId = effectiveFilter,
            )
        }
        refresh()
    }

    fun enableAllCalendars() {
        val allCals = _uiState.value.calendars
        repository.setAllCalendarsEnabled(allCals, true)
        _uiState.update { current ->
            current.copy(calendars = current.calendars.map { it.copy(isEnabled = true) })
        }
        refresh()
    }

    fun disableAllCalendars() {
        val allCals = _uiState.value.calendars
        repository.setAllCalendarsEnabled(allCals, false)
        _uiState.update { current ->
            current.copy(
                calendars = current.calendars.map { it.copy(isEnabled = false) },
                selectedCalendarId = null,
            )
        }
        refresh()
    }

    suspend fun createLocalCalendar(name: String, color: Int): Long =
        repository.createNamedLocalCalendar(name, color).also { if (it > 0) refresh() }

    fun setCalendarColor(calendarId: Long, color: Int) = viewModelScope.launch {
        settings.localCalendarColors = settings.localCalendarColors + (calendarId to color)
        val recent = (settings.recentCalendarColors + color).distinct()
        settings.recentCalendarColors = recent
        if (!repository.setCalendarColor(calendarId, color)) {
            // Synced calendars refuse colour writes; keep the override locally.
        }
        refresh()
    }

    fun setColorDefaultCalendar(calendarId: Long?) {
        settings.defaultCalendarId = calendarId
    }

    fun setPerCalendarDuration(calendarId: Long, minutes: Int) {
        val current = settings.perCalendarDefaults.toMutableMap()
        current[calendarId] = (current[calendarId] ?: com.sumon.calendar.data.settings.CalendarDefaults())
            .copy(durationMinutes = minutes)
        settings.perCalendarDefaults = current
    }

    fun setPerCalendarReminders(calendarId: Long, reminders: List<Int>) {
        val current = settings.perCalendarDefaults.toMutableMap()
        current[calendarId] = (current[calendarId] ?: com.sumon.calendar.data.settings.CalendarDefaults())
            .copy(reminders = reminders)
        settings.perCalendarDefaults = current
    }

    fun setPerCalendarAllDayReminder(calendarId: Long, minuteOfDay: Int?) {
        val current = settings.perCalendarDefaults.toMutableMap()
        current[calendarId] = (current[calendarId] ?: com.sumon.calendar.data.settings.CalendarDefaults())
            .copy(allDayReminderMinuteOfDay = minuteOfDay)
        settings.perCalendarDefaults = current
    }

    fun setCalendarNotifications(calendarId: Long, value: CalendarNotificationSettings) {
        settings.perCalendarNotifications = settings.perCalendarNotifications + (calendarId to value)
    }

    // ---- Groups, accounts, per-view hiding ----

    fun saveGroup(group: CalendarGroup) {
        settings.calendarGroups = settings.calendarGroups + (group.id to group)
    }

    fun deleteGroup(groupId: Long) {
        settings.calendarGroups = settings.calendarGroups - groupId
        if (selectedGroupId.value == groupId) selectedGroupId.value = null
    }

    fun toggleAccountHidden(accountKey: String) {
        settings.hiddenAccounts = if (accountKey in settings.hiddenAccounts) {
            settings.hiddenAccounts - accountKey
        } else {
            settings.hiddenAccounts + accountKey
        }
    }

    fun toggleCalendarHiddenInView(calendarId: Long, view: CalendarViewMode) {
        val current = settings.hiddenCalendarsByView.toMutableMap()
        val forView = current[view].orEmpty().toMutableSet()
        if (calendarId in forView) forView.remove(calendarId) else forView.add(calendarId)
        if (forView.isEmpty()) current.remove(view) else current[view] = forView
        settings.hiddenCalendarsByView = current
    }

    fun isCalendarHiddenInView(calendarId: Long, view: CalendarViewMode): Boolean =
        calendarId in settings.hiddenCalendarsByView[view].orEmpty()

    fun setQuickSwitchViews(views: Set<CalendarViewMode>) {
        settings.quickSwitchViews = views
    }

    // ---- Contacts ----

    fun setContactEventsEnabled(enabled: Boolean) {
        settings.contactEventsEnabled = enabled
        if (enabled) syncContactEvents()
    }

    fun setContactEventsCalendar(calendarId: Long?) {
        settings.contactEventsCalendarId = calendarId
        if (settings.contactEventsEnabled) syncContactEvents()
    }

    fun syncContactEvents() = viewModelScope.launch {
        if (!repository.hasContactsPermission()) return@launch
        var calendarId = settings.contactEventsCalendarId
        if (calendarId == null) {
            calendarId = repository.createNamedLocalCalendar(appContextString(R.string.contacts_calendar), 0xFF93328E.toInt())
            if (calendarId > 0) settings.contactEventsCalendarId = calendarId else return@launch
        }
        val count = repository.syncContactEvents()
        _snackbar.value = appContextString(R.string.contacts_synced, count)
        refresh()
    }

    // ---- Detail screen ----

    fun openEventDetail(eventId: Long, beginMillis: Long, endMillis: Long) = viewModelScope.launch {
        val detail = repository.queryEventDetail(eventId, beginMillis, endMillis)
        _activeDetail.value = detail
    }

    fun closeEventDetail() {
        _activeDetail.value = null
    }

    /**
     * Opens an event known only by id (deep links such as
     * `content://com.android.calendar/events/42`): the occurrence that is
     * running or comes next, else the one at the series start.
     */
    fun openEventById(eventId: Long) = viewModelScope.launch {
        val found = resolveInstance(eventId) ?: return@launch
        openEventDetail(found.eventId, found.startEpochMillis, found.endEpochMillis)
    }

    /** Like [openEventById] but straight into the editor. */
    fun openEditEventById(eventId: Long) = viewModelScope.launch {
        val found = resolveInstance(eventId) ?: return@launch
        val detail = repository.queryEventDetail(found.eventId, found.startEpochMillis, found.endEpochMillis) ?: return@launch
        openEditEvent(detail)
    }

    private suspend fun resolveInstance(eventId: Long): EventInstance? {
        val raw = repository.queryRawEvent(eventId) ?: return null
        val start = raw.getAsLong(android.provider.CalendarContract.Events.DTSTART) ?: return null
        val end = raw.getAsLong(android.provider.CalendarContract.Events.DTEND) ?: (start + 3_600_000L)
        val ids = raw.getAsLong(android.provider.CalendarContract.Events.CALENDAR_ID)?.let { setOf(it) }
        val now = System.currentTimeMillis()
        // Running or upcoming occurrence first; a past one-off event falls back to where it happened.
        val upcoming = repository.getEventInstancesInRange(now - 86_400_000L, now + 400L * 86_400_000L, null, ids)
            .firstOrNull { it.eventId == eventId }
        if (upcoming != null) return upcoming
        return repository.getEventInstancesInRange(start - 86_400_000L, maxOf(end, start) + 86_400_000L, null, ids)
            .firstOrNull { it.eventId == eventId }
            ?: EventInstance(
                instanceId = 0L,
                eventId = eventId,
                calendarId = ids?.firstOrNull() ?: 0L,
                title = raw.getAsString(android.provider.CalendarContract.Events.TITLE).orEmpty(),
                startEpochMillis = start,
                endEpochMillis = end,
                isAllDay = raw.getAsInteger(android.provider.CalendarContract.Events.ALL_DAY) == 1,
                color = 0,
                location = raw.getAsString(android.provider.CalendarContract.Events.EVENT_LOCATION),
                isRecurring = !raw.getAsString(android.provider.CalendarContract.Events.RRULE).isNullOrBlank(),
            )
    }

    fun setSelfAttendeeStatus(eventId: Long, status: AttendeeStatus, beginMillis: Long, endMillis: Long) = viewModelScope.launch {
        if (repository.setSelfAttendeeStatus(eventId, status)) {
            closeEventDetail()
            refresh()
            openEventDetail(eventId, beginMillis, endMillis)
        }
    }

    // ---- Search ----

    fun openSearch() {
        _isSearchOpen.value = true
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    fun closeSearch() {
        _isSearchOpen.value = false
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    fun onSearchQueryChanged(query: String) = viewModelScope.launch {
        _searchQuery.value = query
        _searchResults.value = if (query.isBlank()) emptyList() else repository.searchEvents(query)
    }

    fun deleteSearchResults(eventIds: Collection<Long>) = viewModelScope.launch {
        var deleted = 0
        eventIds.distinct().forEach { id ->
            if (repository.deleteEvent(id)) deleted++
        }
        _snackbar.value = appContextString(R.string.delete_done, deleted)
        _searchResults.value = _searchResults.value.filterNot { it.eventId in eventIds }
        refresh()
    }

    // ---- Edit & create ----

    fun openCreateEvent(
        presetDate: LocalDate? = null,
        presetStartTime: LocalTime? = null,
        presetEndDate: LocalDate? = null,
        presetEndTime: LocalTime? = null,
        presetText: String? = null,
        presetCalendarId: Long? = null,
        allDay: Boolean = false,
        presetTitle: String? = null,
        presetDescription: String? = null,
        presetLocation: String? = null,
        presetAttendees: List<Attendee> = emptyList(),
        presetRrule: String? = null,
    ) = viewModelScope.launch {
        val date = presetDate ?: selectedDay.value
        val defaultCalId = presetCalendarId
            ?: settings.defaultCalendarId?.takeIf { id -> _uiState.value.calendars.any { it.id == id && it.isEnabled } }
            ?: repository.getOrCreateDefaultCalendarId()
        // A calendar's own defaults win over the global ones.
        val calendarDefaults = settings.perCalendarDefaults[defaultCalId]
        val duration = (calendarDefaults?.durationMinutes ?: settings.defaultDurationMinutes).toLong()
        val startTime = presetStartTime ?: LocalTime.of(9, 0)
        val endDate = presetEndDate ?: date
        val endTime = presetEndTime ?: if (endDate == date) {
            startTime.plusMinutes(duration).takeIf { it.isAfter(startTime) } ?: LocalTime.of(23, 59)
        } else {
            startTime
        }
        val defaultReminders = calendarDefaults?.reminders ?: listOf(10)
        val text = presetText?.trim().orEmpty()

        _occurrenceBeginMillis.value = 0L
        val form = EventForm(
            eventId = null,
            calendarId = defaultCalId,
            title = presetTitle?.trim()?.takeIf { it.isNotEmpty() } ?: text.take(60),
            description = presetDescription?.trim() ?: if (text.length > 60) text else "",
            location = presetLocation?.trim().orEmpty(),
            startDateTime = LocalDateTime.of(date, if (allDay) LocalTime.MIDNIGHT else startTime),
            endDateTime = LocalDateTime.of(endDate, if (allDay) LocalTime.MIDNIGHT else endTime),
            isAllDay = allDay,
            reminders = defaultReminders,
            attendees = presetAttendees,
            rrule = presetRrule?.trim()?.takeIf { it.isNotEmpty() },
        )
        _originalForm.value = form
        _editingForm.value = form
        _isEditOpen.value = true
    }

    fun openEditEvent(detail: EventDetail) {
        // Show wall-clock times in the event's own zone, not the device's.
        val zone = runCatching { ZoneId.of(detail.eventTimezone ?: "") }.getOrDefault(ZoneId.systemDefault())
        val startLocal = detail.instance.startInstant().atZone(zone).toLocalDateTime()
        val endLocal = detail.instance.endInstant().atZone(zone).toLocalDateTime()

        _occurrenceBeginMillis.value = detail.instance.startEpochMillis
        // A detached occurrence has no rules of its own; it inherits the series'.
        val setTimeRules = settings.setTimeRemindersFor(detail.instance.eventId)
            .ifEmpty { detail.masterId?.let { settings.setTimeRemindersFor(it) }.orEmpty() }
        // The provider stores set-time reminders as approximated minutes; hide
        // those rows so the editor shows the rule rather than both.
        val startMinuteOfDay = if (detail.instance.isAllDay) 0 else startLocal.hour * 60 + startLocal.minute
        val approximated = setTimeRules.map { it.toApproximateMinutes(startMinuteOfDay) }.toSet()
        val form = EventForm(
            eventId = detail.instance.eventId,
            calendarId = detail.instance.calendarId,
            title = detail.instance.title,
            description = detail.description.orEmpty(),
            location = detail.instance.location.orEmpty(),
            startDateTime = startLocal,
            endDateTime = endLocal,
            isAllDay = detail.instance.isAllDay,
            rrule = detail.rrule,
            exDates = detail.exDates,
            reminders = detail.reminders
                .filter { it.method == ReminderMethod.Alert || it.method == ReminderMethod.Default || it.method == ReminderMethod.Alarm }
                .map { it.minutes }
                .filterNot { it in approximated },
            setTimeReminders = setTimeRules,
            attendees = detail.attendees,
            availability = detail.availability,
            accessLevel = detail.accessLevel,
            status = detail.status,
            color = detail.eventColor,
            timezone = zone.id,
            isException = detail.isException,
        )
        _originalForm.value = form
        _editingForm.value = form
        _isEditOpen.value = true
    }

    /** Keeps the in-progress edits across configuration changes. */
    fun updateDraft(form: EventForm) {
        if (_isEditOpen.value) _editingForm.value = form
    }

    fun closeEditEvent() {
        _isEditOpen.value = false
        _editingForm.value = null
        _originalForm.value = null
        _occurrenceBeginMillis.value = 0L
    }

    /** True when the stored DTSTART no longer matches what the editor loaded. */
    suspend fun hasExternalChange(eventId: Long, loadedDtStart: Long): Boolean {
        val current = repository.queryEventDtStart(eventId) ?: return false
        return current != loadedDtStart
    }

    fun saveEventForm(
        form: EventForm,
        scope: RecurringWriteScope = RecurringWriteScope.AllEvents,
    ) = viewModelScope.launch {
        repository.saveEventAdvanced(form, scope, _occurrenceBeginMillis.value)
        _savedCount.value += 1
        if (form.color != null && form.color != 0) {
            settings.recentEventColors = (settings.recentEventColors + form.color).distinct()
        }
        scheduleAutoBackupAfterChanges()
        closeEditEvent()
        closeEventDetail()
        refresh()
    }

    fun deleteEventScoped(
        eventId: Long,
        scope: RecurringWriteScope = RecurringWriteScope.AllEvents,
        beginMillis: Long = 0L,
    ) = viewModelScope.launch {
        repository.deleteEventScoped(eventId, scope, beginMillis)
        scheduleAutoBackupAfterChanges()
        closeEventDetail()
        refresh()
    }

    fun duplicateEvent(eventId: Long) = viewModelScope.launch {
        val newId = repository.duplicateEvent(eventId)
        _snackbar.value = if (newId > 0) appContextString(R.string.duplicated_toast) else appContextString(R.string.something_went_wrong)
        refresh()
    }

    fun moveEventToCalendar(eventId: Long, targetCalendarId: Long) = viewModelScope.launch {
        val ok = repository.moveEventToCalendar(eventId, targetCalendarId)
        _snackbar.value = if (ok) appContextString(R.string.moved_to_calendar) else appContextString(R.string.something_went_wrong)
        refresh()
    }

    fun copyEventToCalendar(eventId: Long, targetCalendarId: Long) = viewModelScope.launch {
        val newId = repository.copyEventToCalendar(eventId, targetCalendarId)
        _snackbar.value = if (newId > 0) appContextString(R.string.copied_to_calendar) else appContextString(R.string.something_went_wrong)
        refresh()
    }

    // ---- Drag reschedule with undo ----

    /**
     * Moves an occurrence and offers an undo:
     *  - whole series: shift DTSTART back on undo,
     *  - single occurrence: delete the created exception,
     *  - split series: undo deletes the tail and restores the original rule.
     */
    fun rescheduleWithUndo(
        eventId: Long,
        originalBeginMillis: Long,
        newBeginMillis: Long,
        newEndMillis: Long,
        scope: RecurringWriteScope,
        occurrenceBeginMillis: Long,
    ) = viewModelScope.launch {
        val original = repository.queryRawEvent(eventId)
        val resultId = repository.rescheduleEvent(eventId, newBeginMillis, newEndMillis, scope, occurrenceBeginMillis)
        if (resultId <= 0) return@launch
        refresh()

        val undo = when (scope) {
            RecurringWriteScope.AllEvents -> Undoable(appContextString(R.string.event_moved)) {
                repository.rescheduleEvent(eventId, originalBeginMillis, newEndMillis, RecurringWriteScope.AllEvents, 0L)
            }
            RecurringWriteScope.ThisEvent -> Undoable(appContextString(R.string.event_moved)) {
                // The moved occurrence now lives in the exception; removing it restores the series.
                if (resultId != eventId) repository.deleteEvent(resultId) else Unit
            }
            RecurringWriteScope.ThisAndFollowing -> Undoable(appContextString(R.string.event_moved)) {
                if (resultId != eventId) repository.deleteEvent(resultId)
                original?.getAsString(android.provider.CalendarContract.Events.RRULE)?.let { rule ->
                    repository.restoreRrule(eventId, rule)
                }
            }
        }
        _undoable.value = undo
    }

    fun performUndo() {
        val action = _undoable.value ?: return
        _undoable.value = null
        viewModelScope.launch {
            runCatching { action.perform() }
            refresh()
        }
    }

    fun clearUndo() {
        _undoable.value = null
    }

    fun showSnackbar(message: String?) {
        _snackbar.value = message
    }

    fun consumeSnackbar() {
        _snackbar.value = null
    }

    // ---- ICS ----

    fun beginIcsReview(content: String, fileName: String?) {
        _icsReview.value = IcsReview(listOf(IcsFile(content, fileName)))
    }

    /** Several files picked or shared at once are reviewed together. */
    fun beginIcsReview(files: List<Pair<String, String?>>) {
        if (files.isEmpty()) return
        _icsReview.value = IcsReview(files.map { (content, name) -> IcsFile(content, name) })
    }

    fun dismissIcsReview() {
        _icsReview.value = null
    }

    suspend fun importReviewed(targetCalendarId: Long, skipDuplicates: Boolean): Int {
        val review = _icsReview.value ?: return 0
        val count = repository.importIcs(review.content, targetCalendarId, skipDuplicates)
        _icsReview.value = null
        if (count > 0) refresh()
        return count
    }

    /** Duplicate count and date span of the files under review, for one target calendar. */
    suspend fun previewIcs(targetCalendarId: Long): ImportPreview {
        val review = _icsReview.value ?: return ImportPreview(0, 0, null, null)
        return repository.previewIcsImport(review.content, targetCalendarId)
    }

    suspend fun exportIcs(calendarIds: Set<Long>? = null): String = repository.exportCalendarIcs(calendarIds)

    /** Builds an .ics file for one event and returns the file for sharing. */
    suspend fun shareEventIcs(eventId: Long, beginMillis: Long): File? = withContext(Dispatchers.IO) {
        val detail = repository.queryEventDetail(eventId, beginMillis, beginMillis + 3600_000L) ?: return@withContext null
        val context = appContext ?: return@withContext null
        val ics = repository.exportEventIcs(eventId)
        if (ics.isNullOrBlank()) return@withContext null
        val dir = File(context.filesDir, "shared").apply { mkdirs() }
        val safeTitle = detail.instance.title.ifBlank { "event" }
            .replace(Regex("[^A-Za-z0-9-_ ]"), "").trim().take(40).ifBlank { "event" }
        val file = File(dir, "$safeTitle.ics")
        file.writeText(ics)
        file
    }

    /** Hands an exported .ics file to the share sheet. */
    fun shareIcsFile(file: File) {
        val context = appContext ?: return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/calendar"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, context.getString(R.string.share_as_ics))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
            .onFailure { _snackbar.value = appContextString(R.string.something_went_wrong) }
    }

    // ---- Backup ----

    suspend fun runAutoBackup(): Boolean = repository.runAutoBackupToChosenFolder().also { ok ->
        if (ok) appContext?.let { com.sumon.calendar.data.backup.AutoBackupScheduler.scheduleDaily(it) }
    }

    fun scheduleAutoBackupAfterChanges() {
        appContext?.let { com.sumon.calendar.data.backup.AutoBackupScheduler.scheduleAfterChange(it) }
    }

    // ---- Settings backup ----

    suspend fun exportSettingsJson(): String = withContext(Dispatchers.IO) {
        val all = settings.exportAll().mapValues { (_, v) -> v?.toString() }
        com.sumon.calendar.data.backup.SettingsBackupCodec.encode(all)
    }

    fun importSettingsJson(json: String): Boolean {
        val restored = com.sumon.calendar.data.backup.SettingsBackupCodec.decode(json) ?: return false
        settings.importAll(restored)
        _themeMode.value = settings.themeMode
        _colorPalette.value = settings.colorPalette
        refresh()
        return true
    }

    // ---- Undo snackbar text ----

    fun undoLabel(): String? = _undoable.value?.label

    private fun appContextString(resId: Int, vararg args: Any): String {
        val context = appContext ?: return ""
        return context.getString(resId, *args)
    }

    fun delete(eventId: Long) = viewModelScope.launch {
        repository.deleteEvent(eventId)
        refresh()
    }

    fun save(event: Event) = viewModelScope.launch {
        repository.saveEvent(event)
        refresh()
    }

    /** Back-compat entry used by the settings screen before its rewrite. */
    suspend fun importIcs(content: String, targetCalendarId: Long): Int =
        repository.importIcs(content, targetCalendarId)
}

private val emptyContext: Context get() = throw IllegalStateException(
    "CalendarViewModel requires an app context",
)

private data class CalendarQueryParameters(
    val hasPermission: Boolean,
    val month: YearMonth,
    val selectedDay: LocalDate,
    val calendarFilter: Long?,
    val selectedGroup: Long?,
    val agendaStart: LocalDate,
    val selectedRange: Pair<LocalDate, LocalDate>?,
)

data class CalendarUiState(
    val month: YearMonth = YearMonth.now(),
    val selectedDay: LocalDate = LocalDate.now(),
    val selectedRange: Pair<LocalDate, LocalDate>? = null,
    /** Earliest day the agenda window was loaded from. */
    val agendaStart: LocalDate = LocalDate.now(),
    val monthEvents: List<Event> = emptyList(),
    val dayEvents: List<Event> = emptyList(),
    val allInstances: List<EventInstance> = emptyList(),
    val calendars: List<DeviceCalendar> = emptyList(),
    val calendarSources: List<CalendarSource> = emptyList(),
    val googleAccounts: List<Account> = emptyList(),
    val selectedCalendarId: Long? = null,
    val selectedGroupId: Long? = null,
    /** Calendar ids the current filter includes. */
    val activeCalendarIds: Set<Long> = emptySet(),
    val hasPermission: Boolean = false,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
)
