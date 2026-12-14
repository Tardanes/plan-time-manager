package com.plantimemanager.alarm.domain.model

data class PermissionCheckItem(
    val id: PermissionKind,
    val title: String,
    val description: String,
    val isGranted: Boolean,
    val isCritical: Boolean
)

enum class PermissionKind {
    EXACT_ALARM,
    FULL_SCREEN_INTENT,
    NOTIFICATIONS,
    BATTERY_OPTIMIZATION
}

data class DiagnosticsSummary(
    val items: List<PermissionCheckItem>
) {
    val missingCriticalCount: Int
        get() = items.count { it.isCritical && !it.isGranted }

    val hasMissingCritical: Boolean
        get() = missingCriticalCount > 0

    val allOptimal: Boolean
        get() = items.all { it.isGranted }
}
