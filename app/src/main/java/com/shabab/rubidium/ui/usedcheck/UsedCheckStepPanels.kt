package com.shabab.rubidium.ui.usedcheck

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.BatteryVerdictTier
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ImeiCompareState
import com.shabab.rubidium.data.model.UsedCheckBatteryVerdict
import com.shabab.rubidium.data.model.UsedCheckItemDef
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.data.model.UsedCheckStepKind
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsedCheckCheckItemPanel(
    item: UsedCheckItemDef,
    status: UsedCheckStatus,
    note: String?,
    onSetStatus: (UsedCheckStatus) -> Unit,
    onRunLinkedTest: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val ledColor = when (status) {
        UsedCheckStatus.PASS -> colors.cleanHue
        UsedCheckStatus.FAIL -> colors.danger
        UsedCheckStatus.SKIPPED -> colors.warn
        UsedCheckStatus.UNTESTED -> colors.muted
    }
    val pillHue = when (status) {
        UsedCheckStatus.PASS -> colors.cleanHue
        UsedCheckStatus.FAIL -> colors.danger
        UsedCheckStatus.SKIPPED -> colors.warn
        UsedCheckStatus.UNTESTED -> colors.well
    }

    Panel(
        hue = null,
        testTag = "used_check_item_${item.id}",
        modifier = modifier
    ) {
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
                SignalDot(
                    color = ledColor,
                    modifier = Modifier.testTag("check_led_${item.id}")
                )
                Text(
                    text = item.title,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = status.label,
                hue = pillHue,
                testTag = "check_status_pill_${item.id}"
            )
        }

        Spacer(Modifier.height(spacing.xs))
        Text(
            text = item.tip,
            style = typography.body,
            color = colors.muted
        )

        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = note,
                style = typography.label,
                color = colors.ink,
                modifier = Modifier.testTag("check_note_${item.id}")
            )
        }

        if (onRunLinkedTest != null) {
            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = if (item.isWhiteWallHint) "Open camera viewfinder" else "Run hardware test",
                testTag = "check_run_${item.id}",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.PlayArrow,
                onClick = {
                    triggerHaptic(false)
                    onRunLinkedTest()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(spacing.md))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Pass",
                testTag = "check_pass_${item.id}",
                variant = if (status == UsedCheckStatus.PASS) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                hue = if (status == UsedCheckStatus.PASS) colors.cleanHue else null,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.PASS)
                }
            )
            InkButton(
                text = "Fail",
                testTag = "check_fail_${item.id}",
                variant = if (status == UsedCheckStatus.FAIL) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                hue = if (status == UsedCheckStatus.FAIL) colors.danger else null,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.FAIL)
                }
            )
            InkButton(
                text = "Skip",
                testTag = "check_skip_${item.id}",
                variant = if (status == UsedCheckStatus.SKIPPED) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                hue = if (status == UsedCheckStatus.SKIPPED) colors.warn else null,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.SKIPPED)
                }
            )
        }
    }
}

