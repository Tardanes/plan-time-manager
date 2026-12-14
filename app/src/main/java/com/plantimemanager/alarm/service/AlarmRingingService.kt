package com.plantimemanager.alarm.service

import android.app.KeyguardManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.ui.ring.AlarmRingActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service responsible for active alarm ringing:
 * - Uses `systemExempted` FGS type on Android 14+ when exact alarm permission is held
 *   (falling back safely to `mediaPlayback`).
 * - Plays audio strictly on `AudioAttributes.USAGE_ALARM` (`STREAM_ALARM`).
 * - Runs `USAGE_ALARM` vibration waveform.
 * - Supports multiple simultaneous alarms merged into a single session.
 * - Enforces configurable auto-silence timeout (default 5 minutes).
 * - Automatically shows full-screen lock-screen UI when screen is off/locked,
 *   and heads-up notification when screen is unlocked and active.
 */
class AlarmRingingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var audioPlayer: AlarmAudioPlayer
    private lateinit var alarmVibrator: AlarmVibrator
    private lateinit var notificationHelper: AlarmNotificationHelper

    private var serviceWakeLock: PowerManager.WakeLock? = null
    private var timeoutJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        audioPlayer = AlarmAudioPlayer(this)
        alarmVibrator = AlarmVibrator(this)
        notificationHelper = AlarmNotificationHelper(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_START_OR_UPDATE -> {
                handleStartOrUpdateFromState()
            }
            ACTION_START_TEST_ALARM -> {
                val testAlarm = CyclicAlarm(
                    id = AlarmRingingStateHolder.TEST_ALARM_ID,
                    title = getString(R.string.test_alarm_title),
                    intervalMinutes = 60,
                    snoozeMinutes = 1,
                    isEnabled = true,
                    vibrate = true,
                    soundEnabled = true,
                    isRinging = true
                )
                AlarmRingingStateHolder.mergeRinging(listOf(testAlarm))
                handleStartOrUpdateFromState()
            }
            ACTION_REMOVE_ALARMS -> {
                val ids = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toList().orEmpty()
                val remaining = AlarmRingingStateHolder.removeByIds(ids)
                if (remaining.isEmpty()) {
                    stopRingingAndSelf()
                } else {
                    refreshActiveRinging(remaining, resetTimeout = false)
                }
            }
            ACTION_STOP_ALL -> {
                AlarmRingingStateHolder.clear()
                stopRingingAndSelf()
            }
            else -> {
                if (AlarmRingingStateHolder.ringingAlarms.value.isEmpty()) {
                    stopRingingAndSelf()
                } else {
                    handleStartOrUpdateFromState()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStartOrUpdateFromState() {
        val activeAlarms = AlarmRingingStateHolder.ringingAlarms.value
        if (activeAlarms.isEmpty()) {
            // Attempt recovery from DB in case process restarted
            serviceScope.launch {
                val app = application as PlanTimeApp
                val dbRinging = app.container.alarmRepository.getRinging()
                if (dbRinging.isEmpty()) {
                    stopRingingAndSelf()
                } else {
                    AlarmRingingStateHolder.setRinging(dbRinging)
                    refreshActiveRinging(dbRinging, resetTimeout = true)
                }
            }
            return
        }
        refreshActiveRinging(activeAlarms, resetTimeout = true)
    }

    private fun refreshActiveRinging(alarms: List<CyclicAlarm>, resetTimeout: Boolean) {
        val app = application as PlanTimeApp
        val timeoutMs = app.container.settingsStore.autoSilenceMillis

        acquireServiceWakeLock(timeoutMs + 15_000L)

        val notification = notificationHelper.buildRingingNotification(alarms)
        startForegroundCompat(notification)

        // Release receiver handoff lock now that service is safely in foreground
        AlarmWakeLock.releaseHandoff()

        // Start sound if ANY active ringing alarm has sound enabled
        val soundAlarm = alarms.firstOrNull { it.soundEnabled }
        if (soundAlarm != null) {
            audioPlayer.start(soundAlarm.ringtoneUri)
        } else {
            audioPlayer.stop()
        }

        // Start vibration if ANY active ringing alarm has vibration enabled
        if (alarms.any { it.vibrate }) {
            alarmVibrator.start()
        } else {
            alarmVibrator.stop()
        }

        // When screen is off or locked, ensure AlarmRingActivity is shown promptly
        // (fullScreenIntent in the notification also handles this on Android 10+;
        // when screen is unlocked and active, we intentionally rely on heads-up notification.)
        if (isScreenOffOrLocked()) {
            tryLaunchFullScreenActivityIfAllowed()
        }

        if (resetTimeout) {
            scheduleAutoSilenceTimeout(timeoutMs)
        }
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        val app = application as PlanTimeApp
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (app.container.alarmScheduler.canScheduleExactAlarms()) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(
                this,
                AlarmNotificationHelper.NOTIFICATION_ID_RINGING,
                notification,
                fgsType
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Primary FGS start failed for type=$fgsType, trying mediaPlayback fallback", t)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    AlarmNotificationHelper.NOTIFICATION_ID_RINGING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(AlarmNotificationHelper.NOTIFICATION_ID_RINGING, notification)
            }
        }
    }

    private fun isScreenOffOrLocked(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return !pm.isInteractive || km.isKeyguardLocked
    }

    private fun tryLaunchFullScreenActivityIfAllowed() {
        // On Android 10+, Notification.setFullScreenIntent handles launching AlarmRingActivity
        // when locked/screen-off. On API 26..28, explicitly starting activity ensures immediate wake.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val intent = Intent(this, AlarmRingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            runCatching { startActivity(intent) }
        }
    }

    private fun scheduleAutoSilenceTimeout(timeoutMs: Long) {
        timeoutJob?.cancel()
        timeoutJob = serviceScope.launch {
            delay(timeoutMs)
            Log.i(TAG, "Auto-silence timeout reached after ${timeoutMs}ms")
            val active = AlarmRingingStateHolder.ringingAlarms.value
            val realIds = active.map { it.id }.filter { it != AlarmRingingStateHolder.TEST_ALARM_ID }
            AlarmRingingStateHolder.clear()
            if (realIds.isNotEmpty()) {
                val app = application as PlanTimeApp
                app.container.alarmController.onAutoTimeout(realIds)
            }
            stopRingingAndSelf()
        }
    }

    private fun stopRingingAndSelf() {
        timeoutJob?.cancel()
        timeoutJob = null
        audioPlayer.stop()
        alarmVibrator.stop()
        releaseServiceWakeLock()
        AlarmWakeLock.releaseHandoff()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationHelper.cancelRingingNotification()
        stopSelf()
    }

    private fun acquireServiceWakeLock(durationMs: Long) {
        if (serviceWakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        serviceWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(durationMs)
        }
    }

    private fun releaseServiceWakeLock() {
        serviceWakeLock?.let {
            if (it.isHeld) {
                runCatching { it.release() }
            }
        }
        serviceWakeLock = null
    }

    override fun onDestroy() {
        timeoutJob?.cancel()
        audioPlayer.stop()
        alarmVibrator.stop()
        notificationHelper.cancelRingingNotification()
        releaseServiceWakeLock()
        AlarmWakeLock.releaseHandoff()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmRingingService"
        private const val WAKE_LOCK_TAG = "PlanTimeManager:AlarmRingingWakeLock"

        const val ACTION_START_OR_UPDATE = "com.plantimemanager.alarm.action.START_OR_UPDATE"
        const val ACTION_START_TEST_ALARM = "com.plantimemanager.alarm.action.START_TEST_ALARM"
        const val ACTION_REMOVE_ALARMS = "com.plantimemanager.alarm.action.REMOVE_ALARMS"
        const val ACTION_STOP_ALL = "com.plantimemanager.alarm.action.STOP_ALL"
        const val EXTRA_ALARM_IDS = "extra_alarm_ids"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START_OR_UPDATE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startTestAlarm(context: Context) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START_TEST_ALARM
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun removeAlarms(context: Context, alarmIds: List<Long>) {
            val remaining = AlarmRingingStateHolder.removeByIds(alarmIds)
            if (remaining.isEmpty()) {
                val intent = Intent(context, AlarmRingingService::class.java).apply {
                    action = ACTION_STOP_ALL
                }
                // Use startService (or stopService) when stopping so we never trigger FGS start limit
                context.stopService(intent)
            } else {
                val intent = Intent(context, AlarmRingingService::class.java).apply {
                    action = ACTION_REMOVE_ALARMS
                    putExtra(EXTRA_ALARM_IDS, alarmIds.toLongArray())
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
