package com.shabab.rubidium.data.real.battery.engine

import android.os.SystemClock
import com.shabab.rubidium.data.local.BatteryBaselineEntity
import com.shabab.rubidium.data.local.BatteryIntervalEntity
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryHistorySample
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * W9.1 — battery statistics engine.
 *
 * Owns everything the monitor service writes and the stats screen reads:
 * samples, screen/plug intervals, window baselines, charge/discharge
 * sessions, retention pruning, and the W9.6 safety-worker hook.
 *
 * Kill-tolerance: all durable state lives in Room. The only in-memory
 * state is the currently open interval/session and the last sample, and
 * [restore] rebuilds them from Room after a kill — the gap between the
 * last sample and the restart is never fabricated into an interval.
 *
 * Threading: every public method takes [mutex] so samples arriving from
 * the battery broadcast, the screen broadcast and the heartbeat can never
 * interleave an interval close/open pair. All Room work runs on the
 * caller's dispatcher (the service calls from Dispatchers.IO).
 */
class BatteryStatsEngine(
    private val database: RubidiumDatabase
) {
    private val mutex = Mutex()

    /** Last sample written (or restored from Room); null until the first. */
    private var lastSample: BatterySampleEntity? = null

    /** Open interval, if one is in progress. */
    private var openInterval: OpenInterval? = null

    /** Open session row id + kind, if one is in progress. */
    private var openSession: OpenSession? = null

    /** Start wall time of the current charge session (for the SINCE_FULL guard). */
    private var currentChargeSessionStartTs: Long? = null

    private val estimator = FullCapacityEstimator()

    private data class OpenInterval(
        val startTs: Long,
        val startElapsedMs: Long,
        val startUptimeMs: Long,
        val startLevelFrac: Float,
        val kind: BatteryIntervalKind,
        val plugged: Boolean,
        val levelFromCounter: Boolean,
        /** False when the opening sample had no elapsed/uptime (pre-W9.1 rows). */
        val timingKnown: Boolean
    )

    private data class OpenSession(val id: Long, val kind: String, val startTs: Long)

    companion object {
        const val BASELINE_SINCE_UNPLUGGED = "SINCE_UNPLUGGED"
        const val BASELINE_SINCE_FULL = "SINCE_FULL"
        const val SESSION_CHARGE = "CHARGE"
        const val SESSION_DISCHARGE = "DISCHARGE"

        /** Stale-sample threshold for the W9.6 safety worker (prompt rule). */
        const val SAFETY_WORKER_STALE_MS = 20 * 60 * 1000L

        /** Samples the estimator is seeded from after a restart. */
        const val ESTIMATOR_SEED_LIMIT = 200

        /** 24 h chart window. */
        const val HISTORY_WINDOW_MS = 24 * 60 * 60 * 1000L
    }

    /**
     * Rebuilds in-memory state from Room after a service (re)start.
     * Seeds the capacity estimator from the newest samples, resumes the
     * open session row (if any), and remembers the last sample for the
     * dedupe rule. The open interval is NOT resumed: the gap since the
     * last sample has unknown screen state, so the next sample starts a
     * fresh interval instead of inventing one.
     */
    suspend fun restore() = mutex.withLock {
        val samples = database.batterySampleDao().recent(ESTIMATOR_SEED_LIMIT)
        // Seed oldest-first so the EMA ends where the newest sample left it.
        for (sample in samples.asReversed()) {
            estimator.update(sample.chargeCounterUah, sample.levelPercent)
        }
        lastSample = samples.firstOrNull()
        val session = database.batterySessionDao().openSession()
        openSession = session?.let { OpenSession(it.id, it.kind, it.startTs) }
        currentChargeSessionStartTs = if (session?.kind == SESSION_CHARGE) session.startTs else null
        openInterval = null
    }

    /**
     * Records one sample and drives intervals, baselines and sessions.
     * Returns true when the sample was written.
     *
     * Dedupe (prompt rule): samples < 5 s after the previous one are
     * dropped, EXCEPT screen/plug events, which always write. The first
     * sample always writes.
     */
    suspend fun onSample(sample: BatterySampleEntity): Boolean = mutex.withLock {
        val previous = lastSample
        if (previous != null) {
            val gapMs = sample.timestampEpochMs - previous.timestampEpochMs
            val isScreenOrPlugEvent = sample.screenOn != previous.screenOn ||
                sample.plugged != previous.plugged
            if (gapMs < BatteryMath.SAMPLE_DEDUPE_MS && !isScreenOrPlugEvent) {
                return false
            }
            // A sample older than the last one is a clock jump backwards;
            // never let it rewind an interval or a baseline.
            if (gapMs < 0) return false
        }
        database.batterySampleDao().insert(sample)
        estimator.update(sample.chargeCounterUah, sample.levelPercent)
        val levelFrac = estimator.levelFrac(sample.chargeCounterUah, sample.levelPercent)
        val fromCounter = estimator.usesCounter(sample.chargeCounterUah)
        recordSampleLocked(previous, sample, levelFrac, fromCounter)
        true
    }

    /**
     * Shared post-insert work: estimator already updated by the caller.
     * Kept separate from [onSample] so [writeSampleIfStale] can reuse it
     * without re-taking [mutex].
     */
    private suspend fun recordSampleLocked(
        previous: BatterySampleEntity?,
        sample: BatterySampleEntity,
        levelFrac: Float,
        fromCounter: Boolean
    ) {
        handleIntervalTransition(sample, levelFrac, fromCounter)
        handleBaselines(previous, sample, levelFrac)
        handleSessionTransition(previous, sample, levelFrac)
        lastSample = sample
    }

    /**
     * Closes the open interval at shutdown (prompt rule) using the last
     * sample's level; the session is deliberately left open so the next
     * start resumes it instead of recording a false "completed" session.
     */
    suspend fun onShutdown(nowMs: Long, elapsedMs: Long, uptimeMs: Long) {
        mutex.withLock {
            val open = openInterval ?: return
            val last = lastSample
            val endFrac = if (last != null) {
                estimator.levelFrac(last.chargeCounterUah, last.levelPercent)
            } else {
                open.startLevelFrac
            }
            closeInterval(open, nowMs, elapsedMs, uptimeMs, endFrac)
            openInterval = null
        }
    }

    /**
     * W9.6 safety-worker hook: writes a sample (from [sampleProvider])
     * only when the last one is older than 20 min. Returns true when a
     * sample was written. No WorkManager work is registered here (W9.6).
     */
    suspend fun writeSampleIfStale(
        nowMs: Long,
        sampleProvider: () -> BatterySampleEntity?
    ): Boolean = mutex.withLock {
        val last = database.batterySampleDao().lastSample()
        if (last != null && nowMs - last.timestampEpochMs < SAFETY_WORKER_STALE_MS) {
            return false
        }
        val sample = sampleProvider() ?: return false
        database.batterySampleDao().insert(sample)
        estimator.update(sample.chargeCounterUah, sample.levelPercent)
        val levelFrac = estimator.levelFrac(sample.chargeCounterUah, sample.levelPercent)
        recordSampleLocked(lastSample, sample, levelFrac, estimator.usesCounter(sample.chargeCounterUah))
        true
    }

    /** Retention: raw samples 14 days, intervals 90 days (prompt rule). */
    suspend fun pruneRetention(nowMs: Long) {
        database.batterySampleDao()
            .pruneOlderThan(nowMs - BatteryMath.SAMPLE_RETENTION_MS)
        database.batteryIntervalDao()
            .pruneOlderThan(nowMs - BatteryMath.INTERVAL_RETENTION_MS)
    }

    /**
     * Clears all engine data (W9.3 "Reset session stats" hook).
     *
     * Always clears samples, intervals and sessions. Baselines
     * (SINCE_UNPLUGGED / SINCE_FULL) are cleared only when
     * [clearBaselines] is true — the reset dialog's "Also clear health
     * history" checkbox. The health estimate itself is derived from
     * sessions, so it is cleared either way; the checkbox only decides
     * whether the window baselines survive as well.
     */
    suspend fun resetSessionStats(clearBaselines: Boolean = false) = mutex.withLock {
        database.batterySampleDao().clearAll()
        database.batteryIntervalDao().clearAll()
        database.batterySessionDao().clearAll()
        if (clearBaselines) {
            database.batteryBaselineDao().clearAll()
        }
        lastSample = null
        openInterval = null
        openSession = null
        currentChargeSessionStartTs = null
    }

    /** Full reset: sessions + baselines. Kept for callers that want everything gone. */
    suspend fun resetAll() = resetSessionStats(clearBaselines = true)

    // -- intervals ----------------------------------------------------------

    private suspend fun handleIntervalTransition(
        sample: BatterySampleEntity,
        levelFrac: Float,
        fromCounter: Boolean
    ) {
        val kind = if (sample.screenOn) BatteryIntervalKind.SCREEN_ON else BatteryIntervalKind.SCREEN_OFF
        val plugged = (sample.plugged ?: 0) != 0
        val open = openInterval
        if (open != null && (open.kind != kind || open.plugged != plugged)) {
            closeInterval(
                open = open,
                endTs = sample.timestampEpochMs,
                endElapsedMs = sample.elapsedRealtimeMs ?: open.startElapsedMs,
                endUptimeMs = sample.uptimeMs ?: open.startUptimeMs,
                endLevelFrac = levelFrac
            )
        }
        if (open == null || open.kind != kind || open.plugged != plugged) {
            openInterval = OpenInterval(
                startTs = sample.timestampEpochMs,
                startElapsedMs = sample.elapsedRealtimeMs ?: sample.timestampEpochMs,
                startUptimeMs = sample.uptimeMs ?: sample.timestampEpochMs,
                startLevelFrac = levelFrac,
                kind = kind,
                plugged = plugged,
                levelFromCounter = fromCounter,
                timingKnown = sample.elapsedRealtimeMs != null && sample.uptimeMs != null
            )
        }
    }

    private suspend fun closeInterval(
        open: OpenInterval,
        endTs: Long,
        endElapsedMs: Long,
        endUptimeMs: Long,
        endLevelFrac: Float
    ) {
        // Timing unknown (pre-W9.1 opening sample had no elapsed/uptime):
        // fall back to the wall-clock span and treat it all as awake —
        // never invent deep sleep. Timing known: a genuine 0 uptime delta
        // means the phone slept the whole interval, so it stays 0.
        val dElapsed: Long
        val dUptime: Long
        if (!open.timingKnown) {
            dElapsed = (endTs - open.startTs).coerceAtLeast(0L)
            dUptime = dElapsed
        } else {
            dElapsed = (endElapsedMs - open.startElapsedMs).coerceAtLeast(0L)
                .let { if (it == 0L) (endTs - open.startTs).coerceAtLeast(0L) else it }
            dUptime = (endUptimeMs - open.startUptimeMs).coerceIn(0L, dElapsed)
        }
        database.batteryIntervalDao().insert(
            BatteryIntervalEntity(
                startTs = open.startTs,
                endTs = endTs,
                kind = open.kind.name,
                plugged = open.plugged,
                startLevelFrac = open.startLevelFrac,
                endLevelFrac = endLevelFrac,
                dElapsedMs = dElapsed,
                dUptimeMs = dUptime.coerceAtMost(dElapsed),
                levelFromCounter = open.levelFromCounter
            )
        )
    }

    // -- baselines ----------------------------------------------------------

    private suspend fun handleBaselines(
        previous: BatterySampleEntity?,
        sample: BatterySampleEntity,
        levelFrac: Float
    ) {
        val plugged = (sample.plugged ?: 0) != 0
        val wasCharging = previous?.isCharging == true
        // POWER_DISCONNECTED: a new SINCE_UNPLUGGED baseline at every unplug.
        if (wasCharging && !sample.isCharging) {
            database.batteryBaselineDao().upsert(
                BatteryBaselineEntity(
                    kind = BASELINE_SINCE_UNPLUGGED,
                    startTs = sample.timestampEpochMs,
                    startElapsedMs = sample.elapsedRealtimeMs ?: sample.timestampEpochMs,
                    startUptimeMs = sample.uptimeMs ?: sample.timestampEpochMs,
                    startLevelFrac = levelFrac
                )
            )
        }
        // SINCE_FULL: level 100 while plugged, or unplug at ≥ 95% —
        // whichever comes FIRST in this charge cycle. A baseline already
        // set during this cycle is never moved forward.
        val fullEvent = BatteryMathOps.isFullChargeWhilePlugged(sample.levelPercent, plugged) ||
            (!sample.isCharging && wasCharging &&
                BatteryMathOps.isUnplugAtHighLevel(sample.levelPercent))
        if (fullEvent) {
            val existing = database.batteryBaselineDao().get(BASELINE_SINCE_FULL)
            val sessionStart = currentChargeSessionStartTs
            val alreadySetThisCycle = existing != null &&
                (sessionStart == null || existing.startTs >= sessionStart)
            if (!alreadySetThisCycle) {
                database.batteryBaselineDao().upsert(
                    BatteryBaselineEntity(
                        kind = BASELINE_SINCE_FULL,
                        startTs = sample.timestampEpochMs,
                        startElapsedMs = sample.elapsedRealtimeMs ?: sample.timestampEpochMs,
                        startUptimeMs = sample.uptimeMs ?: sample.timestampEpochMs,
                        startLevelFrac = levelFrac
                    )
                )
            }
        }
    }

    // -- sessions -----------------------------------------------------------

    private suspend fun handleSessionTransition(
        previous: BatterySampleEntity?,
        sample: BatterySampleEntity,
        levelFrac: Float
    ) {
        val wantKind = if (sample.isCharging) SESSION_CHARGE else SESSION_DISCHARGE
        val open = openSession
        if (open != null && open.kind == wantKind) return
        if (open != null) {
            closeSession(open, sample.timestampEpochMs, levelFrac)
        }
        val id = database.batterySessionDao().insert(
            BatterySessionEntity(
                kind = wantKind,
                startTs = sample.timestampEpochMs,
                endTs = null,
                startLevelFrac = levelFrac,
                endLevelFrac = null,
                avgPowerWatts = null,
                chartPointsJson = ""
            )
        )
        openSession = OpenSession(id, wantKind, sample.timestampEpochMs)
        currentChargeSessionStartTs =
            if (wantKind == SESSION_CHARGE) sample.timestampEpochMs else null
    }

    private suspend fun closeSession(open: OpenSession, endTs: Long, endLevelFrac: Float) {
        val samples = database.batterySampleDao().between(open.startTs, endTs)
        val points = BatteryMathOps.downsample(
            samples.map { ChartPoint(it.timestampEpochMs, it.levelPercent / 100f) }
        )
        val avgWatts = if (open.kind == SESSION_CHARGE) {
            BatteryMathOps.meanChargePowerWatts(
                samples.filter { it.isCharging }.mapNotNull { sample ->
                    val currentMa = sample.currentMa ?: return@mapNotNull null
                    if (sample.voltageMv <= 0) return@mapNotNull null
                    ChargePowerSample(currentUa = currentMa * 1000, voltageMv = sample.voltageMv)
                }
            )
        } else {
            null
        }
        database.batterySessionDao().closeSession(
            id = open.id,
            endTs = endTs,
            endLevelFrac = endLevelFrac,
            avgPowerWatts = avgWatts,
            chartPointsJson = BatteryMathOps.encodeChartPoints(points)
        )
        if (open.kind == SESSION_CHARGE) currentChargeSessionStartTs = null
    }

    // -- queries (used by RealBatteryStatsRepository) ------------------------

    /**
     * One window's stats, or null when the window has too little data
     * (< 20 min span or < 2 samples) — the screen shows its empty state
     * instead of inventing a drain rate.
     */
    suspend fun windowStats(
        window: BatteryStatsWindow,
        nowMs: Long,
        bootWallMs: Long
    ): BatteryWindowStats? {
        val startMs = when (window) {
            BatteryStatsWindow.SINCE_UNPLUGGED ->
                database.batteryBaselineDao().get(BASELINE_SINCE_UNPLUGGED)?.startTs
                    ?: deriveUnplugStart()
            BatteryStatsWindow.SINCE_FULL_CHARGE ->
                database.batteryBaselineDao().get(BASELINE_SINCE_FULL)?.startTs
                    ?: deriveFullChargeStart()
            BatteryStatsWindow.SINCE_BOOT -> bootWallMs
        } ?: return null
        val samples = database.batterySampleDao().since(startMs)
        if (samples.size < 2) return null
        val spanMs = samples.last().timestampEpochMs - samples.first().timestampEpochMs
        if (spanMs < BatteryMath.MIN_DATA_MS) return null
        val intervalInputs = database.batteryIntervalDao().since(startMs).map { entity ->
            BatteryIntervalInput(
                startTsMs = entity.startTs,
                endTsMs = entity.endTs,
                kind = if (entity.kind == BatteryIntervalKind.SCREEN_ON.name) {
                    BatteryIntervalKind.SCREEN_ON
                } else {
                    BatteryIntervalKind.SCREEN_OFF
                },
                plugged = entity.plugged,
                startLevelFrac = entity.startLevelFrac,
                endLevelFrac = entity.endLevelFrac,
                dElapsedMs = entity.dElapsedMs,
                dUptimeMs = entity.dUptimeMs,
                levelFromCounter = entity.levelFromCounter
            )
        }
        val math = BatteryMathOps.computeWindowStats(intervalInputs)
        val overnight = BatteryMathOps.overnightDrain(intervalInputs)
        val lastCharge = lastChargeInfo(nowMs)
        return BatteryWindowStats(
            window = window,
            activeDrainPerHour = math.activeDrainPerHour,
            idleDrainPerHour = math.idleDrainPerHour,
            screenOnMinutes = (math.screenOnMs / 60_000L).toInt(),
            screenOffMinutes = (math.screenOffMs / 60_000L).toInt(),
            awakeMinutes = (math.awakeMs / 60_000L).toInt(),
            deepSleepMinutes = (math.deepSleepMs / 60_000L).toInt(),
            heldAwakeMinutes = (math.heldAwakeMs / 60_000L).toInt(),
            lastChargedAgoLabel = lastCharge?.agoLabel ?: "No charge recorded yet",
            lastChargeFromPercent = lastCharge?.fromPercent ?: 0,
            lastChargeToPercent = lastCharge?.toPercent ?: (samples.lastOrNull()?.levelPercent ?: 0),
            lastChargeSpeedWatts = lastCharge?.speedWatts ?: 0f,
            overnightDrainPercent = overnight?.dropPercent ?: 0f,
            overnightWindowHours = overnight?.let { (it.durationMs / 3_600_000L).toInt() } ?: 0
        )
    }

    /**
     * W9.5 — idle drain (%/h) from screen-off intervals in the last
     * [windowHours] hours, or null when less than
     * [BatteryMathOps.IDLE_DRAIN_MIN_SCREEN_OFF_MS] of in-window
     * screen-off time exists (the prompt's "≥ 2 h of SCREEN_OFF data
     * in the last 6 h else null"). A null here makes the pure
     * SuggestionRules skip the idle-drain rule. The open (not yet
     * closed) interval is deliberately excluded: only closed Room
     * intervals feed drain math, as in [windowStats].
     */
    suspend fun idleDrainLastHours(
        nowMs: Long,
        windowHours: Int = BatteryMathOps.IDLE_DRAIN_WINDOW_HOURS
    ): Float? {
        val windowStartMs = nowMs - windowHours * 3_600_000L
        val inputs = database.batteryIntervalDao().since(windowStartMs).map { entity ->
            BatteryIntervalInput(
                startTsMs = entity.startTs,
                endTsMs = entity.endTs,
                kind = if (entity.kind == BatteryIntervalKind.SCREEN_OFF.name) {
                    BatteryIntervalKind.SCREEN_OFF
                } else {
                    BatteryIntervalKind.SCREEN_ON
                },
                plugged = entity.plugged,
                startLevelFrac = entity.startLevelFrac,
                endLevelFrac = entity.endLevelFrac,
                dElapsedMs = entity.dElapsedMs,
                dUptimeMs = entity.dUptimeMs,
                levelFromCounter = entity.levelFromCounter
            )
        }
        return BatteryMathOps.idleDrainFromIntervals(inputs, windowStartMs)
    }

    /** Last completed charge session, or null when none is recorded yet. */
    data class LastChargeInfo(
        val agoLabel: String,
        val fromPercent: Int,
        val toPercent: Int,
        val speedWatts: Float
    )

    /** Last completed charge session as [LastChargeInfo]. */
    suspend fun lastChargeInfo(nowMs: Long): LastChargeInfo? {
        val session = database.batterySessionDao().lastCompletedChargeSession()
            ?: return null
        val endTs = session.endTs ?: return null
        val from = (session.startLevelFrac * 100f).toInt().coerceIn(0, 100)
        val to = ((session.endLevelFrac ?: session.startLevelFrac) * 100f).toInt().coerceIn(0, 100)
        if (to <= from) return null
        val agoMs = nowMs - endTs
        val agoLabel = when {
            agoMs < 60_000L -> "Just now"
            agoMs < 3_600_000L -> "${agoMs / 60_000L}m ago"
            agoMs < 86_400_000L -> "${agoMs / 3_600_000L}h ago"
            else -> "${agoMs / 86_400_000L}d ago"
        }
        return LastChargeInfo(agoLabel, from, to, session.avgPowerWatts ?: 0f)
    }

    /**
     * 24 h level curve, downsampled to ≤ 120 points, with each point's
     * screen state taken from its own sample.
     */
    suspend fun history24h(nowMs: Long): List<BatteryHistorySample> {
        val windowStart = nowMs - HISTORY_WINDOW_MS
        val samples = database.batterySampleDao().since(windowStart)
        if (samples.isEmpty()) return emptyList()
        val byTs = samples.associateBy { it.timestampEpochMs }
        val downsampled = BatteryMathOps.downsample(
            samples.map { ChartPoint(it.timestampEpochMs, it.levelPercent / 100f) }
        )
        return downsampled.mapNotNull { point ->
            val sample = byTs[point.timestampEpochMs] ?: return@mapNotNull null
            BatteryHistorySample(
                minuteOffsetFromStart = ((point.timestampEpochMs - windowStart) / 60_000L)
                    .toInt().coerceAtLeast(0),
                levelPercent = point.levelFrac * 100f,
                isScreenOn = sample.screenOn
            )
        }
    }

    /** Pre-W9.1 fallback: last charging→not-charging transition in samples. */
    private suspend fun deriveUnplugStart(): Long? {
        val samples = database.batterySampleDao().recent(ESTIMATOR_SEED_LIMIT)
        val ordered = samples.asReversed()
        val unplug = ordered.zipWithNext()
            .lastOrNull { (a, b) -> a.isCharging && !b.isCharging }?.second
            ?.timestampEpochMs
        return unplug ?: ordered.firstOrNull()?.timestampEpochMs
    }

    /** Pre-W9.1 fallback: last sample at 100%, else the oldest sample. */
    private suspend fun deriveFullChargeStart(): Long? {
        val samples = database.batterySampleDao().recent(ESTIMATOR_SEED_LIMIT)
        val ordered = samples.asReversed()
        return ordered.lastOrNull { it.levelPercent >= 100 }?.timestampEpochMs
            ?: ordered.firstOrNull()?.timestampEpochMs
    }

    /** Boot wall time (`now − elapsedRealtime`) for the SINCE_BOOT window. */
    fun bootWallMs(nowMs: Long): Long = nowMs - SystemClock.elapsedRealtime()
}
