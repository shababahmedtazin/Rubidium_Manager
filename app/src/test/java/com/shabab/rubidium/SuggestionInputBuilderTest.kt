package com.shabab.rubidium

import com.shabab.rubidium.domain.home.RawSuggestionSources
import com.shabab.rubidium.domain.home.SuggestionRules
import com.shabab.rubidium.domain.home.buildSuggestionInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.5 — RealSuggestionInputs mapping (pure builder): gathered raw
 * values become rule inputs, with nulls passed through so the rules
 * skip them. The Android-bound gathering itself is thin and verified
 * by the kotlinc data check + on-device checks. Run on the PC via
 * Gradle, or on this VM via ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class SuggestionInputBuilderTest {

    private val now = 1_760_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    @Test
    fun `days since checkup is whole days, never negative`() {
        val threeDays = buildSuggestionInputs(
            RawSuggestionSources(lastCheckupAtMillis = now - 3 * day - 1_000L), now
        )
        assertEquals(3, threeDays.daysSinceLastCheckup)
        val future = buildSuggestionInputs(
            RawSuggestionSources(lastCheckupAtMillis = now + day), now
        )
        assertEquals(0, future.daysSinceLastCheckup)
    }

    @Test
    fun `null last checkup stays null and the rule fires as never checked`() {
        val inputs = buildSuggestionInputs(RawSuggestionSources(), now)
        assertNull(inputs.daysSinceLastCheckup)
        assertEquals(
            listOf("last_checkup_overdue"),
            SuggestionRules.evaluate(inputs).map { it.id }
        )
    }

    @Test
    fun `recent checkup maps to a quiet inputs set`() {
        val inputs = buildSuggestionInputs(
            RawSuggestionSources(
                storageUsedPercent = 62f,
                storageFreeGb = 96f,
                maxTempC = 35f,
                thermalStatusHot = false,
                idleDrainPercentPerHour = 0.9f,
                lastCheckupAtMillis = now - 3 * day,
                patchAgeDays = 20,
                usbDebuggingOn = false,
                sideloadedLast7d = 0,
                newSpecialAccessCount = 0,
                batteryHealthPercent = 94,
                isCharging = false,
                unusedAppsCount = 0,
                unusedAppsGb = 0f,
                missingPermissionsCount = 0
            ),
            now
        )
        assertEquals(3, inputs.daysSinceLastCheckup)
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
    }

    @Test
    fun `nulls pass through for every source`() {
        val inputs = buildSuggestionInputs(RawSuggestionSources(), now)
        assertNull(inputs.storageUsedPercent)
        assertNull(inputs.storageFreeGb)
        assertNull(inputs.cpuTempC)
        assertNull(inputs.isHotPhone)
        assertNull(inputs.idleDrainPercentPerHour)
        assertNull(inputs.securityPatchAgeDays)
        assertNull(inputs.usbDebuggingOn)
        assertNull(inputs.recentSideloadedAppsCount)
        assertNull(inputs.newSpecialAccessServicesCount)
        assertNull(inputs.batteryHealthPercent)
        assertNull(inputs.isChargingDetected)
        assertNull(inputs.chargerWatts)
        assertNull(inputs.largeUnusedAppsCount)
        assertNull(inputs.largeUnusedAppsGb)
        assertNull(inputs.missingPermissionsCount)
    }

    @Test
    fun `storage 91 percent fires with the real free gigabytes`() {
        val inputs = buildSuggestionInputs(
            RawSuggestionSources(
                storageUsedPercent = 91f,
                storageFreeGb = 12.5f,
                lastCheckupAtMillis = now - day
            ),
            now
        )
        val result = SuggestionRules.evaluate(inputs)
        assertEquals(listOf("storage_over_85"), result.map { it.id })
        assertTrue(result.first().reason.contains("91%"))
        assertTrue(result.first().reason.contains("12.5"))
    }

    @Test
    fun `live signals carry now, checkup signal carries the run time`() {
        val runAt = now - 20 * day
        val inputs = buildSuggestionInputs(
            RawSuggestionSources(
                storageUsedPercent = 91f,
                storageFreeGb = 12f,
                lastCheckupAtMillis = runAt
            ),
            now
        )
        assertEquals(now, inputs.signalTimestampsMs["storage_over_85"])
        assertEquals(runAt, inputs.signalTimestampsMs["last_checkup_overdue"])
    }

    @Test
    fun `hot phone comes from severity or from temperature alone`() {
        val bySeverity = buildSuggestionInputs(
            RawSuggestionSources(
                maxTempC = 39f,
                thermalStatusHot = true,
                lastCheckupAtMillis = now - day
            ),
            now
        )
        assertEquals(listOf("hot_phone"), SuggestionRules.evaluate(bySeverity).map { it.id })
        val byTemp = buildSuggestionInputs(
            RawSuggestionSources(
                maxTempC = 52f,
                thermalStatusHot = false,
                lastCheckupAtMillis = now - day
            ),
            now
        )
        assertEquals(listOf("hot_phone"), SuggestionRules.evaluate(byTemp).map { it.id })
    }

    @Test
    fun `usb debugging on fires, snoozes pass through to the inputs`() {
        val snoozes = mapOf("usb_debugging_on" to now + 60_000L)
        val inputs = buildSuggestionInputs(
            RawSuggestionSources(
                usbDebuggingOn = true,
                lastCheckupAtMillis = now - day
            ),
            now,
            snoozes
        )
        assertEquals(snoozes, inputs.snoozedUntilByRuleId)
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
    }
}
