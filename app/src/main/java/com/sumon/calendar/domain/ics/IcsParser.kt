package com.sumon.calendar.domain.ics

import com.sumon.calendar.domain.Availability
import com.sumon.calendar.domain.EventStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ICS_DURATION_REGEX = Regex("([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?")

/** `P1DT2H30M`, `PT45M`, `P2W`, `P3600S`… in millis, or null when the value is unusable. */
internal fun icsDurationMillis(clean: String): Long? {
    val match = ICS_DURATION_REGEX.matchEntire(clean) ?: return null
    val (sign, weeks, days, hours, minutes, seconds) = match.destructured
    var total = 0L
    weeks.toLongOrNull()?.let { total += it * 7 * 86_400_000L }
    days.toLongOrNull()?.let { total += it * 86_400_000L }
    hours.toLongOrNull()?.let { total += it * 3_600_000L }
    minutes.toLongOrNull()?.let { total += it * 60_000L }
    seconds.toLongOrNull()?.let { total += it * 1_000L }
    return if (sign == "-") -total else total
}

class IcsParser {

    fun parse(icsContent: String): List<ParsedIcsEvent> {
        val unfolded = unfoldLines(icsContent)
        val events = mutableListOf<ParsedIcsEvent>()

        var inEvent = false
        val currentEventLines = mutableListOf<String>()

        for (line in unfolded) {
            val trimmed = line.trim()
            if (trimmed.equals("BEGIN:VEVENT", ignoreCase = true)) {
                inEvent = true
                currentEventLines.clear()
            } else if (trimmed.equals("END:VEVENT", ignoreCase = true)) {
                if (inEvent) {
                    parseEvent(currentEventLines)?.let { events.add(it) }
                    inEvent = false
                }
            } else if (inEvent) {
                currentEventLines.add(line)
            }
        }
        return events
    }

    private fun unfoldLines(content: String): List<String> {
        val result = mutableListOf<String>()
        val lines = content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var current: StringBuilder? = null

        for (line in lines) {
            if (line.startsWith(" ") || line.startsWith("\t")) {
                current?.append(line.substring(1))
            } else {
                if (current != null) {
                    result.add(current.toString())
                }
                current = StringBuilder(line)
            }
        }
        if (current != null) {
            result.add(current.toString())
        }
        return result
    }

