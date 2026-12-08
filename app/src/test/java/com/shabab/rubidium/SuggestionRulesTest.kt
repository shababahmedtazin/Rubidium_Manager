package com.shabab.rubidium

import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.domain.home.SuggestionRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.5 — SuggestionRules with nullable inputs: a null source skips its
 * rule instead of firing on an invented number. Run on the PC via
 * Gradle, or on this VM via ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class SuggestionRulesTest {

    private val now = 1_760_000_000_000L

    /** Every field null except the checkup: only the never-checked rule fires. */
    @Test
    fun `null sources skip their rules`() {
        val result = SuggestionRules.evaluate(SuggestionInputs.noData(now))
        assertEquals(listOf("last_checkup_overdue"), result.map { it.id })
        assertEquals("No checkup recorded yet", result.first().reason)
    }

    @Test
    fun `allClear yields no suggestions`() {
        assertTrue(SuggestionRules.evaluate(SuggestionInputs.allClear(now)).isEmpty())
    }

    @Test
    fun `null storage skips storage rule but real hot phone still fires`() {
        val inputs = SuggestionInputs.allClear(now).copy(
            storageUsedPercent = null,
            storageFreeGb = null,
            cpuTempC = 52f,
            isHotPhone = true
        )
        assertEquals(listOf("hot_phone"), SuggestionRules.evaluate(inputs).map { it.id })
    }

    @Test
    fun `null battery health skips health rule`() {
        val inputs = SuggestionInputs.allClear(now).copy(batteryHealthPercent = null)
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
    }

    @Test
    fun `battery health 79 fires, 80 does not`() {
        val low = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(batteryHealthPercent = 79)
        )
        assertEquals(listOf("battery_health_under_80"), low.map { it.id })
        assertTrue(
            SuggestionRules.evaluate(
                SuggestionInputs.allClear(now).copy(batteryHealthPercent = 80)
            ).isEmpty()
        )
    }

    @Test
    fun `null idle drain skips drain rule, real 4 percent per hour fires`() {
        val inputs = SuggestionInputs.allClear(now).copy(idleDrainPercentPerHour = null)
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
        val draining = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(idleDrainPercentPerHour = 4.0f)
        )
        assertEquals(listOf("idle_battery_drain"), draining.map { it.id })
    }

    @Test
    fun `null usb debugging skips rule, true fires`() {
        val inputs = SuggestionInputs.allClear(now).copy(usbDebuggingOn = null)
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
        val on = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(usbDebuggingOn = true)
        )
        assertEquals(listOf("usb_debugging_on"), on.map { it.id })
    }

    @Test
    fun `null patch age skips rule, 120 days fires`() {
        assertTrue(
            SuggestionRules.evaluate(
                SuggestionInputs.allClear(now).copy(securityPatchAgeDays = null)
            ).isEmpty()
        )
        val old = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(securityPatchAgeDays = 120)
        )
        assertEquals(listOf("patch_over_90d"), old.map { it.id })
    }

    @Test
    fun `null checkup means never checked and fires with the never reason`() {
        val result = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(daysSinceLastCheckup = null)
        )
        assertEquals(listOf("last_checkup_overdue"), result.map { it.id })
        assertEquals("No checkup recorded yet", result.first().reason)
    }

    @Test
    fun `checkup 14 days is fine, 15 fires`() {
        assertTrue(
            SuggestionRules.evaluate(
                SuggestionInputs.allClear(now).copy(daysSinceLastCheckup = 14)
            ).isEmpty()
        )
        assertEquals(
            listOf("last_checkup_overdue"),
            SuggestionRules.evaluate(
                SuggestionInputs.allClear(now).copy(daysSinceLastCheckup = 15)
            ).map { it.id }
        )
    }

    @Test
    fun `null sideload and access counts skip, real counts fire`() {
        val inputs = SuggestionInputs.allClear(now).copy(
            recentSideloadedAppsCount = null,
            newSpecialAccessServicesCount = null
        )
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
        val flagged = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(
                recentSideloadedAppsCount = 2,
                newSpecialAccessServicesCount = 1
            )
        )
        assertEquals(
            listOf("new_special_access", "recent_sideloaded_apps"),
            flagged.map { it.id }
        )
    }

    @Test
    fun `null charging skips charging rule, null unused skips reclaim rule`() {
        val inputs = SuggestionInputs.allClear(now).copy(
            isChargingDetected = null,
            chargerWatts = null,
            largeUnusedAppsCount = null,
            largeUnusedAppsGb = null,
            missingPermissionsCount = null
        )
        assertTrue(SuggestionRules.evaluate(inputs).isEmpty())
        val charging = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(isChargingDetected = true, chargerWatts = null)
        )
        assertEquals(listOf("charging_detected"), charging.map { it.id })
        assertTrue(charging.first().reason.contains("0.0 W"))
    }

    @Test
    fun `snoozed rule is hidden until its snooze expires`() {
        val snoozed = SuggestionInputs.allClear(now).copy(
            usbDebuggingOn = true,
            snoozedUntilByRuleId = mapOf("usb_debugging_on" to now + 1_000L)
        )
        assertTrue(SuggestionRules.evaluate(snoozed).isEmpty())
        val expired = snoozed.copy(
            snoozedUntilByRuleId = mapOf("usb_debugging_on" to now - 1_000L)
        )
        assertEquals(
            listOf("usb_debugging_on"),
            SuggestionRules.evaluate(expired).map { it.id }
        )
    }

    @Test
    fun `at most three suggestions even when everything fires`() {
        val result = SuggestionRules.evaluate(SuggestionInputs.fakeDefault(now))
        assertTrue(result.size <= SuggestionRules.MAX_RETURNED_SUGGESTIONS)
    }

    @Test
    fun `why text carries the real trigger number`() {
        val result = SuggestionRules.evaluate(
            SuggestionInputs.allClear(now).copy(storageUsedPercent = 91f, storageFreeGb = 12.5f)
        )
        assertEquals(listOf("storage_over_85"), result.map { it.id })
        assertTrue(result.first().reason.contains("91%"))
        assertTrue(result.first().whyText.isNotBlank())
    }
}
