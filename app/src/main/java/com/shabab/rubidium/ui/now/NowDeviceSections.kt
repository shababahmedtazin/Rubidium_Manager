package com.shabab.rubidium.ui.now

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@Composable
fun NowVitalsRow(
    uiState: NowUiState,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = RubidiumTheme.spacing

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = spacing.pagePadding)
            .testTag("now_vitals_row"),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        VitalStatCard(
            stat = uiState.vitalStorageFree,
            isLoading = uiState.isIdentityLoading,
            testTag = "now_vital_storage",
            onClick = { onNavigateTool("files") },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        VitalStatCard(
            stat = uiState.vitalRamFree,
            isLoading = uiState.isIdentityLoading,
            testTag = "now_vital_ram",
            onClick = { onNavigateTool("ram") },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        VitalStatCard(
            stat = uiState.vitalBattery,
            isLoading = uiState.isIdentityLoading,
            testTag = "now_vital_battery",
            onClick = { onNavigateTool("battery") },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        VitalStatCard(
            stat = uiState.vitalTemperature,
            isLoading = uiState.isIdentityLoading,
            testTag = "now_vital_temp",
            onClick = { onNavigateTool("thermal") },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun VitalStatCard(
    stat: VitalStatUi,
    isLoading: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val shape = RoundedCornerShape(radii.inner)

    Column(
        modifier = modifier
            .heightIn(min = sizes.vitalTileMinHeight)
            .clip(shape)
            .background(colors.surfaceTonal, shape)
            .controlOutline(shape)
            .inkPressable(
                testTag = testTag,
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.md),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(sizes.vitalSkeletonHeight)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(colors.well)
                    .testTag("${testTag}_skeleton")
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Numeral(
                    text = stat.value,
                    unit = stat.unit.takeIf { it.isNotEmpty() },
                    size = NumeralSize.VITAL_22,
                    color = colors.ink
                )
                if (stat.isCharging) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Charging",
                        tint = colors.signalText,
                        modifier = Modifier
                            .size(sizes.iconSm)
                            .testTag("${testTag}_charging_bolt")
                    )
                }
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stat.label,
            style = typography.label,
            color = colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun NowAboutDevicePanel(
    uiState: NowUiState,
    onCopyBuildNumber: (String) -> Unit,
    onCopyImei: (String) -> Unit,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onOpenAllDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        testTag = "now_about_device_panel",
        modifier = modifier.padding(horizontal = spacing.pagePadding)
    ) {
        SectionHeader(title = "About this device")
        Spacer(Modifier.height(spacing.md))

        AboutSpecRow(
            label = "Model",
            value = uiState.aboutModel,
            testTag = "now_about_model"
        )
        AboutSpecRow(
            label = "Memory",
            value = uiState.aboutMemory,
            testTag = "now_about_memory"
        )
        AboutSpecRow(
            label = "Android",
            value = uiState.aboutAndroid,
            testTag = "now_about_android"
        )
        AboutSpecRow(
            label = "System UI",
            value = uiState.aboutSystemUi,
            testTag = "now_about_system_ui"
        )
        AboutSpecRow(
            label = "Security patch",
            value = uiState.aboutSecurityPatch,
            testTag = "now_about_security_patch"
        )
        AboutSpecRow(
            label = "Build number",
            value = uiState.aboutBuildNumber,
            testTag = "now_about_build_number",
            onClick = if (uiState.aboutBuildNumber != "—") {
                { onCopyBuildNumber(uiState.aboutBuildNumber) }
            } else null
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = spacing.sm),
            color = colors.well
        )

        if (uiState.imei1.isEmpty() && uiState.imei2.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
                    .testTag("now_add_imei_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Add IMEI",
                    style = typography.label,
                    color = colors.muted
                )
                InkButton(
                    text = "Add IMEI",
                    testTag = "now_add_imei_btn",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.signalText,
                    onClick = onOpenAddImeiSheet
                )
            }
        } else {
            if (uiState.imei1.isNotEmpty()) {
                AboutImeiRow(
                    label = "IMEI 1",
                    rawImei = uiState.imei1,
                    revealed = uiState.imeiRevealed,
                    rowTestTag = "now_imei_1_row",
                    toggleTestTag = "now_imei_1_toggle",
                    onCopy = { onCopyImei(uiState.imei1) },
                    onToggleReveal = onToggleImeiReveal
                )
            }
            if (uiState.imei2.isNotEmpty()) {
                AboutImeiRow(
                    label = "IMEI 2",
                    rawImei = uiState.imei2,
                    revealed = uiState.imeiRevealed,
                    rowTestTag = "now_imei_2_row",
                    toggleTestTag = "now_imei_2_toggle",
                    onCopy = { onCopyImei(uiState.imei2) },
                    onToggleReveal = onToggleImeiReveal
                )
            }
        }

        Spacer(Modifier.height(spacing.xs))
        InkButton(
            text = "All details",
            testTag = "now_about_all_details_btn",
            variant = InkButtonVariant.TEXT,
            hue = colors.signalText,
            onClick = onOpenAllDetails,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AboutSpecRow(
    label: String,
    value: String,
    testTag: String,
    onClick: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val baseModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = sizes.minTouchTarget)
        .clip(RoundedCornerShape(radii.inner))
        .let { mod ->
            if (onClick != null) {
                mod.inkPressable(
                    testTag = testTag,
                    onClick = {
                        triggerHaptic(false)
                        onClick()
                    }
                )
            } else {
                mod.testTag(testTag)
            }
        }
        .padding(vertical = spacing.sm)

    Row(
        modifier = baseModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = typography.label,
            color = colors.muted,
            modifier = Modifier.weight(0.36f)
        )
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = value,
            style = typography.body,
            color = colors.ink,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.64f)
        )
    }
}

