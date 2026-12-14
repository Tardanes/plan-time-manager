package com.plantimemanager.alarm.domain.engine

import com.plantimemanager.alarm.domain.model.CyclicAlarm

/**
 * Pure, deterministic state-transition engine for cyclic interval alarms.
 *
 * Core invariant:
 * - Pressing Snooze schedules a repeat trigger at `now + snoozeMinutes` without resetting the main cycle.
 * - Pressing Dismiss stops ringing and schedules the next cyclic interval strictly at `now + intervalMinutes`
 *   (counted from the moment Dismiss was pressed, not from alarm start or Snooze).
 * - Disabling an alarm clears its trigger and stops ringing if active.
 */
object CyclicAlarmEngine {

    /**
     * Alarms whose trigger time falls within this lookahead window of `nowMillis`
     * are coalesced and fired simultaneously on a single unified ring screen.
     */
    const val COALESCING_WINDOW_MS = 1_500L

    /**
     * After a device reboot, if an alarm's scheduled trigger was missed by at most this window,
     * we still fire it immediately; older missed triggers roll forward to a fresh cycle and emit a missed notice.
     */
    const val BOOT_GRACE_OVERDUE_MS = 5 * 60_000L

    fun enable(alarm: CyclicAlarm, nowMillis: Long): CyclicAlarm {
        val safeInterval = alarm.intervalMinutes.coerceIn(
            CyclicAlarm.MIN_INTERVAL_MINUTES,
            CyclicAlarm.MAX_INTERVAL_MINUTES
        )
        return alarm.copy(
            intervalMinutes = safeInterval,
            isEnabled = true,
            isRinging = false,
            isSnoozed = false,
            snoozeCount = 0,
            nextTriggerAtMillis = nowMillis + safeInterval.toLong() * CyclicAlarm.MILLIS_PER_MINUTE
        )
    }

    fun disable(alarm: CyclicAlarm): CyclicAlarm = alarm.copy(
        isEnabled = false,
        isRinging = false,
        isSnoozed = false,
        snoozeCount = 0,
        nextTriggerAtMillis = null
    )

    /**
     * Updates an existing alarm's settings.
     * If the alarm is currently enabled and its interval changed (and it is not currently snoozed/ringing),
     * restarts the countdown using the new interval from `nowMillis`.
     */
    fun applyEdits(existing: CyclicAlarm, updated: CyclicAlarm, nowMillis: Long): CyclicAlarm {
        val normalized = updated.copy(
            id = existing.id,
            intervalMinutes = updated.intervalMinutes.coerceIn(
                CyclicAlarm.MIN_INTERVAL_MINUTES,
                CyclicAlarm.MAX_INTERVAL_MINUTES
            ),
            snoozeMinutes = updated.snoozeMinutes.coerceIn(
                CyclicAlarm.MIN_SNOOZE_MINUTES,
                CyclicAlarm.MAX_SNOOZE_MINUTES
            )
        )
        return when {
            !normalized.isEnabled -> disable(normalized)
            existing.isRinging -> normalized.copy(
                isRinging = true,
                nextTriggerAtMillis = null
            )
            !existing.isEnabled -> enable(normalized, nowMillis)
            existing.intervalMinutes != normalized.intervalMinutes && !existing.isSnoozed -> {
                normalized.copy(
                    isSnoozed = false,
                    snoozeCount = 0,
                    nextTriggerAtMillis = nowMillis + normalized.intervalMillis
                )
            }
            else -> normalized.copy(
                nextTriggerAtMillis = existing.nextTriggerAtMillis ?: (nowMillis + normalized.intervalMillis),
                isSnoozed = existing.isSnoozed,
                snoozeCount = existing.snoozeCount
            )
        }
    }

    /**
     * Marks an alarm as actively ringing when its trigger time arrives.
     * Its `nextTriggerAtMillis` is cleared until the user taps Dismiss or Snooze (or auto-timeout).
     */
    fun startRinging(alarm: CyclicAlarm): CyclicAlarm = alarm.copy(
        isRinging = true,
        nextTriggerAtMillis = null
    )

    /**
     * Snooze rule: schedule repeat trigger in `snoozeMinutes` from `nowMillis`.
     * Does NOT start/reset the main cyclic interval.
     */
    fun snooze(alarm: CyclicAlarm, nowMillis: Long): CyclicAlarm {
        if (!alarm.isEnabled) return disable(alarm)
        return alarm.copy(
            isRinging = false,
            isSnoozed = true,
            snoozeCount = alarm.snoozeCount + 1,
            nextTriggerAtMillis = nowMillis + alarm.snoozeMillis
        )
    }

