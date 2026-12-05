package com.shabab.rubidium.ui.lab

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.now.NowViewModel

internal enum class ReportExportAction {
    COPY,
    SHARE
}

private enum class AboutDeviceNameMode(val label: String) {
    AUTO("Auto"),
    CUSTOM("Custom")
}

@Composable
internal fun AboutStickyGroupHeader(
    title: String,
    subtitle: String? = null,
    testTag: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radii.inner))
            .background(colors.paper)
            .padding(horizontal = spacing.xs, vertical = spacing.sm)
            .testTag(testTag)
    ) {
        SectionHeader(
            title = title,
            actionLabel = subtitle,
            actionColor = colors.muted
        )
    }
}

@Composable
internal fun AboutDetailRow(
    label: String,
    value: String,
    testTag: String,
    supportingText: String? = null,
    onCopy: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.inner))
            .inkPressable(
                testTag = testTag,
                onClick = {
                    triggerHaptic(false)
                    onCopy()
                },
                onLongClick = {
                    triggerHaptic(true)
                    (onLongClick ?: onCopy).invoke()
                }
            )
            .padding(horizontal = spacing.sm, vertical = spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(0.38f)
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = value.ifBlank { "—" },
                style = typography.body,
                color = colors.ink,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.62f)
            )
        }
        if (!supportingText.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = supportingText,
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
internal fun AboutRowDivider() {
    HorizontalDivider(color = RubidiumTheme.colors.well)
}

@Composable
internal fun AboutMarketingNameRow(
    value: String,
    testTag: String,
    onCopy: () -> Unit,
    onEdit: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = sizes.minTouchTarget)
                .clip(RoundedCornerShape(radii.inner))
                .inkPressable(
                    testTag = testTag,
                    onClick = {
                        triggerHaptic(false)
                        onCopy()
                    },
                    onLongClick = {
                        triggerHaptic(true)
                        onCopy()
                    }
                )
                .padding(horizontal = spacing.sm, vertical = spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Marketing name",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(0.42f)
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = value.ifBlank { "—" },
                style = typography.body,
                color = colors.ink,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.58f)
            )
        }
        Spacer(Modifier.width(spacing.xs))
        InkButton(
            text = "Edit",
            testTag = "about_edit_marketing_name_btn",
            variant = InkButtonVariant.TEXT,
            icon = Icons.Rounded.Edit,
            hue = colors.signalText,
            compact = true,
            onClick = onEdit,
            modifier = Modifier.heightIn(min = sizes.minTouchTarget)
        )
    }
}

@Composable
internal fun AboutFingerprintRow(
    fingerprint: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCopy: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val resolved = fingerprint.ifBlank { "—" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radii.inner))
            .inkPressable(
                testTag = "about_row_fingerprint",
                onClick = {
                    triggerHaptic(false)
                    onCopy()
                },
                onLongClick = {
                    triggerHaptic(true)
                    onCopy()
                }
            )
            .padding(start = spacing.sm, top = spacing.xs, bottom = spacing.xs)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.minTouchTarget),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Fingerprint",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(0.36f)
            )
            Spacer(Modifier.width(spacing.sm))
            if (!expanded) {
                Text(
                    text = resolved,
                    style = typography.body,
                    color = colors.ink,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.64f)
                )
            } else {
                Spacer(Modifier.weight(0.64f))
            }
            IconButton(
                onClick = {
                    triggerHaptic(false)
                    onToggleExpand()
                },
                modifier = Modifier
                    .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                    .testTag("about_fingerprint_expand_btn")
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse fingerprint" else "Expand fingerprint",
                    tint = colors.muted
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = resolved,
                style = typography.body,
                color = colors.ink,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = spacing.sm, bottom = spacing.sm)
                    .testTag("about_fingerprint_full_text")
            )
        }
    }
}

@Composable
internal fun AboutImeiSecurityRow(
    label: String,
    rawImei: String,
    revealed: Boolean,
    rowTestTag: String,
    toggleTestTag: String,
    onCopy: () -> Unit,
    onToggleReveal: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val displayed = if (revealed) formatAboutImeiSpaced(rawImei) else NowViewModel.MASKED_IMEI_PATTERN

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = sizes.minTouchTarget)
                .clip(RoundedCornerShape(radii.inner))
                .inkPressable(
                    testTag = rowTestTag,
                    onClick = {
                        triggerHaptic(false)
                        onCopy()
                    },
                    onLongClick = {
                        triggerHaptic(true)
                        onCopy()
                    }
                )
                .padding(horizontal = spacing.sm, vertical = spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(0.32f)
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = displayed,
                style = typography.body,
                color = colors.ink,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.68f)
            )
        }
        IconButton(
            onClick = {
                triggerHaptic(false)
                onToggleReveal()
            },
            modifier = Modifier
                .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                .testTag(toggleTestTag)
        ) {
            Icon(
                imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (revealed) "Hide $label" else "Reveal $label",
                tint = colors.muted
            )
        }
    }
}

