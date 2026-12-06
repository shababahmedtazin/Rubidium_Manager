package com.shabab.rubidium

import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.real.work.WorkSchedulePolicy
import com.shabab.rubidium.data.real.work.WorkSchedulePolicy.AutoCleanDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.6 — schedule policy: frequency → period, the storage threshold
 * gate, the 24 h grace rule, and the ensureAll idempotence contract
 * (same config → same decision, every time).
 */
class WorkSchedulePolicyTest {

    @Test
    fun `frequency maps to period days`() {
        assertEquals(1L, WorkSchedulePolicy.autoCleanPeriodDays(AutoCleanFrequency.DAILY))
        assertEquals(7L, WorkSchedulePolicy.autoCleanPeriodDays(AutoCleanFrequency.WEEKLY))
        assertEquals(30L, WorkSchedulePolicy.autoCleanPeriodDays(AutoCleanFrequency.MONTHLY))
    }

    @Test
    fun `used percent from totals`() {
        assertEquals(85, WorkSchedulePolicy.usedPercent(1000L, 150L))
        assertEquals(0, WorkSchedulePolicy.usedPercent(1000L, 1000L))
        assertEquals(100, WorkSchedulePolicy.usedPercent(1000L, 0L))
        // Free larger than total (stale read) clamps, never goes negative.
        assertEquals(0, WorkSchedulePolicy.usedPercent(1000L, 1500L))
        // Unreadable totals -> null, never a guessed percentage.
        assertEquals(null, WorkSchedulePolicy.usedPercent(0L, 0L))
        assertEquals(null, WorkSchedulePolicy.usedPercent(-1L, 0L))
    }

    @Test
    fun `threshold gate runs at or above the threshold only`() {
        assertTrue(WorkSchedulePolicy.shouldAutoClean(85, 85))
        assertTrue(WorkSchedulePolicy.shouldAutoClean(91, 85))
        assertFalse(WorkSchedulePolicy.shouldAutoClean(84, 85))
        assertFalse(WorkSchedulePolicy.shouldAutoClean(0, 85))
        // Unreadable totals never run.
        assertFalse(WorkSchedulePolicy.shouldAutoClean(null, 85))
    }

    @Test
    fun `threshold is clamped to the 1 to 99 range`() {
        assertTrue(WorkSchedulePolicy.shouldAutoClean(99, 500))
        assertFalse(WorkSchedulePolicy.shouldAutoClean(0, -10))
    }

    @Test
    fun `disabled auto-clean cancels the work`() {
        val decision = WorkSchedulePolicy.autoCleanDecision(
            AutoCleanConfig(enabled = false, frequency = AutoCleanFrequency.WEEKLY, thresholdPercent = 85)
        )
        assertEquals(AutoCleanDecision.Cancel, decision)
    }

    @Test
    fun `enabled auto-clean schedules with the frequency period`() {
        assertEquals(
            AutoCleanDecision.Schedule(1L),
            WorkSchedulePolicy.autoCleanDecision(
                AutoCleanConfig(enabled = true, frequency = AutoCleanFrequency.DAILY, thresholdPercent = 85)
            )
        )
        assertEquals(
            AutoCleanDecision.Schedule(7L),
            WorkSchedulePolicy.autoCleanDecision(
                AutoCleanConfig(enabled = true, frequency = AutoCleanFrequency.WEEKLY, thresholdPercent = 85)
            )
        )
        assertEquals(
            AutoCleanDecision.Schedule(30L),
            WorkSchedulePolicy.autoCleanDecision(
                AutoCleanConfig(enabled = true, frequency = AutoCleanFrequency.MONTHLY, thresholdPercent = 85)
            )
        )
    }

    @Test
    fun `same config gives the same decision on repeated calls (ensureAll idempotence)`() {
        val config = AutoCleanConfig(enabled = true, frequency = AutoCleanFrequency.WEEKLY, thresholdPercent = 85)
        val first = WorkSchedulePolicy.autoCleanDecision(config)
        val second = WorkSchedulePolicy.autoCleanDecision(config)
        val third = WorkSchedulePolicy.autoCleanDecision(config)
        assertEquals(first, second)
        assertEquals(second, third)
        val off = AutoCleanConfig(enabled = false, frequency = AutoCleanFrequency.WEEKLY, thresholdPercent = 85)
        assertEquals(AutoCleanDecision.Cancel, WorkSchedulePolicy.autoCleanDecision(off))
        assertEquals(AutoCleanDecision.Cancel, WorkSchedulePolicy.autoCleanDecision(off))
    }

    @Test
    fun `grace purge is due only for auto-clean entries past 24 h`() {
        val now = 1_769_000_000_000L
        val purgeAt = now - 1L
        assertTrue(WorkSchedulePolicy.isGracePurgeDue(true, purgeAt, now))
        assertTrue(WorkSchedulePolicy.isGracePurgeDue(true, purgeAt, purgeAt))
        // Not yet due.
        assertFalse(WorkSchedulePolicy.isGracePurgeDue(true, now + 1000L, now))
        // Manual cleans are never due here (the repo sweep owns them).
        assertFalse(WorkSchedulePolicy.isGracePurgeDue(false, purgeAt, now))
    }

    @Test
    fun `grace is exactly 24 h`() {
        assertEquals(24L * 60L * 60L * 1000L, WorkSchedulePolicy.AUTO_CLEAN_GRACE_MS)
    }
}