@Composable
internal fun UsedCheckStepSpecialHeader(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onUpdateBoxImei: (String) -> Unit,
    onOpenCheckersSheet: () -> Unit,
    onLookupModel: () -> Unit,
    onSelectChecker: (String) -> Unit,
    onSelectOfficialResult: (ImeiOfficialResult) -> Unit,
    onRunBlacklistCheck: () -> Unit,
    onAttachPhotoUri: (String) -> Unit,
    onRemovePhotoUri: (String) -> Unit,
    onRunChargeTest: () -> Unit,
    onOpenSpecCheck: () -> Unit,
    onOpenConditionReport: () -> Unit,
    onSelectFormat: (ConditionExportFormat) -> Unit,
    onToggleIncludeImei: (Boolean) -> Unit,
    onSaveSellingReport: () -> Unit,
    onShareSellingReport: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    when (step.kind) {
        UsedCheckStepKind.IMEI_LOCKS -> ImeiHelperStep(
            uiState = uiState,
            onToggleImeiReveal = onToggleImeiReveal,
            onOpenAddImeiSheet = onOpenAddImeiSheet,
            onUpdateBoxImei = onUpdateBoxImei,
            onOpenCheckersSheet = onOpenCheckersSheet,
            onShowMessage = onShowMessage,
            onLookupModel = onLookupModel,
            onSelectChecker = onSelectChecker,
            onSelectOfficialResult = onSelectOfficialResult,
            onRunBlacklistCheck = onRunBlacklistCheck
        )
        UsedCheckStepKind.BODY_WATER -> BodyWaterPhotosPanel(
            attachedUris = uiState.persisted.attachedPhotoUris,
            onAttachPhotoUri = onAttachPhotoUri,
            onRemovePhotoUri = onRemovePhotoUri
        )
        UsedCheckStepKind.BATTERY, UsedCheckStepKind.SELL_BATTERY -> BatteryVerdictHeaderPanel(
            verdict = uiState.batteryVerdict,
            showChargeButton = step.kind == UsedCheckStepKind.BATTERY,
            onRunChargeTest = onRunChargeTest
        )
        UsedCheckStepKind.SPEC_CHECK -> SpecCheckSummaryHeaderPanel(
            uiState = uiState,
            onOpenSpecCheck = onOpenSpecCheck
        )
        UsedCheckStepKind.SELL_ACCOUNTS -> SellSettingsShortcutPanel(
            title = "Sign out before handoff",
            description = "Open Accounts settings to remove Google accounts, turn off Find My Device, and avoid Factory Reset Protection lock.",
            buttonLabel = "Open Accounts settings",
            testTag = "used_check_open_accounts_btn",
            onClick = {
                launchSettingsAction(
                    context = context,
                    primary = Settings.ACTION_SYNC_SETTINGS,
                    fallback = Settings.ACTION_SETTINGS,
                    onFailed = { onShowMessage("Settings unavailable on this device") }
                )
            }
        )
        UsedCheckStepKind.SELL_CONDITION -> SellConditionHeaderPanel(
            uiState = uiState,
            onOpenConditionReport = onOpenConditionReport
        )
        UsedCheckStepKind.SELL_RESET -> SellSettingsShortcutPanel(
            title = "Factory reset only after report export",
            description = "Back up data, sign out of accounts, remove your SIM/SD cards, and verify your report before erasing.",
            buttonLabel = "Open Reset settings",
            testTag = "used_check_open_reset_btn",
            onClick = {
                launchSettingsAction(
                    context = context,
                    primary = Settings.ACTION_PRIVACY_SETTINGS,
                    fallback = Settings.ACTION_SETTINGS,
                    onFailed = { onShowMessage("Settings unavailable on this device") }
                )
            }
        )
        UsedCheckStepKind.SELL_EXPORT -> SellExportHeaderPanel(
            uiState = uiState,
            onSelectFormat = onSelectFormat,
            onToggleIncludeImei = onToggleIncludeImei,
            onSaveSellingReport = onSaveSellingReport,
            onShareSellingReport = onShareSellingReport
        )
        else -> Unit
    }
}

