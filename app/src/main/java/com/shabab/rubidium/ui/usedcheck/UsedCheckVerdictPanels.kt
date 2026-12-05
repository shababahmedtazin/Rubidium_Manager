package com.shabab.rubidium.ui.usedcheck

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsedCheckVerdictHeroPanel(uiState: UsedCheckUiState) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val verdict = uiState.buyerVerdict

    Panel(
        hue = colors.filesHue,
        testTag = "used_check_verdict_hero_panel"
    ) {
        val fg = LocalContentColor.current
        val mutedFg = colors.mutedOn(colors.filesHue, fg)
        Text(
            text = "Buyer inspection grade",
            style = typography.label,
            color = mutedFg
        )
        Spacer(Modifier.height(spacing.xs))
        Numeral(
            text = verdict.grade.label,
            size = NumeralSize.DISPLAY_72,
            color = fg,
            modifier = Modifier.testTag("used_check_verdict_grade")
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = verdict.grade.headline,
            style = typography.panelTitle,
            color = fg
        )
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            LabPill(text = "Battery ${verdict.batteryVerdict.healthPercent}%", hue = colors.surface)
            LabPill(text = verdict.specVerdictLabel, hue = colors.surface)
            LabPill(
                text = if (verdict.imeiMatched) "IMEI matched" else "IMEI unverified",
                hue = if (verdict.imeiMatched) colors.cleanHue else colors.danger
            )
        }
    }
}

@Composable
internal fun UsedCheckDealBreakersPanel(dealBreakers: List<String>) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        hue = null,
        testTag = "used_check_dealbreakers_panel"
    ) {
        SectionHeader(
            title = "Deal-breakers",
            actionLabel = if (dealBreakers.isEmpty()) "None" else "${dealBreakers.size} found",
            actionColor = if (dealBreakers.isEmpty()) colors.cleanHue else colors.danger
        )
        Spacer(Modifier.height(spacing.sm))
        if (dealBreakers.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = colors.cleanHue)
                Text(
                    text = "No deal-breakers flagged across IMEI, battery, biometrics, touch, or burn-in.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                dealBreakers.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("used_check_dealbreaker_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = colors.danger)
                        Text(
                            text = item,
                            style = typography.body,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun UsedCheckNegotiationPanel(points: List<String>) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        hue = null,
        testTag = "used_check_negotiation_panel"
    ) {
        SectionHeader(
            title = "Negotiation points",
            actionLabel = if (points.isEmpty()) "None" else "${points.size} tips",
            actionColor = if (points.isEmpty()) colors.cleanHue else colors.warn
        )
        Spacer(Modifier.height(spacing.sm))
        if (points.isEmpty()) {
            Text(
                text = "Everything checked looks clean — no price deductions suggested.",
                style = typography.body,
                color = colors.muted
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                points.forEachIndexed { idx, tip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("used_check_negotiation_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = colors.warn)
                        Text(
                            text = tip,
                            style = typography.body,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun UsedCheckVerdictExportPanel(
    uiState: UsedCheckUiState,
    onUpdateNotes: (String) -> Unit,
    onSelectFormat: (ConditionExportFormat) -> Unit,
    onToggleIncludeImei: (Boolean) -> Unit,
    onSaveReport: () -> Unit,
    onShareReport: () -> Unit,
    onRunRemainingCheckup: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Panel(
        hue = null,
        testTag = "used_check_verdict_export_panel"
    ) {
        Text(
            text = "Inspector notes",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        val notesShape = RoundedCornerShape(radii.inner)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.buttonHeight)
                .clip(notesShape)
                .background(colors.well, notesShape)
                .controlOutline(notesShape)
                .padding(horizontal = spacing.gap, vertical = spacing.sm)
        ) {
            if (uiState.persisted.inspectorNotes.isEmpty()) {
                Text(
                    text = "Optional seller name, serial match, or accessory notes",
                    style = typography.body,
                    color = colors.muted
                )
            }
            BasicTextField(
                value = uiState.persisted.inspectorNotes,
                onValueChange = { onUpdateNotes(it.take(280)) },
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.filesHue),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("used_check_notes_input")
            )
        }

        Spacer(Modifier.height(spacing.md))
        Text(
            text = "Buyer's report format",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        Segmented(
            options = listOf(
                ConditionExportFormat.PDF to ConditionExportFormat.PDF.label,
                ConditionExportFormat.IMAGE to ConditionExportFormat.IMAGE.label
            ),
            selected = uiState.persisted.exportFormat,
            onSelect = onSelectFormat,
            testTagPrefix = "used_check_verdict_format"
        )

        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.minTouchTarget),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Include IMEI in buyer's report",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Masked/excluded by default for privacy",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.width(spacing.sm))
            InkSwitch(
                checked = uiState.persisted.includeImeiInReport,
                onCheckedChange = onToggleIncludeImei,
                testTag = "used_check_include_imei_switch",
                onColor = colors.filesHue,
                contentDescription = "Include IMEI in buyer's report"
            )
        }

        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Save",
                testTag = "used_check_save_report_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Download,
                onClick = {
                    triggerHaptic(false)
                    onSaveReport()
                },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Share buyer's report",
                testTag = "used_check_share_report_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Share,
                onClick = {
                    triggerHaptic(false)
                    onShareReport()
                },
                modifier = Modifier.weight(1.4f)
            )
        }

        Spacer(Modifier.height(spacing.sm))
        InkButton(
            text = "Run the full checkup",
            testTag = "used_check_run_remaining_btn",
            variant = InkButtonVariant.QUIET,
            icon = Icons.Rounded.CheckCircle,
            onClick = {
                triggerHaptic(false)
                onRunRemainingCheckup()
            },
            modifier = Modifier.fillMaxWidth()
        )

        uiState.lastSavedFileName?.let { fileName ->
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Saved: $fileName",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.testTag("used_check_saved_filename")
            )
        }
    }
}
