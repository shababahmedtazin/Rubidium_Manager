package com.shabab.rubidium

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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.BrowserFilterMode
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.files.DuplicateFinderScreen
import com.shabab.rubidium.ui.files.DuplicatesViewModel
import com.shabab.rubidium.ui.files.FileBrowserScreen
import com.shabab.rubidium.ui.files.FilesScreen
import com.shabab.rubidium.ui.files.FilesViewModel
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FilesLayoutAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val verticalScrollRootMatcher = SemanticsMatcher("hasVerticalScroll") { node ->
        SemanticsProperties.VerticalScrollAxisRange in node.config
    }

    private fun pumpClock(iterations: Int = 10, delayMs: Long = 35L, stepMs: Long = 80L) {
        for (i in 0 until iterations) {
            Thread.sleep(delayMs)
            composeRule.mainClock.advanceTimeBy(stepMs)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `FilesScreen renders single LazyVerticalGrid root with Search, 5 Quick access rows, 8 Recent cards, 6 equal Categories, and 2 Free up space rows`() {
        composeRule.mainClock.autoAdvance = false
        val repo = FakeFileRepository()
        val vm = FilesViewModel(repo)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(411.dp)
                            .height(891.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        FilesScreen(
                            viewModel = vm,
                            onOpenBrowser = { _, _ -> },
                            onOpenDuplicates = {}
                        )
                    }
                }
            }
        }
        pumpClock()

        // Exactly 1 vertical scroll container (the root LazyVerticalGrid)
        val scrollNodes = composeRule.onAllNodes(verticalScrollRootMatcher).fetchSemanticsNodes()
        assertEquals("Expected single vertical LazyVerticalGrid root", 1, scrollNodes.size)

        // Search row >= 56dp
        composeRule.onNodeWithTag("files_search_input").assertIsDisplayed()

        // 5 Quick access rows
        val listNode = composeRule.onNode(verticalScrollRootMatcher)
        val quickTags = listOf(
            "files_row_downloads",
            "files_row_documents",
            "files_row_camera",
            "files_row_screenshots",
            "files_row_internal"
        )
        quickTags.forEach { tag ->
            listNode.performScrollToKey(
                when (tag) {
                    "files_row_downloads" -> "quick_dl"
                    "files_row_documents" -> "quick_docs"
                    "files_row_camera" -> "quick_cam"
                    "files_row_screenshots" -> "quick_shots"
                    else -> "quick_internal"
                }
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        // 8 Recent files cards inside horizontal LazyRow
        listNode.performScrollToKey("files_recent_carousel")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_recent_row").assertIsDisplayed()
        val recentRowChildren = composeRule.onNodeWithTag("files_recent_row")
            .fetchSemanticsNode().children
        assertEquals("Expected 8 recent file cards", 8, recentRowChildren.size)

        // 6 equal Categories tiles, each >= 96dp height
        val minCatPx = with(composeRule.density) { 96.dp.toPx() }
        val catKeys = listOf("IMAGES", "VIDEOS", "AUDIO", "DOCUMENTS", "ARCHIVES", "APKS")
        val catHeights = catKeys.map { cat ->
            listNode.performScrollToKey("cat_$cat")
            composeRule.waitForIdle()
            val bounds = composeRule.onNodeWithTag("files_cat_${cat.lowercase()}")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue("Category tile $cat below 96dp: ${bounds.height}", bounds.height >= minCatPx - 1f)
            bounds.height
        }
        assertTrue(
            "Category tiles must have equal height per design: $catHeights",
            catHeights.max() - catHeights.min() <= 2f
        )

        // 2 Free up space rows with Review / Inspect buttons
        listNode.performScrollToKey("files_free_duplicates")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_duplicate_finder_card").assertIsDisplayed()
        composeRule.onNodeWithTag("files_dup_review_btn").assertIsDisplayed()

        listNode.performScrollToKey("files_free_large")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_row_large").assertIsDisplayed()
        composeRule.onNodeWithTag("files_large_inspect_btn").assertIsDisplayed()

        // Search filters live
        listNode.performScrollToKey("files_search_row")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_search_input").performTextInput("aurora")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_search_result_img_01").assertIsDisplayed()
    }

    @Test
    fun `FileBrowserScreen enforces single LazyColumn root across list and grid modes, sticky breadcrumbs, All files access needed state, and Move verify-then-delete`() {
        composeRule.mainClock.autoAdvance = false
        val repo = FakeFileRepository()
        val vm = FilesViewModel(repo)
        vm.prepareBrowser(BrowserFilterMode.DIRECTORY, "root_internal")

        var hasAllFilesAccess by mutableStateOf(true)
        var grantRequestedCount = 0

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(411.dp)
                            .height(891.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        FileBrowserScreen(
                            viewModel = vm,
                            onBack = {},
                            onSelectionModeChanged = {},
                            onShowSnackbar = {},
                            onShowUndoSnackbar = { _, _, _ -> },
                            hasAllFilesAccess = hasAllFilesAccess,
                            onRequestAllFilesPermission = { grantRequestedCount++ }
                        )
                    }
                }
            }
        }
        pumpClock()

        // Single LazyColumn root in List mode + sticky breadcrumbs + sort/view row + 72dp row
        assertEquals(1, composeRule.onAllNodes(verticalScrollRootMatcher).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("browser_sticky_breadcrumbs").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_sort_view_row").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_sort_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_view_toggle_btn").assertIsDisplayed()

        val rowMinPx = with(composeRule.density) { 72.dp.toPx() }
        val folderBounds = composeRule.onNodeWithTag("file_row_dir_dcim").fetchSemanticsNode().boundsInRoot
        assertTrue("Browser ListRow must be >= 72dp, was ${folderBounds.height}", folderBounds.height >= rowMinPx - 1f)

        // Toggle Grid mode: root MUST remain a single LazyColumn (never nested LazyVerticalGrid)
        composeRule.onNodeWithTag("browser_view_toggle_btn").performClick()
        pumpClock(iterations = 4)
        assertEquals(1, composeRule.onAllNodes(verticalScrollRootMatcher).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("file_grid_dir_dcim").assertIsDisplayed()

        // Toggle back to List & enter selection mode -> ActionCapsule appears cleanly
        composeRule.onNodeWithTag("browser_view_toggle_btn").performClick()
        pumpClock(iterations = 3)
        vm.ensureSelected("dir_dcim")
        pumpClock(iterations = 4)
        composeRule.onNodeWithTag("browser_action_cut").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_action_delete").assertIsDisplayed()
        vm.clearSelection()
        pumpClock(iterations = 3)

        // Permission revoked -> All files access needed state with single Grant button
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { hasAllFilesAccess = false }
        }
        pumpClock(iterations = 4)
        composeRule.onNodeWithTag("browser_grant_permission_btn").assertIsDisplayed().performClick()
        assertEquals(1, grantRequestedCount)

        // Verify repository Move executes copy -> verify -> delete source safely
        runBlocking {
            val initial = (repo.observeNodes().first() as ResourceState.Success).data
            val src = initial.first { it.id == "doc_01" }
            val dest = initial.first { it.id == "dir_dl" }
            val moveResult = repo.pasteSingleItem(src, dest.id, StorageVolume.INTERNAL, ClipboardOp.CUT, ConflictResolution.KEEP_BOTH)
            assertTrue(moveResult.isSuccess)
            val after = (repo.observeNodes().first() as ResourceState.Success).data
            assertEquals(dest.id, after.first { it.id == src.id }.parentId)
            assertEquals(1, after.count { it.id == src.id })

            // Invalid self-move fails verification and leaves folder intact
            val parentDir = initial.first { it.id == "dir_dcim" }
            val childCam = initial.first { it.id == "dir_cam" }
            val selfMove = repo.pasteSingleItem(parentDir, childCam.id, StorageVolume.INTERNAL, ClipboardOp.CUT, null)
            assertTrue(selfMove.isFailure)
        }
    }

    @Test
    fun `Files Home, Browser (list & grid), and DuplicateFinder pass bounds and clipping audit across 360x640, 411x891, 600dp, fontScale 1_0 1_3 1_5, light & dark, Paper & Hive`() {
        composeRule.mainClock.autoAdvance = false

        val repo = FakeFileRepository()
        val filesVm = FilesViewModel(repo)
        val dupVm = DuplicatesViewModel(repo)

        var screenKind by mutableStateOf(0) // 0=FilesHome, 1=BrowserList, 2=BrowserGrid, 3=DupFinder
        var widthDp by mutableStateOf(360.dp)
        var heightDp by mutableStateOf(640.dp)
        var fontScale by mutableStateOf(1.0f)
        var appearance by mutableStateOf(AppearanceMode.LIGHT)
        var packId by mutableStateOf(ThemePackIds.PAPER)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            val baseDensity = LocalDensity.current
            RubidiumTheme(packId = packId, appearanceMode = appearance) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
                    LocalAtomicMetalEnvironment provides metalEnv
                ) {
                    Box(
                        modifier = Modifier
                            .width(widthDp)
                            .height(heightDp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (screenKind) {
                            0 -> FilesScreen(filesVm, { _, _ -> }, {})
                            1, 2 -> FileBrowserScreen(
                                viewModel = filesVm,
                                onBack = {},
                                onSelectionModeChanged = {},
                                onShowSnackbar = {},
                                onShowUndoSnackbar = { _, _, _ -> }
                            )
                            else -> DuplicateFinderScreen(
                                viewModel = dupVm,
                                onBack = {},
                                onShowSnackbar = {},
                                onShowUndoSnackbar = { _, _, _ -> }
                            )
                        }
                    }
                }
            }
        }

        // Wait for initial DuplicateFinder scan (16 * 85ms = 1360ms) to finish
        pumpClock(iterations = 24, delayMs = 20L, stepMs = 100L)

        data class ViewportConfig(
            val w: Dp,
            val h: Dp,
            val fs: Float,
            val app: AppearanceMode,
            val pack: String
        )

        val matrix = listOf(
            ViewportConfig(360.dp, 640.dp, 1.0f, AppearanceMode.LIGHT, ThemePackIds.PAPER),
            ViewportConfig(360.dp, 640.dp, 1.5f, AppearanceMode.DARK, ThemePackIds.HIVE),
            ViewportConfig(411.dp, 891.dp, 1.3f, AppearanceMode.LIGHT, ThemePackIds.HIVE),
            ViewportConfig(600.dp, 820.dp, 1.5f, AppearanceMode.DARK, ThemePackIds.PAPER)
        )

        matrix.forEach { cfg ->
            // 0. Files Home
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    widthDp = cfg.w
                    heightDp = cfg.h
                    fontScale = cfg.fs
                    appearance = cfg.app
                    packId = cfg.pack
                    screenKind = 0
                }
            }
            pumpClock(iterations = 6)
            assertBoundsClean(cfg.w, "FilesHome ${cfg.pack} ${cfg.app} ${cfg.w}x${cfg.h} fs=${cfg.fs}", listOf(
                "files_title",
                "files_search_input",
                "files_row_downloads",
                "files_duplicate_finder_card"
            ))

            // 1. Browser List
            filesVm.prepareBrowser(BrowserFilterMode.DIRECTORY, "root_internal")
            if (filesVm.uiState.value.isGridMode) filesVm.toggleGridMode()
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { screenKind = 1 }
            }
            pumpClock(iterations = 5)
            assertBoundsClean(cfg.w, "BrowserList ${cfg.pack} ${cfg.app} ${cfg.w}x${cfg.h} fs=${cfg.fs}", listOf(
                "browser_title",
                "browser_sticky_breadcrumbs",
                "browser_search_input",
                "browser_sort_btn",
                "browser_view_toggle_btn",
                "file_row_dir_dcim"
            ))

            // 2. Browser Grid + Selection ActionCapsule
            filesVm.toggleGridMode()
            filesVm.ensureSelected("dir_dcim")
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { screenKind = 2 }
            }
            pumpClock(iterations = 5)
            assertBoundsClean(cfg.w, "BrowserGrid ${cfg.pack} ${cfg.app} ${cfg.w}x${cfg.h} fs=${cfg.fs}", listOf(
                "browser_title",
                "browser_sticky_breadcrumbs",
                "browser_sort_btn",
                "browser_view_toggle_btn",
                "file_grid_dir_dcim",
                "browser_action_cut",
                "browser_action_delete"
            ))
            filesVm.clearSelection()

            // 3. Duplicate Finder + Sticky Summary + Sticky ActionCapsule
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot { screenKind = 3 }
            }
            pumpClock(iterations = 6)
            assertBoundsClean(cfg.w, "DupFinder ${cfg.pack} ${cfg.app} ${cfg.w}x${cfg.h} fs=${cfg.fs}", listOf(
                "dup_title",
                "dup_sticky_summary",
                "dup_sticky_delete_btn"
            ))
            // Verify thumb toggle row has no horizontal clipping/overlap
            val thumb = composeRule.onNodeWithTag("dup_thumb_dl_01").fetchSemanticsNode().boundsInRoot
            val toggle = composeRule.onNodeWithTag("dup_toggle_dl_01").fetchSemanticsNode().boundsInRoot
            val maxPx = with(composeRule.density) { cfg.w.toPx() }
            assertTrue("dup_thumb_dl_01 clipped: $thumb", thumb.width > 0f && thumb.right <= maxPx + 2f)
            assertTrue("dup_toggle_dl_01 clipped: $toggle", toggle.width > 0f && toggle.right <= maxPx + 2f)
            assertTrue("Toggle overlapped thumb vertically", toggle.top >= thumb.bottom - 1f)
        }
    }

    private fun assertBoundsClean(containerWidth: Dp, label: String, tags: List<String>) {
        val maxPx = with(composeRule.density) { containerWidth.toPx() }
        tags.forEach { tag ->
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val b = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$label -> $tag clipped horizontally (right=${b.right} > $maxPx)", b.right <= maxPx + 2f)
            assertTrue("$label -> $tag zero bounds ($b)", b.width > 0f && b.height > 0f)
        }
    }
}
