package com.shabab.rubidium

import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.DataStoreUsedCheckRepository
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.fake.FakeUsedPhoneRepository
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.BatteryVerdictTier
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ImeiCompareState
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckEngine
import com.shabab.rubidium.data.model.UsedCheckEngineInput
import com.shabab.rubidium.data.model.UsedCheckGrade
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import com.shabab.rubidium.ui.usedcheck.UsedCheckPhase
import com.shabab.rubidium.ui.usedcheck.UsedCheckScreen
import com.shabab.rubidium.ui.usedcheck.UsedCheckViewModel
import com.shabab.rubidium.ui.usedphone.ConditionReportExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class UsedCheckTest {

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
        assertTrue("Timed out waiting for condition in UsedCheckTest", predicate())
    }

    private fun createDeps(
        withImeiStore: Boolean = true
    ): TestDeps {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hwRepo = FakeHardwareRepository()
        val appRepo = FakeAppRepository()
        val usedPhoneRepo = FakeUsedPhoneRepository(
            context = context,
            hardwareRepository = hwRepo,
            appRepository = appRepo
        )
        val usedCheckRepo = DataStoreUsedCheckRepository(context = null)
        val testRepo = DataStoreTestRepository(context = null)
        val imeiStore = if (withImeiStore) ImeiStore(context) else null
        return TestDeps(
            context = context,
            hwRepo = hwRepo,
            appRepo = appRepo,
            usedPhoneRepo = usedPhoneRepo,
            usedCheckRepo = usedCheckRepo,
            testRepo = testRepo,
            imeiStore = imeiStore
        )
    }

    private data class TestDeps(
        val context: Context,
        val hwRepo: FakeHardwareRepository,
        val appRepo: FakeAppRepository,
        val usedPhoneRepo: FakeUsedPhoneRepository,
        val usedCheckRepo: DataStoreUsedCheckRepository,
        val testRepo: DataStoreTestRepository,
        val imeiStore: ImeiStore?
    ) {
        fun createViewModel(startInActiveStep: Boolean = false): UsedCheckViewModel =
            UsedCheckViewModel(
                usedCheckRepository = usedCheckRepo,
                testRepository = testRepo,
                usedPhoneRepository = usedPhoneRepo,
                hardwareRepository = hwRepo,
                deviceIdentityRepository = null,
                imeiStore = imeiStore,
                startInActiveStep = startInActiveStep
            )
    }

    @Test
    fun `start screen switches Buying and Selling modes opens What to bring and starts wizard`() {
        val deps = createDeps()
        val vm = deps.createViewModel()

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        pumpUntil { vm.uiState.value.steps.size == 9 }

        composeRule.onNodeWithTag("used_check_hero_numeral").assertTextContains("9", substring = true)
        composeRule.onNodeWithTag("used_check_hero_estimate").assertTextContains("9 steps · about 10 min", substring = true)

        // Open "What to bring" InfoSheet
        composeRule.onNodeWithTag("used_check_what_to_bring_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pre-inspection checklist").assertIsDisplayed()
        composeRule.onNodeWithText("white wall", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("info_sheet_close_btn").performClick()
        composeRule.waitForIdle()

        // Switch to Selling mode -> 7 steps
        composeRule.onNodeWithTag("used_check_mode_selling").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.persisted.mode == UsedCheckMode.SELLING }
        composeRule.onNodeWithTag("used_check_hero_numeral").assertTextContains("7", substring = true)
        composeRule.onNodeWithTag("used_check_hero_estimate").assertTextContains("7 steps · about 6 min", substring = true)

        // Switch back to Buying and start wizard
        composeRule.onNodeWithTag("used_check_mode_buying").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.persisted.mode == UsedCheckMode.BUYING }
        composeRule.onNodeWithTag("used_check_start_btn").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.phase == UsedCheckPhase.STEP }

        assertEquals("imei_locks", vm.uiState.value.activeStep.id)
        composeRule.onNodeWithTag("used_check_plate_title").assertTextContains("IMEI & Locks", substring = true)
    }

    @Test
    fun `step 1 masks IMEI compares box IMEI opens checkers sheet and updates buy_imei_match`() {
        val deps = createDeps()
        val testImei = "356938035643809"
        runBlocking { deps.imeiStore?.saveImeis(testImei, "") }
        val vm = deps.createViewModel(startInActiveStep = false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        pumpUntil { vm.uiState.value.savedImei1 == testImei }
        composeRule.onNodeWithTag("used_check_start_btn").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.phase == UsedCheckPhase.STEP }

        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_special_imei_locks")
        composeRule.waitForIdle()

        // Masked by default
        composeRule.onNodeWithTag("used_check_saved_imei_text").assertTextContains("••••", substring = true)

        // Reveal & re-hide via eye icon
        composeRule.onNodeWithTag("used_check_imei_reveal_btn").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.imeiRevealed }
        composeRule.onNodeWithTag("used_check_saved_imei_text").assertTextContains("3569 3803 5643 809", substring = true)
        composeRule.onNodeWithTag("used_check_imei_reveal_btn").performClick()
        pumpUntil { !vm.uiState.value.imeiRevealed }

        // Enter mismatching 15-digit box IMEI
        composeRule.onNodeWithTag("used_check_box_imei_input").performScrollTo().performTextInput("111111111111111")
        pumpUntil { vm.uiState.value.imeiCompareState == ImeiCompareState.MISMATCH }
        assertEquals(UsedCheckStatus.FAIL, vm.uiState.value.activeCheckStatuses["buy_imei_match"])
        composeRule.onNodeWithTag("used_check_imei_compare_result").assertTextContains("Mismatch", substring = true)

        // Clear and enter matching box IMEI
        composeRule.onNodeWithTag("used_check_box_imei_clear").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.persisted.boxImeiInput.isEmpty() }
        composeRule.onNodeWithTag("used_check_box_imei_input").performScrollTo().performTextInput(testImei)
        pumpUntil { vm.uiState.value.imeiCompareState == ImeiCompareState.MATCH }
        assertEquals(UsedCheckStatus.PASS, vm.uiState.value.activeCheckStatuses["buy_imei_match"])
        composeRule.onNodeWithTag("used_check_imei_compare_result").assertTextContains("Match", substring = true)

        // Open Online Checkers Sheet and add custom checker URL
        composeRule.onNodeWithTag("used_check_imei_online_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_imei_checkers_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("used_check_add_checker_input").performTextInput("imeipro.info")
        composeRule.onNodeWithTag("used_check_add_checker_btn").performClick()
        pumpUntil { vm.uiState.value.persisted.imeiCheckerUrls.contains("https://imeipro.info") }
    }

    @Test
    fun `step 2 attaches inspection photos cleanly with zero storage permissions in manifest`() {
        val deps = createDeps()
        val pm = deps.context.packageManager
        @Suppress("DEPRECATION")
        val pkgInfo = pm.getPackageInfo(deps.context.packageName, PackageManager.GET_PERMISSIONS)
        val requestedPerms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("READ_EXTERNAL_STORAGE is forbidden", requestedPerms.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse("READ_MEDIA_IMAGES is forbidden", requestedPerms.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse("READ_MEDIA_VIDEO is forbidden", requestedPerms.contains("android.permission.READ_MEDIA_VIDEO"))

        val vm = deps.createViewModel()
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        vm.selectStep(1) // Step 2: Body & Water
        pumpUntil { vm.uiState.value.activeStep.id == "body_water" }

        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_special_body_water")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_add_photo_btn").performScrollTo().assertIsDisplayed()

        vm.attachPhotoUri("content://media/picker/image_101")
        pumpUntil { vm.uiState.value.persisted.attachedPhotoUris.size == 1 }
        composeRule.onNodeWithTag("used_check_remove_photo_0").performScrollTo().performClick()
        pumpUntil { vm.uiState.value.persisted.attachedPhotoUris.isEmpty() }
    }

    @Test
    fun `battery verdict tiers linked TestScaffold execution and status updates work end to end`() {
        val goodVerdict = UsedCheckEngine.evaluateBatteryVerdict(89, 150)
        assertEquals(BatteryVerdictTier.GOOD, goodVerdict.tier)
        val fairVerdict = UsedCheckEngine.evaluateBatteryVerdict(82, 410)
        assertEquals(BatteryVerdictTier.FAIR, fairVerdict.tier)
        val replaceVerdict = UsedCheckEngine.evaluateBatteryVerdict(74, 720)
        assertEquals(BatteryVerdictTier.REPLACE_SOON, replaceVerdict.tier)
        // W10.4: the replaced-battery note is conditional — a 74% battery gets none.
        assertTrue(replaceVerdict.ageReplacementNote.isBlank())
        val noteVerdict = UsedCheckEngine.evaluateBatteryVerdict(99, 410)
        assertTrue(noteVerdict.ageReplacementNote.contains("100%"))
        // W10.4: no estimable health is never graded GOOD.
        val unknownVerdict = UsedCheckEngine.evaluateBatteryVerdict(null, null)
        assertEquals(BatteryVerdictTier.NEEDS_TEST, unknownVerdict.tier)

        val deps = createDeps()
        val vm = deps.createViewModel()
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }

        // Step 4: Battery
        vm.selectStep(3)
        pumpUntil { vm.uiState.value.activeStep.id == "battery" }
        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_special_battery")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_battery_verdict_pill").performScrollTo().assertIsDisplayed()
        // W10.4: the fake's 96% / 214 cycles get no replaced-battery note
        // (the note needs ≥98% health with >300 cycles or an old phone).
        composeRule.onNodeWithTag("used_check_battery_100_note").assertDoesNotExist()

        // Launch Charge test via TestScaffold -> complete with Pass
        composeRule.onNodeWithTag("used_check_charge_test_btn").performScrollTo().performClick()
        pumpUntil { vm.activeTestSession.value?.activeItem?.testId == "charger" }
        composeRule.onNodeWithTag("test_scaffold_start_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_scaffold_pass_btn").performClick()

        pumpUntil {
            vm.activeTestSession.value == null &&
                vm.uiState.value.activeCheckStatuses["charger"] == UsedCheckStatus.PASS
        }
        val chargerSuiteResult = vm.uiState.value.suiteState.items.firstOrNull { it.def.id == "charger" }?.latestResult
        assertEquals(TestStatus.PASS, chargerSuiteResult?.status)
    }

    @Test
    fun `buyer verdict computes Avoid on dealbreakers negotiation tips privacy IMEI opt-in and PDF PNG export`() {
        val deps = createDeps()
        val testImei = "356938035643809"
        runBlocking { deps.imeiStore?.saveImeis(testImei, "") }

        // Evaluate pure verdict logic for Grade A, B, C, Avoid
        val allBuyingIds = UsedCheckCatalog.buyingSteps.flatMap { it.items }.map { it.id }
        val allPassed = allBuyingIds.associateWith { UsedCheckStatus.PASS }
        val gradeA = UsedCheckEngine.evaluate(
            UsedCheckEngineInput(
                statuses = allPassed,
                boxImeiInput = testImei,
                savedImei1 = testImei,
                savedImei2 = "",
                batteryHealthPercent = 92,
                batteryCycles = 180,
                specMatched = true,
                specDifferences = 0
            )
        )
        assertEquals(UsedCheckGrade.A, gradeA.grade)
        assertTrue(gradeA.dealBreakers.isEmpty())

        // W10.4 points system: battery 82% alone is −8 (92 → still A),
        // so grade B needs a skipped check as well (82% + one skip = 87).
        val gradeB = UsedCheckEngine.evaluate(
            UsedCheckEngineInput(
                statuses = allPassed + ("charger" to UsedCheckStatus.SKIPPED),
                boxImeiInput = testImei,
                savedImei1 = testImei,
                savedImei2 = "",
                batteryHealthPercent = 82,
                batteryCycles = 430,
                specMatched = true,
                specDifferences = 0
            )
        )
        assertEquals(UsedCheckGrade.B, gradeB.grade)
        assertTrue(gradeB.negotiationPoints.any { it.contains("Battery 82%") })

        // Deal-breakers force AVOID
        runBlocking {
            deps.usedCheckRepo.setBoxImeiInput("999999999999999")
            deps.usedCheckRepo.setCheckStatus("buy_imei_match", UsedCheckStatus.FAIL, UsedCheckMode.BUYING)
            deps.usedCheckRepo.setCheckStatus("touch_drawing", UsedCheckStatus.FAIL, UsedCheckMode.BUYING)
            deps.usedCheckRepo.setCheckStatus("burn_in_check", UsedCheckStatus.FAIL, UsedCheckMode.BUYING)
            deps.usedCheckRepo.finishToVerdict()
        }

        val vm = deps.createViewModel()
        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = {},
                        onShowSnackbar = {}
                    )
                }
            }
        }
        vm.openVerdict()
        pumpUntil { vm.uiState.value.phase == UsedCheckPhase.VERDICT }

        composeRule.onNodeWithTag("used_check_verdict_grade").assertTextContains("Avoid", substring = true)
        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_dealbreakers")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_dealbreaker_0").performScrollTo().assertIsDisplayed()

        // Privacy default: IMEI excluded from buyer report unless opted in
        val docDefault = vm.uiState.value.buyerReportDocument
        assertFalse(docDefault.includeImei)
        val summaryMasked = ConditionReportExporter.buildBuyerPlainTextSummary(docDefault)
        assertFalse("Raw IMEI must not appear by default", summaryMasked.contains(testImei))

        // Export PDF and PNG cleanly (W10.4: the exporters are suspend — IO work).
        val pdfFile = runBlocking {
            ConditionReportExporter.saveBuyerReport(
                context = deps.context,
                document = docDefault,
                directory = File(deps.context.cacheDir, "buyer_pdf_test")
            )
        }.getOrThrow()
        assertTrue(pdfFile.exists() && pdfFile.length() > 100L)
        assertEquals("%PDF-", pdfFile.readBytes().take(5).toByteArray().toString(Charsets.US_ASCII))

        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_verdict_export")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_include_imei_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("used_check_verdict_format_image").performScrollTo().performClick()
        pumpUntil {
            vm.uiState.value.persisted.includeImeiInReport &&
                vm.uiState.value.persisted.exportFormat == ConditionExportFormat.IMAGE
        }
        val docOptIn = vm.uiState.value.buyerReportDocument
        val summaryOptIn = ConditionReportExporter.buildBuyerPlainTextSummary(docOptIn)
        assertTrue("Opted-in buyer report must include raw IMEI", summaryOptIn.contains(testImei))

        val pngFile = runBlocking {
            ConditionReportExporter.saveBuyerReport(
                context = deps.context,
                document = docOptIn,
                directory = File(deps.context.cacheDir, "buyer_png_test")
            )
        }.getOrThrow()
        assertTrue(pngFile.exists() && pngFile.length() > 100L)
        val pngMagic = pngFile.readBytes().take(4).map { it.toInt() and 0xFF }
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), pngMagic)

        // Run the full checkup launches remaining linked tests
        composeRule.onNodeWithTag("used_check_run_remaining_btn").performScrollTo().performClick()
        pumpUntil { vm.activeTestSession.value != null }
    }

    @Test
    fun `resume banner renders on Home and Tools screens while run is incomplete`() {
        val deps = createDeps()
        runBlocking {
            deps.usedCheckRepo.startOrResume(UsedCheckMode.BUYING)
            deps.usedCheckRepo.setCheckStatus("buy_imei_match", UsedCheckStatus.PASS, UsedCheckMode.BUYING)
            val summary = deps.usedCheckRepo.observeResumeSummary().first()
            assertNotNull(summary)
        }

        val nowVm = NowViewModel(
            systemRepository = FakeSystemRepository(),
            cleanRepository = FakeCleanRepository(),
            fileRepository = FakeFileRepository(),
            screenshotRepository = FakeScreenshotRepository(),
            usedCheckRepository = deps.usedCheckRepo
        )
        val toolsVm = ToolsViewModel(
            systemRepository = FakeSystemRepository(),
            cleanRepository = FakeCleanRepository(),
            fileRepository = FakeFileRepository(),
            screenshotRepository = FakeScreenshotRepository(),
            appRepository = deps.appRepo,
            hardwareRepository = deps.hwRepo,
            usedCheckRepository = deps.usedCheckRepo
        )

        var resumedFromNow = false
        var resumedFromTools = false
        var showTools by androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    if (!showTools) {
                        NowScreen(
                            viewModel = nowVm,
                            onOpenSettings = {},
                            onOpenDesignLab = {},
                            onOpenAllTools = {},
                            onNavigateTool = { if (it == "used-check-resume") resumedFromNow = true }
                        )
                    } else {
                        ToolsScreen(
                            viewModel = toolsVm,
                            onOpenSettings = {},
                            onNavigateTool = { if (it == "used-check-resume") resumedFromTools = true }
                        )
                    }
                }
            }
        }

        pumpUntil { nowVm.uiState.value.usedCheckResume != null }
        composeRule.onNode(lazyListMatcher).performScrollToNode(hasTestTag("now_used_check_resume_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("now_used_check_resume_btn").performScrollTo().performClick()
        assertTrue(resumedFromNow)

        composeRule.runOnUiThread { showTools = true }
        composeRule.waitForIdle()

        pumpUntil {
            val state = toolsVm.uiState.value
            state is ResourceState.Success && state.data.usedCheckResume != null
        }
        composeRule.onNode(lazyListMatcher).performScrollToNode(hasTestTag("tools_used_check_resume_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tools_used_check_resume_btn").performScrollTo().performClick()
        assertTrue(resumedFromTools)
    }

    @Test
    fun `used check screen renders without horizontal clipping at 360dp fontScale 1_5x across phases`() {
        val deps = createDeps()
        val vm = deps.createViewModel()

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
                        UsedCheckScreen(
                            viewModel = vm,
                            onBack = {},
                            onOpenSpecCheck = {},
                            onOpenConditionReport = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        val maxPx = with(composeRule.density) { 360.dp.toPx() }
        fun verifyPlateBounds() {
            val node = composeRule.onNodeWithTag("used_check_plate_title")
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("Plate title clipped at 360dp 1.5x: $bounds", bounds.right <= maxPx + 2f)
            assertTrue("Plate title zero size: $bounds", bounds.width > 0f && bounds.height > 0f)
        }

        pumpUntil { vm.uiState.value.steps.isNotEmpty() }
        verifyPlateBounds()

        vm.selectStep(0)
        pumpUntil { vm.uiState.value.phase == UsedCheckPhase.STEP }
        verifyPlateBounds()

        vm.openVerdict()
        pumpUntil { vm.uiState.value.phase == UsedCheckPhase.VERDICT }
        verifyPlateBounds()
    }

    @Test
    fun `selling mode exposes 7 steps quick check condition shortcut and export panel`() {
        val deps = createDeps()
        val vm = deps.createViewModel()
        var conditionOpened = false

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    UsedCheckScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSpecCheck = {},
                        onOpenConditionReport = { conditionOpened = true },
                        onShowSnackbar = {}
                    )
                }
            }
        }

        vm.selectMode(UsedCheckMode.SELLING)
        pumpUntil { vm.uiState.value.persisted.mode == UsedCheckMode.SELLING }
        assertEquals(7, vm.uiState.value.steps.size)

        // Step 3: Quick check (13 linked tests)
        vm.selectStep(2)
        pumpUntil { vm.uiState.value.activeStep.id == "sell_quick_check" }
        assertEquals(13, vm.uiState.value.activeStep.autoTestIds.size)
        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_intro_sell_quick_check")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_run_step_tests_btn").performScrollTo().performClick()
        pumpUntil { vm.activeTestSession.value?.totalSteps == 13 }
        vm.dismissTestSession()
        pumpUntil { vm.activeTestSession.value == null }

        // Step 5: Condition grade -> opens Condition Report
        vm.selectStep(4)
        pumpUntil { vm.uiState.value.activeStep.id == "sell_condition" }
        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_special_sell_condition")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_open_condition_btn").performScrollTo().performClick()
        assertTrue(conditionOpened)

        // Step 7: Export Condition report
        vm.selectStep(6)
        pumpUntil { vm.uiState.value.activeStep.id == "sell_export" }
        composeRule.onNode(lazyListMatcher).performScrollToKey("used_check_step_special_sell_export")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("used_check_sell_export_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("used_check_sell_save_btn").performScrollTo().assertIsDisplayed()
    }
}
