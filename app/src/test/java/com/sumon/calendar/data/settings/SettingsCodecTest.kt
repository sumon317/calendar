package com.sumon.calendar.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsCodecTest {

    @Test
    fun `preference maps survive characters that are part of the encoding`() {
        val map = linkedMapOf(
            "a;b" to "x=y",
            "plain" to "",
            "sp ace/ümlaut" to "100%, sure & done",
            "plus" to "1+2",
        )
        val encoded = PrefCodec.encodeMap(map)
        assertEquals(map, PrefCodec.decodeMap(encoded))
        assertEquals(emptyMap<String, String>(), PrefCodec.decodeMap(null))
        assertEquals(emptyMap<String, String>(), PrefCodec.decodeMap("  "))
        // An entry without a key is dropped instead of crashing.
        assertEquals(mapOf("ok" to "1"), PrefCodec.decodeMap("=lost;ok=1"))
    }

    @Test
    fun `id sets and reminder lists round-trip per calendar`() {
        val hidden = mapOf(1L to setOf(10L, 11L), 2L to emptySet())
        assertEquals(hidden, PrefCodec.decodeLongSets(PrefCodec.encodeLongSets(hidden)))
        assertEquals(emptyMap<Long, Set<Long>>(), PrefCodec.decodeLongSets("garbage"))

        val reminders = mapOf(7L to listOf(10, 60, 1440))
        assertEquals(reminders, PrefCodec.decodeLongListMap(PrefCodec.encodeLongListMap(reminders)))

        val views = mapOf("Month" to setOf(3L, 4L))
        assertEquals(views, PrefCodec.decodeStringSets(PrefCodec.encodeStringSets(views)))
    }

    @Test
    fun `calendar defaults keep set values and drop unset ones`() {
        val defaults = CalendarDefaults(durationMinutes = 45, reminders = listOf(15, 60), allDayReminderMinuteOfDay = 8 * 60)
        assertEquals(defaults, CalendarDefaults.decode(defaults.encode()))

        val partial = CalendarDefaults(durationMinutes = 30)
        assertEquals(partial, CalendarDefaults.decode(partial.encode()))
        assertNull(CalendarDefaults.decode(partial.encode()).reminders)
        assertEquals(CalendarDefaults(), CalendarDefaults.decode(null))
        assertEquals(CalendarDefaults(), CalendarDefaults.decode(""))
    }

    @Test
    fun `notification settings tell silent, default and custom sounds apart`() {
        val custom = CalendarNotificationSettings(enabled = false, soundUri = "content://media/1", fullScreen = true)
        assertEquals(custom, CalendarNotificationSettings.decode(custom.encode()))

        val silent = CalendarNotificationSettings(soundUri = "")
        assertEquals("", CalendarNotificationSettings.decode(silent.encode()).soundUri)
        assertNull(CalendarNotificationSettings.decode(CalendarNotificationSettings.Default.encode()).soundUri)
        assertEquals(CalendarNotificationSettings.Default, CalendarNotificationSettings.decode("broken"))
    }

    @Test
    fun `calendar groups and set-time reminders round-trip`() {
        val group = CalendarGroup(id = 3L, name = "Work; private = all", calendarIds = setOf(1L, 2L, 3L))
        assertEquals(group, CalendarGroup.decode(3L, group.encode()))
        assertNull(CalendarGroup.decode(1L, ""))

        val reminder = com.sumon.calendar.domain.SetTimeReminder(daysBefore = 1, atTime = java.time.LocalTime.of(20, 0))
        assertEquals(reminder, com.sumon.calendar.domain.SetTimeReminder.decode(reminder.encode()))
        assertNull(com.sumon.calendar.domain.SetTimeReminder.decode("soon"))
    }
}
