package com.sumon.calendar.data

/**
 * Represents a calendar account or local device calendar available on the Android system.
 */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    val isPrimary: Boolean = false,
    val isEnabled: Boolean = true,
    /** Whether the user may add events to it and edit the ones already there. */
    val canModifyContents: Boolean = true,
    /** Stored on the device only (no account, no sync). */
    val isLocal: Boolean = false,
)
