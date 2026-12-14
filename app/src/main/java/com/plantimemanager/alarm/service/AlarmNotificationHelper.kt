package com.plantimemanager.alarm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.receiver.AlarmActionReceiver
import com.plantimemanager.alarm.ui.main.MainActivity
import com.plantimemanager.alarm.ui.ring.AlarmRingActivity

class AlarmNotificationHelper(
    private val context: Context
) {
    private val notificationManager: NotificationManager =
        context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val ringingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING,
            context.getString(R.string.channel_alarm_ringing_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alarm_ringing_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            // Sound & vibration are handled directly by AlarmRingingService on USAGE_ALARM
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
        }

        val missedChannel = NotificationChannel(
            CHANNEL_ALARM_MISSED,
            context.getString(R.string.channel_alarm_missed_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_alarm_missed_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        notificationManager.createNotificationChannel(ringingChannel)
        notificationManager.createNotificationChannel(missedChannel)
    }

    fun buildRingingNotification(ringingAlarms: List<CyclicAlarm>): Notification {
        ensureChannels()

        val fullScreenIntent = Intent(context, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_FULL_SCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmIds = ringingAlarms.map { it.id }.toLongArray()
        val isMulti = ringingAlarms.size > 1

        val dismissIntent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = AlarmActionReceiver.ACTION_DISMISS
            putExtra(AlarmActionReceiver.EXTRA_ALARM_IDS, alarmIds)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ACTION_DISMISS,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = AlarmActionReceiver.ACTION_SNOOZE
            putExtra(AlarmActionReceiver.EXTRA_ALARM_IDS, alarmIds)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ACTION_SNOOZE,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isMulti) {
            context.getString(R.string.ring_multi_header, ringingAlarms.size)
        } else {
            val single = ringingAlarms.firstOrNull()
            single?.title?.ifBlank { context.getString(R.string.default_alarm_title) }
                ?: context.getString(R.string.default_alarm_title)
        }

        val contentText = if (isMulti) {
            ringingAlarms.joinToString(", ") {
                it.title.ifBlank { context.getString(R.string.default_alarm_title) }
            }
        } else {
            val single = ringingAlarms.firstOrNull()
            if (single != null) {
                if (single.isSnoozed) {
                    context.getString(R.string.ring_subtitle_snoozed, single.formatIntervalShort())
                } else {
                    context.getString(R.string.ring_subtitle_interval, single.formatIntervalShort())
                }
            } else {
                context.getString(R.string.app_name)
            }
        }

        val dismissLabel = if (isMulti) {
            context.getString(R.string.action_dismiss_all)
        } else {
            context.getString(R.string.action_dismiss)
        }
        val snoozeLabel = if (isMulti) {
            context.getString(R.string.action_snooze_all)
        } else {
            val mins = ringingAlarms.firstOrNull()?.snoozeMinutes ?: CyclicAlarm.DEFAULT_SNOOZE_MINUTES
            context.getString(R.string.action_snooze_short, mins)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(R.drawable.ic_dismiss, dismissLabel, dismissPendingIntent)
            .addAction(R.drawable.ic_snooze, snoozeLabel, snoozePendingIntent)

        if (isMulti) {
            val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(title)
            ringingAlarms.forEach { alarm ->
                val name = alarm.title.ifBlank { context.getString(R.string.default_alarm_title) }
                inboxStyle.addLine("$name · ${alarm.formatIntervalShort()}")
            }
            builder.setStyle(inboxStyle)
        }

        return builder.build()
    }

    fun showMissedAlarmsNotification(missedAlarms: List<CyclicAlarm>) {
        if (missedAlarms.isEmpty()) return
        ensureChannels()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val names = missedAlarms.joinToString(", ") {
            it.title.ifBlank { context.getString(R.string.default_alarm_title) }
        }
        val title = if (missedAlarms.size == 1) {
            context.getString(R.string.missed_alarm_title_single)
        } else {
            context.getString(R.string.missed_alarm_title_multi, missedAlarms.size)
        }
        val body = context.getString(R.string.missed_alarm_body, names)

        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM_MISSED)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            notificationManager.notify(NOTIFICATION_ID_MISSED, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelRingingNotification() {
        notificationManager.cancel(NOTIFICATION_ID_RINGING)
    }

    companion object {
        const val CHANNEL_ALARM_RINGING = "alarm_ringing_v1"
        const val CHANNEL_ALARM_MISSED = "alarm_missed_v1"
        const val NOTIFICATION_ID_RINGING = 2001
        const val NOTIFICATION_ID_MISSED = 2002

        private const val REQUEST_CODE_FULL_SCREEN = 3001
        private const val REQUEST_CODE_ACTION_DISMISS = 3002
        private const val REQUEST_CODE_ACTION_SNOOZE = 3003
        private const val REQUEST_CODE_OPEN_APP = 3004
        private const val REQUEST_CODE_OPEN_APP_MISSED = 3005
    }
}
