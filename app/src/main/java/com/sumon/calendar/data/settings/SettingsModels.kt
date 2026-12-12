package com.sumon.calendar.data.settings

import com.sumon.calendar.domain.SetTimeReminder

/** How week numbers are shown in the month and week headers. */
enum class WeekNumberMode(val key: String) {
    None("none"),
    Automatic("automatic"),
    Iso("iso"),
    Us("us");

    companion object {
        fun fromKey(raw: String?): WeekNumberMode = entries.firstOrNull { it.key == raw } ?: None
    }
}

/** Background style of the day/week timeline hours. */
enum class HourLinesStyle(val key: String) {
    Lines("lines"),
    Grid("grid");

    companion object {
        fun fromKey(raw: String?): HourLinesStyle = entries.firstOrNull { it.key == raw } ?: Lines
    }
}

/** Clock format, optionally overriding the system setting. */
enum class TimeFormatSetting(val key: String) {
    System("system"),
    Hours12("12"),
    Hours24("24");

    companion object {
        fun fromKey(raw: String?): TimeFormatSetting = entries.firstOrNull { it.key == raw } ?: System
    }
}

/** How reminders alert by default. */
enum class AlertStyle(val key: String) {
    Notification("notification"),
    FullScreen("fullscreen");

    companion object {
        fun fromKey(raw: String?): AlertStyle = entries.firstOrNull { it.key == raw } ?: Notification
    }
}

/** Typeface used across the app; each maps to a platform font family. */
enum class FontChoice(val key: String) {
    System("system"),
    Serif("serif"),
    Monospace("monospace"),
    Condensed("condensed"),
    Cursive("cursive");

    companion object {
        fun fromKey(raw: String?): FontChoice = entries.firstOrNull { it.key == raw } ?: System
    }
}

/** Launcher label presets; each has a matching activity-alias in the manifest. */
enum class LauncherName(val key: String) {
    Calendar("calendar"),
    Capitalized("capitalized"),
    MyCalendar("my_calendar"),
    Agenda("agenda"),
    Planner("planner");

    companion object {
        fun fromKey(raw: String?): LauncherName = entries.firstOrNull { it.key == raw } ?: Calendar
    }
}

/** Widget background, applied per widget instance. */
enum class WidgetBackground(val key: String) {
    Tinted("tinted"),
    Solid("solid"),
    Transparent("transparent");

    companion object {
        fun fromKey(raw: String?): WidgetBackground = entries.firstOrNull { it.key == raw } ?: Tinted
    }
}

enum class WidgetTheme(val key: String) {
    System("system"),
    Light("light"),
    Dark("dark");

    companion object {
        fun fromKey(raw: String?): WidgetTheme = entries.firstOrNull { it.key == raw } ?: System
    }
}

enum class WidgetTextSize(val key: String) {
    Small("small"),
    Medium("medium"),
    Large("large");

    companion object {
        fun fromKey(raw: String?): WidgetTextSize = entries.firstOrNull { it.key == raw } ?: Medium
    }
}

/** How widget rows are drawn: each event in a rounded card, or plain lines. */
enum class WidgetStyle(val key: String) {
    Cards("cards"),
    Lines("lines");

    companion object {
        fun fromKey(raw: String?): WidgetStyle = entries.firstOrNull { it.key == raw } ?: Lines
    }
}

/**
 * "key=value;key=value" encoding for preference maps. Keys and values are
 * URL-encoded so any character is safe; pure JVM so it is unit-testable.
 */
object PrefCodec {
    fun encodeMap(map: Map<String, String>): String =
        map.entries.joinToString(";") { (k, v) -> "${enc(k)}=${enc(v)}" }

