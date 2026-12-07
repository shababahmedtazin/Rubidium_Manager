package com.shabab.rubidium.ui.design.ambient

import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength

enum class AmbientMotionTier {
    FULL,
    REDUCED,
    FROZEN
}

data class ResolvedAmbientPolicy(
    val tier: AmbientMotionTier,
    val targetFps: Float,
    val strengthMultiplier: Float,
    val isReducedMotionFreeze: Boolean
)

fun resolveAmbientPolicy(
    mode: LivingBackgroundMode,
    strength: LivingStrength = LivingStrength.SUBTLE,
    isResumed: Boolean,
    isWindowFocused: Boolean,
    isScreenOn: Boolean = true,
    animatorScaleZero: Boolean,
    reducedMotion: Boolean = false,
    isPowerSaveMode: Boolean,
    adaptiveDowngradeTier: AmbientMotionTier,
    usesShader: Boolean
): ResolvedAmbientPolicy {
    // Fluidity cap (2026-12-07): FULL used to run the AGSL shader at
    // 30 fps while the 1 Hz Home recompositions competed for the same
    // 8.3 ms frame budget on 120 Hz displays — visible touch lag.
    // 15 fps keeps the ambient motion alive at half the frame cost;
    // the look is unchanged, only the repaint rate. (baseMaxFps was
    // dead code carrying the same 30f — removed.)
    val reduceMotionFreeze = animatorScaleZero || reducedMotion
    val fps = 15f

    if (
        mode == LivingBackgroundMode.OFF ||
        reduceMotionFreeze ||
        isPowerSaveMode ||
        !isResumed ||
        !isWindowFocused ||
        !isScreenOn ||
        adaptiveDowngradeTier == AmbientMotionTier.FROZEN
    ) {
        return ResolvedAmbientPolicy(
            tier = AmbientMotionTier.FROZEN,
            targetFps = 0f,
            strengthMultiplier = 0f,
            isReducedMotionFreeze = reduceMotionFreeze
        )
    }

    val tier = if (
        mode == LivingBackgroundMode.REDUCED ||
        adaptiveDowngradeTier == AmbientMotionTier.REDUCED
    ) {
        AmbientMotionTier.REDUCED
    } else {
        AmbientMotionTier.FULL
    }

    val amplitude = LivingBudget.effectiveMultiplier(
        strength = strength,
        mode = mode,
        tier = tier
    )

    return ResolvedAmbientPolicy(
        tier = tier,
        targetFps = fps,
        strengthMultiplier = amplitude,
        isReducedMotionFreeze = false
    )
}

/**
 * Tracks recent draw-frame durations (zero allocations) and downgrades FULL -> REDUCED -> FROZEN
 * whenever p95 frame time stays above 12ms continuously for 3 seconds.
 */
class FrameTimeP95Monitor(
    capacity: Int = 90,
    private val thresholdMs: Float = 12f,
    private val sustainMs: Float = 3000f
) {
    private val samples = FloatArray(capacity)
    private val scratch = FloatArray(capacity)
    private var writeIndex = 0
    private var sampleCount = 0
    private var overThresholdMs = 0f

    var currentTier: AmbientMotionTier = AmbientMotionTier.FULL
        private set

    fun recordFrame(drawTimeMs: Float, frameDeltaMs: Float): AmbientMotionTier {
        if (currentTier == AmbientMotionTier.FROZEN) return currentTier

        samples[writeIndex] = drawTimeMs.coerceAtLeast(0f)
        writeIndex = (writeIndex + 1) % samples.size
        if (sampleCount < samples.size) sampleCount++

        if (sampleCount >= 10) {
            val p95 = computeP95()
            if (p95 > thresholdMs) {
                overThresholdMs += frameDeltaMs.coerceIn(0f, 500f)
                if (overThresholdMs >= sustainMs) {
                    currentTier = when (currentTier) {
                        AmbientMotionTier.FULL -> AmbientMotionTier.REDUCED
                        AmbientMotionTier.REDUCED -> AmbientMotionTier.FROZEN
                        AmbientMotionTier.FROZEN -> AmbientMotionTier.FROZEN
                    }
                    resetWindow()
                }
            } else {
                overThresholdMs = 0f
            }
        }
        return currentTier
    }

    fun currentP95Ms(): Float = if (sampleCount == 0) 0f else computeP95()

    fun resetAll() {
        currentTier = AmbientMotionTier.FULL
        sampleCount = 0
        writeIndex = 0
        overThresholdMs = 0f
    }

    private fun resetWindow() {
        sampleCount = 0
        writeIndex = 0
        overThresholdMs = 0f
    }

    private fun computeP95(): Float {
        val n = sampleCount
        for (i in 0 until n) {
            scratch[i] = samples[i]
        }
        for (i in 1 until n) {
            val key = scratch[i]
            var j = i - 1
            while (j >= 0 && scratch[j] > key) {
                scratch[j + 1] = scratch[j]
                j--
            }
            scratch[j + 1] = key
        }
        val idx = ((n - 1) * 0.95f).toInt().coerceIn(0, n - 1)
        return scratch[idx]
    }
}
