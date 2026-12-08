package com.shabab.rubidium.data.real.apps

import com.shabab.rubidium.data.model.AppPermissionEntry
import com.shabab.rubidium.data.model.AppPermissionRisk

/**
 * W7.2 — permission risk classification from the OS protection level.
 *
 * Pure JVM: the protection-level constants are copied from
 * android.content.pm.PermissionInfo (PROTECTION_NORMAL = 0,
 * PROTECTION_DANGEROUS = 1, PROTECTION_SIGNATURE = 2,
 * PROTECTION_MASK_BASE = 0x0f) so this file needs no Android classes and
 * is unit-testable. The risk comes from what Android itself declares, not
 * from a hand-kept list of "dangerous" permission names.
 *
 * - DANGEROUS (runtime grant, user-visible) -> HIGH
 * - SIGNATURE (only apps signed with the same key) -> MEDIUM
 * - NORMAL and anything else -> LOW
 *
 * The entry id is the full permission name (unique); the group label is
 * prettified from the OS group ("android.permission-group.CALENDAR" ->
 * "Calendar", null -> "Other").
 */
object PermissionClassifier {

    const val PROTECTION_NORMAL: Int = 0
    const val PROTECTION_DANGEROUS: Int = 1
    const val PROTECTION_SIGNATURE: Int = 2
    const val PROTECTION_MASK_BASE: Int = 0x0f

    fun classify(
        name: String,
        protectionLevel: Int,
        group: String?,
        granted: Boolean
    ): AppPermissionEntry {
        val risk = when (protectionLevel and PROTECTION_MASK_BASE) {
            PROTECTION_DANGEROUS -> AppPermissionRisk.HIGH
            PROTECTION_SIGNATURE -> AppPermissionRisk.MEDIUM
            else -> AppPermissionRisk.LOW
        }
        return AppPermissionEntry(
            id = name,
            group = prettifyGroup(group),
            name = name,
            risk = risk,
            granted = granted
        )
    }

    fun prettifyGroup(group: String?): String {
        if (group.isNullOrBlank()) return "Other"
        val stripped = group
            .removePrefix("android.permission-group.")
            .substringAfterLast('.')
        if (stripped.isBlank()) return "Other"
        return stripped.replace('_', ' ')
            .lowercase()
            .replaceFirstChar { it.uppercaseChar() }
    }
}
