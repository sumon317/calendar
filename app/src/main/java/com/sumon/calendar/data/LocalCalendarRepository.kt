package com.sumon.calendar.data

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.content.edit
import com.sumon.calendar.data.reminders.ReminderAlarmScheduler
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.domain.AccessLevel
import com.sumon.calendar.domain.Attendee
import com.sumon.calendar.domain.AttendeeRelationship
import com.sumon.calendar.domain.AttendeeStatus
import com.sumon.calendar.domain.AttendeeType
import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.CalendarSource
import com.sumon.calendar.domain.EventDetail
import com.sumon.calendar.domain.EventForm
import com.sumon.calendar.domain.EventInstance
import com.sumon.calendar.domain.EventResponse
import com.sumon.calendar.domain.EventStatus
import com.sumon.calendar.domain.RecurringWriteScope
import com.sumon.calendar.domain.Reminder
import com.sumon.calendar.domain.ReminderMethod
import com.sumon.calendar.domain.ics.IcsEvent
import com.sumon.calendar.domain.ics.IcsParser
import com.sumon.calendar.domain.ics.ParsedIcsEvent
import com.sumon.calendar.domain.ics.IcsWriter
import com.sumon.calendar.domain.ics.icsDurationMillis
import com.sumon.calendar.domain.toUtcBasic
import com.sumon.calendar.domain.rruleFromOccurrenceOnward
import com.sumon.calendar.domain.rruleTruncatedAt
import com.sumon.calendar.ui.theme.ColorPalettePreset
import com.sumon.calendar.ui.theme.ThemeMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/** What an import into one calendar would do. */
data class ImportPreview(
    val total: Int,
    val duplicates: Int,
    val firstStartMillis: Long?,
    val lastEndMillis: Long?,
)

class LocalCalendarRepository(private val context: Context) {

