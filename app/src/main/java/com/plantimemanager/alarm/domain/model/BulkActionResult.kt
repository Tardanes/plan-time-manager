package com.plantimemanager.alarm.domain.model

data class BulkActionResult(
    val changedCount: Int,
    val totalEligibleCount: Int,
    val stoppedRingingIds: List<Long> = emptyList()
)
