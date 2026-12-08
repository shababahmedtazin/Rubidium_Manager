package com.shabab.rubidium.ui.tools

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.components.SearchOrbPaletteSheet
import com.shabab.rubidium.ui.design.components.StateContainer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun ToolsScreen(
    viewModel: ToolsViewModel,
    onOpenSettings: () -> Unit,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    topBarCollapsed: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    /** W9.5 — null in previews: no Continue-first ordering. */
    resumeRepository: ResumeRepository? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resumeEntry by (resumeRepository?.observeResume() ?: flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null)
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val motion = RubidiumTheme.motion
    val scrollToTopEvents = LocalDockScrollToTopEvents.current
    val coroutineScope = rememberCoroutineScope()

    var showCommandPalette by rememberSaveable { mutableStateOf(false) }
    var showAllTools by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(scrollToTopEvents, listState, motion.isReducedMotion) {
        scrollToTopEvents?.collect { section ->
            if (section == RubidiumSection.TOOLS) {
                if (showAllTools) {
                    showAllTools = false
                } else {
                    if (motion.isReducedMotion) listState.scrollToItem(0)
                    else listState.animateScrollToItem(0)
                }
            }
        }
    }

    val sectionOrder = remember(resumeEntry != null) {
        buildMap<ToolsSectionAnchor, Int> {
            var idx = if (resumeEntry != null) 1 else 0
            put(ToolsSectionAnchor.DIAGNOSE, idx)
            idx += 4 // header, hero, sub_header, test_one_part_grid
            put(ToolsSectionAnchor.USED_PHONE, idx)
            idx += 3 // header, hero, grid
            put(ToolsSectionAnchor.INSPECT, idx)
            idx += 3 // header, deep check hero, module chips
            put(ToolsSectionAnchor.MONITOR, idx)
            idx += 3 // header, live perf hero, monitor tiles grid
            put(ToolsSectionAnchor.UTILITIES, idx)
            idx += 2 // header, grid
            put(ToolsSectionAnchor.FILES, idx)
        }
    }

    val activeAnchor by remember(sectionOrder, listState) {
        derivedStateOf {
            val visibleKeys = listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
            val matchedByKey = ToolsSectionAnchor.entries.firstOrNull { it.headerKey in visibleKeys }
            if (matchedByKey != null) {
                matchedByKey
            } else {
                val firstIdx = listState.firstVisibleItemIndex
                sectionOrder.entries
                    .filter { it.value <= firstIdx }
                    .maxByOrNull { it.value }
                    ?.key
                    ?: ToolsSectionAnchor.DIAGNOSE
            }
        }
    }

    val toolCount = (state as? ResourceState.Success)?.data?.totalToolsCount ?: ToolRegistry.entries.size
    val successData = (state as? ResourceState.Success)?.data
    val recentToolIds = remember(successData) {
        successData?.recentTools?.map { it.id }.orEmpty()
    }

    if (showAllTools) {
        AllToolsScreen(
            statusContext = successData?.registryStatusContext ?: com.shabab.rubidium.domain.tools.ToolRegistryStatusContext(),
            onBack = { showAllTools = false },
            onSelectTool = { route ->
                showAllTools = false
                onNavigateTool(route)
            },
            modifier = modifier
        )
        return
    }

    InkLazyScaffold(
        title = stringResource(R.string.tab_tools),
        overline = "$toolCount tools",
        plateHue = colors.ink,
        collapseOnScroll = true,
        titleTestTag = "tools_plate_title",
        onOpenSettings = onOpenSettings,
        plateContent = {
            ToolsSearchPlateField(
                onClick = { showCommandPalette = true }
            )
        },
        stickySubHeader = {
            ToolsStickyFilterChips(
                selectedAnchor = activeAnchor,
                onSelectAnchor = { anchor ->
                    val targetIndex = sectionOrder[anchor] ?: 0
                    coroutineScope.launch {
                        if (motion.isReducedMotion) {
                            listState.scrollToItem(targetIndex)
                        } else {
                            listState.animateScrollToItem(targetIndex)
                        }
                    }
                }
            )
        },
        verticalSpacing = spacing.gap,
        listState = listState,
        modifier = modifier
    ) {
        when (val current = state) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "tools_state") {
                    StateContainer(
                        state = current,
                        onRetry = viewModel::retry,
                        accentColor = colors.signal
                    ) {}
                }
            }
            is ResourceState.Success -> {
                toolsWorkshopPrefixSections(
                    data = current.data,
                    resumeEntry = resumeEntry,
                    onNavigateTool = onNavigateTool
                )
                toolsWorkshopSections2(
                    data = current.data,
                    onNavigateTool = onNavigateTool,
                    onOpenAllTools = { showAllTools = true }
                )
            }
        }
    }

    if (showCommandPalette) {
        SearchOrbPaletteSheet(
            onNavigateRoute = { route ->
                showCommandPalette = false
                onNavigateTool(route)
            },
            onDismiss = { showCommandPalette = false },
            recentToolIds = recentToolIds
        )
    }
}
