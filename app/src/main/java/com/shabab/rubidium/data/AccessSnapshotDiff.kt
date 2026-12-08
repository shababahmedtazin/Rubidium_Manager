package com.shabab.rubidium.data

/**
 * W7.5 — pure snapshot diff for the enabled elevated-access grants.
 * Kept separate from [AccessSnapshotStore] (which needs DataStore and
 * kotlinx.serialization) so it is unit-testable on the VM.
 */
data class AccessSnapshot(
    val accessibilityIds: List<String> = emptyList(),
    val listenerIds: List<String> = emptyList(),
    val adminIds: List<String> = emptyList(),
    val lastScanAtMillis: Long = 0L
)

data class AccessDiff(
    val newAccessibilityIds: Set<String> = emptySet(),
    val newListenerIds: Set<String> = emptySet(),
    val newAdminIds: Set<String> = emptySet(),
    val hadPreviousSnapshot: Boolean = false,
    val previousScanAtMillis: Long = 0L
) {
    val allNewIds: Set<String>
        get() = newAccessibilityIds + newListenerIds + newAdminIds
}

/**
 * The first scan only stores the baseline — nothing is "New" yet.
 * Later scans flag ids present now but absent before, per group.
 */
fun computeAccessDiff(previous: AccessSnapshot, current: AccessSnapshot): AccessDiff {
    val hadPrevious = previous.accessibilityIds.isNotEmpty() ||
        previous.listenerIds.isNotEmpty() ||
        previous.adminIds.isNotEmpty() ||
        previous.lastScanAtMillis != 0L
    if (!hadPrevious) {
        return AccessDiff(
            hadPreviousSnapshot = false,
            previousScanAtMillis = previous.lastScanAtMillis
        )
    }
    return AccessDiff(
        newAccessibilityIds = (current.accessibilityIds - previous.accessibilityIds.toSet()).toSet(),
        newListenerIds = (current.listenerIds - previous.listenerIds.toSet()).toSet(),
        newAdminIds = (current.adminIds - previous.adminIds.toSet()).toSet(),
        hadPreviousSnapshot = true,
        previousScanAtMillis = previous.lastScanAtMillis
    )
}
