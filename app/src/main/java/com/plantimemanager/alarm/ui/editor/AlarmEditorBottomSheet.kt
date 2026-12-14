package com.plantimemanager.alarm.ui.editor

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.plantimemanager.alarm.PlanTimeApp
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.BottomSheetAlarmEditorBinding
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import kotlinx.coroutines.launch

class AlarmEditorBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAlarmEditorBinding? = null
    private val binding get() = _binding!!

    private var editingAlarm: CyclicAlarm? = null
    private var selectedRingtoneUri: String? = null

    private val app: PlanTimeApp
        get() = requireActivity().application as PlanTimeApp

    private val ringtonePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            selectedRingtoneUri = uri?.toString()
            updateRingtoneLabel()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAlarmEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        val sheet = (dialog as? BottomSheetDialog)?.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        )
        sheet?.let {
            BottomSheetBehavior.from(it).state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupIntervalPresetChips()
        setupSnoozePresetChips()
        setupRingtonePicker()

        val alarmId = arguments?.getLong(ARG_ALARM_ID, NO_ALARM_ID) ?: NO_ALARM_ID
        if (alarmId != NO_ALARM_ID) {
            loadExistingAlarm(alarmId)
        } else {
            populateDefaults()
        }

        binding.btnSaveAlarm.setOnClickListener { saveAlarm() }
        binding.btnDeleteAlarm.setOnClickListener { deleteAlarm() }
    }

    private fun populateDefaults() {
        binding.tvEditorTitle.text = getString(R.string.editor_title_new)
        binding.etHours.setText("1")
        binding.etMinutes.setText("0")
        binding.etSnoozeMinutes.setText(app.container.settingsStore.defaultSnoozeMinutes.toString())
        binding.switchIncludeDay.isChecked = true
        binding.switchIncludeSleep.isChecked = true
        binding.switchSound.isChecked = true
        binding.switchVibrate.isChecked = true
        binding.btnDeleteAlarm.visibility = View.GONE
        selectedRingtoneUri = null
        updateRingtoneLabel()
    }

    private fun loadExistingAlarm(alarmId: Long) {
        lifecycleScope.launch {
            val alarm = app.container.alarmController.getAlarmById(alarmId)
            if (alarm == null) {
                dismissAllowingStateLoss()
                return@launch
            }
            editingAlarm = alarm
            binding.tvEditorTitle.text = getString(R.string.editor_title_edit)
            binding.etTitle.setText(alarm.title)
            binding.etHours.setText(alarm.intervalHoursPart.toString())
            binding.etMinutes.setText(alarm.intervalMinutesPart.toString())
            binding.etSnoozeMinutes.setText(alarm.snoozeMinutes.toString())
            binding.switchIncludeDay.isChecked = alarm.includeInDay
            binding.switchIncludeSleep.isChecked = alarm.includeInSleep
            binding.switchSound.isChecked = alarm.soundEnabled
            binding.switchVibrate.isChecked = alarm.vibrate
            selectedRingtoneUri = alarm.ringtoneUri
            updateRingtoneLabel()
            binding.btnDeleteAlarm.visibility = View.VISIBLE
        }
    }

    private fun setupIntervalPresetChips() {
        val presets = listOf(
            15 to "15 мин",
            30 to "30 мин",
            60 to "1 ч",
            120 to "2 ч",
            180 to "3 ч",
            240 to "4 ч",
            360 to "6 ч",
            480 to "8 ч"
        )
        binding.chipGroupIntervalPresets.removeAllViews()
        for ((minutes, label) in presets) {
            val chip = Chip(requireContext()).apply {
                text = label
                isCheckable = false
                setOnClickListener {
                    binding.etHours.setText((minutes / 60).toString())
                    binding.etMinutes.setText((minutes % 60).toString())
                }
            }
            binding.chipGroupIntervalPresets.addView(chip)
        }
    }

    private fun setupSnoozePresetChips() {
        val presets = listOf(5, 10, 15, 30)
        binding.chipGroupSnoozePresets.removeAllViews()
        for (mins in presets) {
            val chip = Chip(requireContext()).apply {
                text = getString(R.string.preset_minutes, mins)
                isCheckable = false
                setOnClickListener {
                    binding.etSnoozeMinutes.setText(mins.toString())
                }
            }
            binding.chipGroupSnoozePresets.addView(chip)
        }
    }

    private fun setupRingtonePicker() {
        binding.rowRingtonePicker.setOnClickListener {
            val currentUri = selectedRingtoneUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, getString(R.string.editor_ringtone_picker_title))
            }
            ringtonePickerLauncher.launch(intent)
        }
    }

    private fun updateRingtoneLabel() {
        val uriStr = selectedRingtoneUri
        val name = if (uriStr.isNullOrBlank()) {
            getString(R.string.editor_ringtone_default)
        } else {
            runCatching {
                val uri = Uri.parse(uriStr)
                RingtoneManager.getRingtone(requireContext(), uri)?.getTitle(requireContext())
            }.getOrNull() ?: getString(R.string.editor_ringtone_default)
        }
        binding.tvRingtoneValue.text = name
    }

    private fun saveAlarm() {
        val hours = binding.etHours.text?.toString()?.trim()?.toIntOrNull() ?: 0
        val minutes = binding.etMinutes.text?.toString()?.trim()?.toIntOrNull() ?: 0
        val totalIntervalMinutes = hours * 60 + minutes

        if (totalIntervalMinutes < CyclicAlarm.MIN_INTERVAL_MINUTES) {
            Toast.makeText(requireContext(), R.string.error_interval_too_short, Toast.LENGTH_SHORT).show()
            return
        }
        if (totalIntervalMinutes > CyclicAlarm.MAX_INTERVAL_MINUTES) {
            Toast.makeText(requireContext(), R.string.error_interval_too_long, Toast.LENGTH_SHORT).show()
            return
        }

        val snoozeMinutes = (binding.etSnoozeMinutes.text?.toString()?.trim()?.toIntOrNull()
            ?: CyclicAlarm.DEFAULT_SNOOZE_MINUTES)
            .coerceIn(CyclicAlarm.MIN_SNOOZE_MINUTES, CyclicAlarm.MAX_SNOOZE_MINUTES)

        val title = binding.etTitle.text?.toString()?.trim().orEmpty()
        val includeDay = binding.switchIncludeDay.isChecked
        val includeSleep = binding.switchIncludeSleep.isChecked
        val soundEnabled = binding.switchSound.isChecked
        val vibrate = binding.switchVibrate.isChecked

        val existing = editingAlarm
        lifecycleScope.launch {
            if (existing == null) {
                app.container.alarmController.createAlarm(
                    title = title,
                    intervalMinutes = totalIntervalMinutes,
                    snoozeMinutes = snoozeMinutes,
                    isEnabled = true,
                    includeInDay = includeDay,
                    includeInSleep = includeSleep,
                    vibrate = vibrate,
                    soundEnabled = soundEnabled,
                    ringtoneUri = selectedRingtoneUri
                )
            } else {
                app.container.alarmController.updateAlarm(
                    existing.copy(
                        title = title,
                        intervalMinutes = totalIntervalMinutes,
                        snoozeMinutes = snoozeMinutes,
                        includeInDay = includeDay,
                        includeInSleep = includeSleep,
                        vibrate = vibrate,
                        soundEnabled = soundEnabled,
                        ringtoneUri = selectedRingtoneUri
                    )
                )
            }
            dismissAllowingStateLoss()
        }
    }

    private fun deleteAlarm() {
        val existing = editingAlarm ?: return
        lifecycleScope.launch {
            app.container.alarmController.deleteAlarm(existing.id)
            dismissAllowingStateLoss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AlarmEditorBottomSheet"
        private const val ARG_ALARM_ID = "arg_alarm_id"
        private const val NO_ALARM_ID = -1L

        fun newInstance(alarmId: Long?): AlarmEditorBottomSheet {
            return AlarmEditorBottomSheet().apply {
                arguments = Bundle().apply {
                    putLong(ARG_ALARM_ID, alarmId ?: NO_ALARM_ID)
                }
            }
        }
    }
}
