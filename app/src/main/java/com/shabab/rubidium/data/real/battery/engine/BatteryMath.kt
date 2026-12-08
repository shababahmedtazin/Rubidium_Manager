package com.shabab.rubidium.data.real.battery.engine

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * W9.1 — pure battery statistics math.
 *
 * Every formula the Battery statistics screen shows lives here, with no
 * Android dependency, so it is unit-testable on the JVM:
 *
 * - Active/idle drain (%/h) from screen-on/off intervals.
 * - Awake / deep sleep / held awake from uptime-vs-elapsed inside
 *   screen-off intervals (uptime counts time the CPU was awake;
 *   elapsed − uptime is time spent suspended).
 * - Overnight drain from the longest night-time screen-off interval.
 * - Largest-triangle downsampling of the 24 h chart to ≤120 points.
 * - Full-capacity EMA estimator (charge counter ÷ level fraction).
 * - Charge-power mean for "last charge speed".
 *
 * Honesty rules (from the W9.1 prompt, pinned by unit tests):
 * - Intervals shorter than 60 s are ignored everywhere.
 * - Negative drain (level rose while unplugged — gauge noise) is ignored
 *   in drain math; the interval still counts towards screen on/off time.
 * - Charging (plugged) intervals are excluded from drain math.
 * - "≈ 6h 40m screen-on" is 100 ÷ active drain; 0 when there is no
 *   active drain to divide by.
 * - Drain is labelled "Estimated" whenever any interval feeding it used
 *   the integer level instead of the charge counter.
 */
object BatteryMath {

    /** Intervals shorter than this are noise; ignored in every formula. */
    const val MIN_INTERVAL_MS = 60_000L

    /** A window needs at least this much data before it reports anything. */
    const val MIN_DATA_MS = 20 * 60 * 1000L

    /** Samples closer together than this are deduped (except screen/plug events). */
    const val SAMPLE_DEDUPE_MS = 5_000L

    /** Heartbeat sampling period while the monitor service is awake. */
    const val HEARTBEAT_MS = 5 * 60 * 1000L

    /** Raw samples are kept this long; intervals 90 days (see [SAMPLE_RETENTION_MS]). */
    const val SAMPLE_RETENTION_MS = 14L * 24 * 60 * 60 * 1000
    const val INTERVAL_RETENTION_MS = 90L * 24 * 60 * 60 * 1000

    /** Chart points stored per session and shown on the 24 h chart. */
    const val MAX_CHART_POINTS = 120

    /** "High" held-awake pill when awake is more than this share of screen-off. */
    const val HELD_AWAKE_HIGH_PERCENT = 15f

    /** A level this high at unplug counts as a full charge (prompt rule). */
    const val FULL_CHARGE_UNPLUG_LEVEL = 95

    /** Samples below this level cannot seed the capacity estimate (gauge noise). */
    const val CAPACITY_ESTIMATE_MIN_LEVEL = 20

    /** EMA smoothing for the full-capacity estimate (0.2 = slow, stable). */
    const val CAPACITY_EMA_ALPHA = 0.2f

    /** Night window for overnight drain, local time (prompt rule). */
    const val NIGHT_START_HOUR = 22
    const val NIGHT_END_HOUR = 9
}

/** Screen state of one closed interval (written by [BatteryStatsEngine]). */
enum class BatteryIntervalKind { SCREEN_ON, SCREEN_OFF }

/**
 * One closed interval. [dElapsedMs] is wall-clock length
 * (`endTsMs − startTsMs`); [dUptimeMs] is the `SystemClock.uptimeMillis()`
 * delta over the same span — uptime freezes while the phone is suspended,
 * so `dElapsedMs − dUptimeMs` is deep-sleep time.
 */
data class BatteryIntervalInput(
    val startTsMs: Long,
    val endTsMs: Long,
    val kind: BatteryIntervalKind,
    /** True while a charger was connected for (essentially) the whole interval. */
    val plugged: Boolean,
    /** Battery fraction 0..1 at the start (counter-based when [levelFromCounter]). */
    val startLevelFrac: Float,
    val endLevelFrac: Float,
    val dElapsedMs: Long,
    val dUptimeMs: Long,
    /** True when the fractions came from BATTERY_PROPERTY_CHARGE_COUNTER. */
    val levelFromCounter: Boolean
)

