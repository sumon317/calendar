package com.sumon.calendar.ui.backup

import android.content.Context
import android.net.Uri
import com.sumon.calendar.IncomingIntents
import com.sumon.calendar.IcsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Largest calendar file read into memory; bigger ones are cut off rather than crashing the app. */
private const val MAX_ICS_BYTES = 32 * 1024 * 1024

/** Reads shared or opened documents as text, on the IO dispatcher. Unreadable items are dropped. */
suspend fun readIcsItems(context: Context, items: List<IcsItem>): List<Pair<String, String?>> = withContext(Dispatchers.IO) {
    items.mapNotNull { item ->
        when (item) {
            is IcsItem.FromText -> item.content to item.name
            is IcsItem.FromUri -> runCatching {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val text = stream.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buffer = CharArray(MAX_ICS_BYTES)
                        val read = reader.read(buffer)
                        if (read <= 0) "" else String(buffer, 0, read)
                    }
                    text
                }
            }.getOrNull()?.let { it to item.name }
        }
    }
}

/** Reads one document as UTF-8 text (settings backups, .ics files), or null when it cannot be read. */
suspend fun readTextFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
    }.getOrNull()
}

/** Writes text to a document the user created through the system picker. */
suspend fun writeTextToUri(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
    }.getOrDefault(false)
}

/** A readable name for the ICS sources of an incoming intent, kept together for the review. */
fun icsDisplayName(context: Context, item: IcsItem): String? = when (item) {
    is IcsItem.FromUri -> item.name ?: IncomingIntents.displayName(context, item.uri)
    is IcsItem.FromText -> item.name
}
