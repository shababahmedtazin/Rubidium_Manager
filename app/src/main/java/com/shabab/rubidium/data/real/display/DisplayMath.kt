package com.shabab.rubidium.data.real.display

import com.shabab.rubidium.data.model.DisplayCalibration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * W4.3 — pure display math. No Android framework calls, so every function
 * here is unit-tested (DisplayMathTest). The reader in this package feeds
 * these with values from Display / DisplayMetrics / WindowMetrics.
 */

data class PhysicalSize(
    val widthMm: Float,
    val heightMm: Float,
    val diagonalIn: Float,
    val diagonalMm: Float
)

data class DisplayModeInfo(
    val modeId: Int,
    val widthPx: Int,
    val heightPx: Int,
    val refreshHz: Float
) {
    /** "2392 × 1080 @ 120 Hz" — the label the module shows per mode. */
    val label: String get() = "$heightPx × $widthPx @ ${refreshHz.roundToInt()} Hz"
    /** "120 Hz" — the chip label in the supported-modes row. */
    val chipLabel: String get() = "${refreshHz.roundToInt()} Hz"
}

data class FrameStats(
    /** 1e9 / mean frame interval. */
    val measuredHz: Float,
    /** 1e9 / longest interval (slowest frame). */
    val minHz: Float,
    /** 1e9 / shortest interval (fastest frame). */
    val maxHz: Float,
    /** Frames slower than 1.5x the expected interval. */
    val jankFrames: Int,
    val sampleCount: Int
)

object DisplayMath {

