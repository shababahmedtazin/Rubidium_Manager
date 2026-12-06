package com.shabab.rubidium

import com.shabab.rubidium.data.power.DumpsysPackageFlagsParser
import com.shabab.rubidium.data.power.PermissionEligibility
import com.shabab.rubidium.data.power.PermissionFlagBits
import com.shabab.rubidium.data.power.PermissionFixedFlags
import com.shabab.rubidium.data.power.PermissionFlagsSource
import com.shabab.rubidium.data.power.PermissionGrantState
import com.shabab.rubidium.data.power.fixedFlagsFromInt
import com.shabab.rubidium.data.power.fixedFlagsFromNames
import com.shabab.rubidium.data.power.resolvePermissionGrantState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Power UI slice — Permission manager pure logic (W11.3):
 * [resolvePermissionGrantState] (static eligibility + runtime
 * fixed flags), the `FLAG_PERMISSION_*` bit interpretation
 * ([fixedFlagsFromInt] / [fixedFlagsFromNames] /
 * [PermissionFlagBits.resolve]), and the `dumpsys package`
 * runtime-permissions parser.
 *
 * The flag-bit literals themselves are fallback values (see
 * PermissionManagerRepository.kt for provenance); these tests pin
 * the *interpretation* against [PermissionFlagBits.FALLBACK], and
 * [PermissionFlagBits.resolve] against an injected lookup — they
 * cannot prove the literals match the device, which is exactly why
 * the repository resolves the bits reflectively at runtime.
 */
class PermissionManagerUiTest {

    private val noFlags = PermissionFixedFlags(source = PermissionFlagsSource.REFLECTION)
    private val eligible = PermissionEligibility.Eligible

    // ---- resolvePermissionGrantState ----

    @Test
    fun eligibleWithNoFixedFlagsIsChangeable() {
        assertEquals(
            PermissionGrantState.Changeable,
            resolvePermissionGrantState(eligible, noFlags)
        )
    }

    @Test
    fun systemFixedDisablesWithSystemReason() {
        assertEquals(
            PermissionGrantState.Disabled(
                "Fixed by the system — pm grant/revoke cannot change it"
            ),
            resolvePermissionGrantState(
                eligible, noFlags.copy(systemFixed = true)
            )
        )
    }

    @Test
    fun policyFixedDisablesWithPolicyReason() {
        assertEquals(
            PermissionGrantState.Disabled(
                "Fixed by device policy — pm grant/revoke cannot change it"
            ),
            resolvePermissionGrantState(
                eligible, noFlags.copy(policyFixed = true)
            )
        )
    }

    @Test
    fun hardRestrictedDisablesWithRestrictedReason() {
        assertEquals(
            PermissionGrantState.Disabled(
                "Hard-restricted — the platform only grants it to allow-listed apps"
            ),
            resolvePermissionGrantState(
                eligible, noFlags.copy(hardRestricted = true)
            )
        )
    }

    @Test
    fun hardDeniedDisablesWithDeniedReason() {
        assertEquals(
            PermissionGrantState.Disabled(
                "Hard-denied by the platform — it cannot be granted"
            ),
            resolvePermissionGrantState(
                eligible, noFlags.copy(hardDenied = true)
            )
        )
    }

    @Test
    fun systemFixedWinsOverPolicyFixed() {
        // Deterministic reason: first blocking flag in
        // system → policy → hard-restricted → hard-denied order.
        val result = resolvePermissionGrantState(
            eligible,
            noFlags.copy(systemFixed = true, policyFixed = true, hardRestricted = true)
        )
        assertTrue(result is PermissionGrantState.Disabled)
        assertTrue((result as PermissionGrantState.Disabled).reason.contains("system"))
    }

    @Test
    fun staticDisabledKeepsItsOwnReasonOverRuntimeFlags() {
        val static = PermissionEligibility.Disabled("Managed through AppOps")
        assertEquals(
            PermissionGrantState.Disabled("Managed through AppOps"),
            resolvePermissionGrantState(
                static, noFlags.copy(systemFixed = true)
            )
        )
    }

    @Test
    fun unknownFlagsSourceDoesNotDisable() {
        // Could not read the flags at all: governed by the static
        // half only (the UI says the check failed).
        assertEquals(
            PermissionGrantState.Changeable,
            resolvePermissionGrantState(
                eligible,
                PermissionFixedFlags(source = PermissionFlagsSource.UNKNOWN)
            )
        )
    }

    // ---- fixedFlagsFromInt (against FALLBACK bits) ----

    @Test
    fun intFlagsSystemFixedBit() {
        val flags = fixedFlagsFromInt(
            PermissionFlagBits.FALLBACK.systemFixed, PermissionFlagBits.FALLBACK
        )
        assertTrue(flags.systemFixed)
        assertFalse(flags.policyFixed)
        assertFalse(flags.hardRestricted)
        assertFalse(flags.hardDenied)
        assertEquals(PermissionFlagsSource.REFLECTION, flags.source)
    }

    @Test
    fun intFlagsPolicyFixedBit() {
        val flags = fixedFlagsFromInt(
            PermissionFlagBits.FALLBACK.policyFixed, PermissionFlagBits.FALLBACK
        )
        assertTrue(flags.policyFixed)
        assertFalse(flags.systemFixed)
    }