    /**
     * Dismiss rule: stop ringing and count the next cyclic interval STRICTLY from `nowMillis`.
     */
    fun dismiss(alarm: CyclicAlarm, nowMillis: Long): CyclicAlarm {
        if (!alarm.isEnabled) {
            return alarm.copy(
                isRinging = false,
                isSnoozed = false,
                snoozeCount = 0,
                nextTriggerAtMillis = null,
                lastDismissedAtMillis = nowMillis
            )
        }
        return alarm.copy(
            isRinging = false,
            isSnoozed = false,
            snoozeCount = 0,
            lastDismissedAtMillis = nowMillis,
            nextTriggerAtMillis = nowMillis + alarm.intervalMillis
        )
    }

    /**
     * Auto-timeout rule: silence ringing after unattended timeout and schedule the next cycle
     * from `nowMillis` so the user's habit loop stays alive while enabled.
     */
    fun autoTimeout(alarm: CyclicAlarm, nowMillis: Long): CyclicAlarm {
        if (!alarm.isEnabled) return disable(alarm)
        return alarm.copy(
            isRinging = false,
            isSnoozed = false,
            snoozeCount = 0,
            nextTriggerAtMillis = nowMillis + alarm.intervalMillis
        )
    }

    /**
     * Selects all enabled, non-ringing alarms due at or within [COALESCING_WINDOW_MS] of `nowMillis`.
     */
    fun findDueAlarms(alarms: List<CyclicAlarm>, nowMillis: Long): List<CyclicAlarm> {
        val cutoff = nowMillis + COALESCING_WINDOW_MS
        return alarms
            .filter { it.isEnabled && !it.isRinging && it.nextTriggerAtMillis != null && it.nextTriggerAtMillis <= cutoff }
            .sortedBy { it.nextTriggerAtMillis }
    }

    /**
     * Finds the single earliest upcoming trigger among all enabled, non-ringing alarms.
     */
    fun findEarliestNextTrigger(alarms: List<CyclicAlarm>): Long? {
        return alarms
            .asSequence()
            .filter { it.isEnabled && !it.isRinging }
            .mapNotNull { it.nextTriggerAtMillis }
            .minOrNull()
    }

    /**
     * "День" bulk action: enables all alarms with `includeInDay == true` that are currently disabled.
     * Already-enabled alarms keep their running countdown untouched.
     */
    fun applyDayMode(alarms: List<CyclicAlarm>, nowMillis: Long): Pair<List<CyclicAlarm>, Int> {
        var enabledCount = 0
        val updated = alarms.mapNotNull { alarm ->
            if (alarm.includeInDay && !alarm.isEnabled) {
                enabledCount++
                enable(alarm, nowMillis)
            } else {
                null
            }
        }
        return updated to enabledCount
    }

    /**
     * "Сон" bulk action: disables all enabled alarms with `includeInSleep == true`.
     * Also returns IDs of any ringing alarms that were disabled so the ringing service can stop them.
     */
    fun applySleepMode(alarms: List<CyclicAlarm>): Triple<List<CyclicAlarm>, Int, List<Long>> {
        val stoppedRingingIds = mutableListOf<Long>()
        val updated = alarms.mapNotNull { alarm ->
            if (alarm.includeInSleep && (alarm.isEnabled || alarm.isRinging)) {
                if (alarm.isRinging) stoppedRingingIds.add(alarm.id)
                disable(alarm)
            } else {
                null
            }
        }
        return Triple(updated, updated.size, stoppedRingingIds)
    }

    data class BootRecoveryResult(
        val updatedAlarms: List<CyclicAlarm>,
        val alarmsToFireNow: List<CyclicAlarm>,
        val missedAlarms: List<CyclicAlarm>
    )

    /**
     * Reconciles alarm states after device reboot, package update, or system clock change.
     */
    fun recoverAfterSystemEvent(alarms: List<CyclicAlarm>, nowMillis: Long): BootRecoveryResult {
        val updated = mutableListOf<CyclicAlarm>()
        val toFireNow = mutableListOf<CyclicAlarm>()
        val missed = mutableListOf<CyclicAlarm>()

        for (alarm in alarms) {
            if (!alarm.isEnabled) {
                if (alarm.isRinging || alarm.nextTriggerAtMillis != null) {
                    updated.add(disable(alarm))
                }
                continue
            }

            if (alarm.isRinging) {
                // Process died / phone rebooted while ringing: roll forward cleanly and mark missed
                val rolled = autoTimeout(alarm, nowMillis)
                updated.add(rolled)
                missed.add(alarm)
                continue
            }

            val trigger = alarm.nextTriggerAtMillis
            if (trigger == null) {
                updated.add(enable(alarm, nowMillis))
            } else if (trigger <= nowMillis + COALESCING_WINDOW_MS) {
                val overdueMs = nowMillis - trigger
                if (overdueMs <= BOOT_GRACE_OVERDUE_MS) {
                    toFireNow.add(alarm)
                } else {
                    val rolled = autoTimeout(alarm, nowMillis)
                    updated.add(rolled)
                    missed.add(alarm)
                }
            }
        }

        return BootRecoveryResult(
            updatedAlarms = updated,
            alarmsToFireNow = toFireNow,
            missedAlarms = missed
        )
    }
}
