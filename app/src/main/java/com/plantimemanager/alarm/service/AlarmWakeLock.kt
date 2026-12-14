package com.plantimemanager.alarm.service

import android.content.Context
import android.os.PowerManager

/**
 * Short-lived CPU wake lock bridge ensuring the device does not re-enter Doze
 * between [com.plantimemanager.alarm.receiver.AlarmTriggerReceiver] and
 * [AlarmRingingService.startForeground].
 */
object AlarmWakeLock {
    private const val TAG = "PlanTimeManager:AlarmTriggerWakeLock"
    private const val MAX_HANDOFF_TIMEOUT_MS = 30_000L

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquireHandoff(context: Context) {
        if (wakeLock?.isHeld == true) return
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).apply {
            setReferenceCounted(false)
            acquire(MAX_HANDOFF_TIMEOUT_MS)
        }
        wakeLock = lock
    }

    @Synchronized
    fun releaseHandoff() {
        wakeLock?.let {
            if (it.isHeld) {
                try {
                    it.release()
                } catch (_: Throwable) {
                }
            }
        }
        wakeLock = null
    }
}
