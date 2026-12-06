package com.shabab.rubidium.data.power

/**
 * W11.3 — which requested permissions the Permission manager may
 * Grant/Revoke via `pm grant` / `pm revoke`, and which stay disabled
 * with a reason. Pure: the caller passes a permission's
 * `PermissionInfo.protectionLevel` (base + flags packed in one int);
 * the masking happens here.
 *
 * The rule is AOSP's own grant gate, read from
 * `PermissionManagerServiceImpl.grantRuntimePermissionInternal`
 * (and the identical gate in `revokeRuntimePermissionInternal`):
 * ```java
 * isRuntimePermission = bp.isRuntime();
 * if (isRuntimePermission || bp.isDevelopment()) {
 *     // Good.
 * } else if (bp.isRole()) {
 *     if (!mayGrantRolePermission) throw new SecurityException(...);
 * } else {
 *     throw new SecurityException("... is not a changeable permission type");
 * }
 * ```
 * with `PermissionInfo.isRuntime()` = `getProtection() ==
 * PROTECTION_DANGEROUS`. So:
 *
 * - base DANGEROUS → Eligible (runtime permission).
 * - PROTECTION_FLAG_DEVELOPMENT → Eligible (e.g.
 *   WRITE_SECURE_SETTINGS, DUMP — this is also why W11.1's
 *   `GrantSelfWriteSecure` works from the shell).
 * - PROTECTION_FLAG_APPOP → Disabled, routed to the AppOps section:
 *   for app-op permissions the app-op mode is the effective gate
 *   (AOSP `AppOpsManager` docs: "the app-op state should be checked
 *   instead of the permission grant state"), so `pm grant` is not
 *   the control that takes effect. Checked BEFORE development: a
 *   permission carrying both flags is still AppOps-managed.
 * - ROLE-flagged → Disabled: only the role manager may change it,
 *   never the shell.
 * - Anything else (NORMAL, SIGNATURE, SIGNATURE_OR_SYSTEM, INTERNAL,
 *   unknown) → Disabled with the reason for that base.
 *
 * Correction of the prompt's "flagged-changeable" phrase, verified
 * against AOSP: PROTECTION_FLAG_RUNTIME_ONLY does NOT make a
 * permission grantable — `isRuntime()` looks only at the base, and
 * the grant gate never tests RUNTIME_ONLY. A normal permission with
 * the runtime-only flag stays Disabled; pinned in test.
 *
 * What this classifier CANNOT see (runtime state, not protection):
 * the per-app grant flags `FLAG_PERMISSION_SYSTEM_FIXED` /
 * `FLAG_PERMISSION_POLICY_FIXED` / hard-restricted, which make even
 * a dangerous permission ungrantable for that app. The caller must
 * read those via `PackageManager.getPermissionFlags` and disable
 * with reason — that is the prompt's "system-fixed permissions
 * disabled with reason". This function is the static half only.
 */
sealed class PermissionEligibility {

    /** `pm grant` / `pm revoke` may be used for this permission. */
    data object Eligible : PermissionEligibility()

    /** The row stays disabled; [reason] is shown in the UI. */
    data class Disabled(val reason: String) : PermissionEligibility()

    companion object {
        // Values copied from android.content.pm.PermissionInfo,
        // verified with javap against android-36 (and AOSP source):
        // NORMAL 0, DANGEROUS 1, SIGNATURE 2, SIGNATURE_OR_SYSTEM 3,
        // INTERNAL 4, MASK_BASE 0xf, FLAG_APPOP 0x40,
        // FLAG_DEVELOPMENT 0x20, FLAG_RUNTIME_ONLY 0x2000,
        // FLAG_ROLE 0x4000000.
        //
        // The flags mask is ~MASK_BASE, mirroring
        // PermissionInfo.getProtectionFlags() exactly
        // (`protectionLevel & ~PROTECTION_MASK_BASE`). Do NOT use the
        // legacy PROTECTION_MASK_FLAGS (0xfff0): it drops every flag
        // above bit 15 — including ROLE (0x4000000) — and this file
        // originally did exactly that until the role test caught it.
        const val PROTECTION_NORMAL = 0
        const val PROTECTION_DANGEROUS = 1
        const val PROTECTION_SIGNATURE = 2
        const val PROTECTION_SIGNATURE_OR_SYSTEM = 3
        const val PROTECTION_INTERNAL = 4
        const val PROTECTION_MASK_BASE = 0xf
        const val PROTECTION_FLAG_APPOP = 0x40
        const val PROTECTION_FLAG_DEVELOPMENT = 0x20
        const val PROTECTION_FLAG_RUNTIME_ONLY = 0x2000
        const val PROTECTION_FLAG_ROLE = 0x4000000

        fun classify(protectionLevel: Int): PermissionEligibility {
            val base = protectionLevel and PROTECTION_MASK_BASE
            val flags = protectionLevel and PROTECTION_MASK_BASE.inv()
            // AOSP grant gate, in order: runtime, then app-op routing,
            // then development, then role, then the base.
            if (base == PROTECTION_DANGEROUS) return Eligible
            if ((flags and PROTECTION_FLAG_APPOP) != 0) {
                return Disabled(
                    "Managed through AppOps, not pm grant/revoke — " +
                        "change it in the AppOps section"
                )
            }
            if ((flags and PROTECTION_FLAG_DEVELOPMENT) != 0) return Eligible
            if ((flags and PROTECTION_FLAG_ROLE) != 0) {
                return Disabled("Managed by a system role — pm grant cannot change it")
            }
            return when (base) {
                PROTECTION_NORMAL -> Disabled(
                    "Normal permissions are granted automatically at install — " +
                        "there is nothing to grant or revoke"
                )
                PROTECTION_SIGNATURE -> Disabled(
                    "Signature permission — only apps signed with the same key can hold it"
                )
                PROTECTION_SIGNATURE_OR_SYSTEM -> Disabled(
                    "Signature permission — only system or platform-signed apps can hold it"
                )
                PROTECTION_INTERNAL -> Disabled(
                    "Internal platform permission — not grantable to apps"
                )
                else -> Disabled("Unknown protection level $base — not grantable")
            }
        }
    }
}
