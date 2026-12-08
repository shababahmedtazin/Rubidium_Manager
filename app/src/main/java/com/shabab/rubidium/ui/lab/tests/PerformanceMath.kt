package com.shabab.rubidium.ui.lab.tests

import kotlin.math.abs
import kotlin.random.Random

/**
 * Pure-Kotlin performance math (W3.5). No Android imports, so this file is
 * unit-testable on the JVM without Robolectric or an emulator.
 *
 * Scores are relative to this app only; not comparable to other benchmarks.
 */

/**
 * CPU score normalization (moved from PerformanceComputeKernels, unchanged
 * formula): mean ops/s across the sampled windows times an arbitrary
 * Rubidium-only constant, plus a small per-thread term so multi-core runs
 * score above single-core runs even on identical per-core speed.
 *
 * NOTE: W3.5 switched the workloads to the full prompt sizes (PrimeSieve 2M,
 * Matrix 256x256 double, SHA-256 over 32 MB, Mandelbrot 1024x768, Sort 3M),
 * so one "op" is now a much bigger unit of work than in the old small-kernel
 * runs. Scores from before W3.5 are NOT comparable to scores after it; the
 * history chart restarts its scale in practice.
 */
internal fun computeNormalizedCpuScore(samples: List<Float>, threads: Int): Int {
    if (samples.isEmpty()) return 0
    val meanOps = samples.average().toFloat()
    // Relative arbitrary scale calibrated inside Rubidium only
    return (meanOps * 18f + threads * 25f).toInt().coerceAtLeast(1)
}

/**
 * Stress-test throttling, per the W3.5 prompt:
 * throttle % = 100 * (1 - last-minute ops/s / first-minute ops/s),
 * clamped to [0, 100]. A late average equal to or above the early average
 * means no throttling (0%). A zero early average is treated as no data (0%).
 */
internal fun computeThrottlePct(earlyAvgOpsPerSec: Float, lateAvgOpsPerSec: Float): Float {
    if (earlyAvgOpsPerSec <= 0f) return 0f
    return (100f * (1f - lateAvgOpsPerSec / earlyAvgOpsPerSec)).coerceIn(0f, 100f)
}

/** IOPS from a counted run: operations divided by elapsed seconds. */
internal fun computeIops(ops: Long, elapsedMs: Long): Long {
    if (ops <= 0L || elapsedMs <= 0L) return 0L
    return (ops * 1000L / elapsedMs).coerceAtLeast(0L)
}

/**
 * Builds a Sattolo permutation ring of [size] entries: ring[i] is the next
 * index after i, and following the ring from any start visits every index
 * exactly once before returning (a single cycle). Sattolo's algorithm
 * (j picked in [0, i) instead of [0, i]) guarantees a single cycle, unlike a
 * plain Fisher-Yates shuffle which can produce several disjoint cycles.
 *
 * The caller supplies the [Random] so tests can use a fixed seed.
 */
internal fun buildSattoloRing(size: Int, random: Random): LongArray {
    require(size >= 2) { "Sattolo ring needs at least 2 entries" }
    val ring = LongArray(size) { it.toLong() }
    for (i in size - 1 downTo 1) {
        val j = random.nextInt(i) // [0, i) — Sattolo, not Fisher-Yates
        val tmp = ring[i]
        ring[i] = ring[j]
        ring[j] = tmp
    }
    return ring
}

/**
 * Verifies a ring is a single cycle: walk [size] hops from 0, every index
 * must be visited exactly once, and the walk must return to 0.
 */
internal fun isSingleCycleRing(ring: LongArray): Boolean {
    if (ring.size < 2) return false
    val seen = BooleanArray(ring.size)
    var idx = 0L
    for (step in 0 until ring.size) {
        if (idx < 0L || idx >= ring.size) return false
        if (seen[idx.toInt()]) return false
        seen[idx.toInt()] = true
        idx = ring[idx.toInt()]
    }
    if (idx != 0L) return false
    // abs() guards against a degenerate ring of all zeros on tiny inputs.
    return abs(idx) == 0L && seen.all { it }
}
