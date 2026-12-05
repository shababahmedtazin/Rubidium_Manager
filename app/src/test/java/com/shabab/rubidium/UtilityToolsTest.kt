package com.shabab.rubidium

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.DataStorePreferencesRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.fake.FakeUtilityRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.domain.tools.ToolGroup
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.components.SearchOrbPaletteSheet
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import com.shabab.rubidium.ui.utility.AltimeterScreen
import com.shabab.rubidium.ui.utility.BubbleLevelScreen
import com.shabab.rubidium.ui.utility.ChargerTesterScreen
import com.shabab.rubidium.ui.utility.ChargerTesterViewModel
import com.shabab.rubidium.ui.utility.CompassScreen
import com.shabab.rubidium.ui.utility.LuxMeterScreen
import com.shabab.rubidium.ui.utility.MagnetDetectorScreen
import com.shabab.rubidium.ui.utility.PingSpeedTestScreen
import com.shabab.rubidium.ui.utility.PingSpeedTestViewModel
import com.shabab.rubidium.ui.utility.SoundMeterScreen
import com.shabab.rubidium.ui.utility.WifiAnalyzerScreen
import com.shabab.rubidium.ui.utility.WifiAnalyzerViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UtilityToolsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lazyListMatcher = SemanticsMatcher("hasScrollToIndex") {
        SemanticsActions.ScrollToIndex in it.config
    }

    private fun pumpUntil(predicate: () -> Boolean) {
        for (attempt in 0 until 40) {
            ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
            Thread.sleep(20L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (predicate()) return
        }
    }

    @Test
    fun `ToolRegistry contains all 6 groups, 9 utility tools, unique visual identities, and search`() {
        assertEquals(6, ToolGroup.entries.size)

        val utilityTools = ToolRegistry.forGroup(ToolGroup.UTILITY)
        assertEquals(9, utilityTools.size)
        val expectedUtilityIds = setOf(
            "charger_tester",
            "sound_meter",
            "compass",
            "bubble_level",
            "lux_meter",
            "magnet_detector",
            "altimeter",
            "wifi_analyzer",
            "ping_speed_test"
        )
        assertEquals(expectedUtilityIds, utilityTools.map { it.id }.toSet())
        assertTrue(utilityTools.all { it.isNew })

        // Every tool across the registry must have a unique (shape, hue, visualKind) identity tuple
        val identities = ToolRegistry.entries.map { Triple(it.shape, it.hue, it.visualKind) }
        assertEquals(
            "No two tools in ToolRegistry may share the same shape + hue + visualKind",
            ToolRegistry.entries.size,
            identities.toSet().size
        )

        val chargerSearch = ToolRegistry.search("charger")
        assertTrue(chargerSearch.any { it.id == "charger_tester" })
        val baroSearch = ToolRegistry.search("hpa")
        assertTrue(baroSearch.any { it.id == "altimeter" })

        val status = ToolRegistry.statusFor(
            ToolRegistry.byId("charger_tester")!!,
            ToolRegistryStatusContext(savedChargerPeakLabel = "Best 38.4 W · Fast")
        )
        assertEquals("Best 38.4 W · Fast", status)
    }

    @Test
    fun `DataStorePreferencesRepository persists last 5 unique recent tools in FIFO order`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefsRepo = DataStorePreferencesRepository(context)
        runBlocking {
            listOf(
                "charger_tester",
                "compass",
                "lux_meter",
                "altimeter",
                "sound_meter",
                "wifi_analyzer",
                "compass"
            ).forEach { id ->
                prefsRepo.recordRecentTool(id)
            }
            val saved = prefsRepo.preferences.first().recentToolIds
            assertEquals(
                listOf("compass", "wifi_analyzer", "sound_meter", "altimeter", "lux_meter"),
                saved
            )
            assertEquals(5, ToolRegistry.recents(saved).size)
        }
    }

    @Test
    fun `SearchOrbPaletteSheet reads ToolRegistry, filters live, and shows Recently opened chips`() {
        var navigatedRoute: String? = null
        composeRule.setContent {
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                SearchOrbPaletteSheet(
                    recentSearches = listOf("Compass"),
                    recentToolIds = listOf("charger_tester", "lux_meter"),
                    onRecordRecent = {},
                    onNavigateRoute = { navigatedRoute = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palette_recent_tool_charger_tester").assertIsDisplayed()
        composeRule.onNodeWithTag("palette_recent_tool_lux_meter").assertIsDisplayed()

        composeRule.onNodeWithTag("command_palette_input").performTextInput("compass")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_orb_jump_compass").performScrollTo().performClick()
        assertEquals("compass", navigatedRoute)
    }

    @Test
    fun `ToolsScreen and NowScreen render Recents and Utility group from ToolRegistry`() {
        composeRule.mainClock.autoAdvance = false

        val sysRepo = FakeSystemRepository()
        val cleanRepo = FakeCleanRepository()
        val fileRepo = FakeFileRepository()
        val ssRepo = FakeScreenshotRepository()
        val appRepo = FakeAppRepository()
        val hwRepo = FakeHardwareRepository()
        val labRepo = FakeLabRepository()
        val prefsRepo = InMemoryPreferencesRepo()
        val utilRepo = FakeUtilityRepository(prefsRepo)
        runBlocking {
            prefsRepo.recordRecentTool("charger_tester")
            prefsRepo.recordRecentTool("compass")
        }

        val toolsVm = ToolsViewModel(
            systemRepository = sysRepo,
            cleanRepository = cleanRepo,
            fileRepository = fileRepo,
            screenshotRepository = ssRepo,
            appRepository = appRepo,
            hardwareRepository = hwRepo,
            labRepository = labRepo,
            preferencesRepository = prefsRepo,
            utilityRepository = utilRepo
        )
        val nowVm = NowViewModel(
            systemRepository = sysRepo,
            cleanRepository = cleanRepo,
            fileRepository = fileRepo,
            screenshotRepository = ssRepo,
            preferencesRepository = prefsRepo,
            utilityRepository = utilRepo
        )

        var showTools by mutableStateOf(true)
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    if (showTools) {
                        ToolsScreen(
                            viewModel = toolsVm,
                            onOpenSettings = {},
                            onNavigateTool = {}
                        )
                    } else {
                        NowScreen(
                            viewModel = nowVm,
                            onOpenSettings = {},
                            onOpenDesignLab = {},
                            onOpenAllTools = {},
                            onNavigateTool = {}
                        )
                    }
                }
            }
        }

        pumpUntil {
            composeRule.onAllNodesWithTag("tools_recent_compass").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tools_recent_compass").assertIsDisplayed()
        composeRule.onNodeWithTag("tools_panel_charger_tester").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tools_panel_ping_speed_test").performScrollTo().assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { showTools = false }
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNode(lazyListMatcher).performScrollToKey("now_recent_tools")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("now_recent_tool_compass").assertIsDisplayed()
    }

    @Test
    fun `ChargerTester saves reading sorted by peak watts and supports unsupported state`() {
        val prefsRepo = InMemoryPreferencesRepo()
        val utilRepo = FakeUtilityRepository(prefsRepo)
        val vm = ChargerTesterViewModel(utilRepo, prefsRepo)
        var unsupported by mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    ChargerTesterScreen(
                        viewModel = vm,
                        onBack = {},
                        onShowSnackbar = {},
                        batteryUnsupportedOverride = unsupported
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charger_hero_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("charger_verdict_pill").assertIsDisplayed()

        composeRule.onNodeWithTag("charger_save_reading_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charger_save_name_input").performTextInput("65W GaN Brick")
        composeRule.onNodeWithTag("charger_save_confirm_btn").performClick()
        composeRule.waitForIdle()

        val sorted = utilRepo.observeChargerComparisons()
        val list = runBlocking { sorted.first() }
        assertTrue(list.zipWithNext().all { (a, b) -> a.peakWatts >= b.peakWatts })

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { unsupported = true }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charger_unsupported_panel").assertIsDisplayed()
    }

    @Test
    fun `SoundMeter shows permission explainer first then granted dB controls and disclaimer`() {
        var granted by mutableStateOf(false)
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    SoundMeterScreen(
                        onBack = {},
                        onShowSnackbar = {},
                        initialPermissionOverride = granted
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sound_permission_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("sound_permission_panel_grant_btn").assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { granted = true }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sound_hero_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("sound_disclaimer_label").assertTextContains("Estimated", substring = true)
        composeRule.onNodeWithTag("sound_offset_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Compass, BubbleLevel, LuxMeter, MagnetDetector, and Altimeter render states and controls`() {
        var idx by mutableStateOf(0)
        var unsupported by mutableStateOf(false)
        var loading by mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    when (idx) {
                        0 -> CompassScreen(
                            onBack = {},
                            onShowSnackbar = {},
                            sensorPresentOverride = !unsupported,
                            isLoadingOverride = loading
                        )
                        1 -> BubbleLevelScreen(
                            onBack = {},
                            onShowSnackbar = {},
                            sensorPresentOverride = !unsupported,
                            isLoadingOverride = loading
                        )
                        2 -> LuxMeterScreen(
                            onBack = {},
                            onShowSnackbar = {},
                            sensorPresentOverride = !unsupported,
                            isLoadingOverride = loading
                        )
                        3 -> MagnetDetectorScreen(
                            onBack = {},
                            onShowSnackbar = {},
                            sensorPresentOverride = !unsupported,
                            isLoadingOverride = loading
                        )
                        else -> AltimeterScreen(
                            onBack = {},
                            onShowSnackbar = {},
                            sensorPresentOverride = !unsupported,
                            isLoadingOverride = loading
                        )
                    }
                }
            }
        }

        // 0: Compass lock heading + unsupported
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compass_lock_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compass_locked_delta").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { unsupported = true } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compass_unsupported_panel").assertIsDisplayed()

        // 1: Bubble level calibrate & hold
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { unsupported = false; idx = 1 } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble_calibrate_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("bubble_hold_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble_status_pill").assertTextContains("Hold", substring = true)

        // 2: Lux meter loading -> normal
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { loading = true; idx = 2 } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lux_loading_panel").assertIsDisplayed()
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { loading = false } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lux_live_numeral").assertIsDisplayed()
        composeRule.onNodeWithTag("lux_reference_panel").performScrollTo().assertIsDisplayed()

        // 3: Magnet zero baseline & beep toggle
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { idx = 3 } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("magnet_zero_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("magnet_beep_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("magnet_reset_zero_btn").performScrollTo().assertIsDisplayed()

        // 4: Altimeter sea-level calibration sheet (1013.25 default)
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { idx = 4 } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("altimeter_sea_level_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("altimeter_sea_level_input").assertTextContains("1013.25", substring = true)
        composeRule.onNodeWithTag("altimeter_apply_sea_level_btn").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `WifiAnalyzer and PingSpeedTest cover permission, best channel, hosts, error retry, and 360dp bounds`() {
        val prefsRepo = InMemoryPreferencesRepo()
        var pingFailNext = true
        val utilRepo = FakeUtilityRepository(
            preferencesRepository = prefsRepo,
            httpPingExecutor = { url ->
                if (pingFailNext) null to "Timeout" else 24 to "HTTP 204 · 24 ms ($url)"
            }
        )
        val wifiVm = WifiAnalyzerViewModel(utilRepo)
        val pingVm = PingSpeedTestViewModel(utilRepo, prefsRepo)

        var screenIdx by mutableStateOf(0)
        var wifiPerm by mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        if (screenIdx == 0) {
                            WifiAnalyzerScreen(
                                viewModel = wifiVm,
                                onBack = {},
                                onShowSnackbar = {},
                                initialPermissionOverride = wifiPerm
                            )
                        } else {
                            PingSpeedTestScreen(
                                viewModel = pingVm,
                                onBack = {},
                                onShowSnackbar = {}
                            )
                        }
                    }
                }
            }
        }

        // Wi-Fi permission explainer -> granted
        pumpUntil {
            composeRule.onAllNodesWithTag("wifi_permission_panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("wifi_permission_panel").assertIsDisplayed()

        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { wifiPerm = true }
        }
        pumpUntil {
            composeRule.onAllNodesWithTag("wifi_best_channel_label").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("wifi_best_channel_label").performScrollTo().assertIsDisplayed()
        val wifiTitleBounds = composeRule.onNodeWithTag("utility_plate_title").fetchSemanticsNode().boundsInRoot
        val maxPx = with(composeRule.density) { 360.dp.toPx() }
        assertTrue("Wi-Fi plate title clipped at 360dp 1.5x", wifiTitleBounds.right <= maxPx + 2f)

        // Switch to Ping & Speed Test
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { screenIdx = 1 }
        }
        composeRule.waitForIdle()
        val pingTitleBounds = composeRule.onNodeWithTag("utility_plate_title").fetchSemanticsNode().boundsInRoot
        assertTrue("Ping plate title clipped at 360dp 1.5x", pingTitleBounds.right <= maxPx + 2f)

        // Trigger ping failure -> error panel -> retry with success
        composeRule.onNodeWithTag("ping_run_btn").performScrollTo().performClick()
        pumpUntil {
            composeRule.onAllNodesWithTag("ping_error_panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("ping_error_panel").assertIsDisplayed()

        pingFailNext = false
        composeRule.onNodeWithTag("ping_error_panel_retry_btn").performScrollTo().performClick()
        pumpUntil {
            composeRule.onAllNodesWithTag("ping_error_panel").fetchSemanticsNodes().isEmpty()
        }

        // Add host and start simulated speed test
        composeRule.onNodeWithTag("ping_add_host_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ping_host_label_input").performTextInput("Quad9")
        composeRule.onNodeWithTag("ping_host_url_input").performTextInput("9.9.9.9")
        composeRule.onNodeWithTag("ping_host_confirm_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Quad9", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("speed_start_btn").performScrollTo().performClick()
        pumpUntil {
            pingVm.speedState.value.hasRun
        }
        assertTrue((pingVm.speedState.value.downloadMbps ?: 0f) > 0f)
    }

    private class InMemoryPreferencesRepo : PreferencesRepository {
        private val state = MutableStateFlow(InstrumentPreferences())
        override val preferences: Flow<InstrumentPreferences> = state

        override suspend fun setPack(packId: String) {
            state.value = state.value.copy(packId = ThemePackIds.normalize(packId))
        }

        override suspend fun setPlateStyle(plateStyle: PlateStyle) {
            state.value = state.value.copy(plateStyle = plateStyle)
        }

        override suspend fun setAppearanceMode(mode: AppearanceMode) {
            state.value = state.value.copy(appearanceMode = mode)
        }

        override suspend fun setLivingBackground(mode: LivingBackgroundMode) {
            state.value = state.value.copy(livingBackground = mode)
        }

        override suspend fun setLivingStrength(strength: LivingStrength) {
            state.value = state.value.copy(livingStrength = strength)
        }

        override suspend fun setDepthScale(scale: Float) {
            state.value = state.value.copy(depthScale = scale)
        }

        override suspend fun setRadiusScale(scale: Float) {
            state.value = state.value.copy(radiusScale = scale)
        }

        override suspend fun setReducedMotion(enabled: Boolean) {
            state.value = state.value.copy(reducedMotion = enabled)
        }

        override suspend fun setHapticsEnabled(enabled: Boolean) {
            state.value = state.value.copy(hapticsEnabled = enabled)
        }

        override suspend fun setDensityMode(mode: DensityMode) {
            state.value = state.value.copy(densityMode = mode)
        }

        override suspend fun setMonitoringRate(rate: SamplingRate) {
            state.value = state.value.copy(monitoringRate = rate)
        }

        override suspend fun setTemperatureUnit(unit: TemperatureUnit) {
            state.value = state.value.copy(temperatureUnit = unit)
        }

        override suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) {
            state.value = state.value.copy(networkSpeedUnit = unit)
        }

        override suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean) {
            state.value = when (kind) {
                AppPermissionKind.USAGE_ACCESS -> state.value.copy(permUsageAccess = granted)
                AppPermissionKind.ALL_FILES -> state.value.copy(permAllFiles = granted)
                AppPermissionKind.NOTIFICATIONS -> state.value.copy(permNotifications = granted)
                AppPermissionKind.WRITE_SETTINGS -> state.value.copy(permWriteSettings = granted)
            }
        }

        override suspend fun setOnboardingCompleted(completed: Boolean) {
            state.value = state.value.copy(onboardingCompleted = completed)
        }

        override suspend fun setUserName(name: String) {
            state.value = state.value.copy(userName = name)
        }

        override suspend fun setDeviceNameOverride(name: String) {
            state.value = state.value.copy(deviceNameOverride = name.trim())
        }

        override suspend fun setSystemUiOverride(name: String) {
            state.value = state.value.copy(systemUiOverride = name.trim())
        }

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

        override suspend fun resetDefaults() {
            state.value = InstrumentPreferences(
                onboardingCompleted = state.value.onboardingCompleted,
                userName = state.value.userName
            )
        }
    }
}
