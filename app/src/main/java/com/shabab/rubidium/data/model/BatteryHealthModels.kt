package com.shabab.rubidium.data.model

import kotlinx.coroutines.flow.Flow

/**
 * W9.3 — battery health models (moved out of the screen file so the
 * real repository compiles without the Compose UI).
 *
 * Nullable [healthPercent] / [estimatedCapacityMah] / [designCapacityMah]
 * / [chargeCycles] / [lastSessionWearPercent] mean "unknown" — the
 * screen renders the waiting note or "—" instead of inventing a number.
 * [reportedByAndroid] is true only when the OS-reported state of health
 * (API 34) is the source; everything else is labelled "Estimated".
 */
enum class BatteryHealthVerdict(val label: String) {
    GOOD("Good"),
    FAIR("Fair"),
    REPLACE_SOON("Replace soon")
}

data class BatteryChargeBandWear(
    val rangeLabel: String,
    val multiplierLabel: String,
    val relativeWear: Float,
    val isHighWear: Boolean
)

data class BatteryHealthSnapshot(
    val healthPercent: Int?,
    val verdict: BatteryHealthVerdict?,
    val estimatedCapacityMah: Int?,
    val designCapacityMah: Int?,
    val chargeCycles: Int?,
    val lastSessionWearPercent: Float?,
    val lastSessionSpanLabel: String,
    val remainingChargesForStable: Int,
    val minChargeSpanPercent: Int,
    val wearByChargeBand: List<BatteryChargeBandWear>,
    /** True only for the OS-reported state of health (API 34). */
    val reportedByAndroid: Boolean = false
)

interface BatteryHealthRepository {
    fun observeBatteryHealth(): Flow<ResourceState<BatteryHealthSnapshot>>
    suspend fun refresh()
}
