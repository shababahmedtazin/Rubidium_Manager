package com.shabab.rubidium.ui.design.ambient

import android.util.Log
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.model.AmbientKind
import kotlin.math.max
import kotlin.math.min

/**
 * Debug-only telemetry guard per LIVING RULEBOOK.
 * Samples the ambient effect's mean luminance once per second over a full breath, logs a warning
 * if luminance swing or simultaneous feature count exceeds [LivingBudget], and logs p95 frame cost.
 * Zero-allocation during draw; completely inert in release builds.
 */
class BudgetGuard(
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val logger: (isWarning: Boolean, tag: String, message: String) -> Unit = { warn, tag, msg ->
        if (warn) Log.w(tag, msg) else Log.d(tag, msg)
    }
) {
    private var lastSampleSec: Float = -1f
    private var windowStartSec: Float = 0f
    private var minSampledLuma: Float = Float.POSITIVE_INFINITY
    private var maxSampledLuma: Float = Float.NEGATIVE_INFINITY
    private var peakObservedFeatures: Int = 0
    private var sampleCountInWindow: Int = 0

    var violationCount: Int = 0
        private set

    fun reset() {
        lastSampleSec = -1f
        windowStartSec = 0f
        minSampledLuma = Float.POSITIVE_INFINITY
        maxSampledLuma = Float.NEGATIVE_INFINITY
        peakObservedFeatures = 0
        sampleCountInWindow = 0
        violationCount = 0
    }

    /**
     * Called from draw scope with zero allocations. Only samples once per second of ambient time
     * in debug builds.
     */
    fun maybeSample(
        kind: AmbientKind,
        clockSec: Float,
        breathPeriodSec: Float,
        meanLuminance: Float,
        simultaneousFeatures: Int,
        budget: LivingBudget,
        isFlame: Boolean,
        p95FrameCostMs: Float
    ) {
        if (!isDebugBuild || kind == AmbientKind.NONE) return

        if (lastSampleSec < 0f || clockSec < lastSampleSec) {
            lastSampleSec = clockSec
            windowStartSec = clockSec
            minSampledLuma = meanLuminance
            maxSampledLuma = meanLuminance
            peakObservedFeatures = simultaneousFeatures
            sampleCountInWindow = 1
            checkFeatureBudget(kind, simultaneousFeatures, budget)
            return
        }

        if (clockSec - lastSampleSec < SAMPLE_INTERVAL_SEC) return
        lastSampleSec = clockSec

        minSampledLuma = min(minSampledLuma, meanLuminance)
        maxSampledLuma = max(maxSampledLuma, meanLuminance)
        peakObservedFeatures = max(peakObservedFeatures, simultaneousFeatures)
        sampleCountInWindow++

        checkFeatureBudget(kind, simultaneousFeatures, budget)

        val windowSpan = clockSec - windowStartSec
        if (windowSpan >= breathPeriodSec && sampleCountInWindow >= 2) {
            val observedSwing = (maxSampledLuma - minSampledLuma).coerceAtLeast(0f)
            val allowedSwing = budget.breathAmplitude(isFlame)
            if (observedSwing > allowedSwing + SWING_TOLERANCE) {
                violationCount++
                logger(
                    true,
                    TAG,
                    "Ambient[$kind] breath luminance swing %.4f exceeded budget %.4f (mult=%.2fx)"
                        .format(observedSwing, allowedSwing, budget.cappedMultiplier)
                )
            }

            val overGpu = p95FrameCostMs > budget.maxGpuMs
            if (overGpu) {
                violationCount++
            }
            logger(
                overGpu,
                TAG,
                "Ambient[$kind] p95 frame cost=%.2fms (budget=%.2fms), swing=%.4f/%.4f, features=%d/%d"
                    .format(
                        p95FrameCostMs,
                        budget.maxGpuMs,
                        observedSwing,
                        allowedSwing,
                        peakObservedFeatures,
                        budget.maxSimultaneousFeatures
                    )
            )

            windowStartSec = clockSec
            minSampledLuma = meanLuminance
            maxSampledLuma = meanLuminance
            peakObservedFeatures = simultaneousFeatures
            sampleCountInWindow = 1
        }
    }

    private fun checkFeatureBudget(
        kind: AmbientKind,
        simultaneousFeatures: Int,
        budget: LivingBudget
    ) {
        if (simultaneousFeatures > budget.maxSimultaneousFeatures) {
            violationCount++
            logger(
                true,
                TAG,
                "Ambient[$kind] simultaneous features $simultaneousFeatures exceeded budget ${budget.maxSimultaneousFeatures}"
            )
        }
    }

    companion object {
        private const val TAG = "RubidiumBudgetGuard"
        private const val SAMPLE_INTERVAL_SEC = 1.0f
        private const val SWING_TOLERANCE = 0.0025f
    }
}
