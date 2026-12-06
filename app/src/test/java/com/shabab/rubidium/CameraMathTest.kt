package com.shabab.rubidium

import com.shabab.rubidium.data.real.camera.CameraMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W5.1 — pure camera math: crop factor, 35 mm equivalent, pixel size, AOV, role, level. */
class CameraMathTest {

    // -- Crop factor / 35 mm equivalent ------------------------------------
    // Nothing Phone (4a) main camera: 1/1.56" sensor, 5.58 mm focal length
    // → 24 mm equivalent (the fake catalog's values, cross-checked here).

    @Test
    fun `crop factor for 1 over 1_56 inch sensor is about 4_23`() {
        val diagonal = CameraMath.sensorDiagonalMm(8.19f, 6.14f)
        assertEquals(10.24, diagonal, 0.05)
        // 43.27 / 10.24 = 4.23 (the old fake catalog said 4.30, which did
        // not match its own sensor dimensions).
        assertEquals(4.23, CameraMath.cropFactor(diagonal), 0.05)
    }

    @Test
    fun `35mm equivalent of 5_58mm on that sensor is 24mm`() {
        val eq = CameraMath.equivalentFocalMm(5.58f, 4.23)
        assertEquals(23.6, eq, 0.5)
    }

    @Test
    fun `megapixels from pixel array size`() {
        assertEquals(50.3, CameraMath.megapixels(8192, 6144), 0.05)
        assertEquals(12.6, CameraMath.megapixels(4096, 3072), 0.05)
    }

    @Test
    fun `pixel size from physical width and array width`() {
        // 8.19 mm across 8192 px → 1.0 µm; binned 4096 px → 2.0 µm.
        assertEquals(1.0, CameraMath.pixelSizeUm(8.19f, 8192), 0.02)
        assertEquals(2.0, CameraMath.pixelSizeUm(8.19f, 4096), 0.02)
    }

    @Test
    fun `inch type denominator uses the vidicon 16mm convention`() {
        assertEquals(1.56, CameraMath.inchTypeDenominator(10.24), 0.02)
    }

    // -- Angle of view -------------------------------------------------------

    @Test
    fun `angle of view of the main camera is about 84 degrees diagonal`() {
        val aov = CameraMath.angleOfViewDeg(10.24, 5.58)
        assertEquals(85.0, aov, 1.5)
    }

    @Test
    fun `angle of view grows with a shorter focal length`() {
        val wide = CameraMath.angleOfViewDeg(10.24, 1.80)
        val main = CameraMath.angleOfViewDeg(10.24, 5.58)
        assertTrue(wide > main)
        assertTrue(wide > 120.0)
    }

    // -- Role classifier -----------------------------------------------------

    @Test
    fun `role classifier follows the focal length bands`() {
        val back = CameraMath.Facing.BACK
        assertEquals(CameraMath.CameraRole.ULTRA_WIDE, CameraMath.classifyRole(back, 14.0, 0f))
        assertEquals(CameraMath.CameraRole.MAIN, CameraMath.classifyRole(back, 24.0, 0f))
        assertEquals(CameraMath.CameraRole.SHORT_TELEPHOTO, CameraMath.classifyRole(back, 50.0, 0f))
        assertEquals(CameraMath.CameraRole.SHORT_TELEPHOTO, CameraMath.classifyRole(back, 70.0, 0f))
        assertEquals(CameraMath.CameraRole.TELEPHOTO, CameraMath.classifyRole(back, 71.0, 0f))
        assertEquals(CameraMath.CameraRole.TELEPHOTO, CameraMath.classifyRole(back, 120.0, 0f))
        assertEquals(CameraMath.CameraRole.MACRO, CameraMath.classifyRole(back, 24.0, 20f))
        assertEquals(CameraMath.CameraRole.FRONT, CameraMath.classifyRole(CameraMath.Facing.FRONT, 24.0, 0f))
        assertEquals(CameraMath.CameraRole.EXTERNAL, CameraMath.classifyRole(CameraMath.Facing.EXTERNAL, 24.0, 0f))
    }

    @Test
    fun `macro needs both close focus and a short focal length`() {
        // 20 diopters but a 70 mm equivalent is a telephoto, not a macro.
        assertEquals(
            CameraMath.CameraRole.TELEPHOTO,
            CameraMath.classifyRole(CameraMath.Facing.BACK, 70.0, 20f)
        )
    }

    // -- Exposure / EV formatting --------------------------------------------

    @Test
    fun `exposure formatter uses fractions below one second`() {
        assertEquals("1/16000 s", CameraMath.formatExposureTimeNs(62_500L))
        assertEquals("1/30 s", CameraMath.formatExposureTimeNs(33_333_333L))
        assertEquals("32.0 s", CameraMath.formatExposureTimeNs(32_000_000_000L))
        assertEquals("1.0 s", CameraMath.formatExposureTimeNs(1_000_000_000L))
    }

    @Test
    fun `exposure range formats both ends`() {
        assertEquals(
            "1/16000 s – 32.0 s",
            CameraMath.formatExposureRange(62_500L, 32_000_000_000L)
        )
    }

    @Test
    fun `ev range uses the step rational`() {
        // Range -6..6 with a 1/3 step → ±2.0 EV.
        assertEquals("±2.0 EV", CameraMath.formatEvRange(-6, 6, 1, 3))
    }

    // -- Focus distance / CFA / level ----------------------------------------

    @Test
    fun `minimum focus distance converts diopters to cm`() {
        assertEquals(8.0, CameraMath.minFocusCm(12.5f)!!, 0.01)
        assertEquals(null, CameraMath.minFocusCm(0f))
    }

    @Test
    fun `cfa names map the standard codes`() {
        assertEquals("RGGB", CameraMath.cfaName(0))
        assertEquals("GRBG", CameraMath.cfaName(1))
        assertEquals("BGGR", CameraMath.cfaName(3))
        assertEquals("MONO", CameraMath.cfaName(5))
        assertEquals("—", CameraMath.cfaName(99))
        assertEquals("—", CameraMath.cfaName(null))
    }

    @Test
    fun `hardware level mapper covers all five levels`() {
        assertEquals("LEGACY", CameraMath.mapHardwareLevelName(2))
        assertEquals("LIMITED", CameraMath.mapHardwareLevelName(0))
        assertEquals("FULL", CameraMath.mapHardwareLevelName(1))
        assertEquals("LEVEL_3", CameraMath.mapHardwareLevelName(3))
        assertEquals("EXTERNAL", CameraMath.mapHardwareLevelName(4))
    }
}
