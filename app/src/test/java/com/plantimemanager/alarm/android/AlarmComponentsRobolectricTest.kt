package com.plantimemanager.alarm.android

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.diagnostics.PermissionDiagnostics
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.domain.model.PermissionKind
import com.plantimemanager.alarm.scheduler.SystemAlarmScheduler
import com.plantimemanager.alarm.service.AlarmAudioPlayer
import com.plantimemanager.alarm.service.AlarmNotificationHelper
import com.plantimemanager.alarm.service.AlarmRingingStateHolder
import com.plantimemanager.alarm.ui.ring.AlarmRingActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmComponentsRobolectricTest {

    @After
    fun tearDown() {
        AlarmRingingStateHolder.clear()
    }

    @Test
    fun `audio player strictly uses AudioAttributes USAGE_ALARM`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val player = AlarmAudioPlayer(context)
        val attrs = player.getAudioAttributes()

        assertEquals(AudioAttributes.USAGE_ALARM, attrs.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, attrs.contentType)
    }

    @Test
    fun `system alarm scheduler uses AlarmManager setAlarmClock`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val scheduler = SystemAlarmScheduler(context)
        val triggerAt = System.currentTimeMillis() + 3_600_000L
        scheduler.scheduleNextAlarm(triggerAt)

        val scheduledClock = alarmManager.nextAlarmClock
        assertNotNull(scheduledClock)
        assertEquals(triggerAt, scheduledClock!!.triggerTime)

        scheduler.cancelNextAlarm()
        assertNull(alarmManager.nextAlarmClock)
    }

    @Test
    fun `ringing notification uses fullScreenIntent, CATEGORY_ALARM, silent channel, and multi-alarm header`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = AlarmNotificationHelper(context)

        val alarms = listOf(
            CyclicAlarm(id = 1, title = "Вода", intervalMinutes = 60, snoozeMinutes = 5, isRinging = true),
            CyclicAlarm(id = 2, title = "Разминка", intervalMinutes = 120, snoozeMinutes = 10, isRinging = true)
        )
        val notification = helper.buildRingingNotification(alarms)

        assertEquals(Notification.CATEGORY_ALARM, notification.category)
        assertNotNull(notification.fullScreenIntent)
        assertEquals(2, notification.actions.size)

        val title = notification.extras.getString(Notification.EXTRA_TITLE)
        assertEquals(context.getString(R.string.ring_multi_header, 2), title)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = nm.getNotificationChannel(AlarmNotificationHelper.CHANNEL_ALARM_RINGING)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNull(channel.sound)
    }

    @Test
    fun `AlarmRingActivity switches cleanly between single and multi-alarm UI and uses STREAM_ALARM`() {
        val single = CyclicAlarm(id = 1, title = "Вода", intervalMinutes = 60, snoozeMinutes = 5, isRinging = true)
        AlarmRingingStateHolder.setRinging(listOf(single))

        val controller = Robolectric.buildActivity(AlarmRingActivity::class.java).setup()
        val activity = controller.get()

        assertEquals(AudioManager.STREAM_ALARM, activity.volumeControlStream)

        val titleView = activity.findViewById<TextView>(R.id.tvRingTitle)
        val listView = activity.findViewById<RecyclerView>(R.id.rvRingingAlarms)
        assertEquals("Вода", titleView.text.toString())
        assertEquals(View.GONE, listView.visibility)

        // Second alarm triggers simultaneously
        val second = CyclicAlarm(id = 2, title = "Разминка", intervalMinutes = 120, snoozeMinutes = 10, isRinging = true)
        AlarmRingingStateHolder.mergeRinging(listOf(second))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(activity.getString(R.string.ring_multi_header, 2), titleView.text.toString())
        assertEquals(View.VISIBLE, listView.visibility)
        assertEquals(2, listView.adapter?.itemCount)

        controller.pause().stop().destroy()
    }

    @Test
    fun `permission diagnostics returns all 4 checks and non-null settings intents`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val diagnostics = PermissionDiagnostics(context)

        val summary = diagnostics.inspect()
        assertEquals(4, summary.items.size)
        assertEquals(
            setOf(
                PermissionKind.EXACT_ALARM,
                PermissionKind.FULL_SCREEN_INTENT,
                PermissionKind.NOTIFICATIONS,
                PermissionKind.BATTERY_OPTIMIZATION
            ),
            summary.items.map { it.id }.toSet()
        )
        for (kind in PermissionKind.entries) {
            assertNotNull(diagnostics.buildSettingsIntent(kind))
            assertTrue(diagnostics.buildSettingsIntent(kind).action != null)
        }
    }
}
