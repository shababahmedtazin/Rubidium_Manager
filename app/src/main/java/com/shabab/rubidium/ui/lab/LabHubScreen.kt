package com.shabab.rubidium.ui.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.fake.FakeLabCatalog
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.lab.labModuleVector
import com.shabab.rubidium.ui.design.lab.maskLabSensitiveValue
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun LabHubScreen(
    viewModel: LabHubViewModel,
    onBack: () -> Unit,
    onOpenModule: (String) -> Unit,
    onOpenReportBuilder: (List<String>) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val loadedCount = (uiState.modulesState as? ResourceState.Success)?.data?.size ?: FakeLabCatalog.MODULE_COUNT

    BackHandler(enabled = uiState.longPressedModule != null || uiState.query.isNotEmpty()) {
        when {
            uiState.longPressedModule != null -> viewModel.dismissLongPressMenu()
            uiState.query.isNotEmpty() -> viewModel.onQueryChange("")
        }
    }

    InkLazyScaffold(
        title = "Hardware Lab",
        overline = "$loadedCount modules",
        plateHue = colors.hardwareHue,
        collapseOnScroll = true,
        titleTestTag = "lab_hub_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "lab_hub_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Description,
                shape = RubidiumShape.PENTAGON,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Open Report Builder",
                testTag = "lab_hub_report_btn",
                onClick = { onOpenReportBuilder(emptyList()) }
            )
        },
        modifier = modifier.toolSharedBounds("tool_hardware_lab")
    ) {
        when (val state = uiState.modulesState) {
            is ResourceState.Loading -> {
                item(key = "lab_hub_loading_search") {
                    Skeleton(height = sizes.buttonHeight)
                }
                items(count = 6, key = { idx -> "lab_hub_skel_$idx" }) {
                    Panel {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            Skeleton(
                                height = sizes.shapeTileSize,
                                modifier = Modifier.width(sizes.shapeTileSize)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Skeleton(height = sizes.skeletonHeight)
                                Skeleton(height = sizes.subtitleSkeletonHeight)
                            }
                        }
                    }
                }
            }
            is ResourceState.Error -> {
                item(key = "lab_hub_error") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry,
                        accentColor = colors.hardwareHue
                    ) {}
                }
            }
            is ResourceState.Success -> {
                item(key = "lab_hub_search") {
                    RubidiumSearchBar(
                        query = uiState.query,
                        onQueryChange = viewModel::onQueryChange,
                        placeholder = "Search any spec",
                        inputTestTag = "lab_hub_search_input",
                        accentColor = colors.hardwareHue,
                        recents = uiState.recentSearches,
                        suggestions = listOf("Widevine", "refresh rate", "Vulkan", "StrongBox", "5G NR"),
                        onSubmitSearch = viewModel::submitSearch
                    )
                }

                if (uiState.query.isNotBlank()) {
                    if (uiState.searchHits.isEmpty()) {
                        item(key = "lab_hub_search_empty") {
                            EmptyState(
                                title = "No matching specs",
                                subtitle = "Try \"Widevine\", \"refresh rate\", \"Vulkan\", or \"Bluetooth\".",
                                accentColor = colors.hardwareHue,
                                actionLabel = "Clear search",
                                actionTestTag = "lab_hub_clear_search_btn",
                                onAction = { viewModel.onQueryChange("") }
                            )
                        }
                    } else {
                        items(
                            items = uiState.searchHits,
                            key = { hit -> "hit_${hit.module.id}" }
                        ) { hit ->
                            Panel(
                                testTag = "lab_search_group_${hit.module.id}",
                                onClick = {
                                    viewModel.submitSearch(uiState.query)
                                    onOpenModule(hit.module.id)
                                }
                            ) {
                                SectionHeader(
                                    title = hit.module.name,
                                    actionLabel = hit.module.group.title,
                                    actionColor = availabilityDotColor(hit.module.availability)
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = hit.module.shortSummary,
                                    style = typography.label,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (hit.matchingRows.isNotEmpty()) {
                                    Spacer(Modifier.height(spacing.sm))
                                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                        hit.matchingRows.take(3).forEach { row ->
                                            val previewVal = when {
                                                row.isUnsupportedRow -> "Not on this device"
                                                row.isSensitive -> maskLabSensitiveValue(row.value)
                                                else -> row.value
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = row.label,
                                                    style = typography.label,
                                                    color = colors.muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(0.45f)
                                                )
                                                Spacer(Modifier.width(spacing.sm))
                                                Text(
                                                    text = previewVal,
                                                    style = typography.body,
                                                    color = colors.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.weight(0.55f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    uiState.overviewModule?.let { overview ->
                        item(key = "lab_overview_first_row") {
                            LabModuleListRow(
                                module = overview,
                                testTag = "lab_module_row_${overview.id}",
                                onClick = { onOpenModule(overview.id) },
                                onLongClick = { viewModel.openLongPressMenu(overview) }
                            )
                        }
                    }

                    if (uiState.pinnedModules.isNotEmpty()) {
                        item(key = "lab_hdr_pinned") {
                            SectionHeader(
                                title = "Pinned",
                                actionLabel = "${uiState.pinnedModules.size}",
                                actionColor = colors.hardwareHue,
                                modifier = Modifier.padding(top = spacing.xs)
                            )
                        }
                        items(
                            items = uiState.pinnedModules,
                            key = { mod -> "pinned_${mod.id}" }
                        ) { mod ->
                            LabModuleListRow(
                                module = mod,
                                testTag = "lab_pinned_row_${mod.id}",
                                onClick = { onOpenModule(mod.id) },
                                onLongClick = { viewModel.openLongPressMenu(mod) }
                            )
                        }
                    }

                    uiState.groupedModules.forEach { (group, groupModules) ->
                        item(key = "lab_hdr_${group.name}") {
                            SectionHeader(
                                title = group.title,
                                actionLabel = "${groupModules.size}",
                                actionColor = colors.ink,
                                modifier = Modifier.padding(top = spacing.sm)
                            )
                        }
                        items(
                            items = groupModules,
                            key = { mod -> "${group.name}_${mod.id}" }
                        ) { mod ->
                            LabModuleListRow(
                                module = mod,
                                testTag = "lab_module_row_${mod.id}",
                                onClick = { onOpenModule(mod.id) },
                                onLongClick = { viewModel.openLongPressMenu(mod) }
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.longPressedModule?.let { target ->
        Sheet(
            onDismiss = viewModel::dismissLongPressMenu,
            title = target.name,
            subtitle = target.group.title,
            accentColor = colors.hardwareHue
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                ListRow(
                    title = if (target.isPinned) "Unpin from top" else "Pin to top",
                    subtitle = if (target.isPinned) "Remove from quick Pinned section" else "Keep at the top of Hardware Lab",
                    icon = Icons.Rounded.PushPin,
                    shape = RubidiumShape.PILL,
                    hue = colors.hardwareHue,
                    testTag = "lab_sheet_pin_btn",
                    onClick = {
                        viewModel.togglePin(target.id)
                        viewModel.dismissLongPressMenu()
                        onShowSnackbar(
                            if (target.isPinned) "Unpinned ${target.name}" else "Pinned ${target.name}"
                        )
                    }
                )
                ListRow(
                    title = "Copy summary",
                    subtitle = "Copies non-sensitive module specs to clipboard",
                    icon = Icons.Rounded.ContentCopy,
                    shape = RubidiumShape.GEM,
                    hue = colors.ink,
                    testTag = "lab_sheet_copy_btn",
                    onClick = {
                        triggerHaptic(false)
                        val text = viewModel.buildModuleSummaryText(target)
                        copyLabTextToClipboard(
                            context = context,
                            label = target.name,
                            value = text,
                            isSensitive = false
                        )
                        viewModel.dismissLongPressMenu()
                        onShowSnackbar("Copied ${target.name} summary")
                    }
                )
                ListRow(
                    title = "Export this module",
                    subtitle = "Open Report Builder pre-selected for ${target.name}",
                    icon = Icons.Rounded.IosShare,
                    shape = RubidiumShape.PENTAGON,
                    hue = colors.signal,
                    testTag = "lab_sheet_export_btn",
                    onClick = {
                        viewModel.dismissLongPressMenu()
                        onOpenReportBuilder(listOf(target.id))
                    }
                )
                Spacer(Modifier.height(spacing.xs))
                InkButton(
                    text = "Close",
                    testTag = "lab_sheet_close_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = viewModel::dismissLongPressMenu,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun LabModuleListRow(
    module: LabModuleSpec,
    testTag: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val spacing = RubidiumTheme.spacing

    ListRow(
        title = module.name,
        subtitle = module.shortSummary,
        onClick = onClick,
        onLongClick = onLongClick,
        testTag = testTag,
        leadingContent = {
            ShapeTile(
                icon = labModuleVector(module.icon),
                shape = module.shape,
                hue = colors.hardwareHue,
                size = sizes.shapeTileSize,
                contentDescription = module.name
            )
        },
        trailingContent = {
            SignalDot(color = availabilityDotColor(module.availability))
            Spacer(Modifier.width(spacing.sm))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${module.name}",
                tint = colors.muted,
                modifier = Modifier.size(sizes.iconSm)
            )
        }
    )
}

@Composable
private fun availabilityDotColor(availability: LabAvailability) = when (availability) {
    LabAvailability.Available -> RubidiumTheme.colors.cleanHue
    is LabAvailability.NeedsPermission -> RubidiumTheme.colors.warn
    is LabAvailability.Limited -> RubidiumTheme.colors.warn
    LabAvailability.Unsupported -> RubidiumTheme.colors.muted
}
