package com.plantimemanager.alarm.ui.diagnostics

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.ActivityDiagnosticsBinding
import com.plantimemanager.alarm.databinding.ItemDiagnosticCheckBinding
import com.plantimemanager.alarm.domain.model.PermissionCheckItem
import com.plantimemanager.alarm.domain.model.PermissionKind

class DiagnosticsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDiagnosticsBinding

    private val app: PlanTimeApp
        get() = application as PlanTimeApp

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            openSystemSettings(PermissionKind.NOTIFICATIONS)
        }
        renderDiagnostics()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDiagnosticsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbarDiagnostics.setNavigationOnClickListener { finish() }

        setupAutoTimeoutChips()
        binding.btnTestAlarm.setOnClickListener {
            app.container.alarmController.scheduleTestAlarmInSeconds(5)
            Toast.makeText(this, R.string.diag_test_alarm_scheduled, Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        renderDiagnostics()
    }

    private fun renderDiagnostics() {
        val summary = app.container.permissionDiagnostics.inspect()

        binding.tvOverallStatus.text = when {
            summary.allOptimal -> getString(R.string.diag_overall_ok)
            !summary.hasMissingCritical -> getString(R.string.diag_overall_good_battery_hint)
            else -> getString(R.string.diag_overall_action_needed, summary.missingCriticalCount)
        }
        binding.tvOverallStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (summary.hasMissingCritical) R.color.status_warning else R.color.status_ok
            )
        )

        binding.containerChecks.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (item in summary.items) {
            val itemBinding = ItemDiagnosticCheckBinding.inflate(inflater, binding.containerChecks, false)
            bindCheckItem(itemBinding, item)
            binding.containerChecks.addView(itemBinding.root)
        }
    }

    private fun bindCheckItem(itemBinding: ItemDiagnosticCheckBinding, item: PermissionCheckItem) {
        itemBinding.tvCheckTitle.text = item.title
        itemBinding.tvCheckDesc.text = item.description

        if (item.isGranted) {
            itemBinding.ivCheckStatus.setImageResource(R.drawable.ic_check_circle)
            itemBinding.ivCheckStatus.setColorFilter(ContextCompat.getColor(this, R.color.status_ok))
            itemBinding.tvCheckBadge.text = getString(R.string.diag_status_granted)
            itemBinding.tvCheckBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            itemBinding.btnFixPermission.visibility = View.GONE
        } else {
            itemBinding.ivCheckStatus.setImageResource(R.drawable.ic_warning)
            itemBinding.ivCheckStatus.setColorFilter(
                ContextCompat.getColor(
                    this,
                    if (item.isCritical) R.color.status_ringing else R.color.status_warning
                )
            )
            itemBinding.tvCheckBadge.text = if (item.isCritical) {
                getString(R.string.diag_status_missing_critical)
            } else {
                getString(R.string.diag_status_recommended)
            }
            itemBinding.tvCheckBadge.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (item.isCritical) R.color.status_ringing else R.color.status_warning
                )
            )
            itemBinding.btnFixPermission.visibility = View.VISIBLE
            itemBinding.btnFixPermission.setOnClickListener {
                handleFixClick(item.id)
            }
        }
    }

    private fun handleFixClick(kind: PermissionKind) {
        if (kind == PermissionKind.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
            // Try runtime dialog; if previously denied forever, launcher callback opens settings
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        openSystemSettings(kind)
    }

    private fun openSystemSettings(kind: PermissionKind) {
        val intent = app.container.permissionDiagnostics.buildSettingsIntent(kind)
        runCatching { startActivity(intent) }
            .onFailure {
                runCatching { startActivity(app.container.permissionDiagnostics.buildAppDetailsIntent()) }
            }
    }

    private fun setupAutoTimeoutChips() {
        val options = listOf(1, 3, 5, 10, 15)
        val current = app.container.settingsStore.autoSilenceMinutes
        binding.chipGroupAutoTimeout.removeAllViews()
        for (minutes in options) {
            val chip = Chip(this).apply {
                text = getString(R.string.preset_minutes, minutes)
                isCheckable = true
                isChecked = minutes == current
                setOnClickListener {
                    app.container.settingsStore.autoSilenceMinutes = minutes
                }
            }
            binding.chipGroupAutoTimeout.addView(chip)
        }
    }
}
