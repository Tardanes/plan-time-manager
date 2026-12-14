package com.plantimemanager.alarm.receiver

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.plantimemanager.alarm.PlanTimeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores exact alarm schedules after device reboot, app update, clock/timezone changes,
 * or when the user grants `SCHEDULE_EXACT_ALARM` in system settings.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in HANDLED_ACTIONS) return
        Log.i(TAG, "Recovering alarm schedule after system event: $action")

        val pendingResult = goAsync()
        val app = context.applicationContext as PlanTimeApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.alarmController.recoverScheduleAfterSystemEvent()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to recover alarms on $action", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SystemEventReceiver"
        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
