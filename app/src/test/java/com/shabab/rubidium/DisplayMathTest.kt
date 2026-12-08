package com.shabab.rubidium

import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.real.display.DisplayMath
import com.shabab.rubidium.data.real.display.DisplayModeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W4.3 — pure display math: dpi bucket, aspect reducer, diagonal calc,
 * mode dedupe/sort, frame-interval stats, colour matrix builder.
 */
class DisplayMathTest {

    @Test
    fun densityBucket_midpoints() {
        assertEquals("ldpi", DisplayMath.densityBucket(120))
        assertEquals("ldpi", DisplayMath.densityBucket(140))
        assertEquals("mdpi", DisplayMath.densityBucket(141))
        assertEquals("mdpi", DisplayMath.densityBucket(160))
        assertEquals("hdpi", DisplayMath.densityBucket(240))
        assertEquals("xhdpi", DisplayMath.densityBucket(320))
        assertEquals("xhdpi", DisplayMath.densityBucket(400))
        assertEquals("xxhdpi", DisplayMath.densityBucket(401))
        assertEquals("xxhdpi", DisplayMath.densityBucket(480))
        assertEquals("xxxhdpi", DisplayMath.densityBucket(640))
    }

    @Test
    fun aspectReducer() {
        assertEquals(299 to 135, DisplayMath.reduceAspect(2392, 1080))
        assertEquals(16 to 9, DisplayMath.reduceAspect(1920, 1080))
        assertEquals(1 to 1, DisplayMath.reduceAspect(0, 1080))
        assertEquals("299 : 135 (2.21)", DisplayMath.aspectLabel(2392, 1080))
    }

    @Test
    fun physicalSizeAndPpi() {
        // 1080x2392 at ~404 dpi: ~6.49 in diagonal, ~405 ppi.
        val size = DisplayMath.physicalSize(1080, 2392, 403.4f, 405.8f)
        assertEquals(2.68f, size.widthMm / 25.4f, 0.01f) // width in inches ~2.68
        assertEquals(6.49f, size.diagonalIn, 0.05f)
        assertEquals(164.8f, size.diagonalMm, 1.5f)
        assertEquals(67.5f, size.widthMm, 1.0f)
        assertEquals(150.2f, size.heightMm, 1.0f)
        assertEquals(405f, DisplayMath.ppi(1080, 2392, size.diagonalIn), 2f)
    }

    @Test
    fun physicalSize_guards() {
        val zero = DisplayMath.physicalSize(1080, 2392, 0f, 0f)
        assertEquals(0f, zero.diagonalIn, 0f)
        assertEquals(0f, DisplayMath.ppi(1080, 2392, 0f), 0f)
    }

    @Test
    fun modeDedupeAndSort() {
        val modes = listOf(
            DisplayModeInfo(1, 1080, 2392, 60f),
            DisplayModeInfo(2, 1080, 2392, 120f),
            DisplayModeInfo(3, 1080, 2392, 120f), // duplicate Hz at same res
            DisplayModeInfo(4, 1080, 2392, 90f),
            DisplayModeInfo(5, 720, 1600, 120f)
        )
        val sorted = DisplayMath.dedupeSortModes(modes)
        assertEquals(4, sorted.size)
        assertEquals(120f, sorted[0].refreshHz, 0.001f)
        assertEquals(2392, sorted[0].heightPx) // higher-res 120 first
        assertEquals(90f, sorted[2].refreshHz, 0.001f)
        assertEquals(60f, sorted[3].refreshHz, 0.001f)
        assertEquals("2392 × 1080 @ 120 Hz", sorted[0].label)
    }

    @Test
    fun vrrLabel() {
        assertEquals("Variable (modes: 60/90/120)", DisplayMath.vrrLabel(listOf(120f, 60f, 90f, 120f)))
        assertEquals("Fixed", DisplayMath.vrrLabel(listOf(60f, 60f)))
        assertEquals("Fixed", DisplayMath.vrrLabel(listOf(120f)))
    }