@Composable
private fun ImeiLocksHeaderPanel(
    uiState: UsedCheckUiState,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onUpdateBoxImei: (String) -> Unit,
    onOpenCheckersSheet: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val displayImei = when {
        uiState.savedImei1.isBlank() -> "Not saved yet"
        uiState.imeiRevealed -> formatSpacedImei(uiState.savedImei1)
        else -> uiState.maskedImei1
    }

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
            if (uiState.savedImei1.isNotBlank()) {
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
            }
            InkButton(
                text = if (uiState.savedImei1.isBlank()) "Add IMEI" else "Edit",
                testTag = "used_check_add_imei_btn",
                variant = InkButtonVariant.QUIET,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    onOpenAddImeiSheet()
                }
            )
        }

        Spacer(Modifier.height(spacing.md))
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

        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = if (uiState.persisted.imeiOnlineChecked) "Check IMEI status online (Opened)" else "Check IMEI status online",
            testTag = "used_check_imei_online_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            onClick = {
                triggerHaptic(false)
                onOpenCheckersSheet()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun ImeiOnlineCheckersSheet(
    checkerUrls: List<String>,
    onOpenCheckerUrl: (String) -> Unit,
    onAddCheckerUrl: (String) -> Unit,
    onRemoveCheckerUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var newUrlDraft by rememberSaveable { mutableStateOf("") }

    Sheet(
        onDismiss = onDismiss,
        title = "Check IMEI status online",
        subtitle = "Open a blacklist/carrier checker or add your preferred link",
        accentColor = colors.filesHue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("used_check_imei_checkers_sheet"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            checkerUrls.forEachIndexed { idx, url ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radii.inner))
                        .background(colors.well)
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = url,
                        style = typography.body,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("used_check_checker_url_$idx")
                    )
                    Spacer(Modifier.width(spacing.xs))
                    InkButton(
                        text = "Open",
                        testTag = "used_check_open_checker_$idx",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.filesHue,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            onOpenCheckerUrl(url)
                        }
                    )
                    if (checkerUrls.size > 1) {
                        IconButton(
                            onClick = {
                                triggerHaptic(false)
                                onRemoveCheckerUrl(url)
                            },
                            modifier = Modifier
                                .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                                .testTag("used_check_remove_checker_$idx")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove $url",
                                tint = colors.muted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Add suggested checker URL",
                style = typography.label,
                color = colors.muted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fieldShape = RoundedCornerShape(radii.inner)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = sizes.buttonHeight)
                        .clip(fieldShape)
                        .background(colors.well, fieldShape)
                        .controlOutline(fieldShape)
                        .padding(horizontal = spacing.gap, vertical = spacing.xs),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (newUrlDraft.isEmpty()) {
                        Text(
                            text = "e.g. imeipro.info",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                    BasicTextField(
                        value = newUrlDraft,
                        onValueChange = { newUrlDraft = it.take(120) },
                        singleLine = true,
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.filesHue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("used_check_add_checker_input")
                    )
                }
                InkButton(
                    text = "Add",
                    testTag = "used_check_add_checker_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Add,
                    compact = true,
                    enabled = newUrlDraft.trim().isNotEmpty(),
                    onClick = {
                        triggerHaptic(false)
                        onAddCheckerUrl(newUrlDraft)
                        newUrlDraft = ""
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BodyWaterPhotosPanel(
    attachedUris: List<String>,
    onAttachPhotoUri: (String) -> Unit,
    onRemovePhotoUri: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachPhotoUri(uri.toString())
        }
    }

    Panel(
        hue = null,
        testTag = "used_check_photos_panel"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Inspection photos (optional)",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Attach photos of dents, ports, or LDI strips to include in the buyer's report.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = "Attach photo (${attachedUris.size}/8)",
            testTag = "used_check_add_photo_btn",
            variant = InkButtonVariant.QUIET,
            icon = Icons.Rounded.PhotoCamera,
            enabled = attachedUris.size < 8,
            onClick = {
                triggerHaptic(false)
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (attachedUris.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                attachedUris.forEachIndexed { idx, uri ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(radii.chip))
                            .background(colors.well)
                            .padding(start = spacing.sm, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Photo ${idx + 1}",
                            style = typography.label,
                            color = colors.ink
                        )
                        IconButton(
                            onClick = {
                                triggerHaptic(false)
                                onRemovePhotoUri(uri)
                            },
                            modifier = Modifier
                                .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                                .testTag("used_check_remove_photo_$idx")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove photo ${idx + 1}",
                                tint = colors.muted,
                                modifier = Modifier.size(sizes.iconSm)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryVerdictHeaderPanel(
    verdict: UsedCheckBatteryVerdict,
    showChargeButton: Boolean,
    onRunChargeTest: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val tierHue = when (verdict.tier) {
        BatteryVerdictTier.GOOD -> colors.cleanHue
        BatteryVerdictTier.FAIR -> colors.filesHue
        BatteryVerdictTier.REPLACE_SOON -> colors.danger
        // W10.4: no estimable health — the warn hue, matching the battery step.
        BatteryVerdictTier.NEEDS_TEST -> colors.warn
    }

    Panel(
        hue = null,
        testTag = "used_check_battery_verdict_panel"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Battery health estimate",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Numeral(
                    text = "${verdict.healthPercent}",
                    unit = "% · ${verdict.cycles} cycles",
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = verdict.tier.pillLabel,
                hue = tierHue,
                testTag = "used_check_battery_verdict_pill"
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = verdict.tier.guidance,
            style = typography.body,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = verdict.ageReplacementNote,
            style = typography.label,
            color = colors.muted,
            modifier = Modifier.testTag("used_check_battery_100_note")
        )
        if (showChargeButton) {
            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = "Charge test",
                testTag = "used_check_charge_test_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.BatteryChargingFull,
                onClick = {
                    triggerHaptic(false)
                    onRunChargeTest()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SpecCheckSummaryHeaderPanel(
    uiState: UsedCheckUiState,
    onOpenSpecCheck: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val snap = uiState.specSnapshot
    val title = snap?.matchedSpec?.marketingName ?: "No catalog reference matched"
    val subtitle = when {
        snap == null -> "Loading detected hardware vs catalog..."
        snap.matchedSpec == null -> "No reference data for ${snap.detectedModelCode}"
        snap.differenceCount == 0 -> "Everything matches (${snap.rows.size} checks)"
        else -> "${snap.differenceCount} differences. Be careful when buying."
    }

    Panel(
        hue = null,
        testTag = "used_check_spec_summary_panel"
    ) {
        Text(
            text = title,
            style = typography.panelTitle,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = subtitle,
            style = typography.body,
            color = if (snap != null && snap.differenceCount > 0) colors.danger else colors.muted
        )
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = "Open full Spec Check",
            testTag = "used_check_open_spec_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.Rounded.Verified,
            onClick = {
                triggerHaptic(false)
                onOpenSpecCheck()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SellSettingsShortcutPanel(
    title: String,
    description: String,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Panel(hue = null) {
        Text(
            text = title,
            style = typography.panelTitle,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = description,
            style = typography.body,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = buttonLabel,
            testTag = testTag,
            variant = InkButtonVariant.INK,
            icon = Icons.Rounded.Settings,
            onClick = {
                triggerHaptic(false)
                onClick()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SellConditionHeaderPanel(
    uiState: UsedCheckUiState,
    onOpenConditionReport: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val snap = uiState.conditionSnapshot

    Panel(
        hue = null,
        testTag = "used_check_sell_condition_panel"
    ) {
        Text(
            text = "Current grade estimate",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        Numeral(
            text = snap?.result?.grade?.label ?: "—",
            unit = snap?.let { "${it.result.score}/100" },
            size = NumeralSize.TITLE_32,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Open Condition Report to answer wear questions and set your optional resale price.",
            style = typography.body,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = "Open Condition Report",
            testTag = "used_check_open_condition_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.Rounded.Check,
            onClick = {
                triggerHaptic(false)
                onOpenConditionReport()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SellExportHeaderPanel(
    uiState: UsedCheckUiState,
    onSelectFormat: (ConditionExportFormat) -> Unit,
    onToggleIncludeImei: (Boolean) -> Unit,
    onSaveSellingReport: () -> Unit,
    onShareSellingReport: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Panel(
        hue = null,
        testTag = "used_check_sell_export_panel"
    ) {
        Text(
            text = "Export format",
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
            testTagPrefix = "used_check_sell_format"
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
                    text = "Include IMEI in report",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Excluded by default for privacy",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.width(spacing.sm))
            InkSwitch(
                checked = uiState.persisted.includeImeiInReport,
                onCheckedChange = onToggleIncludeImei,
                testTag = "used_check_sell_imei_switch",
                onColor = colors.filesHue,
                contentDescription = "Include IMEI in report"
            )
        }
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Save",
                testTag = "used_check_sell_save_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Download,
                onClick = {
                    triggerHaptic(false)
                    onSaveSellingReport()
                },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Share report",
                testTag = "used_check_sell_share_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Share,
                onClick = {
                    triggerHaptic(false)
                    onShareSellingReport()
                },
                modifier = Modifier.weight(1.3f)
            )
        }
        uiState.lastSavedFileName?.let { fileName ->
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Last saved: $fileName",
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

private fun formatSpacedImei(raw: String): String {
    val d = extractImeiDigits(raw)
    if (d.length != 15) return raw
    return "${d.substring(0, 4)} ${d.substring(4, 8)} ${d.substring(8, 12)} ${d.substring(12, 15)}"
}

private fun launchSettingsAction(
    context: Context,
    primary: String,
    fallback: String,
    onFailed: () -> Unit
) {
    val candidates = listOf(primary, fallback, Settings.ACTION_SETTINGS).distinct()
    for (action in candidates) {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    onFailed()
}
