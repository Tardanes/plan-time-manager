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
 * Quick Settings tile «День»:
 * Tapping enables all alarms marked with «Включать кнопкой День».
 */
class DayModeTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val app = application as PlanTimeApp
            app.container.alarmController.activateDayMode()
            refreshTile()
        }
    }

    private fun refreshTile() {
        scope.launch {
            val tile = qsTile ?: return@launch
            val app = application as PlanTimeApp
            val alarms = app.container.alarmController.getAllAlarms()
            val dayAlarms = alarms.filter { it.includeInDay }
            val activeCount = dayAlarms.count { it.isEnabled }

            tile.label = getString(R.string.mode_day)
            tile.state = if (dayAlarms.isNotEmpty() && activeCount == dayAlarms.size) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (dayAlarms.isEmpty()) {
                    getString(R.string.tile_subtitle_none)
                } else {
                    getString(R.string.widget_day_status, activeCount, dayAlarms.size)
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
