package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.BatteryHistorySample
import com.shabab.rubidium.data.model.BatteryStatsRepository
import com.shabab.rubidium.data.model.BatteryStatsSnapshot
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class FakeBatteryStatsRepository : BatteryStatsRepository {

    private val reloadTrigger = MutableStateFlow(0)

    override fun observeBatteryStats(): Flow<ResourceState<BatteryStatsSnapshot>> =
        reloadTrigger.asStateFlow().flatMapLatest {
            flow {
                emit(ResourceState.Loading)
                delay(240)
                emit(ResourceState.Success(buildFakeSnapshot()))
            }
        }

    override suspend fun refresh() {
        reloadTrigger.value += 1
    }

    private fun buildFakeSnapshot(): BatteryStatsSnapshot {
        val windows = mapOf(
            BatteryStatsWindow.SINCE_UNPLUGGED to BatteryWindowStats(
                window = BatteryStatsWindow.SINCE_UNPLUGGED,
                activeDrainPerHour = 15.0f,
                idleDrainPerHour = 1.4f,
                screenOnMinutes = 198,
                screenOffMinutes = 522,
                awakeMinutes = 292,
                deepSleepMinutes = 428,
                heldAwakeMinutes = 94,
                lastChargedAgoLabel = "5h ago",
                lastChargeFromPercent = 22,
                lastChargeToPercent = 100,
                lastChargeSpeedWatts = 24.5f,
                overnightDrainPercent = 4.2f,
                overnightWindowHours = 7
            ),
            BatteryStatsWindow.SINCE_FULL_CHARGE to BatteryWindowStats(
                window = BatteryStatsWindow.SINCE_FULL_CHARGE,
                activeDrainPerHour = 13.8f,
                idleDrainPerHour = 0.9f,
                screenOnMinutes = 254,
                screenOffMinutes = 610,
                awakeMinutes = 321,
                deepSleepMinutes = 543,
                heldAwakeMinutes = 67,
                lastChargedAgoLabel = "14h ago",
                lastChargeFromPercent = 18,
                lastChargeToPercent = 100,
                lastChargeSpeedWatts = 26.2f,
                overnightDrainPercent = 3.1f,
                overnightWindowHours = 7
            ),
            BatteryStatsWindow.SINCE_BOOT to BatteryWindowStats(
                window = BatteryStatsWindow.SINCE_BOOT,
                activeDrainPerHour = 14.4f,
                idleDrainPerHour = 1.2f,
                screenOnMinutes = 412,
                screenOffMinutes = 1090,
                awakeMinutes = 554,
                deepSleepMinutes = 948,
                heldAwakeMinutes = 142,
                lastChargedAgoLabel = "5h ago",
                lastChargeFromPercent = 22,
                lastChargeToPercent = 100,
                lastChargeSpeedWatts = 24.5f,
                overnightDrainPercent = 3.8f,
                overnightWindowHours = 7
            )
        )

        return BatteryStatsSnapshot(
            currentLevelPercent = 64,
            isCharging = false,
            statusSummary = "Discharging · 12h 00m off charger",
            windows = windows,
            history24h = buildFake24hHistory()
        )
    }

    /**
     * Generates 120 samples (12-minute buckets across 24 hours) showing:
     * - Evening discharge to 22%
     * - Overnight charge to 100% and 7h idle (~4.2% drain)
     * - Daytime screen-on bursts shaded on the curve down to 64%
     */
    private fun buildFake24hHistory(): List<BatteryHistorySample> {
        val totalSamples = BatteryStatsSnapshot.MAX_HISTORY_POINTS
        var level = 46f
        val samples = ArrayList<BatteryHistorySample>(totalSamples)

        for (i in 0 until totalSamples) {
            val minuteOffset = i * 12
            val screenOn = when (i) {
                in 2..7 -> true
                in 14..18 -> true
                in 62..67 -> true
                in 74..80 -> true
                in 90..97 -> true
                in 108..117 -> true
                else -> false
            }

            level = when {
                i < 22 -> (level - if (screenOn) 2.2f else 0.25f).coerceAtLeast(22f)
                i in 22..32 -> (level + 7.8f).coerceAtMost(100f)
                i in 33..60 -> (level - 0.15f).coerceAtLeast(95f)
                else -> (level - if (screenOn) 1.55f else 0.22f).coerceAtLeast(64f)
            }

            val rounded = ((level * 10f).roundToInt() / 10f).coerceIn(0f, 100f)
            samples.add(
                BatteryHistorySample(
                    minuteOffsetFromStart = minuteOffset,
                    levelPercent = rounded,
                    isScreenOn = screenOn
                )
            )
        }
        return samples.takeLast(BatteryStatsSnapshot.MAX_HISTORY_POINTS)
    }
}