    @Test
    fun intFlagsHardRestrictedAndDeniedBits() {
        val flags = fixedFlagsFromInt(
            PermissionFlagBits.FALLBACK.hardRestricted or
                PermissionFlagBits.FALLBACK.hardDenied,
            PermissionFlagBits.FALLBACK
        )
        assertTrue(flags.hardRestricted)
        assertTrue(flags.hardDenied)
        assertFalse(flags.systemFixed)
    }

    @Test
    fun intFlagsZeroIsNotFixed() {
        val flags = fixedFlagsFromInt(0, PermissionFlagBits.FALLBACK)
        assertFalse(flags.anyFixed)
    }

    // ---- fixedFlagsFromNames (dumpsys flag names) ----

    @Test
    fun namesSystemFixed() {
        val flags = fixedFlagsFromNames(setOf("USER_SET", "SYSTEM_FIXED"))
        assertTrue(flags.systemFixed)
        assertFalse(flags.policyFixed)
        assertEquals(PermissionFlagsSource.DUMPSYS, flags.source)
    }

    @Test
    fun namesPolicyAndHardRestricted() {
        val flags = fixedFlagsFromNames(setOf("POLICY_FIXED", "HARD_RESTRICTED"))
        assertTrue(flags.policyFixed)
        assertTrue(flags.hardRestricted)
        assertFalse(flags.systemFixed)
    }

    @Test
    fun namesUnknownNamesAreIgnored() {
        val flags = fixedFlagsFromNames(setOf("USER_SET", "GRANTED_BY_DEFAULT"))
        assertFalse(flags.anyFixed)
    }

    @Test
    fun namesEmptySetIsNotFixed() {
        assertFalse(fixedFlagsFromNames(emptySet()).anyFixed)
    }

    // ---- PermissionFlagBits.resolve ----

    @Test
    fun resolveUsesLookupValuesWhenPresent() {
        val bits = PermissionFlagBits.resolve { name ->
            when (name) {
                "FLAG_PERMISSION_SYSTEM_FIXED" -> 64
                "FLAG_PERMISSION_POLICY_FIXED" -> 32
                else -> null
            }
        }
        assertEquals(64, bits.systemFixed)
        assertEquals(32, bits.policyFixed)
        assertEquals(PermissionFlagBits.FALLBACK.hardRestricted, bits.hardRestricted)
        assertEquals(PermissionFlagBits.FALLBACK.hardDenied, bits.hardDenied)
    }

    @Test
    fun resolveFallsBackToLiteralsWhenLookupFails() {
        val bits = PermissionFlagBits.resolve { null }
        assertEquals(PermissionFlagBits.FALLBACK, bits)
    }

    // ---- DumpsysPackageFlagsParser ----

    private val sampleDumpsys = """
        Packages:
          Package [com.example.app] (12345):
            versionCode=42
            runtime permissions:
              android.permission.CAMERA: granted=true, flags=[ USER_SET|SYSTEM_FIXED ]
              android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SET ]
              android.permission.ACCESS_FINE_LOCATION: granted=true
            install permissions:
              android.permission.INTERNET: granted=true
    """.trimIndent()

    @Test
    fun parsesRuntimePermissionsSection() {
        val parsed = DumpsysPackageFlagsParser.parseRuntimePermissionFlags(sampleDumpsys)
        assertEquals(
            setOf("USER_SET", "SYSTEM_FIXED"),
            parsed["android.permission.CAMERA"]
        )
        assertEquals(
            setOf("USER_SET"),
            parsed["android.permission.POST_NOTIFICATIONS"]
        )
        // No flags=[ ... ] part: empty set, still recorded.
        assertEquals(
            emptySet<String>(),
            parsed["android.permission.ACCESS_FINE_LOCATION"]
        )
        // The install-permissions section is not parsed.
        assertFalse(parsed.containsKey("android.permission.INTERNET"))
        assertEquals(3, parsed.size)
    }

    @Test
    fun missingSectionYieldsEmptyMap() {
        val parsed = DumpsysPackageFlagsParser.parseRuntimePermissionFlags(
            "Packages:\n  Package [com.example.app] (1):\n    no permissions here\n"
        )
        assertTrue(parsed.isEmpty())
    }

    @Test
    fun garbageLineEndsTheSection() {
        val output = """
            runtime permissions:
              android.permission.CAMERA: granted=true, flags=[ USER_SET ]
            some unexpected line
              android.permission.MICROPHONE: granted=true, flags=[ USER_SET ]
        """.trimIndent()
        val parsed = DumpsysPackageFlagsParser.parseRuntimePermissionFlags(output)
        assertEquals(1, parsed.size)
        assertTrue(parsed.containsKey("android.permission.CAMERA"))
        assertFalse(parsed.containsKey("android.permission.MICROPHONE"))
    }

    @Test
    fun flagNamesWithSpacesAreTrimmed() {
        val output = """
            runtime permissions:
              android.permission.CAMERA: granted=true, flags=[ USER_SET | POLICY_FIXED ]
        """.trimIndent()
        val parsed = DumpsysPackageFlagsParser.parseRuntimePermissionFlags(output)
        assertEquals(
            setOf("USER_SET", "POLICY_FIXED"),
            parsed["android.permission.CAMERA"]
        )
    }

    @Test
    fun emptyOutputYieldsEmptyMap() {
        assertTrue(
            DumpsysPackageFlagsParser.parseRuntimePermissionFlags("").isEmpty()
        )
    }
}
