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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.ImeiCompareState
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImeiHelperStep(
    uiState: UsedCheckUiState,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onUpdateBoxImei: (String) -> Unit,
    onOpenCheckersSheet: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val savedDigits = remember(uiState.savedImei1) { extractImeiDigits(uiState.savedImei1) }
    val displayImei = when {
        uiState.savedImei1.isBlank() -> "Not saved yet"
        uiState.imeiRevealed -> ImeiCheckers.formatSpacedImei(uiState.savedImei1)
        else -> uiState.maskedImei1
    }

    val luhnValid = remember(uiState.savedImei1) { ImeiCheckers.offlineLuhnValid(uiState.savedImei1) }
    val tacCode = remember(uiState.savedImei1) { ImeiCheckers.extractTac(uiState.savedImei1) }

    var modelLookupStatusName by rememberSaveable { mutableStateOf<String?>(null) }
    var modelLookupResultModel by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedOfficialResultName by rememberSaveable { mutableStateOf<String?>(null) }

    val checkers = remember(context) { ImeiCheckers.loadCheckers(context) }
    val primaryChecker = checkers.first()

    val compareHue = when (uiState.imeiCompareState) {
        ImeiCompareState.MATCH -> colors.cleanHue
        ImeiCompareState.MISMATCH -> colors.danger
        ImeiCompareState.PENDING_BOX_INPUT -> colors.warn
        ImeiCompareState.NO_PHONE_IMEI -> colors.well
    }
    val compareLed = when (uiState.imeiCompareState) {
        ImeiCompareState.MATCH -> colors.cleanHue
        ImeiCompareState.MISMATCH -> colors.danger
        ImeiCompareState.PENDING_BOX_INPUT -> colors.warn
        ImeiCompareState.NO_PHONE_IMEI -> colors.muted
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        // (a) Saved IMEI masked eye/copy row + (b) Offline checks + (c) Box / SIM tray compare
        Panel(
            hue = null,
            testTag = "used_check_imei_panel"
        ) {
            Text(
                text = "Saved phone IMEI",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))

            if (uiState.savedImei1.isBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayImei,
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("used_check_saved_imei_text")
                    )
                    InkButton(
                        text = "Add IMEI",
                        testTag = "used_check_add_imei_btn",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            onOpenAddImeiSheet()
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = sizes.minTouchTarget)
                            .clip(RoundedCornerShape(radii.inner))
                            .inkPressable(
                                testTag = "used_check_imei_copy_row",
                                onClick = {
                                    triggerHaptic(false)
                                    if (ImeiCheckers.copySensitiveImei(context, uiState.savedImei1)) {
                                        onShowMessage("IMEI copied")
                                    }
                                }
                            )
                            .padding(vertical = spacing.xs, horizontal = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = displayImei,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("used_check_saved_imei_text")
                        )
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy IMEI",
                            tint = colors.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            triggerHaptic(false)
                            onToggleImeiReveal()
                        },
                        modifier = Modifier
                            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                            .testTag("used_check_imei_reveal_btn")
                    ) {
                        Icon(
                            imageVector = if (uiState.imeiRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (uiState.imeiRevealed) "Hide IMEI" else "Reveal IMEI",
                            tint = colors.ink
                        )
                    }
                    InkButton(
                        text = "Edit",
                        testTag = "used_check_add_imei_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            onOpenAddImeiSheet()
                        }
                    )
                }
            }

            Spacer(Modifier.height(spacing.md))

            // (b) Offline checks: Luhn validity & TAC (first 8 digits) as Pills
            Text(
                text = "Offline checks",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("used_check_offline_checks"),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                val (luhnText, luhnHue) = when (luhnValid) {
                    true -> "Luhn: Valid" to colors.cleanHue
                    false -> "Luhn: Invalid" to colors.danger
                    null -> "Luhn: No IMEI" to colors.well
                }
                LabPill(
                    text = luhnText,
                    hue = luhnHue,
                    testTag = "used_check_luhn_pill"
                )
                LabPill(
                    text = if (tacCode != null) "TAC: $tacCode" else "TAC: —",
                    hue = if (tacCode != null) colors.surfaceTonal else colors.well,
                    testTag = "used_check_tac_pill"
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = spacing.md),
                color = colors.well
            )

            // (c) IMEI on the box or SIM tray vs phone IMEI
            Text(
                text = "IMEI on the box or SIM tray",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            val fieldShape = RoundedCornerShape(radii.inner)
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
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (uiState.persisted.boxImeiInput.isEmpty()) {
                        Text(
                            text = "Enter 15 digits from box or tray",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                    BasicTextField(
                        value = uiState.persisted.boxImeiInput,
                        onValueChange = onUpdateBoxImei,
                        singleLine = true,
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.filesHue),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("used_check_box_imei_input")
                    )
                }
                if (uiState.persisted.boxImeiInput.isNotEmpty()) {
                    Spacer(Modifier.width(spacing.xs))
                    InkButton(
                        text = "Clear",
                        testTag = "used_check_box_imei_clear",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Close,
                        contentDescription = "Clear box IMEI",
                        hue = colors.surface,
                        onClick = { onUpdateBoxImei("") },
                        modifier = Modifier.size(sizes.shapeTileSmall)
                    )
                }
            }

            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("used_check_imei_compare_result"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = compareLed)
                LabPill(
                    text = uiState.imeiCompareState.label,
                    hue = compareHue
                )
            }
        }

        // (d) "Does the IMEI match this model?"
        Panel(
            hue = null,
            testTag = "used_check_imei_model_panel"
        ) {
            val lookupStatus = modelLookupStatusName?.let { name ->
                ImeiModelMatchStatus.entries.firstOrNull { it.name == name }
            } ?: ImeiModelMatchStatus.UNKNOWN

            val pillHue = when (lookupStatus) {
                ImeiModelMatchStatus.MATCH -> colors.cleanHue
                ImeiModelMatchStatus.DIFFERENT -> colors.danger
                ImeiModelMatchStatus.UNKNOWN -> colors.well
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Does the IMEI match this model?",
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = lookupStatus.label,
                    hue = pillHue,
                    testTag = "used_check_model_match_pill"
                )
            }

            Spacer(Modifier.height(spacing.xs))
            Text(
                text = modelLookupResultModel?.let {
                    "Lookup result: $it · A wrong model can mean a cloned IMEI."
                } ?: "Verify TAC model against this phone (a wrong model can mean a cloned IMEI).",
                style = typography.body,
                color = colors.muted
            )

            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = "Look up model",
                testTag = "used_check_lookup_model_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Search,
                onClick = {
                    triggerHaptic(false)
                    val res = ImeiCheckers.fakeLookupModel(
                        rawImei = uiState.savedImei1,
                        phoneModel = uiState.buyerReportDocument.marketingName
                    )
                    modelLookupStatusName = res.status.name
                    modelLookupResultModel = res.imeiModel
                    onShowMessage("Model check (offline): ${res.status.label}")
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // (e) "Official checker" card driven by assets/imei_checkers.json (Bangladesh NEIR)
        Panel(
            hue = null,
            testTag = "used_check_official_checker_panel"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Official checker",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = primaryChecker.name,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                LabPill(
                    text = primaryChecker.country,
                    hue = colors.filesHue
                )
            }

            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.inner))
                    .background(colors.warn.copy(alpha = 0.16f))
                    .padding(horizontal = spacing.sm, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = primaryChecker.warning,
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(spacing.md))
            val toolbarColor = colors.filesHue.toArgb()
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                primaryChecker.methods.forEach { method ->
                    val methodIcon = when (method.type) {
                        "sms" -> Icons.AutoMirrored.Rounded.Send
                        "ussd" -> Icons.Rounded.Call
                        else -> Icons.AutoMirrored.Rounded.OpenInNew
                    }
                    val variant = if (method.type == "web") {
                        InkButtonVariant.INK
                    } else {
                        InkButtonVariant.QUIET
                    }
                    InkButton(
                        text = method.label,
                        testTag = "used_check_official_${method.id}_btn",
                        variant = variant,
                        icon = methodIcon,
                        onClick = {
                            triggerHaptic(false)
                            when (method.type) {
                                "sms" -> {
                                    val imeiPart = savedDigits.ifEmpty { "<15-digit IMEI>" }
                                    val smsBody = method.bodyTemplate.replace("{IMEI}", imeiPart)
                                    val ok = ImeiCheckers.openSmsComposer(context, method.target, smsBody)
                                    if (!ok) onShowMessage("No SMS app available")
                                }
                                "ussd" -> {
                                    val ok = ImeiCheckers.openDialer(context, method.target)
                                    if (!ok) onShowMessage("No dialer app available")
                                }
                                "web" -> {
                                    val copied = ImeiCheckers.copySensitiveImei(context, uiState.savedImei1)
                                    if (copied) onShowMessage("IMEI copied — opening ${primaryChecker.officialDomain}")
                                    val ok = ImeiCheckers.openCustomTab(context, method.target, toolbarColor)
                                    if (!ok) onShowMessage("No browser available to open ${primaryChecker.officialDomain}")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(spacing.md))
            Text(
                text = "Tap result after returning (the app cannot read the reply SMS)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("used_check_official_result_chips"),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ImeiOfficialResult.entries.forEach { option ->
                    val selected = selectedOfficialResultName == option.name
                    val selectedColor = when (option) {
                        ImeiOfficialResult.VERIFIED -> colors.cleanHue
                        ImeiOfficialResult.NOT_REGISTERED -> colors.warn
                        ImeiOfficialResult.BLOCKED -> colors.danger
                        ImeiOfficialResult.UNKNOWN -> colors.ink
                    }
                    Chip(
                        label = option.label,
                        selected = selected,
                        selectedColor = selectedColor,
                        testTag = "used_check_official_result_${option.name.lowercase()}",
                        onClick = {
                            triggerHaptic(false)
                            selectedOfficialResultName = option.name
                        }
                    )
                }
            }

            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = if (uiState.persisted.imeiOnlineChecked) "Other IMEI checkers (Opened)" else "Other IMEI checkers",
                testTag = "used_check_imei_online_btn",
                variant = InkButtonVariant.TEXT,
                hue = colors.signalText,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = {
                    triggerHaptic(false)
                    onOpenCheckersSheet()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
