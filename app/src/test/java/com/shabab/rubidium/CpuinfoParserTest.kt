package com.shabab.rubidium

import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.real.cpu.CpuinfoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W3.1 — the CPU parsers must turn real /proc/cpuinfo and cpufreq text
 * into the exact topology the SoC tab shows. Runs on the JVM, no device
 * needed. The cpuinfo fixture mirrors a Snapdragon 7s Gen 3 layout
 * (1× A720 + 3× A720 + 4× A520); it is representative, not a dump from
 * the Nothing Phone (4a) — the on-device probe is the real check.
 */
class CpuinfoParserTest {

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    // --- /proc/cpuinfo ---

    @Test
    fun `cpuinfo parses eight processors with parts and hardware`() {
        val info = CpuinfoParser.parseCpuinfo(fixture("cpuinfo-7s-gen3.txt"))
        assertEquals(8, info.processors.size)
        assertEquals(0x41, info.processors[0].implementer)
        assertEquals(0xd81, info.processors[0].part)
        assertEquals(0xd80, info.processors[4].part)
        assertEquals(2, info.processors[0].revision)
        assertEquals(1, info.processors[7].revision)
        assertEquals("Qualcomm Technologies, Inc SM7635", info.hardware)
        assertEquals("38.40", info.bogomips)
        assertTrue(info.features.contains("asimd"))
        assertTrue(info.features.contains("sve2"))
    }

    @Test
    fun `cpuinfo tolerates missing blocks and malformed lines`() {
        val info = CpuinfoParser.parseCpuinfo(
            "processor\t: 0\nCPU implementer\t: 0x41\nNo colon here\nCPU part\t: not-a-number\n\nHardware\t: Foo\n"
        )
        assertEquals(1, info.processors.size)
        assertEquals(0x41, info.processors[0].implementer)
        assertNull(info.processors[0].part)
        assertEquals("Foo", info.hardware)
    }

    @Test
    fun `cpuinfo empty text parses to empty`() {
        val info = CpuinfoParser.parseCpuinfo("")
        assertTrue(info.processors.isEmpty())
        assertNull(info.hardware)
    }

    // --- range lists ---

    @Test
    fun `range list parses ranges and singles`() {
        assertEquals(listOf(0, 1, 2, 3, 6), CpuinfoParser.parseRangeList("0-3,6"))
        assertEquals(listOf(1, 2, 3), CpuinfoParser.parseRangeList("1-3"))
        assertEquals(listOf(0), CpuinfoParser.parseRangeList("0"))
        assertEquals(listOf(0, 1, 2, 3), CpuinfoParser.parseRangeList("0 1 2 3"))
        assertEquals(emptyList<Int>(), CpuinfoParser.parseRangeList(""))
        assertEquals(listOf(2), CpuinfoParser.parseRangeList("x,2"))
    }

    // --- cluster grouping ---

    @Test
    fun `related_cpus groups 1-3-4`() {
        val related = mapOf(
            0 to listOf(0),
            1 to listOf(1, 2, 3),
            2 to listOf(1, 2, 3),
            3 to listOf(1, 2, 3),
            4 to listOf(4, 5, 6, 7),
            5 to listOf(4, 5, 6, 7),
            6 to listOf(4, 5, 6, 7),
            7 to listOf(4, 5, 6, 7)
        )
        val parts = mapOf<Int, Int?>(0 to 0xd81, 1 to 0xd81, 4 to 0xd80)
        val groups = CpuinfoParser.groupClusters((0..7).toList(), related, parts)
        assertEquals(listOf(listOf(0), listOf(1, 2, 3), listOf(4, 5, 6, 7)), groups)
    }

