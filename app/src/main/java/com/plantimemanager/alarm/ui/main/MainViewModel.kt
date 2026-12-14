package com.plantimemanager.alarm.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.plantimemanager.alarm.domain.controller.AlarmController
import com.plantimemanager.alarm.domain.model.BulkActionResult
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface MainUiEvent {
    data class DayModeApplied(val result: BulkActionResult) : MainUiEvent
    data class SleepModeApplied(val result: BulkActionResult) : MainUiEvent
}

class MainViewModel(
    private val controller: AlarmController
) : ViewModel() {

    val alarms: StateFlow<List<CyclicAlarm>> = controller.observeAlarms()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    private val _events = MutableSharedFlow<MainUiEvent>()
    val events: SharedFlow<MainUiEvent> = _events.asSharedFlow()

    fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        viewModelScope.launch {
            controller.setAlarmEnabled(alarmId, enabled)
        }
    }

    fun toggleIncludeInDay(alarmId: Long) {
        viewModelScope.launch {
            controller.toggleIncludeInDay(alarmId)
        }
    }

    fun toggleIncludeInSleep(alarmId: Long) {
        viewModelScope.launch {
            controller.toggleIncludeInSleep(alarmId)
        }
    }

    fun activateDayMode() {
        viewModelScope.launch {
            val result = controller.activateDayMode()
            _events.emit(MainUiEvent.DayModeApplied(result))
        }
    }

    fun activateSleepMode() {
        viewModelScope.launch {
            val result = controller.activateSleepMode()
            _events.emit(MainUiEvent.SleepModeApplied(result))
        }
    }

    class Factory(
        private val controller: AlarmController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(controller) as T
        }
    }
}
