package com.plantimemanager.alarm.service

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Alarm-grade vibration using [VibrationAttributes.USAGE_ALARM] (API 33+)
 * or [AudioAttributes.USAGE_ALARM] (API 26..32) so vibration fires reliably even in DND/silent modes.
 */
class AlarmVibrator(
    context: Context
) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.applicationContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    var isVibrating: Boolean = false
        private set

    @Synchronized
    fun start() {
        if (isVibrating) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        val effect = VibrationEffect.createWaveform(PATTERN_TIMINGS, PATTERN_AMPLITUDES, 0)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                v.vibrate(effect, attrs)
            }
            isVibrating = true
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun stop() {
        isVibrating = false
        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val PATTERN_TIMINGS = longArrayOf(0L, 600L, 400L)
        private val PATTERN_AMPLITUDES = intArrayOf(0, VibrationEffect.DEFAULT_AMPLITUDE, 0)
    }
}
