package com.shabab.rubidium.data.real.battery.health

import kotlin.math.abs

/**
 * W9.3 — pure battery-health estimation from charging sessions.
 *
 * Sources, in order (W9.3 prompt):
 * 1. The OS-reported state of health
 *    (`BatteryManager.getIntProperty(BATTERY_PROPERTY_STATE_OF_HEALTH)`,
 *    API 34): a value in 1..100 is the primary "reported health %"
 *    ("Reported by Android"). Anything outside 1..100 is ignored.
 * 2. Otherwise an estimate from charging sessions (below). Everything
 *    from this path is labelled "Estimated".
 *
 * A charging session is VALID for the estimate only when ALL hold:
 * - level span ΔLevel ≥ 30% (ideally ≥ 60% — a bigger span is a cleaner
 *   sample, but 30% is the gate),
 * - the charge counter moved (both ends valid, end > start),
 * - charging current roughly stable: std/mean of |current| < 0.35,
 * - no screen-heavy use: mean |current| ≤ 1.5× the median |current|
 *   (a screen-on charge draws extra current and skews the estimate),
 * - temperature < 40 °C (a hot charge skews the gauge).
 * Missing temperature samples cannot prove a hot charge, so they pass
 * the gate (the sticky intent carries a temperature on real devices);
 * missing current samples fail it — stability cannot be judged from
 * nothing.
 *
 * `capacityEstUah = Δ(chargeCounter µAh) ÷ (Δlevel/100)`; the estimate
 * is the MEDIAN of the last 5 valid sessions (newest first), and
 * `health% = capacityEst ÷ designCapacity`. The estimate is shown only
 * after ≥ 2 valid sessions; otherwise the caller shows
 * "Needs N more charges of ≥30%".
 *
 * Labels: ≥ 85 Good, 80–85 Fair, < 80 "Replace soon".
 *
 * Per-session "wear" (history list, last-session row) is the capacity
 * deficit that session implies: `wear% = 100 − capacityEst/design×100`
 * (and the same in mAh). A single session cannot measure incremental
 * 0.0x% wear — the gauge noise is far larger than one charge's wear —
 * so no per-session incremental wear is ever claimed; the row shows the
 * session's implied total deficit instead, and only when the session is
 * valid and the design capacity is known.
 */
enum class BatteryHealthVerdict(val label: String) {
    GOOD("Good"),
    FAIR("Fair"),
    REPLACE_SOON("Replace soon")
}

/** Where a health number came from — drives the "Reported"/"Estimated" label. */
enum class BatteryHealthSource {
    /** `BATTERY_PROPERTY_STATE_OF_HEALTH` (API 34), 1..100. */
    REPORTED_BY_ANDROID,

    /** Median of the last valid charging sessions. */
    ESTIMATED,

    /** Fewer than 2 valid sessions: no health number yet. */
    NOT_ENOUGH_DATA
}

/**
 * One completed charging session, reduced to what the estimator needs.
 * Currents are the session's charging samples in µA (the normalized
 * sign from W1: positive while charging); magnitudes are used, so a
 * gauge that reports charging current as negative still works.
 */
data class ChargeSessionInput(
    val startLevelFrac: Float,
    val endLevelFrac: Float,
    val chargeCounterStartUah: Int?,
    val chargeCounterEndUah: Int?,
    /** Charging-sample currents in µA (empty when the gauge hides them). */
    val currentsUa: List<Int>,
    /** Hottest sample temperature in °C, null when no sample had one. */
    val maxTempC: Float?,
    /** Session end (wall clock); orders sessions newest-first. */
    val endTs: Long
)

/** A session's implied full capacity, or null when it fails a gate. */
data class SessionCapacity(val capacityEstUah: Long, val capacityEstMah: Int)

data class BatteryHealthEstimate(
    val source: BatteryHealthSource,
    /** Null when unknown (not enough data, or no design capacity). */
    val healthPercent: Int?,
    val verdict: BatteryHealthVerdict?,
    /** Median full-charge capacity of the last valid sessions (mAh). */
    val estimatedCapacityMah: Int?,
    /** Resolved design capacity (mAh), null when unknown. */
    val designCapacityMah: Int?,
    /** Valid sessions found (newest-first, at most [MAX_SESSIONS]). */
    val validSessionCount: Int,
    /** Valid sessions still needed before a health number shows. */
    val sessionsNeeded: Int
)

object BatteryHealthEstimator {

    /** A session needs at least this level span to count. */
    const val MIN_LEVEL_SPAN_FRAC = 0.30f

    /** Charging-current stability gate: std/mean must stay below this. */
    const val MAX_CURRENT_CV = 0.35

    /** Screen-heavy gate: mean |current| must stay below this × median. */
    const val MAX_MEAN_OVER_MEDIAN = 1.5

    /** A session hotter than this is excluded (gauge skew). */
    const val MAX_TEMP_C = 40f

    /** Valid sessions shown before a health number appears. */
    const val MIN_VALID_SESSIONS = 2

    /** Sessions feeding the median (newest first). */
    const val MAX_SESSIONS = 5

    /** Sanity range for a session's implied capacity (mAh). */
    const val MIN_PLAUSIBLE_CAPACITY_MAH = 500
    const val MAX_PLAUSIBLE_CAPACITY_MAH = 30_000

