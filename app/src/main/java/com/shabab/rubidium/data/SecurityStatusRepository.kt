package com.shabab.rubidium.data

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * W2.4 — the inputs behind the Home Security glance tile.
 *
 * patchAgeDays is -1 when the patch string is missing or unparseable —
 * never a guessed number (the tile used to default to 60 days, which
 * was invented). bootloaderLocked is null when neither
 * ro.boot.flash.locked nor ro.boot.verifiedbootstate says anything.
 */
data class SecurityStatus(
    val patchAgeDays: Long,
    val patchDate: String,
    val bootloaderLocked: Boolean?,
    val developerOptionsOn: Boolean,
    val usbDebuggingOn: Boolean
)

interface SecurityStatusRepository {
    /** Emits on a 1 s poll while collected, so toggling USB debugging flips the tile within seconds of returning. */
    fun observeSecurityStatus(): Flow<SecurityStatus>
}

object SecurityStatusMath {

    /** Pure — unit-tested. Unparseable / missing patch → -1, never a guess. */
    fun computePatchAgeDays(patch: String, today: LocalDate = LocalDate.now()): Long {
        val clean = patch.trim()
        if (clean.isEmpty() || clean.equals("Unavailable", ignoreCase = true) || clean == "—") {
            return -1L
        }
        val parsed = runCatching { LocalDate.parse(clean) }.getOrNull() ?: return -1L
        return ChronoUnit.DAYS.between(parsed, today).coerceAtLeast(0L)
    }

    /**
     * Pure — unit-tested. Same source of truth as the W2.1 bootloader
     * mapping (SystemSnapshotReader.mapBootloaderState), reduced to a
     * Boolean: green/yellow → locked, orange → unlocked, red → the
     * flash.locked flag decides, no props at all → null (unknown).
     */
    fun isBootloaderLocked(flashLocked: String?, verifiedBootState: String?): Boolean? {
        val locked = flashLocked?.trim() == "1"
        val unlocked = flashLocked?.trim() == "0"
        return when (verifiedBootState?.trim()?.lowercase(Locale.US)) {
            "green", "yellow" -> true
            "orange" -> false
            "red" -> when {
                locked -> true
                unlocked -> false
                else -> null
            }
            else -> when {
                locked -> true
                unlocked -> false
                else -> null
            }
        }
    }
}
