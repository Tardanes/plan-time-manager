package com.plantimemanager.alarm.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import com.plantimemanager.alarm.tile.DayModeTileService
import com.plantimemanager.alarm.tile.SleepModeTileService

/**
 * Triggers refreshes for both home-screen widgets («День» and «Сон»)
 * and both Quick Settings tiles whenever alarm states change.
 */
object WidgetAndTileUpdater {

    fun notifyAll(context: Context) {
        val appContext = context.applicationContext
        updateWidgetClass(appContext, DayModeWidgetProvider::class.java)
        updateWidgetClass(appContext, SleepModeWidgetProvider::class.java)

        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, DayModeTileService::class.java)
            )
        }
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, SleepModeTileService::class.java)
            )
        }
    }

    private fun updateWidgetClass(context: Context, providerClass: Class<*>) {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, providerClass)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isEmpty()) return

        when (providerClass) {
            DayModeWidgetProvider::class.java ->
                DayModeWidgetProvider.updateWidgetsAsync(context, manager, ids)
            SleepModeWidgetProvider::class.java ->
                SleepModeWidgetProvider.updateWidgetsAsync(context, manager, ids)
        }
    }
}