    /** Verdict bands (prompt rule). */
    const val GOOD_MIN_PERCENT = 85
    const val FAIR_MIN_PERCENT = 80

    fun verdictFor(healthPercent: Int): BatteryHealthVerdict = when {
        healthPercent >= GOOD_MIN_PERCENT -> BatteryHealthVerdict.GOOD
        healthPercent >= FAIR_MIN_PERCENT -> BatteryHealthVerdict.FAIR
        else -> BatteryHealthVerdict.REPLACE_SOON
    }

    /**
     * The session's implied full capacity, or null when any validity
     * gate fails. Pure; the repository builds the input from Room.
     */
    fun estimateSessionCapacity(session: ChargeSessionInput): SessionCapacity? {
        val levelSpan = session.endLevelFrac - session.startLevelFrac
        if (levelSpan < MIN_LEVEL_SPAN_FRAC) return null
        val counterStart = session.chargeCounterStartUah
        val counterEnd = session.chargeCounterEndUah
        if (counterStart == null || counterEnd == null || counterEnd <= counterStart) return null
        val deltaCounterUah = (counterEnd - counterStart).toLong()
        val capacityEstUah = (deltaCounterUah / levelSpan).toLong()
        val capacityEstMah = (capacityEstUah / 1000L).toInt()
        if (capacityEstMah !in MIN_PLAUSIBLE_CAPACITY_MAH..MAX_PLAUSIBLE_CAPACITY_MAH) return null
        if (session.maxTempC != null && session.maxTempC >= MAX_TEMP_C) return null
        val magnitudes = session.currentsUa.map { abs(it).toDouble() }
        if (magnitudes.size < 2) return null
        val mean = magnitudes.average()
        if (mean <= 0.0) return null
        val variance = magnitudes.sumOf { (it - mean) * (it - mean) } / magnitudes.size
        val std = kotlin.math.sqrt(variance)
        if (std / mean >= MAX_CURRENT_CV) return null
        val median = median(magnitudes)
        if (median <= 0.0 || mean > MAX_MEAN_OVER_MEDIAN * median) return null
        return SessionCapacity(capacityEstUah, capacityEstMah)
    }

    /**
     * The health estimate for the phone. [osReportedPercent] is the
     * API-34 `BATTERY_PROPERTY_STATE_OF_HEALTH` value (null when the
     * API is unavailable or the gauge hides it). [sessions] are the
     * most recent completed charging sessions in any order; the newest
     * valid ones feed the median.
     */
    fun estimateHealth(
        osReportedPercent: Int?,
        sessions: List<ChargeSessionInput>,
        designCapacityMah: Int?
    ): BatteryHealthEstimate {
        if (osReportedPercent != null && osReportedPercent in 1..100) {
            return BatteryHealthEstimate(
                source = BatteryHealthSource.REPORTED_BY_ANDROID,
                healthPercent = osReportedPercent,
                verdict = verdictFor(osReportedPercent),
                estimatedCapacityMah = null,
                designCapacityMah = designCapacityMah,
                validSessionCount = sessions.count { estimateSessionCapacity(it) != null },
                sessionsNeeded = 0
            )
        }
        val valid = sessions
            .sortedByDescending { it.endTs }
            .mapNotNull { session ->
                estimateSessionCapacity(session)?.let { session to it }
            }
            .take(MAX_SESSIONS)
        if (valid.size < MIN_VALID_SESSIONS) {
            return BatteryHealthEstimate(
                source = BatteryHealthSource.NOT_ENOUGH_DATA,
                healthPercent = null,
                verdict = null,
                estimatedCapacityMah = null,
                designCapacityMah = designCapacityMah,
                validSessionCount = valid.size,
                sessionsNeeded = MIN_VALID_SESSIONS - valid.size
            )
        }
        val medianMah = median(valid.map { it.second.capacityEstMah.toDouble() }).toInt()
        val healthPercent = designCapacityMah
            ?.takeIf { it > 0 }
            ?.let { ((medianMah * 100f) / it).toInt().coerceIn(0, 100) }
        return BatteryHealthEstimate(
            source = BatteryHealthSource.ESTIMATED,
            healthPercent = healthPercent,
            verdict = healthPercent?.let { verdictFor(it) },
            estimatedCapacityMah = medianMah,
            designCapacityMah = designCapacityMah,
            validSessionCount = valid.size,
            sessionsNeeded = 0
        )
    }

    /**
     * A session's implied wear (capacity deficit) — mAh and percent of
     * design — or null when the session is invalid or the design
     * capacity is unknown. The percent is the total deficit that
     * session implies, not one charge's incremental wear.
     */
    fun wearForSession(
        session: ChargeSessionInput,
        designCapacityMah: Int?
    ): Pair<Int, Float>? {
        val capacity = estimateSessionCapacity(session) ?: return null
        val design = designCapacityMah?.takeIf { it > 0 } ?: return null
        val wearMah = (design - capacity.capacityEstMah).coerceAtLeast(0)
        val wearPercent = (wearMah * 100f / design).coerceIn(0f, 100f)
        return Pair(wearMah, wearPercent)
    }

    /** Median of a non-empty list (average of the two middles when even). */
    fun median(values: List<Double>): Double {
        require(values.isNotEmpty()) { "median of an empty list" }
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }
}
