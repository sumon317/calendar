package com.sumon.calendar.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Standard RFC 5545 recurrence frequencies supported by CalendarContract.
 */
enum class RecurrenceFreq {
    Daily,
    Weekly,
    Monthly,
    Yearly,
}

/**
 * Supported recurrence end specifications.
 */
sealed interface RecurrenceEnd {
    data object Never : RecurrenceEnd
    data class Until(val date: LocalDate) : RecurrenceEnd
    data class Count(val times: Int) : RecurrenceEnd
}

/**
 * Simple recurrence rule model.
 */
data class SimpleRecurrence(
    val freq: RecurrenceFreq,
    val interval: Int = 1,
    val end: RecurrenceEnd = RecurrenceEnd.Never,
    val byDays: Set<DayOfWeek> = emptySet(),
    /**
     * Monthly repetition anchored to a weekday position, e.g. "every 2nd
     * Tuesday" (2) or "the last Friday" (-1). Only meaningful for
     * [RecurrenceFreq.Monthly], where [byDays] then holds a single weekday.
     */
    val monthlyOrdinal: Int? = null,
)

internal val RRULE_DAY_CODES: Map<DayOfWeek, String> = mapOf(
    DayOfWeek.MONDAY to "MO",
    DayOfWeek.TUESDAY to "TU",
    DayOfWeek.WEDNESDAY to "WE",
    DayOfWeek.THURSDAY to "TH",
    DayOfWeek.FRIDAY to "FR",
    DayOfWeek.SATURDAY to "SA",
    DayOfWeek.SUNDAY to "SU",
)

private val DAY_CODE_TO_WEEKDAY: Map<String, DayOfWeek> =
    RRULE_DAY_CODES.entries.associate { (k, v) -> v to k }

private val BYDAY_PART: Regex = Regex("^(-?[1-5])?([A-Z]{2})$")

private val BASIC_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
private val BASIC_DATETIME_UTC_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)
private val BASIC_DATETIME_FLOATING_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.US)

/**
 * Formats an Instant into RFC 5545 basic UTC representation (e.g. 20260618T103000Z).
 */
fun Instant.toUtcBasic(): String = BASIC_DATETIME_UTC_FORMATTER.format(this)

/**
 * Parses basic date (yyyyMMdd), UTC basic datetime (yyyyMMddTHHmmssZ) or a
 * floating basic datetime (read as wall-clock time in [zone]).
 */