    private fun parseEvent(lines: List<String>): ParsedIcsEvent? {
        var uid: String? = null
        var summary = "Untitled Event"
        var location: String? = null
        var description: String? = null
        var rrule: String? = null
        var status = EventStatus.Confirmed
        var availability = Availability.Busy
        var calendarName: String? = null
        var color: Int? = null
        val exDates = mutableListOf<Long>()
        val rDates = mutableListOf<Long>()
        val attendees = mutableListOf<com.sumon.calendar.domain.Attendee>()

        var dtStartRaw: String? = null
        var dtStartParams = ""
        var dtEndRaw: String? = null
        var dtEndParams = ""
        var durationRaw: String? = null
        var recurrenceIdRaw: String? = null
        var recurrenceIdParams = ""
        var colorRaw: String? = null
        var colorAlphaLast = false

        val reminders = mutableListOf<Int>()
        val triggers = mutableListOf<Pair<String, String>>()
        var inAlarm = false
        var currentTrigger: String? = null
        var currentTriggerParams = ""

        for (line in lines) {
            val colonIdx = valueSeparator(line)
            if (colonIdx <= 0) continue
            val left = line.substring(0, colonIdx)
            val value = line.substring(colonIdx + 1)

            val semicolonIdx = left.indexOf(';')
            val name = (if (semicolonIdx > 0) left.substring(0, semicolonIdx) else left).trim().uppercase()
            val params = (if (semicolonIdx > 0) left.substring(semicolonIdx + 1) else "").trim()

            if (name == "BEGIN" && value.trim().equals("VALARM", ignoreCase = true)) {
                inAlarm = true
                currentTrigger = null
                currentTriggerParams = ""
            } else if (name == "END" && value.trim().equals("VALARM", ignoreCase = true)) {
                if (inAlarm) {
                    currentTrigger?.let { triggers.add(it to currentTriggerParams) }
                    inAlarm = false
                }
            } else if (inAlarm) {
                if (name == "TRIGGER") {
                    currentTrigger = value.trim()
                    currentTriggerParams = params
                }
            } else {
                when (name) {
                    "UID" -> uid = value.trim()
                    "SUMMARY" -> summary = unescapeText(value.trim())
                    "LOCATION" -> location = unescapeText(value.trim())
                    "DESCRIPTION" -> description = unescapeText(value.trim())
                    "RRULE" -> rrule = value.trim()
                    "EXDATE" -> value.split(',').forEach { raw ->
                        parseDateOrDateTimeValue(raw.trim(), params)?.let { exDates.add(it) }
                    }
                    "RDATE" -> value.split(',').forEach { raw ->
                        parseDateOrDateTimeValue(raw.trim(), params)?.let { rDates.add(it) }
                    }
                    "ATTENDEE" -> {
                        val email = value.trim().removePrefix("mailto:").removePrefix("MAILTO:")
                        if (email.isNotBlank()) {
                            val cn = extractParam(params, "CN")
                            val partStat = extractParam(params, "PARTSTAT")?.uppercase()
                            val role = extractParam(params, "ROLE")?.uppercase()
                            attendees.add(
                                com.sumon.calendar.domain.Attendee(
                                    name = cn ?: email.substringBefore('@'),
                                    email = email,
                                    status = when (partStat) {
                                        "ACCEPTED" -> com.sumon.calendar.domain.AttendeeStatus.Accepted
                                        "DECLINED" -> com.sumon.calendar.domain.AttendeeStatus.Declined
                                        "TENTATIVE" -> com.sumon.calendar.domain.AttendeeStatus.Tentative
                                        else -> com.sumon.calendar.domain.AttendeeStatus.NeedsAction
                                    },
                                    relationship = when (role) {
                                        "REQ-PARTICIPANT", "CHAIR" -> com.sumon.calendar.domain.AttendeeRelationship.Attendee
                                        else -> com.sumon.calendar.domain.AttendeeRelationship.Attendee
                                    },
                                )
                            )
                        }
                    }
                    "COLOR", "X-CALENDAR-COLOR", "X-APPLE-CALENDAR-COLOR" -> {
                        // Later properties win; Apple's is the only one written alpha-last.
                        colorRaw = value.trim()
                        colorAlphaLast = name == "X-APPLE-CALENDAR-COLOR"
                    }
                    "STATUS" -> {
                        status = when (value.trim().uppercase()) {
                            "TENTATIVE" -> EventStatus.Tentative
                            "CANCELLED" -> EventStatus.Cancelled
                            else -> EventStatus.Confirmed
                        }
                    }
                    "TRANSP" -> {
                        availability = when (value.trim().uppercase()) {
                            "TRANSPARENT" -> Availability.Free
                            else -> Availability.Busy
                        }
                    }
                    "X-CALENDAR-NAME" -> calendarName = unescapeText(value.trim())
                    "DTSTART" -> {
                        dtStartRaw = value.trim()
                        dtStartParams = params
                    }
                    "DTEND" -> {
                        dtEndRaw = value.trim()
                        dtEndParams = params
                    }
                    "DURATION" -> durationRaw = value.trim()
                    "RECURRENCE-ID" -> {
                        recurrenceIdRaw = value.trim()
                        recurrenceIdParams = params
                    }
                }
            }
        }

        if (dtStartRaw == null) return null

        val isAllDay = dtStartParams.uppercase().contains("VALUE=DATE") || dtStartRaw.length == 8

        val zoneId = extractZoneId(dtStartParams) ?: ZoneId.systemDefault().id
        val zone = try { ZoneId.of(zoneId) } catch (_: Exception) { ZoneId.systemDefault() }

        val startEpochMillis = parseDateOrDateTime(dtStartRaw, isAllDay, zone) ?: return null

        val endEpochMillis = if (dtEndRaw != null) {
            parseDateOrDateTime(dtEndRaw, isAllDay, zone) ?: (startEpochMillis + if (isAllDay) 86_400_000L else 3_600_000L)
        } else if (durationRaw != null) {
            val durMillis = parseDurationMillis(durationRaw)
            startEpochMillis + durMillis
        } else {
            startEpochMillis + if (isAllDay) 86_400_000L else 3_600_000L
        }

        val recurrenceId = recurrenceIdRaw?.let { raw ->
            val asDate = recurrenceIdParams.uppercase().contains("VALUE=DATE") || (raw.length == 8 && !raw.contains('T'))
            val idZone = runCatching { ZoneId.of(extractZoneId(recurrenceIdParams) ?: "") }.getOrDefault(zone)
            parseDateOrDateTime(raw, asDate, idZone)?.let { it to asDate }
        }
        color = colorRaw?.let { parseIcsColor(it, colorAlphaLast) }
        triggers.forEach { (trigger, params) ->
            parseTriggerMinutes(trigger, params, startEpochMillis)?.let { reminders.add(it) }
        }

        return ParsedIcsEvent(
            uid = uid,
            summary = summary,
            startEpochMillis = startEpochMillis,
            endEpochMillis = endEpochMillis,
            isAllDay = isAllDay,
            zoneId = zone.id,
            recurrenceRule = rrule,
            exDates = exDates,
            rDates = rDates,
            recurrenceIdMillis = recurrenceId?.first,
            recurrenceIdAllDay = recurrenceId?.second ?: false,
            attendees = attendees,
            location = location,
            description = description,
            reminderMinutes = reminders.sorted().distinct(),
            status = status,
            availability = availability,
            calendarName = calendarName,
            color = color,
        )
    }

