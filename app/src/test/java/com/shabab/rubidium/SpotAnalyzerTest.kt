package com.shabab.rubidium

import com.shabab.rubidium.ui.lab.tests.SpotAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W5.2 — white-wall spot analyser: uniform, one dark block, noisy, exposure guard. */
class SpotAnalyzerTest {

    private fun frame(width: Int, height: Int, fill: (x: Int, y: Int) -> Int): ByteArray {
        val bytes = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                bytes[y * width + x] = (fill(x, y) and 0xFF).toByte()
            }
        }
        return bytes
    }

    @Test
    fun `uniform wall has no spots`() {
        val analyzer = SpotAnalyzer()
        val y = frame(64, 48) { _, _ -> 180 }
        repeat(5) {
            val result = analyzer.analyze(y, 64, 48, 64)
            assertTrue(result.exposureOk)
            assertEquals(0, result.spotCount)
        }
        assertEquals(180f, analyzer.analyze(y, 64, 48, 64).medianLuma, 0.5f)
    }

    @Test
    fun `one dark block becomes a spot only after three consecutive frames`() {
        val analyzer = SpotAnalyzer()
        // Dark patch in the top-left block (x 0..3, y 0..3 of a 64x48 frame).
        val y = frame(64, 48) { x, y -> if (x < 4 && y < 4) 100 else 180 }
        val first = analyzer.analyze(y, 64, 48, 64)
        assertEquals(0, first.spotCount)
        analyzer.analyze(y, 64, 48, 64)
        val third = analyzer.analyze(y, 64, 48, 64)
        assertEquals(1, third.spotCount)
    }

    @Test
    fun `a single noisy frame does not create a spot`() {
        val analyzer = SpotAnalyzer()
        val noisy = frame(64, 48) { x, y -> if (x == 10 && y == 10) 60 else 180 }
        repeat(2) {
            assertEquals(0, analyzer.analyze(noisy, 64, 48, 64).spotCount)
        }
        // Third frame is clean again: the counter resets, still no spot.
        val clean = frame(64, 48) { _, _ -> 180 }
        assertEquals(0, analyzer.analyze(clean, 64, 48, 64).spotCount)
    }

    @Test
    fun `exposure guard rejects too dark and too bright walls`() {
        val analyzer = SpotAnalyzer()
        val dark = frame(32, 24) { _, _ -> 40 }
        val darkResult = analyzer.analyze(dark, 32, 24, 32)
        assertFalse(darkResult.exposureOk)
        assertEquals(0, darkResult.spotCount)

        val bright = frame(32, 24) { _, _ -> 250 }
        assertFalse(analyzer.analyze(bright, 32, 24, 32).exposureOk)
    }

    @Test
    fun `a bright patch also counts as a spot`() {
        val analyzer = SpotAnalyzer()
        val y = frame(64, 48) { x, y -> if (x in 32..35 && y in 24..27) 230 else 150 }
        repeat(2) { analyzer.analyze(y, 64, 48, 64) }
        assertEquals(1, analyzer.analyze(y, 64, 48, 64).spotCount)
    }

    @Test
    fun `row stride larger than width is honoured`() {
        val analyzer = SpotAnalyzer()
        // 64-wide rows in a 72-byte stride; padding bytes are garbage.
        val padded = ByteArray(72 * 48) { 0x7F.toByte() }
        for (y in 0 until 48) {
            for (x in 0 until 64) {
                padded[y * 72 + x] = 180.toByte()
            }
        }
        val result = analyzer.analyze(padded, 64, 48, 72)
        assertTrue(result.exposureOk)
        assertEquals(0, result.spotCount)
        assertEquals(180f, result.medianLuma, 0.5f)
    }

    @Test
    fun `invalid input is rejected without a spot`() {
        val analyzer = SpotAnalyzer()
        val result = analyzer.analyze(ByteArray(10), 64, 48, 64)
        assertFalse(result.exposureOk)
        assertEquals(0, result.spotCount)
    }

    @Test
    fun `median is the true median, not the upper middle value`() {
        val analyzer = SpotAnalyzer()
        // Left half of the blocks at 100, right half at 200: the true
        // median is 150; the old upper-middle pick returned 200.
        val y = frame(64, 48) { x, _ -> if (x < 32) 100 else 200 }
        val result = analyzer.analyze(y, 64, 48, 64)
        assertEquals(150f, result.medianLuma, 0.5f)
    }

    @Test
    fun `stride sampling still finds a spot on a 12 MP frame`() {
        val analyzer = SpotAnalyzer()
        // 4000x3000 uniform wall with one fully dark 250x250 block.
        val w = 4000
        val h = 3000
        val y = ByteArray(w * h) { idx ->
            val x = idx % w
            val yy = idx / w
            if (x < 250 && yy < 250) 100.toByte() else 180.toByte()
        }
        repeat(2) { analyzer.analyze(y, w, h, w) }
        val third = analyzer.analyze(y, w, h, w)
        assertTrue(third.exposureOk)
        assertEquals(180f, third.medianLuma, 1f)
        assertEquals(1, third.spotCount)
    }
}
