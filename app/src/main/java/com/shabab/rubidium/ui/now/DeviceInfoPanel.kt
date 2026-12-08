package com.shabab.rubidium.ui.now

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.real.deviceart.DeviceArtSide
import com.shabab.rubidium.data.real.deviceart.DeviceArtStore
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.domain.FormatUtils.withTabularFigures
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

@Composable
fun DeviceInfoAccordionSection(
    uiState: NowUiState,
    onCopyBuildNumber: (String) -> Unit,
    onCopyImei: (String) -> Unit,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onOpenAllDetails: () -> Unit,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (motion.isReducedMotion) snap() else motion.expressiveSpring(),
        label = "device_info_chevron"
    )

    val buttonShape = RoundedCornerShape(radii.pill)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(buttonShape)
                .background(colors.surface, buttonShape)
                .controlOutline(buttonShape)
                .inkPressable(
                    testTag = "home_device_info_toggle",
                    role = Role.Button,
                    onClick = { expanded = !expanded }
                )
                .padding(horizontal = spacing.gap, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(sizes.iconSm)
                )
                Text(
                    text = "Device info",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse device info" else "Expand device info",
                tint = colors.ink,
                modifier = Modifier
                    .size(sizes.iconSize)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (motion.isReducedMotion) {
                fadeIn()
            } else {
                expandVertically(
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f)
                ) + fadeIn()
            },
            exit = if (motion.isReducedMotion) {
                fadeOut()
            } else {
                shrinkVertically(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
                ) + fadeOut()
            }
        ) {
            DeviceInfoPanel(
                uiState = uiState,
                onCopyBuildNumber = onCopyBuildNumber,
                onCopyImei = onCopyImei,
                onToggleImeiReveal = onToggleImeiReveal,
                onOpenAddImeiSheet = onOpenAddImeiSheet,
                onOpenAllDetails = onOpenAllDetails,
                onNavigateTool = onNavigateTool
            )
        }
    }
}

