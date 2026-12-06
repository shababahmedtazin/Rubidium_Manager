package com.shabab.rubidium

import com.shabab.rubidium.data.real.memory.MeminfoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W2.2 — the memory parsers must turn real /proc text into the exact
 * numbers the module shows. Fixtures live in test resources and follow
 * the real kernel formats. Runs on the JVM, no device needed.
 */
class MeminfoParserTest {

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    // --- /proc/meminfo ---

    @Test
    fun `meminfo parses kB values to bytes`() {
        val parsed = MeminfoParser.parseMeminfo(fixture("meminfo-8gb.txt"))
        assertEquals(7_610_252L * 1024L, parsed["MemTotal"])
        assertEquals(512_344L * 1024L, parsed["MemFree"])
        assertEquals(2_987_132L * 1024L, parsed["MemAvailable"])
        assertEquals(4_194_304L * 1024L, parsed["SwapTotal"])
        assertEquals(2_876_544L * 1024L, parsed["SwapFree"])
        assertEquals(456_789L * 1024L, parsed["Shmem"])
    }

    @Test
    fun `meminfo ignores uninteresting keys and malformed lines`() {
        val text = """
            MemTotal:        8000000 kB
            Active(anon):    1000000 kB
            NotAKey without colon
            MemFree:  not-a-number kB
            Dirty:              1024 kB
        """.trimIndent()
        val parsed = MeminfoParser.parseMeminfo(text)
        assertEquals(8_000_000L * 1024L, parsed["MemTotal"])
        assertEquals(1024L * 1024L, parsed["Dirty"])
        assertNull(parsed["Active(anon)"])
        assertNull(parsed["MemFree"])
        assertEquals(2, parsed.size)
    }

    @Test
    fun `derived memory follows the documented accounting`() {
        val derived = MeminfoParser.deriveMemory(
            MeminfoParser.parseMeminfo(fixture("meminfo-8gb.txt"))
        )
        // Total = MemTotal; Available = MemAvailable.
        assertEquals(7_610_252L * 1024L, derived.totalBytes)
        assertEquals(2_987_132L * 1024L, derived.availableBytes)
        // Used = Total − Available.
        assertEquals(
            (7_610_252L - 2_987_132L) * 1024L,
            derived.usedBytes
        )
        // Cached = Cached + SReclaimable.
        assertEquals((2_140_588L + 198_765L) * 1024L, derived.cachedBytes)
        assertEquals(512_344L * 1024L, derived.freeBytes)
        assertEquals(412_316L * 1024L, derived.buffersBytes)
        assertEquals(456_789L * 1024L, derived.sharedBytes)
        // SwapUsed = SwapTotal − SwapFree.
        assertEquals((4_194_304L - 2_876_544L) * 1024L, derived.swapUsedBytes)
    }

    @Test
    fun `derived memory falls back when MemAvailable is missing`() {
        val meminfo = mapOf(
            "MemTotal" to 8_000_000L * 1024L,
            "MemFree" to 1_000_000L * 1024L,
            "Cached" to 2_000_000L * 1024L,
            "SReclaimable" to 500_000L * 1024L,
            "Buffers" to 250_000L * 1024L
        )
        val derived = MeminfoParser.deriveMemory(meminfo)
        // Fallback: Available = MemFree + (Cached + SReclaimable) + Buffers.
        assertEquals(
            (1_000_000L + 2_000_000L + 500_000L + 250_000L) * 1024L,
            derived.availableBytes
        )
    }

    // --- SegBar rounding (W2.2 step 3) ---

    @Test
    fun `segments sum to total with the residual in the largest segment`() {
        val derived = MeminfoParser.deriveMemory(
            MeminfoParser.parseMeminfo(fixture("meminfo-8gb.txt"))
        )
        val gb = 1_000_000_000f
        val total = derived.totalBytes / gb
        val (used, cached, free) = MeminfoParser.adjustSegmentsToTotal(
            used = derived.usedBytes / gb,
            cached = derived.cachedBytes / gb,
            free = derived.freeBytes / gb,
            total = total
        )
        // Exact to float rounding: the bar never over- or under-draws.
        assertEquals(total, used + cached + free, 0.001f)
        // Used is the largest segment here, so it carries the residual:
        // on this fixture the residual is ~0.14 GB (the kernel's
        // MemAvailable is that much smaller than Free + Cached +
        // Buffers), so Used stays within 0.2 GB of raw Total − Available.
        assertEquals(derived.usedBytes / gb, used, 0.2f)
        assertTrue(used >= 0f && cached >= 0f && free >= 0f)
    }

    @Test
    fun `segments are exact when they already sum to total`() {
        val (used, cached, free) = MeminfoParser.adjustSegmentsToTotal(
            used = 4.0f, cached = 2.0f, free = 2.0f, total = 8.0f
        )
        assertEquals(4.0f, used, 0.0001f)
        assertEquals(2.0f, cached, 0.0001f)
        assertEquals(2.0f, free, 0.0001f)
    }

    @Test
    fun `segments degrade to zeros when total is unknown`() {
        val (used, cached, free) = MeminfoParser.adjustSegmentsToTotal(
            used = 1.0f, cached = 1.0f, free = 1.0f, total = 0f
        )
        assertEquals(0f, used, 0.0001f)
        assertEquals(0f, cached, 0.0001f)
        assertEquals(0f, free, 0.0001f)
    }

    // --- /proc/swaps ---

    @Test
    fun `swaps parses zram partition line`() {
        val entries = MeminfoParser.parseSwaps(fixture("swaps.txt"))
        assertEquals(1, entries.size)
        val zram = entries[0]
        assertEquals("/dev/block/zram0", zram.filename)
        assertEquals(4_194_304L * 1024L, zram.sizeBytes)
        assertEquals(1_317_760L * 1024L, zram.usedBytes)
        assertEquals(5, zram.priority)
    }

    @Test
    fun `swaps returns empty for header only`() {
        val entries = MeminfoParser.parseSwaps("Filename\t\t\t\tType\t\tSize\t\tUsed\t\tPriority\n")
        assertTrue(entries.isEmpty())
    }

    // --- zram sysfs ---

    @Test
    fun `zram mm_stat parses byte counters`() {
        val stat = MeminfoParser.parseZramMmStat(fixture("zram-mm_stat.txt"))!!
        assertEquals(2_147_483_648L, stat.origDataBytes)
        assertEquals(687_865_856L, stat.comprDataBytes)
        assertEquals(721_420_288L, stat.memUsedTotalBytes)
    }

    @Test
    fun `zram mm_stat rejects short input`() {
        assertNull(MeminfoParser.parseZramMmStat("123 456"))
        assertNull(MeminfoParser.parseZramMmStat(""))
    }

    @Test
    fun `zram ratio formats as X point XX to 1`() {
        assertEquals("3.12 : 1", MeminfoParser.formatZramRatio(2_147_483_648L, 687_865_856L))
        assertNull(MeminfoParser.formatZramRatio(1000L, 0L))
        assertNull(MeminfoParser.formatZramRatio(0L, 1000L))
    }

    @Test
    fun `zram algorithm takes the bracketed token`() {
        assertEquals("lz4", MeminfoParser.parseZramCompAlgorithm("lzo [lz4] zstd"))
        assertEquals("zstd", MeminfoParser.parseZramCompAlgorithm("lzo zstd [zstd] lz4"))
        assertEquals("lzo", MeminfoParser.parseZramCompAlgorithm("[lzo]"))
        assertNull(MeminfoParser.parseZramCompAlgorithm("lz4 lzo zstd"))
        assertNull(MeminfoParser.parseZramCompAlgorithm(""))
    }
}
