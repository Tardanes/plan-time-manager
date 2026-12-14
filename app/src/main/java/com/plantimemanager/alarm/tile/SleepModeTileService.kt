package com.plantimemanager.alarm.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile «Сон»:
 * Tapping disables all active alarms marked with «Выключать кнопкой Сон».
 */
class SleepModeTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val app = application as PlanTimeApp
            app.container.alarmController.activateSleepMode()
            refreshTile()
        }
    }

    private fun refreshTile() {
        scope.launch {
            val tile = qsTile ?: return@launch
            val app = application as PlanTimeApp
            val alarms = app.container.alarmController.getAllAlarms()
            val sleepAlarms = alarms.filter { it.includeInSleep }
            val activeCount = sleepAlarms.count { it.isEnabled }

            tile.label = getString(R.string.mode_sleep)
            // Sleep mode is considered "active" when all sleep-managed alarms are turned off
            tile.state = if (sleepAlarms.isNotEmpty() && activeCount == 0) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    sleepAlarms.isEmpty() -> getString(R.string.tile_subtitle_none)
                    activeCount == 0 -> getString(R.string.widget_sleep_status_off)
                    else -> getString(R.string.widget_sleep_status_active, activeCount)
                }
            }
            tile.updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
