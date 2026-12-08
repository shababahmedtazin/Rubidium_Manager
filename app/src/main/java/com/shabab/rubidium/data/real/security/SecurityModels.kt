package com.shabab.rubidium.data.real.security

import android.graphics.Bitmap
import android.content.Intent

/**
 * W7.5 — audit models, moved here from the two audit screens so the new
 * [SecurityAuditRepository] owns the data and the screens only render it.
 * Icons stay as android.graphics.Bitmap (the W7.1 pattern); screens
 * convert to ImageBitmap with asImageBitmap() at render time. Gate icons
 * and shapes are a presentation concern — the screen maps them by gate id.
 */
enum class AuditRiskLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

data class SpecialAccessAppItem(
    val id: String,
    val appName: String,
    val packageName: String,
    val detail: String,
    val risk: AuditRiskLevel,
    val appIcon: Bitmap?,
    val settingsIntent: Intent,
    val fallbackIntent: Intent,
    /** W7.5 — system / preinstalled apps are Low risk by definition. */
    val isSystem: Boolean = false,
    /** W7.5 — enabled since the last audit (DataStore snapshot diff). */
    val isNew: Boolean = false,
    /** W7.5 — capability display names, e.g. "Read screen content". */
    val capabilities: List<String> = emptyList()
)

data class SpecialAccessGateItem(
    val id: String,
    val title: String,
    val explanation: String,
    val risk: AuditRiskLevel,
    val settingsIntent: Intent,
    val fallbackIntent: Intent,
    /** W7.5 — user apps holding this special permission (AppOps check). */
    val grantedPackages: List<String> = emptyList(),
    /** W7.5 — Android refused the per-app check; show explanation + buttons only. */
    val limited: Boolean = false
)

data class SpecialAccessAuditSnapshot(
    val accessibilityServices: List<SpecialAccessAppItem>,
    val notificationListeners: List<SpecialAccessAppItem>,
    val deviceAdmins: List<SpecialAccessAppItem>,
    val defaultApps: List<SpecialAccessAppItem>,
    val gates: List<SpecialAccessGateItem>,
    /** W7.5 — true when this is the first audit (no snapshot existed). */
    val isFirstScan: Boolean = false,
    /** W7.5 — DevicePolicyManager refused the admin list (SecurityException). */
    val adminsLimited: Boolean = false
) {
    val elevatedGrantCount: Int
        get() = accessibilityServices.size + notificationListeners.size + deviceAdmins.size

    val totalAuditedCount: Int
        get() = elevatedGrantCount + defaultApps.size

    /** W7.5 — grants that appeared since the last audit (Home suggestions). */
    val newGrantCount: Int
        get() = accessibilityServices.count { it.isNew } +
            notificationListeners.count { it.isNew } +
            deviceAdmins.count { it.isNew }
}

data class AuditedInstalledApp(
    val packageName: String,
    val appName: String,
    val origin: InstallOriginCategory,
    val installerPackage: String?,
    val installerLabel: String,
    val isDebuggable: Boolean,
    val signatureSha256: String,
    val signatureChangedSinceLastScan: Boolean,
    val appIcon: Bitmap?,
    /** W7.5 — version shown in the CSV and the detail sheet. */
    val versionName: String = "—",
    /** W7.5 — pure system apps (not updated) are classified SYSTEM. */
    val isSystem: Boolean = false,
    /** W7.5 — the changed cert is still in the signing history (rotation). */
    val signatureChangedIsRotation: Boolean = false,
    /** W7.5 — well-known package (assets/known_apps.json) outside a store. */
    val knownAppOutsideStore: Boolean = false
) {
    val hasModHint: Boolean
        get() = origin == InstallOriginCategory.ADB_OR_UNKNOWN ||
            origin == InstallOriginCategory.INSTALLED_FROM_FILE ||
            isDebuggable ||
            (signatureChangedSinceLastScan && !signatureChangedIsRotation) ||
            knownAppOutsideStore
}

data class SideloadAuditResult(
    val apps: List<AuditedInstalledApp>,
    /** W7.5 — packages whose certificate changed since the last scan. */
    val changedPackages: Set<String> = emptySet(),
    /** W7.5 — false on the first scan (the baseline was just saved). */
    val hadPreviousSnapshot: Boolean = false,
    val previousScanAtMillis: Long = 0L,
    val scanTimestampMs: Long
) {
    val moddedHintApps: List<AuditedInstalledApp>
        get() = apps.filter { it.hasModHint }
}

/**
 * W7.5 — Home Suggestions inputs (consumed by W9.5): grants that appeared
 * since the last audit, and apps installed from outside Play in the last
 * 7 days. Package names only — the Home screen resolves labels.
 */
data class SecurityHomeInputs(
    val newAccessGrants: List<String> = emptyList(),
    val recentSideloads: List<String> = emptyList()
)