/** Result of [BatteryMath.computeWindowStats]. All durations in ms. */
data class BatteryWindowMath(
    val activeDrainPerHour: Float,
    val idleDrainPerHour: Float,
    val screenOnMs: Long,
    val screenOffMs: Long,
    val awakeMs: Long,
    val deepSleepMs: Long,
    val heldAwakeMs: Long,
    /** True when any interval feeding the drain rates used integer level. */
    val isEstimated: Boolean
) {
    /** "≈ 6h 40m screen-on" = 100 ÷ active drain, in minutes (0 = unknown). */
    val estimatedScreenOnTotalMinutes: Int
        get() = if (activeDrainPerHour > 0f) {
            ((100f / activeDrainPerHour) * 60f).toInt().coerceAtLeast(0)
        } else {
            0
        }

    val deepSleepPercentOfScreenOff: Int
        get() = if (screenOffMs > 0) {
            ((deepSleepMs * 100f) / screenOffMs).toInt().coerceIn(0, 100)
        } else {
            0
        }

    val heldAwakePercentOfScreenOff: Float
        get() = if (screenOffMs > 0) {
            ((heldAwakeMs * 100f) / screenOffMs).coerceIn(0f, 100f)
        } else {
            0f
        }

    val isHeldAwakeHigh: Boolean
        get() = heldAwakePercentOfScreenOff > BatteryMath.HELD_AWAKE_HIGH_PERCENT
}

/** Overnight drain: the longest night-time screen-off interval's drop. */
data class OvernightResult(
    /** Percentage points lost over the interval (≥ 0). */
    val dropPercent: Float,
    val durationMs: Long,
    /** drop ÷ duration, %/h (0 when the duration is 0). */
    val idleDrainPerHour: Float
)

/** One compact chart point (level fraction 0..1). */
data class ChartPoint(val timestampEpochMs: Long, val levelFrac: Float)

/** One charging sample for the "last charge speed" mean. */
data class ChargePowerSample(val currentUa: Int, val voltageMv: Int)

object BatteryMathOps {

    /** W9.5 — idle-drain suggestion window: last 6 h of intervals. */
    const val IDLE_DRAIN_WINDOW_HOURS = 6

    /** W9.5 — idle-drain suggestion gate: ≥ 2 h of in-window screen-off. */
    const val IDLE_DRAIN_MIN_SCREEN_OFF_MS = 2L * 60L * 60L * 1000L

    /**
     * Window stats from closed intervals.
     *
     * Drain math uses only unplugged intervals ≥ 60 s with a positive drop.
     * Screen on/off totals use every interval ≥ 60 s (charging time is
     * still screen time). Awake/deep-sleep use every screen-off interval
     * ≥ 60 s — a phone can deep-sleep while plugged in, and that time is
     * still sleep.
     */
    fun computeWindowStats(intervals: List<BatteryIntervalInput>): BatteryWindowMath {
        val usable = intervals.filter { it.endTsMs - it.startTsMs >= BatteryMath.MIN_INTERVAL_MS }
        var screenOnMs = 0L
        var screenOffMs = 0L
        var onDrop = 0f
        var onMs = 0L
        var offDrop = 0f
        var offMs = 0L
        var awakeMs = 0L
        var deepSleepMs = 0L
        var estimated = false
        for (interval in usable) {
            val durationMs = interval.endTsMs - interval.startTsMs
            val drop = interval.startLevelFrac - interval.endLevelFrac
            when (interval.kind) {
                BatteryIntervalKind.SCREEN_ON -> screenOnMs += durationMs
                BatteryIntervalKind.SCREEN_OFF -> {
                    screenOffMs += durationMs
                    val uptime = interval.dUptimeMs.coerceIn(0L, interval.dElapsedMs)
                    awakeMs += uptime
                    deepSleepMs += (interval.dElapsedMs - uptime).coerceAtLeast(0L)
                }
            }
            // Drain math: unplugged only, positive drop only.
            if (!interval.plugged && drop > 0f) {
                if (!interval.levelFromCounter) estimated = true
                when (interval.kind) {
                    BatteryIntervalKind.SCREEN_ON -> {
                        onDrop += drop
                        onMs += durationMs
                    }
                    BatteryIntervalKind.SCREEN_OFF -> {
                        offDrop += drop
                        offMs += durationMs
                    }
                }
            }
        }
        val activeDrain = if (onMs > 0) onDrop * 3_600_000f / onMs * 100f else 0f
        val idleDrain = if (offMs > 0) offDrop * 3_600_000f / offMs * 100f else 0f
        return BatteryWindowMath(
            activeDrainPerHour = activeDrain,
            idleDrainPerHour = idleDrain,
            screenOnMs = screenOnMs,
            screenOffMs = screenOffMs,
            awakeMs = awakeMs,
            deepSleepMs = deepSleepMs,
            // Held awake = screen-off time that is not deep sleep = awake.
            heldAwakeMs = awakeMs,
            isEstimated = estimated
        )
    }

