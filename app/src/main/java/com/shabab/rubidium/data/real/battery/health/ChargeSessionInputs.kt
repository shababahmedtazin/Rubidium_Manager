package com.shabab.rubidium.data.real.battery.health

import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.local.RubidiumDatabase

/**
 * W9.3 — builds a [ChargeSessionInput] for one completed charge session
 * from the Room samples inside it. Shared by the health repository
 * (median estimate) and the history repository (per-session wear), so
 * the two can never disagree about what a session implies.
 *
 * - Level span from the session row's fractions (counter-based when
 *   the gauge reported one, integer level otherwise).
 * - Charge-counter delta from the first/last sample inside the session
 *   that carries a valid counter (> 0). Samples without a counter are
 *   skipped, never treated as zero.
 * - Currents from the session's charging samples (mA → µA); the
 *   estimator uses magnitudes, so the gauge's sign convention does not
 *   matter.
 * - Hottest sample temperature (null when no sample carried one).
 */
suspend fun buildChargeSessionInput(
    database: RubidiumDatabase,
    session: BatterySessionEntity
): ChargeSessionInput {
    val endTs = session.endTs ?: session.startTs
    val samples = database.batterySampleDao().between(session.startTs, endTs)
    val counters = samples.mapNotNull { it.chargeCounterUah }.filter { it > 0 }
    return ChargeSessionInput(
        startLevelFrac = session.startLevelFrac,
        endLevelFrac = session.endLevelFrac ?: session.startLevelFrac,
        chargeCounterStartUah = counters.firstOrNull(),
        chargeCounterEndUah = counters.lastOrNull(),
        currentsUa = samples.filter { it.isCharging }
            .mapNotNull { it.currentMa }
            .map { it * 1000 },
        maxTempC = samples.mapNotNull { it.tempC }.maxOrNull(),
        endTs = endTs
    )
}