    fun hasPermissions(): Boolean {
        val readGranted = context.checkSelfPermission(
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = context.checkSelfPermission(
            Manifest.permission.WRITE_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    fun observeCalendarChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        val cr = context.contentResolver
        try {
            cr.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
            cr.registerContentObserver(CalendarContract.Calendars.CONTENT_URI, true, observer)
        } catch (_: SecurityException) {}

        trySend(Unit)

        awaitClose {
            try {
                cr.unregisterContentObserver(observer)
            } catch (_: Exception) {}
        }
    }

    fun getGoogleAccounts(): List<Account> {
        val accounts = mutableSetOf<Account>()
        try {
            val am = AccountManager.get(context)
            val amAccounts = am.getAccountsByType("com.google")
            accounts.addAll(amAccounts)
        } catch (_: Exception) {}

        try {
            val projection = arrayOf(
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE,
            )
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.ACCOUNT_TYPE} = ?",
                arrayOf("com.google"),
                null,
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol)
                    if (!name.isNullOrBlank()) {
                        accounts.add(Account(name, "com.google"))
                    }
                }
            }
        } catch (_: Exception) {}

        return accounts.toList()
    }

    suspend fun syncGoogleCalendar(targetAccount: Account? = null): Boolean = withContext(Dispatchers.IO) {
        val accounts = if (targetAccount != null) listOf(targetAccount) else getGoogleAccounts()

        val bundle = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }

        if (accounts.isEmpty()) {
            return@withContext try {
                ContentResolver.requestSync(null, CalendarContract.AUTHORITY, bundle)
                true
            } catch (_: Exception) {
                false
            }
        }

        var anyRequested = false
        for (account in accounts) {
            try {
                if (ContentResolver.getIsSyncable(account, CalendarContract.AUTHORITY) <= 0) {
                    ContentResolver.setIsSyncable(account, CalendarContract.AUTHORITY, 1)
                }
                ContentResolver.setSyncAutomatically(account, CalendarContract.AUTHORITY, true)
                ContentResolver.requestSync(account, CalendarContract.AUTHORITY, bundle)
                anyRequested = true
            } catch (_: Exception) {}
        }
        anyRequested
    }

    fun createGoogleLoginIntent(): Intent {
        return try {
            AccountManager.newChooseAccountIntent(
                null, null, arrayOf("com.google"), null, null, null, null,
            )
        } catch (_: Exception) {
            Intent(Settings.ACTION_ADD_ACCOUNT).apply {
                putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
            }
        }
    }

    fun createSyncSettingsIntent(): Intent {
        return Intent(Settings.ACTION_SYNC_SETTINGS).apply {
            putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(CalendarContract.AUTHORITY))
        }
    }

    fun createAppSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }

    val settings = AppSettings(context)

    fun getDisabledCalendarIds(): Set<Long> = settings.getDisabledCalendarIds()

    fun setCalendarEnabled(calendarId: Long, enabled: Boolean) {
        val current = getDisabledCalendarIds().toMutableSet()
        if (enabled) {
            current.remove(calendarId)
        } else {
            current.add(calendarId)
        }
        settings.setDisabledCalendarIds(current)
    }

    fun setAllCalendarsEnabled(calendars: List<DeviceCalendar>, enabled: Boolean) {
        val newDisabled = if (enabled) {
            emptySet()
        } else {
            calendars.map { it.id }.toSet()
        }
        settings.setDisabledCalendarIds(newDisabled)
    }

    fun getThemeMode(): ThemeMode = settings.themeMode

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
    }

    fun getColorPalette(): ColorPalettePreset = settings.colorPalette

    fun setColorPalette(palette: ColorPalettePreset) {
        settings.colorPalette = palette
    }

    suspend fun getCalendars(): List<DeviceCalendar> = withContext(Dispatchers.IO) {
        if (!hasPermissions()) return@withContext emptyList()
        val disabledIds = getDisabledCalendarIds()
        val calendars = mutableListOf<DeviceCalendar>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
        )
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val colorCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
                val primaryCol = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                val accessCol = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val isPrimary = if (primaryCol != -1) cursor.getInt(primaryCol) == 1 else false
                    calendars.add(
                        DeviceCalendar(
                            id = id,
                            displayName = cursor.getString(nameCol) ?: "Calendar",
                            accountName = cursor.getString(accNameCol) ?: "",
                            accountType = cursor.getString(accTypeCol) ?: "",
                            color = cursor.getInt(colorCol),
                            isPrimary = isPrimary,
                            isEnabled = id !in disabledIds,
                            canModifyContents = accessCol == -1 || cursor.getInt(accessCol) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                            isLocal = (cursor.getString(accTypeCol) ?: "") == CalendarContract.ACCOUNT_TYPE_LOCAL,
                        ),
                    )
                }
            }
        } catch (_: SecurityException) {}
        calendars
    }

    suspend fun getCalendarSources(): List<CalendarSource> = withContext(Dispatchers.IO) {
        if (!hasPermissions()) return@withContext emptyList()
        val disabledIds = getDisabledCalendarIds()
        val sources = mutableListOf<CalendarSource>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
        )
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                "${CalendarContract.Calendars._ID} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val colorCol = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
                val accessCol = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val accType = cursor.getString(accTypeCol) ?: ""
                    val access = if (accessCol != -1) cursor.getInt(accessCol) else CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                    sources.add(
                        CalendarSource(
                            id = id,
                            displayName = cursor.getString(nameCol) ?: "Calendar",
                            accountName = cursor.getString(accNameCol) ?: "",
                            accountType = accType,
                            color = cursor.getInt(colorCol),
                            isVisibleInSystem = id !in disabledIds,
                            canModifyContents = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                            isLocal = accType == CalendarContract.ACCOUNT_TYPE_LOCAL,
                        ),
                    )
                }
            }
        } catch (_: Exception) {}
        sources
    }

    suspend fun getOrCreateDefaultCalendarId(): Long = withContext(Dispatchers.IO) {
        val calendars = getCalendars()
        val chosen = settings.defaultCalendarId
        if (chosen != null && calendars.any { it.id == chosen && it.isEnabled }) {
            return@withContext chosen
        }
        val enabledCalendars = calendars.filter { it.isEnabled }.ifEmpty { calendars }
        val primary = enabledCalendars.firstOrNull { it.isPrimary }
        if (primary != null) return@withContext primary.id

        val googleCal = enabledCalendars.firstOrNull { it.accountType == "com.google" }
        if (googleCal != null) return@withContext googleCal.id

        val local = enabledCalendars.firstOrNull { it.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL }
        if (local != null) return@withContext local.id

        if (enabledCalendars.isNotEmpty()) return@withContext enabledCalendars.first().id

        createLocalCalendar()
    }

    private fun createLocalCalendar(): Long {
        val syncUri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, "Local")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()

        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, "Local")
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "Local Device Calendar")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Local Calendar")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF4285F4.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, "Local")
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        val uri = context.contentResolver.insert(syncUri, values)
        return uri?.lastPathSegment?.toLongOrNull() ?: 1L
    }

    /**
     * Backward-compatible event query for MonthGrid.
     */
    suspend fun getEventsInRange(
        startMillis: Long,
        endMillis: Long,
        calendarIdFilter: Long? = null,
        enabledCalendarIds: Set<Long>? = null,
    ): List<Event> = withContext(Dispatchers.IO) {
        val instances = getEventInstancesInRange(startMillis, endMillis, calendarIdFilter, enabledCalendarIds)
        val systemZone = ZoneId.systemDefault()
        instances.map { inst ->
            val startDate: LocalDate
            val endDate: LocalDate
            val startTime: LocalTime?
            val endTime: LocalTime?

            if (inst.isAllDay) {
                startDate = Instant.ofEpochMilli(inst.startEpochMillis).atZone(ZoneOffset.UTC).toLocalDate()
                val rawEnd = Instant.ofEpochMilli(inst.endEpochMillis).atZone(ZoneOffset.UTC).toLocalDate()
                endDate = if (rawEnd.isAfter(startDate)) rawEnd.minusDays(1) else startDate
                startTime = null
                endTime = null
            } else {
                val startZoned = Instant.ofEpochMilli(inst.startEpochMillis).atZone(systemZone)
                val endZoned = Instant.ofEpochMilli(inst.endEpochMillis).atZone(systemZone)
                startDate = startZoned.toLocalDate()
                endDate = endZoned.toLocalDate()
                startTime = startZoned.toLocalTime()
                endTime = endZoned.toLocalTime()
            }

            Event(
                id = inst.eventId,
                calendarId = inst.calendarId,
                title = inst.title,
                location = inst.location,
                startDate = startDate,
                endDate = endDate,
                startTime = startTime,
                endTime = endTime,
                isAllDay = inst.isAllDay,
                color = inst.color,
                calendarName = null,
            )
        }
    }

    /**
     * Returns rich EventInstances for Day, Week, Agenda and Month views.
     */
    suspend fun getEventInstancesInRange(
        startMillis: Long,
        endMillis: Long,
        calendarIdFilter: Long? = null,
        enabledCalendarIds: Set<Long>? = null,
    ): List<EventInstance> = withContext(Dispatchers.IO) {
        if (!hasPermissions()) return@withContext emptyList()
        if (calendarIdFilter == null && enabledCalendarIds != null && enabledCalendarIds.isEmpty()) {
            return@withContext emptyList()
        }

        val instances = mutableListOf<EventInstance>()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startMillis)
        ContentUris.appendId(builder, endMillis)

        val projection = arrayOf(
            CalendarContract.Instances._ID,
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.EVENT_COLOR,
            CalendarContract.Instances.CALENDAR_COLOR,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.RRULE,
        )

        val (selection, selectionArgs) = when {
            calendarIdFilter != null && calendarIdFilter > 0 -> {
                Pair("${CalendarContract.Instances.CALENDAR_ID} = ?", arrayOf(calendarIdFilter.toString()))
            }
            enabledCalendarIds != null -> {
                val placeholders = enabledCalendarIds.joinToString(",") { "?" }
                Pair(
                    "${CalendarContract.Instances.CALENDAR_ID} IN ($placeholders)",
                    enabledCalendarIds.map { it.toString() }.toTypedArray(),
                )
            }
            else -> Pair(null, null)
        }

        try {
            context.contentResolver.query(
                builder.build(),
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val instIdCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances._ID)
                val eventIdCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
                val titleCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val locCol = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val beginCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                val calIdCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
                val eventColorCol = cursor.getColumnIndex(CalendarContract.Instances.EVENT_COLOR)
                val calColorCol = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_COLOR)
                val selfStatusCol = cursor.getColumnIndex(CalendarContract.Instances.SELF_ATTENDEE_STATUS)
                val statusCol = cursor.getColumnIndex(CalendarContract.Instances.STATUS)
                val rruleCol = cursor.getColumnIndex(CalendarContract.Instances.RRULE)

                val localColors = settings.localCalendarColors
                while (cursor.moveToNext()) {
                    val instId = cursor.getLong(instIdCol)
                    val eventId = cursor.getLong(eventIdCol)
                    val title = cursor.getString(titleCol) ?: "(No title)"
                    val location = if (locCol != -1) cursor.getString(locCol) else null
                    val begin = cursor.getLong(beginCol)
                    val end = cursor.getLong(endCol)
                    val isAllDay = cursor.getInt(allDayCol) == 1
                    val calId = cursor.getLong(calIdCol)
                    val eventColor = if (eventColorCol != -1) cursor.getInt(eventColorCol) else 0
                    val calColor = if (calColorCol != -1) cursor.getInt(calColorCol) else 0
                    val effectiveColor = when {
                        eventColor != 0 -> eventColor
                        localColors[calId] != null -> localColors.getValue(calId)
                        calColor != 0 -> calColor
                        else -> 0xFF4285F4.toInt()
                    }

                    val selfStatus = if (selfStatusCol != -1) cursor.getInt(selfStatusCol) else CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED
                    val response = when (selfStatus) {
                        CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> EventResponse.Declined
                        CalendarContract.Attendees.ATTENDEE_STATUS_INVITED -> EventResponse.Invited
                        else -> EventResponse.Going
                    }

                    val rawStatus = if (statusCol != -1) cursor.getInt(statusCol) else CalendarContract.Events.STATUS_CONFIRMED
                    val status = when (rawStatus) {
                        CalendarContract.Events.STATUS_TENTATIVE -> EventStatus.Tentative
                        CalendarContract.Events.STATUS_CANCELED -> EventStatus.Cancelled
                        else -> EventStatus.Confirmed
                    }

                    val rrule = if (rruleCol != -1) cursor.getString(rruleCol) else null

                    instances.add(
                        EventInstance(
                            instanceId = instId,
                            eventId = eventId,
                            calendarId = calId,
                            title = title,
                            startEpochMillis = begin,
                            endEpochMillis = end,
                            isAllDay = isAllDay,
                            color = effectiveColor,
                            location = location,
                            isRecurring = !rrule.isNullOrBlank(),
                            response = response,
                            status = status,
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        instances
    }

    suspend fun queryEventDetail(eventId: Long, beginMillis: Long, endMillis: Long): EventDetail? = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext null

        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.ORGANIZER,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.STATUS,
            CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.ACCESS_LEVEL,
            CalendarContract.Events.EVENT_TIMEZONE,
            CalendarContract.Events.EVENT_COLOR,
            CalendarContract.Events.ORIGINAL_ID,
            CalendarContract.Events.EXDATE,
        )

        var detail: EventDetail? = null
        try {
            val eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(eventUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val calIdCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.CALENDAR_ID)
                    val titleCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                    val descCol = cursor.getColumnIndex(CalendarContract.Events.DESCRIPTION)
                    val locCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                    val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.ALL_DAY)
                    val orgCol = cursor.getColumnIndex(CalendarContract.Events.ORGANIZER)
                    val rruleCol = cursor.getColumnIndex(CalendarContract.Events.RRULE)
                    val exDateCol = cursor.getColumnIndex(CalendarContract.Events.EXDATE)
                    val statusCol = cursor.getColumnIndex(CalendarContract.Events.STATUS)
                    val availCol = cursor.getColumnIndex(CalendarContract.Events.AVAILABILITY)
                    val accessCol = cursor.getColumnIndex(CalendarContract.Events.ACCESS_LEVEL)
                    val tzCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_TIMEZONE)
                    val colorCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_COLOR)
                    val origIdCol = cursor.getColumnIndex(CalendarContract.Events.ORIGINAL_ID)

                    val calId = cursor.getLong(calIdCol)
                    val title = cursor.getString(titleCol) ?: "(No title)"
                    val description = if (descCol != -1) cursor.getString(descCol) else null
                    val location = if (locCol != -1) cursor.getString(locCol) else null
                    val isAllDay = cursor.getInt(allDayCol) == 1
                    val organizer = if (orgCol != -1) cursor.getString(orgCol) else null
                    val rrule = if (rruleCol != -1) cursor.getString(rruleCol) else null
                    val timezone = if (tzCol != -1) cursor.getString(tzCol) else null
                    val isException = if (origIdCol != -1) !cursor.isNull(origIdCol) else false
                    val masterId = if (isException && origIdCol != -1) cursor.getLong(origIdCol) else null

                    val rawStatus = if (statusCol != -1) cursor.getInt(statusCol) else CalendarContract.Events.STATUS_CONFIRMED
                    val status = when (rawStatus) {
                        CalendarContract.Events.STATUS_TENTATIVE -> EventStatus.Tentative
                        CalendarContract.Events.STATUS_CANCELED -> EventStatus.Cancelled
                        else -> EventStatus.Confirmed
                    }

                    val rawAvail = if (availCol != -1) cursor.getInt(availCol) else CalendarContract.Events.AVAILABILITY_BUSY
                    val availability = when (rawAvail) {
                        CalendarContract.Events.AVAILABILITY_FREE -> Availability.Free
                        CalendarContract.Events.AVAILABILITY_TENTATIVE -> Availability.Tentative
                        else -> Availability.Busy
                    }

                    val rawAccess = if (accessCol != -1) cursor.getInt(accessCol) else CalendarContract.Events.ACCESS_DEFAULT
                    val accessLevel = when (rawAccess) {
                        CalendarContract.Events.ACCESS_PUBLIC -> AccessLevel.Public
                        CalendarContract.Events.ACCESS_PRIVATE -> AccessLevel.Private
                        CalendarContract.Events.ACCESS_CONFIDENTIAL -> AccessLevel.Confidential
                        else -> AccessLevel.Default
                    }

                    val (calName, calColor, canModify, ownerAccount) = queryCalendarInfo(calId)
                    val eventColor = if (colorCol != -1 && !cursor.isNull(colorCol)) cursor.getInt(colorCol) else null

                    // Query attendees
                    val attendees = queryAttendees(eventId)
                    // Query reminders; set-time rules are stored app-side and only
                    // approximated in the provider, so their rows are swapped back.
                    val setTimeRules = settings.setTimeRemindersFor(eventId)
                        .ifEmpty { masterId?.let { settings.setTimeRemindersFor(it) }.orEmpty() }
                    val approximatedMinutes = setTimeRules.map { rule ->
                        rule.toApproximateMinutes(if (isAllDay) 0 else EventInstance.startMinuteOf(beginMillis, timezone))
                    }.toSet()
                    val reminders = queryReminders(eventId)
                        .filterNot { it.minutes in approximatedMinutes }

                    val instance = EventInstance(
                        instanceId = 0L,
                        eventId = eventId,
                        calendarId = calId,
                        title = title,
                        startEpochMillis = beginMillis,
                        endEpochMillis = endMillis,
                        isAllDay = isAllDay,
                        color = eventColor ?: calColor,
                        location = location,
                        isRecurring = !rrule.isNullOrBlank(),
                        status = status,
                    )

                    detail = EventDetail(
                        instance = instance,
                        description = description,
                        organizer = organizer,
                        attendees = attendees,
                        rrule = rrule,
                        exDates = parseProviderExDates(
                            if (exDateCol != -1 && !cursor.isNull(exDateCol)) cursor.getString(exDateCol) else null,
                            timezone ?: "UTC",
                        ).toSet(),
                        reminders = reminders,
                        setTimeReminders = setTimeRules,
                        status = status,
                        availability = availability,
                        accessLevel = accessLevel,
                        eventTimezone = timezone,
                        eventColor = eventColor,
                        calendarColor = calColor,
                        calendarName = calName,
                        canModify = canModify,
                        isException = isException,
                        masterId = masterId,
                        // A reply bar makes sense for invitations, not for events the user organises.
                        selfStatus = attendees.firstOrNull { guest ->
                            ownerAccount != null && guest.email.equals(ownerAccount, ignoreCase = true)
                        }?.status?.takeUnless {
                            organizer != null && organizer.equals(ownerAccount, ignoreCase = true)
                        },
                    )
                }
            }
        } catch (_: Exception) {}
        detail
    }

    private data class CalendarInfo(val name: String, val color: Int, val canModify: Boolean, val owner: String?)

    private fun queryCalendarInfo(calId: Long): CalendarInfo {
        var name = "Calendar"
        var color = 0xFF4285F4.toInt()
        var canModify = true
        var owner: String? = null
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calId)
            val proj = arrayOf(
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Calendars.OWNER_ACCOUNT,
            )
            context.contentResolver.query(uri, proj, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0) ?: name
                    color = cursor.getInt(1)
                    val access = cursor.getInt(2)
                    canModify = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                    owner = cursor.getString(3)?.takeIf { it.isNotBlank() }
                }
            }
        } catch (_: Exception) {}
        return CalendarInfo(name, color, canModify, owner)
    }

    private fun queryAttendees(eventId: Long): List<Attendee> {
        val list = mutableListOf<Attendee>()
        try {
            val proj = arrayOf(
                CalendarContract.Attendees.ATTENDEE_NAME,
                CalendarContract.Attendees.ATTENDEE_EMAIL,
                CalendarContract.Attendees.ATTENDEE_STATUS,
                CalendarContract.Attendees.ATTENDEE_RELATIONSHIP,
                CalendarContract.Attendees.ATTENDEE_TYPE,
            )
            context.contentResolver.query(
                CalendarContract.Attendees.CONTENT_URI,
                proj,
                "${CalendarContract.Attendees.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                null,
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_NAME)
                val emailCol = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_EMAIL)
                val statusCol = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_STATUS)
                val relCol = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_RELATIONSHIP)
                val typeCol = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_TYPE)

                while (cursor.moveToNext()) {
                    val name = if (nameCol != -1) cursor.getString(nameCol) else ""
                    val email = if (emailCol != -1) cursor.getString(emailCol) else null
                    val rawStatus = if (statusCol != -1) cursor.getInt(statusCol) else 0
                    val rawRel = if (relCol != -1) cursor.getInt(relCol) else 0
                    val rawType = if (typeCol != -1) cursor.getInt(typeCol) else 0

                    val status = when (rawStatus) {
                        CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> AttendeeStatus.Accepted
                        CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> AttendeeStatus.Declined
                        CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> AttendeeStatus.Tentative
                        CalendarContract.Attendees.ATTENDEE_STATUS_INVITED -> AttendeeStatus.NeedsAction
                        else -> AttendeeStatus.Unknown
                    }

                    val relationship = when (rawRel) {
                        CalendarContract.Attendees.RELATIONSHIP_ORGANIZER -> AttendeeRelationship.Organizer
                        CalendarContract.Attendees.RELATIONSHIP_ATTENDEE -> AttendeeRelationship.Attendee
                        CalendarContract.Attendees.RELATIONSHIP_PERFORMER -> AttendeeRelationship.Performer
                        CalendarContract.Attendees.RELATIONSHIP_SPEAKER -> AttendeeRelationship.Speaker
                        else -> AttendeeRelationship.None
                    }

                    val type = when (rawType) {
                        CalendarContract.Attendees.TYPE_REQUIRED -> AttendeeType.Required
                        CalendarContract.Attendees.TYPE_OPTIONAL -> AttendeeType.Optional
                        CalendarContract.Attendees.TYPE_RESOURCE -> AttendeeType.Resource
                        else -> AttendeeType.None
                    }

                    list.add(
                        Attendee(
                            name = name.ifBlank { email ?: "Guest" },
                            email = email,
                            status = status,
                            relationship = relationship,
                            type = type,
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return list
    }

    private fun queryReminders(eventId: Long): List<Reminder> {
        val list = mutableListOf<Reminder>()
        try {
            val proj = arrayOf(
                CalendarContract.Reminders.MINUTES,
                CalendarContract.Reminders.METHOD,
            )
            context.contentResolver.query(
                CalendarContract.Reminders.CONTENT_URI,
                proj,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                "${CalendarContract.Reminders.MINUTES} ASC",
            )?.use { cursor ->
                val minCol = cursor.getColumnIndexOrThrow(CalendarContract.Reminders.MINUTES)
                val methodCol = cursor.getColumnIndexOrThrow(CalendarContract.Reminders.METHOD)
                while (cursor.moveToNext()) {
                    val minutes = cursor.getInt(minCol)
                    val rawMethod = cursor.getInt(methodCol)
                    val method = when (rawMethod) {
                        CalendarContract.Reminders.METHOD_ALERT -> ReminderMethod.Alert
                        CalendarContract.Reminders.METHOD_EMAIL -> ReminderMethod.Email
                        CalendarContract.Reminders.METHOD_SMS -> ReminderMethod.Sms
                        CalendarContract.Reminders.METHOD_ALARM -> ReminderMethod.Alarm
                        else -> ReminderMethod.Default
                    }
                    list.add(Reminder(minutes, method))
                }
            }
        } catch (_: Exception) {}
        return list
    }

    suspend fun searchEvents(query: String): List<EventInstance> = withContext(Dispatchers.IO) {
        if (!hasPermissions() || query.isBlank()) return@withContext emptyList()
        val trimmed = "%${query.trim()}%"
        val results = mutableListOf<EventInstance>()

        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.EVENT_COLOR,
            CalendarContract.Events.CALENDAR_COLOR,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.STATUS,
        )

        val selection = "(${CalendarContract.Events.DELETED} != 1 OR ${CalendarContract.Events.DELETED} IS NULL) AND (" +
            "${CalendarContract.Events.TITLE} LIKE ? OR " +
            "${CalendarContract.Events.DESCRIPTION} LIKE ? OR " +
            "${CalendarContract.Events.EVENT_LOCATION} LIKE ?)"
        val selectionArgs = arrayOf(trimmed, trimmed, trimmed)
        val legacyProjection = projection.filter { it != CalendarContract.Events.CALENDAR_COLOR }.toTypedArray()
        val legacySelection = "${CalendarContract.Events.TITLE} LIKE ? OR " +
            "${CalendarContract.Events.DESCRIPTION} LIKE ? OR " +
            "${CalendarContract.Events.EVENT_LOCATION} LIKE ?"

        try {
            val localColors = settings.localCalendarColors
            val cursor = try {
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${CalendarContract.Events.DTSTART} DESC",
                )
            } catch (_: Exception) {
                // Some providers do not support the newer color/deleted columns.
                // Retry with the original query shape instead of returning no results.
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    legacyProjection,
                    legacySelection,
                    selectionArgs,
                    "${CalendarContract.Events.DTSTART} DESC LIMIT 100",
                )
            }
            cursor?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val calIdCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.CALENDAR_ID)
                val titleCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val locCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                val startCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val endCol = cursor.getColumnIndex(CalendarContract.Events.DTEND)
                val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.ALL_DAY)
                val colorCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_COLOR)
                val calColorCol = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_COLOR)
                val rruleCol = cursor.getColumnIndex(CalendarContract.Events.RRULE)
                val statusCol = cursor.getColumnIndex(CalendarContract.Events.STATUS)

                val disabledIds = getDisabledCalendarIds()

                while (cursor.moveToNext() && results.size < 100) {
                    val calId = cursor.getLong(calIdCol)
                    if (calId in disabledIds) continue

                    val eventId = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol) ?: "(No title)"
                    if (cursor.isNull(startCol)) continue
                    val loc = if (locCol != -1) cursor.getString(locCol) else null
                    val start = cursor.getLong(startCol)
                    val end = if (endCol != -1 && !cursor.isNull(endCol)) cursor.getLong(endCol) else (start + 3600000L)
                    val isAllDay = cursor.getInt(allDayCol) == 1
                    val eventColor = if (colorCol != -1 && !cursor.isNull(colorCol)) cursor.getInt(colorCol) else 0
                    val calColor = if (calColorCol != -1 && !cursor.isNull(calColorCol)) cursor.getInt(calColorCol) else 0
                    val color = when {
                        eventColor != 0 -> eventColor
                        localColors[calId] != null -> localColors.getValue(calId)
                        calColor != 0 -> calColor
                        else -> 0xFF4285F4.toInt()
                    }
                    val rrule = if (rruleCol != -1) cursor.getString(rruleCol) else null
                    val rawStatus = if (statusCol != -1) cursor.getInt(statusCol) else CalendarContract.Events.STATUS_CONFIRMED

                    val status = when (rawStatus) {
                        CalendarContract.Events.STATUS_TENTATIVE -> EventStatus.Tentative
                        CalendarContract.Events.STATUS_CANCELED -> EventStatus.Cancelled
                        else -> EventStatus.Confirmed
                    }

                    results.add(
                        EventInstance(
                            instanceId = 0L,
                            eventId = eventId,
                            calendarId = calId,
                            title = title,
                            startEpochMillis = start,
                            endEpochMillis = end,
                            isAllDay = isAllDay,
                            color = color,
                            location = loc,
                            isRecurring = !rrule.isNullOrBlank(),
                            status = status,
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        results
    }

    /**
     * Backward-compatible save event.
     */
    suspend fun saveEvent(event: Event): Long = withContext(Dispatchers.IO) {
        val form = EventForm(
            eventId = if (event.id > 0) event.id else null,
            calendarId = if (event.calendarId > 0) event.calendarId else getOrCreateDefaultCalendarId(),
            title = event.title,
            description = event.description.orEmpty(),
            location = event.location.orEmpty(),
            startDateTime = if (event.isAllDay) event.startDate.atStartOfDay() else event.startDate.atTime(event.startTime ?: LocalTime.of(9, 0)),
            endDateTime = if (event.isAllDay) event.endDate.plusDays(1).atStartOfDay() else event.endDate.atTime(event.endTime ?: LocalTime.of(10, 0)),
            isAllDay = event.isAllDay,
            reminders = listOfNotNull(event.reminderMinutes),
            color = event.color,
        )
        saveEventAdvanced(form, RecurringWriteScope.AllEvents, 0L)
    }

    /**
     * Advanced scoped event write supporting:
     * - One-off events
     * - Recurring series creation & full series updates (AllEvents)
     * - Modifying a single occurrence (ThisEvent) via CONTENT_EXCEPTION_URI
     * - Splitting a series (ThisAndFollowing) via RRULE UNTIL truncation
     */
    suspend fun saveEventAdvanced(
        form: EventForm,
        scope: RecurringWriteScope = RecurringWriteScope.AllEvents,
        occurrenceBeginMillis: Long = 0L,
    ): Long = withContext(Dispatchers.IO) {
        if (!hasPermissions()) return@withContext 0L
        val targetCalId = if (form.calendarId > 0) form.calendarId else getOrCreateDefaultCalendarId()
        val zone = if (form.isAllDay) ZoneId.systemDefault() else runCatching { ZoneId.of(form.timezone) }.getOrDefault(ZoneId.systemDefault())

        val startMillis: Long
        val endMillis: Long
        val timezone: String

        if (form.isAllDay) {
            startMillis = form.startDateTime.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val endLocalDate = form.endDateTime.toLocalDate()
            val exclusiveEnd = if (endLocalDate.isAfter(form.startDateTime.toLocalDate())) endLocalDate else form.startDateTime.toLocalDate().plusDays(1)
            endMillis = exclusiveEnd.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            timezone = "UTC"
        } else {
            startMillis = form.startDateTime.atZone(zone).toInstant().toEpochMilli()
            val endZoned = form.endDateTime.atZone(zone)
            endMillis = if (endZoned.toInstant().toEpochMilli() > startMillis) endZoned.toInstant().toEpochMilli() else startMillis + 3600000L
            timezone = zone.id
        }

        val availabilityValue = when (form.availability) {
            Availability.Busy -> CalendarContract.Events.AVAILABILITY_BUSY
            Availability.Free -> CalendarContract.Events.AVAILABILITY_FREE
            Availability.Tentative -> CalendarContract.Events.AVAILABILITY_TENTATIVE
        }
        val accessValue = when (form.accessLevel) {
            AccessLevel.Public -> CalendarContract.Events.ACCESS_PUBLIC
            AccessLevel.Private -> CalendarContract.Events.ACCESS_PRIVATE
            AccessLevel.Confidential -> CalendarContract.Events.ACCESS_CONFIDENTIAL
            AccessLevel.Default -> CalendarContract.Events.ACCESS_DEFAULT
        }
        val statusValue = when (form.status) {
            EventStatus.Confirmed -> CalendarContract.Events.STATUS_CONFIRMED
            EventStatus.Tentative -> CalendarContract.Events.STATUS_TENTATIVE
            EventStatus.Cancelled -> CalendarContract.Events.STATUS_CANCELED
        }

        // Combine plain minutes reminders with set-time rules (approximated as
        // minutes-before so other calendar apps still show them).
        val allReminderMinutes = buildList {
            addAll(form.reminders)
            if (form.setTimeReminders.isNotEmpty()) {
                val startMinuteOfDay = runCatching {
                    Instant.ofEpochMilli(startMillis).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
                }.getOrDefault(9 * 60)
                form.setTimeReminders.forEach { rule ->
                    add(rule.toApproximateMinutes(startMinuteOfDay))
                }
            }
        }.filter { it >= 0 }.distinct()

        val durationString = if (form.isAllDay) {
            "P" + ((endMillis - startMillis) / (86400 * 1000L)).coerceAtLeast(1) + "D"
        } else {
            "P" + ((endMillis - startMillis) / 1000L).coerceAtLeast(60) + "S"
        }

        val eventId: Long

        when {
            // New event creation
            form.eventId == null || form.eventId == 0L -> {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, targetCalId)
                    put(CalendarContract.Events.TITLE, form.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, form.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, form.location.trim())
                    put(CalendarContract.Events.ALL_DAY, if (form.isAllDay) 1 else 0)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    if (form.rrule.isNullOrBlank()) {
                        put(CalendarContract.Events.DTEND, endMillis)
                    } else {
                        put(CalendarContract.Events.RRULE, form.rrule)
                        put(CalendarContract.Events.DURATION, durationString)
                    }
                    if (form.exDates.isNotEmpty()) {
                        put(CalendarContract.Events.EXDATE, joinExDates(form.exDates, timezone))
                    }
                    if (form.rDates.isNotEmpty()) {
                        put(CalendarContract.Events.RDATE, joinExDates(form.rDates.toSet(), timezone))
                    }
                    put(CalendarContract.Events.EVENT_TIMEZONE, timezone)
                    put(CalendarContract.Events.STATUS, statusValue)
                    put(CalendarContract.Events.AVAILABILITY, availabilityValue)
                    put(CalendarContract.Events.ACCESS_LEVEL, accessValue)
                    put(CalendarContract.Events.HAS_ALARM, if (allReminderMinutes.isNotEmpty()) 1 else 0)
                    if (form.color != null && form.color != 0) {
                        put(CalendarContract.Events.EVENT_COLOR, form.color)
                    }
                }
                val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                eventId = uri?.lastPathSegment?.toLongOrNull() ?: 0L
                if (eventId > 0) replaceAttendees(eventId, form.attendees)
                if (eventId > 0 && !form.rrule.isNullOrBlank()) ensureLocalSyncId(eventId, null)
            }

            // Scoped Edit: Only this event (Single occurrence exception)
            scope == RecurringWriteScope.ThisEvent && occurrenceBeginMillis > 0L -> {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, occurrenceBeginMillis)
                    put(CalendarContract.Events.TITLE, form.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, form.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, form.location.trim())
                    put(CalendarContract.Events.ALL_DAY, if (form.isAllDay) 1 else 0)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    put(CalendarContract.Events.DURATION, durationString)
                    put(CalendarContract.Events.EVENT_TIMEZONE, timezone)
                    put(CalendarContract.Events.STATUS, statusValue)
                    put(CalendarContract.Events.AVAILABILITY, availabilityValue)
                    put(CalendarContract.Events.ACCESS_LEVEL, accessValue)
                    put(CalendarContract.Events.HAS_ALARM, if (allReminderMinutes.isNotEmpty()) 1 else 0)
                    if (form.color != null && form.color != 0) {
                        put(CalendarContract.Events.EVENT_COLOR, form.color)
                    }
                }
                val newExceptionId = insertExceptionEvent(form.eventId, values)
                eventId = if (newExceptionId > 0) newExceptionId else form.eventId
                if (eventId > 0 && eventId != form.eventId) {
                    replaceAttendees(eventId, form.attendees)
                }
            }

            // Scoped Edit: This and following occurrences
            scope == RecurringWriteScope.ThisAndFollowing && occurrenceBeginMillis > 0L -> {
                // 1. Truncate existing series RRULE
                val oldRRule = queryRrule(form.eventId)
                val seriesStart = rawDtStart(form.eventId) ?: occurrenceBeginMillis
                val remainingRule = form.rrule?.let {
                    rruleFromOccurrenceOnward(it, Instant.ofEpochMilli(seriesStart).atZone(ZoneOffset.UTC).toLocalDate(), Instant.ofEpochMilli(occurrenceBeginMillis).atZone(ZoneOffset.UTC).toLocalDate())
                }
                if (!oldRRule.isNullOrBlank()) {
                    val truncated = rruleTruncatedAt(oldRRule, occurrenceBeginMillis - 1)
                    val updateValues = ContentValues().apply {
                        put(CalendarContract.Events.RRULE, truncated)
                    }
                    context.contentResolver.update(
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, form.eventId),
                        updateValues,
                        null,
                        null,
                    )
                }

                // 2. Insert new series starting from this occurrence
                val newValues = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, targetCalId)
                    put(CalendarContract.Events.TITLE, form.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, form.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, form.location.trim())
                    put(CalendarContract.Events.ALL_DAY, if (form.isAllDay) 1 else 0)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    if (remainingRule.isNullOrBlank()) {
                        put(CalendarContract.Events.DTEND, endMillis)
                    } else {
                        put(CalendarContract.Events.RRULE, remainingRule)
                        put(CalendarContract.Events.DURATION, durationString)
                    }
                    // Exclusions on or after the split stay with the new tail.
                    val tailExDates = form.exDates.filter { it >= occurrenceBeginMillis }
                    if (tailExDates.isNotEmpty()) {
                        put(CalendarContract.Events.EXDATE, joinExDates(tailExDates.toSet(), timezone))
                    }
                    put(CalendarContract.Events.EVENT_TIMEZONE, timezone)
                    put(CalendarContract.Events.STATUS, statusValue)
                    put(CalendarContract.Events.AVAILABILITY, availabilityValue)
                    put(CalendarContract.Events.ACCESS_LEVEL, accessValue)
                    put(CalendarContract.Events.HAS_ALARM, if (allReminderMinutes.isNotEmpty()) 1 else 0)
                    if (form.color != null && form.color != 0) {
                        put(CalendarContract.Events.EVENT_COLOR, form.color)
                    }
                }
                val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, newValues)
                eventId = uri?.lastPathSegment?.toLongOrNull() ?: form.eventId
                if (eventId > 0 && eventId != form.eventId) {
                    replaceAttendees(eventId, form.attendees)
                }
            }

            // Scope: All events (Master update)
            else -> {
                eventId = form.eventId
                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, targetCalId)
                    put(CalendarContract.Events.TITLE, form.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, form.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, form.location.trim())
                    put(CalendarContract.Events.ALL_DAY, if (form.isAllDay) 1 else 0)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    if (form.rrule.isNullOrBlank()) {
                        put(CalendarContract.Events.DTEND, endMillis)
                        putNull(CalendarContract.Events.RRULE)
                        putNull(CalendarContract.Events.DURATION)
                    } else {
                        putNull(CalendarContract.Events.DTEND)
                        put(CalendarContract.Events.RRULE, form.rrule)
                        put(CalendarContract.Events.DURATION, durationString)
                    }
                    if (form.exDates.isNotEmpty()) {
                        put(CalendarContract.Events.EXDATE, joinExDates(form.exDates, timezone))
                    } else {
                        putNull(CalendarContract.Events.EXDATE)
                    }
                    if (form.rDates.isNotEmpty()) {
                        put(CalendarContract.Events.RDATE, joinExDates(form.rDates.toSet(), timezone))
                    } else {
                        putNull(CalendarContract.Events.RDATE)
                    }
                    put(CalendarContract.Events.EVENT_TIMEZONE, timezone)
                    put(CalendarContract.Events.STATUS, statusValue)
                    put(CalendarContract.Events.AVAILABILITY, availabilityValue)
                    put(CalendarContract.Events.ACCESS_LEVEL, accessValue)
                    put(CalendarContract.Events.HAS_ALARM, if (allReminderMinutes.isNotEmpty()) 1 else 0)
                    if (form.color != null && form.color != 0) {
                        put(CalendarContract.Events.EVENT_COLOR, form.color)
                    } else {
                        // "Calendar colour": drop any colour the event had before.
                        putNull(CalendarContract.Events.EVENT_COLOR)
                    }
                }
                context.contentResolver.update(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                    values,
                    null,
                    null,
                )
                replaceAttendees(eventId, form.attendees)
                if (!form.rrule.isNullOrBlank()) ensureLocalSyncId(eventId, null)
            }
        }

        replaceReminderRows(eventId, allReminderMinutes)

        // Remember the exact set-time rules for re-editing (the provider only
        // stores the approximated minutes).
        val settings = AppSettings(context)
        val current = settings.setTimeReminders.toMutableMap()
        if (form.setTimeReminders.isEmpty()) {
            current.remove(eventId)
        } else {
            current[eventId] = form.setTimeReminders
        }
        settings.setTimeReminders = current

        // Arm next alarm and trigger sync
        ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
        syncGoogleCalendar()

        eventId
    }

    /**
     * Turns an all-day event (or one occurrence of an all-day series) into a
     * timed event at [newBeginMillis]–[newEndMillis] in the device time zone.
     */
    suspend fun convertToTimed(
        eventId: Long,
        occurrenceBeginMillis: Long,
        newBeginMillis: Long,
        newEndMillis: Long,
        scope: RecurringWriteScope,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext false
        val raw = queryRawEvent(eventId) ?: return@withContext false
        val isRecurring = !raw.getAsString(CalendarContract.Events.RRULE).isNullOrBlank()
        val values = ContentValues().apply {
            put(CalendarContract.Events.ALL_DAY, 0)
            put(CalendarContract.Events.DTSTART, newBeginMillis)
            put(CalendarContract.Events.DTEND, newEndMillis)
            putNull(CalendarContract.Events.DURATION)
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
        val ok = try {
            if (isRecurring && scope == RecurringWriteScope.ThisEvent) {
                values.put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, occurrenceBeginMillis)
                // The provider derives DTEND from the series' duration for exceptions.
                values.remove(CalendarContract.Events.DTEND)
                values.remove(CalendarContract.Events.DURATION)
                insertExceptionEvent(eventId, values) > 0
            } else {
                context.contentResolver.update(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                    values, null, null,
                ) > 0
            }
        } catch (_: Exception) {
            false
        }
        if (ok) {
            ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
            syncGoogleCalendar()
        }
        ok
    }

    /** Restores a series' recurrence rule (undo of a ThisAndFollowing split). */
    suspend fun restoreRrule(eventId: Long, rrule: String): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.update(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                ContentValues().apply { put(CalendarContract.Events.RRULE, rrule) },
                null, null,
            ) > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun queryRrule(eventId: Long): String? {
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(uri, arrayOf(CalendarContract.Events.RRULE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    return cursor.getString(0)
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private fun rawDtStart(eventId: Long): Long? {
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(uri, arrayOf(CalendarContract.Events.DTSTART), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) return cursor.getLong(0)
            }
        } catch (_: Exception) {}
        return null
    }

    /** Deletes and re-inserts the reminder rows of [eventId]. */
    private fun replaceReminderRows(eventId: Long, minutesList: List<Int>) {
        if (eventId <= 0) return
        try {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
            )
            minutesList.filter { it >= 0 }.distinct().forEach { min ->
                val rVal = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, min)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rVal)
            }
        } catch (_: Exception) {}
    }

    /**
     * Writes one .ics file per enabled calendar into the user-chosen backup
     * folder. Returns true when every file was written.
     */
    suspend fun runAutoBackupToChosenFolder(): Boolean = withContext(Dispatchers.IO) {
        val dirUri = settings.autoBackupDirUri ?: return@withContext false
        try {
            val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, Uri.parse(dirUri))
                ?: return@withContext false
            val calIds = getCalendars().filter { it.isEnabled }.map { it.id }.toSet()
            if (calIds.isEmpty()) return@withContext false
            val ics = exportCalendarIcs(calIds)
            if (ics.isBlank()) return@withContext false
            val name = "calendar_backup_${LocalDate.now()}.ics"
            val doc = tree.findFile(name) ?: tree.createFile("text/calendar", name) ?: return@withContext false
            context.contentResolver.openOutputStream(doc.uri)?.use { os ->
                os.write(ics.toByteArray(Charsets.UTF_8))
            } ?: return@withContext false
            settings.lastAutoBackupMillis = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Serialises EXDATE instants for the provider (comma-separated UTC basic values). */
    private fun joinExDates(exDates: Set<Long>, zone: String): String =
        exDates.joinToString(",") { millis ->
            Instant.ofEpochMilli(millis).toUtcBasic()
        }

    /** Replaces the attendee rows of an event. Best-effort (synced calendars may refuse). */
    private fun replaceAttendees(eventId: Long, attendees: List<Attendee>) {
        if (attendees.isEmpty()) return
        try {
            context.contentResolver.delete(
                CalendarContract.Attendees.CONTENT_URI,
                "${CalendarContract.Attendees.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
            )
            attendees.forEach { attendee ->
                val values = ContentValues().apply {
                    put(CalendarContract.Attendees.EVENT_ID, eventId)
                    put(CalendarContract.Attendees.ATTENDEE_NAME, attendee.name)
                    put(CalendarContract.Attendees.ATTENDEE_EMAIL, attendee.email ?: attendee.name)
                    put(CalendarContract.Attendees.ATTENDEE_RELATIONSHIP, when (attendee.relationship) {
                        AttendeeRelationship.Organizer -> CalendarContract.Attendees.RELATIONSHIP_ORGANIZER
                        AttendeeRelationship.Performer -> CalendarContract.Attendees.RELATIONSHIP_PERFORMER
                        AttendeeRelationship.Speaker -> CalendarContract.Attendees.RELATIONSHIP_SPEAKER
                        else -> CalendarContract.Attendees.RELATIONSHIP_ATTENDEE
                    })
                    put(CalendarContract.Attendees.ATTENDEE_TYPE, when (attendee.type) {
                        AttendeeType.Optional -> CalendarContract.Attendees.TYPE_OPTIONAL
                        AttendeeType.Resource -> CalendarContract.Attendees.TYPE_RESOURCE
                        else -> CalendarContract.Attendees.TYPE_REQUIRED
                    })
                    put(CalendarContract.Attendees.ATTENDEE_STATUS, when (attendee.status) {
                        AttendeeStatus.Accepted -> CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED
                        AttendeeStatus.Declined -> CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
                        AttendeeStatus.Tentative -> CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE
                        else -> CalendarContract.Attendees.ATTENDEE_STATUS_INVITED
                    })
                }
                try {
                    context.contentResolver.insert(CalendarContract.Attendees.CONTENT_URI, values)
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    suspend fun deleteEvent(eventId: Long): Boolean = withContext(Dispatchers.IO) {
        deleteEventScoped(eventId, RecurringWriteScope.AllEvents, 0L)
    }

    suspend fun deleteEventScoped(
        eventId: Long,
        scope: RecurringWriteScope,
        occurrenceBeginMillis: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext false

        val success: Boolean = when {
            scope == RecurringWriteScope.ThisEvent && occurrenceBeginMillis > 0L -> {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, occurrenceBeginMillis)
                    put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CANCELED)
                }
                insertExceptionEvent(eventId, values) > 0
            }
            scope == RecurringWriteScope.ThisAndFollowing && occurrenceBeginMillis > 0L -> {
                val oldRRule = queryRrule(eventId)
                if (!oldRRule.isNullOrBlank()) {
                    val truncated = rruleTruncatedAt(oldRRule, occurrenceBeginMillis - 1)
                    val updateValues = ContentValues().apply {
                        put(CalendarContract.Events.RRULE, truncated)
                    }
                    val updated = context.contentResolver.update(
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                        updateValues,
                        null,
                        null,
                    )
                    updated > 0
                } else {
                    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
                    context.contentResolver.delete(uri, null, null) > 0
                }
            }
            else -> {
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
                context.contentResolver.delete(uri, null, null) > 0
            }
        }

        if (success) {
            ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
            syncGoogleCalendar()
        }
        success
    }

    suspend fun exportCalendarIcs(calendarIds: Set<Long>? = null): String = withContext(Dispatchers.IO) {
        if (!hasPermissions()) return@withContext ""
        val targetIds = calendarIds ?: getCalendars().filter { it.isEnabled }.map { it.id }.toSet()
        if (targetIds.isEmpty()) return@withContext ""

        val placeholders = targetIds.joinToString(",") { "?" }
        val rows = readExportRows(
            "${CalendarContract.Events.CALENDAR_ID} IN ($placeholders)",
            targetIds.map { it.toString() }.toTypedArray(),
        )
        IcsWriter().writeCalendar(toIcsEvents(rows))
    }

    /**
     * One event as .ics, or null when it cannot be read. A recurring event
     * comes with the exceptions of its series; a single changed or cancelled
     * occurrence comes with the series it belongs to.
     */
    suspend fun exportEventIcs(eventId: Long): String? = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext null
        val own = readExportRows("${CalendarContract.Events._ID} = ?", arrayOf(eventId.toString()))
            .firstOrNull() ?: return@withContext null
        if (own.uid?.startsWith("contact:") == true) return@withContext null
        val seriesId = own.originalId ?: own.eventId
        val series = readExportRows(
            "${CalendarContract.Events._ID} = ? OR ${CalendarContract.Events.ORIGINAL_ID} = ?",
            arrayOf(seriesId.toString(), seriesId.toString()),
        )
        // One changed or cancelled occurrence is shared together with its series.
        val selected = if (own.originalInstanceTime != null) {
            series.filter { it.eventId == seriesId || it.eventId == own.eventId }
        } else {
            series
        }
        IcsWriter().writeCalendar(toIcsEvents(selected))
    }

    /** One `Events` row on its way to a VEVENT. */
    private class ExportRow(
        val eventId: Long,
        /** The series this row is an exception of; null for ordinary events and series. */
        val originalId: Long?,
        /** When the replaced occurrence originally started; null for ordinary events and series. */
        val originalInstanceTime: Long?,
        val originalAllDay: Boolean,
        /** The iCalendar UID, stored by this app on import or by a sync adapter. */
        val uid: String?,
        val title: String,
        val description: String?,
        val location: String?,
        val start: Long,
        val end: Long,
        val isAllDay: Boolean,
        val rrule: String?,
        val exDates: List<Long>,
        val rDates: List<Long>,
        val zoneId: String,
        val status: EventStatus,
        val availability: Availability,
        val color: Int?,
    )

    private fun readExportRows(selection: String, args: Array<String>): List<ExportRow> {
        val proj = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.DURATION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.RDATE,
            CalendarContract.Events.EXDATE,
            CalendarContract.Events.EVENT_TIMEZONE,
            CalendarContract.Events.STATUS,
            CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.EVENT_COLOR,
            CalendarContract.Events.ORIGINAL_ID,
            CalendarContract.Events.ORIGINAL_INSTANCE_TIME,
            CalendarContract.Events.ORIGINAL_ALL_DAY,
            CalendarContract.Events.UID_2445,
            CalendarContract.Events._SYNC_ID,
        )

        val rows = mutableListOf<ExportRow>()
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                proj,
                selection,
                args,
                "${CalendarContract.Events.DTSTART} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val titleCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val descCol = cursor.getColumnIndex(CalendarContract.Events.DESCRIPTION)
                val locCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                val startCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val endCol = cursor.getColumnIndex(CalendarContract.Events.DTEND)
                val durationCol = cursor.getColumnIndex(CalendarContract.Events.DURATION)
                val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Events.ALL_DAY)
                val rruleCol = cursor.getColumnIndex(CalendarContract.Events.RRULE)
                val rdateCol = cursor.getColumnIndex(CalendarContract.Events.RDATE)
                val exdateCol = cursor.getColumnIndex(CalendarContract.Events.EXDATE)
                val tzCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_TIMEZONE)
                val statusCol = cursor.getColumnIndex(CalendarContract.Events.STATUS)
                val availCol = cursor.getColumnIndex(CalendarContract.Events.AVAILABILITY)
                val colorCol = cursor.getColumnIndex(CalendarContract.Events.EVENT_COLOR)
                val originalIdCol = cursor.getColumnIndex(CalendarContract.Events.ORIGINAL_ID)
                val originalTimeCol = cursor.getColumnIndex(CalendarContract.Events.ORIGINAL_INSTANCE_TIME)
                val originalAllDayCol = cursor.getColumnIndex(CalendarContract.Events.ORIGINAL_ALL_DAY)
                val uidCol = cursor.getColumnIndex(CalendarContract.Events.UID_2445)
                val syncCol = cursor.getColumnIndex(CalendarContract.Events._SYNC_ID)

                fun text(col: Int): String? = if (col != -1 && !cursor.isNull(col)) cursor.getString(col) else null
                fun number(col: Int): Long? = if (col != -1 && !cursor.isNull(col)) cursor.getLong(col) else null

                while (cursor.moveToNext()) {
                    val start = cursor.getLong(startCol)
                    val isAllDay = cursor.getInt(allDayCol) == 1
                    val duration = text(durationCol)?.let { icsDurationMillis(it.trim().uppercase()) }
                    val end = number(endCol)?.takeIf { it > start }
                        ?: duration?.takeIf { it > 0L }?.let { start + it }
                        ?: (start + if (isAllDay) 86_400_000L else 3_600_000L)
                    val zoneId = text(tzCol) ?: ZoneId.systemDefault().id
                    val status = when (if (statusCol != -1) cursor.getInt(statusCol) else CalendarContract.Events.STATUS_CONFIRMED) {
                        CalendarContract.Events.STATUS_TENTATIVE -> EventStatus.Tentative
                        CalendarContract.Events.STATUS_CANCELED -> EventStatus.Cancelled
                        else -> EventStatus.Confirmed
                    }
                    val availability = when (if (availCol != -1) cursor.getInt(availCol) else CalendarContract.Events.AVAILABILITY_BUSY) {
                        CalendarContract.Events.AVAILABILITY_FREE -> Availability.Free
                        CalendarContract.Events.AVAILABILITY_TENTATIVE -> Availability.Tentative
                        else -> Availability.Busy
                    }
                    rows += ExportRow(
                        eventId = cursor.getLong(idCol),
                        originalId = number(originalIdCol),
                        originalInstanceTime = number(originalTimeCol),
                        originalAllDay = number(originalAllDayCol) == 1L,
                        uid = text(uidCol) ?: text(syncCol),
                        title = cursor.getString(titleCol) ?: "",
                        description = text(descCol),
                        location = text(locCol),
                        start = start,
                        end = end,
                        isAllDay = isAllDay,
                        rrule = text(rruleCol),
                        exDates = parseProviderExDates(text(exdateCol), zoneId),
                        rDates = parseProviderExDates(text(rdateCol), zoneId),
                        zoneId = zoneId,
                        status = status,
                        availability = availability,
                        color = if (colorCol != -1 && !cursor.isNull(colorCol)) cursor.getInt(colorCol) else null,
                    )
                }
            }
        } catch (_: Exception) {}
        return rows
    }

    /**
     * Turns event rows into VEVENTs. An exception carries the UID of its
     * series and a `RECURRENCE-ID`; a cancelled one becomes `STATUS:CANCELLED`.
     * Contact birthdays are left out (they are regenerated from the contacts).
     * An exception whose series is not part of the export is dropped when it
     * only cancels an occurrence, and kept as a plain event otherwise.
     */
    private fun toIcsEvents(rows: List<ExportRow>): List<IcsEvent> {
        val own = rows.filterNot { it.uid?.startsWith("contact:") == true }
        val uids = own.associate {
            it.eventId to (it.uid?.takeIf { id -> id.isNotBlank() } ?: "cal-event-${it.eventId}@calendar.local")
        }
        val seriesIds = own.filter { it.originalInstanceTime == null }.map { it.eventId }.toSet()

        return own.mapNotNull { row ->
            val isException = row.originalInstanceTime != null
            val seriesId = row.originalId
            val linked = isException && seriesId != null && seriesId in seriesIds
            if (isException && !linked && row.status == EventStatus.Cancelled) return@mapNotNull null
            IcsEvent(
                uid = if (linked) uids.getValue(seriesId!!) else uids.getValue(row.eventId),
                summary = row.title,
                startEpochMillis = row.start,
                endEpochMillis = row.end,
                isAllDay = row.isAllDay,
                zoneId = row.zoneId,
                // A changed occurrence is a single event: the rule and the dates stay with the series.
                recurrenceRule = if (isException) null else row.rrule,
                exDates = if (isException) emptyList() else row.exDates,
                rDates = if (isException) emptyList() else row.rDates,
                recurrenceIdMillis = if (linked) row.originalInstanceTime else null,
                recurrenceIdAllDay = row.originalAllDay,
                attendees = queryAttendees(row.eventId),
                location = row.location,
                description = row.description,
                reminderMinutes = queryReminders(row.eventId).map { it.minutes },
                status = row.status,
                availability = row.availability,
                color = row.color,
            )
        }
    }
    /** Account name and type of the calendar [calendarId] belongs to. */
    private fun accountOfCalendar(calendarId: Long): Pair<String, String>? {
        return try {
            context.contentResolver.query(
                ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
                arrayOf(CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: "Local"
                    val type = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: CalendarContract.ACCOUNT_TYPE_LOCAL
                    name to type
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Gives a local series the sync id the provider needs to expand its
     * exceptions: without one, inserting an exception makes the provider drop
     * the series' other occurrences from its Instances table. Only the local
     * account is touched (synced calendars already carry a server sync id);
     * the id is written with sync-adapter parameters, the only way the
     * provider accepts it. Returns the sync id in effect, or null.
     */
    private fun ensureLocalSyncId(eventId: Long, preferredUid: String?): String? {
        var existingSyncId: String? = null
        var existingUid: String? = null
        var calendarId = 0L
        try {
            context.contentResolver.query(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                arrayOf(
                    CalendarContract.Events._SYNC_ID,
                    CalendarContract.Events.UID_2445,
                    CalendarContract.Events.CALENDAR_ID,
                ),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    existingSyncId = cursor.getString(0)?.takeIf { it.isNotBlank() }
                    existingUid = cursor.getString(1)?.takeIf { it.isNotBlank() }
                    calendarId = cursor.getLong(2)
                }
            }
        } catch (_: Exception) {}
        if (existingSyncId != null) return existingSyncId
        if (calendarId <= 0L) return null
        val (accountName, accountType) = accountOfCalendar(calendarId) ?: return null
        if (!accountType.equals(CalendarContract.ACCOUNT_TYPE_LOCAL, ignoreCase = true)) return null

        val syncId = preferredUid?.takeIf { it.isNotBlank() } ?: existingUid ?: "local-$eventId@calendar.local"
        val syncUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            .buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
            .build()
        val updated = try {
            context.contentResolver.update(
                syncUri,
                ContentValues().apply { put(CalendarContract.Events._SYNC_ID, syncId) },
                null, null,
            ) > 0
        } catch (_: Exception) {
            false
        }
        if (!updated) return null
        if (existingUid == null) {
            try {
                context.contentResolver.update(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                    ContentValues().apply { put(CalendarContract.Events.UID_2445, syncId) },
                    null, null,
                )
            } catch (_: Exception) {}
        }
        return syncId
    }

    /**
     * Inserts one changed or cancelled occurrence of the series [masterId] and
     * returns the new row id (0 on failure). The provider derives the
     * exception's end from the series' duration and stamps the original
     * fields itself, so callers must not supply them.
     */
    private fun insertExceptionEvent(masterId: Long, values: ContentValues): Long {
        ensureLocalSyncId(masterId, values.getAsString(CalendarContract.Events.UID_2445))
        values.remove(CalendarContract.Events.ORIGINAL_ALL_DAY)
        return try {
            context.contentResolver.insert(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_EXCEPTION_URI, masterId),
                values,
            )?.lastPathSegment?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /** Parses the provider's EXDATE column (comma-separated values) into UTC millis. */
    private fun parseProviderExDates(raw: String?, zoneId: String): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        return raw.split(',').mapNotNull { part ->
            val clean = part.trim().uppercase()
            if (clean.isBlank()) return@mapNotNull null
            try {
                if (clean.contains("T")) {
                    Instant.from(
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
                            .withZone(ZoneOffset.UTC).parse(clean),
                    ).toEpochMilli()
                } else {
                    LocalDate.parse(clean, java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd", java.util.Locale.US))
                        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }
            } catch (_: Exception) {
                try {
                    java.time.LocalDateTime.parse(clean.removeSuffix("Z"), java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", java.util.Locale.US))
                        .atZone(zone).toInstant().toEpochMilli()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
    /**
     * Imports parsed .ics events, skipping duplicates (same UID already stored
     * in the target calendar, or same title + start time within 60 seconds).
     * Keeps EXDATE, RDATE, colours, guests and the calendar choice. Changed or
     * cancelled single occurrences (`RECURRENCE-ID`) become exceptions of the
     * series with the same UID.
     */
    suspend fun importIcs(
        icsContent: String,
        targetCalendarId: Long,
        skipDuplicates: Boolean = true,
    ): Int = withContext(Dispatchers.IO) {
        if (!hasPermissions() || icsContent.isBlank()) return@withContext 0
        val parsed = IcsParser().parse(icsContent)
        if (parsed.isEmpty()) return@withContext 0
        val series = parsed.filter { it.recurrenceIdMillis == null }
        val exceptions = parsed.filter { it.recurrenceIdMillis != null }

        // Existing fingerprints for duplicate detection
        val (existingUids, existingFingerprints) = existingKeys(targetCalendarId)
        // Series by UID: the ones already in the calendar and the ones imported just now.
        val seriesIds = querySeriesIds(targetCalendarId)
        val knownExceptions = queryExceptionKeys(seriesIds)

        suspend fun importSingle(event: ParsedIcsEvent): Long {
            val zone = zoneFor(event)
            val startLocal = Instant.ofEpochMilli(event.startEpochMillis).atZone(zone).toLocalDateTime()
            val endLocal = Instant.ofEpochMilli(event.endEpochMillis).atZone(zone).toLocalDateTime()

            val form = EventForm(
                calendarId = targetCalendarId,
                title = event.summary,
                description = event.description.orEmpty(),
                location = event.location.orEmpty(),
                startDateTime = startLocal,
                endDateTime = endLocal,
                isAllDay = event.isAllDay,
                rrule = event.recurrenceRule,
                exDates = event.exDates.toSet(),
                rDates = event.rDates,
                reminders = event.reminderMinutes,
                attendees = event.attendees,
                status = event.status,
                availability = event.availability,
                color = event.color,
                timezone = if (event.isAllDay) ZoneId.systemDefault().id else event.zoneId,
            )
            val id = saveEventAdvanced(form, RecurringWriteScope.AllEvents, 0L)
            if (id > 0) {
                existingFingerprints.add(fingerprintOf(event))
                event.uid?.let { uid ->
                    existingUids.add(uid)
                    seriesIds[uid] = id
                    // UID_2445 is writable by any app; _SYNC_ID is not (see ensureLocalSyncId).
                    try {
                        context.contentResolver.update(
                            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
                            ContentValues().apply { put(CalendarContract.Events.UID_2445, uid) },
                            null, null,
                        )
                    } catch (_: Exception) {}
                    if (!event.recurrenceRule.isNullOrBlank()) ensureLocalSyncId(id, uid)
                }
            }
            return id
        }

        var count = 0
        for (event in series) {
            if (skipDuplicates) {
                val uidHit = event.uid != null && event.uid in existingUids
                val fpHit = fingerprintOf(event) in existingFingerprints
                if (uidHit || fpHit) continue
            }
            if (importSingle(event) > 0) count++
        }

        for (event in exceptions) {
            val seriesId = event.uid?.let { seriesIds[it] }
            if (seriesId != null) {
                val key = exceptionKey(event)
                if (skipDuplicates && key in knownExceptions) continue
                val id = insertException(seriesId, event)
                if (id > 0) {
                    knownExceptions.add(key)
                    count++
                }
            } else {
                // No series to attach to: a bare cancellation has nothing left to cancel,
                // a changed occurrence is still worth keeping as a single event.
                if (event.status == EventStatus.Cancelled) continue
                if (skipDuplicates) {
                    val uidHit = event.uid != null && event.uid in existingUids
                    val fpHit = fingerprintOf(event) in existingFingerprints
                    if (uidHit || fpHit) continue
                }
                if (importSingle(event) > 0) count++
            }
        }

        if (count > 0) {
            ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
            syncGoogleCalendar()
        }
        count
    }

    /** Wall-clock fields are interpreted in the event's own zone when it is saved. */
    private fun zoneFor(event: ParsedIcsEvent): ZoneId =
        if (event.isAllDay) {
            ZoneId.systemDefault()
        } else {
            runCatching { ZoneId.of(event.zoneId) }.getOrDefault(ZoneId.systemDefault())
        }

    private fun fingerprintOf(event: ParsedIcsEvent): String = "${event.summary}:${event.startEpochMillis / 60000L}"

    private fun exceptionKey(event: ParsedIcsEvent): String = "${event.uid}@${event.recurrenceIdMillis}"

    /** The recurring series of [targetCalendarId] by UID. */
    private fun querySeriesIds(targetCalendarId: Long): MutableMap<String, Long> {
        val result = mutableMapOf<String, Long>()
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events._ID,
                    CalendarContract.Events.UID_2445,
                    CalendarContract.Events._SYNC_ID,
                ),
                "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.ORIGINAL_INSTANCE_TIME} IS NULL",
                arrayOf(targetCalendarId.toString()),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val uidCol = cursor.getColumnIndex(CalendarContract.Events.UID_2445)
                val syncCol = cursor.getColumnIndex(CalendarContract.Events._SYNC_ID)
                while (cursor.moveToNext()) {
                    val uid = (if (uidCol != -1 && !cursor.isNull(uidCol)) cursor.getString(uidCol) else null)
                        ?: (if (syncCol != -1 && !cursor.isNull(syncCol)) cursor.getString(syncCol) else null)
                    if (!uid.isNullOrBlank()) result[uid] = cursor.getLong(idCol)
                }
            }
        } catch (_: Exception) {}
        return result
    }

    /** "seriesUid@originalStart" of the exceptions already stored for the known series. */
    private fun queryExceptionKeys(seriesIds: Map<String, Long>): MutableSet<String> {
        val keys = mutableSetOf<String>()
        if (seriesIds.isEmpty()) return keys
        val uidById = seriesIds.entries.associate { (uid, id) -> id to uid }
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.ORIGINAL_ID, CalendarContract.Events.ORIGINAL_INSTANCE_TIME),
                "${CalendarContract.Events.ORIGINAL_INSTANCE_TIME} IS NOT NULL",
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.isNull(0) || cursor.isNull(1)) continue
                    val uid = uidById[cursor.getLong(0)] ?: continue
                    keys.add("$uid@${cursor.getLong(1)}")
                }
            }
        } catch (_: Exception) {}
        return keys
    }

    /** Stores one changed or cancelled occurrence as an exception of the series [seriesId]. */
    private fun insertException(seriesId: Long, event: ParsedIcsEvent): Long {
        val zone = zoneFor(event)
        val start = event.startEpochMillis
        val cancelled = event.status == EventStatus.Cancelled
        val values = ContentValues().apply {
            put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, event.recurrenceIdMillis)
            put(CalendarContract.Events.TITLE, event.summary)
            put(CalendarContract.Events.DESCRIPTION, event.description.orEmpty())
            put(CalendarContract.Events.EVENT_LOCATION, event.location.orEmpty())
            put(CalendarContract.Events.ALL_DAY, if (event.isAllDay) 1 else 0)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DURATION, durationIso((event.endEpochMillis - start).coerceAtLeast(60_000L)))
            put(CalendarContract.Events.EVENT_TIMEZONE, if (event.isAllDay) "UTC" else zone.id)
            put(
                CalendarContract.Events.STATUS,
                when (event.status) {
                    EventStatus.Tentative -> CalendarContract.Events.STATUS_TENTATIVE
                    EventStatus.Cancelled -> CalendarContract.Events.STATUS_CANCELED
                    EventStatus.Confirmed -> CalendarContract.Events.STATUS_CONFIRMED
                },
            )
            put(
                CalendarContract.Events.AVAILABILITY,
                when (event.availability) {
                    Availability.Busy -> CalendarContract.Events.AVAILABILITY_BUSY
                    Availability.Free -> CalendarContract.Events.AVAILABILITY_FREE
                    Availability.Tentative -> CalendarContract.Events.AVAILABILITY_TENTATIVE
                },
            )
            put(CalendarContract.Events.HAS_ALARM, if (!cancelled && event.reminderMinutes.isNotEmpty()) 1 else 0)
            if (event.color != null && event.color != 0) {
                put(CalendarContract.Events.EVENT_COLOR, event.color)
            }
            event.uid?.let { put(CalendarContract.Events.UID_2445, it) }
        }
        val id = insertExceptionEvent(seriesId, values)
        if (id > 0 && !cancelled) {
            replaceAttendees(id, event.attendees)
            replaceReminderRows(id, event.reminderMinutes)
        }
        return id
    }
    /** What importing [icsContent] into [targetCalendarId] would do, for the review screen. */
    suspend fun previewIcsImport(icsContent: String, targetCalendarId: Long): ImportPreview = withContext(Dispatchers.IO) {
        val parsed = IcsParser().parse(icsContent)
        if (parsed.isEmpty()) return@withContext ImportPreview(0, 0, null, null)
        val known = if (hasPermissions()) existingKeys(targetCalendarId) else (mutableSetOf<String>() to mutableSetOf())
        val uids = known.first
        val fingerprints = known.second
        // Exceptions of series the calendar already has count as duplicates by series UID + original start.
        val knownExceptions = queryExceptionKeys(if (hasPermissions()) querySeriesIds(targetCalendarId) else emptyMap())
        // Events repeated inside the same file count as duplicates too.
        val seenUids = mutableSetOf<String>()
        val seenFingerprints = mutableSetOf<String>()
        val seenExceptions = mutableSetOf<String>()
        var duplicates = 0
        parsed.forEach { event ->
            val fingerprint = fingerprintOf(event)
            val recurrenceId = event.recurrenceIdMillis
            val isDuplicate = if (recurrenceId != null && event.uid != null) {
                val key = exceptionKey(event)
                key in knownExceptions || key in seenExceptions
            } else {
                (event.uid != null && (event.uid in uids || event.uid in seenUids)) ||
                    fingerprint in fingerprints || fingerprint in seenFingerprints
            }
            if (isDuplicate) duplicates++
            if (recurrenceId != null) seenExceptions.add(exceptionKey(event))
            event.uid?.let { seenUids.add(it) }
            seenFingerprints.add(fingerprint)
        }
        ImportPreview(
            total = parsed.size,
            duplicates = duplicates,
            firstStartMillis = parsed.minOf { it.startEpochMillis },
            lastEndMillis = parsed.maxOf { it.endEpochMillis },
        )
    }

    /** UIDs and "title:start minute" fingerprints already stored in [targetCalendarId]. */
    private fun existingKeys(targetCalendarId: Long): Pair<MutableSet<String>, MutableSet<String>> {
        val uids = mutableSetOf<String>()
        val fingerprints = mutableSetOf<String>()
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.UID_2445,
                    CalendarContract.Events._SYNC_ID,
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                ),
                "${CalendarContract.Events.CALENDAR_ID} = ?",
                arrayOf(targetCalendarId.toString()),
                null,
            )?.use { cursor ->
                val uidCol = cursor.getColumnIndex(CalendarContract.Events.UID_2445)
                val syncCol = cursor.getColumnIndex(CalendarContract.Events._SYNC_ID)
                val titleCol = cursor.getColumnIndex(CalendarContract.Events.TITLE)
                val startCol = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                while (cursor.moveToNext()) {
                    // UID_2445 is what this app stores on import, _SYNC_ID what sync adapters store.
                    if (uidCol != -1 && !cursor.isNull(uidCol)) uids.add(cursor.getString(uidCol))
                    if (syncCol != -1 && !cursor.isNull(syncCol)) uids.add(cursor.getString(syncCol))
                    if (titleCol != -1 && startCol != -1) {
                        val start = cursor.getLong(startCol)
                        val title = cursor.getString(titleCol) ?: ""
                        // Bucket by minute to absorb small import shifts
                        fingerprints.add("$title:${start / 60000L}")
                    }
                }
            }
        } catch (_: Exception) {}
        return uids to fingerprints
    }

    /**
     * Raw event column read used for conflict detection and duplication.
     * Returns null when the event no longer exists.
     */
    suspend fun queryRawEvent(eventId: Long): ContentValues? = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext null
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.EXDATE,
            CalendarContract.Events.EVENT_TIMEZONE,
            CalendarContract.Events.EVENT_COLOR,
            CalendarContract.Events.STATUS,
            CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.ACCESS_LEVEL,
        )
        try {
            context.contentResolver.query(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                projection, null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    return@withContext ContentValues().apply {
                        projection.forEach { col ->
                            val idx = cursor.getColumnIndex(col)
                            if (idx >= 0 && !cursor.isNull(idx)) {
                                when (cursor.getType(idx)) {
                                    android.database.Cursor.FIELD_TYPE_INTEGER -> put(col, cursor.getLong(idx))
                                    android.database.Cursor.FIELD_TYPE_STRING -> put(col, cursor.getString(idx))
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        null
    }

    /** DTSTART of an event — cheap change marker for edit-conflict prompts. */
    suspend fun queryEventDtStart(eventId: Long): Long? =
        queryRawEvent(eventId)?.get(CalendarContract.Events.DTSTART) as? Long

    /**
     * Moves an occurrence of an event in time (drag-to-reschedule).
     * Returns the id of the event that now carries the moved occurrence — a
     * new exception id for [RecurringWriteScope.ThisEvent] — or 0 on failure.
     */
    suspend fun rescheduleEvent(
        eventId: Long,
        newBeginMillis: Long,
        newEndMillis: Long,
        scope: RecurringWriteScope = RecurringWriteScope.AllEvents,
        occurrenceBeginMillis: Long = 0L,
    ): Long = withContext(Dispatchers.IO) {
        val raw = queryRawEvent(eventId) ?: return@withContext 0L
        val isRecurring = !raw.getAsString(CalendarContract.Events.RRULE).isNullOrBlank()
        val isAllDay = raw.getAsInteger(CalendarContract.Events.ALL_DAY) == 1

        val resultId: Long = when {
            // Whole series: shift DTSTART; DURATION keeps the length only if unchanged.
            scope == RecurringWriteScope.AllEvents -> {
                val oldDurationMillis = (raw.get(CalendarContract.Events.DTEND) as? Long)?.let { end ->
                    (end - (raw.get(CalendarContract.Events.DTSTART) as Long)).coerceAtLeast(60_000L)
                } ?: (newEndMillis - newBeginMillis).coerceAtLeast(60_000L)
                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, newBeginMillis)
                    if (isRecurring) {
                        put(CalendarContract.Events.DURATION, durationIso(oldDurationMillis))
                    } else {
                        put(CalendarContract.Events.DTEND, newEndMillis)
                    }
                }
                try {
                    if (context.contentResolver.update(
                            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                            values, null, null,
                        ) > 0
                    ) {
                        eventId
                    } else {
                        0L
                    }
                } catch (_: Exception) {
                    0L
                }
            }

            // One occurrence becomes an exception at the new time.
            scope == RecurringWriteScope.ThisEvent && occurrenceBeginMillis > 0L -> {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, occurrenceBeginMillis)
                    put(CalendarContract.Events.DTSTART, newBeginMillis)
                    put(CalendarContract.Events.DURATION, durationIso((newEndMillis - newBeginMillis).coerceAtLeast(if (isAllDay) 86_400_000L else 60_000L)))
                }
                try {
                    insertExceptionEvent(eventId, values)
                } catch (_: Exception) {
                    0L
                }
            }

            // Split the series and move the tail into a shifted copy.
            scope == RecurringWriteScope.ThisAndFollowing && occurrenceBeginMillis > 0L -> {
                val oldRule = raw.getAsString(CalendarContract.Events.RRULE)
                val seriesStart = raw.get(CalendarContract.Events.DTSTART) as Long
                val splitDate = Instant.ofEpochMilli(occurrenceBeginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                val startDate = Instant.ofEpochMilli(seriesStart).atZone(ZoneOffset.UTC).toLocalDate()
                val tailRule = oldRule?.let { rruleFromOccurrenceOnward(it, startDate, splitDate) }

                if (oldRule.isNullOrBlank()) {
                    // Not a series: nothing "following" to split, move the event itself.
                    0L
                } else {
                    try {
                        context.contentResolver.update(
                            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                            ContentValues().apply { put(CalendarContract.Events.RRULE, rruleTruncatedAt(oldRule, occurrenceBeginMillis - 1)) },
                            null, null,
                        )
                        val tail = ContentValues(raw).apply {
                            remove(CalendarContract.Events._ID)
                            remove(CalendarContract.Events.ORIGINAL_ID)
                            remove(CalendarContract.Events.ORIGINAL_SYNC_ID)
                            remove(CalendarContract.Events.ORIGINAL_INSTANCE_TIME)
                            put(CalendarContract.Events.DTSTART, newBeginMillis)
                            put(CalendarContract.Events.RRULE, tailRule)
                            remove(CalendarContract.Events.DTEND)
                        }
                        context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, tail)
                            ?.lastPathSegment?.toLongOrNull() ?: 0L
                    } catch (_: Exception) {
                        0L
                    }
                }
            }

            else -> 0L
        }

        if (resultId > 0) {
            ReminderAlarmScheduler.rescheduleUpcomingReminders(context)
            syncGoogleCalendar()
        }
        resultId
    }

    /** ISO-8601 duration for the provider: whole days for all-day events, else seconds. */
    private fun durationIso(millis: Long): String =
        if (millis % 86_400_000L == 0L) "P${millis / 86_400_000L}D" else "P${(millis / 1000L).coerceAtLeast(1)}S"

    fun isSystem24HourFormat(): Boolean = android.text.format.DateFormat.is24HourFormat(context)

    /** Maps an instance to the date/time [Event] shape used by the month grid. */
    fun toEvent(inst: EventInstance): Event {
        val zone = ZoneId.systemDefault()
        return if (inst.isAllDay) {
            val startDate = inst.startDate()
            val endDate = inst.endDate()
            Event(
                id = inst.eventId,
                calendarId = inst.calendarId,
                title = inst.title,
                location = inst.location,
                startDate = startDate,
                endDate = endDate,
                startTime = null,
                endTime = null,
                isAllDay = true,
                color = inst.color,
            )
        } else {
            val start = inst.startInstant().atZone(zone)
            val end = inst.endInstant().atZone(zone)
            Event(
                id = inst.eventId,
                calendarId = inst.calendarId,
                title = inst.title,
                location = inst.location,
                startDate = start.toLocalDate(),
                endDate = end.toLocalDate(),
                startTime = start.toLocalTime(),
                endTime = end.toLocalTime(),
                isAllDay = false,
                color = inst.color,
            )
        }
    }

    /** Inserts a copy of [eventId] into [targetCalendarId]; returns the new id. */
    suspend fun duplicateEvent(eventId: Long, targetCalendarId: Long? = null): Long =
        withContext(Dispatchers.IO) {
            val detail = queryEventDetail(eventId, 0L, 0L) ?: return@withContext 0L
            val zone = ZoneId.systemDefault()
            val form = EventForm(
                calendarId = targetCalendarId ?: detail.instance.calendarId,
                title = detail.instance.title,
                description = detail.description.orEmpty(),
                location = detail.instance.location.orEmpty(),
                startDateTime = detail.instance.startInstant().atZone(zone).toLocalDateTime(),
                endDateTime = detail.instance.endInstant().atZone(zone).toLocalDateTime(),
                isAllDay = detail.instance.isAllDay,
                rrule = detail.rrule,
                reminders = detail.reminders.map { it.minutes },
                attendees = detail.attendees,
                availability = detail.availability,
                accessLevel = detail.accessLevel,
                status = detail.status,
                color = detail.instance.color,
                timezone = detail.eventTimezone ?: zone.id,
            )
            saveEventAdvanced(form, RecurringWriteScope.AllEvents, 0L)
        }

    suspend fun moveEventToCalendar(eventId: Long, targetCalendarId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, targetCalendarId)
            }
            try {
                context.contentResolver.update(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                    values, null, null,
                ) > 0
            } catch (_: Exception) {
                false
            }
        }

    suspend fun copyEventToCalendar(eventId: Long, targetCalendarId: Long): Long =
        duplicateEvent(eventId, targetCalendarId)

    /** Sets this device's own attendee status (invitation reply) on an event. */
    suspend fun setSelfAttendeeStatus(eventId: Long, status: AttendeeStatus): Boolean =
        withContext(Dispatchers.IO) {
            if (!hasPermissions() || eventId <= 0) return@withContext false
            val attendeeStatus = when (status) {
                AttendeeStatus.Accepted -> CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED
                AttendeeStatus.Declined -> CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
                AttendeeStatus.Tentative -> CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE
                else -> CalendarContract.Attendees.ATTENDEE_STATUS_INVITED
            }
            val accountEmail = selfAccountEmail(eventId)
            var updated = false
            try {
                if (accountEmail != null) {
                    updated = context.contentResolver.update(
                        CalendarContract.Attendees.CONTENT_URI,
                        ContentValues().apply {
                            put(CalendarContract.Attendees.ATTENDEE_STATUS, attendeeStatus)
                        },
                        "${CalendarContract.Attendees.EVENT_ID} = ? AND ${CalendarContract.Attendees.ATTENDEE_EMAIL} = ?",
                        arrayOf(eventId.toString(), accountEmail),
                    ) > 0
                }
                if (!updated) {
                    // No matching attendee row: write through SELF_ATTENDEE_STATUS.
                    updated = context.contentResolver.update(
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                        ContentValues().apply {
                            put(CalendarContract.Events.SELF_ATTENDEE_STATUS, attendeeStatus)
                        },
                        null, null,
                    ) > 0
                }
            } catch (_: Exception) {}
            if (updated) syncGoogleCalendar()
            updated
        }

    /** The email this device uses for the event's calendar, if any. */
    private suspend fun selfAccountEmail(eventId: Long): String? {
        return try {
            val calId = queryRawEvent(eventId)?.getAsLong(CalendarContract.Events.CALENDAR_ID) ?: return null
            val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calId)
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Calendars.OWNER_ACCOUNT, CalendarContract.Calendars.ACCOUNT_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.takeIf { it.isNotBlank() && it.contains("@") }
                        ?: cursor.getString(1)?.takeIf { it.contains("@") }
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Creates a named local device calendar; returns its id (0 on failure). */
    suspend fun createNamedLocalCalendar(name: String, color: Int): Long =
        withContext(Dispatchers.IO) {
            val accountName = "Local Calendar $name"
            val syncUri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build()
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, name)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, name)
                put(CalendarContract.Calendars.CALENDAR_COLOR, color)
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, accountName)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            }
            try {
                context.contentResolver.insert(syncUri, values)
                    ?.lastPathSegment?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                0L
            }
        }

    /** Updates a calendar's colour. Returns true when written. */
    suspend fun setCalendarColor(calendarId: Long, color: Int): Boolean =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.update(
                    ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
                    ContentValues().apply { put(CalendarContract.Calendars.CALENDAR_COLOR, color) },
                    null, null,
                ) > 0
            } catch (_: Exception) {
                false
            }
        }

    /**
     * Copies contact birthdays / anniversaries / custom dates of device
     * contacts into a dedicated local calendar, keyed by SYNC_ID so repeat
     * runs never duplicate. Returns the number of events (created or kept).
     */
    suspend fun syncContactEvents(): Int = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext 0
        val settings = AppSettings(context)
        val calendarId = settings.contactEventsCalendarId ?: 0L
        if (calendarId <= 0) return@withContext 0

        // Existing sync markers
        val existing = mutableMapOf<String, Long>()
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events._ID, CalendarContract.Events._SYNC_ID),
                "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events._SYNC_ID} LIKE ?",
                arrayOf(calendarId.toString(), "contact:%"),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val syncCol = cursor.getColumnIndexOrThrow(CalendarContract.Events._SYNC_ID)
                while (cursor.moveToNext()) {
                    existing[cursor.getString(syncCol)] = cursor.getLong(idCol)
                }
            }
        } catch (_: Exception) {}

        val seen = mutableSetOf<String>()
        var written = 0
        try {
            context.contentResolver.query(
                android.provider.ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    android.provider.ContactsContract.Data.CONTACT_ID,
                    android.provider.ContactsContract.Data.LOOKUP_KEY,
                    android.provider.ContactsContract.CommonDataKinds.Event.START_DATE,
                    android.provider.ContactsContract.CommonDataKinds.Event.TYPE,
                    android.provider.ContactsContract.CommonDataKinds.Event.LABEL,
                    android.provider.ContactsContract.Contacts.DISPLAY_NAME,
                ),
                "${android.provider.ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(android.provider.ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE),
                null,
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(android.provider.ContactsContract.Contacts.DISPLAY_NAME)
                val lookupCol = cursor.getColumnIndex(android.provider.ContactsContract.Data.LOOKUP_KEY)
                val dateCol = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Event.START_DATE)
                val typeCol = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Event.TYPE)
                val labelCol = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Event.LABEL)

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val rawDate = cursor.getString(dateCol) ?: continue
                    val lookup = cursor.getString(lookupCol) ?: continue
                    val type = if (typeCol != -1) cursor.getInt(typeCol) else 0
                    val label = if (labelCol != -1) cursor.getString(labelCol) else null
                    val kindLabel = when (type) {
                        android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> "Birthday"
                        android.provider.ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> "Anniversary"
                        else -> label ?: "Other date"
                    }
                    val parsed = parseContactDate(rawDate) ?: continue
                    val syncKey = "contact:$lookup:${parsed.monthValue}-${parsed.dayOfMonth}-$kindLabel"
                    seen.add(syncKey)

                    if (existing.containsKey(syncKey)) {
                        written++
                        continue
                    }

                    val values = ContentValues().apply {
                        put(CalendarContract.Events.CALENDAR_ID, calendarId)
                        put(CalendarContract.Events.TITLE, "$name · $kindLabel")
                        put(CalendarContract.Events.DTSTART, parsed.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                        put(CalendarContract.Events.DTEND, parsed.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                        put(CalendarContract.Events.ALL_DAY, 1)
                        put(CalendarContract.Events.RRULE, "FREQ=YEARLY")
                        put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                        put(CalendarContract.Events._SYNC_ID, syncKey)
                        put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CONFIRMED)
                    }
                    try {
                        if (context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) written++
                    } catch (_: Exception) {}
                }
            }

            // Remove entries for contacts whose date disappeared
            val stale = existing.keys - seen
            stale.forEach { key ->
                try {
                    context.contentResolver.delete(
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing.getValue(key)),
                        null, null,
                    )
                } catch (_: Exception) {}
            }
        } catch (_: SecurityException) {
            return@withContext 0
        } catch (_: Exception) {}
        written
    }

    fun hasContactsPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun parseContactDate(raw: String): LocalDate? {
        val clean = raw.trim()
        // Formats seen in ContactsContract: --MM-DD, MM/dd/yyyy, yyyy-MM-dd, MM/dd
        return try {
            if (clean.startsWith("--")) {
                val parts = clean.removePrefix("--").split("-")
                LocalDate.of(1900, parts[0].toInt(), parts[1].toInt())
            } else if (clean.length == 10 && clean.contains("-")) {
                LocalDate.parse(clean)
            } else if (clean.length == 10 && clean.contains("/")) {
                val (m, d, y) = clean.split("/").map { it.toInt() }
                LocalDate.of(y, m, d)
            } else if (clean.length == 5 && clean.contains("/")) {
                val (m, d) = clean.split("/").map { it.toInt() }
                LocalDate.of(1900, m, d)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** All reminder minutes of an event, ascending. */
    suspend fun getReminderMinutesList(eventId: Long): List<Int> = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext emptyList()
        val list = mutableListOf<Int>()
        try {
            context.contentResolver.query(
                CalendarContract.Reminders.CONTENT_URI,
                arrayOf(CalendarContract.Reminders.MINUTES),
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                "${CalendarContract.Reminders.MINUTES} ASC",
            )?.use { cursor ->
                val col = cursor.getColumnIndexOrThrow(CalendarContract.Reminders.MINUTES)
                while (cursor.moveToNext()) list.add(cursor.getInt(col))
            }
        } catch (_: Exception) {}
        list
    }

    /** The first reminder of an event, for list rows. */
    suspend fun getReminderMinutes(eventId: Long): Int? = getReminderMinutesList(eventId).firstOrNull()

    /** Compact snapshot of one occurrence, used to validate armed reminders. */
    data class InstanceInfo(
        val eventId: Long,
        val calendarId: Long,
        val beginMillis: Long,
        val endMillis: Long,
        val allDay: Boolean,
        val declined: Boolean,
    )

    /** Finds the occurrence of [eventId] that starts at (about) [beginMillis]. */
    suspend fun findInstance(eventId: Long, beginMillis: Long): InstanceInfo? = withContext(Dispatchers.IO) {
        if (!hasPermissions() || eventId <= 0) return@withContext null
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, beginMillis - 60_000L)
        ContentUris.appendId(builder, beginMillis + 60_000L)
        try {
            context.contentResolver.query(
                builder.build(),
                arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_ID,
                    CalendarContract.Instances.SELF_ATTENDEE_STATUS,
                ),
                "${CalendarContract.Instances.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getLong(1) == beginMillis) {
                        return@withContext InstanceInfo(
                            eventId = eventId,
                            calendarId = cursor.getLong(4),
                            beginMillis = beginMillis,
                            endMillis = cursor.getLong(2),
                            allDay = cursor.getInt(3) == 1,
                            declined = cursor.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
                        )
                    }
                }
            }
        } catch (_: Exception) {}
        null
    }

    companion object {
        fun monthToMillisRange(month: YearMonth): Pair<Long, Long> {
            val zone = ZoneId.systemDefault()
            val startMillis = month.atDay(1).minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
            val endMillis = month.atEndOfMonth().plusDays(7).atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()
            return Pair(startMillis, endMillis)
        }

        fun dayToMillisRange(day: LocalDate): Pair<Long, Long> {
            val zone = ZoneId.systemDefault()
            val startMillis = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMillis = day.atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()
            return Pair(startMillis, endMillis)
        }
    }
}
