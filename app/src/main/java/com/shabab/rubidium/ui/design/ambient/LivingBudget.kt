package com.shabab.rubidium.ui.design.ambient

import androidx.compose.runtime.Immutable
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength

/**
 * Immutable data holder with Subtle budget limits from the LIVING RULEBOOK and the active
 * strengthMultiplier (Subtle 1.0, Balanced 1.5, Vivid 2.0, hard-capped at 2.0x).
 * Effects call [amplitude] instead of hardcoding amplitudes.
 */
@Immutable
data class LivingBudget(
    val maxMeanLumaSwing: Float = BASE_LUMA_SWING_BUDGET,
    val maxFlameLumaSwing: Float = FLAME_LUMA_SWING_BUDGET,
    val maxSimultaneousFeatures: Int = MAX_MOVING_FEATURES,
    val minEventGapSec: Float = TRAVELING_INTERVAL_SEC,
    val maxGpuMs: Float = GPU_COST_BUDGET_MS,
    val strengthMultiplier: Float = 1.0f
) {
    val cappedMultiplier: Float
        get() = strengthMultiplier.coerceIn(0f, MAX_STRENGTH_MULTIPLIER)

    /**
     * Scales a Subtle [base] amplitude by the active [cappedMultiplier], hard-capped at 2x.
     */
    fun amplitude(base: Float): Float {
        val safeBase = base.coerceAtLeast(0f)
        return (safeBase * cappedMultiplier).coerceIn(0f, safeBase * MAX_STRENGTH_MULTIPLIER)
    }

    fun breathAmplitude(isFlame: Boolean): Float = amplitude(
        if (isFlame) maxFlameLumaSwing else maxMeanLumaSwing
    )

    fun travelingAmplitude(): Float = amplitude(TRAVELING_LUMA_BUDGET)

    fun emberAmplitude(): Float = amplitude(EMBER_ALPHA_BUDGET)

    companion object {
        // Breathing periods (4-6s for standard/flame breath, 8-14s for metal drift)
        const val BREATH_CYCLE_SEC = 5.0f
        const val HIVE_BREATH_CYCLE_SEC = 6.0f
        const val METAL_DRIFT_CYCLE_SEC = 11.0f

        // At most 2 moving features visible: the breath + 1 traveling event
        const val MAX_MOVING_FEATURES = 2
        const val TRAVELING_INTERVAL_SEC = 10.5f
        const val TRAVELING_ACTIVE_WINDOW_SEC = 4.2f

        // Hive pulse ring & legibility rulebook values
        const val HIVE_PULSE_INTERVAL_SEC = 8.0f
        const val HIVE_PULSE_SPEED_DP_PER_SEC = 200.0f
        const val HIVE_PULSE_SIGMA_DP = 64.0f
        const val HIVE_PULSE_EXTRA_ALPHA = 0.12f
        const val HIVE_BREATH_LINE_MOD = 0.10f
        const val HIVE_ORIGIN_GLOW_MAX_RADIUS_DP = 320.0f
        const val HIVE_LIST_ROW_MAX_LINE_ALPHA = 0.12f
        const val HIVE_LEGIBILITY_TOP_FRAC = 0.30f
        const val HIVE_LEGIBILITY_BOTTOM_MASK = 0.25f

        // Strength hard cap (Subtle = 1x, Balanced = 1.5x, Vivid = 2x max)
        const val MAX_STRENGTH_MULTIPLIER = 2.0f

        // Subtle budget ceilings
        const val BASE_LUMA_SWING_BUDGET = 0.03f
        const val FLAME_LUMA_SWING_BUDGET = 0.05f
        const val TRAVELING_LUMA_BUDGET = 0.024f
        const val EMBER_ALPHA_BUDGET = 0.28f

        // Atomic Rubidium metal & satin rulebook values
        const val ATOMIC_CONTRAST_BREATH_SEC = 8.0f
        const val ATOMIC_CONTRAST_MOD = 0.03f
        const val ATOMIC_SATIN_LUMA_AMP = 0.025f
        const val ATOMIC_NO_SENSOR_DRIFT_SEC = 14.0f
        const val ATOMIC_PASSING_LIGHT_INTERVAL_SEC = 12.0f
        const val ATOMIC_PASSING_LIGHT_DURATION_SEC = 1.8f
        const val ATOMIC_PASSING_LIGHT_WIDTH_FRAC = 0.28f
        const val ATOMIC_PASSING_LIGHT_LUMA_PEAK = 0.04f
        const val ATOMIC_FALLBACK_PAN_SEC = 20.0f
        const val ATOMIC_FALLBACK_PAN_FRAC = 0.06f
        const val ATOMIC_LIGHT_TEXT_SAFE_LUMA = 0.556f // L*80 (#BFC5CD)
        const val ATOMIC_DARK_TEXT_SAFE_LUMA = 0.071f  // L*32
        const val ATOMIC_MAX_CHROMA_OFFSET = 4f / 255f

        // Atomic Rubidium device-tilt specular travel cap
        const val TILT_SPECULAR_SHIFT_MAX = 0.22f

        // Restrained Rubidium Flame rulebook values
        const val FLAME_BREATH_CYCLE_SEC = 5.5f
        const val FLAME_HEIGHT_BREATH_MOD = 0.06f
        const val FLAME_ALPHA_BREATH_MOD = 0.10f
        const val FLAME_REGION_HEIGHT_FRAC = 0.28f
        const val FLAME_REGION_MAX_DP = 240.0f
        const val FLAME_DARK_ALPHA_CAP = 0.34f
        const val FLAME_LIGHT_ALPHA_CAP = 0.20f
        const val FLAME_HEAT_BED_ALPHA = 0.14f
        const val FLAME_GUST_MIN_INTERVAL_SEC = 9.0f
        const val FLAME_GUST_MAX_INTERVAL_SEC = 14.0f
        const val FLAME_GUST_DURATION_SEC = 2.4f
        const val FLAME_GUST_HEIGHT_BOOST = 0.12f
        const val FLAME_EMBER_MAX_COUNT = 8
        const val FLAME_EMBER_FALLBACK_MAX_COUNT = 6
        const val FLAME_EMBER_SPAWN_INTERVAL_SEC = 1.2f
        const val FLAME_EMBER_MAX_ALPHA = 0.60f
        const val FLAME_EMBER_MAX_HEIGHT_FRAC = 0.40f
        const val FLAME_PLATE_LINE_ALPHA = 0.32f

        // Frame GPU ceiling
        const val GPU_COST_BUDGET_MS = 1.5f

        val Subtle = LivingBudget(strengthMultiplier = 1.0f)

        fun forPolicy(
            strength: LivingStrength,
            mode: LivingBackgroundMode,
            tier: AmbientMotionTier
        ): LivingBudget = LivingBudget(
            strengthMultiplier = effectiveMultiplier(strength, mode, tier)
        )

        fun effectiveMultiplier(
            strength: LivingStrength,
            mode: LivingBackgroundMode,
            tier: AmbientMotionTier
        ): Float {
            if (mode == LivingBackgroundMode.OFF || tier == AmbientMotionTier.FROZEN) {
                return 0f
            }
            val baseStrength = strength.multiplier.coerceIn(0f, MAX_STRENGTH_MULTIPLIER)
            val tierFactor = if (tier == AmbientMotionTier.REDUCED) 0.5f else 1.0f
            return (baseStrength * tierFactor).coerceIn(0f, MAX_STRENGTH_MULTIPLIER)
        }

        fun hivePulseRadiusDp(timeSec: Float): Float {
            val cycleT = ((timeSec % HIVE_PULSE_INTERVAL_SEC) + HIVE_PULSE_INTERVAL_SEC) % HIVE_PULSE_INTERVAL_SEC
            return cycleT * HIVE_PULSE_SPEED_DP_PER_SEC
        }

        fun hiveLegibilityVerticalMask(uvY: Float): Float {
            val y = uvY.coerceIn(0f, 1f)
            if (y <= HIVE_LEGIBILITY_TOP_FRAC) return 1f
            val t = ((y - HIVE_LEGIBILITY_TOP_FRAC) / (1f - HIVE_LEGIBILITY_TOP_FRAC)).coerceIn(0f, 1f)
            val s = t * t * (3f - 2f * t)
            return 1f + (HIVE_LEGIBILITY_BOTTOM_MASK - 1f) * s
        }

        fun hiveLineAlpha(
            baseLineAlpha: Float,
            breathSample: Float,
            ringEnvelope: Float,
            uvX: Float,
            uvY: Float,
            budget: LivingBudget
        ): Float {
            val breathLineMod = budget.amplitude(HIVE_BREATH_LINE_MOD)
            val pulseExtra = budget.amplitude(HIVE_PULSE_EXTRA_ALPHA)
            val breathMult = (1f + breathLineMod * breathSample.coerceIn(-1f, 1f)).coerceAtLeast(0f)
            val vMask = hiveLegibilityVerticalMask(uvY)
            val raw = (baseLineAlpha * breathMult + pulseExtra * ringEnvelope.coerceIn(0f, 1f)) * vMask

            val vZone = (((uvY - 0.24f) / (0.30f - 0.24f)).coerceIn(0f, 1f)).let { it * it * (3f - 2f * it) }
            val dx = kotlin.math.abs(uvX - 0.5f)
            val hZone = 1f - (((dx - 0.45f) / (0.49f - 0.45f)).coerceIn(0f, 1f)).let { it * it * (3f - 2f * it) }
            val inListTextZone = vZone * hZone
            val capped = minOf(raw, HIVE_LIST_ROW_MAX_LINE_ALPHA)
            return raw + (capped - raw) * inListTextZone
        }

        /**
         * Single "light catching the metal" event every 12s, eased over 1.8s.
         * Returns progress in [0..1] while crossing the screen, or -1f during rest.
         */
        fun atomicPassingLightProgress(timeSec: Float): Float {
            val mod = ((timeSec % ATOMIC_PASSING_LIGHT_INTERVAL_SEC) + ATOMIC_PASSING_LIGHT_INTERVAL_SEC) %
                ATOMIC_PASSING_LIGHT_INTERVAL_SEC
            if (mod > ATOMIC_PASSING_LIGHT_DURATION_SEC) return -1f
            return Breath.cubicBezier045(mod / ATOMIC_PASSING_LIGHT_DURATION_SEC)
        }

        /**
         * Evaluates the soft-edged 8-stop metal environment stripe ramp env(s) for [s] (repeating).
         * Light stops: L80..L97 (#BFC5CD..#F7F8FA); Dark stops: L14..L44 (#14171B..#4B525D).
         */
        fun atomicEnvRampArgb(s: Float, isDark: Boolean, textSafeClamp: Boolean = false): Int {
            val pos = floatArrayOf(0.00f, 0.18f, 0.30f, 0.36f, 0.50f, 0.68f, 0.74f, 1.00f)
            val lightStops = intArrayOf(
                0xFFF7F8FA.toInt(),
                0xFFE3E7EB.toInt(),
                0xFFC9CED5.toInt(),
                0xFFF7F8FA.toInt(),
                0xFFDDE1E6.toInt(),
                0xFFBFC5CD.toInt(),
                0xFFEBEEF2.toInt(),
                0xFFF3F5F8.toInt()
            )
            val darkStops = intArrayOf(
                0xFF4B525D.toInt(),
                0xFF3A4049.toInt(),
                0xFF21252C.toInt(),
                0xFF4B525D.toInt(),
                0xFF333942.toInt(),
                0xFF14171B.toInt(),
                0xFF424852.toInt(),
                0xFF474E59.toInt()
            )
            val stops = if (isDark) darkStops else lightStops
            val wrapped = ((s % 1f) + 1f) % 1f
            var i0 = 0
            var i1 = stops.lastIndex
            var frac = 0f
            for (i in 0 until pos.lastIndex) {
                if (wrapped >= pos[i] && wrapped <= pos[i + 1]) {
                    i0 = i
                    i1 = i + 1
                    val span = (pos[i + 1] - pos[i]).coerceAtLeast(1e-4f)
                    val t = ((wrapped - pos[i]) / span).coerceIn(0f, 1f)
                    frac = t * t * (3f - 2f * t)
                    break
                }
            }
            val c0 = stops[i0]
            val c1 = stops[i1]
            var r = lerpChan((c0 ushr 16) and 0xFF, (c1 ushr 16) and 0xFF, frac)
            var g = lerpChan((c0 ushr 8) and 0xFF, (c1 ushr 8) and 0xFF, frac)
            var b = lerpChan(c0 and 0xFF, c1 and 0xFF, frac)
            if (textSafeClamp) {
                if (!isDark) {
                    // Never go below L80 (#BFC5CD = 191, 197, 205)
                    r = r.coerceAtLeast(191f)
                    g = g.coerceAtLeast(197f)
                    b = b.coerceAtLeast(205f)
                } else {
                    // Never go above L32 (#424852 = 66, 72, 82)
                    r = r.coerceAtMost(66f)
                    g = g.coerceAtMost(72f)
                    b = b.coerceAtMost(82f)
                }
            }
            return (0xFF shl 24) or
                (r.toInt().coerceIn(0, 255) shl 16) or
                (g.toInt().coerceIn(0, 255) shl 8) or
                b.toInt().coerceIn(0, 255)
        }

        private fun lerpChan(a: Int, b: Int, t: Float): Float = a + (b - a) * t

        fun breathAmplitude(
            isFlame: Boolean,
            strength: LivingStrength,
            mode: LivingBackgroundMode,
            tier: AmbientMotionTier
        ): Float = forPolicy(strength, mode, tier).breathAmplitude(isFlame)

        fun travelingAmplitude(
            strength: LivingStrength,
            mode: LivingBackgroundMode,
            tier: AmbientMotionTier
        ): Float = forPolicy(strength, mode, tier).travelingAmplitude()

        fun emberAmplitude(
            strength: LivingStrength,
            mode: LivingBackgroundMode,
            tier: AmbientMotionTier
        ): Float = forPolicy(strength, mode, tier).emberAmplitude()

        fun cubicBezier045(t: Float): Float = Breath.cubicBezier045(t)

        fun breathWave(timeSec: Float, cycleSec: Float = BREATH_CYCLE_SEC): Float =
            Breath.toUnitRange(Breath.sampleAt(timeSec, cycleSec))

        fun flameRegionHeightPx(screenHeightPx: Float, maxRegionPx: Float): Float =
            minOf(screenHeightPx * FLAME_REGION_HEIGHT_FRAC, maxRegionPx).coerceAtLeast(1f)

        /**
         * One gust every 9..14s: a +12% height wave travels left to right over 2.4s.
         * Returns eased wave progress in [0..1] when active, or -1f during calm intervals.
         */
        fun flameGustProgress(timeSec: Float): Float {
            if (timeSec < 0f) return -1f
            // 4 deterministic intervals with calm gaps 9.4s, 11.8s, 13.5s, 10.6s (all strictly in 9..14s)
            val dur = FLAME_GUST_DURATION_SEC
            val macroPeriod = 54.9f
            val t = ((timeSec % macroPeriod) + macroPeriod) % macroPeriod
            val start = when {
                t >= 2.0f && t <= 2.0f + dur -> 2.0f
                t >= 13.8f && t <= 13.8f + dur -> 13.8f
                t >= 28.0f && t <= 28.0f + dur -> 28.0f
                t >= 43.9f && t <= 43.9f + dur -> 43.9f
                else -> return -1f
            }
            return Breath.cubicBezier045((t - start) / dur)
        }

        fun flameEmberHash01(slot: Int, generation: Int, salt: Int): Float {
            var x = slot * 374761393 + generation * 668265263 + salt * 1442695041
            x = (x xor (x ushr 13)) * 1274126177
            x = x xor (x ushr 16)
            return ((x ushr 8) and 0xFFFF) / 65535f
        }

        /**
         * Single traveling event envelope spaced at least TRAVELING_INTERVAL_SEC (>= 9s) apart.
         * Returns progress in [0..1] when active, or -1f during calm rest intervals.
         */
        fun travelingEventProgress(timeSec: Float): Float {
            val mod = ((timeSec % TRAVELING_INTERVAL_SEC) + TRAVELING_INTERVAL_SEC) % TRAVELING_INTERVAL_SEC
            if (mod > TRAVELING_ACTIVE_WINDOW_SEC) return -1f
            return Breath.cubicBezier045(mod / TRAVELING_ACTIVE_WINDOW_SEC)
        }
    }
}