    fun decodeMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val eq = entry.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            dec(entry.substring(0, eq)) to dec(entry.substring(eq + 1))
        }.toMap()
    }

    fun encodeLongMap(map: Map<Long, String>): String = encodeMap(map.entries.associate { it.key.toString() to it.value })

    fun decodeLongMap(raw: String?): Map<Long, String> =
        decodeMap(raw).mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }.toMap()

    fun encodeLongSets(map: Map<Long, Set<Long>>): String =
        encodeMap(map.entries.associate { (k, v) -> k.toString() to v.joinToString(",") })

    fun decodeLongSets(raw: String?): Map<Long, Set<Long>> =
        decodeMap(raw).mapNotNull { (k, v) ->
            k.toLongOrNull()?.let { id -> id to v.split(',').mapNotNull { it.toLongOrNull() }.toSet() }
        }.toMap()

    fun encodeLongListMap(map: Map<Long, List<Int>>): String =
        encodeMap(map.entries.associate { (k, v) -> k.toString() to v.joinToString(",") })

    fun decodeLongListMap(raw: String?): Map<Long, List<Int>> =
        decodeMap(raw).mapNotNull { (k, v) ->
            k.toLongOrNull()?.let { id -> id to v.split(',').mapNotNull { it.toIntOrNull() } }
        }.toMap()

    fun encodeStringSets(map: Map<String, Set<Long>>): String =
        encodeMap(map.entries.associate { (k, v) -> k to v.joinToString(",") })

    fun decodeStringSets(raw: String?): Map<String, Set<Long>> =
        decodeMap(raw).mapValues { (_, v) -> v.split(',').mapNotNull { it.toLongOrNull() }.toSet() }

    private fun enc(text: String): String =
        java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun dec(text: String): String = java.net.URLDecoder.decode(text, "UTF-8")
}

/** Per-calendar notification behaviour. [soundUri] of "" means silent, null the default sound. */
data class CalendarNotificationSettings(
    val enabled: Boolean = true,
    val soundUri: String? = null,
    val fullScreen: Boolean = false,
) {
    fun encode(): String = listOf(
        if (enabled) "1" else "0",
        // "~" is the default sound; silence needs its own token because an empty part reads as "not set".
        soundUri?.let { if (it.isEmpty()) "-" else it } ?: "~",
        if (fullScreen) "1" else "0",
    ).joinToString("|")

    companion object {
        val Default = CalendarNotificationSettings()

        fun decode(raw: String?): CalendarNotificationSettings {
            if (raw.isNullOrBlank()) return Default
            val parts = raw.split('|')
            return CalendarNotificationSettings(
                enabled = parts.getOrNull(0) != "0",
                soundUri = when (val stored = parts.getOrNull(1)) {
                    null, "", "~" -> null
                    "-" -> ""
                    else -> stored
                },
                fullScreen = parts.getOrNull(2) == "1",
            )
        }
    }
}

/** New-event defaults for one calendar; null members fall back to the global default. */
data class CalendarDefaults(
    val durationMinutes: Int? = null,
    val reminders: List<Int>? = null,
    /** Minute of day at which all-day events of this calendar remind (e.g. 540 = 09:00). */
    val allDayReminderMinuteOfDay: Int? = null,
) {
    fun encode(): String = listOf(
        durationMinutes?.toString() ?: "",
        reminders?.joinToString(",") ?: "",
        allDayReminderMinuteOfDay?.toString() ?: "",
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): CalendarDefaults {
            if (raw.isNullOrBlank()) return CalendarDefaults()
            val parts = raw.split('|')
            return CalendarDefaults(
                durationMinutes = parts.getOrNull(0)?.toIntOrNull(),
                reminders = parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.split(',')?.mapNotNull { it.toIntOrNull() },
                allDayReminderMinuteOfDay = parts.getOrNull(2)?.toIntOrNull(),
            )
        }
    }
}

/** A named group of calendars used to filter the drawer and views. */
data class CalendarGroup(
    val id: Long,
    val name: String,
    val calendarIds: Set<Long>,
) {
    fun encode(): String = PrefCodec.encodeMap(
        mapOf("name" to name, "ids" to calendarIds.joinToString(",")),
    )

    companion object {
        fun decode(id: Long, raw: String): CalendarGroup? {
            val map = PrefCodec.decodeMap(raw)
            val name = map["name"] ?: return null
            val ids = map["ids"]?.split(',')?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
            return CalendarGroup(id, name, ids)
        }
    }
}
