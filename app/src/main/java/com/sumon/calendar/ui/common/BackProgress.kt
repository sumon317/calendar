package com.sumon.calendar.ui.common

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Shrinks the surface as the user swipes back (predictive back) and calls
 * [onBack] when the gesture completes. A cancelled gesture resets the
 * visual progress.
 */
fun Modifier.predictiveBackSurface(enabled: Boolean, onBack: () -> Unit): Modifier = composed {
    var progress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event -> progress = event.progress }
            // Gesture completed
            progress = 0f
            onBack()
        } catch (_: CancellationException) {
            progress = 0f
        }
    }
    this
        .scale((1f - 0.08f * progress).coerceAtLeast(0f))
        .alpha((1f - 0.35f * progress).coerceAtLeast(0f))
}
