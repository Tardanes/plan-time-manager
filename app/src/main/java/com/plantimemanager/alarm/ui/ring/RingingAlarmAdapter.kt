package com.plantimemanager.alarm.ui.ring

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.plantimemanager.alarm.R
import com.plantimemanager.alarm.databinding.ItemRingingAlarmBinding
import com.plantimemanager.alarm.domain.model.CyclicAlarm

class RingingAlarmAdapter(
    private val onDismissSingle: (CyclicAlarm) -> Unit,
    private val onSnoozeSingle: (CyclicAlarm) -> Unit
) : ListAdapter<CyclicAlarm, RingingAlarmAdapter.ViewHolder>(DIFF_CALLBACK) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRingingAlarmBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemRingingAlarmBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(alarm: CyclicAlarm) {
            val ctx = binding.root.context
            binding.tvRingingItemTitle.text = alarm.title.ifBlank {
                ctx.getString(R.string.default_alarm_title)
            }
            binding.tvRingingItemMeta.text = if (alarm.isSnoozed) {
                ctx.getString(R.string.ring_item_meta_snoozed, alarm.formatIntervalShort(), alarm.snoozeMinutes)
            } else {
                ctx.getString(R.string.ring_item_meta_regular, alarm.formatIntervalShort(), alarm.snoozeMinutes)
            }
            binding.btnItemSnooze.setOnClickListener { onSnoozeSingle(alarm) }
            binding.btnItemDismiss.setOnClickListener { onDismissSingle(alarm) }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<CyclicAlarm>() {
            override fun areItemsTheSame(oldItem: CyclicAlarm, newItem: CyclicAlarm): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: CyclicAlarm, newItem: CyclicAlarm): Boolean =
                oldItem == newItem
        }
    }
}
