package com.sumon.calendar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.OpenableColumns
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Something another app — or this app's widgets, tiles and notifications — asked for. */
sealed interface IncomingAction {
    /** Show one event; [beginMillis] is 0 when only its id is known. */
    data class OpenEvent(val eventId: Long, val beginMillis: Long, val endMillis: Long) : IncomingAction

    /** A reminder fired while the app was in the foreground: ring on top of it. */
    data class ShowAlarm(val eventId: Long, val beginMillis: Long, val endMillis: Long) : IncomingAction

    /** Open the calendar on a date (e.g. the system's "show date" links). */
    data class ShowDate(val date: LocalDate) : IncomingAction

    /** Start a new event, optionally from shared text. */
    data class NewEvent(val text: String? = null) : IncomingAction

    /** Pre-filled editor from `ACTION_INSERT` extras. */
    data class InsertEvent(val draft: InsertDraft) : IncomingAction

    /** Edit an existing event by id (`ACTION_EDIT` on an event URI). */
    data class EditEvent(val eventId: Long) : IncomingAction

    /** One or more iCalendar files — or calendar text — opened with or shared to the app. */
    data class ImportIcs(val items: List<IcsItem>) : IncomingAction
}

/** Where an imported calendar comes from. */
sealed interface IcsItem {
    data class FromUri(val uri: Uri, val name: String?) : IcsItem

    /** Calendar text itself (e.g. pasted or shared as text, or a file that could not be kept open). */
    data class FromText(val content: String, val name: String?) : IcsItem
}

/** The subset of `CalendarContract` insert extras the editor can pre-fill. */
data class InsertDraft(
    val title: String? = null,
    val description: String? = null,
    val location: String? = null,
    val beginMillis: Long? = null,
    val endMillis: Long? = null,
    val allDay: Boolean = false,
    val rrule: String? = null,
    val emails: List<String> = emptyList(),
)

/**
 * Translates an activity [Intent] into an [IncomingAction].
 *
 * Accepts, beyond this app's own extras:
 *  - `ACTION_VIEW` on iCalendar files, also when they arrive mislabelled as
 *    `application/octet-stream` or with no type at all (the content is sniffed),
 *  - calendar-provider time and event URIs,
 *  - `ACTION_SEND` / `ACTION_SEND_MULTIPLE` with .ics streams or plain text,
 *  - `ACTION_INSERT` / `ACTION_EDIT` with the standard event extras,
 *  - `ACTION_PROCESS_TEXT`.
 */
object IncomingIntents {

    private const val SNIFF_BYTES = 4096
    private val ICS_EXTENSIONS = listOf(".ics", ".ical", ".icalendar", ".vcs", ".ifb")
    private val ICS_MIME_TYPES = setOf(
        "text/calendar", "text/x-vcalendar", "application/ics", "application/ical", "text/icalendar",
    )

    fun parse(intent: Intent?, context: Context): IncomingAction? {
        if (intent == null) return null

        // This app's own extras (notifications, alarm, widgets) win over generic actions.
        val eventId = intent.getLongExtra(MainActivity.EXTRA_EVENT_ID, -1L)
        val begin = intent.getLongExtra(MainActivity.EXTRA_BEGIN_MILLIS, 0L)
        val end = intent.getLongExtra(MainActivity.EXTRA_END_MILLIS, 0L)
        if (eventId > 0) {
            return if (intent.getBooleanExtra(MainActivity.EXTRA_SHOW_ALARM, false)) {
                IncomingAction.ShowAlarm(eventId, begin, end)
            } else {
                IncomingAction.OpenEvent(eventId, begin, end)
            }
        }
        if (intent.hasExtra(MainActivity.EXTRA_SHOW_DATE_MILLIS)) {
            val millis = intent.getLongExtra(MainActivity.EXTRA_SHOW_DATE_MILLIS, 0L)
            return IncomingAction.ShowDate(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())
        }
        if (intent.action == MainActivity.ACTION_NEW_EVENT) {
            return IncomingAction.NewEvent()
        }

        return when (intent.action) {
            Intent.ACTION_VIEW -> parseView(intent, context)
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> parseSend(intent, context)
            Intent.ACTION_INSERT, Intent.ACTION_EDIT -> parseInsert(intent)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                ?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { IncomingAction.NewEvent(it) }
            else -> null
        }
    }

    private fun parseView(intent: Intent, context: Context): IncomingAction? {
        val uri = intent.data ?: return null

        // Calendar provider URIs: content://com.android.calendar/time/<millis> and .../events/<id>
        if (uri.scheme == "content" && uri.authority == CalendarContract.AUTHORITY) {
            val segments = uri.pathSegments
            when {
                segments.size >= 2 && segments[0] == "time" ->
                    segments[1].toLongOrNull()?.let { millis ->
                        return IncomingAction.ShowDate(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())
                    }
                segments.size >= 2 && segments[0] == "events" ->
                    segments[1].toLongOrNull()?.let { return IncomingAction.OpenEvent(it, 0L, 0L) }
            }
            return null
        }

        return if (isIcs(context, uri, intent.type)) {
            IncomingAction.ImportIcs(listOf(IcsItem.FromUri(uri, displayName(context, uri))))
        } else {
            null
        }
    }