@Composable
private fun AboutImeiRow(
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

    val displayed = if (revealed) formatImeiSpaced(rawImei) else NowViewModel.MASKED_IMEI_PATTERN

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
                .padding(vertical = spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = displayed,
                style = typography.body,
                color = colors.ink,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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

private fun formatImeiSpaced(raw: String): String {
    val d = extractImeiDigits(raw)
    if (d.length != 15) return raw
    return "${d.substring(0, 4)} ${d.substring(4, 8)} ${d.substring(8, 12)} ${d.substring(12, 15)}"
}

@Composable
fun NowAddImeiSheet(
    initialImei1: String,
    initialImei2: String,
    onSave: (String, String) -> Unit,
    onOpenDialerFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var imei1Draft by rememberSaveable(initialImei1) { mutableStateOf(initialImei1) }
    var imei2Draft by rememberSaveable(initialImei2) { mutableStateOf(initialImei2) }

    val d1 = extractImeiDigits(imei1Draft)
    val d2 = extractImeiDigits(imei2Draft)
    val imei1Valid = d1.isEmpty() || isValidLuhnImei(imei1Draft)
    val imei2Valid = d2.isEmpty() || isValidLuhnImei(imei2Draft)
    val canSave = imei1Valid && imei2Valid && (d1.isNotEmpty() || d2.isNotEmpty())

    Sheet(
        onDismiss = onDismiss,
        title = "Add IMEI",
        subtitle = "Encrypted AES-GCM on-device",
        accentColor = colors.filesHue
    ) {
        Column(modifier = Modifier.testTag("now_add_imei_sheet")) {
            InkButton(
                text = "Show it on my phone",
                testTag = "now_imei_dial_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Dialpad,
                onClick = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#06#"))).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val launched = runCatching {
                        context.startActivity(intent)
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        onOpenDialerFeedback("Dialer unavailable on this device")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Some dialers need the call button pressed after *#06# opens.",
                style = typography.label,
                color = colors.muted
            )

            Spacer(Modifier.height(spacing.gap))

            Text(text = "IMEI 1", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            NowImeiInputField(
                value = imei1Draft,
                onValueChange = { imei1Draft = it.take(48) },
                placeholder = "15-digit IMEI (paste or spaces ok)",
                testTag = "now_imei1_input",
                imeAction = ImeAction.Next
            )
            if (d1.isNotEmpty() && !imei1Valid) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Invalid IMEI 1: enter 15 valid Luhn digits (${d1.length}/15)",
                    style = typography.label,
                    color = colors.danger,
                    modifier = Modifier.testTag("now_imei1_error")
                )
            }

            Spacer(Modifier.height(spacing.md))

            Text(text = "IMEI 2 (optional)", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            NowImeiInputField(
                value = imei2Draft,
                onValueChange = { imei2Draft = it.take(48) },
                placeholder = "Optional second SIM IMEI",
                testTag = "now_imei2_input",
                imeAction = ImeAction.Done,
                onDone = { if (canSave) onSave(imei1Draft, imei2Draft) }
            )
            if (d2.isNotEmpty() && !imei2Valid) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Invalid IMEI 2: enter 15 valid Luhn digits (${d2.length}/15)",
                    style = typography.label,
                    color = colors.danger,
                    modifier = Modifier.testTag("now_imei2_error")
                )
            }

            Spacer(Modifier.height(spacing.md))
            Text(
                text = "Android doesn't let apps read the IMEI, so it stays on this device, encrypted.",
                style = typography.label,
                color = colors.muted
            )

            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Save IMEI",
                testTag = "now_imei_save_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.Check,
                enabled = canSave,
                onClick = { onSave(imei1Draft, imei2Draft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
            )
        }
    }
}

@Composable
private fun NowImeiInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    imeAction: ImeAction,
    onDone: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val shape = RoundedCornerShape(radii.inner)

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
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = typography.body,
                    color = colors.muted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.signal),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(spacing.xs))
            InkButton(
                text = "Clear",
                testTag = "${testTag}_clear",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.Close,
                contentDescription = "Clear field",
                hue = colors.surface,
                onClick = { onValueChange("") },
                modifier = Modifier.size(sizes.shapeTileSmall)
            )
        }
    }
}

