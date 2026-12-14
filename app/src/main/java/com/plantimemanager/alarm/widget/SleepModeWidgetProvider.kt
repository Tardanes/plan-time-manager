package com.plantimemanager.alarm.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Home screen widget «Сон»:
 * One tap disables all active alarms marked with «Выключать кнопкой Сон».
 */
class SleepModeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgetsAsync(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ACTIVATE_SLEEP) {
            val pendingResult = goAsync()
            val app = context.applicationContext as PlanTimeApp
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val result = app.container.alarmController.activateSleepMode()
                    val msg = if (result.changedCount > 0) {
                        context.getString(R.string.toast_sleep_disabled, result.changedCount)
                    } else if (result.totalEligibleCount == 0) {
                        context.getString(R.string.toast_sleep_none_marked)
                    } else {
                        context.getString(R.string.toast_sleep_already_off)
                    }
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_ACTIVATE_SLEEP = "com.plantimemanager.alarm.widget.ACTION_ACTIVATE_SLEEP"
        private const val REQUEST_CODE = 4102

        fun updateWidgetsAsync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val app = context.applicationContext as? PlanTimeApp ?: return
            CoroutineScope(Dispatchers.IO).launch {
                val alarms = app.container.alarmController.getAllAlarms()
                val sleepAlarms = alarms.filter { it.includeInSleep }
                val activeSleepAlarms = sleepAlarms.count { it.isEnabled }
                val statusText = if (sleepAlarms.isEmpty()) {
                    context.getString(R.string.widget_sleep_status_empty)
                } else if (activeSleepAlarms == 0) {
                    context.getString(R.string.widget_sleep_status_off)
                } else {
                    context.getString(R.string.widget_sleep_status_active, activeSleepAlarms)
                }

                val views = buildRemoteViews(context, statusText)
                for (id in appWidgetIds) {
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }

        fun buildRemoteViews(context: Context, statusText: String): RemoteViews {
            val clickIntent = Intent(context, SleepModeWidgetProvider::class.java).apply {
                action = ACTION_ACTIVATE_SLEEP
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return RemoteViews(context.packageName, R.layout.widget_sleep).apply {
                setTextViewText(R.id.tvWidgetSleepStatus, statusText)
                setOnClickPendingIntent(R.id.widgetSleepRoot, pendingIntent)
            }
        }
    }
}
