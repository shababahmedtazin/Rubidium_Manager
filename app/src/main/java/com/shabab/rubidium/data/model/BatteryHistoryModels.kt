package com.shabab.rubidium.data.model

import kotlinx.coroutines.flow.Flow

/**
 * W9.3 — battery history models (moved out of the screen file so the
 * real repository compiles without the Compose UI).
 *
 * One [BatterySessionRecord] per charge/discharge session from the
 * W9.1 engine's Room tables. Nullable wear / peak-temp / screen-on
 * share mean "not measurable for this session" — the screen renders
 * "—" instead of inventing a number.
 */
enum class BatterySessionKind(val label: String) {
    CHARGE("Charge"),
    DISCHARGE("Discharge")
}

enum class BatteryHistoryFilter(val label: String) {
    ALL("All"),
    CHARGES("Charges"),
    DISCHARGES("Discharges")
}

data class BatterySessionRecord(
    val id: String,
    val kind: BatterySessionKind,
    val whenLabel: String,
    val fromPercent: Int,
    val toPercent: Int,
    val durationLabel: String,
    val avgWatts: Float?,
    val avgDrainPerHour: Float?,
    /** Hottest sample in the session, null when no sample had a temp. */
    val peakTempCelsius: Float?,
    /**
     * Capacity deficit this charge session implies, in % of design
     * (see [com.shabab.rubidium.data.real.battery.health.BatteryHealthEstimator.wearForSession]).
     * Null when the session is invalid or the design is unknown.
     */
    val estimatedWearPercent: Float?,
    val curvePoints: List<Float>,
    /** Screen-on share of the session window (%), null when unmeasurable. */
    val screenOnSharePercent: Float? = null
) {
    val spanSummary: String
        get() = "$fromPercent% to $toPercent%"

    val cappedCurvePoints: List<Float>
        get() = curvePoints.takeLast(120)
}

interface BatteryHistoryRepository {
    fun observeSessions(): Flow<ResourceState<List<BatterySessionRecord>>>
    suspend fun refresh()
}