    /** The colon that ends a property's name and parameters; colons inside quoted parameter values don't count. */
    private fun valueSeparator(line: String): Int {
        var quoted = false
        for (index in line.indices) {
            when (line[index]) {
                '"' -> quoted = !quoted
                ':' -> if (!quoted) return index
            }
        }
        return -1
    }

    /** Parses EXDATE/RDATE members honouring VALUE=DATE params. */
    private fun parseDateOrDateTimeValue(raw: String, params: String): Long? {
        if (raw.isBlank()) return null
        val declared = Regex("VALUE=([A-Z-]+)", RegexOption.IGNORE_CASE).find(params)?.groupValues?.get(1)?.uppercase()
        val isDate = if (declared != null) declared == "DATE" else (raw.length == 8 && !raw.contains('T'))
        return parseDateOrDateTime(raw, isDate, runCatching { ZoneId.of(extractZoneId(params) ?: "") }.getOrElse { ZoneId.systemDefault() })
    }

    private fun extractParam(params: String, key: String): String? {
        val idx = params.indexOf("$key=", ignoreCase = true)
        if (idx < 0) return null
        val sub = params.substring(idx + key.length + 1)
        val endIdx = sub.indexOf(';').takeIf { it >= 0 } ?: sub.length
        return sub.substring(0, endIdx).trim().removeSurrounding("\"").takeIf { it.isNotBlank() }
    }

