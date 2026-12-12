package com.sumon.calendar.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupCodecTest {

    @Test
    fun `settings survive a backup round-trip`() {
        val settings = linkedMapOf(
            "theme_mode" to "DARK",
            "alarm_sound" to "content://settings/system/alarm_alert",
            "empty" to null,
            "weird" to "a=b;c\nd",
        )
        val restored = SettingsBackupCodec.decode(SettingsBackupCodec.encode(settings))
        assertEquals(mapOf("theme_mode" to "DARK", "alarm_sound" to "content://settings/system/alarm_alert", "empty" to "", "weird" to "a=b;c\nd"), restored)
    }

    @Test
    fun `foreign or damaged files are rejected`() {
        assertNull(SettingsBackupCodec.decode(""))
        assertNull(SettingsBackupCodec.decode("BEGIN:VCALENDAR\nEND:VCALENDAR"))
        assertEquals(emptyMap<String, String>(), SettingsBackupCodec.decode(SettingsBackupCodec.HEADER + "\r\n"))
    }
}