private fun formatAboutImeiSpaced(raw: String): String {
    val d = extractImeiDigits(raw)
    if (d.length != 15) return raw
    return "${d.substring(0, 4)} ${d.substring(4, 8)} ${d.substring(8, 12)} ${d.substring(12, 15)}"
}

@Composable
internal fun EditAboutDeviceNameDialog(
    detectedName: String,
    initialOverride: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    var mode by rememberSaveable(initialOverride) {
        mutableStateOf(if (initialOverride.isBlank()) AboutDeviceNameMode.AUTO else AboutDeviceNameMode.CUSTOM)
    }
    var customDraft by rememberSaveable(initialOverride) {
        mutableStateOf(initialOverride.ifBlank { detectedName })
    }
    val valid = mode == AboutDeviceNameMode.AUTO || customDraft.trim().isNotEmpty()
    val shape = RoundedCornerShape(radii.inner)

    Dialog(
        title = "Marketing name",
        subtitle = "Auto uses the device registry or override manually",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Save",
                testTag = "about_device_name_save_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.Check,
                enabled = valid,
                onClick = {
                    val result = if (mode == AboutDeviceNameMode.AUTO) "" else customDraft.trim().take(40)
                    onSave(result)
                }
            )
        },
        dismissButton = {
            InkButton(
                text = "Cancel",
                testTag = "about_device_name_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        Segmented(
            options = AboutDeviceNameMode.entries.map { it to it.label },
            selected = mode,
            onSelect = { mode = it },
            testTagPrefix = "about_device_name_mode"
        )
        Spacer(Modifier.height(spacing.gap))
        if (mode == AboutDeviceNameMode.AUTO) {
            Text(
                text = "Auto-detected: $detectedName",
                style = typography.body,
                color = colors.ink
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(shape)
                    .background(colors.well, shape)
                    .controlOutline(shape)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (customDraft.isEmpty()) {
                        Text(
                            text = "Custom device name",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                    BasicTextField(
                        value = customDraft,
                        onValueChange = { customDraft = it.take(40) },
                        singleLine = true,
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.signal),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (valid) onSave(customDraft.trim().take(40))
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_device_name_input")
                    )
                }
                if (customDraft.isNotEmpty()) {
                    Spacer(Modifier.width(spacing.xs))
                    InkButton(
                        text = "Clear",
                        testTag = "about_device_name_clear_btn",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Close,
                        contentDescription = "Clear device name",
                        hue = colors.surface,
                        onClick = { customDraft = "" },
                        modifier = Modifier.size(sizes.shapeTileSmall)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportExportConfirmSheet(
    action: ReportExportAction,
    hasSavedImei: Boolean,
    onConfirm: (includeImei: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val isShare = action == ReportExportAction.SHARE
    val actionWord = if (isShare) "Share" else "Copy"

    Sheet(
        onDismiss = onDismiss,
        title = "$actionWord device report",
        subtitle = "IMEI exclusion policy",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("about_report_confirm_sheet")) {
            Text(
                text = if (hasSavedImei) {
                    "Your saved IMEI numbers are excluded by default so sensitive identifiers are not copied or shared unintentionally."
                } else {
                    "This report includes device identity, software, build, and hardware details. Serial and IMEI remain excluded."
                },
                style = typography.body,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = if (hasSavedImei) "$actionWord without IMEI" else "$actionWord report",
                    testTag = "about_report_exclude_imei_btn",
                    variant = InkButtonVariant.INK,
                    icon = if (isShare) Icons.Rounded.Share else Icons.Rounded.ContentCopy,
                    onClick = { onConfirm(false) },
                    modifier = Modifier.weight(1f)
                )
                if (hasSavedImei) {
                    InkButton(
                        text = "Include IMEI",
                        testTag = "about_report_include_imei_btn",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.warn,
                        onClick = { onConfirm(true) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SystemUiDebugSheet(
    identity: DeviceIdentitySnapshot,
    onCopyAll: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val props = identity.brandProps
    val copyPayload = remember(identity.systemUi, identity.brandName, props) {
        buildString {
            appendLine("System UI: ${identity.systemUi}")
            appendLine("Brand / Mfg: ${identity.brandName} / ${identity.manufacturerName}")
            props.forEach { (k, v) -> appendLine("[$k]: [$v]") }
        }.trim()
    }

    Sheet(
        onDismiss = onDismiss,
        title = "System UI Detection Debug",
        subtitle = "Detected: ${identity.systemUi} · Brand: ${identity.brandName.ifBlank { identity.manufacturerName }}",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("system_ui_debug_sheet")) {
            if (props.isEmpty()) {
                Text(
                    text = "No getprop entries matching '${identity.brandName}' found on this runtime.",
                    style = typography.body,
                    color = colors.muted
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    items(props, key = { it.first }) { (key, value) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(radii.inner))
                                .background(colors.well, RoundedCornerShape(radii.inner))
                                .padding(horizontal = spacing.sm, vertical = spacing.sm)
                        ) {
                            Text(
                                text = key,
                                style = typography.label,
                                color = colors.muted
                            )
                            Text(
                                text = value,
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Copy (${props.size} properties)",
                testTag = "system_ui_debug_copy_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.ContentCopy,
                onClick = { onCopyAll(copyPayload) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