    @Test
    fun `grouping falls back to cpu part when related_cpus is missing`() {
        val groups = CpuinfoParser.groupClusters(
            (0..7).toList(),
            emptyMap(),
            mapOf(0 to 0xd81, 1 to 0xd81, 2 to 0xd81, 3 to 0xd81, 4 to 0xd80, 5 to 0xd80, 6 to 0xd80, 7 to 0xd80)
        )
        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(4, 5, 6, 7)), groups)
    }

    @Test
    fun `grouping falls back to one cluster when nothing is known`() {
        val groups = CpuinfoParser.groupClusters((0..3).toList(), emptyMap(), emptyMap())
        assertEquals(listOf(listOf(0, 1, 2, 3)), groups)
    }

    // --- cluster naming ---

    @Test
    fun `three clusters name Prime Performance Efficiency by max freq`() {
        val kinds = CpuinfoParser.nameClusterKinds(listOf(2500, 2400, 1800))
        assertEquals(
            listOf(CpuClusterKind.PRIME, CpuClusterKind.PERFORMANCE, CpuClusterKind.EFFICIENCY),
            kinds
        )
    }

    @Test
    fun `two clusters name Performance Efficiency`() {
        assertEquals(
            listOf(CpuClusterKind.PERFORMANCE, CpuClusterKind.EFFICIENCY),
            CpuinfoParser.nameClusterKinds(listOf(2400, 1800))
        )
    }

    @Test
    fun `four clusters name Prime Performance Performance Efficiency`() {
        assertEquals(
            listOf(
                CpuClusterKind.PRIME,
                CpuClusterKind.PERFORMANCE,
                CpuClusterKind.PERFORMANCE,
                CpuClusterKind.EFFICIENCY
            ),
            CpuinfoParser.nameClusterKinds(listOf(3100, 2600, 2400, 1800))
        )
    }

    @Test
    fun `one cluster names Performance`() {
        assertEquals(
            listOf(CpuClusterKind.PERFORMANCE),
            CpuinfoParser.nameClusterKinds(listOf(2000))
        )
    }

    @Test
    fun `naming sorts by max freq not by input order`() {
        val kinds = CpuinfoParser.nameClusterKinds(listOf(1800, 2500, 2400))
        assertEquals(CpuClusterKind.EFFICIENCY, kinds[0])
        assertEquals(CpuClusterKind.PRIME, kinds[1])
        assertEquals(CpuClusterKind.PERFORMANCE, kinds[2])
    }

    // --- microarchitecture table ---

    @Test
    fun `part table resolves A720 A520 and X4`() {
        assertEquals("Cortex-A720", CpuinfoParser.microarchitectureName(0x41, 0xd81))
        assertEquals("Cortex-A520", CpuinfoParser.microarchitectureName(0x41, 0xd80))
        assertEquals("Cortex-X4", CpuinfoParser.microarchitectureName(0x41, 0xd82))
        assertEquals("Cortex-A53", CpuinfoParser.microarchitectureName(0x41, 0xd03))
    }

    @Test
    fun `unknown part returns null instead of a guess`() {
        assertNull(CpuinfoParser.microarchitectureName(0x41, 0xd99))
        assertNull(CpuinfoParser.microarchitectureName(0x51, 0xd81))
        assertNull(CpuinfoParser.microarchitectureName(null, 0xd81))
    }

    @Test
    fun `ARMv9 detection follows the part table`() {
        assertTrue(CpuinfoParser.isArmV9Part(0xd81))
        assertTrue(CpuinfoParser.isArmV9Part(0xd46))
        assertTrue(CpuinfoParser.isArmV9Part(0xd82))
        assertFalse(CpuinfoParser.isArmV9Part(0xd41))
        assertFalse(CpuinfoParser.isArmV9Part(0xd03))
        assertFalse(CpuinfoParser.isArmV9Part(null))
    }

    @Test
    fun `revision formats r variant p revision`() {
        assertEquals("r0p2", CpuinfoParser.formatRevision(0, 2))
        assertEquals("r1p0", CpuinfoParser.formatRevision(1, 0))
        assertEquals("—", CpuinfoParser.formatRevision(null, null))
    }

    // --- instruction chips ---

    @Test
    fun `features map to instruction chips in canonical order`() {
        val chips = CpuinfoParser.instructionChips(
            listOf("fp", "asimd", "aes", "sha1", "sha2", "crc32", "atomics", "fphp", "asimdhp", "asimddp", "sve", "sve2", "bf16", "i8mm")
        )
        assertEquals(
            listOf("NEON", "AES", "SHA1", "SHA2", "CRC32", "FP16", "DOTPROD", "SVE", "SVE2", "I8MM", "BF16", "ATOMICS"),
            chips
        )
    }

    @Test
    fun `instruction chips include NEON AES SHA2 CRC32 at minimum`() {
        val chips = CpuinfoParser.instructionChips(listOf("asimd", "aes", "sha2", "crc32"))
        assertTrue(chips.contains("NEON"))
        assertTrue(chips.contains("AES"))
        assertTrue(chips.contains("SHA2"))
        assertTrue(chips.contains("CRC32"))
    }

    @Test
    fun `unknown feature tokens are dropped from chips`() {
        assertEquals(listOf("NEON"), CpuinfoParser.instructionChips(listOf("asimd", "pmull", "sha3")))
    }
}
