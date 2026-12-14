package com.plantimemanager.alarm.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.plantimemanager.alarm.receiver.AlarmTriggerReceiver
import com.plantimemanager.alarm.ui.main.MainActivity

/**
 * Single-next-slot exact alarm scheduler backed by [AlarmManager.setAlarmClock].
 *
 * Why `setAlarmClock`:
 * - Explicitly exempt from Doze and App Standby restrictions on Android 8..17 (including Pixel).
 * - Automatically wakes the device and delivers the PendingIntent precisely on time.
 * - Shows the true next alarm indicator in system status bar / lock screen.
 */
class SystemAlarmScheduler(
    private val context: Context
) : AlarmScheduler {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    override fun scheduleNextAlarm(triggerAtMillis: Long) {
        val safeTrigger = maxOf(triggerAtMillis, System.currentTimeMillis() + 500L)
        val operation = buildTriggerPendingIntent(isTest = false)
        val showIntent = buildShowPendingIntent()

        try {
            val info = AlarmManager.AlarmClockInfo(safeTrigger, showIntent)
            alarmManager.setAlarmClock(info, operation)
            Log.i(TAG, "Scheduled exact AlarmClock at $safeTrigger")
        } catch (se: SecurityException) {
            // Fallback if exact alarm permission was manually revoked by user on API 31+
            Log.w(TAG, "Exact alarm permission revoked; falling back to setAndAllowWhileIdle", se)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, operation)
        }
    }

    override fun cancelNextAlarm() {
        val operation = buildTriggerPendingIntent(isTest = false)
        alarmManager.cancel(operation)
        operation.cancel()
        Log.i(TAG, "Cancelled scheduled AlarmClock")
    }

    override fun scheduleTestAlarm(triggerAtMillis: Long) {
        val safeTrigger = maxOf(triggerAtMillis, System.currentTimeMillis() + 1_000L)
        val operation = buildTriggerPendingIntent(isTest = true)
        val showIntent = buildShowPendingIntent()
        try {
            val info = AlarmManager.AlarmClockInfo(safeTrigger, showIntent)
            alarmManager.setAlarmClock(info, operation)
        } catch (se: SecurityException) {
            Log.w(TAG, "Exact alarm permission revoked for test alarm", se)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, operation)
        }
    }

    private fun buildTriggerPendingIntent(isTest: Boolean): PendingIntent {
        val intent = Intent(context, AlarmTriggerReceiver::class.java).apply {
            action = if (isTest) {
                AlarmTriggerReceiver.ACTION_TEST_ALARM_TRIGGERED
            } else {
                AlarmTriggerReceiver.ACTION_ALARM_TRIGGERED
            }
        }
        val requestCode = if (isTest) REQUEST_CODE_TEST_ALARM else REQUEST_CODE_NEXT_ALARM
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_SHOW_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val TAG = "SystemAlarmScheduler"
        private const val REQUEST_CODE_NEXT_ALARM = 1001
        private const val REQUEST_CODE_TEST_ALARM = 1002
        private const val REQUEST_CODE_SHOW_APP = 1003
    }
}
