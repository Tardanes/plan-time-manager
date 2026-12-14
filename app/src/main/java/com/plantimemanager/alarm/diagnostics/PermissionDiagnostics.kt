package com.plantimemanager.alarm.diagnostics

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.domain.model.DiagnosticsSummary
import com.plantimemanager.alarm.domain.model.PermissionCheckItem
import com.plantimemanager.alarm.domain.model.PermissionKind

/**
 * Checks critical reliability permissions on Android 8..17 (including Pixel Android 14–17)
 * and builds direct Intents to each relevant system settings screen.
 */
class PermissionDiagnostics(
    private val context: Context
) {
    private val appContext = context.applicationContext

    fun inspect(): DiagnosticsSummary {
        val items = listOf(
            PermissionCheckItem(
                id = PermissionKind.EXACT_ALARM,
                title = appContext.getString(R.string.diag_exact_alarm_title),
                description = appContext.getString(R.string.diag_exact_alarm_desc),
                isGranted = isExactAlarmGranted(),
                isCritical = true
            ),
            PermissionCheckItem(
                id = PermissionKind.FULL_SCREEN_INTENT,
                title = appContext.getString(R.string.diag_fullscreen_title),
                description = appContext.getString(R.string.diag_fullscreen_desc),
                isGranted = isFullScreenIntentGranted(),
                isCritical = true
            ),
            PermissionCheckItem(
                id = PermissionKind.NOTIFICATIONS,
                title = appContext.getString(R.string.diag_notifications_title),
                description = appContext.getString(R.string.diag_notifications_desc),
                isGranted = areNotificationsGranted(),
                isCritical = true
            ),
            PermissionCheckItem(
                id = PermissionKind.BATTERY_OPTIMIZATION,
                title = appContext.getString(R.string.diag_battery_title),
                description = appContext.getString(R.string.diag_battery_desc),
                isGranted = isBatteryUnrestricted(),
                isCritical = false
            )
        )
        return DiagnosticsSummary(items)
    }

    fun isExactAlarmGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun isFullScreenIntentGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }
    }

    fun areNotificationsGranted(): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    fun isBatteryUnrestricted(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    fun buildSettingsIntent(kind: PermissionKind): Intent {
        val pkgUri = Uri.parse("package:${appContext.packageName}")
        val intent = when (kind) {
            PermissionKind.EXACT_ALARM -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
                } else {
                    buildAppDetailsIntent()
                }
            }
            PermissionKind.FULL_SCREEN_INTENT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri)
                } else {
                    buildNotificationSettingsIntent()
                }
            }
            PermissionKind.NOTIFICATIONS -> buildNotificationSettingsIntent()
            PermissionKind.BATTERY_OPTIMIZATION -> {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
            }
        }
        return if (intent.resolveActivity(appContext.packageManager) != null) {
            intent
        } else {
            buildAppDetailsIntent()
        }
    }

    private fun buildNotificationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
        }
    }

    fun buildAppDetailsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${appContext.packageName}")
        }
    }
}
