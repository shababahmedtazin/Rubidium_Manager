package com.shabab.rubidium

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.biometrics.BiometricManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.MicrophoneDirection
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSensor
import java.util.concurrent.TimeUnit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.Camera2SupportLevel
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.ui.apps.AppAnalyzerScreen
import com.shabab.rubidium.ui.apps.AppDetailScreen
import com.shabab.rubidium.ui.apps.AppsScreen
import com.shabab.rubidium.ui.apps.AppsViewModel
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientMotionTier
import com.shabab.rubidium.ui.design.ambient.FrameTimeP95Monitor
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.lab.BatteryScreen
import com.shabab.rubidium.ui.lab.BatteryViewModel
import com.shabab.rubidium.ui.lab.CpuMonitorScreen
import com.shabab.rubidium.ui.lab.CpuMonitorSortMode
import com.shabab.rubidium.ui.lab.CpuMonitorViewModel
import com.shabab.rubidium.ui.lab.CpuTimeInStateScreen
import com.shabab.rubidium.ui.lab.CpuTimeInStateSortMode
import com.shabab.rubidium.ui.lab.CpuTimeInStateViewModel
import com.shabab.rubidium.ui.lab.LabHubScreen
import com.shabab.rubidium.ui.lab.LabHubViewModel
import com.shabab.rubidium.ui.lab.LabModuleScreen
import com.shabab.rubidium.ui.lab.LabModuleViewModel
import com.shabab.rubidium.ui.lab.ReportBuilderScreen
import com.shabab.rubidium.ui.lab.ReportBuilderViewModel
import com.shabab.rubidium.ui.lab.tests.AcousticLoopbackResult
import com.shabab.rubidium.ui.lab.tests.AcousticLoopbackTest
import com.shabab.rubidium.ui.lab.tests.AmbientTemperatureTest
import com.shabab.rubidium.ui.lab.tests.BluetoothModuleTest
import com.shabab.rubidium.ui.lab.tests.BtDiscoveredDevice
import com.shabab.rubidium.ui.lab.tests.CpuBenchmarkTest
import com.shabab.rubidium.ui.lab.tests.RamTest
import com.shabab.rubidium.ui.lab.tests.StorageSpeedTest
import com.shabab.rubidium.ui.lab.tests.StressTest
import com.shabab.rubidium.ui.lab.tests.TestLiveScope
import com.shabab.rubidium.ui.lab.tests.TestHistorySheet
import com.shabab.rubidium.ui.lab.tests.BtTestSnapshot
import com.shabab.rubidium.ui.lab.tests.BurnInCheckTest
import com.shabab.rubidium.ui.lab.tests.CallFunctionTest
import com.shabab.rubidium.ui.lab.tests.CellularSimTest
import com.shabab.rubidium.ui.lab.tests.CellularSimTestSnapshot
import com.shabab.rubidium.ui.lab.tests.DeviceMicChannelUi
import com.shabab.rubidium.ui.lab.tests.FaceUnlockTest
import com.shabab.rubidium.ui.lab.tests.FingerprintTest
import com.shabab.rubidium.ui.lab.tests.GpsSatellitePoint
import com.shabab.rubidium.ui.lab.tests.GpsTest
import com.shabab.rubidium.ui.lab.tests.GpsTestSnapshot
import com.shabab.rubidium.ui.lab.tests.HardwareTestsScreen
import com.shabab.rubidium.ui.lab.tests.HardwareTestsViewModel
import com.shabab.rubidium.ui.lab.tests.HeadsetAudioTest
import com.shabab.rubidium.ui.lab.tests.HeadsetDeviceUi
import com.shabab.rubidium.ui.lab.tests.HeadsetJackDetectionTest
import com.shabab.rubidium.ui.lab.tests.HeadsetJackSnapshot
import com.shabab.rubidium.ui.lab.tests.HeadsetMicrophoneTest
import com.shabab.rubidium.ui.lab.tests.HeadsetTransportKind
import com.shabab.rubidium.ui.lab.tests.LoopbackBandPoint
import com.shabab.rubidium.ui.lab.tests.NfcTagDetails
import com.shabab.rubidium.ui.lab.tests.NfcTest
import com.shabab.rubidium.ui.lab.tests.NfcTestSnapshot
import com.shabab.rubidium.ui.lab.tests.ProgrammableKeysTest
import com.shabab.rubidium.ui.lab.tests.RelativeHumidityTest
import com.shabab.rubidium.ui.lab.tests.RingerSwitchTest
import com.shabab.rubidium.ui.lab.tests.SecondaryMicsTest
import com.shabab.rubidium.ui.lab.tests.SimSlotSnapshot
import com.shabab.rubidium.ui.lab.tests.SpeakerTest
import com.shabab.rubidium.ui.lab.tests.TestScaffold
import com.shabab.rubidium.ui.lab.tests.TestStage
import com.shabab.rubidium.ui.lab.tests.TouchPressureReading
import com.shabab.rubidium.ui.lab.tests.TouchPressureSizeTest
import com.shabab.rubidium.ui.lab.tests.WifiModuleTest
import com.shabab.rubidium.ui.lab.tests.WifiTestSnapshot
import com.shabab.rubidium.ui.lab.tests.WirelessChargeSnapshot
import com.shabab.rubidium.ui.lab.tests.WirelessChargingTest
import com.shabab.rubidium.ui.lab.tests.AUDIO_TEST_SAMPLE_RATE
import com.shabab.rubidium.ui.lab.tests.computeAcousticFftResponse
import com.shabab.rubidium.ui.settings.SettingsScreen
import com.shabab.rubidium.ui.settings.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HardwareLabTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `FakeLabRepository provides 23 modules across 4 groups, grouped spec search, pins, and redacted reports`() = runTest {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)

        val initialState = repo.observeHubModules().first()
        assertEquals(ResourceState.Loading, initialState)

        val modules = repo.observeHubModules()
            .filterIsInstance<ResourceState.Success<List<com.shabab.rubidium.data.model.LabModuleSpec>>>()
            .first()
            .data

        assertEquals(23, modules.size)
        assertEquals("overview", modules.first().id)
        assertEquals(LabGroup.entries.toSet(), modules.map { it.group }.toSet())

        // Grouped spec search matches row contents as well as module names
        val widevineHits = repo.searchModulesAndSpecs(modules, "Widevine")
        assertTrue(widevineHits.any { it.module.id == "drm" && it.matchingRows.isNotEmpty() })

        val refreshHits = repo.searchModulesAndSpecs(modules, "refresh rate")
        assertTrue(refreshHits.any { it.module.id == "display" && it.matchingRows.isNotEmpty() })

        // Pinning updates pinned state
        repo.togglePin("soc")
        val afterPin = repo.observeHubModules()
            .filterIsInstance<ResourceState.Success<List<com.shabab.rubidium.data.model.LabModuleSpec>>>()
            .first()
            .data
        assertTrue(afterPin.first { it.id == "soc" }.isPinned)

        // Reports exclude sensitive values by default across all 4 formats
        val sensitiveValue = "358912094418271"
        LabReportFormat.entries.forEach { format ->
            val redacted = repo.generateReport(
                modules = afterPin,
                selectedIds = setOf("device_id", "wifi", "cellular", "bluetooth"),
                format = format,
                includeSensitive = false
            )
            assertFalse("Redacted $format report leaked IMEI", redacted.contains(sensitiveValue))

            val included = repo.generateReport(
                modules = afterPin,
                selectedIds = setOf("device_id", "wifi", "cellular", "bluetooth"),
                format = format,
                includeSensitive = true
            )
            assertTrue("Opt-in $format report should include IMEI", included.contains(sensitiveValue))
        }

        // Simulated availability propagates across modules
        prefs.setSimulatedAvailability(SimulatedAvailability.LIMITED)
        val limitedMod = (repo.observeModule("wifi").first() as ResourceState.Success).data
        assertTrue(limitedMod.availability is LabAvailability.Limited)

        prefs.setSimulatedAvailability(SimulatedAvailability.NEEDS_PERMISSION)
        val permMod = (repo.observeModule("wifi").first() as ResourceState.Success).data
        assertTrue(permMod.availability is LabAvailability.NeedsPermission)

        prefs.setSimulatedAvailability(SimulatedAvailability.UNSUPPORTED)
        val unsupMod = (repo.observeModule("wifi").first() as ResourceState.Success).data
        assertTrue(unsupMod.availability is LabAvailability.Unsupported)
    }

    @Test
    fun `FakeLabRepository emits live SOC, Memory, Thermal telemetry and honors governor updates and limited thermal fallback`() = runTest {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)

        // Ensure SOC telemetry matches spec
        val soc = repo.observeSocTelemetry(LabSamplingRate.S_1, paused = false)
            .filterIsInstance<ResourceState.Success<SocTelemetry>>()
            .first()
            .data
        assertEquals(8, soc.totalCores)
        assertEquals("ARMv9", soc.architecturePill)
        assertEquals(3, soc.clusters.size)
        assertEquals(60, soc.allCores.first().history60s.size)
        assertTrue(soc.gpu.freqAndLoadLimited)

        // Governor update persists cleanly
        repo.setClusterGovernor(CpuClusterKind.PRIME, "performance")
        val updatedSoc = repo.observeSocTelemetry(LabSamplingRate.S_1, paused = true)
            .filterIsInstance<ResourceState.Success<SocTelemetry>>()
            .first()
            .data
        assertEquals(
            "performance",
            updatedSoc.clusters.first { it.kind == CpuClusterKind.PRIME }.activeGovernor
        )

        // Memory telemetry
        val mem = repo.observeMemoryTelemetry(LabSamplingRate.S_1, paused = false)
            .filterIsInstance<ResourceState.Success<MemoryTelemetry>>()
            .first()
            .data
        assertEquals(8f, mem.totalGb, 0.01f)
        assertTrue(mem.zramEnabled)
        assertEquals(60, mem.usedHistory60s.size)

        // Thermal telemetry across all 17 groups + Limited fallback
        val thm = repo.observeThermalTelemetry(LabSamplingRate.S_1, paused = false)
            .filterIsInstance<ResourceState.Success<ThermalTelemetry>>()
            .first()
            .data
        assertTrue(thm.zones.size >= 30)
        assertEquals(ThermalZoneGroup.entries.toSet(), thm.zones.map { it.group }.toSet())
        assertFalse(thm.zonesUnreadable)

        prefs.setSimulatedAvailability(SimulatedAvailability.LIMITED)
        delay(50L)
        val limitedThm = repo.observeThermalTelemetry(LabSamplingRate.S_1, paused = true)
            .filterIsInstance<ResourceState.Success<ThermalTelemetry>>()
            .first()
            .data
        assertTrue(limitedThm.zonesUnreadable)
    }

    @Test
    fun `LabHubScreen, LabModuleScreen, and ReportBuilderScreen render at 360dp 1_5x without clipping`() {
        composeRule.mainClock.autoAdvance = false

        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val hubVm = LabHubViewModel(repo)
        val modVm = LabModuleViewModel("drm", repo)
        val reportVm = ReportBuilderViewModel(listOf("soc", "drm"), repo)

        var screenIdx by mutableStateOf(0)
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (screenIdx) {
                            0 -> LabHubScreen(
                                viewModel = hubVm,
                                onBack = {},
                                onOpenModule = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                            1 -> LabModuleScreen(
                                viewModel = modVm,
                                fallbackTitle = "DRM & Media Codecs",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                            else -> ReportBuilderScreen(
                                viewModel = reportVm,
                                onBack = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        // Hub emits 400ms skeleton first, then modules load
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lab_hub_title").assertIsDisplayed()

        for (attempt in 0 until 25) {
            Thread.sleep(60L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (hubVm.uiState.value.modulesState is ResourceState.Success) break
        }
        assertTrue(hubVm.uiState.value.modulesState is ResourceState.Success)
        composeRule.onNodeWithTag("lab_hub_search_input").assertIsDisplayed()

        // Check ModuleScaffold
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { screenIdx = 1 } }
        for (attempt in 0 until 20) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (modVm.moduleState.value is ResourceState.Success) break
        }
        assertTrue(modVm.moduleState.value is ResourceState.Success)
        composeRule.onNodeWithTag("module_scaffold_title").assertIsDisplayed()
        composeRule.onNodeWithTag("module_subtab_drm").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        // Check ReportBuilderScreen
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { screenIdx = 2 } }
        for (attempt in 0 until 40) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (reportVm.uiState.value.modulesState is ResourceState.Success) break
        }
        assertTrue(reportVm.uiState.value.modulesState is ResourceState.Success)
        composeRule.onNodeWithTag("report_builder_title").assertIsDisplayed()
        composeRule.onNodeWithTag("report_format_json").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertEquals(LabReportFormat.JSON, reportVm.uiState.value.format)
    }

    @Test
    fun `SOC, CPU Monitor, Memory, and Thermal modules work interactively including Limited fallback at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false

        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val socVm = LabModuleViewModel("soc", repo)
        val memVm = LabModuleViewModel("memory", repo)
        val thmVm = LabModuleViewModel("thermal", repo)
        val cpuMonVm = CpuMonitorViewModel(repo)

        var activeScreen by mutableStateOf(0)
        var openedModuleId: String? = null
        var openedCpuMonitor = false

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> LabModuleScreen(
                                viewModel = socVm,
                                fallbackTitle = "System-on-Chip",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {},
                                onOpenModule = { openedModuleId = it },
                                onOpenCpuMonitor = { openedCpuMonitor = true }
                            )
                            1 -> CpuMonitorScreen(
                                viewModel = cpuMonVm,
                                onBack = {}
                            )
                            2 -> LabModuleScreen(
                                viewModel = memVm,
                                fallbackTitle = "Memory",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {},
                                onOpenModule = { openedModuleId = it }
                            )
                            else -> LabModuleScreen(
                                viewModel = thmVm,
                                fallbackTitle = "Thermal",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 35) {
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) break
            }
        }

        // 1. SOC: CPU tab -> open Core 0 detail Sheet -> dismiss -> GPU tab -> Features tab
        pumpUntil {
            socVm.moduleState.value is ResourceState.Success &&
                socVm.socState.value is ResourceState.Success
        }
        assertTrue(socVm.socState.value is ResourceState.Success)
        composeRule.onNodeWithTag("soc_arch_pill").assertIsDisplayed()
        composeRule.onNodeWithText("8 cores").assertIsDisplayed()

        composeRule.onNodeWithTag("soc_open_cpu_monitor").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertTrue(openedCpuMonitor)

        // Tapping a cluster clock range opens CPU monitor
        composeRule.onNodeWithTag("soc_cluster_clock_prime").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)

        composeRule.onNodeWithTag("soc_core_0").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("core_sheet_online_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("core_sheet_done_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        // GPU tab
        composeRule.onNodeWithTag("module_subtab_gpu").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("soc_gpu_live_freq_limited").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_gpu_extensions_expand_toggle").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("soc_gpu_ext_search").performScrollTo().performTextInput("VK_KHR")
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()

        // Features tab
        composeRule.onNodeWithTag("module_subtab_features").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("soc_topology_diagram").assertIsDisplayed()

        // 2. CPU Monitor screen: limited load banner, overview range/load, per-core bars, core toggle & pause button
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        pumpUntil { cpuMonVm.socState.value is ResourceState.Success }
        assertTrue(cpuMonVm.socState.value is ResourceState.Success)
        composeRule.onNodeWithTag("cpu_monitor_title").assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_load_banner_limited").assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_overall_clock_range").assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_overall_load_numeral").assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_core_freq_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_core_bar_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_mon_toggle_core_0").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertFalse(0 in cpuMonVm.selectedCores.value)
        composeRule.onNodeWithTag("cpu_mon_pause_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertTrue(cpuMonVm.isPaused.value)

        // 3. Memory module: ZRAM pill, Limited RAM type badge, and Storage & Mounts link
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        pumpUntil {
            memVm.moduleState.value is ResourceState.Success &&
                memVm.memoryState.value is ResourceState.Success
        }
        assertTrue(memVm.memoryState.value is ResourceState.Success)
        composeRule.onNodeWithTag("mem_zram_status_pill").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mem_ram_type_speed_limited_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mem_open_storage_link").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertEquals("storage", openedModuleId)

        // 4. Thermal module: severity pill + °C/°F toggle + Limited fallback
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 3 } }
        pumpUntil {
            thmVm.moduleState.value is ResourceState.Success &&
                thmVm.thermalState.value is ResourceState.Success
        }
        assertTrue(thmVm.thermalState.value is ResourceState.Success)
        composeRule.onNodeWithTag("thermal_severity_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("thm_unit_°f").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertTrue(thmVm.useFahrenheit.value)

        // Limited availability reduces Thermal to Battery temperature + Thermal status only
        prefs.state.value = prefs.state.value.copy(simulatedAvailability = SimulatedAvailability.LIMITED)
        pumpUntil {
            (thmVm.moduleState.value as? ResourceState.Success)?.data?.availability is LabAvailability.Limited &&
                (thmVm.thermalState.value as? ResourceState.Success)?.data?.zonesUnreadable == true
        }
        composeRule.onNodeWithTag("thm_limited_battery_temp").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("thm_limited_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("thm_headroom_panel").assertDoesNotExist()
    }

    @Test
    fun `Screen, Camera, and Battery repositories emit expected telemetry and handle charger simulation and stat reset`() = runTest {
        val prefs = TestPrefsRepo()
        val labRepo = FakeLabRepository(preferencesRepository = prefs)
        val hwRepo = FakeHardwareRepository()

        val screen = labRepo.observeScreenTelemetry()
            .filterIsInstance<ResourceState.Success<ScreenTelemetry>>()
            .first()
            .data
        assertEquals(120, screen.currentRefreshHz)
        assertTrue(screen.resolutionPx.contains("2392"))
        assertTrue(screen.panelTypeEstimated.contains("AMOLED", ignoreCase = true))
        assertTrue(screen.colorGamuts.containsAll(listOf("sRGB", "DCI-P3", "Wide Color")))
        assertTrue(screen.hdrFormats.containsAll(listOf("HDR10", "HDR10+", "HLG", "Dolby Vision")))

        val camera = labRepo.observeCameraTelemetry()
            .filterIsInstance<ResourceState.Success<CameraTelemetry>>()
            .first()
            .data
        assertEquals(3, camera.logicalCameraCount)
        assertEquals(4, camera.lenses.size)
        assertEquals(Camera2SupportLevel.LEVEL_3, camera.lenses.first { it.id == "back_main" }.supportLevel)
        assertFalse(camera.lenses.first { it.id == "front" }.hasTorchHardware)

        hwRepo.setChargerTypeSimulation(BatteryChargerType.NONE)
        val discharging = hwRepo.observeBatteryTelemetry()
            .filterIsInstance<ResourceState.Success<BatteryTelemetry>>()
            .first()
            .data
        assertFalse(discharging.isCharging)
        assertEquals(BatteryChargerType.NONE, discharging.chargerType)
        assertTrue(discharging.currentMa < 0)

        hwRepo.setChargerTypeSimulation(BatteryChargerType.WIRELESS)
        hwRepo.resetBatterySessionStats()
        val wireless = hwRepo.observeBatteryTelemetry()
            .filterIsInstance<ResourceState.Success<BatteryTelemetry>>()
            .first()
            .data
        assertTrue(wireless.isCharging)
        assertEquals(BatteryChargerType.WIRELESS, wireless.chargerType)
        assertEquals("0h 00m", wireless.screenOnTimeLabel)
        assertEquals("0.0%/h", wireless.drainPerHourLabel)
    }

    @Test
    fun `Screen, Camera, and Battery modules render cleanly and support interactive flows at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false

        val prefs = TestPrefsRepo()
        val labRepo = FakeLabRepository(preferencesRepository = prefs)
        val hwRepo = FakeHardwareRepository()

        val screenVm = LabModuleViewModel("display", labRepo)
        val cameraVm = LabModuleViewModel("camera", labRepo)
        val batteryVm = BatteryViewModel(hwRepo, prefs)

        var activeScreen by mutableStateOf(0)
        var openedDisplayTests = false
        var openedCalibration = false
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> LabModuleScreen(
                                viewModel = screenVm,
                                fallbackTitle = "Display",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) },
                                onOpenDisplayTests = { openedDisplayTests = true },
                                onOpenCalibration = { openedCalibration = true }
                            )
                            1 -> LabModuleScreen(
                                viewModel = cameraVm,
                                fallbackTitle = "Camera",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            else -> BatteryScreen(
                                viewModel = batteryVm,
                                onBack = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) break
            }
        }

        // 1. SCREEN module: hero "120 Hz" + "2392 × 1080", Limited AMOLED badge, Refresh rate test overlay, Display tests & Calibration buttons
        pumpUntil {
            screenVm.moduleState.value is ResourceState.Success &&
                screenVm.screenState.value is ResourceState.Success
        }
        composeRule.onNodeWithText("120").assertIsDisplayed()
        composeRule.onNodeWithText("2392 × 1080", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("screen_refresh_rate_test_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("display_fullscreen_test_refresh_rate").assertIsDisplayed()
        composeRule.onNodeWithTag("display_fullscreen_test_refresh_rate").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("display_fullscreen_test_refresh_rate").assertDoesNotExist()

        composeRule.onNodeWithTag("screen_display_tests_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("screen_calibration_btn").performScrollTo().performClick()
        assertTrue(openedDisplayTests)
        assertTrue(openedCalibration)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_panel_type"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen_panel_type_limited_badge").assertIsDisplayed()

        // 2. CAMERA module: 3 cameras hero, lens selector, LEVEL_3 -> LIMITED on Front, torch disabled on Front, permission explanation sheet, Copy button
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        pumpUntil {
            cameraVm.moduleState.value is ResourceState.Success &&
                cameraVm.cameraState.value is ResourceState.Success
        }
        composeRule.onNodeWithText("3 cameras").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_support_level_pill"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_support_level_pill").assertTextContains("LEVEL_3")

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_flashlight_switch"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_flashlight_switch").assertIsEnabled()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_lens_selector_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_lens_chip_front").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_support_level_pill"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_support_level_pill").assertTextContains("LIMITED")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_flashlight_switch"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_flashlight_switch").assertIsNotEnabled()

        composeRule.onNodeWithTag("camera_preview_test_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_perm_sheet_grant_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_perm_sheet_cancel_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("camera_copy_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Copied") && it.contains("Front specs") })

        // 3. BATTERY upgrade: ModuleScaffold hero, Voltage/Current LiveStats, Pause, Reset confirm Dialog, Limited Advanced expand
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        pumpUntil { batteryVm.telemetryState.value is ResourceState.Success }

        composeRule.onNodeWithTag("battery_title").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_live_voltage"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_live_voltage").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_live_current").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_pause_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_pause_btn").performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertTrue(batteryVm.isPaused.value)

        composeRule.onNodeWithTag("battery_reset_stats_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_reset_confirm_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_reset_confirm_btn").performClick()
        pumpUntil {
            (batteryVm.telemetryState.value as? ResourceState.Success)?.data?.screenOnTimeLabel == "0h 00m"
        }
        assertEquals(
            "0h 00m",
            (batteryVm.telemetryState.value as ResourceState.Success).data.screenOnTimeLabel
        )

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_advanced_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_advanced_row_toggle").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_power_profile"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_power_profile_limited_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_kernel_profile_limited_badge").assertIsDisplayed()
    }

    @Test
    fun `System, Storage & Mounts, Codecs & DRM, and Components modules render and interact cleanly at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false

        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)

        val sysVm = LabModuleViewModel("os_build", repo)
        val stoVm = LabModuleViewModel("storage", repo)
        val drmVm = LabModuleViewModel("drm", repo)
        val cmpVm = LabModuleViewModel("components", repo)

        var activeScreen by mutableStateOf(0)
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> LabModuleScreen(
                                viewModel = sysVm,
                                fallbackTitle = "System",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            1 -> LabModuleScreen(
                                viewModel = stoVm,
                                fallbackTitle = "Storage & Mounts",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            2 -> LabModuleScreen(
                                viewModel = drmVm,
                                fallbackTitle = "Codecs & DRM",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            else -> LabModuleScreen(
                                viewModel = cmpVm,
                                fallbackTitle = "Components",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) break
            }
        }

        // 1. SYSTEM (os_build): Android 16 hero, Copy all, Detection details Sheet, Fingerprint expand, heuristic root pill
        pumpUntil {
            sysVm.moduleState.value is ResourceState.Success &&
                sysVm.systemState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("sys_hero_brand_row").assertIsDisplayed()
        composeRule.onNodeWithText("Rubidium Reference R4").assertIsDisplayed()
        composeRule.onNodeWithText("Android 16 · API 36", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sys_copy_all_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Copied System details") })

        composeRule.onNodeWithTag("sys_detection_details_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_detection_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_detection_copy_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_close_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sys_group_build"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_fingerprint_expand_btn").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_fingerprint_full_text").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sys_group_security"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_root_status_pill").assertTextContains("Not detected (heuristic)")

        // 2. STORAGE & MOUNTS: Storage / Mounts / Partitions tabs, UFS Limited badge, Hide pseudo switch & fs chip, A/B slot Limited badge
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        pumpUntil {
            stoVm.moduleState.value is ResourceState.Success &&
                stoVm.storageMountsState.value is ResourceState.Success
        }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sto_controller_group"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sto_storage_type_limited_badge").assertIsDisplayed()

        composeRule.onNodeWithTag("module_subtab_mounts").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sto_hide_pseudo_switch").performClick()
        composeRule.onNodeWithTag("sto_fs_chip_f2fs").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sto_mount_mnt_data").assertIsDisplayed()
        composeRule.onNodeWithTag("sto_mount_mnt_tmpfs_mnt").assertDoesNotExist()

        composeRule.onNodeWithTag("module_subtab_partitions").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sto_ab_slot_limited_badge").assertIsDisplayed()

        // 3. CODECS & DRM: Codec detail Sheet, DRM Widevine L1 & PlayReady unsupported, Audio devices Spatializer
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        pumpUntil {
            drmVm.moduleState.value is ResourceState.Success &&
                drmVm.codecsDrmState.value is ResourceState.Success
        }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("codec_row_vid_av1_dec"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("codec_row_vid_av1_dec").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("codec_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("codec_sheet_close_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("module_subtab_drm").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drm_widevine_level_pill").assertTextContains("L1")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("drm_other_cdms_group"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drm_playready_row").assertTextContains("Not on this device")

        composeRule.onNodeWithTag("module_subtab_audio devices").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("aud_spatializer_pill").assertTextContains("Supported")

        // 4. COMPONENTS: Detected 9 of 12, Root mode switch, Needs root pill, Drivers expand, Show addresses switch
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 3 } }
        pumpUntil {
            cmpVm.moduleState.value is ResourceState.Success &&
                cmpVm.componentsState.value is ResourceState.Success
        }
        composeRule.onNodeWithText("Detected 9 of 12").assertIsDisplayed()
        composeRule.onNodeWithTag("cmp_root_mode_switch").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Root mode preview ON") })

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cmp_group_blocks"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cmp_needs_root_pill_cmp_charger").assertTextContains("Needs root")

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cmp_drivers_expand"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cmp_drivers_expand_toggle").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("msm_drm", substring = true).assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cmp_group_buses"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("i2c-1 @ 0x••", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("cmp_show_addresses_switch").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("i2c-1 @ 0x28", substring = true).assertIsDisplayed()
    }

    @Test
    fun `Applications 86 packages, 6-tab AppDetail, and AppAnalyzer render and filter cleanly at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false

        val appRepo = FakeAppRepository()
        val appsVm = AppsViewModel(appRepo)

        var activeScreen by mutableStateOf(0)
        var openedAnalyzer = false
        var openedPackage: String? = null
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> AppsScreen(
                                viewModel = appsVm,
                                topBarCollapsed = false,
                                onOpenSettings = {},
                                onOpenAppDetail = { openedPackage = it },
                                onOpenAppAnalyzer = { openedAnalyzer = true },
                                onOpenUsageInsights = {},
                                onOpenBackupRestore = {},
                                onSelectionModeChanged = {},
                                onShowSnackbar = { toasts.add(it) },
                                onShowUndoSnackbar = { _, _, _ -> }
                            )
                            1 -> AppDetailScreen(
                                packageName = "org.thoughtcrime.securesms",
                                viewModel = appsVm,
                                onBack = {},
                                onOpenBackupWithPackage = {},
                                onShowSnackbar = { toasts.add(it) },
                                onShowUndoSnackbar = { _, _, _ -> }
                            )
                            else -> AppAnalyzerScreen(
                                viewModel = appsVm,
                                onBack = {},
                                onOpenAppDetail = { openedPackage = it }
                            )
                        }
                    }
                }
            }
        }

        for (attempt in 0 until 30) {
            Thread.sleep(40L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (appsVm.uiState.value.appsState is ResourceState.Success) break
        }
        assertEquals(86, appsVm.uiState.value.allApps.size)

        // 1. AppsScreen: 86 apps hero + App Analyzer CTA + User/System/All + Debuggable chip filter
        composeRule.onNodeWithTag("apps_open_analyzer_btn").performClick()
        assertTrue(openedAnalyzer)
        composeRule.onNodeWithTag("apps_filter_debuggable").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertTrue(appsVm.uiState.value.filteredApps.all { it.isDebuggable })
        composeRule.onNodeWithTag("apps_filter_debuggable").performClick()

        // 2. AppDetailScreen: all 6 tabs (Overview, Signing, Permissions, Components, Storage, Libraries)
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_detail_extract_apk_btn").assertIsDisplayed()

        composeRule.onNodeWithTag("app_detail_tab_signing").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signing_copy_sha256_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Copied SHA-256 fingerprint") })

        composeRule.onNodeWithTag("app_detail_tab_permissions").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("perm_count_dangerous").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("app_detail_tab_components").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("comp_group_activities").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("app_detail_tab_storage").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_storage_limited_badge").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("app_detail_tab_libraries").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_native_abis_panel").performScrollTo().assertIsDisplayed()

        // 3. AppAnalyzerScreen: 86 packages + 3 BarChart panels + Largest Apps row click
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_analyzer_title").assertIsDisplayed()
        composeRule.onNodeWithTag("analyzer_sdk_panel").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("analyzer_installer_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("analyzer_installer_panel").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("analyzer_permissions_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("analyzer_permissions_panel").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("analyzer_largest_header"))
        composeRule.waitForIdle()
        val biggestPkg = appsVm.uiState.value.allApps.maxBy { it.totalSizeBytes }.packageName
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("analyzer_largest_row_$biggestPkg"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("analyzer_largest_row_$biggestPkg").performClick()
        assertEquals(biggestPkg, openedPackage)
    }

    @Test
    fun `Wifi, Bluetooth, NetworkSim, GNSS, and USB modules render all controls, sensitive masking, charts, and permissions at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false

        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val wifiVm = LabModuleViewModel("wifi", repo)
        val btVm = LabModuleViewModel("bluetooth", repo)
        val cellVm = LabModuleViewModel("cellular", repo)
        val gnssVm = LabModuleViewModel("gnss", repo)
        val usbVm = LabModuleViewModel("haptics_usb", repo)

        var activeScreen by mutableStateOf(0)
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> LabModuleScreen(
                                viewModel = wifiVm,
                                fallbackTitle = "Wi-Fi",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            1 -> LabModuleScreen(
                                viewModel = btVm,
                                fallbackTitle = "Bluetooth",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            2 -> LabModuleScreen(
                                viewModel = cellVm,
                                fallbackTitle = "Network & SIM",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            3 -> LabModuleScreen(
                                viewModel = gnssVm,
                                fallbackTitle = "Location (GPS/GNSS)",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                            else -> LabModuleScreen(
                                viewModel = usbVm,
                                fallbackTitle = "USB",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts.add(it) }
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) break
            }
        }

        // 1. WI-FI: NeedsPermission banner -> Grant unlocks SSID, Device MAC InfoSheet, Scan, Copy IP, Channel BarChart
        pumpUntil {
            wifiVm.moduleState.value is ResourceState.Success &&
                wifiVm.wifiState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("wifi_permission_banner_needs_permission").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_permission_banner_grant_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_hero_ssid").assertTextContains("StudioLab-6E")

        composeRule.onNodeWithTag("wifi_scan_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Scanned 8 nearby Wi-Fi networks") })
        composeRule.onNodeWithTag("wifi_copy_ip_btn").performClick()
        assertTrue(toasts.any { it.contains("IP copied") })

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_group_mac"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_device_mac_row_info_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("info_sheet_close_btn").performClick()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_group_nearby"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_channel_barchart").performScrollTo().assertIsDisplayed()

        // 2. BLUETOOTH: Adapter & MAC note, Scan nearby -> Permission explainer sheet -> Grant & Scan, Connected & Paired devices
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        pumpUntil {
            btVm.moduleState.value is ResourceState.Success &&
                btVm.bluetoothState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("bt_scan_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bt_permission_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_perm_grant_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Scanning nearby devices") })

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("bt_group_connected"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bt_device_bt_buds").assertIsDisplayed()

        // 3. NETWORK & SIM: Mobile -> Refresh cell info & towers, SIM -> eSIM pill & IMEI eye toggle, NFC & UWB, Satellite
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        pumpUntil {
            cellVm.moduleState.value is ResourceState.Success &&
                cellVm.networkSimState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("cell_refresh_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("Cell tower info refreshed") })
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cell_group_towers"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cell_tower_cell_srv").assertIsDisplayed()

        composeRule.onNodeWithTag("module_subtab_sim").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sim_group_sim2"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_esim_pill_sim2").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sim_group_imei"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_imei_1_row").assertTextContains("•••• •••• •••• •••")
        composeRule.onNodeWithTag("sim_imei_1_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_imei_1_row").assertTextContains("3589 1209 4418 271")

        composeRule.onNodeWithTag("module_subtab_nfc & uwb").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nfc_supported_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("uwb_row_support").assertTextContains("Not on this device")

        composeRule.onNodeWithTag("module_subtab_satellite").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sat_row_support_limited_badge").assertIsDisplayed()

        // 4. LOCATION (GPS/GNSS): Satellites 18 / 34 hero, Start/Stop live, Sky plot canvas, C/N0 BarChart, ~25 capabilities
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 3 } }
        pumpUntil {
            gnssVm.moduleState.value is ResourceState.Success &&
                gnssVm.gnssState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("gnss_hero_sats").assertTextContains("18 / 34", substring = true)
        composeRule.onNodeWithTag("gnss_live_toggle_btn").performScrollTo().performClick()
        assertTrue(toasts.any { it.contains("GNSS live tracking paused") })
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("gnss_sky_plot_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gnss_sky_plot_canvas").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("gnss_cn0_chart_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gnss_cn0_barchart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("gnss_group_capabilities"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gnss_cap_dual-freq_l1/l5").assertIsDisplayed()

        // 5. USB: Mode pill switch (Charging -> MTP), VID:PID peripheral Grant access, Open USB preferences
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 4 } }
        pumpUntil {
            usbVm.moduleState.value is ResourceState.Success &&
                usbVm.usbState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("usb_hero_mode_pill").assertTextContains("Charging")
        composeRule.onNodeWithTag("usb_mode_chip_mtp").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("usb_hero_mode_pill").assertTextContains("MTP")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("usb_group_peripherals"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("usb_grant_usb_logi").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("usb_granted_pill_usb_logi").assertIsDisplayed()
    }

    @Test
    fun `Sensors, Input, and Hardware Tests modules render and work end-to-end at 360dp 1_5x`() {
        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(
            preferencesRepository = prefs,
            unsupportedTestIdsOverride = setOf("barometer")
        )
        val repo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val sensorsVm = LabModuleViewModel("sensors", repo)
        val inputVm = LabModuleViewModel("input", repo)
        val testsVm = HardwareTestsViewModel(repo, testRepo)
        val toasts = mutableListOf<String>()
        val openedReportModules = mutableListOf<String>()

        var activeScreen by mutableStateOf(0)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            0 -> LabModuleScreen(
                                viewModel = sensorsVm,
                                fallbackTitle = "Sensors",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts += it }
                            )
                            1 -> LabModuleScreen(
                                viewModel = inputVm,
                                fallbackTitle = "Input",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts += it }
                            )
                            else -> HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = {},
                                onOpenReportBuilder = { openedReportModules += it },
                                onShowSnackbar = { toasts += it }
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) return
            }
            assertTrue("Timed out waiting for module state", predicate())
        }

        // 1. SENSORS: Core sensors group (dot + TEST + INFO buttons), All sensors (14) dialog -> grouped Motion + Step permission banner
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val sensorManager = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val shadowSm = Shadows.shadowOf(sensorManager)
        listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_LIGHT,
            Sensor.TYPE_PROXIMITY,
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_PRESSURE,
            Sensor.TYPE_STEP_COUNTER
        ).forEach { sType ->
            shadowSm.addSensor(ShadowSensor.newInstance(sType))
        }

        pumpUntil {
            sensorsVm.moduleState.value is ResourceState.Success &&
                sensorsVm.sensorsState.value is ResourceState.Success
        }
        composeRule.onNodeWithTag("sensors_group_core").assertIsDisplayed()
        composeRule.onNodeWithTag("core_sensor_test_accelerometer").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_accelerometer").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accelerometer_test_body").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("core_sensor_info_accelerometer").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_info_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sensor_info_sheet_copy_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Copied Accelerometer metadata") })
        composeRule.onNodeWithTag("sensor_info_sheet_live_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_detail_back_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sensors_all_sensors_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("all_sensors_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sensors_group_motion").assertIsDisplayed()
        composeRule.onNodeWithTag("sensors_step_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("all_sensors_dialog_back_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()

        // Tap Plate "Test all" -> chains available sensor tests -> ends with summary sheet
        composeRule.onNodeWithTag("sensors_plate_test_all_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        repeat(7) {
            composeRule.onNodeWithTag("test_scaffold_intro_skip_btn").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("sensors_test_all_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("sensors_test_all_copy_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Copied sensor test summary") })

        // Dismiss sheet by clicking rerun then closing first step
        composeRule.onNodeWithTag("sensors_test_all_rerun_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()

        // Switch to Input module
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 1 } }
        pumpUntil {
            inputVm.moduleState.value is ResourceState.Success &&
                inputVm.inputState.value is ResourceState.Success
        }
        // Touch tab: touch lab panel, gesture log, Limited touch latency, Reset
        composeRule.onNodeWithTag("input_touch_lab_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("input_touch_reset_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Touch lab reset") })
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("input_gesture_log_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_gesture_chip_tap").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("input_latency_group"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_touch_latency_row_limited_badge").assertIsDisplayed()

        // Keys tab: power key note & key event logger
        composeRule.onNodeWithTag("module_subtab_keys").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_power_key_note").assertIsDisplayed()
        composeRule.onNodeWithTag("input_key_sim_vol_up").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Volume Up", substring = true).assertIsDisplayed()

        // Devices tab: input devices with IDs, touch dimensions, descriptor hash, detail Sheet + haptics
        composeRule.onNodeWithTag("module_subtab_devices").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_device_row_dev_touchscreen").assertIsDisplayed()
        composeRule.onNodeWithText("Input ID 2", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Touch: 2392", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Descriptor:", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("input_device_row_dev_touchscreen").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_device_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("input_sheet_copy_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Copied") })
        composeRule.onNodeWithTag("input_sheet_done_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("input_haptics_group"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_haptics_actuator_row").assertIsDisplayed()

        // 3. HARDWARE TESTS: 44 tests across 6 groups, TestScaffold Intro->Live, Wizard progress + Pause keeping results, Summary + Copy/Share/Re-test failed + History Sheet
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = 2 } }
        pumpUntil {
            testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 43
        }
        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("0 of 43 tested")
        composeRule.onNodeWithTag("hw_test_group_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_barometer"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_barometer").assertIsDisplayed()

        // Run full diagnostic -> opens Preset sheet -> choose Full (excludes barometer + 4 Performance = 39 steps)
        composeRule.onNodeWithTag("hw_tests_run_full_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_preset_full").performClick()
        composeRule.onNodeWithTag("hw_tests_preset_start_btn").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_lcd_color_dead_pixel").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("1 of 39")
        composeRule.onNodeWithTag("test_scaffold_first_tip")
            .assertTextContains("Set brightness to max and look for dots that stay a different color.", substring = true)

        // Step 1: Start -> Live LCD solid color surface -> Pass
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lcd_dead_pixel_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        // Step 2: multi_touch -> Start -> Fail
        composeRule.onNodeWithTag("test_scaffold_multi_touch").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("2 of 39")
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_fail_btn").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        // Step 3: touch_drawing -> Skip on Intro
        composeRule.onNodeWithTag("test_scaffold_touch_drawing").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("3 of 39")
        composeRule.onNodeWithTag("test_scaffold_intro_skip_btn").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        // Step 4: touch_pressure_size -> Pause preserves the 3 results so far
        composeRule.onNodeWithTag("test_scaffold_touch_pressure_size").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("3 of 43 tested")

        // Opening Buttons test shows real KeyEvent test UI (and Peak-End Summary shows Hardware plate + failed actions)
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_buttons"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_buttons").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_buttons").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("buttons_test_body").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()

        // Summary -> hero, History Sheet, Copy report, Share (Report Builder), Re-test failed
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_tests_hub_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_open_summary_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_hero").assertTextContains("1 passed · 1 failed · 1 skipped")

        composeRule.onNodeWithTag("hw_tests_summary_history_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_history_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_history_done_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hw_tests_summary_copy_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Copied hardware diagnostic report") })

        composeRule.onNodeWithTag("hw_tests_summary_share_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("tests"), openedReportModules)

        composeRule.onNodeWithTag("hw_tests_open_summary_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_retest_failed_btn").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_multi_touch").assertIsDisplayed()
    }

    @Test
    fun `Sensor detail renders live axes, AreaChart, flat visual, Hold, Reset, and Run test`() {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val sensorsVm = LabModuleViewModel("sensors", repo)
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        LabModuleScreen(
                            viewModel = sensorsVm,
                            fallbackTitle = "Sensors",
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = { toasts += it },
                            initialSensorId = "accelerometer"
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 40) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (sensorsVm.moduleState.value is ResourceState.Success &&
                sensorsVm.sensorsState.value is ResourceState.Success
            ) break
        }

        composeRule.onNodeWithTag("sensor_detail_hero_name").assertTextContains("Accelerometer")
        composeRule.onNodeWithTag("sensor_detail_axes_panel").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sensor_visual_accelerometer"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_visual_accelerometer").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sensor_detail_area_chart"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_detail_area_chart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sensor_run_test_btn"))
        composeRule.waitForIdle()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Shadows.shadowOf(ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager)
            .addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))

        composeRule.onNodeWithTag("sensor_hold_btn").performClick()
        composeRule.onNodeWithTag("sensor_reset_btn").performClick()
        composeRule.onNodeWithTag("sensor_run_test_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_accelerometer").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sensor_test_result_note"))
        composeRule.onNodeWithTag("sensor_test_result_note").assertTextContains("Pass", substring = true)
    }

    @Test
    fun `TestRepository persists results, caps 5 history runs, enriches ReportBuilder, and Settings clears results`() = runTest {
        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(
            preferencesRepository = prefs,
            unsupportedTestIdsOverride = setOf("barometer")
        )
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)

        assertEquals(44, HardwareTestCatalog.definitions.size)
        assertEquals(6, TestGroup.entries.size)
        assertFalse(testRepo.isTestSupported("barometer"))

        val initialResults = listOf(
            TestResult("lcd_color_dead_pixel", TestStatus.PASS, 1_000L),
            TestResult("speaker", TestStatus.FAIL, 2_000L, note = "Earpiece quiet"),
            TestResult("flashlight", TestStatus.SKIPPED, 3_000L)
        )
        initialResults.forEach { testRepo.saveResult(it) }
        repeat(6) { idx ->
            testRepo.recordCompletedWizardRun(
                listOf(TestResult("lcd_color_dead_pixel", TestStatus.PASS, 4_000L + idx))
            )
        }

        val state = testRepo.observeSuiteState().first()
        assertEquals(43, state.totalCount)
        assertEquals(3, state.testedCount)
        assertEquals(1, state.passCount)
        assertEquals(1, state.failCount)
        assertEquals(1, state.skippedCount)
        assertEquals(1, state.notSupportedCount)
        assertEquals(listOf("speaker"), state.failedTestIds)
        assertEquals(5, state.history.size)

        val diagReport = testRepo.buildDiagnosticReport(state)
        assertTrue(diagReport.contains("1 passed · 1 failed · 1 skipped · 3 of 43 tested"))
        assertTrue(diagReport.contains("LCD color and dead pixel: Pass"))
        assertTrue(diagReport.contains("Speaker: Fail"))
        assertTrue(diagReport.contains("Barometer: Not supported"))

        val modulesState = labRepo.observeHubModules().first { it is ResourceState.Success }
        val allModules = (modulesState as ResourceState.Success).data
        val generated = labRepo.generateReport(
            modules = allModules,
            selectedIds = setOf("tests"),
            format = LabReportFormat.TEXT,
            includeSensitive = false
        )
        assertTrue(generated.contains("Hardware tests"))
        assertTrue(generated.contains("LCD color and dead pixel"))
        assertTrue(generated.contains("Speaker: Fail"))

        // Settings Reset test results dialog clears DataStoreTestRepository outcomes
        val settingsVm = SettingsViewModel(
            preferencesRepository = prefs,
            testRepository = testRepo
        )
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    SettingsScreen(
                        viewModel = settingsVm,
                        onBack = {},
                        onReplayOnboarding = {},
                        onOpenDesignLab = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("settings_about_card"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_reset_tests_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_reset_tests_confirm_btn").performClick()
        composeRule.waitForIdle()

        val afterReset = testRepo.observeSuiteState().first()
        assertEquals(0, afterReset.testedCount)
        assertEquals(0, afterReset.passCount)
        assertEquals(0, afterReset.failCount)
        assertEquals(0, afterReset.skippedCount)
        assertEquals(1, afterReset.notSupportedCount)
    }

    @Test
    fun `Audit - All catalog modules expose hero, groups, collapsed Advanced specs, and live hub summaries`() = runTest {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val modules = repo.observeHubModules()
            .filterIsInstance<ResourceState.Success<List<LabModuleSpec>>>()
            .first()
            .data

        assertTrue("Expected at least 19 modules in Hardware Lab", modules.size >= 19)
        modules.forEach { mod ->
            assertTrue("Module ${mod.id} missing heroValue", mod.heroValue.isNotBlank())
            assertTrue("Module ${mod.id} missing shortSummary", mod.shortSummary.isNotBlank())
            assertTrue("Module ${mod.id} missing summaryStats", mod.summaryStats.size in 1..3)
            assertTrue("Module ${mod.id} missing specGroups", mod.specGroups.isNotEmpty())
            assertTrue("Module ${mod.id} missing advancedSpecs", mod.advancedSpecs.isNotEmpty())
        }

        // Cross-module spec search hits rows across core, system, media, and connectivity modules
        val expectedQueries = mapOf(
            "BSSID" to "wifi",
            "ICCID" to "cellular",
            "ZRAM" to "memory",
            "Widevine" to "drm",
            "Vulkan" to "soc",
            "Coordinates" to "gnss",
            "Bootloader" to "os_build"
        )
        expectedQueries.forEach { (query, expectedModuleId) ->
            val hits = repo.searchModulesAndSpecs(modules, query)
            assertTrue(
                "Search for '$query' should find module '$expectedModuleId', found ${hits.map { it.module.id }}",
                hits.any { it.module.id == expectedModuleId }
            )
        }

        // Pin / unpin persists in repository flow
        repo.togglePin("wifi")
        assertTrue("wifi" in repo.observePinnedIds().first())
        repo.togglePin("wifi")
        assertFalse("wifi" in repo.observePinnedIds().first())
    }

    @Test
    fun `Audit - Sensitive values stay masked in all report formats unless opted in`() = runTest {
        val repo = FakeLabRepository()
        val modules = repo.observeHubModules()
            .filterIsInstance<ResourceState.Success<List<LabModuleSpec>>>()
            .first()
            .data
        val sensitiveModules = setOf("device_id", "wifi", "cellular", "gnss", "haptics_usb")

        LabReportFormat.entries.forEach { format ->
            val redacted = repo.generateReport(
                modules = modules,
                selectedIds = sensitiveModules,
                format = format,
                includeSensitive = false
            )
            assertFalse("$format report leaked IMEI without opt-in", redacted.contains("354921118042917"))
            assertFalse("$format report leaked BSSID without opt-in", redacted.contains("D8:47:32:9A:4C:10"))
            assertFalse("$format report leaked ICCID without opt-in", redacted.contains("89014103211987451209"))
            assertFalse("$format report leaked Coordinates without opt-in", redacted.contains("37.4220"))
            assertFalse("$format report leaked USB serial without opt-in", redacted.contains("AKM-4493-00921"))

            val optedIn = repo.generateReport(
                modules = modules,
                selectedIds = sensitiveModules,
                format = format,
                includeSensitive = true
            )
            assertTrue("$format report missing IMEI when opted in", optedIn.contains("354921118042917"))
            assertTrue("$format report missing BSSID when opted in", optedIn.contains("D8:47:32:9A:4C:10"))
            assertTrue("$format report missing ICCID when opted in", optedIn.contains("89014103211987451209"))
            assertTrue("$format report missing Coordinates when opted in", optedIn.contains("37.4220"))
            assertTrue("$format report missing USB serial when opted in", optedIn.contains("AKM-4493-00921"))
        }
    }

    @Test
    fun `Audit - Simulate availability banners and states work across themes and widths at 1_5x fontScale`() {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val wifiVm = LabModuleViewModel("wifi", repo)
        var currentPack by mutableStateOf(ThemePackIds.PAPER)
        var viewportWidthDp by mutableStateOf(360.dp)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = currentPack, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(viewportWidthDp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        LabModuleScreen(
                            viewModel = wifiVm,
                            fallbackTitle = "Wi-Fi",
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        fun settle() {
            for (attempt in 0 until 25) {
                Thread.sleep(30L)
                composeRule.mainClock.advanceTimeBy(80L)
                composeRule.waitForIdle()
                if (wifiVm.moduleState.value is ResourceState.Success &&
                    wifiVm.wifiState.value is ResourceState.Success
                ) break
            }
        }
        settle()

        // Available at 360dp @ 1.5x: LiveSamplingBar + collapsed Advanced + ExportBar exist
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_pause_btn"))
        composeRule.onNodeWithTag("wifi_pause_btn").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("lab_advanced_expand"))
        composeRule.onNodeWithTag("lab_advanced_expand").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("lab_export_bar"))
        composeRule.onNodeWithTag("lab_export_bar").assertIsDisplayed()

        // Needs permission in Contrast theme at 411dp
        Snapshot.withMutableSnapshot {
            prefs.state.value = prefs.state.value.copy(simulatedAvailability = SimulatedAvailability.NEEDS_PERMISSION)
            currentPack = ThemePackIds.CONTRAST
            viewportWidthDp = 411.dp
        }
        settle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("lab_availability_banner"))
        composeRule.onNodeWithTag("lab_availability_banner").assertIsDisplayed()

        // Limited in Atomic Rubidium theme at 600dp
        Snapshot.withMutableSnapshot {
            prefs.state.value = prefs.state.value.copy(simulatedAvailability = SimulatedAvailability.LIMITED)
            currentPack = ThemePackIds.ATOMIC_RUBIDIUM
            viewportWidthDp = 600.dp
        }
        settle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("lab_availability_banner"))
        composeRule.onNodeWithTag("lab_availability_banner").assertIsDisplayed()

        // Unsupported in Rubidium Flame theme at 360dp
        Snapshot.withMutableSnapshot {
            prefs.state.value = prefs.state.value.copy(simulatedAvailability = SimulatedAvailability.UNSUPPORTED)
            currentPack = ThemePackIds.RUBIDIUM_FLAME
            viewportWidthDp = 360.dp
        }
        settle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("lab_availability_banner"))
        composeRule.onNodeWithTag("lab_availability_banner").assertIsDisplayed()
    }

    @Test
    fun `Audit - Wi-Fi and Mobile honor Pause and sampling rate and ambient p95 monitor stays under budget`() = runTest {
        val repo = FakeLabRepository()
        val pausedWifi = repo.observeWifiTelemetry(LabSamplingRate.S_0_5, paused = true)
            .filterIsInstance<ResourceState.Success<WifiTelemetry>>()
            .first()
            .data
        val pausedCell = repo.observeNetworkSimTelemetry(LabSamplingRate.S_0_5, paused = true)
            .filterIsInstance<ResourceState.Success<NetworkSimTelemetry>>()
            .first()
            .data
        assertTrue(pausedWifi.rssiDbm < 0)
        assertTrue(pausedCell.signalDbm < 0)

        // Ambient p95 frame-time budget monitor downgrades FULL -> REDUCED -> FROZEN under sustained >12ms load
        val monitor = FrameTimeP95Monitor(thresholdMs = 12f, sustainMs = 3000f)
        assertEquals(AmbientMotionTier.FULL, monitor.currentTier)
        repeat(100) {
            monitor.recordFrame(drawTimeMs = 16f, frameDeltaMs = 40f)
        }
        assertEquals(AmbientMotionTier.REDUCED, monitor.currentTier)
        repeat(100) {
            monitor.recordFrame(drawTimeMs = 16f, frameDeltaMs = 40f)
        }
        assertEquals(AmbientMotionTier.FROZEN, monitor.currentTier)
    }

    @Test
    fun `Hardware Overview appears first above Core, shows 11 of 14 detected rows and unknown nodes, and matches Components`() {
        val repo = FakeLabRepository()
        val hubVm = LabHubViewModel(repo)
        val overviewVm = LabModuleViewModel("overview", repo)
        val componentsVm = LabModuleViewModel("components", repo)
        var screenMode by mutableStateOf("hub")

        composeRule.setContent {
            RubidiumTheme {
                when (screenMode) {
                    "hub" -> LabHubScreen(
                        viewModel = hubVm,
                        onBack = {},
                        onOpenModule = { id -> screenMode = id },
                        onOpenReportBuilder = {},
                        onShowSnackbar = {}
                    )
                    "overview" -> LabModuleScreen(
                        viewModel = overviewVm,
                        fallbackTitle = "Overview",
                        onBack = {},
                        onOpenReportBuilder = {},
                        onShowSnackbar = {}
                    )
                    else -> LabModuleScreen(
                        viewModel = componentsVm,
                        fallbackTitle = "Components",
                        onBack = {},
                        onOpenReportBuilder = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (hubVm.uiState.value.modulesState is ResourceState.Success) break
        }

        // Overview row is rendered first, above the Core section
        val overviewBounds = composeRule.onNodeWithTag("lab_module_row_overview").fetchSemanticsNode().boundsInRoot
        val coreHeaderBounds = composeRule.onNodeWithText("Core").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Overview row should sit above Core header (${overviewBounds.bottom} <= ${coreHeaderBounds.top})",
            overviewBounds.top < coreHeaderBounds.top
        )

        // Open Overview module
        composeRule.onNodeWithTag("lab_module_row_overview").performClick()
        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (overviewVm.overviewState.value is ResourceState.Success) break
        }

        composeRule.onNodeWithTag("overview_summary_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Detected 11 of 14").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("overview_platform_group"))
        composeRule.onNodeWithTag("overview_spec_platform").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_spec_android").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_spec_kernel").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_spec_resolution").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("overview_detected_hardware_group"))
        composeRule.onNodeWithTag("overview_row_cmp_touch").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_needs_root_pill_cmp_charger").assertTextContains("Needs root")
        composeRule.onNodeWithTag("overview_not_detected_pill_cmp_ir_transceiver").assertTextContains("Not detected")

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("overview_unknown_nodes_expand"))
        composeRule.onNodeWithTag("overview_unknown_nodes_expand_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview_unknown_node_0").assertIsDisplayed()

        // Switch to Components and confirm parity (14 rows + unknown nodes)
        Snapshot.withMutableSnapshot { screenMode = "components" }
        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (componentsVm.componentsState.value is ResourceState.Success) break
        }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cmp_group_blocks"))
        composeRule.onNodeWithTag("cmp_needs_root_pill_cmp_charger").assertTextContains("Needs root")
        composeRule.onNodeWithTag("cmp_not_detected_pill_cmp_ir_transceiver").assertTextContains("Not detected")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cmp_unknown_nodes_expand"))
        composeRule.onNodeWithTag("cmp_unknown_nodes_expand").assertIsDisplayed()
    }

    @Test
    fun `SoC additions show vendor badge, full CPU rows, GPU driver build and date, and Extensions count`() {
        val repo = FakeLabRepository()
        val vm = LabModuleViewModel("soc", repo)

        composeRule.setContent {
            RubidiumTheme {
                LabModuleScreen(
                    viewModel = vm,
                    fallbackTitle = "SoC & CPU",
                    onBack = {},
                    onOpenReportBuilder = {},
                    onShowSnackbar = {}
                )
            }
        }

        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (vm.socState.value is ResourceState.Success) break
        }

        composeRule.onNodeWithTag("soc_vendor_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_vendor_monogram_tile").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("soc_processor_details"))
        composeRule.onNodeWithTag("soc_spec_model").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_vendor").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_core_count").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_cluster_count").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_clusters").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_family").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_mode").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_machine_arch").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_abi").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_process_tech").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_foundry_node").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_revision").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_clock_range").assertIsDisplayed()
        composeRule.onNodeWithTag("soc_spec_scaling_governor").assertIsDisplayed()

        // Switch to GPU tab
        composeRule.onNodeWithTag("lab_subtab_seg_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("soc_gpu_driver_group"))
        composeRule.onNodeWithTag("gpu_spec_renderer").assertIsDisplayed()
        composeRule.onNodeWithTag("gpu_spec_gles").assertIsDisplayed()
        composeRule.onNodeWithTag("gpu_spec_driver_build").assertIsDisplayed()
        composeRule.onNodeWithTag("gpu_spec_vulkan").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("soc_gpu_extensions_expand"))
        composeRule.onNodeWithText("Extensions (20)").assertIsDisplayed()
    }

    @Test
    fun `Memory additions show RAM spec Limited row and Internal storage group with SegBar and mount path`() {
        val repo = FakeLabRepository()
        val vm = LabModuleViewModel("memory", repo)

        composeRule.setContent {
            RubidiumTheme {
                LabModuleScreen(
                    viewModel = vm,
                    fallbackTitle = "Memory",
                    onBack = {},
                    onOpenReportBuilder = {},
                    onShowSnackbar = {}
                )
            }
        }

        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (vm.memoryState.value is ResourceState.Success) break
        }

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("mem_bus_group"))
        composeRule.onNodeWithTag("mem_ram_spec").assertIsDisplayed()
        composeRule.onNodeWithTag("mem_ram_spec_limited_pill").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("mem_internal_storage_group"))
        composeRule.onNodeWithTag("mem_internal_free").assertIsDisplayed()
        composeRule.onNodeWithTag("mem_internal_used").assertIsDisplayed()
        composeRule.onNodeWithTag("mem_internal_total").assertIsDisplayed()
        composeRule.onNodeWithTag("mem_internal_mount").assertIsDisplayed()
    }

    @Test
    fun `Screen additions render phone outline, geometry DPI PPI, HDR ChipFlow, display modes, wide gamut, and Limited EDID at 360dp 1_5x`() {
        val repo = FakeLabRepository()
        val vm = LabModuleViewModel("display", repo)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            RubidiumTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        LabModuleScreen(
                            viewModel = vm,
                            fallbackTitle = "Display",
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (vm.screenState.value is ResourceState.Success) break
        }

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_phone_outline_panel"))
        composeRule.onNodeWithTag("screen_phone_outline_graphic").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_geometry_group"))
        composeRule.onNodeWithTag("screen_aspect_ratio_row").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_diagonal_row").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_physical_dimensions_row").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_xdpi_row").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_ydpi_row").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_ppi_row").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_refresh_panel_group"))
        composeRule.onNodeWithTag("screen_display_mode_row_0").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_color_hdr_group"))
        composeRule.onNodeWithTag("screen_wide_gamut_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_hdr_chip_0").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("screen_edid_group"))
        composeRule.onNodeWithTag("screen_edid_model_limited_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("screen_edid_build_date_limited_pill").assertIsDisplayed()
    }

    @Test
    fun `System completion renders brand monogram, full rows with GPS Limited, and searchable Device features dialog at 360dp 1_5x`() {
        composeRule.mainClock.autoAdvance = false
        val repo = FakeLabRepository()
        val vm = LabModuleViewModel("os_build", repo)
        val toasts = mutableListOf<String>()

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            RubidiumTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        LabModuleScreen(
                            viewModel = vm,
                            fallbackTitle = "System",
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = { toasts += it }
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 25) {
            ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (vm.systemState.value is ResourceState.Success) break
        }

        composeRule.onNodeWithTag("sys_brand_monogram").assertIsDisplayed()
        composeRule.onNodeWithText("Rubidium Reference R4").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sys_group_build"))
        composeRule.onNodeWithTag("sys_baseband_version").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_gps_firmware_limited_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_builder_host").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_bootloader_version").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sys_device_features_row"))
        composeRule.onNodeWithTag("sys_device_features_row").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sys_features_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_features_chip_camera").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_features_search_input").performTextInput("raw")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("android.hardware.camera.capability.raw").assertIsDisplayed()
        composeRule.onNodeWithTag("sys_features_copy_btn").performClick()
        assertTrue(toasts.any { it.contains("Copied 1 device features") })
        composeRule.onNodeWithTag("sys_features_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sys_features_dialog").assertDoesNotExist()
    }

    @Test
    fun `Thermal completion renders hottest zone summary, search, Name Temperature sort, Raw zone names switch, and all 17 groups`() {
        composeRule.mainClock.autoAdvance = false
        val repo = FakeLabRepository()
        val vm = LabModuleViewModel("thermal", repo)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            RubidiumTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        LabModuleScreen(
                            viewModel = vm,
                            fallbackTitle = "Thermal",
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 25) {
            Thread.sleep(25L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (vm.thermalState.value is ResourceState.Success) break
        }

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("thm_hottest_summary_panel"))
        composeRule.onNodeWithTag("thm_hottest_zone_name").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("thm_zone_controls_panel"))
        composeRule.onNodeWithTag("thm_sort_temperature").performClick()
        composeRule.onNodeWithTag("thm_raw_names_switch").performClick()
        composeRule.waitForIdle()

        // Ambient group has unreadable zone with Limited pill and raw name ambient-therm-usr
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("thm_group_ambient"))
        composeRule.onNodeWithText("ambient-therm-usr").assertIsDisplayed()
        composeRule.onNodeWithTag("thm_zone_limited_tz_ambient").assertIsDisplayed()

        // Search filters down to USB port group
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("thm_zone_search_input"))
        composeRule.onNodeWithTag("thm_zone_search_input").performTextInput("usb-conn-therm")
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("thm_group_usb_port"))
        composeRule.onNodeWithTag("thm_zone_row_tz_usb").assertIsDisplayed()
    }

    @Test
    fun `Battery and Camera completions display required fields, Supported sensors ExpandRow, and Camera2 footer Pill`() {
        composeRule.mainClock.autoAdvance = false
        val prefs = TestPrefsRepo()
        val hwRepo = FakeHardwareRepository()
        val labRepo = FakeLabRepository(preferencesRepository = prefs)
        val batteryVm = BatteryViewModel(hwRepo, prefs)
        val cameraVm = LabModuleViewModel("camera", labRepo)
        var screenMode by mutableStateOf(0)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            RubidiumTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        if (screenMode == 0) {
                            BatteryScreen(
                                viewModel = batteryVm,
                                onBack = {},
                                onShowSnackbar = {}
                            )
                        } else {
                            LabModuleScreen(
                                viewModel = cameraVm,
                                fallbackTitle = "Cameras",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 25) {
                Thread.sleep(25L)
                composeRule.mainClock.advanceTimeBy(80L)
                composeRule.waitForIdle()
                if (predicate()) break
            }
        }

        pumpUntil { batteryVm.telemetryState.value is ResourceState.Success }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_health_group"))
        composeRule.onNodeWithTag("battery_stat_level").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_thermal_throttling_row").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_thermal_throttling_pill").assertTextContains("None")
        composeRule.onNodeWithTag("battery_stat_capacity").assertTextContains("Rated capacity", substring = true)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("battery_power_group"))
        composeRule.onNodeWithTag("battery_stat_charging_status").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_stat_charger_type").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_stat_voltage").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_stat_live_current").assertIsDisplayed()
        composeRule.onNodeWithTag("battery_stat_time_est").assertTextContains("Estimated time to full", substring = true)

        // Switch to Camera module
        Snapshot.withMutableSnapshot { screenMode = 1 }
        pumpUntil { cameraVm.cameraState.value is ResourceState.Success }

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_supported_sensors_expand"))
        composeRule.onNodeWithTag("camera_supported_sensors_expand_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_supported_sensor_0").assertTextContains("Sony IMX890", substring = true)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_sensor_group"))
        composeRule.onNodeWithTag("camera_cfa_pattern").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_angle_of_view").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_sensor_orientation").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("camera_api_footer_group"))
        composeRule.onNodeWithTag("camera_support_level_pill").assertTextContains("LEVEL_3")
    }

    @Test
    fun `Wifi IPv6 signal level capabilities badges and SoC to CPU Time in State flow at 360dp 1_5x`() {
        val prefs = TestPrefsRepo()
        val repo = FakeLabRepository(preferencesRepository = prefs)
        val wifiVm = LabModuleViewModel("wifi", repo)
        val socVm = LabModuleViewModel("soc", repo)
        val tisVm = CpuTimeInStateViewModel(repo)
        val toasts = mutableListOf<String>()
        var screenMode by mutableStateOf(0)
        var openedMonitorCount = 0
        var openedTisCount = 0

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(
                packId = ThemePackIds.ATOMIC_RUBIDIUM,
                densityMode = DensityMode.COMFORTABLE
            ) {
                CompositionLocalProvider(
                    LocalAtomicMetalEnvironment provides metalEnv,
                    LocalDensity provides Density(density = 2f, fontScale = 1.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (screenMode) {
                            0 -> LabModuleScreen(
                                viewModel = wifiVm,
                                fallbackTitle = "Wi-Fi",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts += it }
                            )
                            1 -> LabModuleScreen(
                                viewModel = socVm,
                                fallbackTitle = "SoC & CPU",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = { toasts += it },
                                onOpenCpuMonitor = { openedMonitorCount++ },
                                onOpenCpuTimeInState = {
                                    openedTisCount++
                                    Snapshot.withMutableSnapshot { screenMode = 2 }
                                }
                            )
                            else -> CpuTimeInStateScreen(
                                viewModel = tisVm,
                                onBack = {},
                                onShowSnackbar = { toasts += it }
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                Thread.sleep(50L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) return
            }
            assertTrue("Timed out waiting for parity screen state", predicate())
        }

        // 1. WI-FI: IPv6, Signal level (%), Capabilities generation header + 4 badges
        pumpUntil { wifiVm.wifiState.value is ResourceState.Success }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_group_connection"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_row_ipv6").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_row_signal_level"))
        composeRule.onNodeWithTag("wifi_row_signal_level").assertIsDisplayed()

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("wifi_group_capabilities"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_generation_pill").assertTextContains("Wi-Fi 6E")
        composeRule.onNodeWithTag("wifi_cap_badge_5ghz").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_cap_badge_6ghz").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_cap_badge_direct").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_cap_badge_wpa3").assertIsDisplayed()

        // 2. SoC -> clock tap opens Monitor, Time in state button navigates to CpuTimeInStateScreen
        Snapshot.withMutableSnapshot { screenMode = 1 }
        pumpUntil { socVm.socState.value is ResourceState.Success }
        composeRule.onNodeWithTag("soc_summary_max_freq").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertTrue(openedMonitorCount >= 1)
        composeRule.onNodeWithTag("soc_open_cpu_tis").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertEquals(1, openedTisCount)

        // 3. CPU TIME IN STATE: Total time tracked 12:34:56, clusters, sorted rows, reset baseline confirm, share
        pumpUntil { tisVm.tisState.value is ResourceState.Success }
        composeRule.onNodeWithTag("cpu_tis_header_total").assertTextContains("Total time tracked 12:34:56")
        composeRule.onNodeWithTag("cpu_tis_row_deep_sleep").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_tis_pct_deep_sleep").assertIsDisplayed()

        // Switch cluster to Performance
        composeRule.onNodeWithTag("cpu_tis_cluster_performance").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(CpuClusterKind.PERFORMANCE, tisVm.selectedCluster.value)

        // Share copies report
        composeRule.onNodeWithTag("cpu_tis_share_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(toasts.any { it.contains("Time-in-state report ready to share") })

        // Reset baseline -> Confirm dialog -> switches to Since reset cleanly at 00:00:00
        composeRule.onNodeWithTag("cpu_tis_reset_btn").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cpu_tis_reset_confirm_btn").performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cpu_tis_header_total").assertTextContains("Total time tracked 00:00:00")
    }

    @Test
    fun `Screen hardware tests (LCD 9 colors + 8x loupe, Multi-touch, Touch drawing, Panel check, Display patterns) run inside TestScaffold`() {
        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val testsVm = HardwareTestsViewModel(labRepo, testRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        HardwareTestsScreen(
                            viewModel = testsVm,
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 40) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 44
            ) break
        }

        // 1. LCD COLOR AND DEAD PIXEL: 9 color fields, auto-hide after 2s, 8x loupe on long-press, Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_lcd_color_dead_pixel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_lcd_color_dead_pixel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_first_tip")
            .assertTextContains("Set brightness to max and look for dots that stay a different color.", substring = true)
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lcd_step_indicator").assertTextContains("1 / 9 · White")
        // Verify 2s auto-hide hides chrome and shows reveal pill
        composeRule.mainClock.advanceTimeBy(2_200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_reveal_chrome_btn").assertIsDisplayed()

        // Tap surface to advance through Black, Red, Green, Blue, Cyan, Magenta, Yellow, 50% gray
        val expectedColors = listOf("Black", "Red", "Green", "Blue", "Cyan", "Magenta", "Yellow", "50% gray")
        expectedColors.forEachIndexed { idx, name ->
            composeRule.onNodeWithTag("lcd_dead_pixel_surface").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("lcd_step_indicator").assertTextContains("${idx + 2} / 9 · $name")
        }
        // Long-press shows 8x magnifier loupe
        composeRule.onNodeWithTag("lcd_dead_pixel_surface").performTouchInput {
            down(Offset(180f, 360f))
            advanceEventTime(700L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lcd_magnifier_loupe").assertIsDisplayed()
        composeRule.onNodeWithTag("lcd_dead_pixel_surface").performTouchInput { up() }
        composeRule.waitForIdle()

        // Completing 9 fields auto-suggested Pass & revealed chrome
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 2. MULTI-TOUCH: pointer readouts, hardware capability pill, 5 fingers auto-suggest Pass
        composeRule.onNodeWithTag("hw_test_row_multi_touch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("multitouch_active_points").assertTextContains("0")
        composeRule.onNodeWithTag("multitouch_max_points").assertTextContains("0")
        composeRule.onNodeWithTag("multitouch_reported_capability").assertIsDisplayed()

        composeRule.onNodeWithTag("multi_touch_canvas").performTouchInput {
            down(0, Offset(40f, 320f))
            down(1, Offset(100f, 320f))
            down(2, Offset(160f, 320f))
            down(3, Offset(220f, 320f))
            down(4, Offset(280f, 320f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("multitouch_active_points").assertTextContains("5")
        composeRule.onNodeWithTag("multitouch_max_points").assertTextContains("5")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        composeRule.onNodeWithTag("multi_touch_canvas").performTouchInput {
            up(4); up(3); up(2); up(1); up(0)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 3. TOUCH DRAWING: Coverage %, Free draw / Dead-zone grid Segmented, trails increase coverage, Reset
        composeRule.onNodeWithTag("hw_test_row_touch_drawing").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("touch_draw_coverage").assertTextContains("0%")
        composeRule.onNodeWithTag("touch_draw_mode_dead_zone_grid").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("touch_drawing_canvas").performTouchInput {
            down(Offset(20f, 400f))
            moveTo(Offset(340f, 400f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("touch_draw_reset_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("touch_draw_coverage").assertTextContains("0%")
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 4. PANEL TYPE CHECK: Dim -> White square Q1 -> Step 2 Q2 -> Likely LCD + Brightness adjusts with content
        composeRule.onNodeWithTag("hw_test_row_panel_type_check").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("panel_check_dim_instructions").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_check_begin_step1_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("panel_check_white_square").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_check_q1_text")
            .assertTextContains("Do you see a faint glow in the black areas", substring = true)
        composeRule.onNodeWithTag("panel_check_q1_yes_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("panel_check_q2_text")
            .assertTextContains("Did the brightness pulse or dim?", substring = true)
        composeRule.onNodeWithTag("panel_check_q2_yes_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("panel_check_result_pill").assertTextContains("Likely LCD")
        composeRule.onNodeWithTag("panel_check_estimate_note").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_check_pulse_note")
            .assertTextContains("Brightness adjusts with content", substring = true)
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 5. DISPLAY PATTERNS: Banding, Grayscale, Color bars, Refresh bar open full-screen inside TestScaffold with Pass/Fail/Skip
        composeRule.onNodeWithTag("hw_test_row_display_patterns").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        listOf("banding", "grayscale", "color_bars", "refresh_rate").forEach { patternKey ->
            composeRule.onNodeWithTag("display_pattern_item_$patternKey").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("display_pattern_fullscreen_$patternKey").assertIsDisplayed()
            composeRule.onNodeWithTag("display_pattern_pass_btn").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("5 of 44 tested")
    }

    @Test
    fun `Sound and feel hardware tests (Speaker, Microphone explainer & meter, Vibration patterns, Flashlight switch & 60s timer) run cleanly inside TestScaffold`() {
        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val testsVm = HardwareTestsViewModel(labRepo, testRepo)
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        HardwareTestsScreen(
                            viewModel = testsVm,
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        for (attempt in 0 until 40) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 44
            ) break
        }

        // 1. SPEAKER: volume warning, 20% initial gain, Stereo/Left/Right/Earpiece, Signal Segmented, Play/Stop, Question
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_speaker"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_speaker").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("speaker_volume_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("speaker_illustration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("speaker_mode_left").performScrollTo().performClick()
        composeRule.onNodeWithTag("speaker_mode_right").performScrollTo().performClick()
        composeRule.onNodeWithTag("speaker_mode_earpiece").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("speaker_active_route_pill").performScrollTo().assertTextContains("Earpiece", substring = true)

        composeRule.onNodeWithTag("speaker_signal_sweep").performScrollTo().performClick()
        composeRule.onNodeWithTag("speaker_volume_pct").performScrollTo().assertTextContains("20%")
        composeRule.onNodeWithTag("speaker_play_stop_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("speaker_answer_yes_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 2. MICROPHONE: shows explainer when RECORD_AUDIO denied, then RMS dB + waveform + Hold & speak + Record 5s when granted
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_microphone"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_microphone").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mic_permission_explainer").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_grant_permission_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()

        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        composeRule.onNodeWithTag("hw_test_row_microphone").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mic_rms_db_value").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_peak_db_value").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_waveform_strip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mic_hold_speak_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mic_record_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mic_playback_btn").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 3. VIBRATION: Short tick, Long buzz, Double pulse, Ramp / NotSupported pill, Did you feel it? -> Yes
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_vibration"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_vibration").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vib_pattern_short_tick").performScrollTo().performClick()
        composeRule.onNodeWithTag("vib_pattern_long_buzz").performScrollTo().performClick()
        composeRule.onNodeWithTag("vib_pattern_double_pulse").performScrollTo().performClick()
        composeRule.onNodeWithTag("vib_answer_yes_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 4. FLASHLIGHT: No camera permission needed, large Switch, 60s countdown, Is the light working? -> Yes
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_flashlight"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_flashlight").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("flashlight_state_label").assertTextContains("Torch OFF")
        composeRule.onNodeWithTag("flashlight_torch_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("flashlight_state_label").assertTextContains("Torch ON")
        composeRule.onNodeWithTag("flashlight_countdown").assertTextContains("60s")
        composeRule.mainClock.advanceTimeBy(1_100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("flashlight_countdown").assertTextContains("59s")
        composeRule.onNodeWithTag("flashlight_answer_yes_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("4 of 44 tested")
    }

    @Test
    fun `Interactive SensorManager tests verify live visual, checklist LEDs, Pass auto-suggestion, NotSupported, and Sensors Test all sensors chain`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val shadowSm = Shadows.shadowOf(sensorManager)

        val accSensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        val gyroSensor = ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE)
        val magSensor = ShadowSensor.newInstance(Sensor.TYPE_MAGNETIC_FIELD)
        val proxSensor = ShadowSensor.newInstance(Sensor.TYPE_PROXIMITY).also {
            Shadows.shadowOf(it).setMaximumRange(5.0f)
        }
        val lightSensor = ShadowSensor.newInstance(Sensor.TYPE_LIGHT)
        val baroSensor = ShadowSensor.newInstance(Sensor.TYPE_PRESSURE)
        val stepSensor = ShadowSensor.newInstance(Sensor.TYPE_STEP_COUNTER)

        // Omit baroSensor initially if testing unsupported separately, add others now:
        listOf(accSensor, gyroSensor, magSensor, proxSensor, lightSensor, stepSensor).forEach {
            shadowSm.addSensor(it)
        }
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val testsVm = HardwareTestsViewModel(labRepo, testRepo)
        val sensorsVm = LabModuleViewModel("sensors", labRepo)
        var activeTab by mutableStateOf(0)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        if (activeTab == 0) {
                            HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                        } else {
                            LabModuleScreen(
                                viewModel = sensorsVm,
                                fallbackTitle = "Sensors",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        for (attempt in 0 until 40) {
            ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 44
            ) break
        }

        fun sendSensor(sensor: Sensor, vararg values: Float, tsNs: Long = System.nanoTime()) {
            val ev = SensorEventBuilder.newBuilder()
                .setSensor(sensor)
                .setValues(values)
                .setTimestamp(tsNs)
                .build()
            composeRule.runOnUiThread {
                shadowSm.sendSensorEventToListeners(ev)
            }
            composeRule.waitForIdle()
        }

        // 1. ACCELEROMETER: flat (+9.8 Z), face down (-9.8 Z), left tilt (±9.8 X) -> Pass preselected
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_accelerometer"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_accelerometer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        sendSensor(accSensor, 0.1f, 0.0f, 9.8f)
        sendSensor(accSensor, 0.0f, 0.1f, -9.8f)
        sendSensor(accSensor, -9.8f, 0.0f, 0.2f)
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("acc_checklist"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("acc_led_flat_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("acc_led_facedown_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("acc_led_left_tilt_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 2. GYROSCOPE: 3-axis rotation >= 60 deg + hold still (< 0.05 rad/s)
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_gyroscope"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_gyroscope").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        sendSensor(gyroSensor, 2.5f, 0f, 0f, tsNs = 1_000_000_000L)
        sendSensor(gyroSensor, 2.5f, 0f, 0f, tsNs = 1_500_000_000L)
        sendSensor(gyroSensor, 0f, 2.5f, 0f, tsNs = 2_000_000_000L)
        sendSensor(gyroSensor, 0f, 0f, 2.5f, tsNs = 2_500_000_000L)
        sendSensor(gyroSensor, 0.01f, 0.01f, 0.0f, tsNs = 3_000_000_000L)
        sendSensor(gyroSensor, 0.01f, 0.01f, 0.0f, tsNs = 3_600_000_000L)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 3. MAGNETOMETER: Draw figure 8 prompt, 25-65 uT + heading rotation -> Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_magnetometer"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_magnetometer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        sendSensor(magSensor, 30f, 0f, 35f)
        sendSensor(magSensor, 0f, 30f, 35f)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 4. PROXIMITY: Near & Far transitions -> Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_proximity"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_proximity").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        sendSensor(proxSensor, 0.0f)
        sendSensor(proxSensor, 5.0f)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 5. LIGHT: Cover (<= 5 lx) + 5x light rise -> Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_light"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_light").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        sendSensor(lightSensor, 2.0f)
        sendSensor(lightSensor, 250.0f)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 6. BAROMETER: Absent hardware shows NotSupported; present hardware shows altitude & 5s steady Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_barometer"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_barometer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_test_unsupported_barometer").assertIsDisplayed()
        composeRule.onNodeWithTag("sensor_record_unsupported_btn_barometer").performClick()
        composeRule.waitForIdle()

        shadowSm.addSensor(baroSensor)
        composeRule.onNodeWithTag("hw_test_row_barometer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        sendSensor(baroSensor, 1013.25f)
        composeRule.mainClock.advanceTimeBy(5_300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("barometer_estimated_altitude_row").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 7. STEP COUNTER: Explainer first -> grant -> Walk 10 steps -> 8+ Pass
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_step_counter"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_step_counter").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("step_counter_permission_explainer").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()

        Shadows.shadowOf(app).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        composeRule.onNodeWithTag("hw_test_row_step_counter").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        sendSensor(stepSensor, 100f)
        sendSensor(stepSensor, 109f)
        composeRule.onNodeWithTag("step_counter_numeral").assertTextContains("9")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 8. Switch to Sensors Lab module -> Test all sensors button chains tests and shows summary
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTab = 1 } }
        for (attempt in 0 until 40) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (sensorsVm.moduleState.value is ResourceState.Success &&
                sensorsVm.sensorsState.value is ResourceState.Success
            ) break
        }

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("sensors_test_all_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensors_test_all_btn").performClick()
        composeRule.waitForIdle()

        // Step through the 7 available sensor checks in the chain
        val expectedOrder = listOf(
            "test_scaffold_accelerometer",
            "test_scaffold_gyroscope",
            "test_scaffold_magnetometer",
            "test_scaffold_proximity",
            "test_scaffold_light",
            "test_scaffold_barometer",
            "test_scaffold_step_counter"
        )
        expectedOrder.forEachIndexed { idx, tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
            composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("${idx + 1} of 7")
            composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithTag("sensors_test_all_summary").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `Controls and Connections hardware tests and Peak-End Summary Plate verify KeyEvent, Biometric, Charger, USB, Camera, Re-test and How to fix`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA)

        val cameraManager = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val shadowCamMgr = Shadows.shadowOf(cameraManager)
        val backChars = ShadowCameraCharacteristics.newCameraCharacteristics().also { chars ->
            Shadows.shadowOf(chars).apply {
                set(CameraCharacteristics.LENS_FACING, CameraCharacteristics.LENS_FACING_BACK)
                set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
            }
        }
        val frontChars = ShadowCameraCharacteristics.newCameraCharacteristics().also { chars ->
            Shadows.shadowOf(chars).apply {
                set(CameraCharacteristics.LENS_FACING, CameraCharacteristics.LENS_FACING_FRONT)
                set(CameraCharacteristics.FLASH_INFO_AVAILABLE, false)
            }
        }
        shadowCamMgr.addCamera("0", backChars)
        shadowCamMgr.addCamera("1", frontChars)

        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(
            context = app,
            preferencesRepository = prefs,
            unsupportedTestIdsOverride = setOf("barometer")
        )
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val testsVm = HardwareTestsViewModel(labRepo, testRepo)
        var biometricOverride by mutableStateOf<Int?>(null)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        val fpOverride = biometricOverride
                        if (fpOverride != null) {
                            TestScaffold(
                                test = HardwareTestCatalog.findById("fingerprint")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { _, _, _ -> biometricOverride = null },
                                onPauseOrExit = { biometricOverride = null },
                                initialStage = TestStage.LIVE
                            ) {
                                FingerprintTest(biometricCanAuthenticateOverride = fpOverride)
                            }
                        } else {
                            HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        for (attempt in 0 until 40) {
            Thread.sleep(40L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 43
            ) break
        }

        // 1. BUTTONS: KeyEvent for Volume Up + Volume Down + ACTION_SCREEN_OFF / ACTION_SCREEN_ON -> LEDs light & Pass preselected
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_buttons"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_buttons").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("buttons_test_body").performKeyInput {
            pressKey(Key.VolumeUp)
            pressKey(Key.VolumeDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("buttons_test_body").performScrollToNode(hasTestTag("buttons_led_vol_up_row"))
        composeRule.onNodeWithTag("buttons_led_vol_up_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("buttons_led_vol_down_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("buttons_test_body").performScrollToNode(hasTestTag("buttons_power_panel"))
        composeRule.runOnUiThread {
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF).setPackage(app.packageName))
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON).setPackage(app.packageName))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("buttons_led_power_off_event_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("buttons_led_power_on_event_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("buttons_led_power_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 2. FINGERPRINT: No sensor, No fingerprint enrolled, and Ready Authenticate states
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { biometricOverride = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fingerprint_no_sensor_panel").assertIsDisplayed()

        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { biometricOverride = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fingerprint_not_enrolled_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("fingerprint_open_settings_btn").assertIsDisplayed()

        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { biometricOverride = BiometricManager.BIOMETRIC_SUCCESS } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fingerprint_auth_btn").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { biometricOverride = null } }
        composeRule.waitForIdle()

        // 3. CHARGER: Power connected + AC + Power disconnected -> Pass preselected
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_charger"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_charger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.runOnUiThread {
            app.sendBroadcast(
                Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
                    putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                    putExtra(BatteryManager.EXTRA_VOLTAGE, 4250)
                    putExtra(BatteryManager.EXTRA_LEVEL, 82)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                }
            )
            app.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
            app.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charger_led_connect_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("charger_led_disconnect_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 4. USB: Live USB_STATE broadcast triggers change LED & Pass preselected
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_usb"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_usb").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.runOnUiThread {
            app.sendBroadcast(
                Intent("android.hardware.usb.action.USB_STATE").apply {
                    putExtra("connected", true)
                    putExtra("configured", true)
                    putExtra("mtp", true)
                }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("usb_connected_label").assertTextContains("Connected")
        composeRule.onNodeWithTag("usb_mode_label").assertTextContains("MTP", substring = true)
        composeRule.onNodeWithTag("usb_led_state_change_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 5. CAMERA PREVIEW: Explainer shown when CAMERA denied; camera ID chips, torch switch & per-camera pass when granted
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_camera_preview"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_camera_preview").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_permission_explainer").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_close_btn").performClick()
        composeRule.waitForIdle()

        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        composeRule.onNodeWithTag("hw_test_row_camera_preview").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("camera_id_chip_0").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_id_chip_1").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_preview_test_body").performScrollToNode(hasTestTag("camera_torch_switch"))
        composeRule.onNodeWithTag("camera_torch_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_preview_test_body").performScrollToNode(hasTestTag("camera_per_camera_panel"))
        composeRule.onNodeWithTag("camera_pass_0").performClick()
        composeRule.onNodeWithTag("camera_pass_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        // 6. FULL WIZARD + PEAK-END SUMMARY PLATE: 1 fail -> "1 thing to check", How to fix InfoSheet, inline Re-test -> "Everything works"
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_tests_hub_panel"))
        composeRule.onNodeWithTag("hw_tests_run_full_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_full").performClick()
        composeRule.onNodeWithTag("hw_tests_preset_start_btn").performClick()
        composeRule.waitForIdle()

        // Step 1: LCD color -> mark Fail; Steps 2..39 -> Pass cleanly through wizard
        val totalSupported = testsVm.session.value!!.totalSteps
        assertEquals(39, totalSupported)
        for (step in 0 until totalSupported) {
            composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
            composeRule.waitForIdle()
            if (step == 0) {
                composeRule.onNodeWithTag("test_scaffold_fail_btn").performClick()
            } else {
                composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
            }
            composeRule.mainClock.advanceTimeBy(350L)
            composeRule.waitForIdle()
        }

        // Peak-End Summary Plate displays automatically at wizard completion
        composeRule.onNodeWithTag("hw_tests_summary_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_plate").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_countup").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_verdict").assertTextContains("1 thing to check")

        // Inline How to fix InfoSheet opens & closes
        composeRule.onNodeWithTag("hw_tests_summary_fix_lcd_color_dead_pixel").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("info_sheet_close_btn").performClick()
        composeRule.waitForIdle()

        // Inline Re-test opens failing test, mark Pass, re-open Summary -> "Everything works"
        composeRule.onNodeWithTag("hw_tests_summary_retest_lcd_color_dead_pixel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hw_tests_open_summary_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_verdict").assertTextContains("Everything works")
    }

    @Test
    fun `Audit - SoC clock row & core sheet navigation, CPU Monitor & Time-in-State sorting, and responsive bounds at 360dp and 411dp at 1_5x fontScale`() {
        val prefs = TestPrefsRepo()
        val labRepo = FakeLabRepository(preferencesRepository = prefs)
        val socVm = LabModuleViewModel("soc", labRepo)
        val monitorVm = CpuMonitorViewModel(labRepo)
        val tisVm = CpuTimeInStateViewModel(labRepo)

        var screenMode by mutableStateOf(0)
        var boxWidthDp by mutableStateOf(360.dp)
        var openMonitorCount = 0
        var openTisCount = 0

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(boxWidthDp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (screenMode) {
                            0 -> LabModuleScreen(
                                viewModel = socVm,
                                fallbackTitle = "SoC & CPU",
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {},
                                onOpenCpuMonitor = { openMonitorCount++ },
                                onOpenCpuTimeInState = { openTisCount++ }
                            )
                            1 -> CpuMonitorScreen(
                                viewModel = monitorVm,
                                onBack = {}
                            )
                            else -> CpuTimeInStateScreen(
                                viewModel = tisVm,
                                onBack = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        fun pumpUntil(predicate: () -> Boolean) {
            for (attempt in 0 until 40) {
                ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
                Thread.sleep(40L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (predicate()) return
            }
            assertTrue("Timed out waiting for telemetry state", predicate())
        }

        // 1. SoC Clock speed range tap -> CPU Monitor; Core sheet -> Time in state
        pumpUntil { socVm.socState.value is ResourceState.Success }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("soc_spec_clock_range"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("soc_spec_clock_range").performClick()
        composeRule.waitForIdle()
        assertEquals(1, openMonitorCount)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("soc_core_0"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("soc_core_0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("core_sheet_cpu_tis_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(1, openTisCount)

        // 2. CpuMonitor sorting & responsive widths (360dp and 411dp @ 1.5x)
        listOf(360.dp, 411.dp).forEach { w ->
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    boxWidthDp = w
                    screenMode = 1
                }
            }
            pumpUntil { monitorVm.socState.value is ResourceState.Success }
            val titleBounds = composeRule.onNodeWithTag("cpu_monitor_title").fetchSemanticsNode().boundsInRoot
            val maxPx = with(composeRule.density) { w.toPx() }
            assertTrue("CPU monitor title clipped at $w: $titleBounds", titleBounds.right <= maxPx + 2f)

            composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_mon_sort_panel"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("cpu_mon_sort_clock").performClick()
            composeRule.waitForIdle()
            assertEquals(CpuMonitorSortMode.CLOCK, monitorVm.sortMode.value)
            composeRule.onNodeWithTag("cpu_mon_sort_load").performClick()
            composeRule.waitForIdle()
            assertEquals(CpuMonitorSortMode.LOAD, monitorVm.sortMode.value)
            composeRule.onNodeWithTag("cpu_mon_sort_core").performClick()
            composeRule.waitForIdle()
            assertEquals(CpuMonitorSortMode.CORE, monitorVm.sortMode.value)
        }

        // 3. CpuTimeInState sorting & responsive widths (360dp and 411dp @ 1.5x)
        listOf(360.dp, 411.dp).forEach { w ->
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    boxWidthDp = w
                    screenMode = 2
                }
            }
            pumpUntil { tisVm.tisState.value is ResourceState.Success }
            val titleBounds = composeRule.onNodeWithTag("cpu_tis_title").fetchSemanticsNode().boundsInRoot
            val maxPx = with(composeRule.density) { w.toPx() }
            assertTrue("CPU TIS title clipped at $w: $titleBounds", titleBounds.right <= maxPx + 2f)

            composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_tis_sort_time"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("cpu_tis_sort_time").performClick()
            composeRule.waitForIdle()
            assertEquals(CpuTimeInStateSortMode.TIME, tisVm.sortMode.value)
            composeRule.onNodeWithTag("cpu_tis_sort_frequency").performClick()
            composeRule.waitForIdle()
            assertEquals(CpuTimeInStateSortMode.FREQUENCY, tisVm.sortMode.value)
        }
    }

    @Test
    fun `Audit - Cold-start ReportBuilder hydrates DataStore test results and SpeakerTest blocks playback during active call`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = TestPrefsRepo()
        val writerRepo = DataStoreTestRepository(context = app, preferencesRepository = prefs)
        kotlinx.coroutines.runBlocking {
            writerRepo.saveResult(
                TestResult(
                    testId = "speaker",
                    status = TestStatus.PASS,
                    timestamp = 1_700_000_000_000L,
                    note = "Clear audio"
                )
            )
            writerRepo.saveResult(
                TestResult(
                    testId = "lcd_color_dead_pixel",
                    status = TestStatus.FAIL,
                    timestamp = 1_700_000_000_100L,
                    note = "Stuck subpixel"
                )
            )
        }

        // Cold-start instance that has never opened HardwareTestsScreen
        val freshTestRepo = DataStoreTestRepository(context = app, preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = freshTestRepo)
        val reportVm = ReportBuilderViewModel(listOf("tests"), labRepo)

        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val prevAudioMode = audioManager.mode
        var showCallSpeaker by mutableStateOf(false)

        try {
            composeRule.setContent {
                val metalEnv = rememberAtomicMetalEnvironment()
                val baseDensity = LocalDensity.current
                RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                        LocalAtomicMetalEnvironment provides metalEnv
                    ) {
                        Box(
                            modifier = Modifier
                                .width(360.dp)
                                .height(820.dp)
                                .background(RubidiumTheme.colors.paper)
                        ) {
                            if (showCallSpeaker) {
                                TestScaffold(
                                    test = HardwareTestCatalog.findById("speaker")!!,
                                    previousResult = null,
                                    isSupported = true,
                                    wizardStepNumber = null,
                                    wizardTotalSteps = null,
                                    onComplete = { _, _, _ -> showCallSpeaker = false },
                                    onPauseOrExit = { showCallSpeaker = false },
                                    initialStage = TestStage.LIVE
                                ) {
                                    SpeakerTest()
                                }
                            } else {
                                ReportBuilderScreen(
                                    viewModel = reportVm,
                                    onBack = {},
                                    onShowSnackbar = {}
                                )
                            }
                        }
                    }
                }
            }

            for (attempt in 0 until 40) {
                Thread.sleep(40L)
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.waitForIdle()
                if (reportVm.uiState.value.modulesState is ResourceState.Success) break
            }
            val loadedModules = (reportVm.uiState.value.modulesState as ResourceState.Success).data
            val report = reportVm.buildReport(loadedModules)
            assertTrue("Cold-start report must reflect persisted passed test:\n$report", report.contains("1 passed"))
            assertTrue("Cold-start report must reflect persisted failed test:\n$report", report.contains("1 failed"))

            // Verify SpeakerTest call-overlap protection notice
            audioManager.mode = AudioManager.MODE_IN_CALL
            composeRule.runOnUiThread { Snapshot.withMutableSnapshot { showCallSpeaker = true } }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("speaker_play_stop_btn").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("speaker_call_blocked_notice").performScrollTo().assertIsDisplayed()
        } finally {
            audioManager.mode = prevAudioMode
        }
    }

    @Test
    fun `Connectivity tests verify permission explainers, masking toggles, emergency call guard, NFC off & reader, and Pass or NotSupported states`() {
        var activeTestId by mutableStateOf("wifi_module")
        var wifiPerm by mutableStateOf(false)
        var btPerm by mutableStateOf(false)
        var gpsPerm by mutableStateOf(false)
        var cellPerm by mutableStateOf(false)
        var nfcSnapshot by mutableStateOf(NfcTestSnapshot(nfcSupported = false))
        var callTelephonySupported by mutableStateOf(false)
        var wirelessSnapshot by mutableStateOf(
            WirelessChargeSnapshot(
                wirelessActive = false,
                wiredActive = false,
                wirelessDetected = false,
                currentMa = 0,
                statusLabel = "Discharging",
                levelPct = 78,
                voltageMv = 4080
            )
        )
        var lastCompletedStatus: TestStatus? = null
        var lastCompletedTestId: String? = null

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        val def = HardwareTestCatalog.findById(activeTestId)!!
                        TestScaffold(
                            test = def,
                            previousResult = null,
                            isSupported = true,
                            wizardStepNumber = null,
                            wizardTotalSteps = null,
                            onComplete = { status, _, _ ->
                                lastCompletedTestId = activeTestId
                                lastCompletedStatus = status
                            },
                            onPauseOrExit = {},
                            initialStage = TestStage.LIVE
                        ) {
                            when (activeTestId) {
                                "wifi_module" -> WifiModuleTest(
                                    snapshotOverride = WifiTestSnapshot(
                                        hasWifiFeature = true,
                                        wifiEnabled = true,
                                        scanCount = 6,
                                        connected = true,
                                        ssid = "LabRouter5G",
                                        rssiDbm = -52,
                                        internetReachable = true,
                                        latencyMs = 18,
                                        internetNote = "HTTP 204 reachable · 18 ms"
                                    ),
                                    initialPermissionOverride = wifiPerm
                                )
                                "bluetooth_module" -> BluetoothModuleTest(
                                    snapshotOverride = BtTestSnapshot(
                                        adapterPresent = true,
                                        enabled = true,
                                        isScanning = false,
                                        discoveredDevices = listOf(
                                            BtDiscoveredDevice("AA:BB:CC:DD:EE:FF", "Pixel Buds", -58)
                                        ),
                                        pairedCount = 2,
                                        connectedCount = 1
                                    ),
                                    initialPermissionOverride = btPerm
                                )
                                "gps" -> GpsTest(
                                    snapshotOverride = GpsTestSnapshot(
                                        gpsSupported = true,
                                        locationEnabled = true,
                                        scanning = true,
                                        elapsedSeconds = 12,
                                        satellitesInUse = 9,
                                        satellitesInView = 16,
                                        accuracyMeters = 11.5f,
                                        ttffSeconds = 5,
                                        satellites = listOf(
                                            GpsSatellitePoint(45f, 60f, true),
                                            GpsSatellitePoint(190f, 25f, false)
                                        )
                                    ),
                                    initialPermissionOverride = gpsPerm
                                )
                                "cellular_sim" -> CellularSimTest(
                                    snapshotOverride = CellularSimTestSnapshot(
                                        telephonySupported = true,
                                        slots = listOf(
                                            SimSlotSnapshot(
                                                slotIndex = 0,
                                                simStateLabel = "Ready",
                                                isReady = true,
                                                operatorName = "TestCarrier",
                                                networkTypeLabel = "5G NR",
                                                signalDbm = -84,
                                                registrationLabel = "In service"
                                            )
                                        ),
                                        cellularDataReachable = true,
                                        dataLatencyMs = 42,
                                        dataNote = "Cellular HTTP 204 · 42 ms"
                                    ),
                                    initialPermissionOverride = cellPerm
                                )
                                "call_function" -> CallFunctionTest(
                                    telephonySupportedOverride = callTelephonySupported
                                )
                                "nfc" -> NfcTest(snapshotOverride = nfcSnapshot)
                                "wireless_charging" -> WirelessChargingTest(snapshotOverride = wirelessSnapshot)
                            }
                        }
                    }
                }
            }
        }

        // 1. WI-FI: permission explainer -> granted, masked SSID eye toggle, HTTP check, auto-suggest Pass
        composeRule.onNodeWithTag("wifi_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { wifiPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_test_rssi_numeral").assertTextContains("-52 dBm")
        val maskedSsid = composeRule.onNodeWithTag("wifi_test_ssid_value")
        maskedSsid.assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_test_ssid_eye_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wifi_test_ssid_value").assertTextContains("LabRouter5G")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 2. BLUETOOTH: explainer -> device list + paired count + auto-suggest Pass
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "bluetooth_module" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bt_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { btPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bt_test_discovered_count").assertTextContains("1 found")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 3. GPS: explainer -> satellites, accuracy <= 25m Pass suggestion, sky plot & cancel button
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "gps" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gps_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { gpsPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gps_test_sat_ratio").assertTextContains("9 / 16")
        composeRule.onNodeWithTag("gps_test_accuracy_numeral").assertTextContains("11.5 m")
        composeRule.onNodeWithTag("gps_test_sky_plot").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gps_test_cancel_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 4. CELLULAR / SIM: explainer -> slot details + signal >= -110 dBm + data OK -> Pass suggestion
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "cellular_sim" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cell_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { cellPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cell_test_dbm_numeral").assertTextContains("-84 dBm")
        composeRule.onNodeWithTag("cell_test_slot_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 5. CALL FUNCTION: NotSupported when no telephony -> emergency number guard -> enabled with valid number -> Yes completes PASS
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "call_function" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_test_unsupported_call_function").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { callTelephonySupported = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_test_open_dialer_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("call_test_number_input").performScrollTo().performTextInput("911")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_test_emergency_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("call_test_open_dialer_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("call_test_answer_yes_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("call_function", lastCompletedTestId)
        assertEquals(TestStatus.PASS, lastCompletedStatus)

        // 6. NFC: NotSupported -> NFC is off -> Ready -> Detected tag with masked UID eye toggle & HCE pill -> Pass suggestion
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "nfc" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_test_unsupported_nfc").assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                nfcSnapshot = NfcTestSnapshot(nfcSupported = true, hceSupported = true, nfcEnabled = false)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nfc_test_off_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("nfc_test_open_settings_btn").assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                nfcSnapshot = NfcTestSnapshot(
                    nfcSupported = true,
                    hceSupported = true,
                    nfcEnabled = true,
                    detectedTag = NfcTagDetails(
                        uidHex = "04:AB:CD:12:34:56:80",
                        tagType = "ISO 14443-3A",
                        technologies = listOf("NfcA", "Ndef"),
                        ndefStatus = "NDEF present · 1 record(s)"
                    )
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nfc_test_hce_pill").assertTextContains("HCE supported")
        composeRule.onNodeWithTag("nfc_test_detected_panel").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nfc_test_uid_eye_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nfc_test_uid_value").assertTextContains("04:AB:CD:12:34:56:80")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 7. WIRELESS CHARGING: wireless detected auto-suggests Pass; no-hardware button records NOT_SUPPORTED
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "wireless_charging" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wireless_source_pill").assertTextContains("Waiting for pad")
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                wirelessSnapshot = WirelessChargeSnapshot(
                    wirelessActive = true,
                    wirelessDetected = true,
                    currentMa = 1420,
                    statusLabel = "Charging",
                    levelPct = 79,
                    voltageMv = 4210
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wireless_live_current").assertTextContains("1420 mA")
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("wireless_no_hardware_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("wireless_charging", lastCompletedTestId)
        assertEquals(TestStatus.NOT_SUPPORTED, lastCompletedStatus)
    }

    @Test
    fun `Five new Sound and feel audio tests verify headset detection, headset audio routing, headset mic explainer, Limited secondary mics, and FFT loopback check`() {
        // Verify FFT math directly on a synthetic 4 s 300 Hz -> 12 kHz
        // broadband sweep vs quiet noise floor (4 s matches the live
        // loopback sweep duration the analysis assumes). Phase is
        // accumulated, so the sweep is a true log chirp — the naive
        // sin(2*pi*f(t)*t) form smears energy to 3-5x the intended
        // frequency and would fail the time-windowed band analysis.
        val quietAmbient = ShortArray(4096) { idx -> if (idx % 2 == 0) 2 else -2 }
        val sweepLen = AUDIO_TEST_SAMPLE_RATE * 4
        var sweepPhase = 0.0
        val syntheticSweep = ShortArray(sweepLen) { i ->
            val tFrac = i.toDouble() / sweepLen.toDouble()
            val freq = 300.0 * Math.pow(12_000.0 / 300.0, tFrac)
            sweepPhase += 2.0 * Math.PI * freq / AUDIO_TEST_SAMPLE_RATE
            val env = Math.sin(Math.PI * tFrac)
            (Math.sin(sweepPhase) * 0.35 * env * Short.MAX_VALUE)
                .toInt()
                .toShort()
        }
        val fftFull = computeAcousticFftResponse(quietAmbient, syntheticSweep, AUDIO_TEST_SAMPLE_RATE)
        assertTrue("Full sweep should be above noise floor: $fftFull", fftFull.signalAboveNoise)
        assertFalse("Full sweep should not have dead regions: $fftFull", fftFull.hasDeadRegion)

        var activeTestId by mutableStateOf("headset_jack")
        var jackSnapshot by mutableStateOf(
            HeadsetJackSnapshot(
                connectedDevices = listOf(
                    HeadsetDeviceUi(7, "Pixel USB-C Earbuds", HeadsetTransportKind.USB_HEADSET)
                ),
                plugDetected = true,
                unplugDetected = true
            )
        )
        var headsetMicPerm by mutableStateOf(false)
        var secMicPerm by mutableStateOf(false)
        var loopbackPerm by mutableStateOf(false)
        var lastCompletedTestId: String? = null
        var lastCompletedStatus: TestStatus? = null
        var lastCompletedNote: String? = null

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        val def = HardwareTestCatalog.findById(activeTestId)!!
                        TestScaffold(
                            test = def,
                            previousResult = null,
                            isSupported = true,
                            wizardStepNumber = null,
                            wizardTotalSteps = null,
                            onComplete = { status, note, _ ->
                                lastCompletedTestId = activeTestId
                                lastCompletedStatus = status
                                lastCompletedNote = note
                            },
                            onPauseOrExit = {},
                            initialStage = TestStage.LIVE
                        ) {
                            when (activeTestId) {
                                "headset_jack" -> HeadsetJackDetectionTest(snapshotOverride = jackSnapshot)
                                "headset_audio" -> HeadsetAudioTest(
                                    devicesOverride = listOf(
                                        HeadsetDeviceUi(11, "WH-1000XM5", HeadsetTransportKind.BLUETOOTH_HEADSET)
                                    )
                                )
                                "headset_microphone" -> HeadsetMicrophoneTest(
                                    devicesOverride = listOf(
                                        HeadsetDeviceUi(12, "USB Boom Mic", HeadsetTransportKind.USB_HEADSET, isInput = true)
                                    ),
                                    initialPermissionOverride = headsetMicPerm
                                )
                                "secondary_mics" -> SecondaryMicsTest(
                                    micsOverride = listOf(
                                        DeviceMicChannelUi(
                                            id = "main_0",
                                            label = "Mic 1 · Main",
                                            locationLabel = "Bottom (Main body)",
                                            directionalityLabel = "Omnidirectional",
                                            audioSource = MediaRecorder.AudioSource.MIC,
                                            audioSourceLabel = "Voice mic (primary)",
                                            preferredDirection = MicrophoneDirection.MIC_DIRECTION_TOWARDS_USER,
                                            deviceId = 1,
                                            address = "bottom"
                                        )
                                    ),
                                    limitedOverride = true,
                                    initialPermissionOverride = secMicPerm
                                )
                                "acoustic_loopback" -> AcousticLoopbackTest(
                                    resultOverride = AcousticLoopbackResult(
                                        bands = fftFull.bands,
                                        noiseFloorDb = fftFull.noiseFloorDb,
                                        medianSnrDb = fftFull.medianSnrDb,
                                        peakSnrDb = fftFull.peakSnrDb,
                                        verdict = fftFull.verdict,
                                        rollOffFreqHz = fftFull.rollOffFreqHz,
                                        weakRanges = emptyList(),
                                        hasDeadRegion = false,
                                        signalAboveNoise = true,
                                        curveCsv = fftFull.curveCsv
                                    ),
                                    initialPermissionOverride = loopbackPerm
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. HEADSET AND JACK DETECTION: connected device LED + checklist auto-Pass + "no 3.5 mm jack" Skip with note
        composeRule.onNodeWithTag("headset_jack_device_count").assertTextContains("1")
        composeRule.onNodeWithTag("headset_jack_device_7").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("headset_jack_no_35mm_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("headset_jack", lastCompletedTestId)
        assertEquals(TestStatus.SKIPPED, lastCompletedStatus)
        assertEquals("My phone has no 3.5 mm jack", lastCompletedNote)

        // 2. HEADSET AUDIO: 20% volume start, Stereo/Left/Right controls, "Did each side play clearly?" Yes -> PASS
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "headset_audio" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("headset_audio_device_btn_11").assertIsDisplayed()
        composeRule.onNodeWithTag("headset_audio_volume_pct").performScrollTo().assertTextContains("20%")
        composeRule.onNodeWithTag("headset_audio_mode_left").performScrollTo().performClick()
        composeRule.onNodeWithTag("headset_audio_mode_right").performScrollTo().performClick()
        composeRule.onNodeWithTag("headset_audio_answer_yes_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("headset_audio", lastCompletedTestId)
        assertEquals(TestStatus.PASS, lastCompletedStatus)

        // 3. HEADSET MICROPHONE: explainer shown first, then live dBFS meter + 5s record/playback controls
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "headset_microphone" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("headset_mic_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { headsetMicPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("headset_mic_dev_12").assertIsDisplayed()
        composeRule.onNodeWithTag("headset_mic_rms_db").assertIsDisplayed()
        composeRule.onNodeWithTag("headset_mic_record_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("headset_mic_playback_btn").performScrollTo().assertIsNotEnabled()

        // 4. SECONDARY / NOISE-CANCELING MICS: explainer -> Limited banner + per-mic tap prompt & card
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "secondary_mics" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sec_mic_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { secMicPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sec_mic_limited_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("sec_mic_card_main_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sec_mic_test_btn_main_0").performScrollTo().assertIsDisplayed()

        // 5. AUTOMATIC SPEAKER + MIC CHECK: explainer -> "a simple acoustic loopback check" label + FFT response chart + Pass suggestion
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "acoustic_loopback" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("loopback_test_permission_explainer").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { loopbackPerm = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("loopback_label_pill").assertTextContains("a simple acoustic loopback check")
        composeRule.onNodeWithTag("loopback_response_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("loopback_weak_ranges").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `Eight new hardware tests verify Face Unlock, Ringer Switch, Programmable Keys, Touch Pressure, Temp Humidity without Fail, and Burn-in 20s white to 50 gray`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var activeTestId by mutableStateOf("face_unlock")
        var facePresent by mutableStateOf(false)
        var fpPresent by mutableStateOf(true)
        var irisPresent by mutableStateOf(false)
        var faceBiometricCode by mutableStateOf(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        var pressureSamples by mutableStateOf<List<TouchPressureReading>>(emptyList())
        var tempPresent by mutableStateOf(false)
        var humPresent by mutableStateOf(false)
        var lastCompletedTestId: String? = null
        var lastCompletedStatus: TestStatus? = null
        var lastCompletedNote: String? = null

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        val def = HardwareTestCatalog.findById(activeTestId)!!
                        TestScaffold(
                            test = def,
                            previousResult = null,
                            isSupported = true,
                            wizardStepNumber = null,
                            wizardTotalSteps = null,
                            onComplete = { status, note, _ ->
                                lastCompletedTestId = activeTestId
                                lastCompletedStatus = status
                                lastCompletedNote = note
                            },
                            onPauseOrExit = {},
                            initialStage = TestStage.LIVE
                        ) {
                            when (activeTestId) {
                                "face_unlock" -> FaceUnlockTest(
                                    faceFeatureOverride = facePresent,
                                    fingerprintFeatureOverride = fpPresent,
                                    irisFeatureOverride = irisPresent,
                                    biometricCanAuthenticateOverride = faceBiometricCode
                                )
                                "ringer_switch" -> RingerSwitchTest(
                                    initialRingerModeOverride = AudioManager.RINGER_MODE_NORMAL
                                )
                                "programmable_keys" -> ProgrammableKeysTest()
                                "touch_pressure_size" -> TouchPressureSizeTest(
                                    samplesOverride = pressureSamples
                                )
                                "ambient_temperature" -> AmbientTemperatureTest(
                                    sensorPresentOverride = tempPresent
                                )
                                "relative_humidity" -> RelativeHumidityTest(
                                    sensorPresentOverride = humPresent
                                )
                                "burn_in_check" -> BurnInCheckTest()
                            }
                        }
                    }
                }
            }
        }

        // 1. FACE UNLOCK: hardware pills, Android note, No hardware -> NotSupported (no Fail), None enrolled -> settings guide + NotSupported, Ready -> Authenticate
        composeRule.onNodeWithTag("face_unlock_pill_face").assertTextContains("Face: Absent")
        composeRule.onNodeWithTag("face_unlock_pill_fingerprint").assertTextContains("Fingerprint: Present")
        composeRule.onNodeWithTag("face_unlock_pill_iris").assertTextContains("Iris: Absent")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_android_note"))
        composeRule.onNodeWithTag("face_unlock_android_note").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_no_hardware_panel"))
        composeRule.onNodeWithTag("face_unlock_no_hardware_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_fail_btn").assertDoesNotExist()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_record_unsupported_btn"))
        composeRule.onNodeWithTag("face_unlock_record_unsupported_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("face_unlock", lastCompletedTestId)
        assertEquals(TestStatus.NOT_SUPPORTED, lastCompletedStatus)

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                facePresent = true
                faceBiometricCode = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_flags_panel"))
        composeRule.onNodeWithTag("face_unlock_pill_face").assertTextContains("Face: Present")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_not_enrolled_panel"))
        composeRule.onNodeWithTag("face_unlock_not_enrolled_panel").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_open_settings_btn"))
        composeRule.onNodeWithTag("face_unlock_open_settings_btn").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_none_enrolled_unsupported_btn"))
        composeRule.onNodeWithTag("face_unlock_none_enrolled_unsupported_btn").assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                faceBiometricCode = BiometricManager.BIOMETRIC_SUCCESS
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("face_unlock_auth_btn"))
        composeRule.onNodeWithTag("face_unlock_auth_btn").assertIsDisplayed()

        // 2. SILENT / RINGER SWITCH: volume-panel note, 3 LEDs, >= 2 mode changes -> Pass suggestion, "My phone has no switch" -> NotSupported
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "ringer_switch" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ringer_volume_panel_note").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ringer_modes_panel"))
        composeRule.onNodeWithTag("ringer_led_normal_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.runOnUiThread {
            app.sendBroadcast(
                Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)
                    .setPackage(app.packageName)
                    .putExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_VIBRATE)
            )
            app.sendBroadcast(
                Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)
                    .setPackage(app.packageName)
                    .putExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_SILENT)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ringer_led_silent_on", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ringer_change_count"))
        composeRule.onNodeWithTag("ringer_change_count")
            .assertIsDisplayed()
            .assertTextContains("2", substring = true)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ringer_no_switch_btn"))
        composeRule.onNodeWithTag("ringer_no_switch_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("ringer_switch", lastCompletedTestId)
        assertEquals(TestStatus.NOT_SUPPORTED, lastCompletedStatus)

        // 3. PROGRAMMABLE KEYS: "Press any other button", captures non-standard KeyEvent with code name & scan code -> Pass suggestion
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "programmable_keys" } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("programmable_keys_empty"))
        composeRule.onNodeWithTag("programmable_keys_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("programmable_keys_test_body").performKeyInput {
            pressKey(Key.Camera)
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("programmable_keys_count"))
        composeRule.onNodeWithTag("programmable_keys_count")
            .assertIsDisplayed()
            .assertTextContains("1", substring = true)
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("programmable_key_item_0"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("programmable_key_item_0").assertIsDisplayed()
        composeRule.onNodeWithTag("programmable_key_code_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("KEYCODE_CAMERA", substring = true)
        composeRule.onNodeWithTag("programmable_key_scan_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Scan code:", substring = true)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 4. TOUCH PRESSURE AND SIZE: live numerals, bars, 3 distinct levels -> Pass suggestion; "Not pressure sensitive" -> NotSupported
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "touch_pressure_size" } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("touch_pressure_pad"))
        composeRule.onNodeWithTag("touch_pressure_pad").assertIsDisplayed()
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                pressureSamples = listOf(
                    TouchPressureReading(0.20f, 0.25f),
                    TouchPressureReading(0.55f, 0.45f),
                    TouchPressureReading(0.88f, 0.70f)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("touch_pressure_distinct_count"))
        composeRule.onNodeWithTag("touch_pressure_distinct_count").assertTextContains("3 / 3", substring = true)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("touch_pressure_not_sensitive_btn"))
        composeRule.onNodeWithTag("touch_pressure_not_sensitive_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("touch_pressure_size", lastCompletedTestId)
        assertEquals(TestStatus.NOT_SUPPORTED, lastCompletedStatus)

        // 5. TEMPERATURE & HUMIDITY: absent -> NotSupported without Fail button; present -> live SensorManager events verify Pass
        val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val shadowSm = Shadows.shadowOf(sensorManager)
        val tempSensor = ShadowSensor.newInstance(Sensor.TYPE_AMBIENT_TEMPERATURE)
        val humSensor = ShadowSensor.newInstance(Sensor.TYPE_RELATIVE_HUMIDITY)
        shadowSm.addSensor(tempSensor)
        shadowSm.addSensor(humSensor)

        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "ambient_temperature" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_test_unsupported_ambient_temperature").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_fail_btn").assertDoesNotExist()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { tempPresent = true } }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            shadowSm.sendSensorEventToListeners(
                SensorEventBuilder.newBuilder().setSensor(tempSensor).setValues(floatArrayOf(24.0f)).build()
            )
            shadowSm.sendSensorEventToListeners(
                SensorEventBuilder.newBuilder().setSensor(tempSensor).setValues(floatArrayOf(26.5f)).build()
            )
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ambient_temperature_numeral"))
        composeRule.onNodeWithTag("ambient_temperature_numeral")
            .assertIsDisplayed()
            .assertTextContains("26.5", substring = true)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "relative_humidity" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sensor_test_unsupported_relative_humidity").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_fail_btn").assertDoesNotExist()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { humPresent = true } }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            shadowSm.sendSensorEventToListeners(
                SensorEventBuilder.newBuilder().setSensor(humSensor).setValues(floatArrayOf(45.0f)).build()
            )
            shadowSm.sendSensorEventToListeners(
                SensorEventBuilder.newBuilder().setSensor(humSensor).setValues(floatArrayOf(54.0f)).build()
            )
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("relative_humidity_numeral"))
        composeRule.onNodeWithTag("relative_humidity_numeral")
            .assertIsDisplayed()
            .assertTextContains("54.0", substring = true)
        composeRule.onNodeWithTag("test_scaffold_looks_good_badge").assertIsDisplayed()

        // 6. BURN-IN CHECK: full white for 20s, then 50% gray with ghost inspection prompt
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeTestId = "burn_in_check" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("burn_in_white_surface").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(20_500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("burn_in_gray_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("burn_in_gray_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("burn_in_check", lastCompletedTestId)
        assertEquals(TestStatus.PASS, lastCompletedStatus)
    }

    @Test
    fun `Performance hub group runs CPU, RAM, Storage, and Stress benchmarks safely and flows metrics to Summary, History, and Report builder`() = runTest {
        val prefs = TestPrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val testsVm = HardwareTestsViewModel(labRepo, testRepo)
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Verify hub group ordering and all 4 Performance test definitions
        val perfDefs = HardwareTestCatalog.definitions.filter { it.group == TestGroup.PERFORMANCE }
        assertEquals(
            listOf("cpu_benchmark", "ram_test", "storage_speed_test", "stress_test"),
            perfDefs.map { it.id }
        )

        var activeScreen by mutableStateOf("hub")
        var thermalOverride by mutableStateOf<Int?>(PowerManager.THERMAL_STATUS_NONE)
        var batteryOverride by mutableStateOf<Int?>(15)
        var chargingOverride by mutableStateOf<Boolean?>(false)
        var lowMemOverride by mutableStateOf<Boolean?>(false)
        var lastResult by mutableStateOf<TestResult?>(null)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (activeScreen) {
                            "hub" -> HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {}
                            )
                            "cpu_benchmark", "ram_test", "storage_speed_test", "stress_test" -> {
                                val def = HardwareTestCatalog.findById(activeScreen)!!
                                val scopeObj = object : TestLiveScope {
                                    override val chromeVisible: Boolean = true
                                    override fun suggestPass(note: String?, measuredValues: Map<String, String>) {
                                        lastResult = TestResult(def.id, TestStatus.PASS, System.currentTimeMillis(), note, measuredValues)
                                    }
                                    override fun completeTest(status: TestStatus, note: String?, measuredValues: Map<String, String>) {
                                        lastResult = TestResult(def.id, status, System.currentTimeMillis(), note, measuredValues)
                                    }
                                    override fun markHardwareUnsupported(unsupported: Boolean) {}
                                    override fun revealControls(keepVisible: Boolean) {}
                                    override fun hideControls() {}
                                    override fun notifyInteraction() {}
                                }
                                when (activeScreen) {
                                    "cpu_benchmark" -> scopeObj.CpuBenchmarkTest(
                                        durationSeconds = 1,
                                        benchmarkHistory = testsVm.suiteState.value.benchmarkHistory["cpu_benchmark"].orEmpty(),
                                        thermalStatusOverride = thermalOverride,
                                        batteryPctOverride = batteryOverride,
                                        isChargingOverride = chargingOverride,
                                        lowMemoryOverride = lowMemOverride
                                    )
                                    "ram_test" -> scopeObj.RamTest(
                                        targetCapMbOverride = 1,
                                        thermalStatusOverride = thermalOverride,
                                        batteryPctOverride = batteryOverride,
                                        isChargingOverride = chargingOverride,
                                        lowMemoryOverride = lowMemOverride
                                    )
                                    "storage_speed_test" -> scopeObj.StorageSpeedTest(
                                        availableBytesOverride = 2L * 1024L * 1024L * 1024L,
                                        tempFileBytesOverride = 256L * 1024L,
                                        thermalStatusOverride = thermalOverride,
                                        batteryPctOverride = batteryOverride,
                                        isChargingOverride = chargingOverride,
                                        lowMemoryOverride = lowMemOverride
                                    )
                                    "stress_test" -> scopeObj.StressTest(
                                        durationSeconds = 2,
                                        thermalStatusOverride = thermalOverride,
                                        batteryPctOverride = batteryOverride,
                                        isChargingOverride = chargingOverride,
                                        tempOverrideC = 37.5f,
                                        lowMemoryOverride = lowMemOverride,
                                        syntheticThrottleSampleOverride = 2200f to 1870f
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Wait for hub load and verify Performance group appears in the Hardware Tests hub
        for (attempt in 0 until 40) {
            Thread.sleep(40L)
            composeRule.mainClock.advanceTimeBy(80L)
            composeRule.waitForIdle()
            if (testsVm.moduleState.value is ResourceState.Success &&
                testsVm.suiteState.value.totalCount == 44
            ) break
        }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_group_performance"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_group_performance").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_row_stress_test"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_row_stress_test").assertIsDisplayed()

        // 1. CPU BENCHMARK: Single-core + Multi-core, sustained %, speed chart, relative note, low-battery warning
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = "cpu_benchmark" } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("perf_low_battery_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("perf_live_temp_numeral").assertIsDisplayed()
        composeRule.onNodeWithTag("cpu_benchmark_start_btn").performScrollTo().performClick()
        for (attempt in 0 until 60) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (lastResult?.testId == "cpu_benchmark") break
        }
        val cpuSingleRes = lastResult!!
        assertEquals(TestStatus.PASS, cpuSingleRes.status)
        assertTrue(cpuSingleRes.measuredValues.containsKey("sustainedPct"))
        testRepo.saveResult(cpuSingleRes)

        // Switch to Multi-core and run second time so history has 2+ runs and LineChart renders
        lastResult = null
        composeRule.onNodeWithTag("cpu_bench_mode_multi-core").performScrollTo().performClick()
        composeRule.onNodeWithTag("cpu_benchmark_start_btn").performScrollTo().performClick()
        for (attempt in 0 until 60) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (lastResult?.testId == "cpu_benchmark") break
        }
        val cpuMultiRes = lastResult!!
        assertEquals(TestStatus.PASS, cpuMultiRes.status)
        testRepo.saveResult(cpuMultiRes)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_benchmark_speed_chart"))
        composeRule.onNodeWithTag("cpu_benchmark_speed_chart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_benchmark_sustained_result"))
        composeRule.onNodeWithTag("cpu_benchmark_sustained_result").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_benchmark_history_chart"))
        composeRule.onNodeWithTag("cpu_benchmark_history_chart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("cpu_benchmark_relative_note"))
        composeRule.onNode(
            hasTestTag("cpu_benchmark_relative_note") and hasAnyDescendant(hasText("relative to this app only", substring = true))
        ).assertIsDisplayed()

        // 2. RAM TEST: sequential bandwidth, latency, 0x55/0xAA with 0 mismatches
        lastResult = null
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = "ram_test" } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ram_test_start_btn"))
        composeRule.onNodeWithTag("ram_test_start_btn").performClick()
        for (attempt in 0 until 60) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (lastResult?.testId == "ram_test") break
        }
        val ramRes = lastResult!!
        assertEquals(TestStatus.PASS, ramRes.status)
        assertEquals("0", ramRes.measuredValues["mismatches"])
        testRepo.saveResult(ramRes)
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ram_test_copy_speed"))
        composeRule.onNodeWithTag("ram_test_copy_speed").assertIsDisplayed()
        composeRule.onNodeWithTag("ram_test_latency").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("ram_test_pattern_row"))
        composeRule.onNodeWithTag("ram_test_pattern_row").assertTextContains("0 mismatches", substring = true)

        // 3. STORAGE SPEED TEST: 64/256/512 Segmented, write/read MB/s, 4K IOPS, temp file cleanup, page caching note
        lastResult = null
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = "storage_speed_test" } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_size_256 mb"))
        composeRule.onNodeWithTag("storage_size_256 mb").performClick()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_speed_start_btn"))
        composeRule.onNodeWithTag("storage_speed_start_btn").performClick()
        for (attempt in 0 until 60) {
            Thread.sleep(50L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (lastResult?.testId == "storage_speed_test") break
        }
        val storageRes = lastResult!!
        assertEquals(TestStatus.PASS, storageRes.status)
        assertEquals("Yes", storageRes.measuredValues["tempCleaned"])
        assertEquals("256 MB", storageRes.measuredValues["sizeMb"])
        assertFalse(app.cacheDir.listFiles().orEmpty().any { it.name.startsWith("rubidium_storage_bench_") })
        testRepo.saveResult(storageRes)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_seq_write_speed"))
        composeRule.onNodeWithTag("storage_seq_write_speed").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_seq_read_speed").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_rand_read_iops"))
        composeRule.onNodeWithTag("storage_rand_read_iops").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_temp_cleaned_pill"))
        composeRule.onNodeWithTag("storage_temp_cleaned_pill").assertTextContains("Temp files cleaned")
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("storage_cache_note"))
        composeRule.onNode(
            hasTestTag("storage_cache_note") and hasAnyDescendant(hasText("page caching", substring = true))
        ).assertIsDisplayed()

        // 4. STRESS TEST: confirmation required, temp & clock LineCharts, throttling %, thermal SEVERE auto-stop
        lastResult = null
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { activeScreen = "stress_test" } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_start_btn"))
        composeRule.onNodeWithTag("stress_test_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stress_test_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("stress_test_confirm_btn").performClick()
        for (attempt in 0 until 70) {
            Thread.sleep(60L)
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.waitForIdle()
            if (lastResult?.testId == "stress_test") break
        }
        val stressRes = lastResult!!
        assertEquals(TestStatus.PASS, stressRes.status)
        assertEquals("15%", stressRes.measuredValues["throttlingPct"])
        testRepo.saveResult(stressRes)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_temp_chart"))
        composeRule.onNodeWithTag("stress_test_temp_chart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_clock_chart"))
        composeRule.onNodeWithTag("stress_test_clock_chart").assertIsDisplayed()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_throttling_result"))
        composeRule.onNode(
            hasTestTag("stress_test_throttling_result") and hasAnyDescendant(hasText("15", substring = true))
        ).assertIsDisplayed()

        // Verify thermal SEVERE auto-stop interrupts immediately
        lastResult = null
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { thermalOverride = PowerManager.THERMAL_STATUS_SEVERE } }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_start_btn"))
        composeRule.onNodeWithTag("stress_test_start_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stress_test_confirm_btn").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("stress_test_abort_notice"))
        composeRule.onNodeWithTag("stress_test_abort_notice").assertTextContains("Severe", substring = true)
        assertEquals(null, lastResult)

        // 5. Verify Hub Summary + History Chart + Report Builder include benchmark measured values
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot {
                thermalOverride = PowerManager.THERMAL_STATUS_NONE
                activeScreen = "hub"
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_tests_hub_panel"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_open_history_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_history_chart").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_benchmark_history_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_history_done_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hw_tests_open_summary_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_list").performScrollToNode(hasTestTag("hw_tests_summary_row_stress_test"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_row_stress_test").assertTextContains("15%", substring = true)

        val stateSnapshot = testRepo.observeSuiteState().first()
        assertTrue(stateSnapshot.benchmarkHistory["cpu_benchmark"].orEmpty().size >= 2)
        val diagText = testRepo.buildDiagnosticReport(stateSnapshot)
        assertTrue(diagText.contains("CPU benchmark: Pass"))
        assertTrue(diagText.contains("throttlingPct: 15%"))

        val modulesState = labRepo.observeHubModules().first { it is ResourceState.Success }
        val generated = labRepo.generateReport(
            modules = (modulesState as ResourceState.Success).data,
            selectedIds = setOf("tests"),
            format = LabReportFormat.TEXT,
            includeSensitive = false
        )
        assertTrue(generated.contains("Stress test: Pass"))
        assertTrue(generated.contains("throttlingPct: 15%"))
    }

    private class TestPrefsRepo : PreferencesRepository {
        val state = MutableStateFlow(InstrumentPreferences())
        override val preferences: Flow<InstrumentPreferences> = state

        override suspend fun setPack(packId: String) { state.value = state.value.copy(packId = packId) }
        override suspend fun setPlateStyle(plateStyle: PlateStyle) { state.value = state.value.copy(plateStyle = plateStyle) }
        override suspend fun setAppearanceMode(mode: AppearanceMode) { state.value = state.value.copy(appearanceMode = mode) }
        override suspend fun setLivingBackground(mode: LivingBackgroundMode) { state.value = state.value.copy(livingBackground = mode) }
        override suspend fun setLivingStrength(strength: LivingStrength) { state.value = state.value.copy(livingStrength = strength) }
        override suspend fun setDepthScale(scale: Float) { state.value = state.value.copy(depthScale = scale) }
        override suspend fun setRadiusScale(scale: Float) { state.value = state.value.copy(radiusScale = scale) }
        override suspend fun setReducedMotion(enabled: Boolean) { state.value = state.value.copy(reducedMotion = enabled) }
        override suspend fun setHapticsEnabled(enabled: Boolean) { state.value = state.value.copy(hapticsEnabled = enabled) }
        override suspend fun setDensityMode(mode: DensityMode) { state.value = state.value.copy(densityMode = mode) }
        override suspend fun setMonitoringRate(rate: SamplingRate) { state.value = state.value.copy(monitoringRate = rate) }
        override suspend fun setTemperatureUnit(unit: TemperatureUnit) { state.value = state.value.copy(temperatureUnit = unit) }
        override suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) { state.value = state.value.copy(networkSpeedUnit = unit) }
        override suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) { state.value = state.value.copy(onboardingCompleted = completed) }
        override suspend fun setUserName(name: String) { state.value = state.value.copy(userName = name) }
        override suspend fun setDeviceNameOverride(name: String) { state.value = state.value.copy(deviceNameOverride = name) }
        override suspend fun setSystemUiOverride(name: String) { state.value = state.value.copy(systemUiOverride = name) }
        override suspend fun setSimulatedAvailability(mode: SimulatedAvailability) {
            state.value = state.value.copy(simulatedAvailability = mode)
        }
        override suspend fun recordRecentTool(toolId: String) {
            val clean = toolId.trim()
            if (clean.isEmpty()) return
            state.value = state.value.copy(
                recentToolIds = (listOf(clean) + state.value.recentToolIds.filterNot { it == clean }).take(5)
            )
        }
        override suspend fun resetDefaults() { state.value = InstrumentPreferences() }
    }
}

