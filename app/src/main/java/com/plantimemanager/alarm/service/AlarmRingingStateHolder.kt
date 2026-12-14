package com.plantimemanager.alarm.service

import com.plantimemanager.alarm.domain.model.CyclicAlarm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide live state of all currently ringing alarms (including simultaneous alarms
 * and optional synthetic test alarms). Observed by [com.plantimemanager.alarm.ui.ring.AlarmRingActivity].
 */
object AlarmRingingStateHolder {
    const val TEST_ALARM_ID = -999L

    private val _ringingAlarms = MutableStateFlow<List<CyclicAlarm>>(emptyList())
    val ringingAlarms: StateFlow<List<CyclicAlarm>> = _ringingAlarms.asStateFlow()

    fun setRinging(alarms: List<CyclicAlarm>) {
        _ringingAlarms.value = alarms.distinctBy { it.id }
    }

    fun mergeRinging(incoming: List<CyclicAlarm>) {
        val current = _ringingAlarms.value.associateBy { it.id }.toMutableMap()
        for (alarm in incoming) {
            current[alarm.id] = alarm
        }
        _ringingAlarms.value = current.values.sortedBy { it.id }
    }

    fun removeByIds(ids: Collection<Long>): List<CyclicAlarm> {
        if (ids.isEmpty()) {
            _ringingAlarms.value = emptyList()
            return emptyList()
        }
        val idSet = ids.toSet()
        val remaining = _ringingAlarms.value.filterNot { it.id in idSet }
        _ringingAlarms.value = remaining
        return remaining
    }

    fun clear() {
        _ringingAlarms.value = emptyList()
    }
}
