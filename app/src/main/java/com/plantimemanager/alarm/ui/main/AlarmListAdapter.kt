package com.plantimemanager.alarm.ui.main

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.ItemAlarmBinding
import com.plantimemanager.alarm.domain.model.CyclicAlarm

class AlarmListAdapter(
    private val onAlarmClick: (CyclicAlarm) -> Unit,
    private val onToggleEnabled: (CyclicAlarm, Boolean) -> Unit,
    private val onToggleDay: (CyclicAlarm) -> Unit,
    private val onToggleSleep: (CyclicAlarm) -> Unit
) : ListAdapter<CyclicAlarm, AlarmListAdapter.ViewHolder>(DIFF_CALLBACK) {

    fun tickCountdowns() {
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_COUNTDOWN_TICK)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAlarmBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_COUNTDOWN_TICK)) {
            holder.bindCountdown(getItem(position))
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class ViewHolder(
        private val binding: ItemAlarmBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(alarm: CyclicAlarm) {
            val ctx = binding.root.context

            binding.tvAlarmTitle.text = alarm.title.ifBlank {
                ctx.getString(R.string.default_alarm_title)
            }
            binding.tvIntervalBadge.text = ctx.getString(
                R.string.alarm_interval_badge,
                alarm.formatIntervalShort()
            )
            binding.tvSnoozeBadge.text = ctx.getString(
                R.string.alarm_snooze_badge,
                alarm.snoozeMinutes
            )

            bindCountdown(alarm)

            // Prevent stale listener firing during recycling
            binding.switchAlarmEnabled.setOnCheckedChangeListener(null)
            binding.switchAlarmEnabled.isChecked = alarm.isEnabled
            binding.switchAlarmEnabled.setOnCheckedChangeListener { _, isChecked ->
                onToggleEnabled(alarm, isChecked)
            }

            // Visual dimming when disabled
            val contentAlpha = if (alarm.isEnabled) 1.0f else 0.58f
            binding.tvAlarmTitle.alpha = contentAlpha
            binding.tvNextTrigger.alpha = contentAlpha

            // Day flag pill
            styleModeChip(
                button = binding.btnToggleDay,
                active = alarm.includeInDay,
                activeBgColor = ContextCompat.getColor(ctx, R.color.day_chip_bg_active),
                activeFgColor = ContextCompat.getColor(ctx, R.color.day_chip_fg_active),
                inactiveBgColor = ContextCompat.getColor(ctx, R.color.chip_bg_inactive),
                inactiveFgColor = ContextCompat.getColor(ctx, R.color.chip_fg_inactive)
            )
            binding.btnToggleDay.setOnClickListener { onToggleDay(alarm) }

            // Sleep flag pill
            styleModeChip(
                button = binding.btnToggleSleep,
                active = alarm.includeInSleep,
                activeBgColor = ContextCompat.getColor(ctx, R.color.sleep_chip_bg_active),
                activeFgColor = ContextCompat.getColor(ctx, R.color.sleep_chip_fg_active),
                inactiveBgColor = ContextCompat.getColor(ctx, R.color.chip_bg_inactive),
                inactiveFgColor = ContextCompat.getColor(ctx, R.color.chip_fg_inactive)
            )
            binding.btnToggleSleep.setOnClickListener { onToggleSleep(alarm) }

            binding.root.setOnClickListener { onAlarmClick(alarm) }
        }

        fun bindCountdown(alarm: CyclicAlarm) {
            val ctx = binding.root.context
            val now = System.currentTimeMillis()
            binding.tvNextTrigger.text = when {
                alarm.isRinging -> ctx.getString(R.string.status_ringing_now)
                !alarm.isEnabled -> ctx.getString(R.string.status_disabled)
                alarm.nextTriggerAtMillis == null -> ctx.getString(R.string.status_enabled_pending)
                alarm.isSnoozed -> {
                    val at = alarm.formatNextTriggerTime().orEmpty()
                    val rem = alarm.formatRemainingCountdown(now).orEmpty()
                    ctx.getString(R.string.status_snoozed_until, at, rem)
                }
                else -> {
                    val at = alarm.formatNextTriggerTime().orEmpty()
                    val rem = alarm.formatRemainingCountdown(now).orEmpty()
                    ctx.getString(R.string.status_next_trigger, at, rem)
                }
            }

            val statusColor = when {
                alarm.isRinging -> ContextCompat.getColor(ctx, R.color.status_ringing)
                alarm.isSnoozed && alarm.isEnabled -> ContextCompat.getColor(ctx, R.color.day_accent)
                alarm.isEnabled -> ContextCompat.getColor(ctx, R.color.text_secondary)
                else -> ContextCompat.getColor(ctx, R.color.text_muted)
            }
            binding.tvNextTrigger.setTextColor(statusColor)
        }

        private fun styleModeChip(
            button: com.google.android.material.button.MaterialButton,
            active: Boolean,
            activeBgColor: Int,
            activeFgColor: Int,
            inactiveBgColor: Int,
            inactiveFgColor: Int
        ) {
            button.backgroundTintList = ColorStateList.valueOf(if (active) activeBgColor else inactiveBgColor)
            button.setTextColor(if (active) activeFgColor else inactiveFgColor)
            button.iconTint = ColorStateList.valueOf(if (active) activeFgColor else inactiveFgColor)
        }
    }

    companion object {
        private const val PAYLOAD_COUNTDOWN_TICK = "countdown_tick"

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<CyclicAlarm>() {
            override fun areItemsTheSame(oldItem: CyclicAlarm, newItem: CyclicAlarm): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: CyclicAlarm, newItem: CyclicAlarm): Boolean =
                oldItem == newItem
        }
    }
}
