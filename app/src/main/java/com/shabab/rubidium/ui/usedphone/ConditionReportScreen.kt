package com.shabab.rubidium.ui.usedphone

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BackGlassCondition
import com.shabab.rubidium.data.model.BodyCondition
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionGrade
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.ConditionWizardStep
import com.shabab.rubidium.data.model.ResaleCurrency
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenCondition
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConditionReportScreen(
    viewModel: ConditionReportViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentStep by viewModel.currentStep.collectAsStateWithLifecycle()
    val lastSavedFile by viewModel.lastSavedFile.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    BackHandler {
        if (!viewModel.prevStep()) {
            onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    InkLazyScaffold(
        title = stringResource(R.string.used_condition_report_title),
        overline = "Step ${currentStep.stepNumber} of 4 · ${currentStep.title}",
        plateHue = accent,
        titleTestTag = "condition_report_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "condition_back_btn",
                onClick = {
                    if (!viewModel.prevStep()) {
                        onBack()
                    }
                }
            )
        },
        modifier = modifier
    ) {
        item(key = "condition_wizard_stepper") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SegBar(
                    progress = currentStep.stepNumber / 4f,
                    hue = colors.hardwareHue,
                    height = sizes.segBarHeight,
                    modifier = Modifier.testTag("condition_wizard_progress")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ConditionWizardStep.entries.forEach { step ->
                        Chip(
                            label = "${step.stepNumber}. ${step.title}",
                            selected = step == currentStep,
                            selectedColor = colors.ink,
                            testTag = "condition_step_chip_${step.stepNumber}",
                            onClick = { viewModel.goToStep(step) }
                        )
                    }
                }
            }
        }

        if (state !is ResourceState.Success) {
            item(key = "condition_state") {
                StateContainer(
                    state = state,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else {
            val snapshot = (state as ResourceState.Success<ConditionReportSnapshot>).data
            when (currentStep) {
                ConditionWizardStep.OVERVIEW -> {
                    item(key = "condition_step_1_overview") {
                        ConditionOverviewStep(
                            snapshot = snapshot,
                            onContinue = viewModel::nextStep
                        )
                    }
                }
                ConditionWizardStep.QUESTIONS -> {
                    item(key = "condition_step_2_questions") {
                        ConditionQuestionsStep(
                            snapshot = snapshot,
                            viewModel = viewModel,
                            onBackStep = { viewModel.prevStep() },
                            onContinue = viewModel::nextStep
                        )
                    }
                }
                ConditionWizardStep.RESULT -> {
                    item(key = "condition_step_3_result") {
                        ConditionResultStep(
                            snapshot = snapshot,
                            onEditQuestions = { viewModel.goToStep(ConditionWizardStep.QUESTIONS) },
                            onContinue = viewModel::nextStep
                        )
                    }
                }
                ConditionWizardStep.SHARE -> {
                    item(key = "condition_step_4_share") {
                        ConditionShareStep(
                            snapshot = snapshot,
                            lastSavedFileName = lastSavedFile?.name,
                            onFormatSelect = viewModel::setExportFormat,
                            onIncludeImeiChange = viewModel::setIncludeImei,
                            onBackStep = { viewModel.prevStep() },
                            onSave = { viewModel.saveReport(context, snapshot) },
                            onShare = { viewModel.shareReport(context, snapshot) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConditionOverviewStep(
    snapshot: ConditionReportSnapshot,
    onContinue: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val ov = snapshot.overview

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "condition_overview_device_panel") {
            SectionHeader(
                title = "Device Identity",
                actionLabel = ov.modelCode,
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.md))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Model", ov.marketingName),
                    DefinitionItem("OS", ov.osVersion),
                    DefinitionItem("Memory", ov.ramSummary),
                    DefinitionItem("Storage", ov.storageSummary)
                )
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "IMEI: ${ov.maskedImei} (excluded from export by default)",
                style = typography.label,
                color = colors.muted
            )
        }

        Panel(testTag = "condition_overview_health_panel") {
            SectionHeader(
                title = "Hardware & Spec Signals",
                actionLabel = "Auto-filled",
                actionColor = colors.cleanHue
            )
            Spacer(Modifier.height(spacing.md))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem(
                        label = "Diagnostics",
                        value = "${ov.testsPassedCount} passed · ${ov.testsFailedCount} failed / ${ov.testsTotalCount}"
                    ),
                    DefinitionItem(
                        label = "Battery health",
                        value = if (ov.batteryHealthPercent != null) {
                            "${ov.batteryHealthPercent}% · ${ov.batteryCycles?.let { "$it cycles" } ?: "cycles unknown"}"
                        } else {
                            "Unknown — needs a charge test"
                        }
                    ),
                    DefinitionItem(
                        label = "Spec check",
                        value = ov.specVerdictLabel
                    )
                )
            )
            if (ov.failedTestTitles.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Failed checks: ${ov.failedTestTitles.joinToString(", ")}",
                    style = typography.label,
                    color = colors.danger
                )
            }
        }

        InkButton(
            text = "Next: Condition questions",
            testTag = "condition_step1_next_btn",
            variant = InkButtonVariant.INK,
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConditionQuestionsStep(
    snapshot: ConditionReportSnapshot,
    viewModel: ConditionReportViewModel,
    onBackStep: () -> Unit,
    onContinue: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val q = snapshot.questions
    val fieldShape = RoundedCornerShape(radii.inner)

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "condition_questions_physical_panel") {
            SectionHeader(title = "Physical condition")
            Spacer(Modifier.height(spacing.md))

            Text(text = "Screen", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ScreenCondition.entries.forEach { option ->
                    Chip(
                        label = option.label,
                        selected = q.screen == option,
                        selectedColor = colors.hardwareHue,
                        testTag = "condition_screen_${option.name.lowercase()}",
                        onClick = { viewModel.setScreenCondition(option) }
                    )
                }
            }

            Spacer(Modifier.height(spacing.gap))

            Text(text = "Body", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                BodyCondition.entries.forEach { option ->
                    Chip(
                        label = option.label,
                        selected = q.body == option,
                        selectedColor = colors.hardwareHue,
                        testTag = "condition_body_${option.name.lowercase()}",
                        onClick = { viewModel.setBodyCondition(option) }
                    )
                }
            }

            Spacer(Modifier.height(spacing.gap))

            Text(text = "Back glass", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                BackGlassCondition.entries.forEach { option ->
                    Chip(
                        label = option.label,
                        selected = q.backGlass == option,
                        selectedColor = colors.hardwareHue,
                        testTag = "condition_back_${option.name.lowercase()}",
                        onClick = { viewModel.setBackGlassCondition(option) }
                    )
                }
            }

            Spacer(Modifier.height(spacing.gap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Buttons all working",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "Volume, power, and extra hardware keys",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                InkSwitch(
                    checked = q.buttonsAllWorking,
                    onCheckedChange = viewModel::setButtonsAllWorking,
                    testTag = "condition_buttons_switch",
                    onColor = colors.cleanHue,
                    contentDescription = "Buttons all working"
                )
            }
        }

        Panel(testTag = "condition_questions_extras_panel") {
            SectionHeader(title = "Accessories, Warranty & Price")
            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Original box included",
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
                InkSwitch(
                    checked = q.hasBox,
                    onCheckedChange = viewModel::setHasBox,
                    testTag = "condition_box_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Original box"
                )
            }

            Spacer(Modifier.height(spacing.sm))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Original charger included",
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
                InkSwitch(
                    checked = q.hasCharger,
                    onCheckedChange = viewModel::setHasCharger,
                    testTag = "condition_charger_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Original charger"
                )
            }

            Spacer(Modifier.height(spacing.gap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Warranty left",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "${q.warrantyMonthsLeft} months remaining",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Decrease warranty",
                        testTag = "condition_warranty_minus_btn",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Remove,
                        hue = colors.well,
                        contentDescription = "Fewer warranty months",
                        onClick = { viewModel.adjustWarrantyMonths(-3) }
                    )
                    Text(
                        text = "${q.warrantyMonthsLeft}m",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier.testTag("condition_warranty_value")
                    )
                    InkButton(
                        text = "Increase warranty",
                        testTag = "condition_warranty_plus_btn",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Add,
                        hue = colors.well,
                        contentDescription = "More warranty months",
                        onClick = { viewModel.adjustWarrantyMonths(3) }
                    )
                }
            }

            Spacer(Modifier.height(spacing.gap))

            Text(
                text = "Purchase date (YYYY-MM-DD)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs),
                contentAlignment = Alignment.CenterStart
            ) {
                if (q.purchaseDateIso.isEmpty()) {
                    Text(
                        text = "2025-03-15",
                        style = typography.body,
                        color = colors.muted
                    )
                }
                BasicTextField(
                    value = q.purchaseDateIso,
                    onValueChange = viewModel::setPurchaseDateIso,
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.hardwareHue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("condition_purchase_date_input")
                )
            }

            Spacer(Modifier.height(spacing.gap))

            Text(
                text = "Original retail price (optional · enables resale range)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = q.currency.symbol,
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.width(spacing.sm))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (q.originalPriceInput.isEmpty()) {
                        Text(
                            text = "Optional (e.g. 899)",
                            style = typography.body,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = q.originalPriceInput,
                        onValueChange = viewModel::setOriginalPriceInput,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.hardwareHue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("condition_original_price_input")
                    )
                }
                Text(
                    text = q.currency.code,
                    style = typography.label,
                    color = colors.muted
                )
            }

            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ResaleCurrency.entries.forEach { currency ->
                    Chip(
                        label = "${currency.code} (${currency.symbol})",
                        selected = q.currency == currency,
                        selectedColor = colors.ink,
                        testTag = "condition_currency_${currency.code.lowercase()}",
                        onClick = { viewModel.setCurrency(currency) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Back",
                testTag = "condition_step2_back_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onBackStep,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Calculate grade",
                testTag = "condition_step2_next_btn",
                variant = InkButtonVariant.INK,
                onClick = onContinue,
                modifier = Modifier.weight(1.4f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConditionResultStep(
    snapshot: ConditionReportSnapshot,
    onEditQuestions: () -> Unit,
    onContinue: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val res = snapshot.result

    val gradeHue = when (res.grade) {
        ConditionGrade.A_PLUS, ConditionGrade.A -> colors.cleanHue
        ConditionGrade.B -> colors.filesHue
        ConditionGrade.C -> colors.hardwareHue
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(
            hue = gradeHue,
            testTag = "condition_result_grade_panel"
        ) {
            val fg = LocalContentColor.current
            val mutedFg = colors.mutedOn(gradeHue, fg)
            Text(
                text = "Condition Grade",
                style = typography.label,
                color = mutedFg
            )
            Spacer(Modifier.height(spacing.xs))
            Numeral(
                text = res.grade.label,
                unit = "${res.score}/100",
                size = NumeralSize.DISPLAY_72,
                color = fg,
                modifier = Modifier.testTag("condition_grade_numeral")
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = res.grade.summary,
                style = typography.body,
                color = fg
            )
            Spacer(Modifier.height(spacing.md))
            SegBar(
                progress = (res.score / 100f).coerceIn(0.05f, 1f),
                hue = fg,
                trackColor = fg.copy(alpha = 0.18f),
                height = sizes.segBarHeight
            )
        }

        Panel(testTag = "condition_deductions_panel") {
            SectionHeader(
                title = "What affected the grade",
                actionLabel = if (res.loweringReasons.isEmpty()) "0 factors" else "${res.loweringReasons.size} factors",
                actionColor = if (res.loweringReasons.isEmpty()) colors.cleanHue else colors.warn
            )
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                if (res.loweringReasons.isEmpty()) {
                    Chip(
                        label = "No deductions · Mint profile",
                        selected = true,
                        selectedColor = colors.cleanHue,
                        testTag = "condition_no_deductions_chip",
                        onClick = {}
                    )
                } else {
                    res.loweringReasons.forEachIndexed { idx, reason ->
                        Chip(
                            label = reason,
                            selected = false,
                            leadingDotColor = colors.warn,
                            testTag = "condition_deduction_chip_$idx",
                            onClick = {}
                        )
                    }
                }
            }
        }

        Panel(testTag = "condition_resale_panel") {
            val est = res.resaleEstimate
            if (est != null) {
                SectionHeader(
                    title = "Resale Range",
                    actionLabel = est.ageYearsLabel,
                    actionColor = colors.appsHue
                )
                Spacer(Modifier.height(spacing.sm))
                Numeral(
                    text = "${est.currency.symbol}${est.minAmount}–${est.currency.symbol}${est.maxAmount}",
                    unit = est.currency.code,
                    size = NumeralSize.TITLE_32,
                    color = colors.ink,
                    modifier = Modifier.testTag("condition_resale_range_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Based on age depreciation and Grade ${res.grade.label} multiplier.",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Estimate, not a quote",
                    style = typography.panelTitle,
                    color = colors.signalText,
                    modifier = Modifier.testTag("condition_resale_disclaimer")
                )
            } else {
                Text(
                    text = "Resale range skipped",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Original price was not provided. Enter an original price in Step 2 to compute an estimated resale range.",
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                InkButton(
                    text = "Add original price",
                    testTag = "condition_add_price_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onEditQuestions
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Edit condition",
                testTag = "condition_step3_back_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onEditQuestions,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Next: Share",
                testTag = "condition_step3_next_btn",
                variant = InkButtonVariant.INK,
                onClick = onContinue,
                modifier = Modifier.weight(1.2f)
            )
        }
    }
}

@Composable
private fun ConditionShareStep(
    snapshot: ConditionReportSnapshot,
    lastSavedFileName: String?,
    onFormatSelect: (ConditionExportFormat) -> Unit,
    onIncludeImeiChange: (Boolean) -> Unit,
    onBackStep: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val formatOptions = remember { ConditionExportFormat.entries.map { it to it.label } }
    val ov = snapshot.overview
    val res = snapshot.result

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "condition_share_options_panel") {
            SectionHeader(
                title = "Export Format & Privacy",
                actionLabel = snapshot.exportFormat.label,
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.md))

            Segmented(
                options = formatOptions,
                selected = snapshot.exportFormat,
                onSelect = onFormatSelect,
                testTagPrefix = "condition_export_format"
            )

            Spacer(Modifier.height(spacing.gap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Include IMEI in report",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = if (snapshot.includeImei) {
                            "IMEI will be printed on exported PDF/Image"
                        } else {
                            "IMEI excluded unless opted in"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                InkSwitch(
                    checked = snapshot.includeImei,
                    onCheckedChange = onIncludeImeiChange,
                    testTag = "condition_include_imei_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Include IMEI"
                )
            }
        }

        Panel(testTag = "condition_share_preview_panel") {
            SectionHeader(
                title = "Report Preview",
                actionLabel = snapshot.generatedDateLabel,
                actionColor = colors.signalText
            )
            Spacer(Modifier.height(spacing.md))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Date", snapshot.generatedDateLabel),
                    DefinitionItem("Device", "${ov.marketingName} (${ov.modelCode})"),
                    DefinitionItem(
                        label = "IMEI",
                        value = if (snapshot.includeImei) ov.rawImeiForOptIn else "Excluded"
                    ),
                    DefinitionItem(
                        label = "Diagnostics",
                        value = "${ov.testsPassedCount} passed, ${ov.testsFailedCount} failed"
                    ),
                    DefinitionItem(
                        label = "Grade",
                        value = "${res.grade.label} (${res.score}/100)"
                    ),
                    DefinitionItem(
                        label = "Resale",
                        value = res.resaleEstimate?.let { est ->
                            "${est.currency.symbol}${est.minAmount}–${est.currency.symbol}${est.maxAmount} · Estimate, not a quote"
                        } ?: "Not requested"
                    )
                )
            )

            if (!lastSavedFileName.isNullOrBlank()) {
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radii.chip))
                        .background(colors.well)
                        .padding(horizontal = spacing.md, vertical = spacing.sm)
                        .testTag("condition_saved_file_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(color = colors.cleanHue)
                    Text(
                        text = "Ready: $lastSavedFileName",
                        style = typography.label,
                        color = colors.ink
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Save",
                testTag = "condition_save_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Download,
                onClick = onSave,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Share",
                testTag = "condition_share_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Share,
                onClick = onShare,
                modifier = Modifier.weight(1f)
            )
        }

        InkButton(
            text = "Back to Result",
            testTag = "condition_step4_back_btn",
            variant = InkButtonVariant.TEXT,
            onClick = onBackStep,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
