package com.shabab.rubidium

import com.shabab.rubidium.data.power.PermissionEligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.3 — permission-eligibility rules (AOSP grant gate). */
class PermissionEligibilityTest {

    private fun classify(level: Int) = PermissionEligibility.classify(level)

    @Test
    fun dangerousIsEligible() {
        assertEquals(
            PermissionEligibility.Eligible,
            classify(PermissionEligibility.PROTECTION_DANGEROUS)
        )
    }

    @Test
    fun dangerousWithRuntimeOnlyFlagStillEligible() {
        // The flag is irrelevant once the base is dangerous.
        val level = PermissionEligibility.PROTECTION_DANGEROUS or
            PermissionEligibility.PROTECTION_FLAG_RUNTIME_ONLY
        assertEquals(PermissionEligibility.Eligible, classify(level))
    }

    @Test
    fun dangerousWithAppOpFlagStillEligible() {
        // The framework grant gate passes on isRuntime(); the app-op
        // additionally gates access at runtime, it does not block grant.
        val level = PermissionEligibility.PROTECTION_DANGEROUS or
            PermissionEligibility.PROTECTION_FLAG_APPOP
        assertEquals(PermissionEligibility.Eligible, classify(level))
    }

    @Test
    fun normalIsDisabled() {
        val result = classify(PermissionEligibility.PROTECTION_NORMAL)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("automatically"))
    }

    @Test
    fun runtimeOnlyFlagDoesNotMakeNormalGrantable() {
        // The prompt's "flagged-changeable" does NOT mean RUNTIME_ONLY:
        // AOSP isRuntime() looks only at the base. Pinned.
        val level = PermissionEligibility.PROTECTION_NORMAL or
            PermissionEligibility.PROTECTION_FLAG_RUNTIME_ONLY
        val result = classify(level)
        assertTrue(result is PermissionEligibility.Disabled)
    }

    @Test
    fun signatureIsDisabled() {
        val result = classify(PermissionEligibility.PROTECTION_SIGNATURE)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("Signature"))
    }

    @Test
    fun signatureOrSystemAndInternalDisabled() {
        assertTrue(
            classify(PermissionEligibility.PROTECTION_SIGNATURE_OR_SYSTEM)
                is PermissionEligibility.Disabled
        )
        assertTrue(
            classify(PermissionEligibility.PROTECTION_INTERNAL)
                is PermissionEligibility.Disabled
        )
    }

    @Test
    fun unknownBaseDisabled() {
        val result = classify(9)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("Unknown"))
    }

    @Test
    fun appOpPermissionRoutedToAppOpsSection() {
        // SYSTEM_ALERT_WINDOW-like: signature | appop.
        val level = PermissionEligibility.PROTECTION_SIGNATURE or
            PermissionEligibility.PROTECTION_FLAG_APPOP
        val result = classify(level)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("AppOps"))
    }

    @Test
    fun appOpBeatsDevelopmentFlag() {
        // A permission carrying both flags is AppOps-managed: the
        // app-op mode is the effective gate, not the pm grant.
        val level = PermissionEligibility.PROTECTION_SIGNATURE or
            PermissionEligibility.PROTECTION_FLAG_APPOP or
            PermissionEligibility.PROTECTION_FLAG_DEVELOPMENT
        val result = classify(level)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("AppOps"))
    }

    @Test
    fun developmentFlagIsEligible() {
        // WRITE_SECURE_SETTINGS-like: signature | privileged | development.
        // (PRIVILEGED = 0x10; not a constant here, inlined as AOSP does.)
        val level = PermissionEligibility.PROTECTION_SIGNATURE or 0x10 or
            PermissionEligibility.PROTECTION_FLAG_DEVELOPMENT
        assertEquals(PermissionEligibility.Eligible, classify(level))
    }

    @Test
    fun roleFlagIsDisabled() {
        val level = PermissionEligibility.PROTECTION_NORMAL or
            PermissionEligibility.PROTECTION_FLAG_ROLE
        val result = classify(level)
        assertTrue(result is PermissionEligibility.Disabled)
        assertTrue((result as PermissionEligibility.Disabled).reason.contains("role"))
    }
}
