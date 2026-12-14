package com.plantimemanager.alarm.data.preferences

import android.content.Context
import android.content.SharedPreferences

class AppSettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoSilenceMinutes: Int
        get() = prefs.getInt(KEY_AUTO_SILENCE_MINUTES, DEFAULT_AUTO_SILENCE_MINUTES)
            .coerceIn(MIN_AUTO_SILENCE_MINUTES, MAX_AUTO_SILENCE_MINUTES)
        set(value) {
            prefs.edit()
                .putInt(KEY_AUTO_SILENCE_MINUTES, value.coerceIn(MIN_AUTO_SILENCE_MINUTES, MAX_AUTO_SILENCE_MINUTES))
                .apply()
        }

    val autoSilenceMillis: Long
        get() = autoSilenceMinutes.toLong() * 60_000L

    var defaultSnoozeMinutes: Int
        get() = prefs.getInt(KEY_DEFAULT_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES)
            .coerceIn(1, 120)
        set(value) {
            prefs.edit()
                .putInt(KEY_DEFAULT_SNOOZE_MINUTES, value.coerceIn(1, 120))
                .apply()
        }

    companion object {
        private const val PREFS_NAME = "plan_time_manager_settings"
        private const val KEY_AUTO_SILENCE_MINUTES = "auto_silence_minutes"
        private const val KEY_DEFAULT_SNOOZE_MINUTES = "default_snooze_minutes"

        const val DEFAULT_AUTO_SILENCE_MINUTES = 5
        const val MIN_AUTO_SILENCE_MINUTES = 1
        const val MAX_AUTO_SILENCE_MINUTES = 30
        const val DEFAULT_SNOOZE_MINUTES = 5
    }
}