fun parseBasicDateOrDateTime(raw: String, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
    val clean = raw.trim().uppercase()
    return try {
        when {
            clean.length == 8 -> LocalDate.parse(clean, BASIC_DATE_FORMATTER)
            clean.endsWith("Z") -> Instant.from(BASIC_DATETIME_UTC_FORMATTER.parse(clean)).atZone(zone).toLocalDate()
            clean.contains("T") -> LocalDateTime.parse(clean, BASIC_DATETIME_FLOATING_FORMATTER).atZone(zone).toLocalDate()
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Serializes [SimpleRecurrence] into an RFC 5545 RRULE string (without "RRULE:" prefix).
 */
fun SimpleRecurrence.toRRule(zone: ZoneId = ZoneId.systemDefault()): String = buildString {
    append("FREQ=")
    append(
        when (freq) {
            RecurrenceFreq.Daily -> "DAILY"
            RecurrenceFreq.Weekly -> "WEEKLY"
            RecurrenceFreq.Monthly -> "MONTHLY"
            RecurrenceFreq.Yearly -> "YEARLY"
        }
    )
    if (interval > 1) {
        append(";INTERVAL=").append(interval)
    }
    if (byDays.isNotEmpty()) {
        append(";BYDAY=")
        append(
            byDays.sortedBy { it.value }.joinToString(",") {
                if (freq == RecurrenceFreq.Monthly && monthlyOrdinal != null) {
                    "$monthlyOrdinal${RRULE_DAY_CODES.getValue(it)}"
                } else {
                    RRULE_DAY_CODES.getValue(it)
                }
            }
        )
    }
    when (val e = end) {
        RecurrenceEnd.Never -> Unit
        is RecurrenceEnd.Until -> {
            append(";UNTIL=")
            val endUtc = e.date.atTime(LocalTime.of(23, 59, 59)).atZone(zone).toInstant()
            append(endUtc.toUtcBasic())
        }
        is RecurrenceEnd.Count -> {
            append(";COUNT=").append(e.times)
        }
    }
}

/**
 * Parses an RFC 5545 RRULE string into [SimpleRecurrence], or null when the
 * rule uses parts this app does not model (BYSETPOS, BYMONTH, BYHOUR…) so the
 * caller preserves the raw string untouched.
 */
fun parseSimpleRecurrence(
    rrule: String,
    @Suppress("UNUSED_PARAMETER") zone: ZoneId = ZoneId.systemDefault(),
): SimpleRecurrence? {
    if (rrule.isBlank()) return null
    val parts = rrule.removePrefix("RRULE:")
        .split(';')
        .filter { it.isNotBlank() }
        .map { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) return null
            part.substring(0, eq).trim().uppercase() to part.substring(eq + 1).trim()
        }
        .toMap()

    if (parts.keys.any { it !in setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "WKST", "BYDAY") }) {
        return null
    }

    val freq = when (parts["FREQ"]?.uppercase()) {
        "DAILY" -> RecurrenceFreq.Daily
        "WEEKLY" -> RecurrenceFreq.Weekly
        "MONTHLY" -> RecurrenceFreq.Monthly
        "YEARLY" -> RecurrenceFreq.Yearly
        else -> return null
    }

    val interval = parts["INTERVAL"]?.toIntOrNull()?.takeIf { it >= 1 } ?: 1

    // BYDAY: bare weekdays, or (monthly only) a single shared ordinal.
    var monthlyOrdinal: Int? = null
    val byDays = parts["BYDAY"]?.let { raw ->
        val days = mutableListOf<DayOfWeek>()
        raw.split(',').forEach { code ->
            val match = BYDAY_PART.matchEntire(code.trim().uppercase()) ?: return null
            val ordinal = match.groupValues[1].toIntOrNull()
            val day = DAY_CODE_TO_WEEKDAY[match.groupValues[2]] ?: return null
            if (freq == RecurrenceFreq.Yearly) return null
            if (ordinal != null) {
                if (freq != RecurrenceFreq.Monthly) return null
                if (monthlyOrdinal != null && monthlyOrdinal != ordinal) return null
                monthlyOrdinal = ordinal
            }
            days.add(day)
        }
        days.toSet()
    } ?: emptySet()
    if (monthlyOrdinal != null && byDays.size != 1) return null

    val until = parts["UNTIL"]
    val count = parts["COUNT"]
    if (until != null && count != null) return null

    val end = when {
        until != null -> {
            val date = parseBasicDateOrDateTime(until, zone) ?: return null
            RecurrenceEnd.Until(date)
        }
        count != null -> {
            val times = count.toIntOrNull()?.takeIf { it >= 1 } ?: return null
            RecurrenceEnd.Count(times)
        }
        else -> RecurrenceEnd.Never
    }

    return SimpleRecurrence(freq, interval, end, byDays, monthlyOrdinal)
}

/**
 * Truncates an RRULE so it ends right before [untilUtcMillis].
 * Used for "Delete this and following occurrences" or "Edit this and following".
 */
fun rruleTruncatedAt(rrule: String, untilUtcMillis: Long): String {
    val kept = rrule.removePrefix("RRULE:")
        .split(';')
        .filter { it.isNotBlank() }
        .filterNot { part ->
            val key = part.substringBefore('=').trim().uppercase()
            key == "UNTIL" || key == "COUNT"
        }
    val untilPart = "UNTIL=" + Instant.ofEpochMilli(untilUtcMillis).toUtcBasic()
    return (kept + untilPart).joinToString(";")
}

/**
 * Returns a human-friendly string for a given RRULE (e.g. "Repeats weekly on Tuesday").
 */
fun recurrenceToHumanReadable(
    rrule: String?,
    zone: ZoneId = ZoneId.systemDefault(),
): String? {
    if (rrule.isNullOrBlank()) return null
    val simple = parseSimpleRecurrence(rrule, zone) ?: return "Repeats (custom rule)"
    return "Repeats " + recurrenceDescription(simple)
}

/** "weekly on Tuesday", "monthly on the last Friday", "every 2 weeks until 2027-01-01, 8 times"… */
fun recurrenceDescription(simple: SimpleRecurrence, weekdayNames: (DayOfWeek) -> String = ::defaultDayName): String {
    val freqText = when (simple.freq) {
        RecurrenceFreq.Daily -> {
            val base = if (simple.interval == 1) "daily" else "every ${simple.interval} days"
            if (simple.byDays.isEmpty()) base else "$base on ${simple.byDays.dayList(weekdayNames)}"
        }
        RecurrenceFreq.Weekly -> {
            val base = if (simple.interval == 1) "weekly" else "every ${simple.interval} weeks"
            if (simple.byDays.isNotEmpty()) "$base on ${simple.byDays.dayList(weekdayNames)}" else base
        }
        RecurrenceFreq.Monthly -> {
            val base = if (simple.interval == 1) "monthly" else "every ${simple.interval} months"
            if (simple.monthlyOrdinal != null && simple.byDays.size == 1) {
                "$base on the ${ordinalLabel(simple.monthlyOrdinal)} ${weekdayNames(simple.byDays.first())}"
            } else if (simple.byDays.isNotEmpty()) {
                "$base on ${simple.byDays.dayList(weekdayNames)}"
            } else {
                base
            }
        }
        RecurrenceFreq.Yearly -> if (simple.interval == 1) "yearly" else "every ${simple.interval} years"
    }

    val endText = when (val e = simple.end) {
        RecurrenceEnd.Never -> ""
        is RecurrenceEnd.Until -> " until ${e.date}"
        is RecurrenceEnd.Count -> ", ${e.times} times"
    }

    return freqText + endText
}

private fun Set<DayOfWeek>.dayList(weekdayNames: (DayOfWeek) -> String): String =
    sortedBy { it.value }.joinToString(", ") { weekdayNames(it) }

private fun defaultDayName(day: DayOfWeek): String =
    day.name.lowercase().replaceFirstChar { c -> c.uppercase() }

/** "1st"…"5th" and "last" for monthly-by-position rules (-1 = last). */
fun ordinalLabel(ordinal: Int?): String = when (ordinal) {
    1 -> "1st"
    2 -> "2nd"
    3 -> "3rd"
    4 -> "4th"
    5 -> "5th"
    -1 -> "last"
    else -> "${ordinal ?: 1}th"
}

/**
 * Enumerates the dates on which [rrule] (anchored at its DTSTART date
 * [seriesStart]) produces an occurrence. Returns the first [count] occurrences
 * on or after [from]; an empty list when the rule is unsupported or ended.
 */
fun nextOccurrences(
    rrule: String?,
    seriesStart: LocalDate,
    from: LocalDate = seriesStart,
    count: Int = 5,
): List<LocalDate> {
    if (rrule.isNullOrBlank() || count <= 0) return emptyList()
    val simple = parseSimpleRecurrence(rrule) ?: return emptyList()

    val maxCount = (simple.end as? RecurrenceEnd.Count)?.times ?: Int.MAX_VALUE
    val untilDate = (simple.end as? RecurrenceEnd.Until)?.date
    val results = mutableListOf<LocalDate>()

    // Walk the series from its first occurrence so COUNT ends in the right place.
    var index = 0
    var cursor = seriesStart
    // A series that outlives this horizon is treated as never-ending.
    val horizon = maxOf(from, seriesStart).plusYears(30)
    while (cursor.isBefore(horizon) && results.size < count && index < maxCount) {
        if (matches(simple, seriesStart, cursor)) {
            index++
            if (untilDate != null && cursor.isAfter(untilDate)) break
            if (!cursor.isBefore(from)) results.add(cursor)
        }
        cursor = cursor.plusDays(1)
    }
    return results
}

/** Number of occurrences strictly before [date]; null when the rule is unsupported. */
fun occurrencesBefore(rrule: String?, seriesStart: LocalDate, date: LocalDate): Int? {
    if (rrule.isNullOrBlank()) return null
    val simple = parseSimpleRecurrence(rrule) ?: return null
    var count = 0
    var cursor = seriesStart
    val maxCount = (simple.end as? RecurrenceEnd.Count)?.times ?: Int.MAX_VALUE
    while (cursor.isBefore(date) && count < maxCount) {
        if (matches(simple, seriesStart, cursor)) count++
        cursor = cursor.plusDays(1)
    }
    return count
}

/**
 * The rule for the tail left after a series is split at [splitDate]: identical,
 * except a COUNT is reduced by the occurrences dropped before the split.
 */
fun rruleFromOccurrenceOnward(rrule: String, seriesStart: LocalDate, splitDate: LocalDate): String {
    val simple = parseSimpleRecurrence(rrule)
    val count = (simple?.end as? RecurrenceEnd.Count)?.times
    if (simple == null || count == null) return rrule
    val before = occurrencesBefore(rrule, seriesStart, splitDate) ?: 0
    val remaining = (count - before).coerceAtLeast(1)
    return rrule.split(';')
        .map { part -> if (part.uppercase().startsWith("COUNT=")) "COUNT=$remaining" else part }
        .joinToString(";")
}

private fun matches(simple: SimpleRecurrence, seriesStart: LocalDate, date: LocalDate): Boolean {
    val inInterval = when (simple.freq) {
        RecurrenceFreq.Daily -> ChronoUnit.DAYS.between(seriesStart, date) % simple.interval == 0L
        RecurrenceFreq.Weekly -> {
            // Weeks turn over on Monday (RFC default WKST) so interval rules
            // keep their parity even when the start is mid-week.
            val weeks = ChronoUnit.WEEKS.between(
                seriesStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
            )
            weeks % simple.interval == 0L
        }
        RecurrenceFreq.Monthly ->
            ChronoUnit.MONTHS.between(YearMonth.from(seriesStart), YearMonth.from(date)) % simple.interval == 0L
        RecurrenceFreq.Yearly -> (date.year - seriesStart.year) % simple.interval == 0
    }
    if (!inInterval) return false

    return when (simple.freq) {
        RecurrenceFreq.Daily ->
            simple.byDays.isEmpty() || date.dayOfWeek in simple.byDays
        RecurrenceFreq.Weekly ->
            simple.byDays.isEmpty() && date.dayOfWeek == seriesStart.dayOfWeek ||
                date.dayOfWeek in simple.byDays
        RecurrenceFreq.Monthly ->
            if (simple.monthlyOrdinal != null && simple.byDays.size == 1) {
                matchesMonthlyPosition(date, simple.monthlyOrdinal, simple.byDays.first())
            } else if (simple.byDays.isNotEmpty()) {
                date.dayOfWeek in simple.byDays
            } else {
                date.dayOfMonth == seriesStart.dayOfMonth
            }
        RecurrenceFreq.Yearly ->
            date.month == seriesStart.month && date.dayOfMonth == seriesStart.dayOfMonth
    }
}

private fun matchesMonthlyPosition(date: LocalDate, ordinal: Int, dayOfWeek: DayOfWeek): Boolean {
    if (date.dayOfWeek != dayOfWeek) return false
    return if (ordinal == -1) {
        date.plusDays(7).month != date.month
    } else {
        (date.dayOfMonth - 1) / 7 + 1 == ordinal
    }
}
