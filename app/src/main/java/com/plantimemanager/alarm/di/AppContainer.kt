package com.plantimemanager.alarm.di

import android.content.Context
import com.plantimemanager.alarm.data.local.AlarmDatabase
import com.plantimemanager.alarm.data.preferences.AppSettingsStore
import com.plantimemanager.alarm.data.repository.AlarmRepository
import com.plantimemanager.alarm.diagnostics.PermissionDiagnostics
import com.plantimemanager.alarm.domain.controller.AlarmController
import com.plantimemanager.alarm.domain.controller.ExternalSurfaceRefresher
import com.plantimemanager.alarm.domain.controller.RingingBridge
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.scheduler.AlarmScheduler
import com.plantimemanager.alarm.scheduler.SystemAlarmScheduler
import com.plantimemanager.alarm.service.AlarmNotificationHelper
import com.plantimemanager.alarm.service.AlarmRingingService
import com.plantimemanager.alarm.service.AlarmRingingStateHolder
import com.plantimemanager.alarm.widget.WidgetAndTileUpdater

class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val database: AlarmDatabase = AlarmDatabase.create(appContext)
    val alarmRepository: AlarmRepository = AlarmRepository(database.alarmDao())
    val settingsStore: AppSettingsStore = AppSettingsStore(appContext)
    val alarmScheduler: AlarmScheduler = SystemAlarmScheduler(appContext)
    val notificationHelper: AlarmNotificationHelper = AlarmNotificationHelper(appContext)
    val permissionDiagnostics: PermissionDiagnostics = PermissionDiagnostics(appContext)

    private val ringingBridge = object : RingingBridge {
        override fun startOrUpdateRinging(alarms: List<CyclicAlarm>) {
            AlarmRingingStateHolder.mergeRinging(alarms)
            AlarmRingingService.startOrUpdate(appContext)
        }

        override fun removeFromRinging(alarmIds: List<Long>) {
            AlarmRingingService.removeAlarms(appContext, alarmIds)
        }

        override fun showMissedAlarms(alarms: List<CyclicAlarm>) {
            notificationHelper.showMissedAlarmsNotification(alarms)
        }

        override fun syncRingingSnapshot(activeRingingAlarms: List<CyclicAlarm>) {
            // Preserve synthetic test alarm if currently ringing alongside real alarms
            val testAlarm = AlarmRingingStateHolder.ringingAlarms.value
                .firstOrNull { it.id == AlarmRingingStateHolder.TEST_ALARM_ID }
            val combined = if (testAlarm != null) {
                activeRingingAlarms + testAlarm
            } else {
                activeRingingAlarms
            }
            AlarmRingingStateHolder.setRinging(combined)
        }
    }

    private val surfaceRefresher = ExternalSurfaceRefresher {
        WidgetAndTileUpdater.notifyAll(appContext)
    }

    val alarmController: AlarmController = AlarmController(
        repository = alarmRepository,
        scheduler = alarmScheduler,
        ringingBridge = ringingBridge,
        surfaceRefresher = surfaceRefresher
    )
}
