package com.shabab.rubidium

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.components.FloatingDockBar
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.tokens.resolveThemePackTokens
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import com.shabab.rubidium.ui.files.FilesScreen
import com.shabab.rubidium.ui.files.FilesViewModel
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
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
class DockConsistencyAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun advanceAndSettle(steps: Int = 25, stepMs: Long = 24L) {
        repeat(steps) {
            composeRule.mainClock.advanceTimeBy(stepMs)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `dock keeps 72dp height, 4 equal-width slots, outside SearchOrb, visible labels, and fixed 64x32 sliding pill across every tab`() {
        composeRule.mainClock.autoAdvance = false

        var selectedSection by mutableStateOf(RubidiumSection.NOW)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(411.dp)
                            .height(200.dp)
                            .background(RubidiumTheme.colors.paper),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        FloatingDockBar(
                            selectedSection = selectedSection,
                            visible = true,
                            selectionCount = 0,
                            onSelectSection = { selectedSection = it },
                            onLongPressSection = {},
                            onSearchOrbClick = {},
                            onClearSelection = {},
                            onSelectionAction = {},
                            modifier = Modifier.testTag("floating_dock_wrapper")
                        )
                    }
                }
            }
        }
        advanceAndSettle()

        val expectedHeightPx = with(composeRule.density) { 72.dp.toPx() }
        val expectedPillWPx = with(composeRule.density) { 64.dp.toPx() }
        val expectedPillHPx = with(composeRule.density) { 32.dp.toPx() }

        val slots = listOf("now", "tools", "files", "apps")
        val slotTags = slots.map { "dock_slot_$it" }

        // Capture initial equal-width slot bounds + SearchOrb outside them
        val initialSlotBounds = slotTags.map { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val slotWidths = initialSlotBounds.map { it.width }
        assertTrue(
            "Expected equal slot widths across 4 tabs, got $slotWidths",
            slotWidths.max() - slotWidths.min() <= 1.5f
        )
        initialSlotBounds.forEach { b ->
            assertEquals("Each dock slot must match 72dp fixed height", expectedHeightPx, b.height, 1.5f)
        }

        val orbBounds = composeRule.onNodeWithTag("dock_search_orb")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "SearchOrb must sit strictly outside the 4 slots (orb.left=${orbBounds.left}, lastSlot.right=${initialSlotBounds.last().right})",
            orbBounds.left > initialSlotBounds.last().right
        )

        // All 4 labels are always visible under their icons
        listOf("Now", "Tools", "Files", "Apps").forEach { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }

        // Select every tab 0..3 and assert fixed slot geometry + fixed 64x32 centered pill
        RubidiumSection.entries.forEachIndexed { targetIdx, section ->
            composeRule.onNodeWithTag("dock_slot_${section.id}").performClick()
            advanceAndSettle()

            assertEquals(section, selectedSection)
            composeRule.onNodeWithTag("dock_slot_${section.id}").assertIsSelected()
            RubidiumSection.entries.filter { it != section }.forEach { other ->
                composeRule.onNodeWithTag("dock_slot_${other.id}").assertIsNotSelected()
            }

            // Slots must never resize or shift horizontally when switching tabs
            slotTags.forEachIndexed { idx, tag ->
                val currentBounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                assertEquals("Slot $tag left shifted on tab $section", initialSlotBounds[idx].left, currentBounds.left, 1.0f)
                assertEquals("Slot $tag width changed on tab $section", initialSlotBounds[idx].width, currentBounds.width, 1.0f)
                assertEquals("Slot $tag height changed on tab $section", expectedHeightPx, currentBounds.height, 1.0f)
            }

            // One indicator pill: fixed 64x32dp centered on the selected slot
            val pillBounds = composeRule.onNodeWithTag("dock_selected_pill")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertEquals("Pill width must remain 64dp on $section", expectedPillWPx, pillBounds.width, 1.5f)
            assertEquals("Pill height must remain 32dp on $section", expectedPillHPx, pillBounds.height, 1.5f)

            val slotCenterX = (initialSlotBounds[targetIdx].left + initialSlotBounds[targetIdx].right) * 0.5f
            val pillCenterX = (pillBounds.left + pillBounds.right) * 0.5f
            assertEquals("Pill must be centered on slot $section", slotCenterX, pillCenterX, 2.0f)
        }
    }

    @Test
    fun `rapid taps retarget indicator without jumping and reducedMotion snaps immediately`() {
        composeRule.mainClock.autoAdvance = false

        var selectedSection by mutableStateOf(RubidiumSection.NOW)
        var reducedMotion by mutableStateOf(false)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(
                packId = ThemePackIds.PAPER,
                appearanceMode = AppearanceMode.LIGHT,
                userReducedMotion = reducedMotion
            ) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(411.dp)
                            .height(180.dp)
                            .background(RubidiumTheme.colors.paper),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        FloatingDockBar(
                            selectedSection = selectedSection,
                            visible = true,
                            selectionCount = 0,
                            onSelectSection = { selectedSection = it },
                            onLongPressSection = {},
                            onSearchOrbClick = {},
                            onClearSelection = {},
                            onSelectionAction = {}
                        )
                    }
                }
            }
        }
        advanceAndSettle()

        fun slotCenterX(section: RubidiumSection): Float {
            val b = composeRule.onNodeWithTag("dock_slot_${section.id}").fetchSemanticsNode().boundsInRoot
            return (b.left + b.right) * 0.5f
        }

        fun pillCenterX(): Float {
            val b = composeRule.onNodeWithTag("dock_selected_pill").fetchSemanticsNode().boundsInRoot
            return (b.left + b.right) * 0.5f
        }

        val nowX = slotCenterX(RubidiumSection.NOW)
        val toolsX = slotCenterX(RubidiumSection.TOOLS)
        val appsX = slotCenterX(RubidiumSection.APPS)

        // Tap Apps (slot 3) and advance only 48ms (mid-flight)
        composeRule.onNodeWithTag("dock_slot_apps").performClick()
        repeat(3) {
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
        }
        val midFlightX = pillCenterX()
        assertTrue(
            "Expected pill to have started sliding right from $nowX toward $appsX, got $midFlightX",
            midFlightX > nowX + 1f && midFlightX < appsX - 1f
        )

        // Rapidly retarget back to Tools (slot 1) mid-flight
        composeRule.onNodeWithTag("dock_slot_tools").performClick()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        val retargetStartX = pillCenterX()
        // Should continue cleanly from its current animated position rather than resetting to slot 0
        assertTrue(
            "Expected smooth retarget without jumping back to slot 0 ($nowX): mid=$midFlightX retarget=$retargetStartX",
            abs(retargetStartX - midFlightX) < (appsX - toolsX)
        )

        advanceAndSettle()
        assertEquals("Pill must settle on Tools after retarget", toolsX, pillCenterX(), 2.0f)

        // Reduced motion: switching from Tools -> Apps moves indicator immediately on next frame
        composeRule.runOnUiThread {
            Snapshot.withMutableSnapshot { reducedMotion = true }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_slot_apps").performClick()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        assertEquals(
            "With reducedMotion=true pill must snap immediately without spring delay",
            appsX,
            pillCenterX(),
            2.0f
        )
    }

    @Test
    fun `Contrast, Atomic Rubidium, and Rubidium Flame dock tokens meet contrast requirements and render cleanly across viewports`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packsToVerify = listOf(
            ThemePackIds.CONTRAST to AppearanceMode.LIGHT,
            ThemePackIds.CONTRAST to AppearanceMode.DARK,
            ThemePackIds.ATOMIC_RUBIDIUM to AppearanceMode.LIGHT,
            ThemePackIds.ATOMIC_RUBIDIUM to AppearanceMode.DARK,
            ThemePackIds.RUBIDIUM_FLAME to AppearanceMode.LIGHT,
            ThemePackIds.RUBIDIUM_FLAME to AppearanceMode.DARK
        )

        packsToVerify.forEach { (packId, mode) ->
            val tokens = resolveThemePackTokens(
                packId = packId,
                appearanceMode = mode,
                plateStyle = PlateStyle.PACK_DEFAULT,
                context = context,
                systemDark = mode == AppearanceMode.DARK
            )
            val minRatio = if (tokens.isHighContrast) 7.0f else 4.5f
            val selectedRatio = wcagContrastRatio(tokens.onDockSelected, tokens.dockSelected)
            val dockRatio = wcagContrastRatio(tokens.onDock, tokens.dock)
            assertTrue(
                "$packId $mode onDockSelected contrast $selectedRatio < $minRatio",
                selectedRatio >= minRatio
            )
            assertTrue(
                "$packId $mode onDock contrast $dockRatio < $minRatio",
                dockRatio >= minRatio
            )
        }

        // Render FloatingDockBar cleanly across Contrast, Atomic, and Flame on 360dp and 411dp
        composeRule.mainClock.autoAdvance = false
        var activePack by mutableStateOf(ThemePackIds.CONTRAST)
        var activeMode by mutableStateOf(AppearanceMode.LIGHT)
        var widthDp by mutableStateOf(360.dp)
        var selectedSection by mutableStateOf(RubidiumSection.FILES)

        composeRule.setContent {
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = activePack, appearanceMode = activeMode) {
                CompositionLocalProvider(LocalAtomicMetalEnvironment provides metalEnv) {
                    Box(
                        modifier = Modifier
                            .width(widthDp)
                            .height(160.dp)
                            .background(RubidiumTheme.colors.paper),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        FloatingDockBar(
                            selectedSection = selectedSection,
                            visible = true,
                            selectionCount = 0,
                            onSelectSection = { selectedSection = it },
                            onLongPressSection = {},
                            onSearchOrbClick = {},
                            onClearSelection = {},
                            onSelectionAction = {}
                        )
                    }
                }
            }
        }

        packsToVerify.forEachIndexed { idx, (pack, mode) ->
            composeRule.runOnUiThread {
                Snapshot.withMutableSnapshot {
                    activePack = pack
                    activeMode = mode
                    widthDp = if (idx % 2 == 0) 360.dp else 411.dp
                    selectedSection = RubidiumSection.entries[idx % RubidiumSection.entries.size]
                }
            }
            advanceAndSettle(steps = 12)
            composeRule.onNodeWithTag("dock_selected_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("dock_search_orb").assertIsDisplayed()
            val containerWidthPx = with(composeRule.density) { widthDp.toPx() }
            val pill = composeRule.onNodeWithTag("dock_selected_pill").fetchSemanticsNode().boundsInRoot
            val orb = composeRule.onNodeWithTag("dock_search_orb").fetchSemanticsNode().boundsInRoot
            assertTrue("$pack $mode orb clipped at $widthDp: $orb", orb.right <= containerWidthPx + 2f)
            assertEquals(with(composeRule.density) { 64.dp.toPx() }, pill.width, 1.5f)
            assertEquals(with(composeRule.density) { 32.dp.toPx() }, pill.height, 1.5f)
        }
    }

    @Test
    fun `double-tapping active dock tab emits scroll-to-top and scrolls NowScreen and FilesScreen back to top without delaying tab switches`() {
        composeRule.mainClock.autoAdvance = false

        val sysRepo = FakeSystemRepository()
        val cleanRepo = FakeCleanRepository()
        val fileRepo = FakeFileRepository()
        val ssRepo = FakeScreenshotRepository()
        val nowVm = NowViewModel(sysRepo, cleanRepo, fileRepo, ssRepo)
        val filesVm = FilesViewModel(fileRepo)

        val nowListState = LazyListState()
        val filesGridState = LazyGridState()
        var selectedSection by mutableStateOf(RubidiumSection.NOW)
        val scrollEvents = mutableListOf<RubidiumSection>()

        composeRule.setContent {
            val scrollToTopFlow = remember { MutableSharedFlow<RubidiumSection>(extraBufferCapacity = 4) }
            val metalEnv = rememberAtomicMetalEnvironment()
            RubidiumTheme(packId = ThemePackIds.PAPER, appearanceMode = AppearanceMode.LIGHT) {
                CompositionLocalProvider(
                    LocalAtomicMetalEnvironment provides metalEnv,
                    LocalDockScrollToTopEvents provides scrollToTopFlow
                ) {
                    Box(
                        modifier = Modifier
                            .width(411.dp)
                            .height(820.dp)
                            .background(RubidiumTheme.colors.paper)
                    ) {
                        when (selectedSection) {
                            RubidiumSection.NOW -> NowScreen(
                                viewModel = nowVm,
                                onOpenSettings = {},
                                onOpenDesignLab = {},
                                onOpenAllTools = {},
                                onNavigateTool = {},
                                listState = nowListState
                            )
                            RubidiumSection.FILES -> FilesScreen(
                                viewModel = filesVm,
                                onOpenBrowser = { _, _ -> },
                                onOpenDuplicates = {},
                                gridState = filesGridState
                            )
                            else -> Unit
                        }

                        FloatingDockBar(
                            selectedSection = selectedSection,
                            visible = true,
                            selectionCount = 0,
                            onSelectSection = { selectedSection = it },
                            onLongPressSection = {},
                            onSearchOrbClick = {},
                            onClearSelection = {},
                            onSelectionAction = {},
                            onDoubleTapSection = { sec ->
                                scrollEvents.add(sec)
                                scrollToTopFlow.tryEmit(sec)
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
        advanceAndSettle()

        // Scroll NowScreen down
        composeRule.runOnUiThread {
            runBlocking { nowListState.scrollToItem(3) }
        }
        composeRule.waitForIdle()
        assertTrue("Expected NowScreen scrolled away from top", nowListState.firstVisibleItemIndex >= 2)

        // Single tap on active tab must NOT trigger scroll-to-top
        composeRule.onNodeWithTag("dock_slot_now").performClick()
        composeRule.mainClock.advanceTimeBy(120L)
        composeRule.waitForIdle()
        assertTrue("Single tap must not trigger double-tap scroll-to-top", scrollEvents.isEmpty())
        assertTrue(nowListState.firstVisibleItemIndex >= 2)

        // Second tap within 400ms triggers scroll-to-top
        composeRule.onNodeWithTag("dock_slot_now").performClick()
        advanceAndSettle(steps = 30, stepMs = 30L)
        assertEquals(listOf(RubidiumSection.NOW), scrollEvents)
        assertEquals(0, nowListState.firstVisibleItemIndex)

        // Single tap on inactive Files tab switches immediately
        composeRule.onNodeWithTag("dock_slot_files").performClick()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        assertEquals(RubidiumSection.FILES, selectedSection)
        advanceAndSettle()

        // Scroll FilesScreen down, then double-tap Files tab
        composeRule.runOnUiThread {
            runBlocking { filesGridState.scrollToItem(5) }
        }
        composeRule.waitForIdle()
        assertTrue("Expected FilesScreen scrolled away from top", filesGridState.firstVisibleItemIndex >= 3)

        composeRule.onNodeWithTag("dock_slot_files").performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dock_slot_files").performClick()
        advanceAndSettle(steps = 30, stepMs = 30L)

        assertEquals(listOf(RubidiumSection.NOW, RubidiumSection.FILES), scrollEvents)
        assertEquals(0, filesGridState.firstVisibleItemIndex)
    }
}
