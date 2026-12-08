package com.shabab.rubidium

import com.shabab.rubidium.data.real.deviceart.DeviceArtCatalog
import com.shabab.rubidium.data.real.deviceart.DeviceArtMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W10.5 — device-art catalog parse/resolve + downscale math.
 * Pure JVM tests (no Android runtime): the ImageDecoder/LRU/file
 * half of the resolver and the store's copy path cannot run on the
 * JVM — they are a PC/on-device check (docs/blockers.md, W10.5).
 */
class DeviceArtTest {

    private val fullJson = """
        [{
          "models": ["A069"], "marketingName": "Nothing Phone (4a)",
          "brand": "Nothing",
          "front": "device_art/nothing-phone-4a_front.webp",
          "back": "device_art/nothing-phone-4a_back.webp",
          "source": "Nothing press kit", "license": "© Nothing",
          "attribution": "Image © Nothing", "verified": true
        }, {
          "models": ["Pixel 8"], "marketingName": "Google Pixel 8",
          "brand": "Google", "front": null, "back": null,
          "source": "", "license": "", "attribution": "", "verified": false
        }]
    """.trimIndent()

    // -- Parse ------------------------------------------------------------

    @Test
    fun parseFullEntry() {
        val entries = DeviceArtCatalog.parse(fullJson)
        assertEquals(2, entries.size)
        val a069 = entries[0]
        assertEquals(listOf("A069"), a069.models)
        assertEquals("Nothing Phone (4a)", a069.marketingName)
        assertEquals("device_art/nothing-phone-4a_front.webp", a069.front)
        assertEquals("device_art/nothing-phone-4a_back.webp", a069.back)
        assertEquals("Nothing press kit", a069.source)
        assertTrue(a069.verified)
        assertTrue(a069.hasAnyArt())
    }

    @Test
    fun parseNullImagesBecomeNull() {
        val entries = DeviceArtCatalog.parse(fullJson)
        val pixel = entries[1]
        assertNull(pixel.front)
        assertNull(pixel.back)
        assertFalse(pixel.hasAnyArt())
        assertFalse(pixel.verified)
    }

    @Test
    fun parseMissingAndNullFieldsDefault() {
        val entries = DeviceArtCatalog.parse("""[{"models": ["X1"]}]""")
        assertEquals(1, entries.size)
        val e = entries[0]
        assertEquals(listOf("X1"), e.models)
        assertEquals("", e.marketingName)
        assertEquals("", e.brand)
        assertNull(e.front)
        assertNull(e.back)
        assertFalse(e.verified)
    }

    @Test
    fun parseSingleModelStringTolerated() {
        val entries = DeviceArtCatalog.parse("""[{"model": "A069"}]""")
        assertEquals(listOf("A069"), entries[0].models)
    }

    @Test
    fun parseMalformedReturnsEmpty() {
        assertTrue(DeviceArtCatalog.parse("not json").isEmpty())
        assertTrue(DeviceArtCatalog.parse("").isEmpty())
        assertTrue(DeviceArtCatalog.parse("{}").isEmpty())
        assertTrue(DeviceArtCatalog.parse("[]").isEmpty())
    }

    @Test
    fun parseUnknownKeysIgnored() {
        val entries = DeviceArtCatalog.parse(
            """[{"models": ["A069"], "futureField": 42, "nested": {"a": 1}}]"""
        )
        assertEquals(1, entries.size)
        assertEquals(listOf("A069"), entries[0].models)
    }

    @Test
    fun parseSkipsNonObjectEntries() {
        val entries = DeviceArtCatalog.parse("""["junk", {"models": ["A069"]}, 7]""")
        assertEquals(1, entries.size)
    }

    // -- Model candidates / slug ------------------------------------------

    @Test
    fun modelCandidatesExtractCodeInParens() {
        assertEquals(
            listOf("A069", "Nothing Phone (4a) (A069)"),
            DeviceArtCatalog.modelCandidates("Nothing Phone (4a) (A069)")
        )
        assertEquals(
            listOf("A069"),
            DeviceArtCatalog.modelCandidates("A069", "A069")
        )
    }

    @Test
    fun slugForUsesCode() {
        assertEquals("a069", DeviceArtCatalog.slugFor("Nothing Phone (4a) (A069)"))
        assertEquals("a069", DeviceArtCatalog.slugFor("A069"))
        assertEquals("unknown", DeviceArtCatalog.slugFor(""))
    }

    @Test
    fun normalizeModel() {
        assertEquals("nothing_phone_4a", DeviceArtCatalog.normalizeModel("Nothing Phone (4a)"))
        assertEquals("a069", DeviceArtCatalog.normalizeModel("A069"))
        assertEquals("", DeviceArtCatalog.normalizeModel(""))
    }

