package com.plantimemanager.alarm.domain.controller

import com.plantimemanager.alarm.data.repository.AlarmRepository
import com.plantimemanager.alarm.domain.engine.Clock
import com.plantimemanager.alarm.domain.engine.CyclicAlarmEngine
import com.plantimemanager.alarm.domain.model.BulkActionResult
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.scheduler.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface RingingBridge {
    fun startOrUpdateRinging(alarms: List<CyclicAlarm>)
    fun removeFromRinging(alarmIds: List<Long>)
    fun showMissedAlarms(alarms: List<CyclicAlarm>)
    fun syncRingingSnapshot(activeRingingAlarms: List<CyclicAlarm>)
}

fun interface ExternalSurfaceRefresher {
    fun refreshWidgetsAndTiles()
}

/**
 * Serialized coordinator for every alarm mutation, trigger, snooze, dismiss,
 * auto-timeout, bulk Day/Sleep toggle, and boot recovery.
 */
class AlarmController(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val ringingBridge: RingingBridge,
    private val surfaceRefresher: ExternalSurfaceRefresher,
    private val clock: Clock = Clock.SYSTEM
) {
    private val mutex = Mutex()

    fun observeAlarms(): Flow<List<CyclicAlarm>> = repository.observeAll()

    suspend fun getAllAlarms(): List<CyclicAlarm> = repository.getAll()

    suspend fun getAlarmById(id: Long): CyclicAlarm? = repository.getById(id)

    suspend fun createAlarm(
        title: String,
        intervalMinutes: Int,
        snoozeMinutes: Int = CyclicAlarm.DEFAULT_SNOOZE_MINUTES,
        isEnabled: Boolean = true,
        includeInDay: Boolean = true,
        includeInSleep: Boolean = true,
        vibrate: Boolean = true,
        soundEnabled: Boolean = true,
        ringtoneUri: String? = null
    ): CyclicAlarm = mutex.withLock {
        val now = clock.nowMillis()
        val base = CyclicAlarm(
            title = title.trim(),
            intervalMinutes = intervalMinutes.coerceIn(
                CyclicAlarm.MIN_INTERVAL_MINUTES,
                CyclicAlarm.MAX_INTERVAL_MINUTES
            ),
            snoozeMinutes = snoozeMinutes.coerceIn(
                CyclicAlarm.MIN_SNOOZE_MINUTES,
                CyclicAlarm.MAX_SNOOZE_MINUTES
            ),
            isEnabled = isEnabled,
            includeInDay = includeInDay,
            includeInSleep = includeInSleep,
            vibrate = vibrate,
            soundEnabled = soundEnabled,
            ringtoneUri = ringtoneUri,
            createdAtMillis = now
        )
        val ready = if (isEnabled) CyclicAlarmEngine.enable(base, now) else CyclicAlarmEngine.disable(base)
        val id = repository.insert(ready)
        val saved = ready.copy(id = id)
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        saved
    }

    suspend fun updateAlarm(updated: CyclicAlarm): CyclicAlarm? = mutex.withLock {
        val existing = repository.getById(updated.id) ?: return@withLock null
        val now = clock.nowMillis()
        val resolved = CyclicAlarmEngine.applyEdits(existing, updated.copy(title = updated.title.trim()), now)
        repository.update(resolved)
        if (existing.isRinging && !resolved.isRinging) {
            ringingBridge.removeFromRinging(listOf(existing.id))
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        resolved
    }

    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean): CyclicAlarm? = mutex.withLock {
        val existing = repository.getById(alarmId) ?: return@withLock null
        val now = clock.nowMillis()
        val updated = if (enabled) {
            if (existing.isEnabled && (existing.nextTriggerAtMillis != null || existing.isRinging)) {
                existing
            } else {
                CyclicAlarmEngine.enable(existing, now)
            }
        } else {
            CyclicAlarmEngine.disable(existing)
        }
        repository.update(updated)
        if (!enabled && existing.isRinging) {
            ringingBridge.removeFromRinging(listOf(existing.id))
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        updated
    }

    suspend fun toggleIncludeInDay(alarmId: Long): CyclicAlarm? = mutex.withLock {
        val existing = repository.getById(alarmId) ?: return@withLock null
        val updated = existing.copy(includeInDay = !existing.includeInDay)
        repository.update(updated)
        surfaceRefresher.refreshWidgetsAndTiles()
        updated
    }

    suspend fun toggleIncludeInSleep(alarmId: Long): CyclicAlarm? = mutex.withLock {
        val existing = repository.getById(alarmId) ?: return@withLock null
        val updated = existing.copy(includeInSleep = !existing.includeInSleep)
        repository.update(updated)
        surfaceRefresher.refreshWidgetsAndTiles()
        updated
    }

    suspend fun deleteAlarm(alarmId: Long) = mutex.withLock {
        val existing = repository.getById(alarmId)
        repository.deleteById(alarmId)
        if (existing?.isRinging == true) {
            ringingBridge.removeFromRinging(listOf(alarmId))
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
    }

    /**
     * Triggered by AlarmManager when the next alarm fires.
     * Coalesces all simultaneously due alarms and starts/updates the single ringing session.
     */
    suspend fun onAlarmTriggerFired(): List<CyclicAlarm> = mutex.withLock {
        val now = clock.nowMillis()
        val allAlarms = repository.getAll()
        val due = CyclicAlarmEngine.findDueAlarms(allAlarms, now)
        if (due.isNotEmpty()) {
            val ringingNow = due.map { CyclicAlarmEngine.startRinging(it) }
            repository.updateAll(ringingNow)
            val allCurrentlyRinging = repository.getRinging()
            ringingBridge.syncRingingSnapshot(allCurrentlyRinging)
            ringingBridge.startOrUpdateRinging(allCurrentlyRinging)
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        due
    }

    /**
     * Dismisses the specified ringing alarm IDs (or all currently ringing if [alarmIds] is empty).
     * Counts the next cyclic interval strictly from NOW.
     */
    suspend fun dismissRingingAlarms(alarmIds: List<Long> = emptyList()): List<CyclicAlarm> = mutex.withLock {
        val now = clock.nowMillis()
        val targets = if (alarmIds.isEmpty()) {
            repository.getRinging()
        } else {
            repository.getByIds(alarmIds).filter { it.isRinging || it.id in alarmIds }
        }
        if (targets.isEmpty()) {
            ringingBridge.removeFromRinging(alarmIds)
            return@withLock emptyList()
        }
        val dismissed = targets.map { CyclicAlarmEngine.dismiss(it, now) }
        repository.updateAll(dismissed)
        ringingBridge.removeFromRinging(dismissed.map { it.id })
        val remainingRinging = repository.getRinging()
        ringingBridge.syncRingingSnapshot(remainingRinging)
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        dismissed
    }

    /**
     * Snoozes the specified ringing alarm IDs (or all currently ringing if [alarmIds] is empty).
     * Reschedules each alarm in its own `snoozeMinutes` without resetting the main cycle interval.
     */
    suspend fun snoozeRingingAlarms(alarmIds: List<Long> = emptyList()): List<CyclicAlarm> = mutex.withLock {
        val now = clock.nowMillis()
        val targets = if (alarmIds.isEmpty()) {
            repository.getRinging()
        } else {
            repository.getByIds(alarmIds)
        }
        if (targets.isEmpty()) {
            ringingBridge.removeFromRinging(alarmIds)
            return@withLock emptyList()
        }
        val snoozed = targets.map { CyclicAlarmEngine.snooze(it, now) }
        repository.updateAll(snoozed)
        ringingBridge.removeFromRinging(snoozed.map { it.id })
        val remainingRinging = repository.getRinging()
        ringingBridge.syncRingingSnapshot(remainingRinging)
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        snoozed
    }

    /**
     * Called when an unattended ringing session reaches auto-silence timeout.
     */
    suspend fun onAutoTimeout(alarmIds: List<Long>): List<CyclicAlarm> = mutex.withLock {
        val now = clock.nowMillis()
        val targets = if (alarmIds.isEmpty()) {
            repository.getRinging()
        } else {
            repository.getByIds(alarmIds).filter { it.isRinging }
        }
        if (targets.isEmpty()) return@withLock emptyList()
        val timedOut = targets.map { CyclicAlarmEngine.autoTimeout(it, now) }
        repository.updateAll(timedOut)
        ringingBridge.syncRingingSnapshot(repository.getRinging())
        ringingBridge.showMissedAlarms(timedOut)
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        timedOut
    }

    /**
     * Bulk action «День»: enables all alarms with `includeInDay == true`.
     */
    suspend fun activateDayMode(): BulkActionResult = mutex.withLock {
        val now = clock.nowMillis()
        val all = repository.getAll()
        val eligibleCount = all.count { it.includeInDay }
        val (toUpdate, changedCount) = CyclicAlarmEngine.applyDayMode(all, now)
        if (toUpdate.isNotEmpty()) {
            repository.updateAll(toUpdate)
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        BulkActionResult(changedCount = changedCount, totalEligibleCount = eligibleCount)
    }

    /**
     * Bulk action «Сон»: disables all active alarms with `includeInSleep == true`.
     */
    suspend fun activateSleepMode(): BulkActionResult = mutex.withLock {
        val all = repository.getAll()
        val eligibleCount = all.count { it.includeInSleep }
        val (toUpdate, changedCount, stoppedRingingIds) = CyclicAlarmEngine.applySleepMode(all)
        if (toUpdate.isNotEmpty()) {
            repository.updateAll(toUpdate)
        }
        if (stoppedRingingIds.isNotEmpty()) {
            ringingBridge.removeFromRinging(stoppedRingingIds)
            ringingBridge.syncRingingSnapshot(repository.getRinging())
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
        BulkActionResult(
            changedCount = changedCount,
            totalEligibleCount = eligibleCount,
            stoppedRingingIds = stoppedRingingIds
        )
    }

    /**
     * Recovers schedule after device reboot, package update, clock change, or exact-alarm permission grant.
     */
    suspend fun recoverScheduleAfterSystemEvent() = mutex.withLock {
        val now = clock.nowMillis()
        val all = repository.getAll()
        val recovery = CyclicAlarmEngine.recoverAfterSystemEvent(all, now)
        if (recovery.updatedAlarms.isNotEmpty()) {
            repository.updateAll(recovery.updatedAlarms)
        }
        if (recovery.missedAlarms.isNotEmpty()) {
            ringingBridge.showMissedAlarms(recovery.missedAlarms)
        }
        if (recovery.alarmsToFireNow.isNotEmpty()) {
            val ringingNow = recovery.alarmsToFireNow.map { CyclicAlarmEngine.startRinging(it) }
            repository.updateAll(ringingNow)
            val active = repository.getRinging()
            ringingBridge.syncRingingSnapshot(active)
            ringingBridge.startOrUpdateRinging(active)
        }
        rescheduleNextLocked()
        surfaceRefresher.refreshWidgetsAndTiles()
    }

    suspend fun rescheduleNext() = mutex.withLock {
        rescheduleNextLocked()
    }

    fun scheduleTestAlarmInSeconds(seconds: Int = 5) {
        val triggerAt = clock.nowMillis() + seconds.toLong() * 1_000L
        scheduler.scheduleTestAlarm(triggerAt)
    }

    private suspend fun rescheduleNextLocked() {
        val all = repository.getAll()
        val earliest = CyclicAlarmEngine.findEarliestNextTrigger(all)
        if (earliest != null) {
            scheduler.scheduleNextAlarm(earliest)
        } else {
            scheduler.cancelNextAlarm()
        }
    }
}
