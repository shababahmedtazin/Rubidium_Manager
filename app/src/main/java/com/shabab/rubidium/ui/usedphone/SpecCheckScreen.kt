package com.shabab.rubidium.ui.usedphone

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.SpecCheckRow
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecCheckScreen(
    viewModel: SpecCheckViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue
    var showInfoSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    // W10.4 — "Report this model" opens a share chooser with the
    // prefilled text (model code + detected values, no IMEI).
    LaunchedEffect(viewModel) {
        viewModel.shareEvents.collect { text ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, "Rubidium reference-spec report")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, "Report this model").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    InkLazyScaffold(
        title = stringResource(R.string.used_spec_check_title),
        overline = stringResource(R.string.used_spec_check_question),
        plateHue = accent,
        titleTestTag = "spec_check_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "spec_check_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Info,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Data source info",
                testTag = "spec_check_info_btn",
                onClick = { showInfoSheet = true }
            )
        },
        modifier = modifier
    ) {
        if (state !is ResourceState.Success) {
            item(key = "spec_check_state") {
                StateContainer(
                    state = state,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else {
            val data = (state as ResourceState.Success<SpecCheckSnapshot>).data

            item(key = "spec_check_catalog") {
                Panel(testTag = "spec_check_catalog_panel") {
                    SectionHeader(
                        title = "Reference profile",
                        actionLabel = "Detected: ${data.detectedModelCode}",
                        actionColor = colors.signalText
                    )
                    Spacer(Modifier.height(spacing.sm))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Chip(
                            label = "Auto (${data.detectedModelCode})",
                            selected = data.selectedCatalogModelCode == null,
                            selectedColor = colors.ink,
                            testTag = "spec_check_chip_auto",
                            onClick = { viewModel.selectCatalogModel(null) }
                        )
                        data.catalog.forEach { spec ->
                            val cleanTag = spec.modelCode.lowercase().replace(Regex("[^a-z0-9]"), "_")
                            Chip(
                                label = spec.marketingName,
                                selected = data.selectedCatalogModelCode == spec.modelCode,
                                selectedColor = colors.hardwareHue,
                                testTag = "spec_check_chip_$cleanTag",
                                onClick = { viewModel.selectCatalogModel(spec.modelCode) }
                            )
                        }
                    }
                }
            }

            val matched = data.matchedSpec
            if (matched == null) {
                item(key = "spec_check_unknown") {
                    val alreadyReported = data.detectedModelCode in data.reportedModels
                    Panel(
                        hue = colors.surfaceTonal,
                        testTag = "spec_check_unknown_panel"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShapeTile(
                                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                                shape = RubidiumShape.BURST,
                                hue = colors.warn,
                                contentDescription = "Unknown model"
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No reference data for this model",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = "Model code \"${data.detectedModelCode}\" is not in assets/reference_specs.json yet. Pick another profile above to compare manually or submit this model.",
                                    style = typography.body,
                                    color = colors.muted
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = if (alreadyReported) "Model reported" else "Report this model",
                            testTag = "spec_check_report_btn",
                            variant = if (alreadyReported) InkButtonVariant.QUIET else InkButtonVariant.INK,
                            onClick = { viewModel.reportUnknownModel(data.detectedModelCode) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                item(key = "spec_check_verdict") {
                    val allMatch = data.differenceCount == 0
                    val bannerHue = if (allMatch) colors.cleanHue else colors.warn
                    Panel(
                        hue = bannerHue,
                        testTag = "spec_check_verdict_panel"
                    ) {
                        val fg = LocalContentColor.current
                        val mutedFg = colors.mutedOn(bannerHue, fg)
                        val verdictText = if (allMatch) {
                            "Everything matches"
                        } else {
                            "${data.differenceCount} difference${if (data.differenceCount == 1) "" else "s"}. Be careful when buying."
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShapeTile(
                                icon = if (allMatch) Icons.Rounded.Verified else Icons.Rounded.ReportProblem,
                                shape = if (allMatch) RubidiumShape.FLOWER else RubidiumShape.BURST,
                                hue = colors.ink,
                                contentDescription = verdictText
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = verdictText,
                                    style = typography.panelTitle,
                                    color = fg
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = "${matched.marketingName} (${matched.modelCode}) · ${data.rows.count { it.led == SpecCheckLed.MATCH }}/${data.rows.size} checks matched",
                                    style = typography.label,
                                    color = mutedFg
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = if (matched.verified) {
                                        "Reference verified: ${matched.verifiedSource}"
                                    } else {
                                        "Reference unverified — values are a guide, not official"
                                    },
                                    style = typography.label,
                                    color = mutedFg
                                )
                            }
                        }
                    }
                }

                item(key = "spec_check_rows_header") {
                    SectionHeader(
                        title = "Hardware checks",
                        actionLabel = "Source info",
                        onActionClick = { showInfoSheet = true },
                        actionColor = colors.signalText
                    )
                }

                items(
                    items = data.rows,
                    key = { it.field.name }
                ) { row ->
                    SpecCheckComparisonCard(row = row)
                }
            }
        }
    }

    if (showInfoSheet) {
        InfoSheet(
            title = "Spec Authenticity Data Source",
            subtitle = "Local reference catalog",
            explanation = "Official reference specifications are loaded offline from assets/reference_specs.json (5 bundled entries: Pixel 8, Galaxy S24 Ultra, Nothing Phone (2), OnePlus 12, Nothing Phone (4a) — each verified against GSMArena / PhoneArena on 2026-12-06). An entry without verification is never presented as a real reference. Usable RAM and NAND storage are marked Estimated and allow standard system partition and kernel carveout rounding tolerances (~10–25%).",
            onDismiss = { showInfoSheet = false }
        )
    }
}

@Composable
private fun SpecCheckComparisonCard(row: SpecCheckRow) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    val ledColor = when (row.led) {
        SpecCheckLed.MATCH -> colors.cleanHue
        SpecCheckLed.DIFFERENT -> colors.danger
        SpecCheckLed.UNKNOWN -> colors.warn
    }

    Panel(testTag = "spec_check_row_${row.field.name.lowercase()}") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Text(
                    text = row.label,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.isEstimated) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(radii.chip))
                            .background(colors.well)
                            .padding(horizontal = spacing.sm, vertical = spacing.xs)
                    ) {
                        Text(
                            text = "Estimated",
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.width(spacing.sm))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.chip))
                    .background(colors.well)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
                    .testTag("spec_check_led_${row.field.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                SignalDot(color = ledColor)
                Text(
                    text = row.led.label,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Detected",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = row.detectedValue,
                    style = typography.body,
                    color = colors.ink
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Official",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = row.officialValue,
                    style = typography.body,
                    color = colors.ink
                )
            }
        }

        if (!row.note.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = row.note,
                style = typography.label,
                color = colors.muted
            )
        }
    }
}
