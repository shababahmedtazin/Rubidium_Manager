package com.shabab.rubidium.data.real.utility

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * W4.6 — pure math for the sensor utilities (Compass, Bubble level,
 * Lux meter, Magnet detector, Altimeter), kept out of the composables
 * so it is unit-testable.
 */

/** 16-wind compass rose. */
private val CARDINAL_16 = listOf(
    "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
    "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"
)

/** Heading (0–360) to 16-wind cardinal, e.g. 11.25°–33.75° is NNE. */
fun cardinal16(deg: Float): String {
    val normalized = ((deg % 360f) + 360f) % 360f
    return CARDINAL_16[((normalized + 11.25f) / 22.5f).toInt() % 16]
}

/**
 * Circular low-pass filter for headings (alpha 0.15, spec W4.6).
 * Filters sin/cos so the 359°↔0° wrap does not swing the needle.
 * [filteredSin]/[filteredCos] are the running state; pass 0/0 for the
 * first sample to seed directly. Returns the filtered heading 0–360.
 */
fun circularLowPass(
    filteredSin: Float,
    filteredCos: Float,
    newDeg: Float,
    alpha: Float = 0.15f
): Triple<Float, Float, Float> {
    val rad = Math.toRadians(newDeg.toDouble())
    val newSin = kotlin.math.sin(rad).toFloat()
    val newCos = kotlin.math.cos(rad).toFloat()
    if (filteredSin == 0f && filteredCos == 0f) {
        return Triple(newSin, newCos, ((newDeg % 360f) + 360f) % 360f)
    }
    val s = filteredSin + alpha * (newSin - filteredSin)
    val c = filteredCos + alpha * (newCos - filteredCos)
    val deg = ((Math.toDegrees(atan2(s.toDouble(), c.toDouble())).toFloat()) + 360f) % 360f
    return Triple(s, c, deg)
}

/**
 * Bubble-level angles from a gravity vector (gx, gy, gz) in m/s².
 * Same mapping the frontend shipped (physically verified: tilting the
 * right edge down moves the bubble left, tilting the top away moves it
 * down — the bubble seeks the high side):
 *  xDeg (roll)  = atan2(−gx, |g|)
 *  yDeg (pitch) = atan2(gy, hypot(gx, gz))
 * Flat on a table gives (0, 0). Note the W4 prompt's formulas swap
 * these two axes, which would drive the bubble the wrong way; the
 * mapping above is kept and pinned by unit tests.
 */
fun bubbleAngles(gx: Float, gy: Float, gz: Float): Pair<Float, Float> {
    val norm = hypot(hypot(gx, gy), gz).coerceAtLeast(0.001f)
    val xDeg = Math.toDegrees(atan2(-gx.toDouble(), norm.toDouble())).toFloat()
    val yDeg = Math.toDegrees(atan2(gy.toDouble(), hypot(gx, gz).toDouble())).toFloat()
    return xDeg to yDeg
}

/** Welford running mean (numerically stable; spec W4.6 Lux avg). */
class Welford {
    var count: Int = 0
        private set
    var mean: Float = 0f
        private set

    fun add(x: Float) {
        count += 1
        mean += (x - mean) / count
    }

    fun reset() {
        count = 0
        mean = 0f
    }
}

/** Exponential smoothing: current + alpha * (sample − current). */
fun exponentialSmooth(current: Float, sample: Float, alpha: Float): Float =
    current + alpha * (sample - current)

/**
 * Sea-level reference pressure from a known altitude (spec W4.6):
 * seaLevel = p / (1 − h/44330)^5.255.
 */
fun seaLevelFromKnownAltitude(pressureHpa: Float, knownAltitudeM: Float): Float {
    val factor = (1.0 - (knownAltitudeM / 44_330.0)).coerceAtLeast(0.1)
    return (pressureHpa / factor.pow(5.255)).toFloat()
}

/** Lux reference bands (spec W4.6). */
data class LuxBand(val label: String, val description: String)

fun luxReference(lux: Float): LuxBand = when {
    lux < 10f -> LuxBand("Dark", "Candlelight / dim night room (<10 lx)")
    lux < 200f -> LuxBand("Dim", "Dim room / hallway lighting (10–200 lx)")
    lux < 500f -> LuxBand("Indoor", "Living room lighting (200–500 lx)")
    lux < 1_000f -> LuxBand("Bright office", "Workstation / classroom lighting (500–1,000 lx)")
    lux < 30_000f -> LuxBand("Daylight", "Outdoor daylight (1,000–30,000 lx)")
    else -> LuxBand("Direct sun", "Direct sunlight (>30,000 lx)")
}

/** 2-axis bubble offset: clamp(angle/10°) to ±0.85 of the circle radius. */
fun bubbleOffsetFraction(angleDeg: Float): Float =
    (angleDeg / 10f).coerceIn(-0.85f, 0.85f)

/** Round a pressure reading to the 0.01 hPa display resolution. */
fun roundHpa(hpa: Float): Float = (hpa * 100f).roundToInt() / 100f
