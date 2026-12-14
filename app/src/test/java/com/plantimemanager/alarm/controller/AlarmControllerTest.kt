package com.plantimemanager.alarm.controller

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.plantimemanager.alarm.data.local.AlarmDatabase
import com.plantimemanager.alarm.data.repository.AlarmRepository
import com.plantimemanager.alarm.domain.controller.AlarmController
import com.plantimemanager.alarm.domain.controller.ExternalSurfaceRefresher
import com.plantimemanager.alarm.domain.controller.RingingBridge
import com.plantimemanager.alarm.domain.engine.Clock
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.scheduler.AlarmScheduler
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmControllerTest {

    private lateinit var db: AlarmDatabase
    private lateinit var repository: AlarmRepository
    private lateinit var fakeScheduler: FakeAlarmScheduler
    private lateinit var fakeRinging: FakeRingingBridge
    private lateinit var controller: AlarmController

    private var currentTimeMs = 1_700_000_000_000L
    private var refreshCount = 0
    private val min = 60_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AlarmRepository(db.alarmDao())
        fakeScheduler = FakeAlarmScheduler()
        fakeRinging = FakeRingingBridge()
        refreshCount = 0

        controller = AlarmController(
            repository = repository,
            scheduler = fakeScheduler,
            ringingBridge = fakeRinging,
            surfaceRefresher = ExternalSurfaceRefresher { refreshCount++ },
            clock = Clock { currentTimeMs }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `simultaneous alarms ring together, snooze and dismiss update schedules independently`() = runTest {
        val a1 = controller.createAlarm(title = "Вода", intervalMinutes = 60, snoozeMinutes = 5)
        val a2 = controller.createAlarm(title = "Глаза", intervalMinutes = 60, snoozeMinutes = 10)

        assertEquals(currentTimeMs + 60 * min, fakeScheduler.scheduledTriggerAt)

        // Advance clock to trigger time
        currentTimeMs += 60 * min
        val fired = controller.onAlarmTriggerFired()
        assertEquals(2, fired.size)
        assertEquals(setOf(a1.id, a2.id), fakeRinging.activeSnapshot.map { it.id }.toSet())
        assertNull(fakeScheduler.scheduledTriggerAt) // both are ringing now

        // User snoozes a1 at +2 min -> a1 scheduled for +12 min from trigger (60+2+5 = 67m)
        currentTimeMs += 2 * min
        controller.snoozeRingingAlarms(listOf(a1.id))
        val a1AfterSnooze = controller.getAlarmById(a1.id)!!
        assertTrue(a1AfterSnooze.isSnoozed)
        assertFalse(a1AfterSnooze.isRinging)
        assertEquals(currentTimeMs + 5 * min, a1AfterSnooze.nextTriggerAtMillis)
        assertEquals(currentTimeMs + 5 * min, fakeScheduler.scheduledTriggerAt)

        // User dismisses a2 at +3 min -> a2 next cycle strictly from dismiss time (+60m)
        currentTimeMs += 1 * min
        controller.dismissRingingAlarms(listOf(a2.id))
        val a2AfterDismiss = controller.getAlarmById(a2.id)!!
        assertFalse(a2AfterDismiss.isRinging)
        assertFalse(a2AfterDismiss.isSnoozed)
        assertEquals(currentTimeMs + 60 * min, a2AfterDismiss.nextTriggerAtMillis)
        assertTrue(fakeRinging.activeSnapshot.isEmpty())

        // Earliest next scheduled alarm must remain a1's snooze
        assertEquals(a1AfterSnooze.nextTriggerAtMillis, fakeScheduler.scheduledTriggerAt)
    }

    @Test
    fun `day and sleep bulk modes respect per-alarm flags and reschedule accurately`() = runTest {
        val dayAndSleep = controller.createAlarm(
            title = "Разминка", intervalMinutes = 120,
            isEnabled = true, includeInDay = true, includeInSleep = true
        )
        val alwaysOnNightException = controller.createAlarm(
            title = "Важный", intervalMinutes = 180,
            isEnabled = true, includeInDay = true, includeInSleep = false
        )
        val manualOnly = controller.createAlarm(
            title = "Особый", intervalMinutes = 60,
            isEnabled = false, includeInDay = false, includeInSleep = true
        )

        // Activate Sleep -> disables dayAndSleep, leaves alwaysOnNightException active
        val sleepResult = controller.activateSleepMode()
        assertEquals(1, sleepResult.changedCount)
        assertFalse(controller.getAlarmById(dayAndSleep.id)!!.isEnabled)
        assertTrue(controller.getAlarmById(alwaysOnNightException.id)!!.isEnabled)
        assertEquals(
            controller.getAlarmById(alwaysOnNightException.id)!!.nextTriggerAtMillis,
            fakeScheduler.scheduledTriggerAt
        )

        // Advance 10 minutes and activate Day -> enables dayAndSleep, does NOT enable manualOnly,
        // and does NOT reset alwaysOnNightException's existing countdown
        val nightNextBeforeDay = controller.getAlarmById(alwaysOnNightException.id)!!.nextTriggerAtMillis
        currentTimeMs += 10 * min
        val dayResult = controller.activateDayMode()
        assertEquals(1, dayResult.changedCount)
        assertTrue(controller.getAlarmById(dayAndSleep.id)!!.isEnabled)
        assertEquals(currentTimeMs + 120 * min, controller.getAlarmById(dayAndSleep.id)!!.nextTriggerAtMillis)
        assertEquals(nightNextBeforeDay, controller.getAlarmById(alwaysOnNightException.id)!!.nextTriggerAtMillis)
        assertFalse(controller.getAlarmById(manualOnly.id)!!.isEnabled)
        assertTrue(refreshCount > 0)
    }

    private class FakeAlarmScheduler : AlarmScheduler {
        var scheduledTriggerAt: Long? = null
        var testTriggerAt: Long? = null

        override fun scheduleNextAlarm(triggerAtMillis: Long) {
            scheduledTriggerAt = triggerAtMillis
        }

        override fun cancelNextAlarm() {
            scheduledTriggerAt = null
        }

        override fun scheduleTestAlarm(triggerAtMillis: Long) {
            testTriggerAt = triggerAtMillis
        }

        override fun canScheduleExactAlarms(): Boolean = true
    }

    private class FakeRingingBridge : RingingBridge {
        var activeSnapshot: List<CyclicAlarm> = emptyList()
        val missedHistory = mutableListOf<List<CyclicAlarm>>()

        override fun startOrUpdateRinging(alarms: List<CyclicAlarm>) {
            activeSnapshot = alarms
        }

        override fun removeFromRinging(alarmIds: List<Long>) {
            activeSnapshot = activeSnapshot.filterNot { it.id in alarmIds }
        }

        override fun showMissedAlarms(alarms: List<CyclicAlarm>) {
            missedHistory.add(alarms)
        }

        override fun syncRingingSnapshot(activeRingingAlarms: List<CyclicAlarm>) {
            activeSnapshot = activeRingingAlarms
        }
    }
}