    // -- Resolve ----------------------------------------------------------

    @Test
    fun resolveExactModel() {
        val entries = DeviceArtCatalog.parse(fullJson)
        val hit = DeviceArtCatalog.resolve(entries, listOf("A069"))
        assertEquals("Nothing Phone (4a)", hit?.marketingName)
    }

    @Test
    fun resolveModelCaseInsensitive() {
        val entries = DeviceArtCatalog.parse(fullJson)
        assertEquals("Nothing Phone (4a)", DeviceArtCatalog.resolve(entries, listOf("a069"))?.marketingName)
    }

    @Test
    fun resolveDisplayStringWithCode() {
        val entries = DeviceArtCatalog.parse(fullJson)
        val candidates = DeviceArtCatalog.modelCandidates("Nothing Phone (4a) (A069)", "A069")
        assertEquals("Nothing Phone (4a)", DeviceArtCatalog.resolve(entries, candidates)?.marketingName)
    }

    @Test
    fun resolveMarketingNameMatch() {
        val entries = DeviceArtCatalog.parse(fullJson)
        val hit = DeviceArtCatalog.resolve(entries, listOf("ZZZ-UNKNOWN"), "Google Pixel 8")
        assertEquals("Google Pixel 8", hit?.marketingName)
    }

    @Test
    fun resolveMarketingNameContainsMatch() {
        val entries = DeviceArtCatalog.parse(fullJson)
        // "Pixel 8" is a substring of the catalog's "Google Pixel 8".
        val hit = DeviceArtCatalog.resolve(entries, listOf("ZZZ-UNKNOWN"), "Pixel 8")
        assertEquals("Google Pixel 8", hit?.marketingName)
    }

    @Test
    fun resolveNoMatchReturnsNull() {
        val entries = DeviceArtCatalog.parse(fullJson)
        assertNull(DeviceArtCatalog.resolve(entries, listOf("SM-S928B"), "Galaxy S24 Ultra"))
        assertNull(DeviceArtCatalog.resolve(emptyList(), listOf("A069")))
        assertNull(DeviceArtCatalog.resolve(entries, emptyList(), ""))
    }

    @Test
    fun resolvePrefersExactModelOverMarketingName() {
        val entries = DeviceArtCatalog.parse(fullJson)
        // Model says A069, marketing name says Pixel: the model wins.
        val hit = DeviceArtCatalog.resolve(entries, listOf("A069"), "Google Pixel 8")
        assertEquals("Nothing Phone (4a)", hit?.marketingName)
    }

    // -- Downscale math ---------------------------------------------------

    @Test
    fun fitWithinNoUpscale() {
        assertEquals(800 to 600, DeviceArtMath.fitWithin(800, 600))
        assertEquals(1200 to 900, DeviceArtMath.fitWithin(1200, 900))
    }

    @Test
    fun fitWithinDownscalesLongestSideTo1200() {
        assertEquals(1200 to 900, DeviceArtMath.fitWithin(4000, 3000))
        assertEquals(900 to 1200, DeviceArtMath.fitWithin(3000, 4000))
        assertEquals(1200 to 1200, DeviceArtMath.fitWithin(4000, 4000))
    }

    @Test
    fun fitWithinDegenerateReturnsOne() {
        assertEquals(1 to 1, DeviceArtMath.fitWithin(0, 600))
        assertEquals(1 to 1, DeviceArtMath.fitWithin(800, 0))
        assertEquals(1 to 1, DeviceArtMath.fitWithin(-5, 600))
    }

    @Test
    fun targetSizeFitsInsideBox() {
        assertEquals(400 to 300, DeviceArtMath.targetSize(4000, 3000, 400, 300))
        assertEquals(225 to 400, DeviceArtMath.targetSize(900, 1600, 400, 400))
        assertEquals(400 to 225, DeviceArtMath.targetSize(1600, 900, 400, 400))
    }

    @Test
    fun targetSizeNoUpscale() {
        assertEquals(200 to 150, DeviceArtMath.targetSize(200, 150, 400, 400))
    }

    @Test
    fun targetSizeDegenerateReturnsOne() {
        assertEquals(1 to 1, DeviceArtMath.targetSize(0, 150, 400, 400))
        assertEquals(1 to 1, DeviceArtMath.targetSize(200, 150, 0, 400))
    }

    @Test
    fun sampleSizeIsPowerOfTwo() {
        assertEquals(1, DeviceArtMath.sampleSize(800, 600, 800, 600))
        assertEquals(2, DeviceArtMath.sampleSize(4000, 3000, 1200, 900))
        assertEquals(4, DeviceArtMath.sampleSize(4000, 3000, 800, 600))
        assertEquals(1, DeviceArtMath.sampleSize(0, 600, 800, 600))
    }
}
