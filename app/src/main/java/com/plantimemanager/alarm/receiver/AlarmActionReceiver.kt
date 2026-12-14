package com.plantimemanager.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.service.AlarmRingingService
import com.plantimemanager.alarm.service.AlarmRingingStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles Dismiss and Snooze action buttons directly from the heads-up / lockscreen notification.
 */
class AlarmActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val ids = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toList().orEmpty()
        val hasTestAlarm = ids.contains(AlarmRingingStateHolder.TEST_ALARM_ID)
        val realIds = ids.filter { it != AlarmRingingStateHolder.TEST_ALARM_ID }

        val pendingResult = goAsync()
        val app = context.applicationContext as PlanTimeApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_DISMISS -> {
                        if (hasTestAlarm) {
                            AlarmRingingService.removeAlarms(context, listOf(AlarmRingingStateHolder.TEST_ALARM_ID))
                        }
                        if (realIds.isNotEmpty() || !hasTestAlarm) {
                            app.container.alarmController.dismissRingingAlarms(realIds)
                        }
                    }
                    ACTION_SNOOZE -> {
                        if (hasTestAlarm) {
                            AlarmRingingService.removeAlarms(context, listOf(AlarmRingingStateHolder.TEST_ALARM_ID))
                            app.container.alarmController.scheduleTestAlarmInSeconds(60)
                        }
                        if (realIds.isNotEmpty() || !hasTestAlarm) {
                            app.container.alarmController.snoozeRingingAlarms(realIds)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_DISMISS = "com.plantimemanager.alarm.action.NOTIFICATION_DISMISS"
        const val ACTION_SNOOZE = "com.plantimemanager.alarm.action.NOTIFICATION_SNOOZE"
        const val EXTRA_ALARM_IDS = "extra_alarm_ids"
    }
}