    /**
     * W9.5 — idle drain from the last [windowMs] of screen-off data.
     *
     * Only intervals fully inside the window count: an interval that
     * straddles the window edge would otherwise lend its whole level
     * drop to a clipped duration. The gate is therefore conservative —
     * a phone that just crossed the window edge can read null until a
     * full in-window interval closes. Returns null when the in-window
     * screen-off time is below [minScreenOffMs] (the W9.5 prompt's 2 h
     * rule) or when there is no positive unplugged drop to divide by.
     * Drain math itself is [computeWindowStats] (unplugged, ≥ 60 s,
     * positive drop only), so this stays consistent with the Battery
     * statistics screen.
     */
    fun idleDrainFromIntervals(
        intervals: List<BatteryIntervalInput>,
        windowStartMs: Long,
        minScreenOffMs: Long = IDLE_DRAIN_MIN_SCREEN_OFF_MS
    ): Float? {
        val inWindow = intervals.filter { it.startTsMs >= windowStartMs }
        val math = computeWindowStats(inWindow)
        if (math.screenOffMs < minScreenOffMs) return null
        val drain = math.idleDrainPerHour
        return if (drain > 0f) drain else null
    }

    /**
     * Overnight drain: the longest unplugged SCREEN_OFF interval (≥ 60 s)
     * whose local start hour is 22:00–08:59. Returns null when there is no
     * such interval. The drop is the interval's own level drop, so a
     * charge that started mid-night cannot inflate it.
     */
    fun overnightDrain(
        intervals: List<BatteryIntervalInput>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): OvernightResult? {
        val candidates = intervals.filter { interval ->
            interval.kind == BatteryIntervalKind.SCREEN_OFF &&
                !interval.plugged &&
                interval.endTsMs - interval.startTsMs >= BatteryMath.MIN_INTERVAL_MS
        }.mapNotNull { interval ->
            val startHour = Instant.ofEpochMilli(interval.startTsMs)
                .atZone(zoneId).hour
            val isNight = startHour >= BatteryMath.NIGHT_START_HOUR ||
                startHour < BatteryMath.NIGHT_END_HOUR
            if (!isNight) null else interval
        }
        val longest = candidates.maxByOrNull { it.endTsMs - it.startTsMs } ?: return null
        val durationMs = longest.endTsMs - longest.startTsMs
        val drop = ((longest.startLevelFrac - longest.endLevelFrac) * 100f)
            .coerceAtLeast(0f)
        val hours = durationMs / 3_600_000f
        return OvernightResult(
            dropPercent = drop,
            durationMs = durationMs,
            idleDrainPerHour = if (hours > 0f) drop / hours else 0f
        )
    }

    /**
     * Largest-triangle-three-buckets downsampling to at most [maxPoints].
     * First and last points are always kept, so the curve's endpoints never
     * move. Returns the input unchanged (sorted by time) when it already
     * fits.
     */
    fun downsample(points: List<ChartPoint>, maxPoints: Int = BatteryMath.MAX_CHART_POINTS): List<ChartPoint> {
        val sorted = points.sortedBy { it.timestampEpochMs }
        if (sorted.size <= maxPoints || maxPoints < 3) return sorted.take(maxPoints)
        val bucketSize = (sorted.size - 2).toDouble() / (maxPoints - 2)
        val sampled = ArrayList<ChartPoint>(maxPoints)
        sampled.add(sorted.first())
        var a = 0 // index of the last selected point
        for (i in 0 until maxPoints - 2) {
            val bucketStart = (1 + (i * bucketSize)).toInt()
            val bucketEnd = minOf((1 + ((i + 1) * bucketSize)).toInt(), sorted.size - 1)
            // Average of the NEXT bucket = the triangle's third vertex.
            val nextStart = (1 + ((i + 1) * bucketSize)).toInt()
            val nextEnd = minOf((1 + ((i + 2) * bucketSize)).toInt(), sorted.size)
            var avgX = 0.0
            var avgY = 0.0
            var count = 0
            for (j in nextStart until nextEnd) {
                avgX += sorted[j].timestampEpochMs.toDouble()
                avgY += sorted[j].levelFrac.toDouble()
                count++
            }
            if (count == 0) {
                avgX = sorted.last().timestampEpochMs.toDouble()
                avgY = sorted.last().levelFrac.toDouble()
            } else {
                avgX /= count
                avgY /= count
            }
            val ax = sorted[a].timestampEpochMs.toDouble()
            val ay = sorted[a].levelFrac.toDouble()
            var bestArea = -1.0
            var bestIdx = bucketStart
            for (j in bucketStart until bucketEnd) {
                val area = abs(
                    (ax - avgX) * (sorted[j].levelFrac - ay) -
                        (ax - sorted[j].timestampEpochMs.toDouble()) * (avgY - ay)
                )
                if (area > bestArea) {
                    bestArea = area
                    bestIdx = j
                }
            }
            sampled.add(sorted[bestIdx])
            a = bestIdx
        }
        sampled.add(sorted.last())
        return sampled
    }

