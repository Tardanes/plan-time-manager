package com.plantimemanager.alarm.ui.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.ActivityMainBinding
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import com.plantimemanager.alarm.service.AlarmRingingStateHolder
import com.plantimemanager.alarm.ui.diagnostics.DiagnosticsActivity
import com.plantimemanager.alarm.ui.editor.AlarmEditorBottomSheet
import com.plantimemanager.alarm.ui.ring.AlarmRingActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: AlarmListAdapter

    private val app: PlanTimeApp
        get() = application as PlanTimeApp

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(app.container.alarmController)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupAlarmList()
        setupModeButtons()
        setupBanners()
        observeState()
        startCountdownTicker()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionBanner()
    }

    private fun setupToolbar() {
        binding.btnDiagnostics.setOnClickListener {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }
        binding.fabAddAlarm.setOnClickListener {
            AlarmEditorBottomSheet.newInstance(alarmId = null)
                .show(supportFragmentManager, AlarmEditorBottomSheet.TAG)
        }
    }

    private fun setupAlarmList() {
        adapter = AlarmListAdapter(
            onAlarmClick = { alarm ->
                AlarmEditorBottomSheet.newInstance(alarmId = alarm.id)
                    .show(supportFragmentManager, AlarmEditorBottomSheet.TAG)
            },
            onToggleEnabled = { alarm, enabled ->
                viewModel.setAlarmEnabled(alarm.id, enabled)
            },
            onToggleDay = { alarm ->
                viewModel.toggleIncludeInDay(alarm.id)
            },
            onToggleSleep = { alarm ->
                viewModel.toggleIncludeInSleep(alarm.id)
            }
        )
        binding.rvAlarms.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
            itemAnimator?.changeDuration = 120L
        }
    }

    private fun setupModeButtons() {
        binding.cardModeDay.setOnClickListener {
            viewModel.activateDayMode()
        }
        binding.cardModeSleep.setOnClickListener {
            viewModel.activateSleepMode()
        }
    }

    private fun setupBanners() {
        binding.cardPermissionWarning.setOnClickListener {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }
        binding.cardActiveRinging.setOnClickListener {
            startActivity(Intent(this, AlarmRingActivity::class.java))
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.alarms.collect { alarms ->
                        renderAlarms(alarms)
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            is MainUiEvent.DayModeApplied -> {
                                val res = event.result
                                val msg = when {
                                    res.changedCount > 0 -> getString(R.string.toast_day_enabled, res.changedCount)
                                    res.totalEligibleCount == 0 -> getString(R.string.toast_day_none_marked)
                                    else -> getString(R.string.toast_day_already_active)
                                }
                                Snackbar.make(binding.root, msg, Snackbar.LENGTH_SHORT).show()
                            }
                            is MainUiEvent.SleepModeApplied -> {
                                val res = event.result
                                val msg = when {
                                    res.changedCount > 0 -> getString(R.string.toast_sleep_disabled, res.changedCount)
                                    res.totalEligibleCount == 0 -> getString(R.string.toast_sleep_none_marked)
                                    else -> getString(R.string.toast_sleep_already_off)
                                }
                                Snackbar.make(binding.root, msg, Snackbar.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                launch {
                    AlarmRingingStateHolder.ringingAlarms.collect { ringing ->
                        if (ringing.isEmpty()) {
                            binding.cardActiveRinging.visibility = View.GONE
                        } else {
                            binding.cardActiveRinging.visibility = View.VISIBLE
                            binding.tvActiveRingingText.text = if (ringing.size > 1) {
                                getString(R.string.banner_ringing_multi, ringing.size)
                            } else {
                                val name = ringing.first().title.ifBlank { getString(R.string.default_alarm_title) }
                                getString(R.string.banner_ringing_single, name)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun renderAlarms(alarms: List<CyclicAlarm>) {
        adapter.submitList(alarms)
        binding.layoutEmptyState.visibility = if (alarms.isEmpty()) View.VISIBLE else View.GONE
        binding.rvAlarms.visibility = if (alarms.isEmpty()) View.GONE else View.VISIBLE

        val dayEligible = alarms.filter { it.includeInDay }
        val dayActive = dayEligible.count { it.isEnabled }
        binding.tvDayModeSubtitle.text = getString(R.string.mode_day_count, dayActive, dayEligible.size)

        val sleepEligible = alarms.filter { it.includeInSleep }
        val sleepActive = sleepEligible.count { it.isEnabled }
        binding.tvSleepModeSubtitle.text = if (sleepEligible.isEmpty()) {
            getString(R.string.widget_sleep_status_empty)
        } else if (sleepActive == 0) {
            getString(R.string.widget_sleep_status_off)
        } else {
            getString(R.string.mode_sleep_count, sleepActive)
        }
    }

    private fun refreshPermissionBanner() {
        val summary = app.container.permissionDiagnostics.inspect()
        if (summary.hasMissingCritical) {
            binding.cardPermissionWarning.visibility = View.VISIBLE
            binding.tvPermissionWarningBody.text = getString(
                R.string.banner_permissions_missing_body,
                summary.missingCriticalCount
            )
            binding.btnDiagnostics.setColorFilter(ContextCompat.getColor(this, R.color.status_warning))
        } else {
            binding.cardPermissionWarning.visibility = View.GONE
            binding.btnDiagnostics.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun startCountdownTicker() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    delay(1_000L)
                    adapter.tickCountdowns()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
