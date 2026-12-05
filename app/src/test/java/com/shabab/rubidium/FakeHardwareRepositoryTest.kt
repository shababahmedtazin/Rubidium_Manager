package com.shabab.rubidium

import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DeviceInfoTab
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeHardwareRepositoryTest {

    @Test
    fun `device info exposes all 9 tabs, 8 CPU cores, and full report`() = runTest {
        val repo = FakeHardwareRepository()
        val state = repo.observeDeviceInfo()
            .filterIsInstance<ResourceState.Success<DeviceInfoSnapshot>>()
            .first()

        val snapshot = state.data
        assertEquals(9, DeviceInfoTab.entries.size)
        DeviceInfoTab.entries.forEach { tab ->
            assertTrue("Missing specs for $tab", snapshot.specsByTab[tab].orEmpty().isNotEmpty())
        }
        assertEquals(8, snapshot.cpuCores.size)
        val report = snapshot.buildFullReport()
        assertTrue(report.contains("Rubidium Hardware Report"))
        assertTrue(report.contains("[Network]"))
    }

    @Test
    fun `battery telemetry toggles charging simulation and updates alert ceiling`() = runTest {
        val repo = FakeHardwareRepository()
        repo.setChargeLimitAlert(90)
        val charging = repo.observeBatteryTelemetry()
            .filterIsInstance<ResourceState.Success<BatteryTelemetry>>()
            .first()
        assertTrue(charging.data.isCharging)
        assertTrue(charging.data.currentMa > 0)
        assertEquals(90, charging.data.chargeLimitAlertPct)

        repo.setChargingSimulation(false)
        val discharging = repo.observeBatteryTelemetry()
            .filterIsInstance<ResourceState.Success<BatteryTelemetry>>()
            .first()
        assertFalse(discharging.data.isCharging)
        assertTrue(discharging.data.currentMa < 0)
    }

    @Test
    fun `sensors stream 8 animated probes and run diagnostics`() = runTest {
        val repo = FakeHardwareRepository()
        val initial = repo.observeSensors(SensorRate.FAST)
            .filterIsInstance<ResourceState.Success<List<SensorReading>>>()
            .first()
        assertEquals(8, initial.data.size)

        val accel = initial.data.first()
        repo.resetSensorMinMax(accel.id)
        val testAll = repo.runAllSensorTests()
        assertEquals(8 to 8, testAll.getOrThrow())

        val afterTests = repo.observeSensors(SensorRate.FAST)
            .filterIsInstance<ResourceState.Success<List<SensorReading>>>()
            .first()
        assertTrue(afterTests.data.all { it.testStatus == SensorTestStatus.PASS })
    }

    @Test
    fun `display calibration applies presets, updates sliders, saves profile, and resets`() = runTest {
        val repo = FakeHardwareRepository()
        repo.applyDisplayPreset(DisplayPreset.WARM_NIGHT)
        val warm = repo.observeDisplayCalibration().first()
        assertEquals(DisplayPreset.WARM_NIGHT, warm.activePreset)
        assertTrue(warm.warmth > 0.7f)

        repo.updateDisplayCalibration { it.copy(saturation = 0.90f) }
        val custom = repo.observeDisplayCalibration().first()
        assertNull(custom.activePreset)
        assertEquals(0.90f, custom.saturation, 0.001f)

        val saveMsg = repo.saveDisplayProfile("Studio Reference").getOrThrow()
        assertTrue(saveMsg.contains("Studio Reference"))
        assertEquals("Studio Reference", repo.observeDisplayCalibration().first().savedProfileName)

        repo.resetDisplayCalibration()
        assertEquals(DisplayPreset.NATURAL, repo.observeDisplayCalibration().first().activePreset)
    }
}
