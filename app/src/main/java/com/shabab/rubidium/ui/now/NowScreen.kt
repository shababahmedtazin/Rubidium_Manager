package com.shabab.rubidium.ui.now

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.DataStoreUsedCheckRepository
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.HomeLayoutConfig
import com.shabab.rubidium.data.HomeLayoutPrefs
import com.shabab.rubidium.data.HomeSectionId
import com.shabab.rubidium.data.HomeUsageSnapshot
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.components.SearchOrbPaletteSheet
import com.shabab.rubidium.ui.design.components.timeBasedGreeting
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive

@Composable
fun NowScreen(
    viewModel: NowViewModel,
    onOpenSettings: () -> Unit,
    onOpenDesignLab: () -> Unit,
    onOpenAllTools: () -> Unit,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    topBarCollapsed: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    onShowSnackbar: (String) -> Unit = {},
    hardwareRepository: HardwareRepository = remember { FakeHardwareRepository() },
    fileRepository: FileRepository = remember { FakeFileRepository() },
    systemRepository: SystemRepository = remember { FakeSystemRepository() },
    /** W9.5 — null in previews: no fallback resume entry is shown. */
    resumeRepository: ResumeRepository? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val samplingRate by viewModel.samplingRate.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val scrollToTopEvents = LocalDockScrollToTopEvents.current

    val layoutPrefs = remember(appContext) { HomeLayoutPrefs.get(appContext) }
    val usageStore = remember(appContext) { HomeUsageStore.get(appContext) }
    val testRepository = remember(appContext) { DataStoreTestRepository(appContext) }
    val usedCheckRepository = remember(appContext) { DataStoreUsedCheckRepository(appContext) }

    val layoutConfig by layoutPrefs.layoutConfig.collectAsStateWithLifecycle(
        initialValue = HomeLayoutConfig(),
        minActiveState = Lifecycle.State.STARTED
    )
    val usageSnapshot by usageStore.usageSnapshot.collectAsStateWithLifecycle(
        initialValue = HomeUsageSnapshot(),
        minActiveState = Lifecycle.State.STARTED
    )
    val emptySuiteFallback = remember { HardwareTestSuiteState(items = emptyList()) }
    val suiteState by testRepository.observeSuiteState().collectAsStateWithLifecycle(
        initialValue = emptySuiteFallback,
        minActiveState = Lifecycle.State.STARTED
    )
    val fallbackResume by (resumeRepository?.observeResume() ?: flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null)
    val isPowerSectionActive = rememberPowerSectionActive()

    var showAddImeiSheet by rememberSaveable { mutableStateOf(false) }
    var showEditHomeSheet by rememberSaveable { mutableStateOf(false) }
    var dismissedFirstRun by rememberSaveable { mutableStateOf(false) }
    var dismissedClosureIds by rememberSaveable { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(scrollToTopEvents, listState, motion.isReducedMotion) {
        scrollToTopEvents?.collect { section ->
            if (section == RubidiumSection.NOW) {
                if (motion.isReducedMotion) listState.scrollToItem(0)
                else listState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.runVitalsPollingLoop()
        }
    }

    // W9.5 — suggestion inputs load only while Home is visible (STARTED)
    // and the screen is on; the loop stops when Home leaves, and the
    // provider's 2-minute cache makes the re-gather cheap. Never
    // triggered while the app is in the background.
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                viewModel.refreshSuggestions()
                delay(NowViewModel.SUGGESTION_REFRESH_MS)
            }
        }
    }

    LaunchedEffect(viewModel) {
        delay(320L)
        viewModel.finishInitialSkeleton()
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.hideImeis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.hideImeis()
        }
    }

    val greeting = remember { timeBasedGreeting() }
    val visibleGlanceTiles = remember(layoutConfig.glanceTileVisibility) {
        layoutConfig.visibleGlanceTiles.toSet()
    }
    // Same derivedStateOf treatment as closureUi below: filtering the
    // sections list inside the lazy content rebuilt it on every Home
    // recomposition (every 1 Hz tick). Structural list equality means
    // identical sections emit no downstream recomposition.
    val visibleSections by remember {
        derivedStateOf { layoutConfig.sections.filter { it.visible } }
    }
    // derivedStateOf (not remember keyed on the raw lists): suiteState
    // and uiState are rebuilt on every 1 Hz system tick, so a remember
    // keyed on suiteState.history recomputed on every tick even when
    // the latest run is unchanged. derivedStateOf only notifies
    // downstream when the *result* changes, so identical ticks cost no
    // recomposition of the closure card.
    val closureUi by remember {
        derivedStateOf {
            resolveHomeClosure(
                latestRun = suiteState.history.firstOrNull(),
                usedCheckSummary = uiState.usedCheckResume,
                cleanReclaimableBytes = uiState.cleanReclaimableBytes,
                dismissedIds = dismissedClosureIds
            )
        }
    }
    val showFirstRunCard = !uiState.isIdentityLoading &&
        !dismissedFirstRun &&
        !usageSnapshot.hasUsageData &&
        usageSnapshot.pinnedToolIds.isEmpty() &&
        suiteState.history.isEmpty()

    val daysSinceCheckup by remember {
        derivedStateOf {
            val ts = suiteState.history.firstOrNull()?.timestamp
            if (ts == null) null
            else ((System.currentTimeMillis() - ts) / (24L * 60L * 60L * 1000L)).toInt().coerceAtLeast(0)
        }
    }
    // W9.5 — real inputs from the provider when one is wired (the
    // container); the fake defaults (with the real checkup age) only
    // survive in previews, where no provider is supplied. A null
    // checkup age now means "never checked" instead of the old
    // invented 18 days — the rules fire the overdue suggestion for it.
    val realSuggestionInputs by viewModel.suggestionInputs.collectAsStateWithLifecycle()
    val suggestionInputs = realSuggestionInputs ?: remember(daysSinceCheckup) {
        SuggestionInputs.fakeDefault().copy(daysSinceLastCheckup = daysSinceCheckup)
    }

    InkLazyScaffold(
        title = uiState.plateHeadlineTitle,
        overline = greeting,
        collapseOnScroll = true,
        expandedTitleMaxLines = 2,
        reservedTrailingSlotWidth = sizes.plateReservedSlotWidth,
        titleTestTag = "now_plate_title",
        onLongPressTitle = onOpenDesignLab,
        onOpenSettings = onOpenSettings,
        horizontalPadding = 0.dp,
        verticalSpacing = spacing.sectionGap,
        listState = listState,
        plateContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(RoundedCornerShape(radii.inner))
                    .background(colors.surface, RoundedCornerShape(radii.inner))
                    .controlOutline(RoundedCornerShape(radii.inner))
                    .inkPressable(
                        testTag = "now_command_field",
                        onClick = { viewModel.setShowCommandPalette(true) }
                    )
                    .padding(horizontal = spacing.gap, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.signalText,
                    modifier = Modifier.size(sizes.iconSm)
                )
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = stringResource(R.string.now_search_placeholder),
                    style = typography.body,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        },
        modifier = modifier
    ) {
        item(key = "now_device_info_accordion") {
            DeviceInfoAccordionSection(
                uiState = uiState,
                onCopyBuildNumber = { buildNumber ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Build number", buildNumber))
                    onShowSnackbar("Build number copied")
                },
                onCopyImei = { imei ->
                    viewModel.copySensitiveClipboard(context, "IMEI", imei)
                    onShowSnackbar("IMEI copied")
                },
                onToggleImeiReveal = viewModel::toggleImeiReveal,
                onOpenAddImeiSheet = { showAddImeiSheet = true },
                onOpenAllDetails = { onNavigateTool("device_info") },
                onNavigateTool = onNavigateTool
            )
        }

        if (uiState.isIdentityLoading) {
            item(key = "home_loading_skeleton") {
                HomeLoadingSkeletonSection()
            }
        } else {
            val closure = closureUi
            if (closure != null) {
                item(key = "home_closure_card") {
                    HomeClosureCard(
                        closure = closure,
                        onOpenTarget = { onNavigateTool(closure.targetRoute) },
                        onDismiss = { dismissedClosureIds = dismissedClosureIds + closure.id }
                    )
                }
            }

            if (showFirstRunCard) {
                item(key = "home_first_run_starter") {
                    HomeFirstRunStarterCard(
                        onNavigateTool = onNavigateTool,
                        onDismiss = { dismissedFirstRun = true }
                    )
                }
            }

            visibleSections
                .forEach { sectionPref ->
                    when (sectionPref.section) {
                        HomeSectionId.GLANCE -> item(key = "home_section_glance") {
                            HomeAtAGlanceSection(
                                visibleTiles = visibleGlanceTiles,
                                onNavigateTool = onNavigateTool,
                                onCustomize = { showEditHomeSheet = true },
                                hardwareRepository = hardwareRepository,
                                fileRepository = fileRepository,
                                systemRepository = systemRepository,
                                samplingRate = samplingRate
                            )
                        }

                        HomeSectionId.SUGGESTED -> item(key = "home_section_suggested") {
                            SuggestionsCarousel(
                                onNavigateTool = onNavigateTool,
                                inputs = suggestionInputs,
                                onShowSnackbar = onShowSnackbar
                            )
                        }

                        HomeSectionId.MOST_USED -> item(key = "home_section_most_used") {
                            MostUsedSection(
                                onNavigateTool = onNavigateTool,
                                usageStore = usageStore,
                                onShowMessage = onShowSnackbar,
                                onEditHome = { showEditHomeSheet = true }
                            )
                        }

                        HomeSectionId.CONTINUE -> item(key = "home_section_continue") {
                            HomeContinueBlock(
                                activeResume = uiState.usedCheckResume,
                                fallbackResume = fallbackResume,
                                onNavigateTool = onNavigateTool,
                                usageStore = usageStore,
                                testRepository = testRepository,
                                usedCheckRepository = usedCheckRepository,
                                resumeRepository = resumeRepository
                            )
                        }

                        HomeSectionId.POWER -> if (isPowerSectionActive) {
                            item(key = "home_section_power") {
                                PowerSection(
                                    onShowSnackbar = onShowSnackbar,
                                    onOpenPowerTool = onNavigateTool
                                )
                            }
                        }
                    }
                }
        }

        item(key = "now_customize_home") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pagePadding),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap, Alignment.CenterHorizontally)
            ) {
                InkButton(
                    text = "Customize",
                    icon = Icons.Rounded.Tune,
                    testTag = "now_customize_button",
                    variant = InkButtonVariant.QUIET,
                    onClick = { showEditHomeSheet = true }
                )
                InkButton(
                    text = stringResource(R.string.now_all_tools),
                    testTag = "now_all_tools_button",
                    variant = InkButtonVariant.TEXT,
                    onClick = onOpenAllTools
                )
            }
        }
    }

    if (showAddImeiSheet) {
        NowAddImeiSheet(
            initialImei1 = uiState.imei1,
            initialImei2 = uiState.imei2,
            onSave = { imei1, imei2 ->
                viewModel.saveImeis(imei1, imei2) { ok, msg ->
                    onShowSnackbar(msg)
                    if (ok) showAddImeiSheet = false
                }
            },
            onOpenDialerFeedback = onShowSnackbar,
            onDismiss = { showAddImeiSheet = false }
        )
    }

    if (uiState.showCommandPalette) {
        SearchOrbPaletteSheet(
            recentSearches = uiState.recentSearches,
            recentToolIds = uiState.recentToolIds,
            onRecordRecent = viewModel::recordRecentSearch,
            onNavigateRoute = onNavigateTool,
            onDismiss = { viewModel.setShowCommandPalette(false) }
        )
    }

    if (showEditHomeSheet) {
        EditHomeSheet(
            onDismiss = { showEditHomeSheet = false },
            homeLayoutPrefs = layoutPrefs,
            homeUsageStore = usageStore,
            onShowMessage = onShowSnackbar
        )
    }
}