private data class SystemShortcutTarget(
    val id: String,
    val label: String,
    val primaryAction: String,
    val fallbackAction: String = Settings.ACTION_SETTINGS
)

@Composable
fun NowSystemShortcutsRow(
    onLaunchFailed: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes

    val shortcuts = listOf(
        SystemShortcutTarget(
            id = "dev_options",
            label = "Developer options",
            primaryAction = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            fallbackAction = Settings.ACTION_DEVICE_INFO_SETTINGS
        ),
        SystemShortcutTarget(
            id = "battery",
            label = "Battery",
            primaryAction = Intent.ACTION_POWER_USAGE_SUMMARY,
            fallbackAction = Settings.ACTION_BATTERY_SAVER_SETTINGS
        ),
        SystemShortcutTarget(
            id = "storage",
            label = "Storage",
            primaryAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS
        ),
        SystemShortcutTarget(
            id = "app_list",
            label = "App list",
            primaryAction = Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
            fallbackAction = Settings.ACTION_APPLICATION_SETTINGS
        ),
        SystemShortcutTarget(
            id = "display",
            label = "Display",
            primaryAction = Settings.ACTION_DISPLAY_SETTINGS
        )
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("now_system_shortcuts_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        SectionHeader(
            title = "System shortcuts",
            modifier = Modifier.padding(horizontal = spacing.pagePadding)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = spacing.pagePadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            items(shortcuts, key = { it.id }) { item ->
                Chip(
                    label = item.label,
                    selected = false,
                    testTag = "now_shortcut_${item.id}",
                    onClick = { launchSystemSettings(context, item, onLaunchFailed) },
                    modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                )
            }
        }
    }
}

private fun launchSystemSettings(
    context: Context,
    target: SystemShortcutTarget,
    onLaunchFailed: (String) -> Unit
) {
    val actions = listOf(target.primaryAction, target.fallbackAction, Settings.ACTION_SETTINGS).distinct()
    for (action in actions) {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return
        }
    }
    onLaunchFailed("Unable to open ${target.label}")
}
