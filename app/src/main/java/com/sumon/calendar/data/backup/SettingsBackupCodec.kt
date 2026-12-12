package com.sumon.calendar.data.backup

import com.sumon.calendar.data.settings.PrefCodec

/**
 * Line-based settings backup: a version header plus "key=encoded value" rows.
 * Values are URL-encoded so any content is safe; pure Kotlin for unit tests.
 */
object SettingsBackupCodec {
    const val HEADER = "calendar settings backup v1"

    fun encode(settings: Map<String, String?>): String = buildString {
        appendLine(HEADER)
        settings.forEach { (key, value) ->
            appendLine(PrefCodec.encodeMap(mapOf(key to (value ?: ""))))
        }
    }

    fun decode(text: String): Map<String, String>? {
        val lines = text.lines().map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val result = mutableMapOf<String, String>()
        lines.drop(1).forEach { line ->
            PrefCodec.decodeMap(line).forEach { (key, value) -> result[key] = value }
        }
        return result
    }
}
