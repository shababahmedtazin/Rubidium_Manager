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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.shabab.rubidium.data.real.imei.BlacklistStatus
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImeiHelperStep(
    uiState: UsedCheckUiState,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onUpdateBoxImei: (String) -> Unit,
    onOpenCheckersSheet: () -> Unit,
    onShowMessage: (String) -> Unit,
    onLookupModel: () -> Unit,
    onSelectChecker: (String) -> Unit,
    onSelectOfficialResult: (ImeiOfficialResult) -> Unit,
    onRunBlacklistCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val clipboardScope = rememberCoroutineScope()

    val savedDigits = remember(uiState.savedImei1) { extractImeiDigits(uiState.savedImei1) }
    val displayImei = when {
        uiState.savedImei1.isBlank() -> "Not saved yet"
        uiState.imeiRevealed -> ImeiCheckers.formatSpacedImei(uiState.savedImei1)
        else -> uiState.maskedImei1
    }

    val luhnValid = remember(uiState.savedImei1) { ImeiCheckers.offlineLuhnValid(uiState.savedImei1) }
    val tacCode = remember(uiState.savedImei1) { ImeiCheckers.extractTac(uiState.savedImei1) }

    // W10.3 — official checkers from the asset; the picker defaults
    // to the SIM/locale country (Bangladesh when unknown), and the
    // selected checker drives the card + the persisted result chips.
    // W10.6 — the asset read is disk IO: it loads on Dispatchers.IO
    // via produceState (the old remember() read it during composition,
    // i.e. on the main thread — a StrictMode disk-read violation).
    // Until it lands the card is hidden (selectedChecker == null).
    val checkers by produceState(initialValue = emptyList<ImeiCheckerEntry>(), context) {
        value = ImeiCheckers.loadCheckersAsync(context)
    }
    val defaultCheckerId = remember(checkers, context) {
        ImeiCheckers.checkerForCountry(
            checkers,
            ImeiCheckers.resolveCheckerCountryIso(context)
        )?.id ?: checkers.firstOrNull()?.id.orEmpty()
    }
    val selectedCheckerId = uiState.selectedCheckerId.ifBlank { defaultCheckerId }
    val selectedChecker = checkers.firstOrNull { it.id == selectedCheckerId }
        ?: checkers.firstOrNull()

    var showBlacklistSheet by rememberSaveable { mutableStateOf(false) }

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

        // (d) "Does the IMEI match this model?" — W10.3 real offline
        // TAC lookup (Osmocom CSV). The fake that echoed the phone's
        // own model is gone. The comparison is against the phone
        // this app runs on; the label below says so explicitly.
        Panel(
            hue = null,
            testTag = "used_check_imei_model_panel"
        ) {
            val lookup = uiState.modelLookup
            val lookupStatus = lookup.status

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
                text = when {
                    lookup.isLoading -> "Looking up the TAC in the offline database…"
                    lookup.lookupDisplayName != null && lookupStatus == ImeiModelMatchStatus.MATCH ->
                        "Lookup result: ${lookup.lookupDisplayName} — matches this phone."
                    lookup.lookupDisplayName != null && lookupStatus == ImeiModelMatchStatus.DIFFERENT ->
                        "Lookup result: ${lookup.lookupDisplayName}. A different model can mean a cloned or swapped IMEI."
                    lookup.reasonLabel != null ->
                        "Unknown — ${lookup.reasonLabel}. The TAC database does not cover every model; an Unknown result alone does not mean the phone is fake."
                    else -> "Verify TAC model against this phone. A different model can mean a cloned or swapped IMEI."
                },
                style = typography.body,
                color = colors.muted
            )
            if (lookup.comparedPhoneLabel.isNotBlank()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Compared with ${lookup.comparedPhoneLabel} (the phone this app runs on).",
                    style = typography.label,
                    color = colors.muted
                )
            }

            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = if (lookup.isLoading) "Looking up…" else "Look up model",
                testTag = "used_check_lookup_model_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Search,
                enabled = !lookup.isLoading && uiState.savedImei1.isNotBlank(),
                onClick = {
                    triggerHaptic(false)
                    onLookupModel()
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (uiState.savedImei1.isBlank()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Save an IMEI first to look up its model.",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        // (e) "Official checker" card driven by assets/imei_checkers.json.
        // W10.3: country picker (SIM/locale default, Bangladesh first),
        // domain-validated web method, clipboard auto-clear, and
        // result chips persisted per IMEI (the app cannot read the
        // NEIR SMS reply, so the chips are manual).
        if (selectedChecker != null) {
        Panel(
            hue = null,
            testTag = "used_check_official_checker_panel"
        ) {
            if (checkers.size > 1) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("used_check_country_picker"),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    checkers.forEach { entry ->
                        Chip(
                            label = entry.country,
                            selected = entry.id == selectedChecker.id,
                            selectedColor = colors.filesHue,
                            testTag = "used_check_country_${entry.countryIso.ifBlank { entry.id }}",
                            onClick = {
                                triggerHaptic(false)
                                onSelectChecker(entry.id)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
            }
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
                        text = selectedChecker.name,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                LabPill(
                    text = selectedChecker.country,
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
                    text = selectedChecker.warning,
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(spacing.md))
            val toolbarColor = colors.filesHue.toArgb()
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                selectedChecker.methods.forEach { method ->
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
                                    val smsBody = ImeiCheckers.buildSmsBody(method, savedDigits)
                                    val ok = ImeiCheckers.openSmsComposer(context, method.target, smsBody)
                                    if (!ok) onShowMessage("No SMS app available")
                                }
                                "ussd" -> {
                                    val ok = ImeiCheckers.openDialer(context, method.target)
                                    if (!ok) onShowMessage("No dialer app available")
                                }
                                "web" -> {
                                    if (!ImeiCheckers.isOfficialUrl(method.target, selectedChecker.officialDomain)) {
                                        onShowMessage("Blocked: ${method.target} is not ${selectedChecker.officialDomain}")
                                    } else {
                                        val copied = ImeiCheckers.copySensitiveImei(context, uiState.savedImei1)
                                        if (copied) {
                                            onShowMessage("IMEI copied — opening ${selectedChecker.officialDomain}")
                                            // Sensitive clip: auto-clear after 60 s,
                                            // only if it still holds our IMEI clip.
                                            clipboardScope.launch {
                                                delay(60_000L)
                                                ImeiCheckers.clearClipboardIfImei(context)
                                            }
                                        }
                                        val ok = ImeiCheckers.openCustomTab(context, method.target, toolbarColor)
                                        if (!ok) onShowMessage("No browser available to open ${selectedChecker.officialDomain}")
                                    }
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
                    val selected = uiState.officialCheckerResult == option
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
                            onSelectOfficialResult(option)
                        }
                    )
                }
            }
            if (uiState.officialCheckerDateLabel != null && uiState.officialCheckerResult != null) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Saved ${uiState.officialCheckerDateLabel} for this IMEI",
                    style = typography.label,
                    color = colors.muted
                )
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

        // (f) W10.3 — optional paid blacklist check (IMEI.org, the
        // user's own key). Disabled until a key is saved in
        // Settings → Profile → IMEI → Lookup providers. Each check
        // needs an explicit cost confirmation first.
        Panel(
            hue = null,
            testTag = "used_check_blacklist_panel"
        ) {
            val blacklist = uiState.blacklistState
            Text(
                text = "Paid blacklist check",
                style = typography.panelTitle,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.xs))
            if (!blacklist.hasKey) {
                Text(
                    text = "Needs your own IMEI.org API key — add it in Settings → Profile → IMEI → Lookup providers. Without a key this check stays off.",
                    style = typography.body,
                    color = colors.muted
                )
            } else {
                val statusText = when (blacklist.status) {
                    BlacklistStatus.CLEAN -> "Clean"
                    BlacklistStatus.BLACKLISTED -> "Blacklisted"
                    BlacklistStatus.UNKNOWN -> "Unknown"
                    null -> "Not checked yet"
                }
                val statusHue = when (blacklist.status) {
                    BlacklistStatus.CLEAN -> colors.cleanHue
                    BlacklistStatus.BLACKLISTED -> colors.danger
                    else -> colors.well
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    LabPill(
                        text = statusText,
                        hue = statusHue,
                        testTag = "used_check_blacklist_status_pill"
                    )
                    if (blacklist.checkedAtLabel != null) {
                        Text(
                            text = "Checked ${blacklist.checkedAtLabel}",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
                if (blacklist.reasonLabel != null && blacklist.status == BlacklistStatus.UNKNOWN) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = blacklist.reasonLabel,
                        style = typography.label,
                        color = colors.muted
                    )
                }
                if (blacklist.status == BlacklistStatus.CLEAN) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Clean means not reported to the sources this service queries — not a guarantee the phone is clean.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = if (blacklist.isChecking) "Checking…" else "Check blacklist (≈ \$0.01–0.06)",
                    testTag = "used_check_blacklist_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Search,
                    enabled = !blacklist.isChecking && uiState.savedImei1.isNotBlank(),
                    onClick = {
                        triggerHaptic(false)
                        showBlacklistSheet = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showBlacklistSheet) {
        Sheet(
            onDismiss = { showBlacklistSheet = false },
            title = "Paid blacklist check",
            subtitle = "IMEI.org · your own API key",
            accentColor = colors.filesHue
        ) {
            Column(modifier = Modifier.testTag("used_check_blacklist_sheet")) {
                Text(
                    text = "≈ \$0.01–0.06 per check, billed by IMEI.org to your account balance.",
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "This sends your IMEI to IMEI.org. Only the parsed status (Clean / Blacklisted / Unknown) and the date are kept — never the full provider answer.",
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Cancel",
                        testTag = "used_check_blacklist_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = { showBlacklistSheet = false },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Check — I understand",
                        testTag = "used_check_blacklist_confirm_btn",
                        variant = InkButtonVariant.SIGNAL,
                        onClick = {
                            showBlacklistSheet = false
                            onRunBlacklistCheck()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
