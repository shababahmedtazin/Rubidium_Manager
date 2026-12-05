package com.shabab.rubidium.ui.design.lab

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun ModuleScaffold(
    moduleState: ResourceState<LabModuleSpec>,
    fallbackTitle: String,
    onBack: () -> Unit,
    onCopySection: (LabModuleSpec) -> Unit,
    onOpenReportBuilder: (String) -> Unit,
    onShowToast: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onGrantPermission: ((LabModuleSpec) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    externalSelectedTab: String? = null,
    onSelectTab: ((String) -> Unit)? = null,
    plateHeroOverride: (@Composable androidx.compose.foundation.layout.ColumnScope.(LabModuleSpec) -> Unit)? = null,
    customBodyOverride: (LazyListScope.(LabModuleSpec, String) -> Unit)? = null,
    extraContent: (LazyListScope.(LabModuleSpec) -> Unit)? = null,
    titleTestTag: String = "module_scaffold_title",
    showReportButton: Boolean = true,
    suppressDefaultAdvanced: Boolean = false
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val plateHue = colors.hardwareHue

    val module = (moduleState as? ResourceState.Success)?.data
    val subTabs = module?.subTabs.orEmpty()
    var internalSelectedTab by rememberSaveable(module?.id ?: fallbackTitle, subTabs.size) {
        mutableStateOf(subTabs.firstOrNull().orEmpty())
    }
    val selectedTab = externalSelectedTab ?: internalSelectedTab
    var infoSheetState by remember { mutableStateOf<Pair<String, String>?>(null) }

    InkLazyScaffold(
        title = module?.name ?: fallbackTitle,
        overline = module?.group?.title ?: "Hardware Lab",
        plateHue = plateHue,
        collapseOnScroll = false,
        expandedTitleMaxLines = 2,
        titleTestTag = titleTestTag,
        includeDockClearance = false,
        listState = listState,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "module_scaffold_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            if (module != null && showReportButton) {
                ShapeTile(
                    icon = Icons.Rounded.Description,
                    shape = RubidiumShape.PENTAGON,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Report Builder",
                    testTag = "module_scaffold_report_btn",
                    onClick = { onOpenReportBuilder(module.id) }
                )
            }
        },
        plateContent = if (module != null) {
            {
                if (plateHeroOverride != null) {
                    plateHeroOverride(module)
                } else {
                    val fg = LocalContentColor.current
                    val heroDisplay = when (module.availability) {
                        LabAvailability.Unsupported -> "—"
                        else -> module.heroValue
                    }
                    val heroSub = when (module.availability) {
                        LabAvailability.Unsupported -> "Not on this device"
                        is LabAvailability.Limited -> "Limited telemetry · ${module.heroSubtitle}"
                        is LabAvailability.NeedsPermission -> "Grant access for live readings · ${module.heroSubtitle}"
                        LabAvailability.Available -> module.heroSubtitle
                    }
                    Numeral(
                        text = heroDisplay,
                        unit = if (module.availability is LabAvailability.Unsupported) null else module.heroUnit,
                        size = NumeralSize.TITLE_32,
                        color = fg
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = heroSub,
                        style = typography.label,
                        color = colors.mutedOn(plateHue, fg)
                    )
                }
            }
        } else null,
        stickySubHeader = if (subTabs.size >= 2) {
            {
                val activeTab = selectedTab.takeIf { it in subTabs } ?: subTabs.first()
                Segmented(
                    options = subTabs.map { it to it },
                    selected = activeTab,
                    onSelect = { nextTab ->
                        internalSelectedTab = nextTab
                        onSelectTab?.invoke(nextTab)
                    },
                    testTagPrefix = "module_subtab"
                )
            }
        } else null,
        modifier = modifier.testTag("module_scaffold_root")
    ) {
        when (moduleState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "module_state") {
                    StateContainer(
                        state = moduleState,
                        onRetry = onRetry,
                        accentColor = plateHue
                    ) {}
                }
            }
            is ResourceState.Success -> {
                val activeModule = moduleState.data
                val avail = activeModule.availability
                val activeTab = selectedTab.takeIf { it in activeModule.subTabs } ?: activeModule.subTabs.firstOrNull().orEmpty()

                if (avail !is LabAvailability.Available) {
                    item(key = "module_availability_banner") {
                        AvailabilityBanner(
                            availability = avail,
                            onGrantPermission = {
                                if (onGrantPermission != null) {
                                    onGrantPermission(activeModule)
                                } else {
                                    onShowToast("Permission request preview (UI only)")
                                }
                            },
                            onOpenInfo = { t, b -> infoSheetState = t to b }
                        )
                    }
                }

                if (customBodyOverride != null) {
                    customBodyOverride(activeModule, activeTab)
                } else {
                val cappedSummary = activeModule.summaryStats.take(3)
                if (cappedSummary.isNotEmpty()) {
                    item(key = "module_summary_stats") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            if (cappedSummary.size == 1) {
                                val metric = cappedSummary.first()
                                LiveStat(
                                    label = metric.label,
                                    valueText = metric.valueText,
                                    unit = metric.unit,
                                    history = metric.history,
                                    accentColor = plateHue,
                                    availability = avail,
                                    isLimitedAffected = metric.isLimitedAffected,
                                    onOpenLimitedInfo = {
                                        val lim = avail as? LabAvailability.Limited
                                        infoSheetState = "Limited on this device" to
                                            (lim?.explanation ?: "Estimated values used on this build.")
                                    }
                                )
                            } else {
                                val rows = cappedSummary.chunked(2)
                                rows.forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                                    ) {
                                        pair.forEach { metric ->
                                            LiveStat(
                                                label = metric.label,
                                                valueText = metric.valueText,
                                                unit = metric.unit,
                                                history = metric.history,
                                                accentColor = plateHue,
                                                availability = avail,
                                                isLimitedAffected = metric.isLimitedAffected,
                                                onOpenLimitedInfo = {
                                                    val lim = avail as? LabAvailability.Limited
                                                    infoSheetState = "Limited on this device" to
                                                        (lim?.explanation ?: "Estimated values used on this build.")
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (activeModule.capabilityChips.isNotEmpty() && avail !is LabAvailability.Unsupported) {
                    item(key = "module_capability_chips") {
                        ChipFlow(
                            labels = activeModule.capabilityChips,
                            accentColor = plateHue,
                            testTagPrefix = "module_cap",
                            onChipClick = { chipLabel ->
                                onShowToast("$chipLabel supported")
                            }
                        )
                    }
                }

                val filteredGroups = if (activeTab.isNotEmpty() && activeModule.specGroups.any { it.subTab != null }) {
                    val tabMatches = activeModule.specGroups.filter { it.subTab == activeTab || it.subTab == null }
                    tabMatches.ifEmpty { activeModule.specGroups }
                } else {
                    activeModule.specGroups
                }

                items(
                    items = filteredGroups,
                    key = { "spec_grp_${it.id}" }
                ) { group ->
                    SpecGroup(
                        title = group.title,
                        infoTitle = group.infoTitle,
                        infoBody = group.infoBody,
                        onOpenInfo = { t, b -> infoSheetState = t to b },
                        testTag = "spec_group_${group.id}"
                    ) {
                        group.rows.forEachIndexed { idx, row ->
                            if (idx > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(sizes.segBarGap)
                                        .background(colors.well)
                                )
                            }
                            SpecRow(
                                label = row.label,
                                value = row.value,
                                testTag = "spec_row_${row.id}",
                                availability = avail,
                                isLimitedAffected = row.isLimitedAffected,
                                isUnsupportedRow = row.isUnsupportedRow,
                                isSensitive = row.isSensitive,
                                infoExplanation = row.infoExplanation,
                                onInfoClick = {
                                    val title = if (row.isLimitedAffected && avail is LabAvailability.Limited) {
                                        "Limited: ${row.label}"
                                    } else {
                                        row.label
                                    }
                                    val body = row.infoExplanation
                                        ?: (avail as? LabAvailability.Limited)?.explanation
                                        ?: "Hardware telemetry specification."
                                    infoSheetState = title to body
                                },
                                onCopyFeedback = onShowToast
                            )
                        }
                    }
                }

                if (extraContent != null) {
                    extraContent(activeModule)
                }
                }

                if (activeModule.advancedSpecs.isNotEmpty() && !suppressDefaultAdvanced && avail !is LabAvailability.Unsupported) {
                    item(key = "module_advanced_expand") {
                        ExpandRow(
                            title = "Advanced",
                            subtitle = "${activeModule.advancedSpecs.size} technical flags",
                            initialExpanded = false,
                            testTag = "module_advanced_row"
                        ) {
                            activeModule.advancedSpecs.forEachIndexed { idx, row ->
                                if (idx > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(sizes.segBarGap)
                                            .background(colors.well)
                                    )
                                }
                                SpecRow(
                                    label = row.label,
                                    value = row.value,
                                    testTag = "spec_adv_${row.id}",
                                    availability = avail,
                                    isLimitedAffected = row.isLimitedAffected,
                                    isUnsupportedRow = row.isUnsupportedRow,
                                    isSensitive = row.isSensitive,
                                    infoExplanation = row.infoExplanation,
                                    onInfoClick = {
                                        infoSheetState = row.label to (row.infoExplanation ?: "Advanced hardware telemetry.")
                                    },
                                    onCopyFeedback = onShowToast
                                )
                            }
                        }
                    }
                }

                item(key = "module_export_bar") {
                    ExportBar(
                        onCopySection = { onCopySection(activeModule) },
                        onShare = {
                            onCopySection(activeModule)
                            val launched = runCatching {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Rubidium · ${activeModule.name}")
                                    putExtra(Intent.EXTRA_TEXT, "${activeModule.name}\n${activeModule.shortSummary}")
                                }
                                context.startActivity(Intent.createChooser(intent, "Share ${activeModule.name}"))
                                true
                            }.getOrDefault(false)
                            if (launched) {
                                onShowToast("Sharing ${activeModule.name}")
                            }
                        },
                        onOpenReportBuilder = { onOpenReportBuilder(activeModule.id) }
                    )
                }
            }
        }
    }

    infoSheetState?.let { (sheetTitle, sheetBody) ->
        InfoSheet(
            title = sheetTitle,
            explanation = sheetBody,
            onDismiss = { infoSheetState = null }
        )
    }
}
