package com.shabab.rubidium.data.real.work

import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.model.BackupFrequency

/**
 * W9.6 — the pure scheduling policy behind [WorkScheduler].
 *
 * Everything here is a pure function of (config, storage totals, clock)
 * so the schedule decisions are unit-testable without WorkManager:
 * frequency → period, the storage threshold gate, and the 24 h grace
 * rule for auto-clean purges. [WorkScheduler] only translates these
 * decisions into WorkManager calls (`ExistingPeriodicWorkPolicy.UPDATE`
 * makes re-asserting the same decision idempotent).
 */
object WorkSchedulePolicy {

    /** Periodic-work interval in days for an auto-clean frequency. */
    fun autoCleanPeriodDays(frequency: AutoCleanFrequency): Long = when (frequency) {
        AutoCleanFrequency.DAILY -> 1L
        AutoCleanFrequency.WEEKLY -> 7L
        AutoCleanFrequency.MONTHLY -> 30L
    }

    /**
     * Storage used % from a totals read, or null when the totals are
     * unreadable (total ≤ 0 — never a guessed percentage).
     */
    fun usedPercent(totalBytes: Long, freeBytes: Long): Int? {
        if (totalBytes <= 0L) return null
        val used = (totalBytes - freeBytes).coerceIn(0L, totalBytes)
        return ((used * 100L) / totalBytes).toInt()
    }

    /** The threshold gate: auto-clean runs only at or above the threshold. */
    fun shouldAutoClean(usedPercent: Int?, thresholdPercent: Int): Boolean {
        if (usedPercent == null) return false
        return usedPercent >= thresholdPercent.coerceIn(1, 99)
    }

    /** What `ensureAll` / the config-change hook does for auto-clean. */
    sealed interface AutoCleanDecision {
        /** Enqueue (or re-assert) unique periodic work with this period. */
        data class Schedule(val periodDays: Long) : AutoCleanDecision

        /** Cancel the unique work (auto-clean off). */
        data object Cancel : AutoCleanDecision
    }

    /** Same config → same decision, every time (the idempotence contract). */
    fun autoCleanDecision(config: AutoCleanConfig): AutoCleanDecision =
        if (!config.enabled) {
            AutoCleanDecision.Cancel
        } else {
            AutoCleanDecision.Schedule(autoCleanPeriodDays(config.frequency))
        }

    /**
     * True when an auto-clean grace trash (moved to trash, purge after
     * [AUTO_CLEAN_GRACE_MS]) may be permanently purged. Manual cleans'
     * pending purges are never due here — the repository's app-open sweep
     * owns their 10 s window, so a daily worker can never race an open
     * Undo window.
     */
    fun isGracePurgeDue(isAutoClean: Boolean, purgeAtMs: Long, nowMs: Long): Boolean =
        isAutoClean && nowMs >= purgeAtMs

    /** Auto-clean trash grace: 24 h (prompt rule). */
    const val AUTO_CLEAN_GRACE_MS: Long = 24L * 60L * 60L * 1000L

    // -- Auto-backup (W10.2) ---------------------------------------------------

    /** Periodic-work interval in days for an auto-backup frequency. */
    fun autoBackupPeriodDays(frequency: BackupFrequency): Long = when (frequency) {
        BackupFrequency.DAILY -> 1L
        BackupFrequency.WEEKLY -> 7L
        BackupFrequency.MONTHLY -> 30L
    }

    /** What `ensureAll` / the config-change hook does for auto-backup. */
    sealed interface AutoBackupDecision {
        /** Enqueue (or re-assert) unique periodic work with this period + constraints. */
        data class Schedule(
            val periodDays: Long,
            val requireWifi: Boolean,
            val requireCharging: Boolean
        ) : AutoBackupDecision

        /** Cancel the unique work (auto-backup off). */
        data object Cancel : AutoBackupDecision
    }

    /** Same config → same decision, every time (the idempotence contract). */
    fun autoBackupDecision(schedule: AutoBackupSchedule): AutoBackupDecision =
        if (!schedule.enabled) {
            AutoBackupDecision.Cancel
        } else {
            AutoBackupDecision.Schedule(
                autoBackupPeriodDays(schedule.frequency),
                schedule.requireWifi,
                schedule.requireCharging
            )
        }
}
