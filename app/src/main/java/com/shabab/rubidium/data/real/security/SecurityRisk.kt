package com.shabab.rubidium.data.real.security

/**
 * W7.5 — risk for one elevated-access grant.
 *
 * Pure: unit-tested in SecurityRiskTest.
 *
 * Rules (from the W7.5 prompt):
 * - High = non-system app with accessibility CAN_RETRIEVE_WINDOW_CONTENT,
 *   OR a non-system device admin, OR a notification listener from an app
 *   not installed by a known store.
 * - Medium = other non-system listener / accessibility grant.
 * - Low = system / preinstalled apps (they ship with the OS).
 */
enum class ElevatedAccessKind {
    ACCESSIBILITY,
    NOTIFICATION_LISTENER,
    DEVICE_ADMIN
}

fun classifyAccessRisk(
    kind: ElevatedAccessKind,
    isSystem: Boolean,
    canRetrieveWindowContent: Boolean = false,
    installerIsKnownStore: Boolean = false
): AuditRiskLevel {
    if (isSystem) return AuditRiskLevel.LOW
    return when (kind) {
        ElevatedAccessKind.ACCESSIBILITY ->
            if (canRetrieveWindowContent) AuditRiskLevel.HIGH else AuditRiskLevel.MEDIUM
        ElevatedAccessKind.NOTIFICATION_LISTENER ->
            if (!installerIsKnownStore) AuditRiskLevel.HIGH else AuditRiskLevel.MEDIUM
        ElevatedAccessKind.DEVICE_ADMIN -> AuditRiskLevel.HIGH
    }
}
