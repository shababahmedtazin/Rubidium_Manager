package com.shabab.rubidium

import com.shabab.rubidium.data.DeviceBuildFacts
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.ProtectedIdentifier
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.SecurityStatusMath
import com.shabab.rubidium.data.real.IdentityDumpWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * W2.4 — patch age, bootloader mapping, RAM/ROM variant pickers,
 * Nothing OS matcher (with a dump-style fixture), and the identity-dump
 * privacy filter. All pure JVM tests, no device needed.
 */
class SecurityStatusTest {

    private val today = LocalDate.of(2026, 12, 5)

    @Test
    fun `patch age counts days from the patch date`() {
        assertEquals(30L, SecurityStatusMath.computePatchAgeDays("2026-11-05", today))
        assertEquals(0L, SecurityStatusMath.computePatchAgeDays("2026-12-05", today))
        assertEquals(90L, SecurityStatusMath.computePatchAgeDays("2026-09-06", today))
    }

    @Test
    fun `patch age is unknown never a guess`() {
        assertEquals(-1L, SecurityStatusMath.computePatchAgeDays("Unavailable", today))
        assertEquals(-1L, SecurityStatusMath.computePatchAgeDays("", today))
        assertEquals(-1L, SecurityStatusMath.computePatchAgeDays("—", today))
        assertEquals(-1L, SecurityStatusMath.computePatchAgeDays("not-a-date", today))
        // A future patch date clamps to 0, it never goes negative.
        assertEquals(0L, SecurityStatusMath.computePatchAgeDays("2027-01-01", today))
    }

    @Test
    fun `bootloader locked follows verified boot state`() {
        assertEquals(true, SecurityStatusMath.isBootloaderLocked("1", "green"))
        assertEquals(true, SecurityStatusMath.isBootloaderLocked("1", "yellow"))
        assertEquals(false, SecurityStatusMath.isBootloaderLocked("0", "orange"))
        assertEquals(true, SecurityStatusMath.isBootloaderLocked("1", "red"))
        assertEquals(false, SecurityStatusMath.isBootloaderLocked("0", "red"))
        assertNull(SecurityStatusMath.isBootloaderLocked(null, "red"))
        assertEquals(true, SecurityStatusMath.isBootloaderLocked("1", null))
        assertEquals(false, SecurityStatusMath.isBootloaderLocked("0", null))
        assertNull(SecurityStatusMath.isBootloaderLocked(null, null))
        assertNull(SecurityStatusMath.isBootloaderLocked("", ""))
    }

    @Test
    fun `ram variant picks smallest standard at or above usable GiB`() {
        val gib = 1024L * 1024L * 1024L
        assertEquals(8, RealDeviceIdentityRepository.estimateStandardRamGb(8 * gib))
        assertEquals(12, RealDeviceIdentityRepository.estimateStandardRamGb((11.5 * gib).toLong()))
        assertEquals(8, RealDeviceIdentityRepository.estimateStandardRamGb((7.9 * gib).toLong()))
        assertEquals(16, RealDeviceIdentityRepository.estimateStandardRamGb((13 * gib).toLong()))
    }

    @Test
    fun `rom variant picks smallest standard at or above decimal GB`() {
        assertEquals(256, RealDeviceIdentityRepository.estimateStandardRomGb(250_000_000_000L))
        assertEquals(128, RealDeviceIdentityRepository.estimateStandardRomGb(120_000_000_000L))
        assertEquals(256, RealDeviceIdentityRepository.estimateStandardRomGb(256_000_000_000L))
        assertEquals(512, RealDeviceIdentityRepository.estimateStandardRomGb(300_000_000_000L))
    }

    private val nothingRule = com.shabab.rubidium.data.OemSkinRule(
        id = "nothing_os",
        name = "Nothing OS",
        brands = listOf("nothing", "cmf"),
        manufacturers = listOf("nothing", "cmf"),
        flavorPrefixes = emptyList(),
        fingerprintPrefixes = emptyList(),
        requiredProps = emptyList(),
        versionProps = listOf("ro.build.version.nothing", "ro.nothing.os.version"),
        format = "nothing_os"
    )

