package com.shabab.rubidium.ui.usedcheck

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.UsedCheckVerdictReport
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

/**
 * Final Buyer Verdict screen: butter-flooded plate with a 72sp count-up grade,
 * red Deal-breakers list, plain-language Negotiation points, and PDF export actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerdictScreen(
    uiState: UsedCheckUiState,
    onBack: () -> Unit,
    onUpdateNotes: (String) -> Unit,
    onToggleIncludeImei: (Boolean) -> Unit,
    onRunFullCheckup: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSaveReport: (() -> Unit)? = null,
    onShareReport: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    val verdict: UsedCheckVerdictReport = remember(
        uiState.persisted,
        uiState.savedImei1,
        uiState.savedImei2,
        uiState.batteryVerdict,
        uiState.specSnapshot
    ) {
        UsedVerdict.evaluate(
            UsedVerdictInput(
                persisted = uiState.persisted,
                savedImei1 = uiState.savedImei1,
                savedImei2 = uiState.savedImei2,
                batteryHealthPercent = uiState.batteryVerdict.healthPercent,
                batteryCycles = uiState.batteryVerdict.cycles,
                specDifferences = uiState.specSnapshot?.differenceCount ?: 0,
                specMatched = uiState.specSnapshot?.matchedSpec != null
            )
        )
    }

    val pdfDocument = remember(uiState.buyerReportDocument, verdict) {
        uiState.buyerReportDocument.copy(
            format = ConditionExportFormat.PDF,
            verdict = verdict
        )
    }

    var targetRank by remember { mutableIntStateOf(0) }
    val goalRank = UsedVerdict.targetCountUpRank(verdict.grade)
    LaunchedEffect(goalRank) {
        targetRank = goalRank
    }
    val animatedRank by animateIntAsState(
        targetValue = targetRank,
        animationSpec = if (motion.isReducedMotion) snap() else motion.expressiveSpring(),
        label = "verdict_grade_count_up"
    )
    val displayGrade = if (motion.isReducedMotion) {
        verdict.grade.label
    } else {
        UsedVerdict.displayGradeForStep(animatedRank, verdict.grade)
    }

    val butterHue = colors.filesHue

    InkLazyScaffold(
        title = "Buyer verdict",
        overline = "${verdict.passCount} pass · ${verdict.failCount} fail · ${verdict.skipCount} skipped",
        plateHue = butterHue,
        includeDockClearance = false,
        titleTestTag = "verdict_plate_title",
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "verdict_back_btn",
                onClick = {
                    triggerHaptic(false)
                    onBack()
                }
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            val mutedFg = colors.mutedOn(butterHue, fg)
            Text(
                text = "Final grade",
                style = typography.label,
                color = mutedFg
            )
            Spacer(Modifier.height(spacing.xs))
            Numeral(
                text = displayGrade,
                size = NumeralSize.DISPLAY_72,
                color = fg,
                modifier = Modifier.testTag("verdict_grade_72sp")
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = verdict.grade.headline,
                style = typography.panelTitle,
                color = fg
            )
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                LabPill(
                    text = "Battery ${verdict.batteryVerdict.healthPercent}%",
                    hue = colors.surface
                )
                LabPill(
                    text = verdict.specVerdictLabel,
                    hue = colors.surface
                )
                LabPill(
                    text = if (verdict.imeiMatched) "IMEI matched" else "IMEI unverified",
                    hue = if (verdict.imeiMatched) colors.cleanHue else colors.danger
                )
            }
        },
        modifier = modifier
    ) {
        item(key = "verdict_deal_breakers") {
            Panel(
                hue = null,
                testTag = "verdict_deal_breakers_panel"
            ) {
                SectionHeader(
                    title = "Deal-breakers",
                    actionLabel = if (verdict.dealBreakers.isEmpty()) "None" else "${verdict.dealBreakers.size} red flags",
                    actionColor = if (verdict.dealBreakers.isEmpty()) colors.cleanHue else colors.danger
                )
                Spacer(Modifier.height(spacing.sm))
                if (verdict.dealBreakers.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = colors.cleanHue)
                        Text(
                            text = "No red deal-breakers found across IMEI, battery, biometrics, touch, or burn-in.",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        verdict.dealBreakers.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("verdict_deal_breaker_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                SignalDot(color = colors.danger)
                                Text(
                                    text = entry,
                                    style = typography.body,
                                    color = colors.danger,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "verdict_negotiation_points") {
            Panel(
                hue = null,
                testTag = "verdict_negotiation_panel"
            ) {
                SectionHeader(
                    title = "Negotiation points",
                    actionLabel = if (verdict.negotiationPoints.isEmpty()) "None" else "${verdict.negotiationPoints.size} hints",
                    actionColor = if (verdict.negotiationPoints.isEmpty()) colors.cleanHue else colors.warn
                )
                Spacer(Modifier.height(spacing.sm))
                if (verdict.negotiationPoints.isEmpty()) {
                    Text(
                        text = "Checked parts look clean — no price deductions suggested.",
                        style = typography.body,
                        color = colors.muted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        verdict.negotiationPoints.forEachIndexed { idx, hint ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("verdict_negotiation_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                SignalDot(color = colors.warn)
                                Text(
                                    text = hint,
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

        item(key = "verdict_notes_export") {
            Panel(
                hue = null,
                testTag = "verdict_export_panel"
            ) {
                Text(
                    text = "Buyer notes",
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
                            text = "Optional seller name, accessory or box notes",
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
                            .testTag("verdict_notes_input")
                    )
                }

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
                            text = "Include IMEI in buyer's PDF",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Masked by default unless you opt in",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    InkSwitch(
                        checked = uiState.persisted.includeImeiInReport,
                        onCheckedChange = onToggleIncludeImei,
                        testTag = "verdict_include_imei_switch",
                        onColor = colors.filesHue,
                        contentDescription = "Include IMEI in buyer's PDF"
                    )
                }

                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Save",
                        testTag = "verdict_save_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Download,
                        onClick = {
                            triggerHaptic(false)
                            if (onSaveReport != null) {
                                onSaveReport()
                            } else {
                                ReportExport.saveBuyerReportPdf(context, pdfDocument)
                                    .onSuccess { file -> onShowSnackbar("Saved PDF: ${file.name}") }
                                    .onFailure { onShowSnackbar("Unable to save PDF report") }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Share buyer's report",
                        testTag = "verdict_share_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Share,
                        onClick = {
                            triggerHaptic(false)
                            if (onShareReport != null) {
                                onShareReport()
                            } else {
                                ReportExport.shareBuyerReportPdf(context, pdfDocument)
                                    .onFailure { onShowSnackbar("Unable to share PDF report") }
                            }
                        },
                        modifier = Modifier.weight(1.4f)
                    )
                }

                Spacer(Modifier.height(spacing.sm))
                InkButton(
                    text = "Run the full checkup",
                    testTag = "verdict_run_full_checkup_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = butterHue,
                    icon = Icons.Rounded.CheckCircle,
                    onClick = {
                        triggerHaptic(false)
                        onRunFullCheckup()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
