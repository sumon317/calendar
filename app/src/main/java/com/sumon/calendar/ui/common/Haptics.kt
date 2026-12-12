package com.sumon.calendar.ui.common

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** False when the user turned haptic feedback off in Settings. */
val LocalHapticsEnabled = compositionLocalOf { true }

/** Long-press style feedback, respecting the haptics setting. */
class Haptics(private val perform: () -> Unit) {
    fun tick() = perform()
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val enabled = LocalHapticsEnabled.current
    return remember(view, enabled) {
        Haptics {
            if (enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
    }
}
