package com.shabab.rubidium

import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.real.thermal.ThermalGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W3.4 — pure thermal logic. */
class ThermalGroupingTest {

    @Test
    fun `normalize milli-C and plain C, reject impossible values`() {
        assertEquals(42.3f, ThermalGrouping.normalizeTemp(42300L)!!, 0.001f)
        assertEquals(42f, ThermalGrouping.normalizeTemp(42L)!!, 0.001f)
        assertEquals(-5f, ThermalGrouping.normalizeTemp(-5000L)!!, 0.001f)
        assertNull(ThermalGrouping.normalizeTemp(-273000L)) // −273 °C is not a sensor
        assertNull(ThermalGrouping.normalizeTemp(250000L))
        assertEquals(0f, ThermalGrouping.normalizeTemp(0L)!!, 0.001f)
    }

    @Test
    fun `classify real Android zone names`() {
        // Zone type names seen on Qualcomm / MediaTek Android phones.
        assertEquals(ThermalZoneGroup.CPU_SUBSYSTEM, ThermalGrouping.classifyZone("tsens_tz_sensor0"))
        assertEquals(ThermalZoneGroup.CPU_SUBSYSTEM, ThermalGrouping.classifyZone("cpu-0-0"))
        assertEquals(ThermalZoneGroup.CPU_SUBSYSTEM, ThermalGrouping.classifyZone("cpu_big"))
        assertEquals(ThermalZoneGroup.GPU, ThermalGrouping.classifyZone("kgsl-3d0"))
        assertEquals(ThermalZoneGroup.GPU, ThermalGrouping.classifyZone("gpu"))
        assertEquals(ThermalZoneGroup.BATTERY, ThermalGrouping.classifyZone("battery"))
        assertEquals(ThermalZoneGroup.BATTERY, ThermalGrouping.classifyZone("fg_adc"))
        assertEquals(ThermalZoneGroup.DEVICE_SHELL, ThermalGrouping.classifyZone("skin"))
        assertEquals(ThermalZoneGroup.DEVICE_SHELL, ThermalGrouping.classifyZone("xo_therm"))
        assertEquals(ThermalZoneGroup.MODEM_SUBSYSTEM, ThermalGrouping.classifyZone("modem"))
        assertEquals(ThermalZoneGroup.DSP_NPU, ThermalGrouping.classifyZone("cdsp"))
        assertEquals(ThermalZoneGroup.DSP_NPU, ThermalGrouping.classifyZone("npu"))
        assertEquals(ThermalZoneGroup.CAMERA, ThermalGrouping.classifyZone("camera"))
        assertEquals(ThermalZoneGroup.DDR_MEMORY, ThermalGrouping.classifyZone("ddr"))
        assertEquals(ThermalZoneGroup.PMICS, ThermalGrouping.classifyZone("pm8550"))
        assertEquals(ThermalZoneGroup.USB_PORT, ThermalGrouping.classifyZone("charger"))
        assertEquals(ThermalZoneGroup.USB_PORT, ThermalGrouping.classifyZone("usb"))
    }

    @Test
    fun `classifier order matters and unknown falls to Other`() {
        // "pa" is in the Modem table, but "pmic" must win PMIC when both match.
        assertEquals(ThermalZoneGroup.MODEM_SUBSYSTEM, ThermalGrouping.classifyZone("pa_therm"))
        assertEquals(ThermalZoneGroup.PMICS, ThermalGrouping.classifyZone("pmic"))
        assertEquals(ThermalZoneGroup.OTHER, ThermalGrouping.classifyZone("tz_sensor_unknown"))
        assertEquals(ThermalZoneGroup.OTHER, ThermalGrouping.classifyZone(""))
    }

    @Test
    fun `map PowerManager status ints`() {
        assertEquals(ThermalSeverityLevel.NONE, ThermalGrouping.mapThermalStatus(0))
        assertEquals(ThermalSeverityLevel.LIGHT, ThermalGrouping.mapThermalStatus(1))
        assertEquals(ThermalSeverityLevel.MODERATE, ThermalGrouping.mapThermalStatus(2))
        assertEquals(ThermalSeverityLevel.SEVERE, ThermalGrouping.mapThermalStatus(3))
        assertEquals(ThermalSeverityLevel.SEVERE, ThermalGrouping.mapThermalStatus(4))
        assertEquals(ThermalSeverityLevel.SEVERE, ThermalGrouping.mapThermalStatus(5))
        assertEquals(ThermalSeverityLevel.SEVERE, ThermalGrouping.mapThermalStatus(6))
        assertEquals(ThermalSeverityLevel.NONE, ThermalGrouping.mapThermalStatus(99))
        assertNull(ThermalGrouping.exactStatusName(3))
        assertEquals("Critical", ThermalGrouping.exactStatusName(4))
        assertEquals("Emergency", ThermalGrouping.exactStatusName(5))
        assertEquals("Shutdown", ThermalGrouping.exactStatusName(6))
    }

    @Test
    fun `headroom forecast follows the fraction`() {
        assertEquals(
            "Nominal · 88% margin",
            ThermalGrouping.headroomForecast(0.12f, ThermalSeverityLevel.NONE, 34f)
        )
        assertEquals(
            "Warm · Light clock taper near 41°C",
            ThermalGrouping.headroomForecast(0.32f, ThermalSeverityLevel.LIGHT, 41f)
        )
        assertEquals(
            "Heavy throttling active",
            ThermalGrouping.headroomForecast(0.9f, ThermalSeverityLevel.SEVERE, 55f)
        )
    }

    @Test
    fun `relative event timestamps`() {
        val now = 1_769_000_000_000L
        assertEquals("just now", ThermalGrouping.formatRelativeTime(now, now))
        assertEquals("5m ago", ThermalGrouping.formatRelativeTime(now - 5 * 60_000L, now))
        assertEquals("2h 10m ago", ThermalGrouping.formatRelativeTime(now - (2 * 60 + 10) * 60_000L, now))
        assertEquals("3h ago", ThermalGrouping.formatRelativeTime(now - 3 * 60 * 60_000L, now))
    }
}
