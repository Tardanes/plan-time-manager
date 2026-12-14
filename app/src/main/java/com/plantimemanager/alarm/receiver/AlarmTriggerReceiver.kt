package com.plantimemanager.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.service.AlarmRingingService
import com.plantimemanager.alarm.service.AlarmWakeLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives exact alarm broadcasts from [android.app.AlarmManager.setAlarmClock].
 * Acquires a short CPU wake lock handoff so Doze cannot suspend the process
 * before [AlarmRingingService] enters foreground.
 */
class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.i(TAG, "Received alarm broadcast: $action")
        AlarmWakeLock.acquireHandoff(context)

        if (action == ACTION_TEST_ALARM_TRIGGERED) {
            AlarmRingingService.startTestAlarm(context)
            return
        }

        if (action != ACTION_ALARM_TRIGGERED) {
            AlarmWakeLock.releaseHandoff()
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as PlanTimeApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val triggered = app.container.alarmController.onAlarmTriggerFired()
                if (triggered.isEmpty()) {
                    AlarmWakeLock.releaseHandoff()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error handling alarm trigger", t)
                AlarmWakeLock.releaseHandoff()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "AlarmTriggerReceiver"
        const val ACTION_ALARM_TRIGGERED = "com.plantimemanager.alarm.action.ALARM_TRIGGERED"
        const val ACTION_TEST_ALARM_TRIGGERED = "com.plantimemanager.alarm.action.TEST_ALARM_TRIGGERED"
    }
}