    private val froggerFacts = DeviceBuildFacts(
        manufacturer = "Nothing",
        brand = "nothing",
        model = "A069",
        device = "Frogger",
        fingerprint = "Nothing/Frogger/Frogger:16/BP2A.250905.001/1:user/release-keys",
        display = "BP2A.250905.001",
        release = "16"
    )

    @Test
    fun `nothing os matcher shows version when a key exists`() {
        val props = mapOf("ro.build.version.nothing" to "4.1")
        assertEquals("Nothing OS 4.1", OemSkinDetector.detectSystemUi(froggerFacts, props, listOf(nothingRule)))
        val secondKey = mapOf("ro.nothing.os.version" to "4.1.0")
        assertEquals("Nothing OS 4.1.0", OemSkinDetector.detectSystemUi(froggerFacts, secondKey, listOf(nothingRule)))
        assertEquals("Nothing OS", OemSkinDetector.detectSystemUi(froggerFacts, emptyMap(), listOf(nothingRule)))
    }

    @Test
    fun `marketing name resolves A069 to Nothing Phone 4a`() {
        val deviceNames = mapOf(
            "A069" to "Nothing Phone (4a)",
            "A069P" to "Nothing Phone (4a) Pro"
        )
        assertEquals(
            "Nothing Phone (4a)",
            OemSkinDetector.resolveMarketingName("A069", "Nothing", emptyMap(), deviceNames)
        )
        assertEquals(
            "Nothing Phone (4a) Pro",
            OemSkinDetector.resolveMarketingName("A069P", "Nothing", emptyMap(), deviceNames)
        )
        // Unknown model falls back to ro.product.marketname.
        assertEquals(
            "Nothing Phone (4a)",
            OemSkinDetector.resolveMarketingName(
                "X999", "Nothing",
                mapOf("ro.product.marketname" to "Nothing Phone (4a)"),
                deviceNames
            )
        )
    }

    @Test
    fun `dump filter keeps nothing keys and drops serial and imei`() {
        val props = mapOf(
            "ro.build.version.nothing" to "4.1",
            "ro.nothing.os.version" to "4.1.0",
            "ro.product.model" to "A069",
            "ro.build.fingerprint" to "Nothing/Frogger/...",
            "ro.vendor.build.fingerprint" to "Nothing/Frogger/...",
            "ro.serialno" to "SECRET123",
            "ro.boot.serialno" to "SECRET123",
            "ro.build.serialno" to "SECRET123",
            "persist.imei.slot1" to "490154203237518"
        )
        val kept = IdentityDumpWriter.filterGetprop(props)
        assertEquals(
            setOf(
                "ro.build.version.nothing", "ro.nothing.os.version",
                "ro.product.model", "ro.build.fingerprint",
                "ro.vendor.build.fingerprint"
            ),
            kept.keys
        )
        assertFalse(kept.values.any { it == "SECRET123" || it == "490154203237518" })
    }

    @Test
    fun `dump json never contains imei or serial`() {
        val snapshot = DeviceIdentitySnapshot(
            modelHeadline = "Nothing Phone (4a)",
            socSummary = "Snapdragon 7s Gen 4",
            osSummary = "Nothing OS 4.1",
            socSpecs = emptyList(),
            memorySpecs = emptyList(),
            batterySpecs = emptyList(),
            systemSpecs = emptyList(),
            protectedIdentifiers = listOf(
                ProtectedIdentifier(
                    id = "imei1",
                    label = "IMEI 1",
                    maskedValue = "49•••18",
                    unmaskedValue = "490154203237518"
                )
            ),
            marketingName = "Nothing Phone (4a)",
            modelCode = "A069"
        )
        val json = IdentityDumpWriter.buildDumpJson(
            snapshot,
            mapOf(
                "ro.build.version.nothing" to "4.1",
                "ro.serialno" to "SECRET123"
            )
        )
        assertTrue(json.contains("Nothing Phone (4a)"))
        assertTrue(json.contains("ro.build.version.nothing"))
        assertFalse(json.contains("490154203237518"))
        assertFalse(json.contains("SECRET123"))
        assertFalse(json.contains("ro.serialno"))
        assertFalse(json.contains("protectedIdentifiers"))
    }
}
