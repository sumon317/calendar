package com.sumon.calendar.data.reminders

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Alarm-style ringing for reminders. The full-screen alarm activity keeps a
 * looping ring until the user dismisses; a one-shot ring covers the case where
 * the device cannot show it.
 */
object AlarmRingtone {
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stopInternal() }

    private fun soundUri(context: Context, override: String?): Uri {
        override?.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()?.let { uri -> return uri }
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun start(context: Context, uri: Uri, loop: Boolean) {
        stopInternal()
        val appContext = context.applicationContext
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(appContext, uri)
                isLooping = loop
                setOnCompletionListener { if (!loop) stopInternal() }
                prepare()
                start()
            }
        }.getOrNull()
    }

    /** Rings until [stop] is called, for at most [maxMillis]. */
    fun ring(context: Context, soundOverride: String?, maxMillis: Long = 60_000L) {
        start(context, soundUri(context, soundOverride), loop = true)
        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, maxMillis)
        vibrate(context, longPattern = true)
    }

    /** A short alarm-style ring (about ten seconds). */
    fun ringOnce(context: Context, soundOverride: String?) {
        val appContext = context.applicationContext
        start(appContext, soundUri(appContext, soundOverride), loop = true)
        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, 10_000L)
        vibrate(appContext, longPattern = false)
    }

    fun stop(context: Context) {
        handler.removeCallbacks(stopRunnable)
        stopInternal()
    }

    private fun stopInternal() {
        player?.let { p ->
            runCatching { p.stop() }
            runCatching { p.release() }
        }
        player = null
    }

    private fun vibrate(context: Context, longPattern: Boolean) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val pattern = if (longPattern) longArrayOf(0, 800, 400, 800, 400) else longArrayOf(0, 400, 200, 400)
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
    }
}