    /**
     * Charge-counter sign sentinel: `BatteryManager.getIntProperty`
     * returns `Int.MIN_VALUE` when the property is unsupported — that is
     * "unknown", never a current of −2 A.
     */
    fun normalizeCurrentUa(rawUa: Int?): Int? = rawUa?.takeIf { it != Int.MIN_VALUE }

    /** Same sentinel rule for `getLongProperty` (`Long.MIN_VALUE`). */
    fun normalizeCurrentUa(rawUa: Long?): Long? = rawUa?.takeIf { it != Long.MIN_VALUE }

    /** Charge counter is valid only when the gauge reports a positive value. */
    fun isChargeCounterValid(chargeCounterUah: Int?): Boolean =
        chargeCounterUah != null && chargeCounterUah > 0

    /**
     * Mean charging power (W) over charging samples: mean(|current| ×
     * voltage). Returns null when no sample has both a current and a
     * positive voltage.
     */
    fun meanChargePowerWatts(samples: List<ChargePowerSample>): Float? {
        val powers = samples.mapNotNull { sample ->
            if (sample.voltageMv <= 0) null
            else abs(sample.currentUa) / 1_000_000f * (sample.voltageMv / 1000f)
        }
        if (powers.isEmpty()) return null
        return powers.average().toFloat()
    }

    /** Level 100 while plugged sets the SINCE_FULL baseline. */
    fun isFullChargeWhilePlugged(levelPercent: Int, plugged: Boolean): Boolean =
        plugged && levelPercent >= 100

    /** Unplugging at ≥ 95% also sets SINCE_FULL (whichever comes first). */
    fun isUnplugAtHighLevel(levelPercent: Int): Boolean =
        levelPercent >= BatteryMath.FULL_CHARGE_UNPLUG_LEVEL

    /**
     * Encodes compact chart points for a session row: `ts:frac;ts:frac`.
     * Level fractions round-trip through `Float.toString`/`toFloatOrNull`.
     */
    fun encodeChartPoints(points: List<ChartPoint>): String =
        points.joinToString(";") { "${it.timestampEpochMs}:${it.levelFrac}" }

    fun decodeChartPoints(encoded: String): List<ChartPoint> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { part ->
            val split = part.split(":")
            if (split.size != 2) return@mapNotNull null
            val ts = split[0].toLongOrNull() ?: return@mapNotNull null
            val frac = split[1].toFloatOrNull() ?: return@mapNotNull null
            ChartPoint(ts, frac)
        }
    }
}

/**
 * Moving estimate of the full-charge counter (µAh).
 *
 * `levelFrac = chargeCounter / estFullCounter` when the gauge reports a
 * charge counter; the estimate is an EMA of `chargeCounter ÷ (level/100)`
 * over samples with level ≥ 20 (below that the division amplifies gauge
 * noise). Below 20%, or with no/invalid counter, callers fall back to the
 * integer level and label the drain "Estimated".
 */
class FullCapacityEstimator {
    var estimateUah: Float? = null
        private set

    /**
     * Feeds one sample. Returns the updated estimate, or null when the
     * sample cannot contribute (counter invalid or level < 20).
     */
    fun update(chargeCounterUah: Int?, levelPercent: Int): Float? {
        if (!BatteryMathOps.isChargeCounterValid(chargeCounterUah)) return estimateUah
        if (levelPercent < BatteryMath.CAPACITY_ESTIMATE_MIN_LEVEL) return estimateUah
        val raw = chargeCounterUah!! / (levelPercent / 100f)
        estimateUah = if (estimateUah == null) {
            raw
        } else {
            estimateUah!! + BatteryMath.CAPACITY_EMA_ALPHA * (raw - estimateUah!!)
        }
        return estimateUah
    }

    /** Fraction 0..1 from the counter when possible, else the integer level. */
    fun levelFrac(chargeCounterUah: Int?, levelPercent: Int): Float {
        val estimate = estimateUah
        if (BatteryMathOps.isChargeCounterValid(chargeCounterUah) && estimate != null && estimate > 0f) {
            return (chargeCounterUah!! / estimate).coerceIn(0f, 1f)
        }
        return (levelPercent / 100f).coerceIn(0f, 1f)
    }

    /** True when [levelFrac] would use the counter for this sample. */
    fun usesCounter(chargeCounterUah: Int?): Boolean =
        BatteryMathOps.isChargeCounterValid(chargeCounterUah) && estimateUah != null
}