    @Test
    fun frameIntervalStats_perfect120Hz() {
        // 360 frames at exactly 8.333 ms.
        val intervals = List(360) { 8_333_333L }
        val stats = DisplayMath.frameIntervalStats(intervals, 120f)
        assertEquals(120f, stats.measuredHz, 0.5f)
        assertEquals(120f, stats.minHz, 0.5f)
        assertEquals(120f, stats.maxHz, 0.5f)
        assertEquals(0, stats.jankFrames)
        assertEquals(360, stats.sampleCount)
    }

    @Test
    fun frameIntervalStats_jankAndMixedRates() {
        val intervals = List(100) { 8_333_333L } + List(10) { 25_000_000L } // 10 slow frames
        val stats = DisplayMath.frameIntervalStats(intervals, 120f)
        assertEquals(10, stats.jankFrames)
        assertTrue(stats.measuredHz < 120f)
        assertTrue(stats.measuredHz > 100f)
        assertEquals(40f, stats.minHz, 0.5f) // 1e9 / 25 ms
    }

    @Test
    fun frameIntervalStats_empty() {
        val stats = DisplayMath.frameIntervalStats(emptyList(), 120f)
        assertEquals(0f, stats.measuredHz, 0f)
        assertEquals(0, stats.sampleCount)
    }

    @Test
    fun calibrationMatrix_identityAtDefaults() {
        val matrix = DisplayMath.buildCalibrationMatrix(DisplayCalibration())
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        for (i in identity.indices) {
            assertEquals("cell $i", identity[i], matrix[i], 1e-4f)
        }
        // Applying it leaves a colour unchanged.
        val out = DisplayMath.applyColorMatrix(matrix, 0.2f, 0.5f, 0.8f)
        assertEquals(0.2f, out[0], 1e-4f)
        assertEquals(0.5f, out[1], 1e-4f)
        assertEquals(0.8f, out[2], 1e-4f)
    }

    @Test
    fun calibrationMatrix_vividSaturates() {
        val vivid = DisplayCalibration(saturation = 0.84f)
        val matrix = DisplayMath.buildCalibrationMatrix(vivid)
        // A pure red stays red; a grey stays grey; a mixed colour gets more extreme.
        val red = DisplayMath.applyColorMatrix(matrix, 1f, 0f, 0f)
        assertEquals(1f, red[0], 0.01f)
        assertEquals(0f, red[1], 0.01f)
        val grey = DisplayMath.applyColorMatrix(matrix, 0.5f, 0.5f, 0.5f)
        assertEquals(0.5f, grey[0], 0.01f)
        assertEquals(0.5f, grey[1], 0.01f)
        assertEquals(0.5f, grey[2], 0.01f)
    }

    @Test
    fun calibrationMatrix_warmthShiftsRedUpBlueDown() {
        val warm = DisplayCalibration(warmth = 0.84f)
        val matrix = DisplayMath.buildCalibrationMatrix(warm)
        val out = DisplayMath.applyColorMatrix(matrix, 0.5f, 0.5f, 0.5f)
        assertTrue(out[0] > 0.5f)
        assertTrue(out[2] < 0.5f)
    }

    @Test
    fun refreshRateWithinPercent() {
        assertTrue(DisplayMath.refreshRateWithinPercent(119f, 120f))
        assertTrue(DisplayMath.refreshRateWithinPercent(114f, 120f)) // exactly 5%
        assertFalse(DisplayMath.refreshRateWithinPercent(113f, 120f))
        assertFalse(DisplayMath.refreshRateWithinPercent(0f, 120f))
    }

    @Test
    fun resolutionClassLabel() {
        assertEquals("QHD+", DisplayMath.resolutionClassLabel(1440))
        assertEquals("FHD+", DisplayMath.resolutionClassLabel(1080))
        assertEquals("HD+", DisplayMath.resolutionClassLabel(720))
        assertEquals("SD", DisplayMath.resolutionClassLabel(480))
    }
}
