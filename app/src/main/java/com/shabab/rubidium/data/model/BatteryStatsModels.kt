package com.shabab.rubidium.data.model

import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

const val ROUTE_BATTERY_STATS = "battery-stats"

enum class BatteryStatsWindow(val label: String) {
    SINCE_UNPLUGGED("Since unplugged"),
    SINCE_FULL_CHARGE("Since full charge"),
    SINCE_BOOT("Since boot")
}

data class BatteryHistorySample(
    val minuteOffsetFromStart: Int,
    val levelPercent: Float,
    val isScreenOn: Boolean
)

data class BatteryWindowStats(
    val window: BatteryStatsWindow,
    val activeDrainPerHour: Float,
    val idleDrainPerHour: Float,
    val screenOnMinutes: Int,
    val screenOffMinutes: Int,
    val awakeMinutes: Int,
    val deepSleepMinutes: Int,
    val heldAwakeMinutes: Int,
    val lastChargedAgoLabel: String,
    val lastChargeFromPercent: Int,
    val lastChargeToPercent: Int,
    val lastChargeSpeedWatts: Float,
    val overnightDrainPercent: Float,
    val overnightWindowHours: Int
) {
    val estimatedScreenOnTotalMinutes: Int
        get() = if (activeDrainPerHour > 0f) {
            ((100f / activeDrainPerHour) * 60f).roundToInt().coerceAtLeast(0)
        } else {
            0
        }

    val deepSleepPercentOfScreenOff: Int
        get() = if (screenOffMinutes > 0) {
            ((deepSleepMinutes * 100f) / screenOffMinutes).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

    val heldAwakePercentOfScreenOff: Float
        get() = if (screenOffMinutes > 0) {
            ((heldAwakeMinutes * 100f) / screenOffMinutes).coerceIn(0f, 100f)
        } else {
            0f
        }

    val isHeldAwakeHigh: Boolean
        get() = heldAwakePercentOfScreenOff > 15f

    val lastChargedSummary: String
        get() = "$lastChargedAgoLabel · $lastChargeFromPercent% to $lastChargeToPercent%"
}

data class BatteryStatsSnapshot(
    val currentLevelPercent: Int,
    val isCharging: Boolean,
    val statusSummary: String,
    val windows: Map<BatteryStatsWindow, BatteryWindowStats>,
    val history24h: List<BatteryHistorySample>
) {
    val cappedHistory24h: List<BatteryHistorySample>
        get() = history24h.takeLast(MAX_HISTORY_POINTS)

    companion object {
        const val MAX_HISTORY_POINTS = 120
    }
}

interface BatteryStatsRepository {
    fun observeBatteryStats(): Flow<ResourceState<BatteryStatsSnapshot>>
    suspend fun refresh()
}
