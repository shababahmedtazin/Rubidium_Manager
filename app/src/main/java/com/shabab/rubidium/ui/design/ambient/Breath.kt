package com.shabab.rubidium.ui.design.ambient

import kotlin.math.abs

/**
 * Shared breathing curve utility per LIVING RULEBOOK.
 * Produces values in [-1f, 1f] using ease-in-out equivalent to cubic-bezier(0.45, 0, 0.55, 1).
 *
 * Calling `Breath(periodSec)` reads `LivingClock.timeSeconds` directly and must ONLY be invoked
 * inside a draw scope (never during composition).
 */
object Breath {

    /**
     * Draw-scope convenience: reads the single shared `LivingClock.timeSeconds` and returns a
     * symmetric ease-in-out value in [-1f, 1f] over [periodSec].
     */
    operator fun invoke(periodSec: Float): Float = sampleAt(LivingClock.timeSeconds, periodSec)

    /**
     * Pure deterministic evaluation at [timeSeconds] over [periodSec], returning [-1f, 1f].
     */
    fun sampleAt(timeSeconds: Float, periodSec: Float): Float {
        val safePeriod = periodSec.coerceAtLeast(1f)
        val norm = ((timeSeconds % safePeriod) + safePeriod) % safePeriod / safePeriod
        val tri = if (norm < 0.5f) norm * 2f else (1f - norm) * 2f
        return (cubicBezier045(tri) * 2f - 1f).coerceIn(-1f, 1f)
    }

    /**
     * Maps a [-1f, 1f] breath sample into [0f, 1f].
     */
    fun toUnitRange(breathSample: Float): Float = ((breathSample + 1f) * 0.5f).coerceIn(0f, 1f)

    /**
     * Evaluates CSS cubic-bezier(0.45, 0, 0.55, 1) using Newton-Raphson inversion.
     */
    fun cubicBezier045(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        if (clamped <= 0f) return 0f
        if (clamped >= 1f) return 1f
        val x1 = 0.45f
        val x2 = 0.55f
        val y1 = 0.0f
        val y2 = 1.0f
        var u = clamped
        for (i in 0 until 4) {
            val inv = 1f - u
            val bx = 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
            val dbx = 3f * inv * inv * x1 + 6f * inv * u * (x2 - x1) + 3f * u * u * (1f - x2)
            if (abs(dbx) < 1e-5f) break
            u = (u - (bx - clamped) / dbx).coerceIn(0f, 1f)
        }
        val inv = 1f - u
        return (3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u).coerceIn(0f, 1f)
    }
}
