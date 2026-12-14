package com.plantimemanager.alarm.scheduler

interface AlarmScheduler {
    fun scheduleNextAlarm(triggerAtMillis: Long)
    fun cancelNextAlarm()
    fun scheduleTestAlarm(triggerAtMillis: Long)
    fun canScheduleExactAlarms(): Boolean
}
