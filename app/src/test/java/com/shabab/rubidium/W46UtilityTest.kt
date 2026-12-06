package com.shabab.rubidium

import com.shabab.rubidium.data.real.utility.Welford
import com.shabab.rubidium.data.real.utility.bubbleAngles
import com.shabab.rubidium.data.real.utility.bubbleOffsetFraction
import com.shabab.rubidium.data.real.utility.cardinal16
import com.shabab.rubidium.data.real.utility.circularLowPass
import com.shabab.rubidium.data.real.utility.exponentialSmooth
import com.shabab.rubidium.data.real.utility.luxReference
import com.shabab.rubidium.data.real.utility.seaLevelFromKnownAltitude
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class W46UtilityTest {

    // cardinal16

    @Test
    fun cardinal16_winds() {
        assertEquals("N", cardinal16(0f))
        assertEquals("NNE", cardinal16(22.5f))
        assertEquals("NE", cardinal16(45f))
        assertEquals("ENE", cardinal16(67.5f))
        assertEquals("E", cardinal16(90f))
        assertEquals("ESE", cardinal16(112.5f))
        assertEquals("SE", cardinal16(135f))
        assertEquals("SSE", cardinal16(157.5f))
        assertEquals("S", cardinal16(180f))
        assertEquals("SSW", cardinal16(202.5f))
        assertEquals("SW", cardinal16(225f))
        assertEquals("WSW", cardinal16(247.5f))
        assertEquals("W", cardinal16(270f))
        assertEquals("WNW", cardinal16(292.5f))
        assertEquals("NW", cardinal16(315f))
        assertEquals("NNW", cardinal16(337.5f))
    }

    @Test
    fun cardinal16_wrapsAndBounds() {
        assertEquals("N", cardinal16(359f))
        assertEquals("N", cardinal16(360f))
        assertEquals("N", cardinal16(-5f))
        assertEquals("N", cardinal16(11f))
        assertEquals("NNE", cardinal16(12f))
    }

    // circularLowPass: wrap-safe, converges

    @Test
    fun circularLowPass_seedsFirstSample() {
        val (_, _, deg) = circularLowPass(0f, 0f, 350f)
        assertEquals(350f, deg, 0.001f)
    }

    @Test
    fun circularLowPass_wrapDoesNotSwing() {
        // Settled at 350°, a 10° reading must pull toward 0°, not toward 180°.
        var (s, c, deg) = circularLowPass(0f, 0f, 350f)
        repeat(20) {
            val next = circularLowPass(s, c, 10f)
            s = next.first
            c = next.second
            deg = next.third
        }
        // After 20 steps at alpha 0.15 the filter is close to 10°.
        assertTrue("deg=$deg should be near 10 (via 0)", deg < 30f || deg > 330f)
        assertTrue("deg=$deg must have crossed 0, not swung through 180", deg < 90f)
    }

    @Test
    fun circularLowPass_convergesToSteadyHeading() {
        var (s, c, deg) = circularLowPass(0f, 0f, 90f)
        repeat(40) {
            val next = circularLowPass(s, c, 90f)
            s = next.first
            c = next.second
            deg = next.third
        }
        assertEquals(90f, deg, 0.5f)
    }

    // bubbleAngles: flat = 0, tilt directions (bubble seeks the high side)

    @Test
    fun bubbleAngles_flatIsZero() {
        val (x, y) = bubbleAngles(0f, 0f, 9.8f)
        assertEquals(0f, x, 0.01f)
        assertEquals(0f, y, 0.01f)
    }

    @Test
    fun bubbleAngles_rightEdgeDown_movesBubbleLeft() {
        // Right edge down: gravity gains +x -> xDeg negative (bubble left).
        val (x, _) = bubbleAngles(4.9f, 0f, 8.49f)
        assertTrue("x=$x should be about -30", x < -25f && x > -35f)
    }

    @Test
    fun bubbleAngles_topAway_movesBubbleDown() {
        // Top edge away/down: gravity gains +y -> yDeg positive (bubble down).
        val (_, y) = bubbleAngles(0f, 4.9f, 8.49f)
        assertTrue("y=$y should be about +30", y > 25f && y < 35f)
    }

    @Test
    fun bubbleAngles_45degTilt() {
        val (x, y) = bubbleAngles(0f, 6.93f, 6.93f)
        assertEquals(0f, x, 0.01f)
        assertEquals(45f, y, 0.5f)
    }

    // Welford running mean

    @Test
    fun welford_meanMatchesNaive() {
        val w = Welford()
        val samples = floatArrayOf(10f, 20f, 30f, 40f, 100f)
        samples.forEach { w.add(it) }
        assertEquals(5, w.count)
        assertEquals(40f, w.mean, 0.001f)
    }

    @Test
    fun welford_reset() {
        val w = Welford()
        w.add(50f)
        w.add(60f)
        w.reset()
        assertEquals(0, w.count)
        assertEquals(0f, w.mean, 0.001f)
    }

    @Test
    fun welford_stableOnLargeValues() {
        val w = Welford()
        repeat(1000) { w.add(30_000f) }
        assertEquals(30_000f, w.mean, 0.01f)
    }

    // seaLevelFromKnownAltitude

    @Test
    fun seaLevel_zeroAltitudeIsPressure() {
        assertEquals(
            1013.25f,
            seaLevelFromKnownAltitude(1013.25f, 0f),
            0.01f
        )
    }

    @Test
    fun seaLevel_10mAbove() {
        // p=1013.25 at h=10m -> sea level ~1014.45 hPa.
        val sea = seaLevelFromKnownAltitude(1013.25f, 10f)
        assertTrue("sea=$sea", sea > 1014.3f && sea < 1014.6f)
    }

    @Test
    fun seaLevel_roundTripsWithGetAltitude() {
        // Calibrating at 100 m with p=1000 must give ~1012 hPa, and the
        // standard barometric formula then returns ~100 m from it.
        val sea = seaLevelFromKnownAltitude(1000f, 100f)
        assertTrue("sea=$sea", sea > 1011f && sea < 1013f)
    }

    // luxReference bands

    @Test
    fun luxReference_bands() {
        assertEquals("Dark", luxReference(0f).label)
        assertEquals("Dark", luxReference(9.9f).label)
        assertEquals("Dim", luxReference(10f).label)
        assertEquals("Dim", luxReference(199f).label)
        assertEquals("Indoor", luxReference(200f).label)
        assertEquals("Indoor", luxReference(499f).label)
        assertEquals("Bright office", luxReference(500f).label)
        assertEquals("Bright office", luxReference(999f).label)
        assertEquals("Daylight", luxReference(1_000f).label)
        assertEquals("Daylight", luxReference(29_999f).label)
        assertEquals("Direct sun", luxReference(30_000f).label)
        assertEquals("Direct sun", luxReference(100_000f).label)
    }

    // bubbleOffsetFraction

    @Test
    fun bubbleOffset_10degHitsEdge() {
        // 10° -> full travel (capped at 0.85 of the circle radius).
        assertEquals(0.85f, bubbleOffsetFraction(10f), 0.001f)
        assertEquals(0.5f, bubbleOffsetFraction(5f), 0.001f)
        assertEquals(-0.85f, bubbleOffsetFraction(-30f), 0.001f)
        assertEquals(0f, bubbleOffsetFraction(0f), 0.001f)
    }

    // exponentialSmooth

    @Test
    fun exponentialSmooth_alpha02() {
        assertEquals(2f, exponentialSmooth(0f, 10f, 0.2f), 0.001f)
        assertEquals(10f, exponentialSmooth(10f, 10f, 0.2f), 0.001f)
        assertEquals(9.6f, exponentialSmooth(8f, 16f, 0.2f), 0.001f)
    }
}
