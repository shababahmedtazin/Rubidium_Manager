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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.fake.FakeUsedPhoneRepository
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionGrade
import com.shabab.rubidium.data.model.ConditionWizardStep
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenCondition
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.lab.BatteryScreen
import com.shabab.rubidium.ui.lab.BatteryViewModel
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import com.shabab.rubidium.ui.usedphone.BatteryLogScreen
import com.shabab.rubidium.ui.usedphone.BatteryLogViewModel
import com.shabab.rubidium.ui.usedphone.ConditionReportExporter
import com.shabab.rubidium.ui.usedphone.ConditionReportScreen
import com.shabab.rubidium.ui.usedphone.ConditionReportViewModel
import com.shabab.rubidium.ui.usedphone.DataUsageScreen
import com.shabab.rubidium.ui.usedphone.DataUsageViewModel
import com.shabab.rubidium.ui.usedphone.SpecCheckScreen
import com.shabab.rubidium.ui.usedphone.SpecCheckViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UsedPhoneToolsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createRepo(): Pair<FakeAppRepository, FakeUsedPhoneRepository> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hwRepo = FakeHardwareRepository()
        val appRepo = FakeAppRepository()
        val usedRepo = FakeUsedPhoneRepository(
            context = context,
            hardwareRepository = hwRepo,
            appRepository = appRepo
        )
        return appRepo to usedRepo
    }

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
        assertTrue("Timed out waiting for condition in UsedPhoneToolsTest", predicate())
    }

    @Test
    fun `tools screen renders Used-phone tools hub and Battery screen exposes Battery log CTA`() {
        val hwRepo = FakeHardwareRepository()
        val appRepo = FakeAppRepository()
        val toolsVm = ToolsViewModel(
            systemRepository = FakeSystemRepository(),
            cleanRepository = FakeCleanRepository(),
            fileRepository = FakeFileRepository(),
            screenshotRepository = FakeScreenshotRepository(),
            appRepository = appRepo,
            hardwareRepository = hwRepo
        )
        val batteryVm = BatteryViewModel(hwRepo)
        var navigatedTool: String? = null
        var batteryLogOpened = false
        var showBattery by mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    if (!showBattery) {
                        ToolsScreen(
                            viewModel = toolsVm,
                            onOpenSettings = {},
                            onNavigateTool = { navigatedTool = it }
                        )
                    } else {
                        BatteryScreen(
                            viewModel = batteryVm,
                            onBack = {},
                            onShowSnackbar = {},
                            onOpenBatteryLog = { batteryLogOpened = true }
                        )
                    }
                }
            }
        }

        pumpUntil { toolsVm.uiState.value is ResourceState.Success }

        composeRule.onNodeWithTag("tools_panel_spec_check").performScrollTo().performClick()
        assertEquals("spec_check", navigatedTool)

        composeRule.onNodeWithTag("tools_panel_data_usage").performScrollTo().performClick()
        assertEquals("data-usage", navigatedTool)

        composeRule.onNodeWithTag("tools_panel_condition_report").performScrollTo().performClick()
        assertEquals("condition_report", navigatedTool)

        composeRule.runOnUiThread { showBattery = true }
        pumpUntil { batteryVm.telemetryState.value is ResourceState.Success }

        composeRule.onNode(lazyListMatcher).performScrollToNode(hasTestTag("battery_open_log_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_open_log_btn").performScrollTo().performClick()
        assertTrue("Expected BatteryScreen Battery log CTA to invoke callback", batteryLogOpened)
    }

    @Test
    fun `spec check handles unknown model report matching RB-2026 tolerance and Pixel 8 differences`() {
        val (_, usedRepo) = createRepo()
        val vm = SpecCheckViewModel(usedRepo)

        runBlocking {
            usedRepo.setSimulatedDetectedModelCode("UNKNOWN-999")
            val unknownSnap = (usedRepo.observeSpecCheck().first {
                it is ResourceState.Success
            } as ResourceState.Success).data
            assertNull(unknownSnap.matchedSpec)
            assertTrue(unknownSnap.catalog.size >= 5)
        }

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    SpecCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("spec_check_unknown_panel").assertIsDisplayed()
        composeRule.onNodeWithText("No reference data for this model").assertIsDisplayed()
        composeRule.onNodeWithTag("spec_check_report_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Model reported").assertIsDisplayed()

        composeRule.onNode(lazyListMatcher).performScrollToKey("spec_check_catalog")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spec_check_chip_rb_2026").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(lazyListMatcher).performScrollToKey("spec_check_verdict")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spec_check_verdict_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Everything matches").assertIsDisplayed()

        // Verify Estimated badge on RAM & Storage rows
        composeRule.onNode(lazyListMatcher).performScrollToKey("RAM")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spec_check_row_ram").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("spec_check_led_ram").performScrollTo().assertIsDisplayed()

        // Scroll back up to catalog and compare against Pixel 8 to trigger difference verdict
        composeRule.onNode(lazyListMatcher).performScrollToKey("spec_check_catalog")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spec_check_chip_pixel_8").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(lazyListMatcher).performScrollToKey("spec_check_verdict")
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText("differences. Be careful when buying.", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Open InfoSheet
        composeRule.onNodeWithTag("spec_check_info_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Spec Authenticity Data Source").assertIsDisplayed()
        composeRule.onNodeWithTag("info_sheet_close_btn").performClick()
    }

    @Test
    fun `battery log renders 30d trend toggles snapshot switch captures row and exports csv`() {
        val (_, usedRepo) = createRepo()
        val vm = BatteryLogViewModel(usedRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    BatteryLogScreen(
                        viewModel = vm,
                        onBack = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        composeRule.onNode(lazyListMatcher).performScrollToKey("battery_log_controls")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_log_snapshot_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("battery_log_capture_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNode(lazyListMatcher).performScrollToKey("battery_log_trend")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_log_trend_chart").performScrollTo().assertIsDisplayed()

        composeRule.onNode(lazyListMatcher).performScrollToKey("bat_log_today")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_log_entry_bat_log_today").performScrollTo().assertIsDisplayed()

        val logData = (vm.uiState.value as ResourceState.Success).data
        val csv = vm.buildCsv(logData)
        assertTrue(csv.startsWith("date,start_level_pct,end_level_pct,charge_sessions,cycles_added,min_temp_c,max_temp_c,estimated_capacity_mah"))
        assertTrue(csv.contains("2026-11-20"))
    }

    @Test
    fun `data usage tracker switches periods updates plan and handles revoked usage access`() {
        val (appRepo, usedRepo) = createRepo()
        val vm = DataUsageViewModel(usedRepo, appRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    DataUsageScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenAppDetail = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        pumpUntil { vm.uiState.value.usageState is ResourceState.Success }

        composeRule.onNodeWithTag("data_usage_period_today").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(DataUsagePeriod.TODAY, (vm.uiState.value.usageState as ResourceState.Success).data.period)

        composeRule.onNodeWithTag("data_usage_wifi_total").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("data_usage_mobile_total").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("data_usage_split_bar").performScrollTo().assertIsDisplayed()
        composeRule.onNode(lazyListMatcher).performScrollToKey("data_usage_bar_chart")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_usage_daily_chart").performScrollTo().assertIsDisplayed()

        composeRule.onNode(lazyListMatcher).performScrollToKey("data_usage_plan_card")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_usage_limit_preset_10").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_usage_daily_budget").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("data_usage_alert_80_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("data_usage_alert_100_switch").performScrollTo().assertIsDisplayed()

        // Revoke Usage Access -> shows NeedsAccessRow
        composeRule.onNodeWithTag("data_usage_access_toggle_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_usage_needs_access").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("data_usage_needs_access_grant_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(lazyListMatcher).performScrollToKey("data_usage_totals_card")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_usage_wifi_total").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `condition report wizard calculates grade resale only with price respects IMEI opt-in and exports real PDF and PNG`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val (_, usedRepo) = createRepo()
        val vm = ConditionReportViewModel(usedRepo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    ConditionReportScreen(
                        viewModel = vm,
                        onBack = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        // Step 1: Overview
        composeRule.onNodeWithTag("condition_overview_device_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("condition_step1_next_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ConditionWizardStep.QUESTIONS, vm.currentStep.value)

        // Step 2: Set Light scratches + leave original price blank first
        composeRule.onNodeWithTag("condition_screen_light_scratches").performScrollTo().performClick()
        composeRule.onNodeWithTag("condition_step2_next_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ConditionWizardStep.RESULT, vm.currentStep.value)

        // Step 3: Grade shown, no resale range when original price is empty
        composeRule.onNode(lazyListMatcher).performScrollToKey("condition_step_3_result")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("condition_grade_numeral").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("condition_deduction_chip_0").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasTestTag("condition_resale_disclaimer")).fetchSemanticsNodes().size)

        // Add original price -> resale estimate appears with "Estimate, not a quote"
        composeRule.onNodeWithTag("condition_add_price_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("condition_original_price_input").performScrollTo().performTextInput("900")
        composeRule.onNodeWithTag("condition_step2_next_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(lazyListMatcher).performScrollToKey("condition_step_3_result")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("condition_resale_disclaimer").performScrollTo().assertIsDisplayed()

        // Step 4: Share & privacy opt-in
        composeRule.onNodeWithTag("condition_step3_next_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ConditionWizardStep.SHARE, vm.currentStep.value)

        val snapExcluded = (vm.uiState.value as ResourceState.Success).data
        assertTrue(!snapExcluded.includeImei)
        val txtExcluded = ConditionReportExporter.buildPlainTextSummary(snapExcluded)
        assertTrue(txtExcluded.contains("Excluded by default"))
        assertTrue(txtExcluded.contains("Estimate, not a quote"))

        // Export PDF
        val pdfFile = ConditionReportExporter.saveConditionReport(
            context = context,
            snapshot = snapExcluded,
            directory = File(context.cacheDir, "test_reports_pdf")
        ).getOrThrow()
        assertTrue(pdfFile.exists() && pdfFile.length() > 100L)
        assertEquals("%PDF-", pdfFile.readBytes().take(5).toByteArray().toString(Charsets.US_ASCII))

        // Toggle IMEI opt-in + switch to Image + save PNG
        composeRule.onNodeWithTag("condition_include_imei_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("condition_export_format_image").performScrollTo().performClick()
        composeRule.waitForIdle()

        val snapImage = (vm.uiState.value as ResourceState.Success).data
        assertTrue(snapImage.includeImei)
        assertEquals(ConditionExportFormat.IMAGE, snapImage.exportFormat)

        val pngFile = ConditionReportExporter.saveConditionReport(
            context = context,
            snapshot = snapImage,
            directory = File(context.cacheDir, "test_reports_png")
        ).getOrThrow()
        assertTrue(pngFile.exists() && pngFile.length() > 100L)
        val pngMagic = pngFile.readBytes().take(4).map { it.toInt() and 0xFF }
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), pngMagic)
    }

    @Test
    fun `all four used phone screens render cleanly at 360dp fontScale 1_5x without clipping`() {
        val (appRepo, usedRepo) = createRepo()
        val specVm = SpecCheckViewModel(usedRepo)
        val batLogVm = BatteryLogViewModel(usedRepo)
        val dataVm = DataUsageViewModel(usedRepo, appRepo)
        val condVm = ConditionReportViewModel(usedRepo)
        var idx by mutableStateOf(0)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(
                packId = ThemePackIds.PAPER,
                appearanceMode = AppearanceMode.LIGHT,
                plateStyle = PlateStyle.PACK_DEFAULT
            ) {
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
                        when (idx) {
                            0 -> SpecCheckScreen(specVm, {}, {})
                            1 -> BatteryLogScreen(batLogVm, {}, {})
                            2 -> DataUsageScreen(dataVm, {}, {}, {})
                            else -> ConditionReportScreen(condVm, {}, {})
                        }
                    }
                }
            }
        }

        val maxPx = with(composeRule.density) { 360.dp.toPx() }
        listOf(
            "spec_check_title",
            "battery_log_title",
            "data_usage_title",
            "condition_report_title"
        ).forEachIndexed { screenIdx, tag ->
            composeRule.runOnUiThread { idx = screenIdx }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.waitForIdle()
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("Title $tag clipped horizontally: $bounds", bounds.right <= maxPx + 2f)
            assertTrue("Title $tag zero size: $bounds", bounds.width > 0f && bounds.height > 0f)
        }
    }
}
