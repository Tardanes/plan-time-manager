package com.plantimemanager.alarm.domain

import com.plantimemanager.alarm.domain.engine.CyclicAlarmEngine
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CyclicAlarmEngineTest {

    private val min = 60_000L

    @Test
    fun `dismiss schedules next cycle strictly from dismiss time, not ring start or snooze`() {
        val t0 = 1_000_000_000L
        val alarm = CyclicAlarmEngine.enable(
            CyclicAlarm(id = 1L, title = "Вода", intervalMinutes = 60, snoozeMinutes = 5),
            nowMillis = t0
        )
        assertEquals(t0 + 60 * min, alarm.nextTriggerAtMillis)

        // Fires at T + 60m
        val ringing1 = CyclicAlarmEngine.startRinging(alarm)
        assertTrue(ringing1.isRinging)
        assertNull(ringing1.nextTriggerAtMillis)

        // Snoozed at T + 61m -> repeats in 5m (T + 66m), main cycle NOT started
        val snoozed1 = CyclicAlarmEngine.snooze(ringing1, nowMillis = t0 + 61 * min)
        assertFalse(snoozed1.isRinging)
        assertTrue(snoozed1.isSnoozed)
        assertEquals(1, snoozed1.snoozeCount)
        assertEquals(t0 + 66 * min, snoozed1.nextTriggerAtMillis)

        // Fires again at T + 66m, snoozed a second time at T + 67m -> repeats at T + 72m
        val ringing2 = CyclicAlarmEngine.startRinging(snoozed1)
        val snoozed2 = CyclicAlarmEngine.snooze(ringing2, nowMillis = t0 + 67 * min)
        assertEquals(2, snoozed2.snoozeCount)
        assertEquals(t0 + 72 * min, snoozed2.nextTriggerAtMillis)

        // Fires at T + 72m, user presses Dismiss at T + 74m -> next cycle MUST be T + 74m + 60m = T + 134m
        val ringing3 = CyclicAlarmEngine.startRinging(snoozed2)
        val dismissed = CyclicAlarmEngine.dismiss(ringing3, nowMillis = t0 + 74 * min)
        assertFalse(dismissed.isRinging)
        assertFalse(dismissed.isSnoozed)
        assertEquals(0, dismissed.snoozeCount)
        assertEquals(t0 + 74 * min, dismissed.lastDismissedAtMillis)
        assertEquals(t0 + 134 * min, dismissed.nextTriggerAtMillis)
    }

    @Test
    fun `simultaneous alarms within coalescing window are returned together`() {
        val now = 2_000_000L
        val a1 = CyclicAlarm(id = 1, title = "A", intervalMinutes = 60, isEnabled = true, nextTriggerAtMillis = now - 200)
        val a2 = CyclicAlarm(id = 2, title = "B", intervalMinutes = 120, isEnabled = true, nextTriggerAtMillis = now + 800)
        val a3 = CyclicAlarm(id = 3, title = "C", intervalMinutes = 30, isEnabled = true, nextTriggerAtMillis = now + 10_000)
        val a4 = CyclicAlarm(id = 4, title = "Disabled", intervalMinutes = 30, isEnabled = false, nextTriggerAtMillis = now - 500)

        val due = CyclicAlarmEngine.findDueAlarms(listOf(a1, a2, a3, a4), now)
        assertEquals(listOf(1L, 2L), due.map { it.id })
    }

    @Test
    fun `day mode enables only disabled alarms with includeInDay true and keeps running countdowns intact`() {
        val now = 5_000_000L
        val alreadyRunning = CyclicAlarm(
            id = 1, title = "Running", intervalMinutes = 60,
            isEnabled = true, includeInDay = true, nextTriggerAtMillis = now + 15 * min
        )
        val disabledDay = CyclicAlarm(
            id = 2, title = "DayHabit", intervalMinutes = 120,
            isEnabled = false, includeInDay = true, nextTriggerAtMillis = null
        )
        val excludedFromDay = CyclicAlarm(
            id = 3, title = "ManualOnly", intervalMinutes = 60,
            isEnabled = false, includeInDay = false, nextTriggerAtMillis = null
        )

        val (updated, changedCount) = CyclicAlarmEngine.applyDayMode(
            listOf(alreadyRunning, disabledDay, excludedFromDay),
            now
        )

        assertEquals(1, changedCount)
        assertEquals(1, updated.size)
        assertEquals(2L, updated.first().id)
        assertTrue(updated.first().isEnabled)
        assertEquals(now + 120 * min, updated.first().nextTriggerAtMillis)
    }

    @Test
    fun `sleep mode disables includeInSleep alarms including ringing ones and spares exceptions`() {
        val now = 5_000_000L
        val regularSleep = CyclicAlarm(
            id = 1, title = "Water", intervalMinutes = 60,
            isEnabled = true, includeInSleep = true, nextTriggerAtMillis = now + 20 * min
        )
        val ringingSleep = CyclicAlarm(
            id = 2, title = "Posture", intervalMinutes = 30,
            isEnabled = true, includeInSleep = true, isRinging = true, nextTriggerAtMillis = null
        )
        val nightException = CyclicAlarm(
            id = 3, title = "Medication", intervalMinutes = 240,
            isEnabled = true, includeInSleep = false, nextTriggerAtMillis = now + 90 * min
        )

        val (updated, changedCount, stoppedRingingIds) = CyclicAlarmEngine.applySleepMode(
            listOf(regularSleep, ringingSleep, nightException)
        )

        assertEquals(2, changedCount)
        assertEquals(listOf(1L, 2L), updated.map { it.id })
        assertTrue(updated.all { !it.isEnabled && !it.isRinging && it.nextTriggerAtMillis == null })
        assertEquals(listOf(2L), stoppedRingingIds)
    }

    @Test
    fun `autoTimeout silences ringing and schedules next interval from timeout moment`() {
        val now = 9_000_000L
        val ringing = CyclicAlarm(
            id = 1, title = "Break", intervalMinutes = 45,
            isEnabled = true, isRinging = true, isSnoozed = true, snoozeCount = 1
        )
        val timedOut = CyclicAlarmEngine.autoTimeout(ringing, now)
        assertFalse(timedOut.isRinging)
        assertFalse(timedOut.isSnoozed)
        assertEquals(0, timedOut.snoozeCount)
        assertEquals(now + 45 * min, timedOut.nextTriggerAtMillis)
    }

    @Test
    fun `boot recovery fires recently overdue alarms and rolls forward stale overdue alarms`() {
        val now = 100_000_000L
        val recentlyOverdue = CyclicAlarm(
            id = 1, title = "Recent", intervalMinutes = 60,
            isEnabled = true, nextTriggerAtMillis = now - 2 * min
        )
        val staleOverdue = CyclicAlarm(
            id = 2, title = "Overnight", intervalMinutes = 60,
            isEnabled = true, nextTriggerAtMillis = now - 30 * min
        )
        val futureAlarm = CyclicAlarm(
            id = 3, title = "Future", intervalMinutes = 60,
            isEnabled = true, nextTriggerAtMillis = now + 10 * min
        )

        val result = CyclicAlarmEngine.recoverAfterSystemEvent(
            listOf(recentlyOverdue, staleOverdue, futureAlarm),
            now
        )

        assertEquals(listOf(1L), result.alarmsToFireNow.map { it.id })
        assertEquals(listOf(2L), result.missedAlarms.map { it.id })
        assertEquals(listOf(2L), result.updatedAlarms.map { it.id })
        assertEquals(now + 60 * min, result.updatedAlarms.first().nextTriggerAtMillis)
    }
}
