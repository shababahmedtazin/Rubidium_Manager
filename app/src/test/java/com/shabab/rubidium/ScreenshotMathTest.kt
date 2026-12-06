package com.shabab.rubidium

import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.real.screenshots.ScreenshotMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W8.5 — unit tests for the pure screenshot detection rules.
 * No Android APIs: runs on the JVM via kotlinc.
 */
class ScreenshotMathTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    @Test fun hammingDistance() {
        assertEquals(0, ScreenshotMath.hammingDistance(0L, 0L))
        assertEquals(1, ScreenshotMath.hammingDistance(0L, 1L))
        assertEquals(64, ScreenshotMath.hammingDistance(0L, -1L))
        assertEquals(2, ScreenshotMath.hammingDistance(0b1010L, 0b1100L))
    }

    @Test fun oldRuleIsThirtyDays() {
        assertTrue(ScreenshotMath.isOld(now - 31 * day, now))
        assertTrue(ScreenshotMath.isOld(now - 30 * day, now))
        assertFalse(ScreenshotMath.isOld(now - 29 * day, now))
        assertFalse(ScreenshotMath.isOld(now, now))
    }

    @Test fun junkRules() {
        // Low variance (near-blank).
        assertTrue(ScreenshotMath.isJunk(variance = 10.0, mean = 128.0, sizeBytes = 100_000L))
        // Near-black / near-white.
        assertTrue(ScreenshotMath.isJunk(variance = 500.0, mean = 5.0, sizeBytes = 100_000L))
        assertTrue(ScreenshotMath.isJunk(variance = 500.0, mean = 250.0, sizeBytes = 100_000L))
        // Tiny file.
        assertTrue(ScreenshotMath.isJunk(variance = 500.0, mean = 128.0, sizeBytes = 7 * 1024L))
        // A normal capture is not junk.
        assertFalse(ScreenshotMath.isJunk(variance = 500.0, mean = 128.0, sizeBytes = 100_000L))
        // Boundaries: variance 25, mean 8 / 247, size 8 KB are NOT junk.
        assertFalse(ScreenshotMath.isJunk(variance = 25.0, mean = 8.0, sizeBytes = 8 * 1024L))
        assertFalse(ScreenshotMath.isJunk(variance = 25.0, mean = 247.0, sizeBytes = 8 * 1024L))
    }

    @Test fun duplicateAndSimilarPairs() {
        val hash = 0x1234_5678_9ABCL
        // Exact duplicate: same hash, size and dimensions.
        assertTrue(
            ScreenshotMath.isDuplicatePair(hash, hash, 1_000L, 1_000L, 1080, 2400, 1080, 2400)
        )
        // Same hash but a different size is not an exact duplicate.
        assertFalse(
            ScreenshotMath.isDuplicatePair(hash, hash, 1_000L, 1_001L, 1080, 2400, 1080, 2400)
        )
        // Same hash but different dimensions is not an exact duplicate.
        assertFalse(
            ScreenshotMath.isDuplicatePair(hash, hash, 1_000L, 1_000L, 1080, 2400, 1080, 2340)
        )
        // Hamming 1..5 with the same dimensions is similar.
        val oneBitOff = hash xor 1L
        assertTrue(ScreenshotMath.isSimilarPair(hash, oneBitOff, 1080, 2400, 1080, 2400))
        val fiveBitsOff = hash xor 0b11111L
        assertTrue(ScreenshotMath.isSimilarPair(hash, fiveBitsOff, 1080, 2400, 1080, 2400))
        // Hamming 6 is not similar.
        val sixBitsOff = hash xor 0b111111L
        assertFalse(ScreenshotMath.isSimilarPair(hash, sixBitsOff, 1080, 2400, 1080, 2400))
        // Hamming 0 is a duplicate, not "similar".
        assertFalse(ScreenshotMath.isSimilarPair(hash, hash, 1080, 2400, 1080, 2400))
        // Different dimensions are never similar.
        assertFalse(ScreenshotMath.isSimilarPair(hash, oneBitOff, 1080, 2400, 1080, 2340))
    }

    @Test fun lshChunksCoverTheHash() {
        // A pair at Hamming 5 shares at least one of the six chunks.
        val hash = 0x0F0F_0F0F_0F0F_0F0FL
        val other = hash xor 0b10101L // 3 bits differ, all in the lowest chunk
        val a = ScreenshotMath.hashChunks(hash)
        val b = ScreenshotMath.hashChunks(other)
        assertEquals(6, a.size)
        assertEquals(6, b.size)
        assertTrue(a.zip(b).any { (x, y) -> x == y })
        // Reassembling the chunks reproduces the hash.
        val sizes = intArrayOf(11, 11, 11, 11, 10, 10)
        var rebuilt = 0L
        for (i in a.indices) {
            rebuilt = (rebuilt shl sizes[i]) or a[i]
        }
        assertEquals(hash, rebuilt)
        // Two unrelated hashes share (almost) no chunk.
        val far = ScreenshotMath.hashChunks(hash xor -1L)
        assertTrue(a.zip(far).count { (x, y) -> x == y } <= 1)
    }

    @Test fun luminanceAndDHash() {
        // Pure black vs pure white.
        assertEquals(0f, ScreenshotMath.luminanceFromArgb(0xFF000000.toInt()), 0.01f)
        assertEquals(255f, ScreenshotMath.luminanceFromArgb(0xFFFFFFFF.toInt()), 0.01f)
        // The prompt's weights: pure red is 0.299 * 255.
        assertEquals(76.245f, ScreenshotMath.luminanceFromArgb(0xFFFF0000.toInt()), 0.01f)

        // A left-bright → right-dark gradient hashes to all ones.
        val gradient = FloatArray(9 * 8) { idx ->
            val col = idx % 9
            (9 - col).toFloat() * 20f
        }
        assertEquals(-1L, ScreenshotMath.dHashFromGrid(gradient))
        // The reverse gradient hashes to all zeros.
        val reverse = FloatArray(9 * 8) { idx ->
            val col = idx % 9
            col.toFloat() * 20f
        }
        assertEquals(0L, ScreenshotMath.dHashFromGrid(reverse))
        // A flat grid hashes to zero (no pair differs).
        assertEquals(0L, ScreenshotMath.dHashFromGrid(FloatArray(9 * 8) { 128f }))
    }

    @Test fun luminanceStats() {
        val (mean, variance) = ScreenshotMath.luminanceStats(floatArrayOf(0f, 100f, 200f, 100f))
        assertEquals(100.0, mean, 0.001)
        assertEquals(5000.0, variance, 0.001)
        val flat = ScreenshotMath.luminanceStats(FloatArray(16) { 128f })
        assertEquals(128.0, flat.first, 0.001)
        assertEquals(0.0, flat.second, 0.001)
    }

    @Test fun downscaleTo9x8() {
        // A uniform 32x32 grid stays uniform.
        val flat = FloatArray(32 * 32) { 77f }
        val down = ScreenshotMath.downscaleTo9x8(flat)
        assertEquals(72, down.size)
        assertTrue(down.all { it == 77f })
        // Left half bright, right half dark: the left columns average
        // brighter than the right ones.
        val halves = FloatArray(32 * 32) { idx -> if (idx % 32 < 16) 200f else 50f }
        val downHalves = ScreenshotMath.downscaleTo9x8(halves)
        assertTrue(downHalves[0] > downHalves[8])
        assertTrue(downHalves[7 * 9] > downHalves[7 * 9 + 8])
    }

    @Test fun qualityScore() {
        // A recent, detailed, high-res capture scores high.
        val high = ScreenshotMath.qualityScore(1080, 2400, 1200.0, 2L, false)
        assertTrue(high in 60..100)
        // The same shot as junk is capped at 30.
        assertTrue(ScreenshotMath.qualityScore(1080, 2400, 1200.0, 2L, true) <= 30)
        // An old, tiny, flat capture scores low.
        val low = ScreenshotMath.qualityScore(480, 800, 10.0, 400L, false)
        assertTrue(low < high)
        assertTrue(low in 0..100)
        // Resolution caps at 4 MP: an 8 MP shot scores the same as a 5 MP one.
        assertEquals(
            ScreenshotMath.qualityScore(2160, 3840, 1000.0, 10L, false),
            ScreenshotMath.qualityScore(1920, 2560, 1000.0, 10L, false)
        )
    }

    @Test fun parseAlbumAppName() {
        assertEquals(
            "WhatsApp",
            ScreenshotMath.parseAlbumAppName("Screenshot_20240101-120000_WhatsApp.png")
        )
        assertEquals(
            "Google Play",
            ScreenshotMath.parseAlbumAppName("Screenshot_20231231-235959_Google Play.jpg")
        )
        assertEquals(null, ScreenshotMath.parseAlbumAppName("Screenshot_20240101-120000.png"))
        assertEquals(null, ScreenshotMath.parseAlbumAppName("Screenshot (12).png"))
        assertEquals(null, ScreenshotMath.parseAlbumAppName("IMG_20240101_120000.jpg"))
        assertEquals(null, ScreenshotMath.parseAlbumAppName("Screenshot_20240101-120000_.png"))
    }

    @Test fun classifyAlbum() {
        val chatPkgs = setOf("com.whatsapp", "org.telegram.messenger")
        val bankPkgs = setOf("com.bkash.customer")
        val chatNames = setOf("whatsapp", "telegram", "messenger")
        val bankNames = setOf("bkash", "bank", "pay", "wallet")
        val none = emptySet<String>()

        // Known packages win over everything.
        assertEquals(
            ScreenshotAlbum.BANKING,
            ScreenshotMath.classifyAlbum("Foo", "com.bkash.customer", null, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        assertEquals(
            ScreenshotAlbum.CHAT,
            ScreenshotMath.classifyAlbum("Foo", "com.whatsapp", null, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        // Name matching (the filename's app name).
        assertEquals(
            ScreenshotAlbum.CHAT,
            ScreenshotMath.classifyAlbum("WhatsApp", null, null, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        assertEquals(
            ScreenshotAlbum.BANKING,
            ScreenshotMath.classifyAlbum("MyBank App", null, null, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        assertEquals(
            ScreenshotAlbum.BANKING,
            ScreenshotMath.classifyAlbum("Google Pay", null, null, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        // Category fallback: SOCIAL (4) -> Social, GAME (0) -> Games.
        assertEquals(
            ScreenshotAlbum.SOCIAL,
            ScreenshotMath.classifyAlbum(null, "com.example.social", 4, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        assertEquals(
            ScreenshotAlbum.GAMES,
            ScreenshotMath.classifyAlbum(null, "com.example.game", 0, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        // Unknown -> Other.
        assertEquals(
            ScreenshotAlbum.OTHER,
            ScreenshotMath.classifyAlbum(null, "com.example.notes", 7, chatPkgs, bankPkgs, chatNames, bankNames)
        )
        assertEquals(
            ScreenshotAlbum.OTHER,
            ScreenshotMath.classifyAlbum(null, null, null, none, none, none, none)
        )
    }
}
