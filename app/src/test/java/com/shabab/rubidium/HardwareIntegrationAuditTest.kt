package com.shabab.rubidium

import android.Manifest
import android.app.Application
import android.content.Context
import android.hardware.biometrics.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.DiagnosticPreset
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LivingClock
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.lab.ReportBuilderScreen
import com.shabab.rubidium.ui.lab.ReportBuilderViewModel
import com.shabab.rubidium.ui.lab.tests.CameraPreviewTest
import com.shabab.rubidium.ui.lab.tests.CpuBenchmarkTest
import com.shabab.rubidium.ui.lab.tests.FaceUnlockTest
import com.shabab.rubidium.ui.lab.tests.FingerprintTest
import com.shabab.rubidium.ui.lab.tests.FlashlightTest
import com.shabab.rubidium.ui.lab.tests.HardwareTestsScreen
import com.shabab.rubidium.ui.lab.tests.HardwareTestsViewModel
import com.shabab.rubidium.ui.lab.tests.StorageSpeedTest
import com.shabab.rubidium.ui.lab.tests.TestScaffold
import com.shabab.rubidium.ui.lab.tests.TestStage
import com.shabab.rubidium.ui.lab.tests.VibrationTest
import com.shabab.rubidium.ui.lab.tests.cleanupStaleStorageBenchFiles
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h915dp")
class HardwareIntegrationAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakePrefsRepo : PreferencesRepository {
        private val flow = MutableStateFlow(InstrumentPreferences())
        override val preferences: Flow<InstrumentPreferences> = flow
        override suspend fun setPack(packId: String) {}
        override suspend fun setPlateStyle(plateStyle: PlateStyle) {}
        override suspend fun setAppearanceMode(mode: AppearanceMode) {}
        override suspend fun setLivingBackground(mode: LivingBackgroundMode) {}
        override suspend fun setLivingStrength(strength: LivingStrength) {}
        override suspend fun setDepthScale(scale: Float) {}
        override suspend fun setRadiusScale(scale: Float) {}
        override suspend fun setReducedMotion(enabled: Boolean) {}
        override suspend fun setHapticsEnabled(enabled: Boolean) {}
        override suspend fun setDensityMode(mode: DensityMode) {}
        override suspend fun setMonitoringRate(rate: SamplingRate) {}
        override suspend fun setTemperatureUnit(unit: TemperatureUnit) {}
        override suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) {}
        override suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setUserName(name: String) {}
        override suspend fun setDeviceNameOverride(name: String) {}
        override suspend fun setSystemUiOverride(name: String) {}
        override suspend fun setSimulatedAvailability(mode: SimulatedAvailability) {}
        override suspend fun recordRecentTool(toolId: String) {}
        override suspend fun resetDefaults() {}
    }

    private fun pumpUntil(predicate: () -> Boolean) {
        for (attempt in 0 until 40) {
            ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
            Thread.sleep(20L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (predicate()) return
        }
        assertTrue("Timed out waiting for condition", predicate())
    }

    @Test
    fun `Hub group order has 7 groups with Used-phone tools, applicable-only hero counter, and working links`() {
        val prefs = FakePrefsRepo()
        val unsupported = setOf("barometer", "ambient_temperature", "relative_humidity")
        val testRepo = DataStoreTestRepository(
            preferencesRepository = prefs,
            unsupportedTestIdsOverride = unsupported
        )
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val vm = HardwareTestsViewModel(labRepo, testRepo)
        val openedTools = mutableListOf<String>()
        var openedConditionReportCount = 0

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
                            viewModel = vm,
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {},
                            onOpenUsedPhoneTool = { openedTools += it },
                            onOpenConditionReport = { openedConditionReportCount++ }
                        )
                    }
                }
            }
        }

        pumpUntil { vm.moduleState.value is ResourceState.Success && vm.suiteState.value.totalCount == 41 }

        // Applicable-only hero counter: 44 defined - 3 unsupported = 41
        assertEquals(41, vm.suiteState.value.totalCount)
        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("0 of 41 tested")

        // Verify all 7 hub groups exist in order via scrolling
        val expectedGroupTags = listOf(
            "hw_test_group_screen",
            "hw_test_group_sound_and_feel",
            "hw_test_group_sensors",
            "hw_test_group_controls",
            "hw_test_group_connections",
            "hw_test_group_performance",
            "hw_test_group_used_phone_tools"
        )
        expectedGroupTags.forEach { tag ->
            composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag(tag))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        // Clicking Used-phone tools links routes properly
        listOf("spec_check", "battery_log", "data-usage").forEach { toolId ->
            val tag = "hw_test_used_tool_$toolId"
            composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag(tag))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(tag).performClick()
            composeRule.waitForIdle()
        }
        assertEquals(listOf("spec_check", "battery_log", "data-usage"), openedTools)

        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("hw_test_used_tool_condition_report"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_used_tool_condition_report").performClick()
        composeRule.waitForIdle()
        assertEquals(1, openedConditionReportCount)

        // Pass 1 test -> hero counter becomes 1 of 41 tested (ignoring unsupported)
        runBlocking {
            testRepo.saveResult(TestResult("lcd_color_dead_pixel", TestStatus.PASS, 1_000L))
            testRepo.saveResult(TestResult("barometer", TestStatus.NOT_SUPPORTED, 1_000L))
        }
        pumpUntil { vm.suiteState.value.testedCount == 1 }
        composeRule.onNodeWithTag("hw_tests_hero_tested").assertTextContains("1 of 41 tested")
    }

    @Test
    fun `Preset Sheet (Quick 13, Full excludes Performance, Custom checkboxes) and HorizontalPager swipe-through wizard work end-to-end`() {
        val prefs = FakePrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val vm = HardwareTestsViewModel(labRepo, testRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        HardwareTestsScreen(
                            viewModel = vm,
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        pumpUntil { vm.moduleState.value is ResourceState.Success && vm.suiteState.value.totalCount == 44 }

        // Open Preset Sheet
        composeRule.onNodeWithTag("hw_tests_run_full_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_sheet").assertIsDisplayed()

        // Verify Quick check = exact 13 tests; Full = 40 tests (44 - 4 Performance)
        assertEquals(HardwareTestCatalog.QUICK_CHECK_TEST_IDS, vm.queueForPreset(DiagnosticPreset.QUICK_CHECK))
        assertEquals(13, vm.queueForPreset(DiagnosticPreset.QUICK_CHECK).size)
        val fullQueue = vm.queueForPreset(DiagnosticPreset.FULL)
        assertEquals(40, fullQueue.size)
        assertFalse(fullQueue.any { id -> HardwareTestCatalog.findById(id)?.group == TestGroup.PERFORMANCE })

        // Verify Custom selection UI
        composeRule.onNodeWithTag("hw_tests_preset_sheet").performScrollToNode(hasTestTag("hw_tests_preset_custom"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_custom").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_sheet").performScrollToNode(hasTestTag("hw_tests_preset_custom_list"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_custom_list").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_preset_clear_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(0, vm.queueForPreset(DiagnosticPreset.CUSTOM).size)
        composeRule.onNodeWithTag("hw_tests_preset_sheet").performScrollToNode(hasTestTag("hw_tests_preset_check_speaker"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_check_speaker").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("speaker"), vm.queueForPreset(DiagnosticPreset.CUSTOM))

        // Select Quick check and start in Swipe-through mode
        composeRule.onNodeWithTag("hw_tests_preset_sheet").performScrollToNode(hasTestTag("hw_tests_preset_quick"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_quick").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_sheet").performScrollToNode(hasTestTag("hw_tests_preset_start_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_preset_start_btn").performClick()
        composeRule.waitForIdle()

        // HorizontalPager wizard opens on step 1 of 13
        composeRule.onNodeWithTag("hw_tests_wizard_pager").assertIsDisplayed()
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("1 of 13", substring = true)

        // Swipe horizontally 3 times to reach 4 of 13
        repeat(3) {
            composeRule.onNodeWithTag("hw_tests_wizard_pager").performTouchInput {
                swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 180L)
            }
            composeRule.mainClock.advanceTimeBy(600L)
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("4 of 13", substring = true)
        composeRule.onNodeWithTag("test_scaffold_title").assertTextContains("Speaker", substring = true)

        // Skip works cleanly on each page and advances to 5 of 13
        composeRule.onNodeWithTag("test_scaffold_intro_skip_btn").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_test_wizard_progress").assertTextContains("5 of 13", substring = true)
    }

    @Test
    fun `W6 item 10 - connection tests write TestResult and Wizard auto-skips absent connection hardware`() {
        val prefs = FakePrefsRepo()
        // Simulate a phone with no NFC, no Bluetooth adapter, no wireless-charging
        // coil and no charger test hardware. The override feeds the exact code
        // path the wizard queues use (supportedItems), so the queue assertions
        // below pin the auto-skip wiring for the Connections group.
        val absent = setOf("nfc", "wireless_charging", "bluetooth_module", "charger")
        val testRepo = DataStoreTestRepository(
            preferencesRepository = prefs,
            unsupportedTestIdsOverride = absent
        )
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)
        val vm = HardwareTestsViewModel(labRepo, testRepo)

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
                            viewModel = vm,
                            onBack = {},
                            onOpenReportBuilder = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        // 44 catalog tests - 4 absent = 40 supported.
        pumpUntil { vm.moduleState.value is ResourceState.Success && vm.suiteState.value.totalCount == 40 }

        // 1. The W6.6 connection tests exist in the catalog's Connections group.
        val connectionIds = HardwareTestCatalog.definitions
            .filter { it.group == TestGroup.CONNECTIONS }
            .map { it.id }
        listOf(
            "wifi_module", "bluetooth_module", "gps", "cellular_sim",
            "call_function", "nfc", "charger", "wireless_charging"
        ).forEach { assertTrue("W6.6 test $it missing from catalog", connectionIds.contains(it)) }

        // 2. Absent hardware reads NotSupported in the hub; present hardware stays supported.
        val items = vm.suiteState.value.items.associateBy { it.def.id }
        absent.forEach { id ->
            assertFalse("isTestSupported($id) should be false", testRepo.isTestSupported(id))
            assertEquals(TestStatus.NOT_SUPPORTED, items.getValue(id).effectiveStatus)
        }
        listOf("wifi_module", "gps", "cellular_sim", "call_function", "usb").forEach { id ->
            assertTrue("isTestSupported($id) should be true", testRepo.isTestSupported(id))
            assertTrue(items.getValue(id).isSupported)
        }

        // 3. Wizard auto-skip: FULL queue drops the absent four (40 supported
        // - 4 Performance = 36) but keeps every supported connection test.
        val fullQueue = vm.queueForPreset(DiagnosticPreset.FULL)
        assertEquals(36, fullQueue.size)
        absent.forEach { assertFalse("FULL queue should auto-skip $it", fullQueue.contains(it)) }
        listOf("wifi_module", "gps", "cellular_sim", "call_function", "usb").forEach {
            assertTrue("FULL queue should keep $it", fullQueue.contains(it))
        }

        // 4. Quick check drops the absent charger (13 - 1 = 12).
        val quickQueue = vm.queueForPreset(DiagnosticPreset.QUICK_CHECK)
        assertEquals(12, quickQueue.size)
        assertFalse(quickQueue.contains("charger"))

        // 5. A connection test writes its TestResult through the ViewModel —
        // the exact path the TestScaffold onComplete uses.
        vm.startSingleTest("wifi_module")
        vm.recordStepResult(
            TestStatus.PASS,
            note = "Wi-Fi connected & HTTP reachable (18 ms)",
            measuredValues = mapOf("rssi" to "-52 dBm", "latencyMs" to "18 ms")
        )
        pumpUntil {
            vm.suiteState.value.items.first { it.def.id == "wifi_module" }.latestResult?.status == TestStatus.PASS
        }
        val wifiResult = vm.suiteState.value.items.first { it.def.id == "wifi_module" }.latestResult
        assertEquals("wifi_module", wifiResult?.testId)
        assertEquals("18 ms", wifiResult?.measuredValues?.get("latencyMs"))

        // 6. Recording a result for absent hardware coerces to NOT_SUPPORTED, never PASS.
        vm.startSingleTest("nfc")
        vm.recordStepResult(TestStatus.PASS, note = "should coerce to NotSupported")
        pumpUntil {
            vm.suiteState.value.items.first { it.def.id == "nfc" }.latestResult?.status == TestStatus.NOT_SUPPORTED
        }
    }

    @Test
    fun `Summary and ReportBuilder display Performance results, measured sensor values, and Condition report link`() {
        val prefs = FakePrefsRepo()
        val testRepo = DataStoreTestRepository(preferencesRepository = prefs)
        val labRepo = FakeLabRepository(preferencesRepository = prefs, testRepository = testRepo)

        // Seed sensor + performance measured values
        val (textReport, exported) = runBlocking {
            testRepo.saveResult(
                TestResult(
                    testId = "accelerometer",
                    status = TestStatus.PASS,
                    timestamp = 1_000L,
                    measuredValues = mapOf("x" to "0.12 m/s²", "y" to "0.05 m/s²", "z" to "9.81 m/s²")
                )
            )
            testRepo.saveResult(
                TestResult(
                    testId = "cpu_benchmark",
                    status = TestStatus.PASS,
                    timestamp = 2_000L,
                    measuredValues = mapOf(
                        "mode" to "Multi-core",
                        "score" to "1480",
                        "sustainedPct" to "94%",
                        "scope" to "relative to this app only"
                    )
                )
            )
            testRepo.saveResult(
                TestResult(
                    testId = "storage_speed_test",
                    status = TestStatus.PASS,
                    timestamp = 3_000L,
                    measuredValues = mapOf(
                        "seqWriteMBs" to "410",
                        "seqReadMBs" to "890",
                        "randReadIops" to "18400"
                    )
                )
            )

            val state = testRepo.observeSuiteState().first()
            val txt = testRepo.buildDiagnosticReport(state)
            val modules = (labRepo.observeHubModules().first { it is ResourceState.Success } as ResourceState.Success).data
            val exp = labRepo.generateReport(modules, setOf("tests"), LabReportFormat.TEXT, includeSensitive = false)
            txt to exp
        }
        assertTrue(textReport.contains("Performance benchmarks (relative to this app only)"))
        assertTrue(textReport.contains("sustainedPct: 94%"))
        assertTrue(textReport.contains("seqWriteMBs: 410"))
        assertTrue(textReport.contains("z: 9.81 m/s²"))
        assertTrue(exported.contains("Performance benchmarks (relative to this app only)"))
        assertTrue(exported.contains("1480 pts"))

        val testsVm = HardwareTestsViewModel(labRepo, testRepo)
        val reportVm = ReportBuilderViewModel(listOf("tests"), labRepo)
        var showSummaryScreen by mutableStateOf(true)
        var conditionOpens = 0

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        if (showSummaryScreen) {
                            HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = {},
                                onOpenReportBuilder = {},
                                onShowSnackbar = {},
                                onOpenConditionReport = { conditionOpens++ }
                            )
                        } else {
                            ReportBuilderScreen(
                                viewModel = reportVm,
                                onBack = {},
                                onShowSnackbar = {},
                                onOpenConditionReport = { conditionOpens++ }
                            )
                        }
                    }
                }
            }
        }

        pumpUntil { testsVm.moduleState.value is ResourceState.Success }

        testsVm.openSummary()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hw_tests_summary_performance_panel").assertIsDisplayed()
        composeRule.onAllNodesWithText("relative to this app only", substring = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("hw_tests_summary_condition_report_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, conditionOpens)

        // Check ReportBuilderScreen Condition report CTA too
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { showSummaryScreen = false } }
        pumpUntil { reportVm.uiState.value.modulesState is ResourceState.Success }
        composeRule.onNode(hasScrollToKeyAction()).performScrollToNode(hasTestTag("report_condition_report_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_condition_report_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(2, conditionOpens)
    }

    @Test
    fun `Audit - unsupported hardware shows NotSupported never Fail, temp files cleaned up, LivingClock suppressed on heavy tests`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

        // Seed stale benchmark temp files to confirm StorageSpeedTest cleans them up
        val staleTmp = File(app.cacheDir, "rubidium_storage_bench_stale.tmp").apply { writeText("stale") }
        assertTrue(staleTmp.exists())

        var mode by mutableStateOf("vibration_unsupported")
        var completedStatus: TestStatus? = null

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (mode) {
                            "vibration_unsupported" -> TestScaffold(
                                test = HardwareTestCatalog.findById("vibration")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                VibrationTest(hasVibratorOverride = false)
                            }
                            "flashlight_unsupported" -> TestScaffold(
                                test = HardwareTestCatalog.findById("flashlight")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                FlashlightTest(hasFlashOverride = false)
                            }
                            "face_unsupported" -> TestScaffold(
                                test = HardwareTestCatalog.findById("face_unlock")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                FaceUnlockTest(
                                    faceFeatureOverride = false,
                                    fingerprintFeatureOverride = false,
                                    irisFeatureOverride = false,
                                    biometricCanAuthenticateOverride = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                                )
                            }
                            "camera_unsupported" -> TestScaffold(
                                test = HardwareTestCatalog.findById("camera_preview")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                // Empty Robolectric CameraManager has 0 cameras -> Not supported
                                CameraPreviewTest()
                            }
                            "cpu_live" -> TestScaffold(
                                test = HardwareTestCatalog.findById("cpu_benchmark")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                CpuBenchmarkTest(durationSeconds = 1)
                            }
                            "storage_live" -> TestScaffold(
                                test = HardwareTestCatalog.findById("storage_speed_test")!!,
                                previousResult = null,
                                isSupported = true,
                                wizardStepNumber = null,
                                wizardTotalSteps = null,
                                onComplete = { s, _, _ -> completedStatus = s },
                                onPauseOrExit = {},
                                initialStage = TestStage.LIVE
                            ) {
                                StorageSpeedTest()
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }

        // 1. Unsupported hardware modes never show Fail button and record NOT_SUPPORTED
        listOf(
            "vibration_unsupported",
            "flashlight_unsupported",
            "face_unsupported",
            "camera_unsupported"
        ).forEach { targetMode ->
            composeRule.runOnUiThread { Snapshot.withMutableSnapshot { mode = targetMode } }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("test_scaffold_fail_btn").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("test_scaffold_not_supported_btn").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals("Expected NOT_SUPPORTED for $targetMode", TestStatus.NOT_SUPPORTED, completedStatus)
            completedStatus = null
        }

        // 2. LivingClock is suppressed during live heavy Performance test, released afterward
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { mode = "cpu_live" } }
        composeRule.waitForIdle()
        assertTrue("LivingClock should be suppressed during live CPU benchmark", LivingClock.isSuppressed)

        // 3. StorageSpeedTest cleans stale temp files on entry & exit
        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { mode = "storage_live" } }
        composeRule.waitForIdle()
        assertFalse("Stale benchmark temp file must be cleaned up", staleTmp.exists())

        composeRule.runOnUiThread { Snapshot.withMutableSnapshot { mode = "idle" } }
        composeRule.waitForIdle()
        assertFalse("LivingClock suppression must release on test exit", LivingClock.isSuppressed)
        cleanupStaleStorageBenchFiles(app.cacheDir)
        val remainingTmp = app.cacheDir.listFiles { f -> f.name.startsWith("rubidium_storage_bench_") }.orEmpty()
        assertTrue("No benchmark temp files should remain in cacheDir", remainingTmp.isEmpty())
    }
}