    private fun parseSend(intent: Intent, context: Context): IncomingAction? {
        val uris: List<Uri> = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            IntentCompat.getParcelableArrayListExtra(intent)
        } else {
            listOfNotNull(IntentCompat.getParcelableExtra(intent))
        }
        val files = uris.filter { isIcs(context, it, intent.type) }
            .map { IcsItem.FromUri(it, displayName(context, it)) }
        if (files.isNotEmpty()) return IncomingAction.ImportIcs(files)

        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
        if (text.isNullOrEmpty()) return null
        // A whole calendar shared as text is an import, not a note for a new event.
        return if (text.contains("BEGIN:VCALENDAR", ignoreCase = true)) {
            IncomingAction.ImportIcs(listOf(IcsItem.FromText(text, null)))
        } else {
            IncomingAction.NewEvent(text)
        }
    }

    private fun parseInsert(intent: Intent): IncomingAction? {
        val uri = intent.data
        val segments = uri?.pathSegments.orEmpty()
        val isEventUri = uri?.authority == CalendarContract.AUTHORITY && segments.firstOrNull() == "events"
        val extras = intent.extras

        // ACTION_EDIT on one event opens it in the editor. Some senders put the
        // id in an extra instead of the URI; the begin time then locates the occurrence.
        if (intent.action == Intent.ACTION_EDIT) {
            val id = segments.getOrNull(1)?.takeIf { isEventUri }?.toLongOrNull()
                ?: extras?.getLongCompat(CalendarContract.Events._ID, "eventId", "event_id", "id")
            if (id != null && id > 0) return IncomingAction.EditEvent(id)
        }
        val emails = extras?.getString(Intent.EXTRA_EMAIL)
            ?.split(',', ';', ' ')?.map { it.trim() }?.filter { it.contains('@') }
            .orEmpty()
        val draft = InsertDraft(
            title = extras?.getString(CalendarContract.Events.TITLE) ?: extras?.getString("title"),
            description = extras?.getString(CalendarContract.Events.DESCRIPTION) ?: extras?.getString("description"),
            location = extras?.getString(CalendarContract.Events.EVENT_LOCATION) ?: extras?.getString("eventLocation"),
            beginMillis = extras?.getLongCompat(CalendarContract.EXTRA_EVENT_BEGIN_TIME, "beginTime"),
            endMillis = extras?.getLongCompat(CalendarContract.EXTRA_EVENT_END_TIME, "endTime"),
            allDay = extras?.getBoolean(CalendarContract.EXTRA_EVENT_ALL_DAY)
                ?: extras?.getBoolean("allDay")
                ?: false,
            rrule = extras?.getString(CalendarContract.Events.RRULE) ?: extras?.getString("rrule"),
            emails = emails,
        )
        // An empty insert is still a request to create an event.
        return IncomingAction.InsertEvent(draft)
    }

    /** True when [uri] holds an iCalendar file: by type, by extension, or by content. */
    fun isIcs(context: Context, uri: Uri, mimeType: String?): Boolean {
        val type = mimeType?.lowercase()
        if (type != null && (type in ICS_MIME_TYPES || type.contains("calendar"))) return true

        val name = (displayName(context, uri) ?: uri.lastPathSegment.orEmpty()).lowercase()
        if (ICS_EXTENSIONS.any { name.endsWith(it) }) return true

        if (uri.scheme == "content" || uri.scheme == "file") {
            val head = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(SNIFF_BYTES)
                    val read = stream.read(buffer)
                    if (read <= 0) "" else String(buffer, 0, read, Charsets.ISO_8859_1)
                }
            }.getOrNull().orEmpty()
            return head.contains("BEGIN:VCALENDAR", ignoreCase = true) || head.contains("BEGIN:VEVENT", ignoreCase = true)
        }
        return false
    }

    /** The display name of a shared or opened document. */
    fun displayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) return cursor.getString(index)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }
}

/** Type-safe extra reads that don't depend on the framework's deprecated overloads. */
private object IntentCompat {
    fun getParcelableExtra(intent: Intent): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }

    fun getParcelableArrayListExtra(intent: Intent): List<Uri> =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}

private fun android.os.Bundle.getLongCompat(vararg keys: String): Long? {
    for (key in keys) {
        if (containsKey(key)) {
            val value = get(key)
            when (value) {
                is Long -> return value
                is Int -> return value.toLong()
                is Double -> return value.toLong()
                is String -> value.toLongOrNull()?.let { return it }
            }
        }
    }
    return null
}
