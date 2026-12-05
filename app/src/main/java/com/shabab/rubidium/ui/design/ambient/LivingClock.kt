package com.shabab.rubidium.ui.design.ambient

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos

/**
 * Single shared ambient clock driven once inside AmbientHost per LIVING RULEBOOK.
 * [timeSeconds] is backed by snapshot state and must ONLY be read inside a draw scope
 * (never during composition).
 */
object LivingClock {
    private val _timeSecondsState = mutableFloatStateOf(0f)
    private val _suppressionCount = mutableIntStateOf(0)

    /**
     * Elapsed ambient clock time in seconds. Read ONLY inside draw scope.
     */
    val timeSeconds: Float
        get() = _timeSecondsState.floatValue

    val isSuppressed: Boolean
        get() = _suppressionCount.intValue > 0

    @Volatile
    var lastFrameDeltaMs: Float = 16.67f
        private set

    @Volatile
    var isStaticFrame: Boolean = false
        private set

    fun readTimeSec(): Float = timeSeconds

    fun acquireSuppression() {
        _suppressionCount.intValue += 1
    }

    fun releaseSuppression() {
        _suppressionCount.intValue = (_suppressionCount.intValue - 1).coerceAtLeast(0)
    }

    @Composable
    internal fun Drive(policy: ResolvedAmbientPolicy) {
        val suppressed = isSuppressed
        LaunchedEffect(policy.tier, policy.targetFps, policy.isReducedMotionFreeze, suppressed) {
            isStaticFrame = suppressed ||
                policy.isReducedMotionFreeze ||
                policy.tier == AmbientMotionTier.FROZEN ||
                policy.targetFps <= 0f
            if (policy.isReducedMotionFreeze) {
                _timeSecondsState.floatValue = 0f
                return@LaunchedEffect
            }
            if (suppressed || policy.tier == AmbientMotionTier.FROZEN || policy.targetFps <= 0f) {
                return@LaunchedEffect
            }
            val minIntervalNs = (1_000_000_000L / policy.targetFps).toLong().coerceAtLeast(16_000_000L)
            var lastTickNs = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastTickNs == 0L) {
                        lastTickNs = frameNanos
                    } else {
                        val elapsedNs = frameNanos - lastTickNs
                        if (elapsedNs >= minIntervalNs) {
                            val deltaSec = (elapsedNs / 1_000_000_000f).coerceIn(0f, 0.25f)
                            lastFrameDeltaMs = deltaSec * 1000f
                            _timeSecondsState.floatValue += deltaSec
                            lastTickNs = frameNanos
                        }
                    }
                }
            }
        }
    }
}
