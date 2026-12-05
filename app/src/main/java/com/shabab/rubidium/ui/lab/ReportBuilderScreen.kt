package com.shabab.rubidium.ui.lab

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.lab.labModuleVector
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportBuilderScreen(
    viewModel: ReportBuilderViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onOpenConditionReport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val loadedModules = (uiState.modulesState as? ResourceState.Success)?.data.orEmpty()
    val allSelected = loadedModules.isNotEmpty() && loadedModules.all { it.id in uiState.selectedIds }
    val hasSelection = uiState.selectedIds.isNotEmpty()

    BackHandler(enabled = uiState.showPreviewSheet) {
        viewModel.setShowPreview(false)
    }

    val copyReportAction: () -> Unit = {
        val text = viewModel.buildReport(loadedModules)
        if (text.isBlank()) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            copyLabTextToClipboard(
                context = context,
                label = "Rubidium ${uiState.format.label} Report",
                value = text,
                isSensitive = uiState.includeSensitive
            )
            onShowSnackbar("${uiState.format.label} report copied (${uiState.selectedIds.size} modules)")
        }
    }

    val shareReportAction: () -> Unit = {
        val text = viewModel.buildReport(loadedModules)
        if (text.isBlank()) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            copyLabTextToClipboard(
                context = context,
                label = "Rubidium ${uiState.format.label} Report",
                value = text,
                isSensitive = uiState.includeSensitive
            )
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Rubidium Hardware Report (${uiState.format.label})")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(intent, "Share hardware report"))
                true
            }.getOrDefault(false)
            onShowSnackbar(
                if (launched) "Sharing ${uiState.format.label} report" else "${uiState.format.label} report copied"
            )
        }
    }

    val saveReportAction: () -> Unit = {
        if (!hasSelection) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            onShowSnackbar("Saved rubidium_report.${uiState.format.extension} (${uiState.selectedIds.size} modules)")
        }
    }

    InkLazyScaffold(
        title = "Report Builder",
        overline = if (loadedModules.isEmpty()) {
            "Custom export"
        } else {
            "${uiState.selectedIds.size} of ${loadedModules.size} modules selected"
        },
        plateHue = colors.hardwareHue,
        collapseOnScroll = false,
        titleTestTag = "report_builder_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "report_builder_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        when (val state = uiState.modulesState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "report_state") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry,
                        accentColor = colors.hardwareHue
                    ) {}
                }
            }
            is ResourceState.Success -> {
                val modules = state.data
                if (modules.isEmpty()) {
                    item(key = "report_empty") {
                        EmptyState(
                            title = "No modules available",
                            subtitle = "Retry loading Hardware Lab telemetry before building a report.",
                            accentColor = colors.hardwareHue,
                            actionLabel = "Retry",
                            onAction = viewModel::retry
                        )
                    }
                } else {
                    item(key = "report_options_panel") {
                        Panel(testTag = "report_options_panel") {
                            Text(
                                text = "Format",
                                style = typography.label,
                                color = colors.muted
                            )
                            Spacer(Modifier.height(spacing.sm))
                            Segmented(
                                options = LabReportFormat.entries.map { it to it.label },
                                selected = uiState.format,
                                onSelect = viewModel::setFormat,
                                testTagPrefix = "report_format"
                            )

                            Spacer(Modifier.height(spacing.gap))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                ) {
                                    Text(
                                        text = "Include sensitive data (IMEI, serial, MAC, SSID)",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Text(
                                        text = if (uiState.includeSensitive) {
                                            "Warning: report will contain unmasked identifiers."
                                        } else {
                                            "Default off — identifiers are excluded and redacted."
                                        },
                                        style = typography.label,
                                        color = if (uiState.includeSensitive) colors.warn else colors.muted
                                    )
                                }
                                Spacer(Modifier.width(spacing.sm))
                                InkSwitch(
                                    checked = uiState.includeSensitive,
                                    onCheckedChange = viewModel::setIncludeSensitive,
                                    testTag = "report_sensitive_switch",
                                    onColor = colors.warn,
                                    contentDescription = "Include sensitive data"
                                )
                            }
                        }
                    }

                    item(key = "report_actions_panel") {
                        Panel(testTag = "report_actions_panel") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                InkButton(
                                    text = "Preview",
                                    testTag = "report_preview_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.Preview,
                                    enabled = hasSelection,
                                    onClick = { viewModel.setShowPreview(true) }
                                )
                                InkButton(
                                    text = "Copy",
                                    testTag = "report_copy_btn",
                                    variant = InkButtonVariant.INK,
                                    icon = Icons.Rounded.ContentCopy,
                                    enabled = hasSelection,
                                    onClick = copyReportAction
                                )
                                InkButton(
                                    text = "Save",
                                    testTag = "report_save_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.BookmarkAdded,
                                    enabled = hasSelection,
                                    onClick = saveReportAction
                                )
                                InkButton(
                                    text = "Share",
                                    testTag = "report_share_btn",
                                    variant = InkButtonVariant.SIGNAL,
                                    hue = colors.hardwareHue,
                                    icon = Icons.Rounded.Share,
                                    enabled = hasSelection,
                                    onClick = shareReportAction
                                )
                                InkButton(
                                    text = "Condition report",
                                    testTag = "report_condition_report_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.FactCheck,
                                    onClick = {
                                        triggerHaptic(false)
                                        onOpenConditionReport()
                                    }
                                )
                            }
                        }
                    }

                    item(key = "report_modules_header") {
                        SectionHeader(
                            title = "Modules",
                            actionLabel = if (allSelected) "Clear all" else "Select all",
                            onActionClick = { viewModel.toggleSelectAll(modules.map { it.id }) },
                            actionColor = colors.hardwareHue
                        )
                    }

                    items(
                        items = modules,
                        key = { mod -> "report_mod_${mod.id}" }
                    ) { mod ->
                        val checked = mod.id in uiState.selectedIds
                        ListRow(
                            title = mod.name,
                            subtitle = if (mod.containsSensitiveRows) {
                                "${mod.group.title} · Contains sensitive IDs"
                            } else {
                                mod.group.title
                            },
                            selected = checked,
                            testTag = "report_module_check_${mod.id}",
                            onClick = { viewModel.toggleModule(mod.id) },
                            leadingContent = {
                                ShapeTile(
                                    icon = labModuleVector(mod.icon),
                                    shape = mod.shape,
                                    hue = if (checked) colors.hardwareHue else colors.well,
                                    size = sizes.shapeTileSize,
                                    contentDescription = mod.name
                                )
                            },
                            trailingContent = {
                                val boxShape = RoundedCornerShape(radii.badge)
                                Box(
                                    modifier = Modifier
                                        .size(sizes.appCheckboxSize)
                                        .clip(boxShape)
                                        .background(
                                            if (checked) colors.hardwareHue else colors.well,
                                            boxShape
                                        )
                                        .controlOutline(boxShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (checked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = colors.onHue(colors.hardwareHue),
                                            modifier = Modifier.size(sizes.iconSm)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (uiState.showPreviewSheet) {
        val previewLines = viewModel.buildReport(loadedModules).lines()
        Sheet(
            onDismiss = { viewModel.setShowPreview(false) },
            title = "${uiState.format.label} Preview",
            subtitle = "${uiState.selectedIds.size} modules · ${
                if (uiState.includeSensitive) "Sensitive IDs included" else "Sensitive IDs redacted"
            }",
            accentColor = colors.hardwareHue
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .clip(RoundedCornerShape(radii.inner))
                    .background(colors.well)
                    .padding(spacing.gap)
                    .testTag("report_preview_list"),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                items(
                    count = previewLines.size,
                    key = { idx -> "prev_line_$idx" }
                ) { idx ->
                    Text(
                        text = previewLines[idx],
                        style = typography.label,
                        color = colors.ink,
                        overflow = TextOverflow.Clip
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy",
                    testTag = "report_preview_copy_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = {
                        viewModel.setShowPreview(false)
                        copyReportAction()
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Close",
                    testTag = "report_preview_close_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = { viewModel.setShowPreview(false) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