    /** Standard Android density buckets; boundaries are the midpoints
     *  between neighbouring bucket dpi values (120/160/240/320/480/640). */
    fun densityBucket(densityDpi: Int): String = when {
        densityDpi <= 140 -> "ldpi"
        densityDpi <= 200 -> "mdpi"
        densityDpi <= 280 -> "hdpi"
        densityDpi <= 400 -> "xhdpi"
        densityDpi <= 560 -> "xxhdpi"
        else -> "xxxhdpi"
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    /** Height:width reduced by their greatest common divisor. */
    fun reduceAspect(heightPx: Int, widthPx: Int): Pair<Int, Int> {
        if (heightPx <= 0 || widthPx <= 0) return 1 to 1
        val g = gcd(heightPx, widthPx).coerceAtLeast(1)
        return (heightPx / g) to (widthPx / g)
    }

    /** "299 : 135 (2.21)" — reduced ratio plus its decimal. */
    fun aspectLabel(heightPx: Int, widthPx: Int): String {
        val (h, w) = reduceAspect(heightPx, widthPx)
        val decimal = if (widthPx > 0) heightPx.toFloat() / widthPx else 0f
        return "$h : $w (${"%.2f".format(decimal)})"
    }

    /** Physical size from pixel counts and dots-per-inch. All values are
     *  labelled Estimated in the UI: xdpi/ydpi are factory values, not a
     *  measured panel. */
    fun physicalSize(widthPx: Int, heightPx: Int, xdpi: Float, ydpi: Float): PhysicalSize {
        if (xdpi <= 0f || ydpi <= 0f || widthPx <= 0 || heightPx <= 0) {
            return PhysicalSize(0f, 0f, 0f, 0f)
        }
        val widthIn = widthPx / xdpi
        val heightIn = heightPx / ydpi
        val diagonalIn = hypot(widthIn, heightIn)
        return PhysicalSize(
            widthMm = widthIn * 25.4f,
            heightMm = heightIn * 25.4f,
            diagonalIn = diagonalIn,
            diagonalMm = diagonalIn * 25.4f
        )
    }

    /** Pixels per inch along the diagonal. */
    fun ppi(widthPx: Int, heightPx: Int, diagonalIn: Float): Float {
        if (diagonalIn <= 0f) return 0f
        return hypot(widthPx.toFloat(), heightPx.toFloat()) / diagonalIn
    }

    /** Dedupe modes by (width, height, rounded Hz), keep the first of each
     *  group, sort by refresh desc then pixel count desc. */
    fun dedupeSortModes(modes: List<DisplayModeInfo>): List<DisplayModeInfo> {
        val seen = LinkedHashMap<Triple<Int, Int, Int>, DisplayModeInfo>()
        for (mode in modes) {
            val key = Triple(mode.widthPx, mode.heightPx, mode.refreshHz.roundToInt())
            if (key !in seen) seen[key] = mode
        }
        return seen.values.sortedWith(
            compareByDescending<DisplayModeInfo> { it.refreshHz }
                .thenByDescending { it.widthPx * it.heightPx }
        )
    }

    /** "Variable (modes: 60/90/120)" when the current resolution offers
     *  more than one distinct refresh rate, else "Fixed". */
    fun vrrLabel(refreshRatesHz: List<Float>): String {
        val distinct = refreshRatesHz.map { it.roundToInt() }.distinct().sorted()
        return if (distinct.size > 1) {
            "Variable (modes: ${distinct.joinToString("/")})"
        } else {
            "Fixed"
        }
    }

    /** Frame-interval statistics for the refresh-rate test. [intervalsNs]
     *  are consecutive Choreographer frame deltas; [expectedHz] is the
     *  display's current refresh rate. Jank = a frame slower than 1.5x
     *  the expected interval. */
    fun frameIntervalStats(intervalsNs: List<Long>, expectedHz: Float): FrameStats {
        if (intervalsNs.isEmpty() || expectedHz <= 0f) {
            return FrameStats(0f, 0f, 0f, 0, intervalsNs.size)
        }
        val meanNs = intervalsNs.average()
        val minNs = intervalsNs.min()
        val maxNs = intervalsNs.max()
        val expectedNs = 1_000_000_000.0 / expectedHz
        val jank = intervalsNs.count { it > expectedNs * 1.5 }
        return FrameStats(
            measuredHz = (1_000_000_000.0 / meanNs).toFloat(),
            minHz = (1_000_000_000.0 / maxNs).toFloat(),
            maxHz = (1_000_000_000.0 / minNs).toFloat(),
            jankFrames = jank,
            sampleCount = intervalsNs.size
        )
    }

    /** "FHD+" / "QHD+" / … from the pixel width — a class label, not a
     *  manufacturer claim. */
    fun resolutionClassLabel(widthPx: Int): String = when {
        widthPx >= 1440 -> "QHD+"
        widthPx >= 1080 -> "FHD+"
        widthPx >= 720 -> "HD+"
        widthPx > 0 -> "SD"
        else -> "—"
    }

    // -- Calibration colour matrix -------------------------------------------
    //
    // The preview card's ColorFilter is built from the same neutral-relative
    // factors the per-channel preview used before, so the defaults
    // (DisplayCalibration()) are the identity matrix: brightness 0.78,
    // warmth 0.32, saturation 0.58, contrast 0.54 and gamma 0.50 are the
    // neutral positions. Gamma has no exact matrix form; it is approximated
    // by the tangent line to x^gamma at mid-grey (0.5) — a LUT-free
    // approximation, exact at gamma = 1.

    /** Neutral reference values — the defaults of [DisplayCalibration]. */
    object CalibrationNeutral {
        const val BRIGHTNESS: Float = 0.78f
        const val WARMTH: Float = 0.32f
        const val SATURATION: Float = 0.58f
        const val CONTRAST: Float = 0.54f
        const val GAMMA: Float = 0.50f
    }

    /**
     * 4x5 colour matrix (row-major, 20 floats) for
     * android.graphics.ColorMatrixColorFilter. Applying it to a colour is
     * [applyColorMatrix]. Returns the identity matrix for the default
     * calibration.
     */
    fun buildCalibrationMatrix(c: DisplayCalibration): FloatArray {
        val bright = (0.45f + c.brightness * 0.65f) / (0.45f + CalibrationNeutral.BRIGHTNESS * 0.65f)
        val sat = (0.35f + c.saturation * 1.15f) / (0.35f + CalibrationNeutral.SATURATION * 1.15f)
        val contrast = (0.65f + c.contrast * 0.7f) / (0.65f + CalibrationNeutral.CONTRAST * 0.7f)
        val gammaEff = (0.7f + c.gamma * 0.6f) / (0.7f + CalibrationNeutral.GAMMA * 0.6f)
        // Tangent to x^gammaEff at x = 0.5.
        val gammaSlope = gammaEff * 0.5f.pow(gammaEff - 1f)
        val gammaOffset = 0.5f.pow(gammaEff) - gammaSlope * 0.5f

        // Saturation matrix (luma weights), then contrast+gamma around 0.5,
        // then brightness scale, then warmth/tint offsets.
        val luma = floatArrayOf(0.299f, 0.587f, 0.114f)
        val scale = bright * contrast * gammaSlope
        val baseOffset = bright * (contrast * (gammaOffset - 0.5f) + 0.5f)
        val warmShift = (c.warmth - CalibrationNeutral.WARMTH) * 0.25f
        val tint = floatArrayOf(
            (c.redTint - 0.5f) * 0.35f + warmShift,
            (c.greenTint - 0.5f) * 0.35f,
            (c.blueTint - 0.5f) * 0.35f - warmShift
        )
        val m = FloatArray(20)
        for (row in 0..2) {
            for (col in 0..2) {
                val satCell = (if (row == col) sat else 0f) + (1f - sat) * luma[col]
                m[row * 5 + col] = scale * satCell
            }
            m[row * 5 + 3] = 0f
            m[row * 5 + 4] = baseOffset + tint[row]
        }
        m[15] = 0f
        m[16] = 0f
        m[17] = 0f
        m[18] = 1f
        m[19] = 0f
        return m
    }

    /** Applies a 4x5 matrix (as built by [buildCalibrationMatrix]) to one
     *  RGBA colour. Pure, so the preview swatches and the unit tests share it. */
    fun applyColorMatrix(matrix: FloatArray, r: Float, g: Float, b: Float, a: Float = 1f): FloatArray {
        require(matrix.size == 20) { "colour matrix must have 20 elements" }
        val out = FloatArray(4)
        val src = floatArrayOf(r, g, b, a)
        for (row in 0..3) {
            var v = matrix[row * 5 + 4]
            for (col in 0..3) v += matrix[row * 5 + col] * src[col]
            out[row] = v.coerceIn(0f, 1f)
        }
        return out
    }

    /** Absolute distance between two refresh rates, for the ±5% pass check. */
    fun refreshRateWithinPercent(measuredHz: Float, expectedHz: Float, percent: Float = 5f): Boolean {
        if (measuredHz <= 0f || expectedHz <= 0f) return false
        return abs(measuredHz - expectedHz) / expectedHz * 100f <= percent
    }

    /** Smallest positive interval helper for tests: 1e9 / hz. */
    fun expectedIntervalNs(hz: Float): Long =
        if (hz > 0f) (1_000_000_000.0 / hz).toLong() else 0L
}
