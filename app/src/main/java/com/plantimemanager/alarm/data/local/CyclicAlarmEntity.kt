package com.plantimemanager.alarm.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.plantimemanager.alarm.domain.model.CyclicAlarm

@Entity(tableName = "cyclic_alarms")
data class CyclicAlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val intervalMinutes: Int,
    val snoozeMinutes: Int,
    val isEnabled: Boolean,
    val includeInDay: Boolean,
    val includeInSleep: Boolean,
    val vibrate: Boolean,
    val soundEnabled: Boolean,
    val ringtoneUri: String?,
    val nextTriggerAtMillis: Long?,
    val isSnoozed: Boolean,
    val snoozeCount: Int,
    val isRinging: Boolean,
    val lastDismissedAtMillis: Long?,
    val createdAtMillis: Long
) {
    fun toDomain(): CyclicAlarm = CyclicAlarm(
        id = id,
        title = title,
        intervalMinutes = intervalMinutes,
        snoozeMinutes = snoozeMinutes,
        isEnabled = isEnabled,
        includeInDay = includeInDay,
        includeInSleep = includeInSleep,
        vibrate = vibrate,
        soundEnabled = soundEnabled,
        ringtoneUri = ringtoneUri,
        nextTriggerAtMillis = nextTriggerAtMillis,
        isSnoozed = isSnoozed,
        snoozeCount = snoozeCount,
        isRinging = isRinging,
        lastDismissedAtMillis = lastDismissedAtMillis,
        createdAtMillis = createdAtMillis
    )

    companion object {
        fun fromDomain(alarm: CyclicAlarm): CyclicAlarmEntity = CyclicAlarmEntity(
            id = alarm.id,
            title = alarm.title,
            intervalMinutes = alarm.intervalMinutes,
            snoozeMinutes = alarm.snoozeMinutes,
            isEnabled = alarm.isEnabled,
            includeInDay = alarm.includeInDay,
            includeInSleep = alarm.includeInSleep,
            vibrate = alarm.vibrate,
            soundEnabled = alarm.soundEnabled,
            ringtoneUri = alarm.ringtoneUri,
            nextTriggerAtMillis = alarm.nextTriggerAtMillis,
            isSnoozed = alarm.isSnoozed,
            snoozeCount = alarm.snoozeCount,
            isRinging = alarm.isRinging,
            lastDismissedAtMillis = alarm.lastDismissedAtMillis,
            createdAtMillis = alarm.createdAtMillis
        )
    }
}
