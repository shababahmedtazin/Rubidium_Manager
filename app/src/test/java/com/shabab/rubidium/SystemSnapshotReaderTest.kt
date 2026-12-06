package com.shabab.rubidium

import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.model.SystemFeatureCategory
import com.shabab.rubidium.data.real.system.SystemSnapshotReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W2.1 — the System module's pure helpers must map real device strings to
 * the exact labels the UI shows. Runs on the JVM, no device needed.
 */
class SystemSnapshotReaderTest {

    // --- Feature categoriser (W2.1 step 2) ---

    @Test
    fun `camera features categorise as Camera`() {
        assertEquals(
            SystemFeatureCategory.CAMERA,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.camera.any")
        )
        assertEquals(
            SystemFeatureCategory.CAMERA,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.camera.flash")
        )
    }

    @Test
    fun `sensor features categorise as Sensors`() {
        assertEquals(
            SystemFeatureCategory.SENSORS,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.sensor.accelerometer")
        )
        assertEquals(
            SystemFeatureCategory.SENSORS,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.sensor.barometer")
        )
    }

    @Test
    fun `hardware and software prefixes categorise correctly`() {
        assertEquals(
            SystemFeatureCategory.HARDWARE,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.bluetooth_le")
        )
        assertEquals(
            SystemFeatureCategory.SOFTWARE,
            SystemSnapshotReader.categorizeDeviceFeature("android.software.verified_boot")
        )
    }

    @Test
    fun `anything else categorises as Other, hardware prefix as Hardware`() {
        // The W2.1 rule is literal: any name containing "hardware." is
        // Hardware — even telephony.ims, which the old fake put in Other.
        assertEquals(
            SystemFeatureCategory.HARDWARE,
            SystemSnapshotReader.categorizeDeviceFeature("android.hardware.telephony.ims")
        )
        assertEquals(
            SystemFeatureCategory.OTHER,
            SystemSnapshotReader.categorizeDeviceFeature("com.example.custom")
        )
        assertEquals(
            SystemFeatureCategory.OTHER,
            SystemSnapshotReader.categorizeDeviceFeature("org.apache.http.legacy")
        )
    }

    // --- getprop parser (W2.1 step 7, via the shared OemSkinDetector) ---

    @Test
    fun `getprop dump parses bracketed key-value pairs`() {
        val dump = """
            [ro.build.version.release]: [16]
            [ro.build.version.sdk]: [36]
            [ro.boot.verifiedbootstate]: [green]
            [ro.boot.flash.locked]: [1]
        """.trimIndent()
        val parsed = OemSkinDetector.parseGetpropDump(dump)
        assertEquals("16", parsed["ro.build.version.release"])
        assertEquals("36", parsed["ro.build.version.sdk"])
        assertEquals("green", parsed["ro.boot.verifiedbootstate"])
        assertEquals("1", parsed["ro.boot.flash.locked"])
    }

    @Test
    fun `getprop parser skips empty values and malformed lines`() {
        // The shared parser drops empty values by design (a present-but-
        // empty prop reads the same as absent for our rows).
        val dump = """
            [ro.empty.value]: []
            not a prop line
            [ro.valid]: [yes]
            [unclosed: [nope]
        """.trimIndent()
        val parsed = OemSkinDetector.parseGetpropDump(dump)
        assertNull(parsed["ro.empty.value"])
        assertEquals("yes", parsed["ro.valid"])
        assertNull(parsed["unclosed"])
        assertEquals(1, parsed.size)
    }

    // --- SELinux mapping (W2.1 step 1) ---

    @Test
    fun `selinux enforce file wins over the boot prop`() {
        assertEquals("Enforcing", SystemSnapshotReader.mapSelinuxMode("1", "permissive"))
        assertEquals("Permissive", SystemSnapshotReader.mapSelinuxMode("0", "enforcing"))
    }

    @Test
    fun `selinux falls back to the boot prop then dash`() {
        assertEquals("Enforcing", SystemSnapshotReader.mapSelinuxMode(null, "enforcing"))
        assertEquals("Permissive", SystemSnapshotReader.mapSelinuxMode(null, "permissive"))
        assertEquals("Disabled", SystemSnapshotReader.mapSelinuxMode(null, "disabled"))
        assertEquals("—", SystemSnapshotReader.mapSelinuxMode(null, null))
        assertEquals("—", SystemSnapshotReader.mapSelinuxMode("  ", null))
    }

    // --- Bootloader mapping (W2.1 step 1) ---

    @Test
    fun `bootloader green plus locked reads Locked Green`() {
        assertEquals(
            "Locked (Verified Boot Green)",
            SystemSnapshotReader.mapBootloaderState("1", "green")
        )
        assertEquals(
            "Locked (Verified Boot Green)",
            SystemSnapshotReader.mapBootloaderState(null, "green")
        )
    }

