package com.shabab.rubidium.data.real.camera

import java.util.Locale
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * W5.1 — pure camera math. No Android imports: unit-tested on the JVM.
 *
 * Every number shown in the Camera module that is *derived* (crop factor,
 * 35 mm equivalent, pixel size, angle of view, role) comes from here, so
 * the derivations are pinned by [CameraMathTest] and the reader only
 * formats the raw characteristics.
 */
object CameraMath {

    /** Full-frame diagonal used for the 35 mm crop factor (mm). */
    const val FULL_FRAME_DIAGONAL_MM = 43.27

    /** Vidicon-tube convention: a "1/x-inch" sensor has diagonal ≈ 16/x mm. */
    const val VIDICON_MM_PER_INCH = 16.0

    enum class Facing { BACK, FRONT, EXTERNAL }

    enum class CameraRole(val label: String) {
        MAIN("Main"),
        ULTRA_WIDE("Ultra-wide"),
        SHORT_TELEPHOTO("Short telephoto"),
        TELEPHOTO("Telephoto"),
        MACRO("Macro"),
        FRONT("Front"),
        EXTERNAL("External")
    }

    /**
     * Role classifier (estimated, pure fun — labelled as such in the UI
     * contract). Back cameras by 35 mm-equivalent focal length:
     * <20 mm ultra-wide, 20–35 main, 36–70 short telephoto, >70
     * telephoto; macro when the minimum focus distance is > 15
     * diopters (≈ <6.5 cm) and the equivalent focal length is < 35 mm.
     */
    fun classifyRole(facing: Facing, eqFocalMm: Double?, minFocusDiopters: Float?): CameraRole {
        if (facing == Facing.EXTERNAL) return CameraRole.EXTERNAL
        if (facing == Facing.FRONT) return CameraRole.FRONT
        if (eqFocalMm == null) return CameraRole.MAIN
        if ((minFocusDiopters ?: 0f) > 15f && eqFocalMm < 35.0) return CameraRole.MACRO
        return when {
            eqFocalMm < 20.0 -> CameraRole.ULTRA_WIDE
            eqFocalMm <= 35.0 -> CameraRole.MAIN
            eqFocalMm <= 70.0 -> CameraRole.SHORT_TELEPHOTO
            else -> CameraRole.TELEPHOTO
        }
    }

    /** Megapixels from a pixel-array size. */
    fun megapixels(widthPx: Int, heightPx: Int): Double =
        widthPx.toDouble() * heightPx.toDouble() / 1_000_000.0

    /** Sensor diagonal in mm from its physical size. */
    fun sensorDiagonalMm(widthMm: Float, heightMm: Float): Double =
        hypot(widthMm.toDouble(), heightMm.toDouble())

    /** Crop factor vs full frame (43.27 mm diagonal). */
    fun cropFactor(sensorDiagonalMm: Double): Double =
        if (sensorDiagonalMm > 0.0) FULL_FRAME_DIAGONAL_MM / sensorDiagonalMm else Double.NaN

    /** 35 mm-equivalent focal length. */
    fun equivalentFocalMm(focalMm: Float, cropFactor: Double): Double =
        focalMm.toDouble() * cropFactor

    /** Native pixel size in µm. */
    fun pixelSizeUm(physicalWidthMm: Float, pixelArrayWidthPx: Int): Double =
        if (pixelArrayWidthPx > 0) physicalWidthMm.toDouble() * 1000.0 / pixelArrayWidthPx else Double.NaN

    /**
     * "1/x-inch" marketing size from the sensor diagonal (vidicon
     * convention: diagonal ≈ 16/x mm, so x = 16 / diagonalMm).
     */
    fun inchTypeDenominator(sensorDiagonalMm: Double): Double =
        if (sensorDiagonalMm > 0.0) VIDICON_MM_PER_INCH / sensorDiagonalMm else Double.NaN

    /** Angle of view in degrees for a sensor dimension and focal length. */
    fun angleOfViewDeg(sensorDimensionMm: Double, focalMm: Double): Double {
        if (focalMm <= 0.0 || sensorDimensionMm <= 0.0) return Double.NaN
        return Math.toDegrees(2.0 * atan(sensorDimensionMm / (2.0 * focalMm)))
    }

    /** Minimum focus distance in cm from diopters (0 ⇒ fixed focus). */
    fun minFocusCm(diopters: Float): Double? =
        if (diopters > 0f) 100.0 / diopters else null

    /** Exposure time in nanoseconds → "1/xxx s" or "y.y s". */
    fun formatExposureTimeNs(nanos: Long): String {
        if (nanos <= 0L) return "—"
        return if (nanos < 1_000_000_000L) {
            val denom = (1_000_000_000.0 / nanos).roundToInt()
            "1/$denom s"
        } else {
            val seconds = nanos / 1_000_000_000.0
            if (seconds == seconds.toLong().toDouble()) "${seconds.toLong()}.0 s"
            else "%.1f s".format(Locale.US, seconds)
        }
    }

    /** Exposure range → "1/16,000 s – 32.0 s". */
    fun formatExposureRange(minNs: Long, maxNs: Long): String =
        "${formatExposureTimeNs(minNs)} – ${formatExposureTimeNs(maxNs)}"

    /** EV compensation range → "±3.0 EV" (step is a rational numerator/denominator). */
    fun formatEvRange(minEv: Int, maxEv: Int, stepNumerator: Int, stepDenominator: Int): String {
        if (stepDenominator == 0) return "—"
        val step = stepNumerator.toDouble() / stepDenominator
        val maxAbs = maxOf(kotlin.math.abs(minEv), kotlin.math.abs(maxEv)) * step
        return "±%.1f EV".format(Locale.US, maxAbs)
    }

    /** Camera2 hardware level → pill label. 4 (EXTERNAL) is not in the model enum; see [mapHardwareLevelName]. */
    fun mapHardwareLevelName(level: Int): String = when (level) {
        2 -> "LEGACY"
        0 -> "LIMITED"
        1 -> "FULL"
        3 -> "LEVEL_3"
        4 -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    /** Colour filter arrangement code → name. */
    fun cfaName(code: Int?): String = when (code) {
        0 -> "RGGB"
        1 -> "GRBG"
        2 -> "GBRG"
        3 -> "BGGR"
        4 -> "RGB"
        5 -> "MONO"
        6 -> "NIR"
        else -> "—"
    }

    /** Aperture f-number → "f/1.88". */
    fun formatAperture(fNumber: Float): String = "f/%.2f".format(Locale.US, fNumber)

    /** Focal length in mm → "5.58 mm". */
    fun formatFocalMm(focalMm: Float): String = "%.2f mm".format(Locale.US, focalMm)

    /** Megapixels → "50.3 MP". */
    fun formatMp(megapixels: Double): String = "%.1f MP".format(Locale.US, megapixels)

    /** Pixel size → "1.0 µm". */
    fun formatPixelUm(pixelUm: Double): String = "%.2f µm".format(Locale.US, pixelUm)
}