    /** Accepts #RRGGBB and #AARRGGBB (or #RRGGBBAA for Apple's property), plus the usual CSS colour names. */
    private fun parseIcsColor(value: String, alphaLast: Boolean): Int? {
        val text = value.trim()
        val hex = text.removePrefix("#")
        NAMED_COLORS[text.lowercase()]?.let { return it }
        return try {
            when (hex.length) {
                6 -> (0xFF000000L or hex.toLong(16)).toInt()
                8 -> {
                    val number = hex.toLong(16)
                    // #RRGGBBAA → ARGB
                    if (alphaLast) ((number and 0xFF) shl 24 or (number ushr 8)).toInt() else number.toInt()
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractZoneId(params: String): String? {
        val tzidKey = "TZID="
        val idx = params.indexOf(tzidKey, ignoreCase = true)
        if (idx < 0) return null
        val sub = params.substring(idx + tzidKey.length)
        val endIdx = sub.indexOf(';').takeIf { it >= 0 } ?: sub.length
        return sub.substring(0, endIdx).trim().removeSurrounding("\"")
    }

    private fun parseDateOrDateTime(raw: String, isAllDay: Boolean, zone: ZoneId): Long? {
        val clean = raw.trim().uppercase()
        return try {
            if (isAllDay || clean.length == 8) {
                val date = LocalDate.parse(clean.substring(0, 8), DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US))
                date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            } else if (clean.endsWith("Z")) {
                val dt = LocalDateTime.parse(clean.removeSuffix("Z"), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.US))
                dt.atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
            } else if (clean.contains("T")) {
                val dt = LocalDateTime.parse(clean, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.US))
                dt.atZone(zone).toInstant().toEpochMilli()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** `P1DT2H30M`, `PT45M`, `P2W`… in millis; one hour when the value is unusable. */
    private fun parseDurationMillis(duration: String): Long =
        icsDurationMillis(duration.trim().uppercase()) ?: 3_600_000L

    /**
     * Minutes before the event at which a VALARM fires, from a relative
     * (`-PT15M`, `-P1DT9H`) or absolute (`;VALUE=DATE-TIME:…`) trigger.
     * Null when the trigger cannot be understood.
     */
    private fun parseTriggerMinutes(trigger: String, params: String, startMillis: Long): Int? {
        val clean = trigger.trim().uppercase()
        if (clean.isEmpty()) return null
        // An absolute trigger names the moment itself.
        if (clean.first().isDigit()) {
            val at = parseDateOrDateTimeValue(clean, params) ?: return null
            return ((startMillis - at) / 60_000L).toInt()
        }
        val millis = icsDurationMillis(clean.removePrefix("-").removePrefix("+")) ?: return null
        val minutes = (millis / 60_000L).toInt()
        // A trigger after the start is of no use as a reminder: fire at the start.
        return if (clean.startsWith("-")) minutes.coerceAtLeast(0) else 0
    }

    /** Reverses RFC 5545 text escaping in one pass, so `\\n` stays a backslash and an "n". */
    private fun unescapeText(text: String): String {
        if (!text.contains('\\')) return text
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val c = text[index]
            if (c == '\\' && index + 1 < text.length) {
                when (val next = text[index + 1]) {
                    'n', 'N' -> out.append('\n')
                    else -> out.append(next)
                }
                index += 2
            } else {
                out.append(c)
                index++
            }
        }
        return out.toString()
    }

    private companion object {
        /** The CSS colour names an ICS `COLOR` property may use (RFC 7986), lower-cased. */
        val NAMED_COLORS: Map<String, Int> = mapOf(
            "aliceblue" to 0xF0F8FF, "antiquewhite" to 0xFAEBD7, "aqua" to 0x00FFFF, "aquamarine" to 0x7FFFD4,
            "azure" to 0xF0FFFF, "beige" to 0xF5F5DC, "bisque" to 0xFFE4C4, "black" to 0x000000,
            "blanchedalmond" to 0xFFEBCD, "blue" to 0x0000FF, "blueviolet" to 0x8A2BE2, "brown" to 0xA52A2A,
            "burlywood" to 0xDEB887, "cadetblue" to 0x5F9EA0, "chartreuse" to 0x7FFF00, "chocolate" to 0xD2691E,
            "coral" to 0xFF7F50, "cornflowerblue" to 0x6495ED, "cornsilk" to 0xFFF8DC, "crimson" to 0xDC143C,
            "cyan" to 0x00FFFF, "darkblue" to 0x00008B, "darkcyan" to 0x008B8B, "darkgoldenrod" to 0xB8860B,
            "darkgray" to 0xA9A9A9, "darkgreen" to 0x006400, "darkgrey" to 0xA9A9A9, "darkkhaki" to 0xBDB76B,
            "darkmagenta" to 0x8B008B, "darkolivegreen" to 0x556B2F, "darkorange" to 0xFF8C00, "darkorchid" to 0x9932CC,
            "darkred" to 0x8B0000, "darksalmon" to 0xE9967A, "darkseagreen" to 0x8FBC8F, "darkslateblue" to 0x483D8B,
            "darkslategray" to 0x2F4F4F, "darkslategrey" to 0x2F4F4F, "darkturquoise" to 0x00CED1, "darkviolet" to 0x9400D3,
            "deeppink" to 0xFF1493, "deepskyblue" to 0x00BFFF, "dimgray" to 0x696969, "dimgrey" to 0x696969,
            "dodgerblue" to 0x1E90FF, "firebrick" to 0xB22222, "floralwhite" to 0xFFFAF0, "forestgreen" to 0x228B22,
            "fuchsia" to 0xFF00FF, "gainsboro" to 0xDCDCDC, "ghostwhite" to 0xF8F8FF, "gold" to 0xFFD700,
            "goldenrod" to 0xDAA520, "gray" to 0x808080, "green" to 0x008000, "greenyellow" to 0xADFF2F,
            "grey" to 0x808080, "honeydew" to 0xF0FFF0, "hotpink" to 0xFF69B4, "indianred" to 0xCD5C5C,
            "indigo" to 0x4B0082, "ivory" to 0xFFFFF0, "khaki" to 0xF0E68C, "lavender" to 0xE6E6FA,
            "lavenderblush" to 0xFFF0F5, "lawngreen" to 0x7CFC00, "lemonchiffon" to 0xFFFACD, "lightblue" to 0xADD8E6,
            "lightcoral" to 0xF08080, "lightcyan" to 0xE0FFFF, "lightgoldenrodyellow" to 0xFAFAD2, "lightgray" to 0xD3D3D3,
            "lightgreen" to 0x90EE90, "lightgrey" to 0xD3D3D3, "lightpink" to 0xFFB6C1, "lightsalmon" to 0xFFA07A,
            "lightseagreen" to 0x20B2AA, "lightskyblue" to 0x87CEFA, "lightslategray" to 0x778899, "lightslategrey" to 0x778899,
            "lightsteelblue" to 0xB0C4DE, "lightyellow" to 0xFFFFE0, "lime" to 0x00FF00, "limegreen" to 0x32CD32,
            "linen" to 0xFAF0E6, "magenta" to 0xFF00FF, "maroon" to 0x800000, "mediumaquamarine" to 0x66CDAA,
            "mediumblue" to 0x0000CD, "mediumorchid" to 0xBA55D3, "mediumpurple" to 0x9370DB, "mediumseagreen" to 0x3CB371,
            "mediumslateblue" to 0x7B68EE, "mediumspringgreen" to 0x00FA9A, "mediumturquoise" to 0x48D1CC, "mediumvioletred" to 0xC71585,
            "midnightblue" to 0x191970, "mintcream" to 0xF5FFFA, "mistyrose" to 0xFFE4E1, "moccasin" to 0xFFE4B5,
            "navajowhite" to 0xFFDEAD, "navy" to 0x000080, "oldlace" to 0xFDF5E6, "olive" to 0x808000,
            "olivedrab" to 0x6B8E23, "orange" to 0xFFA500, "orangered" to 0xFF4500, "orchid" to 0xDA70D6,
            "palegoldenrod" to 0xEEE8AA, "palegreen" to 0x98FB98, "paleturquoise" to 0xAFEEEE, "palevioletred" to 0xDB7093,
            "papayawhip" to 0xFFEFD5, "peachpuff" to 0xFFDAB9, "peru" to 0xCD853F, "pink" to 0xFFC0CB,
            "plum" to 0xDDA0DD, "powderblue" to 0xB0E0E6, "purple" to 0x800080, "rebeccapurple" to 0x663399,
            "red" to 0xFF0000, "rosybrown" to 0xBC8F8F, "royalblue" to 0x4169E1, "saddlebrown" to 0x8B4513,
            "salmon" to 0xFA8072, "sandybrown" to 0xF4A460, "seagreen" to 0x2E8B57, "seashell" to 0xFFF5EE,
            "sienna" to 0xA0522D, "silver" to 0xC0C0C0, "skyblue" to 0x87CEEB, "slateblue" to 0x6A5ACD,
            "slategray" to 0x708090, "slategrey" to 0x708090, "snow" to 0xFFFAFA, "springgreen" to 0x00FF7F,
            "steelblue" to 0x4682B4, "tan" to 0xD2B48C, "teal" to 0x008080, "thistle" to 0xD8BFD8,
            "tomato" to 0xFF6347, "turquoise" to 0x40E0D0, "violet" to 0xEE82EE, "wheat" to 0xF5DEB3,
            "white" to 0xFFFFFF, "whitesmoke" to 0xF5F5F5, "yellow" to 0xFFFF00, "yellowgreen" to 0x9ACD32,
        ).mapValues { (_, rgb) -> (0xFF000000L or rgb.toLong()).toInt() }
    }
}