    @Test
    fun `bootloader orange reads Unlocked`() {
        assertEquals(
            "Unlocked (Verified Boot Orange)",
            SystemSnapshotReader.mapBootloaderState("0", "orange")
        )
        assertEquals(
            "Unlocked (Verified Boot Orange)",
            SystemSnapshotReader.mapBootloaderState(null, "orange")
        )
    }

    @Test
    fun `bootloader yellow stays Locked, missing props read dash`() {
        assertEquals(
            "Locked (Verified Boot Yellow)",
            SystemSnapshotReader.mapBootloaderState("1", "yellow")
        )
        assertEquals("Locked", SystemSnapshotReader.mapBootloaderState("1", null))
        assertEquals("Unlocked", SystemSnapshotReader.mapBootloaderState("0", null))
        assertEquals("—", SystemSnapshotReader.mapBootloaderState(null, null))
    }

    // --- Treble / A-B mapping (W2.1 step 1) ---

    @Test
    fun `treble status includes the VNDK version when present`() {
        assertEquals(
            "Supported · VNDK 36",
            SystemSnapshotReader.mapTrebleStatus("true", "36")
        )
        assertEquals("Supported", SystemSnapshotReader.mapTrebleStatus("true", null))
        assertEquals("Not supported", SystemSnapshotReader.mapTrebleStatus("false", null))
        assertEquals("—", SystemSnapshotReader.mapTrebleStatus(null, null))
    }

    @Test
    fun `ab status distinguishes Virtual A-B and slot`() {
        assertEquals(
            "Virtual A/B · Active slot _a",
            SystemSnapshotReader.mapAbUpdatesStatus("true", "_a", "true")
        )
        assertEquals(
            "A/B · Active slot _b",
            SystemSnapshotReader.mapAbUpdatesStatus("true", "_b", "false")
        )
        assertEquals(
            "Legacy (non-A/B)",
            SystemSnapshotReader.mapAbUpdatesStatus("false", null, null)
        )
        assertEquals("—", SystemSnapshotReader.mapAbUpdatesStatus(null, null, null))
    }

    // --- Root heuristic (W2.1 step 1) ---

    @Test
    fun `root heuristic never claims Rooted, only Possible`() {
        val (status, confidence) = SystemSnapshotReader.rootHeuristicLabel(
            suFound = false, managerFound = false, testKeys = false
        )
        assertEquals("Not detected", status)
        assertEquals("Not detected (heuristic)", confidence)

        val (possibleStatus, possibleConfidence) = SystemSnapshotReader.rootHeuristicLabel(
            suFound = true, managerFound = false, testKeys = false
        )
        assertEquals("Possible", possibleStatus)
        assertEquals("Possible (heuristic)", possibleConfidence)
        assertTrue(!possibleStatus.contains("Rooted"))
        assertTrue(!possibleConfidence.contains("Rooted"))

        val testKeysResult = SystemSnapshotReader.rootHeuristicLabel(
            suFound = false, managerFound = false, testKeys = true
        )
        assertEquals("Possible", testKeysResult.first)
    }

    // --- Format helpers (W2.1 step 1) ---

    @Test
    fun `duration formats hours minutes seconds`() {
        assertEquals("0s", SystemSnapshotReader.formatDurationMs(0L))
        assertEquals("45s", SystemSnapshotReader.formatDurationMs(45_000L))
        assertEquals("1m 30s", SystemSnapshotReader.formatDurationMs(90_000L))
        assertEquals("1h 01m 01s", SystemSnapshotReader.formatDurationMs(3_661_000L))
        assertEquals("14h 28m 42s", SystemSnapshotReader.formatDurationMs(52_122_000L))
    }

    @Test
    fun `utc offset formats with sign and minutes`() {
        assertEquals("UTC+05:30", SystemSnapshotReader.formatUtcOffset(19_800_000))
        assertEquals("UTC-08:00", SystemSnapshotReader.formatUtcOffset(-28_800_000))
        assertEquals("UTC+00:00", SystemSnapshotReader.formatUtcOffset(0))
        assertEquals("UTC+05:45", SystemSnapshotReader.formatUtcOffset(20_700_000))
    }

    @Test
    fun `dessert codename maps API levels and falls back`() {
        assertEquals("Baklava", SystemSnapshotReader.dessertCodename(36, "REL"))
        assertEquals("Vanilla Ice Cream", SystemSnapshotReader.dessertCodename(35, "REL"))
        assertEquals("Upside Down Cake", SystemSnapshotReader.dessertCodename(34, "REL"))
        assertEquals("REL", SystemSnapshotReader.dessertCodename(99, "REL"))
        assertEquals("—", SystemSnapshotReader.dessertCodename(99, ""))
    }
}
