package com.plantimemanager.alarm.domain.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

data class CyclicAlarm(
    val id: Long = 0L,
    val title: String,
    val intervalMinutes: Int,
    val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
    val isEnabled: Boolean = true,
    val includeInDay: Boolean = true,
    val includeInSleep: Boolean = true,
    val vibrate: Boolean = true,
    val soundEnabled: Boolean = true,
    val ringtoneUri: String? = null,
    val nextTriggerAtMillis: Long? = null,
    val isSnoozed: Boolean = false,
    val snoozeCount: Int = 0,
    val isRinging: Boolean = false,
    val lastDismissedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val intervalHoursPart: Int
        get() = intervalMinutes / 60

    val intervalMinutesPart: Int
        get() = intervalMinutes % 60

    val intervalMillis: Long
        get() = intervalMinutes.toLong() * MILLIS_PER_MINUTE

    val snoozeMillis: Long
        get() = snoozeMinutes.toLong() * MILLIS_PER_MINUTE

    fun formatIntervalShort(): String {
        val h = intervalHoursPart
        val m = intervalMinutesPart
        return when {
            h > 0 && m > 0 -> "${h} ч ${m} мин"
            h > 0 -> "${h} ч"
            else -> "${m} мин"
        }
    }

    fun formatNextTriggerTime(): String? {
        val trigger = nextTriggerAtMillis ?: return null
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date(trigger))
    }

    fun formatRemainingCountdown(nowMillis: Long): String? {
        val trigger = nextTriggerAtMillis ?: return null
        val remainingMillis = max(0L, trigger - nowMillis)
        val totalSeconds = (remainingMillis + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 -> String.format(Locale.getDefault(), "%d ч %02d мин", hours, minutes)
            minutes > 0 -> String.format(Locale.getDefault(), "%d мин %02d с", minutes, seconds)
            else -> String.format(Locale.getDefault(), "%d с", seconds)
        }
    }

    companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        const val MIN_INTERVAL_MINUTES = 1
        const val MAX_INTERVAL_MINUTES = 24 * 60
        const val DEFAULT_INTERVAL_MINUTES = 60
        const val DEFAULT_SNOOZE_MINUTES = 5
        const val MIN_SNOOZE_MINUTES = 1
        const val MAX_SNOOZE_MINUTES = 120
    }
}
