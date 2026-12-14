package com.plantimemanager.alarm.ui.ring

import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.ActivityAlarmRingBinding
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.service.AlarmRingingService
import com.plantimemanager.alarm.service.AlarmRingingStateHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen lock-screen alarm UI (Google Clock style).
 * - Appears over lock screen and turns screen on via `setShowWhenLocked(true)` + `setTurnScreenOn(true)`.
 * - Hardware volume keys control `STREAM_ALARM`.
 * - Dynamically adapts between single-alarm layout and unified multi-alarm layout
 *   when multiple alarms trigger simultaneously.
 */
class AlarmRingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmRingBinding
    private lateinit var multiAdapter: RingingAlarmAdapter

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, d MMMM", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        configureLockScreenWindow()
        super.onCreate(savedInstanceState)

        // Ensure hardware volume buttons control STREAM_ALARM
        volumeControlStream = AudioManager.STREAM_ALARM

        binding = ActivityAlarmRingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Prevent accidental back press from dismissing an active alarm
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Intentionally no-op: user must tap Dismiss or Snooze
            }
        })

        multiAdapter = RingingAlarmAdapter(
            onDismissSingle = { alarm -> dismissAlarms(listOf(alarm.id)) },
            onSnoozeSingle = { alarm -> snoozeAlarms(listOf(alarm.id)) }
        )

        binding.rvRingingAlarms.apply {
            layoutManager = LinearLayoutManager(this@AlarmRingActivity)
            adapter = multiAdapter
        }

        binding.btnDismiss.setOnClickListener {
            val ids = AlarmRingingStateHolder.ringingAlarms.value.map { it.id }
            dismissAlarms(ids)
        }

        binding.btnSnooze.setOnClickListener {
            val ids = AlarmRingingStateHolder.ringingAlarms.value.map { it.id }
            snoozeAlarms(ids)
        }

        observeRingingState()
        startClockTicker()
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun observeRingingState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AlarmRingingStateHolder.ringingAlarms.collect { alarms ->
                    if (alarms.isEmpty()) {
                        finishAndRemoveTask()
                    } else {
                        renderRingingAlarms(alarms)
                    }
                }
            }
        }
    }

    private fun renderRingingAlarms(alarms: List<CyclicAlarm>) {
        val isMulti = alarms.size > 1
        if (isMulti) {
            binding.tvRingBadge.text = getString(R.string.ring_badge_multi)
            binding.tvRingTitle.text = getString(R.string.ring_multi_header, alarms.size)
            binding.tvRingSubtitle.text = getString(R.string.ring_multi_hint)
            binding.rvRingingAlarms.visibility = View.VISIBLE
            multiAdapter.submitList(alarms)

            binding.btnDismiss.text = getString(R.string.action_dismiss_all)
            val distinctSnoozes = alarms.map { it.snoozeMinutes }.distinct()
            binding.btnSnooze.text = if (distinctSnoozes.size == 1) {
                getString(R.string.action_snooze_all_minutes, distinctSnoozes.first())
            } else {
                getString(R.string.action_snooze_all)
            }
        } else {
            val single = alarms.first()
            binding.tvRingBadge.text = if (single.isSnoozed) {
                getString(R.string.ring_badge_snoozed)
            } else {
                getString(R.string.ring_badge_single)
            }
            binding.tvRingTitle.text = single.title.ifBlank {
                getString(R.string.default_alarm_title)
            }
            binding.tvRingSubtitle.text = if (single.id == AlarmRingingStateHolder.TEST_ALARM_ID) {
                getString(R.string.test_alarm_subtitle)
            } else {
                getString(R.string.ring_next_after_dismiss_hint, single.formatIntervalShort())
            }
            binding.rvRingingAlarms.visibility = View.GONE
            multiAdapter.submitList(emptyList())

            binding.btnDismiss.text = getString(R.string.action_dismiss)
            binding.btnSnooze.text = getString(R.string.action_snooze_minutes, single.snoozeMinutes)
        }
    }

    private fun startClockTicker() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    val now = Date()
                    binding.tvCurrentTime.text = timeFormat.format(now)
                    binding.tvCurrentDate.text = dateFormat.format(now)
                    delay(1_000L)
                }
            }
        }
    }

    private fun dismissAlarms(ids: List<Long>) {
        val app = application as PlanTimeApp
        val hasTest = ids.contains(AlarmRingingStateHolder.TEST_ALARM_ID)
        val realIds = ids.filter { it != AlarmRingingStateHolder.TEST_ALARM_ID }

        lifecycleScope.launch {
            if (hasTest) {
                AlarmRingingService.removeAlarms(this@AlarmRingActivity, listOf(AlarmRingingStateHolder.TEST_ALARM_ID))
            }
            if (realIds.isNotEmpty()) {
                app.container.alarmController.dismissRingingAlarms(realIds)
            }
        }
    }

    private fun snoozeAlarms(ids: List<Long>) {
        val app = application as PlanTimeApp
        val hasTest = ids.contains(AlarmRingingStateHolder.TEST_ALARM_ID)
        val realIds = ids.filter { it != AlarmRingingStateHolder.TEST_ALARM_ID }

        lifecycleScope.launch {
            if (hasTest) {
                AlarmRingingService.removeAlarms(this@AlarmRingActivity, listOf(AlarmRingingStateHolder.TEST_ALARM_ID))
                app.container.alarmController.scheduleTestAlarmInSeconds(60)
            }
            if (realIds.isNotEmpty()) {
                app.container.alarmController.snoozeRingingAlarms(realIds)
            }
        }
    }
}