@Composable
fun DeviceInfoPanel(
    uiState: NowUiState,
    onCopyBuildNumber: (String) -> Unit,
    onCopyImei: (String) -> Unit,
    onToggleImeiReveal: () -> Unit,
    onOpenAddImeiSheet: () -> Unit,
    onOpenAllDetails: () -> Unit,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    // W10.5 — "Add my own photos": the Photo Picker copies the chosen
    // image into filesDir/device_art/ (DeviceArtStore), downscaled to
    // <=1200 px WebP; DeviceArt reloads via artNonce. The panel has no
    // snackbar callback, so save/reset feedback is a plain line under
    // the buttons. Nothing here touches the bundled catalog.
    val context = LocalContext.current
    val artScope = rememberCoroutineScope()
    val artStore = remember(context) { DeviceArtStore(context.applicationContext) }
    var artNonce by remember { mutableIntStateOf(0) }
    var artMessage by remember { mutableStateOf("") }
    var hasUserArt by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.aboutModel, artNonce) {
        hasUserArt = artStore.hasUserPhotos(uiState.aboutModel)
    }
    val pickFrontPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        artScope.launch {
            val ok = artStore.saveUserPhoto(uri, DeviceArtSide.FRONT, uiState.aboutModel)
            artMessage = if (ok) "Front photo saved" else "Couldn't use that image"
            if (ok) artNonce++
        }
    }
    val pickBackPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        artScope.launch {
            val ok = artStore.saveUserPhoto(uri, DeviceArtSide.BACK, uiState.aboutModel)
            artMessage = if (ok) "Back photo saved" else "Couldn't use that image"
            if (ok) artNonce++
        }
    }

    val ramStorageText = remember(uiState.aboutMemory) {
        val raw = uiState.aboutMemory
        if (raw != "—" && !raw.contains("Estimated", ignoreCase = true)) {
            "$raw (Estimated)"
        } else {
            raw
        }
    }

    val securityPatchDisplay = remember(uiState.aboutSecurityPatch) {
        val raw = uiState.aboutSecurityPatch.trim()
        val parsed = runCatching { LocalDate.parse(raw) }.getOrNull()
        if (parsed != null) {
            val ageDays = ChronoUnit.DAYS.between(parsed, LocalDate.now()).coerceAtLeast(0L)
            "$raw · ${FormatUtils.relativeTimeFromDays(ageDays)}"
        } else {
            raw
        }
    }

    val storageVitalDisplay = remember(uiState.vitalStorageFree, uiState.storageTotalBytes, uiState.storageUsedBytes) {
        formatByteVitalStat(
            stat = uiState.vitalStorageFree,
            fallbackBytes = (uiState.storageTotalBytes - uiState.storageUsedBytes).takeIf { uiState.storageTotalBytes > 0L }
        )
    }
    val ramVitalDisplay = remember(uiState.vitalRamFree) {
        formatByteVitalStat(stat = uiState.vitalRamFree, fallbackBytes = null)
    }
    val batteryVitalDisplay = remember(uiState.vitalBattery) {
        val parsed = uiState.vitalBattery.value.toFloatOrNull()
        if (parsed != null) {
            uiState.vitalBattery.copy(
                value = FormatUtils.integer(parsed.toInt()),
                unit = "%"
            )
        } else {
            uiState.vitalBattery
        }
    }
    val tempVitalDisplay = remember(uiState.vitalTemperature, Formatters.useFahrenheit) {
        val parsed = uiState.vitalTemperature.value.toFloatOrNull()
        if (parsed != null) {
            val celsius = if (uiState.vitalTemperature.unit == "°F") {
                (parsed - 32f) * 5f / 9f
            } else {
                parsed
            }
            val (formattedVal, unit) = FormatUtils.temperatureValueAndUnit(
                celsius = celsius,
                useFahrenheit = Formatters.useFahrenheit,
                decimals = 0
            )
            uiState.vitalTemperature.copy(value = formattedVal, unit = unit)
        } else {
            uiState.vitalTemperature
        }
    }

    Panel(
        testTag = "home_device_info_panel",
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.Top
        ) {
            DeviceArt(
                modelName = uiState.aboutModel,
                brandHint = uiState.deviceDisplayName,
                reloadKey = artNonce,
                testTag = "home_device_art",
                modifier = Modifier
                    .weight(0.40f)
                    .height(220.dp)
            )
            Column(
                modifier = Modifier.weight(0.60f),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                KeyFactBlock(label = "Model", value = uiState.aboutModel, testTag = "home_fact_model")
                KeyFactBlock(label = "Android", value = uiState.aboutAndroid, testTag = "home_fact_android")
                KeyFactBlock(label = "System UI", value = uiState.aboutSystemUi, testTag = "home_fact_system_ui")
                KeyFactBlock(label = "RAM + storage", value = ramStorageText, testTag = "home_fact_memory")
                KeyFactBlock(label = "Security patch", value = securityPatchDisplay, testTag = "home_fact_patch")
            }
        }

        // W10.5 — own photos (Photo Picker) + Reset. The photos are
        // copied into filesDir/device_art/, never referenced, so they
        // survive the picker permission expiring.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InkButton(
                text = "Front photo",
                testTag = "home_device_art_front_btn",
                onClick = {
                    pickFrontPhoto.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                variant = InkButtonVariant.TEXT,
                compact = true
            )
            InkButton(
                text = "Back photo",
                testTag = "home_device_art_back_btn",
                onClick = {
                    pickBackPhoto.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                variant = InkButtonVariant.TEXT,
                compact = true
            )
            if (hasUserArt) {
                InkButton(
                    text = "Reset",
                    testTag = "home_device_art_reset_btn",
                    onClick = {
                        artScope.launch {
                            if (artStore.resetUserPhotos(uiState.aboutModel)) {
                                artMessage = "Photos removed — showing the drawn art"
                                artNonce++
                            }
                        }
                    },
                    variant = InkButtonVariant.TEXT,
                    compact = true
                )
            }
        }
        if (artMessage.isNotEmpty()) {
            Text(
                text = artMessage,
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.padding(top = spacing.xs)
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = spacing.md),
            color = colors.well
        )

        PanelActionRow(
            label = "Build number",
            value = uiState.aboutBuildNumber,
            testTag = "home_device_build_number",
            onClick = if (uiState.aboutBuildNumber != "—") {
                { onCopyBuildNumber(uiState.aboutBuildNumber) }
            } else null
        )

        if (uiState.imei1.isEmpty() && uiState.imei2.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
                    .testTag("home_add_imei_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "IMEI",
                    style = typography.label,
                    color = colors.muted
                )
                InkButton(
                    text = "Add IMEI",
                    testTag = "home_add_imei_btn",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.signalText,
                    onClick = onOpenAddImeiSheet
                )
            }
        } else {
            if (uiState.imei1.isNotEmpty()) {
                PanelImeiRow(
                    label = "IMEI 1",
                    rawImei = uiState.imei1,
                    revealed = uiState.imeiRevealed,
                    rowTestTag = "home_imei_1_row",
                    toggleTestTag = "home_imei_1_toggle",
                    onCopy = { onCopyImei(uiState.imei1) },
                    onToggleReveal = onToggleImeiReveal
                )
            }
            if (uiState.imei2.isNotEmpty()) {
                PanelImeiRow(
                    label = "IMEI 2",
                    rawImei = uiState.imei2,
                    revealed = uiState.imeiRevealed,
                    rowTestTag = "home_imei_2_row",
                    toggleTestTag = "home_imei_2_toggle",
                    onCopy = { onCopyImei(uiState.imei2) },
                    onToggleReveal = onToggleImeiReveal
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                PanelVitalCell(
                    stat = storageVitalDisplay,
                    testTag = "home_panel_vital_storage",
                    onClick = { onNavigateTool("files") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                PanelVitalCell(
                    stat = ramVitalDisplay,
                    testTag = "home_panel_vital_ram",
                    onClick = { onNavigateTool("ram") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                PanelVitalCell(
                    stat = batteryVitalDisplay,
                    testTag = "home_panel_vital_battery",
                    onClick = { onNavigateTool("battery") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                PanelVitalCell(
                    stat = tempVitalDisplay,
                    testTag = "home_panel_vital_temp",
                    onClick = { onNavigateTool("thermal") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))

        InkButton(
            text = "All details",
            testTag = "home_device_all_details_btn",
            variant = InkButtonVariant.TEXT,
            hue = colors.signalText,
            onClick = onOpenAllDetails,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun KeyFactBlock(
    label: String,
    value: String,
    testTag: String
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography

    Column(modifier = Modifier.testTag(testTag)) {
        Text(
            text = label,
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = typography.body.withTabularFigures(),
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PanelActionRow(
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

    val mod = Modifier
        .fillMaxWidth()
        .heightIn(min = sizes.minTouchTarget)
        .clip(RoundedCornerShape(radii.inner))
        .let { m ->
            if (onClick != null) {
                m.inkPressable(
                    testTag = testTag,
                    onClick = {
                        triggerHaptic(false)
                        onClick()
                    }
                )
            } else {
                m.testTag(testTag)
            }
        }
        .padding(vertical = spacing.sm)

    Row(
        modifier = mod,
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
            text = value,
            style = typography.body,
            color = colors.ink,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.62f)
        )
    }
}

@Composable
private fun PanelImeiRow(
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

    val displayed = if (revealed) formatSpacedImei(rawImei) else NowViewModel.MASKED_IMEI_PATTERN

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

@Composable
private fun PanelVitalCell(
    stat: VitalStatUi,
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
            .inkPressable(testTag = testTag, onClick = onClick)
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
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
                    modifier = Modifier.size(sizes.iconSm)
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stat.label,
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatByteVitalStat(
    stat: VitalStatUi,
    fallbackBytes: Long?
): VitalStatUi {
    val parsedNum = stat.value.replace(",", ".").toDoubleOrNull()
    val bytes: Long? = when {
        parsedNum != null && stat.unit.equals("GB", ignoreCase = true) ->
            (parsedNum * 1_000_000_000.0).toLong()
        parsedNum != null && stat.unit.equals("MB", ignoreCase = true) ->
            (parsedNum * 1_000_000.0).toLong()
        else -> fallbackBytes?.takeIf { it > 0L }
    }
    if (bytes == null) return stat
    val (formattedVal, unit) = FormatUtils.bytesValueAndUnit(bytes)
    return stat.copy(value = formattedVal, unit = unit)
}

private fun formatSpacedImei(raw: String): String {
    val d = extractImeiDigits(raw)
    if (d.length != 15) return raw
    return "${d.substring(0, 4)} ${d.substring(4, 8)} ${d.substring(8, 12)} ${d.substring(12, 15)}"
}
