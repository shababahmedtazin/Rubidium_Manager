package com.shabab.rubidium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString

import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientHost
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.components.FloatingDockBar
import com.shabab.rubidium.ui.lab.DeviceInfoScreen
import com.shabab.rubidium.ui.lab.DeviceInfoViewModel
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeRenderAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `NowScreen, ToolsScreen, and DeviceInfoScreen render cleanly across all 11 ThemePacks on API 36`() {
        composeRule.mainClock.autoAdvance = false

        var activeScreen by mutableStateOf(0)
        var packId by mutableStateOf(ThemePackIds.PAPER)
        var appearanceMode by mutableStateOf(AppearanceMode.LIGHT)
        var plateStyle by mutableStateOf(PlateStyle.PACK_DEFAULT)

        val sysRepo = FakeSystemRepository()
        val cleanRepo = FakeCleanRepository()
        val fileRepo = FakeFileRepository()
        val ssRepo = FakeScreenshotRepository()
        val appRepo = FakeAppRepository()
        val hwRepo = FakeHardwareRepository()

        val nowVm = NowViewModel(sysRepo, cleanRepo, fileRepo, ssRepo)
        val toolsVm = ToolsViewModel(sysRepo, cleanRepo, fileRepo, ssRepo, appRepo, hwRepo)
        val devInfoVm = DeviceInfoViewModel(hwRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(
                packId = packId,
                appearanceMode = appearanceMode,
                plateStyle = plateStyle
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(RubidiumTheme.colors.paper)
                ) {
                    AmbientHost(
                        spec = RubidiumTheme.ambient,
                        livingBackgroundMode = LivingBackgroundMode.ON,
                        livingStrength = LivingStrength.SUBTLE,
                        metalEnvironment = metalEnv,
                        modifier = Modifier.fillMaxSize()
                    )
                    CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (activeScreen) {
                                0 -> NowScreen(
                                    viewModel = nowVm,
                                    onOpenSettings = {},
                                    onOpenDesignLab = {},
                                    onOpenAllTools = {},
                                    onNavigateTool = {}
                                )
                                1 -> ToolsScreen(
                                    viewModel = toolsVm,
                                    onOpenSettings = {},
                                    onNavigateTool = {}
                                )
                                else -> DeviceInfoScreen(
                                    viewModel = devInfoVm,
                                    onBack = {},
                                    onShowSnackbar = {}
                                )
                            }
                            if (activeScreen < 2) {
                                FloatingDockBar(
                                    selectedSection = if (activeScreen == 0) RubidiumSection.NOW else RubidiumSection.TOOLS,
                                    visible = true,
                                    selectionCount = 0,
                                    onSelectSection = {},
                                    onLongPressSection = {},
                                    onSearchOrbClick = {},
                                    onClearSelection = {},
                                    onSelectionAction = {},
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Allow repository initial delays to emit ResourceState.Success
        Thread.sleep(240L)
        composeRule.mainClock.advanceTimeBy(400L)

        val cases = buildList {
            ThemePackIds.ALL.forEach { id ->
                add(Triple(id, AppearanceMode.LIGHT, PlateStyle.PACK_DEFAULT))
                add(Triple(id, AppearanceMode.DARK, PlateStyle.PACK_DEFAULT))
            }
            add(Triple(ThemePackIds.HIVE, AppearanceMode.DARK, PlateStyle.ACCENT))
            add(Triple(ThemePackIds.ATOMIC_RUBIDIUM, AppearanceMode.LIGHT, PlateStyle.TONAL))
            add(Triple(ThemePackIds.RUBIDIUM_FLAME, AppearanceMode.DARK, PlateStyle.TONAL))
        }

        cases.forEach { (nextPack, nextMode, nextPlate) ->
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    packId = nextPack
                    appearanceMode = nextMode
                    plateStyle = nextPlate
                    activeScreen = 0
                }
            }
            composeRule.mainClock.advanceTimeBy(350L)
            try {
                composeRule.onNodeWithTag("now_plate_title").assertIsDisplayed()
            } catch (t: Throwable) {
                throw AssertionError(
                    "NowScreen failed for $nextPack/$nextMode/$nextPlate: ${t.message}",
                    t
                )
            }

            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { activeScreen = 1 }
            }
            composeRule.mainClock.advanceTimeBy(350L)
            try {
                composeRule.onNodeWithTag("tools_plate_title").assertIsDisplayed()
            } catch (t: Throwable) {
                val tree = runCatching { composeRule.onRoot(useUnmergedTree = true).printToString() }
                    .getOrElse { "treeErr=$it" }
                throw AssertionError(
                    "ToolsScreen failed for $nextPack/$nextMode/$nextPlate: ${t.message}\nTREE:\n$tree",
                    t
                )
            }
            if (composeRule.onAllNodesWithTag("tools_panel_clean").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("tools_panel_clean").assertIsDisplayed()
            }

            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { activeScreen = 2 }
            }
            composeRule.mainClock.advanceTimeBy(350L)
            try {
                composeRule.onNodeWithTag("device_info_title").assertIsDisplayed()
            } catch (t: Throwable) {
                throw AssertionError(
                    "DeviceInfoScreen failed for $nextPack/$nextMode/$nextPlate: ${t.message}",
                    t
                )
            }
        }
    }

    @Test
    @Config(sdk = [32])
    fun `living ThemePacks Canvas fallbacks render cleanly across Now, Tools, and DeviceInfo on API 32`() {
        composeRule.mainClock.autoAdvance = false

        var activeScreen by mutableStateOf(0)
        var packId by mutableStateOf(ThemePackIds.HIVE)
        var appearanceMode by mutableStateOf(AppearanceMode.DARK)

        val sysRepo = FakeSystemRepository()
        val cleanRepo = FakeCleanRepository()
        val fileRepo = FakeFileRepository()
        val ssRepo = FakeScreenshotRepository()
        val appRepo = FakeAppRepository()
        val hwRepo = FakeHardwareRepository()

        val nowVm = NowViewModel(sysRepo, cleanRepo, fileRepo, ssRepo)
        val toolsVm = ToolsViewModel(sysRepo, cleanRepo, fileRepo, ssRepo, appRepo, hwRepo)
        val devInfoVm = DeviceInfoViewModel(hwRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(
                packId = packId,
                appearanceMode = appearanceMode,
                plateStyle = PlateStyle.PACK_DEFAULT
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(RubidiumTheme.colors.paper)
                ) {
                    AmbientHost(
                        spec = RubidiumTheme.ambient,
                        livingBackgroundMode = LivingBackgroundMode.ON,
                        livingStrength = LivingStrength.BALANCED,
                        metalEnvironment = metalEnv,
                        modifier = Modifier.fillMaxSize()
                    )
                    CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (activeScreen) {
                                0 -> NowScreen(
                                    viewModel = nowVm,
                                    onOpenSettings = {},
                                    onOpenDesignLab = {},
                                    onOpenAllTools = {},
                                    onNavigateTool = {}
                                )
                                1 -> ToolsScreen(
                                    viewModel = toolsVm,
                                    onOpenSettings = {},
                                    onNavigateTool = {}
                                )
                                else -> DeviceInfoScreen(
                                    viewModel = devInfoVm,
                                    onBack = {},
                                    onShowSnackbar = {}
                                )
                            }
                        }
                    }
                }
            }
        }

        Thread.sleep(240L)
        composeRule.mainClock.advanceTimeBy(400L)

        listOf(
            ThemePackIds.HIVE to AppearanceMode.DARK,
            ThemePackIds.ATOMIC_RUBIDIUM to AppearanceMode.LIGHT,
            ThemePackIds.ATOMIC_RUBIDIUM to AppearanceMode.DARK,
            ThemePackIds.RUBIDIUM_FLAME to AppearanceMode.DARK,
            ThemePackIds.RUBIDIUM_FLAME to AppearanceMode.LIGHT
        ).forEach { (id, mode) ->
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    packId = id
                    appearanceMode = mode
                    activeScreen = 0
                }
            }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.onNodeWithTag("now_plate_title").assertIsDisplayed()

            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { activeScreen = 1 }
            }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.onNodeWithTag("tools_plate_title").assertIsDisplayed()

            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { activeScreen = 2 }
            }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.onNodeWithTag("device_info_title").assertIsDisplayed()
        }
    }
}
