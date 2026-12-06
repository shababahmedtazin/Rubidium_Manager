package com.shabab.rubidium

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.DeviceInfoTab
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.ThemePackIds
import androidx.navigation.NavDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.shabab.rubidium.nav.AltimeterRoute
import com.shabab.rubidium.nav.AppAnalyzerRoute
import com.shabab.rubidium.nav.AppDetailRoute
import com.shabab.rubidium.nav.AppsRoute
import com.shabab.rubidium.nav.BackupRoute
import com.shabab.rubidium.nav.BatteryLogRoute
import com.shabab.rubidium.nav.BatteryRoute
import com.shabab.rubidium.nav.BubbleLevelRoute
import com.shabab.rubidium.nav.ChargerTesterRoute
import com.shabab.rubidium.nav.CleanRoute
import com.shabab.rubidium.nav.CompassRoute
import com.shabab.rubidium.nav.ConditionReportRoute
import com.shabab.rubidium.nav.CpuMonitorRoute
import com.shabab.rubidium.nav.CpuTimeInStateRoute
import com.shabab.rubidium.nav.DataUsageRoute
import com.shabab.rubidium.nav.DebloaterRoute
import com.shabab.rubidium.nav.DesignLabRoute
import com.shabab.rubidium.nav.DeviceInfoRoute
import com.shabab.rubidium.nav.DisplayRoute
import com.shabab.rubidium.nav.DisplayToolsRoute
import com.shabab.rubidium.nav.DumpsysRoute
import com.shabab.rubidium.nav.DuplicatesRoute
import com.shabab.rubidium.nav.FileBrowserRoute
import com.shabab.rubidium.nav.FilesRoute
import com.shabab.rubidium.nav.FreezerRoute
import com.shabab.rubidium.nav.LabModuleRoute
import com.shabab.rubidium.nav.LabRoute
import com.shabab.rubidium.nav.LogcatRoute
import com.shabab.rubidium.nav.LuxMeterRoute
import com.shabab.rubidium.nav.MagnetDetectorRoute
import com.shabab.rubidium.nav.NowRoute
import com.shabab.rubidium.nav.OnboardingRoute
import com.shabab.rubidium.nav.PerfRoute
import com.shabab.rubidium.nav.PermissionManagerRoute
import com.shabab.rubidium.nav.PermissionRationaleRoute
import com.shabab.rubidium.nav.PingSpeedTestRoute
import com.shabab.rubidium.nav.ReportRoute
import com.shabab.rubidium.nav.ScreenshotsRoute
import com.shabab.rubidium.nav.SensorDetailRoute
import com.shabab.rubidium.nav.SensorsRoute
import com.shabab.rubidium.nav.SettingsRoute
import com.shabab.rubidium.nav.SoundMeterRoute
import com.shabab.rubidium.nav.SpecCheckRoute
import com.shabab.rubidium.nav.TestsRoute
import com.shabab.rubidium.nav.ToolPlaceholderRoute
import com.shabab.rubidium.nav.ToolsRoute
import com.shabab.rubidium.nav.UsageRoute
import com.shabab.rubidium.nav.UsedCheckRoute
import com.shabab.rubidium.nav.WifiAnalyzerRoute
import com.shabab.rubidium.ui.apps.AppsEvent
import com.shabab.rubidium.ui.apps.AppsScreen
import com.shabab.rubidium.ui.apps.AppsViewModel
import com.shabab.rubidium.ui.apps.BackupEvent
import com.shabab.rubidium.ui.apps.BackupViewModel
import com.shabab.rubidium.ui.clean.CleanScreen
import com.shabab.rubidium.ui.clean.CleanViewModel
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.files.FilesScreen
import com.shabab.rubidium.ui.files.FilesViewModel
import com.shabab.rubidium.ui.lab.BatteryScreen
import com.shabab.rubidium.ui.lab.BatteryViewModel
import com.shabab.rubidium.ui.lab.DeviceInfoScreen
import com.shabab.rubidium.ui.lab.DeviceInfoViewModel
import com.shabab.rubidium.ui.lab.DisplayScreen
import com.shabab.rubidium.ui.lab.DisplayViewModel
import com.shabab.rubidium.ui.lab.SensorsScreen
import com.shabab.rubidium.ui.lab.SensorsViewModel
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import com.shabab.rubidium.ui.perf.PerfScreen
import com.shabab.rubidium.ui.perf.PerfViewModel
import com.shabab.rubidium.ui.screenshots.ScreenshotEvent
import com.shabab.rubidium.ui.screenshots.ScreenshotsViewModel
import com.shabab.rubidium.ui.settings.PermissionExplanationScreen
import com.shabab.rubidium.ui.settings.SettingsScreen
import com.shabab.rubidium.ui.settings.SettingsViewModel
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContractAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppDir(): File {
        val candidates = listOf(File("app"), File("."), File(".."))
        return candidates.firstOrNull { File(it, "src/main/java/com/shabab/rubidium").isDirectory }
            ?: error("Could not locate app/src/main/java from ${File(".").absolutePath}")
    }

    @Test
    fun `static audit confirms zero verticalScroll, offset, IntrinsicSize Max, and fake boost strings`() {
        val appDir = resolveAppDir()
        val sourceRoot = File(appDir, "src/main/java/com/shabab/rubidium")
        val kotlinFiles = sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected Kotlin source files under $sourceRoot", kotlinFiles.isNotEmpty())

        val offsetRegex = Regex("""\.(?:offset|absoluteOffset)\s*[\(\{]""")
        val verticalScrollRegex = Regex("""\.verticalScroll\s*\(""")
        val intrinsicMaxRegex = Regex("""IntrinsicSize\.Max""")
        val fakeBoostRegex = Regex("""(?i)\b(?:ram\s+clean|boost\s+ram|free\s+ram|memory\s+boost|speed\s+boost)\b""")

        kotlinFiles.forEach { file ->
            val content = file.readText()
            assertFalse("Forbidden offset() in ${file.name}", offsetRegex.containsMatchIn(content))
            assertFalse("Forbidden verticalScroll() in ${file.name}", verticalScrollRegex.containsMatchIn(content))
            assertFalse("Forbidden IntrinsicSize.Max in ${file.name}", intrinsicMaxRegex.containsMatchIn(content))
            assertFalse("Forbidden fake boost copy in ${file.name}", fakeBoostRegex.containsMatchIn(content))
        }

        val stringsXml = File(appDir, "src/main/res/values/strings.xml").readText()
        assertFalse("strings.xml must not contain fake boost copy", fakeBoostRegex.containsMatchIn(stringsXml))

        val backupRules = File(appDir, "src/main/res/xml/backup_rules.xml").readText()
        val dataRules = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(backupRules.contains("rubidium_vault"))
        assertTrue(backupRules.contains("rubidium_identity_prefs.xml"))
        assertTrue(dataRules.contains("rubidium_vault"))
        assertTrue(dataRules.contains("rubidium_identity_prefs.xml"))

        val realIdSource = File(sourceRoot, "data/RealDeviceIdentityRepository.kt").readText()
        assertFalse("RealDeviceIdentityRepository must never call Log.*", realIdSource.contains("Log."))
        assertFalse("RealDeviceIdentityRepository must never upload via HTTP", realIdSource.contains("HttpURLConnection"))
    }

    @Test
    fun `screens render cleanly at 360dp fontScale 1_5x and 600dp width without clipping or overlap`() {
        composeRule.mainClock.autoAdvance = false

        val sysRepo = FakeSystemRepository()
        val cleanRepo = FakeCleanRepository()
        val fileRepo = FakeFileRepository()
        val ssRepo = FakeScreenshotRepository()
        val appRepo = FakeAppRepository()
        val hwRepo = FakeHardwareRepository()
        val prefsRepo = InMemoryPreferencesRepo()

        val nowVm = NowViewModel(sysRepo, cleanRepo, fileRepo, ssRepo)
        val toolsVm = ToolsViewModel(sysRepo, cleanRepo, fileRepo, ssRepo, appRepo, hwRepo)
        val cleanVm = CleanViewModel(cleanRepo)
        val filesVm = FilesViewModel(fileRepo)
        val appsVm = AppsViewModel(appRepo)
        val perfVm = PerfViewModel(sysRepo)
        val batteryVm = BatteryViewModel(hwRepo)
        val sensorsVm = SensorsViewModel(hwRepo)
        val displayVm = DisplayViewModel(hwRepo)
        val devInfoVm = DeviceInfoViewModel(hwRepo)
        val settingsVm = SettingsViewModel(prefsRepo)

        var screenIdx by mutableStateOf(0)
        var boxWidthDp by mutableStateOf(360.dp)
        var fontScale by mutableStateOf(1.5f)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(
                packId = ThemePackIds.PAPER,
                appearanceMode = AppearanceMode.LIGHT,
                plateStyle = PlateStyle.PACK_DEFAULT
            ) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(boxWidthDp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (screenIdx) {
                            0 -> NowScreen(nowVm, {}, {}, {}, {})
                            1 -> ToolsScreen(toolsVm, {}, {})
                            2 -> CleanScreen(cleanVm, false, 0L, false, {}, {}, {}, {}, { _, _, _ -> })
                            3 -> FilesScreen(filesVm, { _, _ -> }, {})
                            4 -> AppsScreen(appsVm, false, {}, {}, {}, {}, {}, {}, { _, _, _ -> })
                            5 -> PerfScreen(perfVm, {}, {})
                            6 -> BatteryScreen(batteryVm, {}, {})
                            7 -> SensorsScreen(sensorsVm, {}, {}, {})
                            8 -> DisplayScreen(displayVm, {}, {})
                            9 -> DeviceInfoScreen(devInfoVm, {}, {})
                            10 -> SettingsScreen(settingsVm, {}, {}, {}, {})
                            else -> PermissionExplanationScreen(AppPermissionKind.USAGE_ACCESS.name, {}, {})
                        }
                    }
                }
            }
        }

        Thread.sleep(240L)
        composeRule.mainClock.advanceTimeBy(400L)

        val titleTags = listOf(
            "now_plate_title",
            "tools_plate_title",
            "clean_title",
            "files_title",
            "apps_top_title",
            "perf_title",
            "battery_title",
            "sensors_title",
            "display_title",
            "device_info_title",
            "settings_title",
            "perm_explain_title"
        )

        val configs = listOf(360.dp to 1.5f, 600.dp to 1.0f)
        configs.forEach { (w, fs) ->
            titleTags.forEachIndexed { idx, tag ->
                composeRule.runOnUiThread {
                    Snapshot.withMutableSnapshot {
                        boxWidthDp = w
                        fontScale = fs
                        screenIdx = idx
                    }
                }
                composeRule.mainClock.advanceTimeBy(300L)
                composeRule.waitForIdle()

                val node = composeRule.onNodeWithTag(tag)
                node.assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                val maxPx = with(composeRule.density) { w.toPx() }
                assertTrue("Title $tag clipped horizontally at $w fontScale=$fs: $bounds", bounds.right <= maxPx + 2f)
                assertTrue("Title $tag zero width/height at $w fontScale=$fs: $bounds", bounds.width > 0f && bounds.height > 0f)
            }
        }
    }

    @Test
    fun `undo timeout is 8 seconds and snackbar auto-dismisses or invokes callback`() = runTest {
        assertEquals(8_000L, UNDO_TIMEOUT_MS)

        // Case 1: Auto-dismisses after 8_000ms without invoking onAction
        val dismissHost = SnackbarHostState()
        var dismissedActionInvoked = false
        val job1 = launch {
            showTimedUndoSnackbar(
                hostState = dismissHost,
                message = "2 files moved to trash",
                actionLabel = "Undo",
                timeoutMs = UNDO_TIMEOUT_MS,
                onAction = { dismissedActionInvoked = true }
            )
        }
        advanceTimeBy(100L)
        assertNotNull("Snackbar should be visible immediately", dismissHost.currentSnackbarData)

        advanceTimeBy(7_800L)
        assertNotNull("Snackbar must remain visible before 8s elapses", dismissHost.currentSnackbarData)

        advanceTimeBy(200L)
        advanceUntilIdle()
        assertNull("Snackbar must dismiss at 8s", dismissHost.currentSnackbarData)
        assertFalse("Undo callback must not fire on timeout", dismissedActionInvoked)
        job1.join()

        // Case 2: Tapping Undo invokes callback before 8s expires
        val undoHost = SnackbarHostState()
        var undoInvoked = false
        val job2 = launch {
            showTimedUndoSnackbar(
                hostState = undoHost,
                message = "Item moved to trash",
                actionLabel = "Undo",
                timeoutMs = UNDO_TIMEOUT_MS,
                onAction = { undoInvoked = true }
            )
        }
        advanceTimeBy(500L)
        val activeData = undoHost.currentSnackbarData
        assertNotNull(activeData)
        activeData!!.performAction()
        advanceUntilIdle()
        assertTrue("Undo callback must execute when user taps Undo", undoInvoked)
        assertNull(undoHost.currentSnackbarData)
        job2.join()
    }

    @Test
    fun `destructive actions require explicit confirmation before mutating data`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            // 1. Backup delete confirmation
            val appRepo = FakeAppRepository()
            val backupVm = BackupViewModel(appRepo)
            val backupCollect = backgroundScope.launch(dispatcher) { backupVm.uiState.collect {} }
            val backupEvents = mutableListOf<BackupEvent>()
            val backupEvCollect = backgroundScope.launch(dispatcher) {
                backupVm.events.collect { backupEvents.add(it) }
            }
            val initialBackups = backupVm.uiState.value.backups
            assertTrue(initialBackups.isNotEmpty())
            val backupTarget = initialBackups.first()

            backupVm.requestDeleteBackup(backupTarget)
            assertEquals(backupTarget.id, backupVm.uiState.value.pendingDeleteBackup?.id)
            assertEquals(initialBackups.size, backupVm.uiState.value.backups.size)

            backupVm.confirmDeleteBackup()
            assertNull(backupVm.uiState.value.pendingDeleteBackup)
            assertEquals(initialBackups.size - 1, backupVm.uiState.value.backups.size)
            assertTrue(backupEvents.any { it is BackupEvent.ShowUndo })
            backupCollect.cancel()
            backupEvCollect.cancel()

            // 2. Screenshot single delete confirmation
            val ssRepo = FakeScreenshotRepository()
            val ssVm = ScreenshotsViewModel(ssRepo)
            val ssCollect = backgroundScope.launch(dispatcher) { ssVm.uiState.collect {} }
            val ssEvents = mutableListOf<ScreenshotEvent>()
            val ssEvCollect = backgroundScope.launch(dispatcher) {
                ssVm.events.collect { ssEvents.add(it) }
            }
            val initialShots = ssVm.uiState.value.allItems
            assertTrue(initialShots.isNotEmpty())
            val shotTarget = initialShots.first()

            ssVm.requestSingleDeleteFromViewer(shotTarget)
            assertEquals(shotTarget.id, ssVm.uiState.value.pendingSingleDelete?.id)
            assertEquals(initialShots.size, ssVm.uiState.value.allItems.size)

            ssVm.confirmSingleDeleteFromViewer()
            assertNull(ssVm.uiState.value.pendingSingleDelete)
            assertEquals(initialShots.size - 1, ssVm.uiState.value.allItems.size)
            assertTrue(ssEvents.any { it is ScreenshotEvent.ShowUndo })
            ssCollect.cancel()
            ssEvCollect.cancel()

            // 3. Smart suggestion with null targetToolId confirmation
            val cleanRepo = FakeCleanRepository()
            val cleanVm = CleanViewModel(cleanRepo)
            val cleanCollect = backgroundScope.launch(dispatcher) { cleanVm.uiState.collect {} }
            val directSuggestion = cleanVm.uiState.value.suggestions.first { it.targetToolId == null }

            cleanVm.triggerSuggestion(directSuggestion)
            assertEquals(directSuggestion.id, cleanVm.uiState.value.pendingSuggestionConfirm?.id)
            assertTrue(cleanVm.uiState.value.suggestions.any { it.id == directSuggestion.id })

            cleanVm.confirmPendingSuggestion()
            assertNull(cleanVm.uiState.value.pendingSuggestionConfirm)
            assertFalse(cleanVm.uiState.value.suggestions.any { it.id == directSuggestion.id })
            cleanCollect.cancel()

            // 4. App cache clearing confirmation
            val appsVm = AppsViewModel(appRepo)
            val appsCollect = backgroundScope.launch(dispatcher) { appsVm.uiState.collect {} }
            val appsEvents = mutableListOf<AppsEvent>()
            val appsEvCollect = backgroundScope.launch(dispatcher) {
                appsVm.events.collect { appsEvents.add(it) }
            }
            val cachedApp = ((appsVm.uiState.value.appsState as ResourceState.Success).data)
                .first { it.cacheSizeBytes > 0L }

            appsVm.requestClearCache(cachedApp.packageName)
            assertEquals(cachedApp.packageName, appsVm.uiState.value.pendingClearCachePackage)
            val stillCached = ((appsVm.uiState.value.appsState as ResourceState.Success).data)
                .first { it.packageName == cachedApp.packageName }
            assertEquals(cachedApp.cacheSizeBytes, stillCached.cacheSizeBytes)

            appsVm.confirmClearCache()
            assertNull(appsVm.uiState.value.pendingClearCachePackage)
            val afterClear = ((appsVm.uiState.value.appsState as ResourceState.Success).data)
                .first { it.packageName == cachedApp.packageName }
            assertEquals(0L, afterClear.cacheSizeBytes)
            assertTrue(appsEvents.any { it is AppsEvent.ShowMessage && it.message.contains("estimated", ignoreCase = true) })
            appsCollect.cancel()
            appsEvCollect.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `PermissionExplanationScreen displays rationale and invokes grant or deny callbacks`() {
        var grantedCount = 0
        var deniedCount = 0

        composeRule.setContent {
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                PermissionExplanationScreen(
                    targetKind = AppPermissionKind.USAGE_ACCESS.name,
                    onGrant = { grantedCount++ },
                    onDeny = { deniedCount++ }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("perm_explain_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_explain_title").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToKey("perm_actions")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("perm_explain_grant_btn").performScrollTo().performClick()
        assertEquals(1, grantedCount)
        assertEquals(0, deniedCount)

        composeRule.onNodeWithTag("perm_explain_deny_btn").performScrollTo().performClick()
        assertEquals(1, deniedCount)
    }

    @Test
    fun `RealDeviceIdentityRepository encrypts vault without plaintext leaks and DeviceInfoScreen masks IDs and auto-remasks`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val realRepo = RealDeviceIdentityRepository(context)
        val snapshot = runBlocking { realRepo.refreshSnapshot() }

        assertTrue(snapshot.modelHeadline.contains(Build.MODEL))
        assertTrue(snapshot.protectedIdentifiers.isNotEmpty())
        assertTrue(realRepo.isEncryptedAtRest())

        val vaultFile = File(context.filesDir, "rubidium_vault/identity.enc")
        assertTrue("Vault file must exist at ${vaultFile.absolutePath}", vaultFile.exists())
        val rawVaultText = vaultFile.readBytes().toString(Charsets.ISO_8859_1)
        snapshot.protectedIdentifiers.forEach { ident ->
            assertTrue("Masked identifier must contain bullets", ident.maskedValue.contains("••••"))
            assertFalse("Unmasked value leaked into ciphertext", rawVaultText.contains(ident.unmaskedValue))
        }

        composeRule.mainClock.autoAdvance = false

        val hwRepo = FakeHardwareRepository()
        val imeiStore = ImeiStore(context)
        val testImei = "356938035643809"
        runBlocking { imeiStore.saveImeis(testImei, "") }
        val devInfoVm = DeviceInfoViewModel(hwRepo, realRepo, imeiStore = imeiStore)
        var showScreen by mutableStateOf(true)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    if (showScreen) {
                        DeviceInfoScreen(
                            viewModel = devInfoVm,
                            onBack = {},
                            onShowSnackbar = {}
                        )
                    }
                }
            }
        }

        // Pump real IO + virtual Robolectric clock/looper until both repositories emit
        for (attempt in 0 until 30) {
            ShadowLooper.shadowMainLooper().idleFor(100L, TimeUnit.MILLISECONDS)
            Thread.sleep(30L)
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.waitForIdle()
            if (devInfoVm.uiState.value.realIdentity != null &&
                devInfoVm.uiState.value.infoState is ResourceState.Success &&
                devInfoVm.uiState.value.imeiData.imei1 == testImei
            ) {
                break
            }
        }
        assertNotNull("Expected realIdentity to load", devInfoVm.uiState.value.realIdentity)
        assertTrue(
            "Expected infoState Success, got ${devInfoVm.uiState.value.infoState}",
            devInfoVm.uiState.value.infoState is ResourceState.Success
        )

        val lazyListMatcher = SemanticsMatcher("hasScrollToIndex") {
            SemanticsActions.ScrollToIndex in it.config
        }

        // Scroll to Security panel inside About Device LazyColumn
        composeRule.onNode(lazyListMatcher).performScrollToKey("about_panel_security")
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()

        // Masked by default
        composeRule.onNodeWithTag("about_imei_1_row").performScrollTo()
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("about_imei_1_row").assertTextContains("••••", substring = true)

        // Reveal via explicit toggle
        composeRule.onNodeWithTag("about_imei_1_toggle").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_imei_1_row").performScrollTo()
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("about_imei_1_row").assertTextContains("3569 3803 5643 809", substring = true)

        // Exclude sensitive unmasked IDs from device export report by default
        val report = devInfoVm.buildAboutReport(includeImei = false)
        assertFalse("Report must not contain unmasked IMEI by default", report.contains(testImei))
        snapshot.protectedIdentifiers.forEach { ident ->
            assertFalse("Report must not contain unmasked ${ident.id}", report.contains(ident.unmaskedValue))
        }

        // Leave screen -> DisposableEffect must re-mask automatically
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { showScreen = false }
        }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        assertFalse("Leaving DeviceInfoScreen must re-mask sensitive identifiers", devInfoVm.uiState.value.revealSensitiveIdentifiers)
    }

    @Test
    fun `all Navigation Compose routes produce safe destination IDs below 0x00FFFFFF`() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = OnboardingRoute) {
                composable<OnboardingRoute> {}
                composable<NowRoute> {}
                composable<ToolsRoute> {}
                composable<FilesRoute> {}
                composable<CleanRoute> {}
                composable<AppsRoute> {}
                composable<SettingsRoute> {}
                composable<DesignLabRoute> {}
                composable<PerfRoute> {}
                composable<ToolPlaceholderRoute> {}
                composable<FileBrowserRoute> {}
                composable<DuplicatesRoute> {}
                composable<ScreenshotsRoute> {}
                composable<AppDetailRoute> {}
                composable<UsageRoute> {}
                composable<BackupRoute> {}
                composable<DeviceInfoRoute> {}
                composable<BatteryRoute> {}
                composable<SensorsRoute> {}
                composable<SensorDetailRoute> {}
                composable<DisplayRoute> {}
                composable<DisplayToolsRoute> {}
                composable<PermissionRationaleRoute> {}
                composable<LabRoute> {}
                composable<LabModuleRoute> {}
                composable<ReportRoute> {}
                composable<CpuMonitorRoute> {}
                composable<CpuTimeInStateRoute> {}
                composable<AppAnalyzerRoute> {}
                composable<TestsRoute> {}
                composable<SpecCheckRoute> {}
                composable<BatteryLogRoute> {}
                composable<DataUsageRoute> {}
                composable<ConditionReportRoute> {}
                composable<UsedCheckRoute> {}
                composable<ChargerTesterRoute> {}
                composable<SoundMeterRoute> {}
                composable<CompassRoute> {}
                composable<BubbleLevelRoute> {}
                composable<LuxMeterRoute> {}
                composable<MagnetDetectorRoute> {}
                composable<AltimeterRoute> {}
                composable<WifiAnalyzerRoute> {}
                composable<PingSpeedTestRoute> {}
                composable<FreezerRoute> {}
                composable<DebloaterRoute> {}
                composable<PermissionManagerRoute> {}
                composable<LogcatRoute> {}
                composable<DumpsysRoute> {}
            }
        }
        composeRule.waitForIdle()

        val destinations = mutableListOf<NavDestination>()
        navController.graph.forEach { destinations.add(it) }
        assertEquals(49, destinations.size)
        assertEquals(49, destinations.map { it.id }.toSet().size)
        destinations.forEach { dest ->
            assertTrue(
                "Route ${dest.route} generated positive resource-like id=0x${dest.id.toString(16)}",
                dest.id <= 0x00FFFFFF
            )
        }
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
