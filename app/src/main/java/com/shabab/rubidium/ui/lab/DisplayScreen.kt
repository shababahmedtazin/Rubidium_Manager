package com.shabab.rubidium.ui.lab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.data.model.SystemBrightnessState
import com.shabab.rubidium.data.real.display.DisplayMath
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.DisplayTestColorTokens
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplayScreen(
    viewModel: DisplayViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    hasWriteSettingsPermission: Boolean = true,
    onRequestWriteSettingsPermission: (() -> Unit)? = null,
    initialSection: String? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val plateHue = colors.hardwareHue

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    LaunchedEffect(initialSection) {
        when (initialSection?.uppercase()) {
            "CALIBRATION" -> listState.scrollToItem(2)
            "TESTS" -> listState.scrollToItem(4)
        }
    }

    BackHandler(enabled = uiState.showSaveDialog || uiState.activeTest != null) {
        if (uiState.showSaveDialog) {
            viewModel.closeSaveDialog()
        } else {
            viewModel.exitTest()
        }
    }

    InkLazyScaffold(
        title = stringResource(R.string.lab_display),
        overline = "${uiState.panel.diagonal} · ${uiState.panel.gamut}",
        plateHue = plateHue,
        collapseOnScroll = true,
        titleTestTag = "display_title",
        includeDockClearance = false,
        verticalSpacing = spacing.sectionGap,
        listState = listState,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back to Tools",
                testTag = "display_back_btn",
                onClick = onBack
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Numeral(
                    text = uiState.panel.refreshRate.substringBefore(" "),
                    unit = "Hz",
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Text(
                    text = uiState.calibration.savedProfileName,
                    style = typography.label,
                    color = colors.mutedOn(plateHue, fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = spacing.sm)
                )
            }
        },
        modifier = modifier.toolSharedBounds("tool_display")
    ) {
        item(key = "display_panel_info") {
            PanelInfoSection(panel = uiState.panel)
        }

        item(key = "display_calibration_preview") {
            CalibrationLivePreviewPanel(calibration = uiState.calibration)
        }

        item(key = "display_calibration") {
            CalibrationSection(
                calibration = uiState.calibration,
                onApplyPreset = viewModel::applyPreset,
                onUpdate = viewModel::updateCalibration,
                onOpenSave = viewModel::openSaveDialog,
                onReset = viewModel::resetCalibration
            )
        }

        item(key = "display_system_brightness") {
            SystemBrightnessSection(
                brightness = uiState.brightness,
                hasWriteSettingsPermission = hasWriteSettingsPermission,
                onRequestWriteSettingsPermission = onRequestWriteSettingsPermission,
                onSetBrightness = viewModel::setSystemBrightness,
                onSetAuto = viewModel::setSystemBrightnessAuto
            )
        }

        item(key = "display_tests") {
            FullscreenTestsSection(onStartTest = viewModel::startTest)
        }
    }

    uiState.activeTest?.let { pattern ->
        DisplayFullscreenTestOverlay(
            pattern = pattern,
            onNextTest = viewModel::nextTest,
            onExit = viewModel::exitTest
        )
    }

    if (uiState.showSaveDialog) {
        SaveProfileDialog(
            initialName = uiState.calibration.savedProfileName,
            onConfirm = viewModel::saveProfile,
            onDismiss = viewModel::closeSaveDialog
        )
    }
}

@Composable
private fun PanelInfoSection(panel: DisplayPanelInfo) {
    val spacing = RubidiumTheme.spacing

    Panel(testTag = "display_panel_info_card") {
        SectionHeader(title = "Panel Specifications")
        Spacer(Modifier.height(spacing.gap))
        DefinitionGrid(
            items = listOf(
                DefinitionItem("Resolution", panel.resolution),
                DefinitionItem("Density", panel.density),
                DefinitionItem("Refresh rate", panel.refreshRate),
                DefinitionItem("HDR support", panel.hdr),
                DefinitionItem("Color gamut", panel.gamut),
                DefinitionItem("Panel type", panel.diagonal)
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalibrationLivePreviewPanel(calibration: DisplayCalibration) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    // W4.3 — the preview is the calibration matrix itself, applied as a
    // ColorMatrix RenderEffect over the whole panel (API 31+, minSdk 31),
    // instead of the old per-channel approximation. Sliders feed
    // DisplayMath.buildCalibrationMatrix; identity at default values.
    val matrix = remember(calibration) {
        ColorMatrix(DisplayMath.buildCalibrationMatrix(calibration))
    }
    val renderEffect = remember(matrix) {
        // Compose's RenderEffect has no color-filter factory: build
        // the platform effect (API 31+, minSdk 31) and convert it.
        android.graphics.RenderEffect.createColorFilterEffect(
            ColorFilter.colorMatrix(matrix).asAndroidColorFilter()
        ).asComposeRenderEffect()
    }

    val swatches = listOf(
        colors.appsHue,
        colors.hardwareHue,
        colors.cleanHue,
        colors.filesHue,
        colors.signal,
        colors.ink
    )

    Panel(
        hue = colors.surface,
        testTag = "display_live_preview_panel",
        modifier = Modifier.graphicsLayer { this.renderEffect = renderEffect }
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = "Live Calibration Preview",
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = calibration.savedAtLabel,
                style = typography.label,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(spacing.gap))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.shapeTileSmall)
                .clip(RoundedCornerShape(radii.chip)),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            swatches.forEach { swatch ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(radii.chip))
                        .background(swatch)
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.segBarHeight)
                .clip(RoundedCornerShape(radii.badge)),
            horizontalArrangement = Arrangement.spacedBy(sizes.segBarGap)
        ) {
            val steps = 8
            for (i in 0 until steps) {
                val t = i / (steps - 1).toFloat()
                val stepColor = lerp(
                    DisplayTestColorTokens.pureBlack,
                    DisplayTestColorTokens.pureWhite,
                    t
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(radii.badge))
                        .background(stepColor)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalibrationSection(
    calibration: DisplayCalibration,
    onApplyPreset: (DisplayPreset) -> Unit,
    onUpdate: ((DisplayCalibration) -> DisplayCalibration) -> Unit,
    onOpenSave: () -> Unit,
    onReset: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    Panel(testTag = "display_calibration_card") {
        SectionHeader(
            title = "Color Calibration",
            actionLabel = calibration.savedProfileName,
            actionColor = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        // W4.3 — preview-only banner: Android gives apps no API to change
        // system colours, so these sliders shape the preview card above
        // and are saved as a profile — they never touch the system panel.
        Text(
            text = "Preview only — Android doesn't let apps change system colours. " +
                "These sliders shape the preview above and save as a profile.",
            style = typography.label,
            color = colors.muted,
            modifier = Modifier.testTag("display_preview_only_text")
        )
        Spacer(Modifier.height(spacing.md))

        Text(
            text = "Presets",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            DisplayPreset.entries.forEach { preset ->
                Chip(
                    label = preset.label,
                    selected = calibration.activePreset == preset,
                    onClick = { onApplyPreset(preset) },
                    testTag = "display_preset_${preset.name.lowercase()}",
                    leadingDotColor = if (calibration.activePreset == preset) accent else null
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            CalibrationSliderRow(
                label = "Brightness",
                value = calibration.brightness,
                accentColor = accent,
                testTag = "slider_brightness",
                onValueChange = { v -> onUpdate { it.copy(brightness = v) } }
            )
            CalibrationSliderRow(
                label = "Warmth",
                value = calibration.warmth,
                accentColor = colors.filesHue,
                testTag = "slider_warmth",
                onValueChange = { v -> onUpdate { it.copy(warmth = v) } }
            )
            CalibrationSliderRow(
                label = "Red tint",
                value = calibration.redTint,
                accentColor = colors.danger,
                testTag = "slider_red_tint",
                onValueChange = { v -> onUpdate { it.copy(redTint = v) } }
            )
            CalibrationSliderRow(
                label = "Green tint",
                value = calibration.greenTint,
                accentColor = colors.cleanHue,
                testTag = "slider_green_tint",
                onValueChange = { v -> onUpdate { it.copy(greenTint = v) } }
            )
            CalibrationSliderRow(
                label = "Blue tint",
                value = calibration.blueTint,
                accentColor = colors.appsHue,
                testTag = "slider_blue_tint",
                onValueChange = { v -> onUpdate { it.copy(blueTint = v) } }
            )
            CalibrationSliderRow(
                label = "Saturation",
                value = calibration.saturation,
                accentColor = accent,
                testTag = "slider_saturation",
                onValueChange = { v -> onUpdate { it.copy(saturation = v) } }
            )
            CalibrationSliderRow(
                label = "Contrast",
                value = calibration.contrast,
                accentColor = colors.hardwareHue,
                testTag = "slider_contrast",
                onValueChange = { v -> onUpdate { it.copy(contrast = v) } }
            )
            CalibrationSliderRow(
                label = "Gamma",
                value = calibration.gamma,
                accentColor = colors.signal,
                testTag = "slider_gamma",
                onValueChange = { v -> onUpdate { it.copy(gamma = v) } }
            )
        }

        Spacer(Modifier.height(spacing.gap))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Reset",
                testTag = "display_reset_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Refresh,
                onClick = onReset
            )
            InkButton(
                text = "Save profile",
                testTag = "display_save_profile_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.BookmarkAdd,
                onClick = onOpenSave
            )
        }
    }
}

@Composable
private fun SystemBrightnessSection(
    brightness: SystemBrightnessState,
    hasWriteSettingsPermission: Boolean,
    onRequestWriteSettingsPermission: (() -> Unit)?,
    onSetBrightness: (Int) -> Unit,
    onSetAuto: (Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    Panel(testTag = "display_system_brightness_card") {
        SectionHeader(title = "System Brightness")
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "The real screen brightness — this one does change the system. " +
                "Auto mode lets the light sensor decide; moving the slider switches to Manual.",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.gap))

        if (!brightness.canWrite && onRequestWriteSettingsPermission != null) {
            NeedsAccessRow(
                permissionTitle = "Modify system settings",
                reason = "Required to change the system brightness from the app.",
                worksWithoutIt = "The current brightness is still shown live; the slider stays read-only.",
                onGrant = onRequestWriteSettingsPermission,
                accentColor = accent,
                testTag = "display_write_settings_needs_access",
                grantTestTag = "display_write_settings_grant_btn"
            )
            Spacer(Modifier.height(spacing.md))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Chip(
                label = "Auto",
                selected = brightness.auto,
                onClick = { onSetAuto(true) },
                testTag = "display_brightness_mode_auto"
            )
            Chip(
                label = "Manual",
                selected = !brightness.auto,
                onClick = { onSetAuto(false) },
                testTag = "display_brightness_mode_manual"
            )
        }

        Spacer(Modifier.height(spacing.gap))

        CalibrationSliderRow(
            label = "Brightness",
            value = brightness.brightness01,
            accentColor = accent,
            testTag = "slider_system_brightness",
            onValueChange = { v ->
                onSetBrightness((v * 255f).roundToInt().coerceIn(0, 255))
            }
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = if (brightness.brightness255 < 0) {
                "System brightness unreadable · ${if (brightness.auto) "Auto" else "Manual"}"
            } else {
                "System ${brightness.brightness255} / 255 " +
                    "(${(brightness.brightness01 * 100f).roundToInt()}%) · " +
                    if (brightness.auto) "Auto" else "Manual"
            },
            style = typography.label,
            color = colors.muted,
            modifier = Modifier.testTag("display_system_brightness_value")
        )
    }
}

@Composable
private fun CalibrationSliderRow(
    label: String,
    value: Float,
    accentColor: Color,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = typography.panelTitle,
                color = colors.ink
            )
        }
        InkSlider(
            value = value,
            onValueChange = onValueChange,
            testTag = testTag,
            onColor = accentColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullscreenTestsSection(
    onStartTest: (DisplayTestPattern) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var showSolidFields by remember { mutableStateOf(false) }

    Panel(testTag = "display_fullscreen_tests_card") {
        SectionHeader(title = "Fullscreen Screen Tests")
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Tap any test to launch edge-to-edge pattern. Tap pattern to advance, Back to exit.",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.gap))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Dead-pixel",
                testTag = "test_btn_dead_pixel",
                variant = InkButtonVariant.INK,
                onClick = { onStartTest(DisplayTestPattern.DEAD_PIXEL_RED) }
            )
            InkButton(
                text = "Banding",
                testTag = "test_btn_banding",
                variant = InkButtonVariant.QUIET,
                onClick = { onStartTest(DisplayTestPattern.BANDING) }
            )
            InkButton(
                text = "Grayscale steps",
                testTag = "test_btn_grayscale",
                variant = InkButtonVariant.QUIET,
                onClick = { onStartTest(DisplayTestPattern.GRAYSCALE) }
            )
            InkButton(
                text = "Color bars",
                testTag = "test_btn_color_bars",
                variant = InkButtonVariant.QUIET,
                onClick = { onStartTest(DisplayTestPattern.COLOR_BARS) }
            )
            InkButton(
                text = "Multi-touch grid",
                testTag = "test_btn_multitouch",
                variant = InkButtonVariant.QUIET,
                onClick = { onStartTest(DisplayTestPattern.MULTITOUCH) }
            )
            InkButton(
                text = "Refresh-rate bar",
                testTag = "test_btn_refresh_rate",
                variant = InkButtonVariant.QUIET,
                onClick = { onStartTest(DisplayTestPattern.REFRESH_RATE) }
            )
        }

        Spacer(Modifier.height(spacing.sm))
        InkButton(
            text = if (showSolidFields) "Hide solid color fields" else "More: Solid color fields",
            testTag = "display_solid_fields_toggle",
            variant = InkButtonVariant.TEXT,
            hue = colors.signalText,
            onClick = { showSolidFields = !showSolidFields }
        )

        AnimatedVisibility(visible = showSolidFields) {
            Column {
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    listOf(
                        DisplayTestPattern.DEAD_PIXEL_RED to "Red",
                        DisplayTestPattern.DEAD_PIXEL_GREEN to "Green",
                        DisplayTestPattern.DEAD_PIXEL_BLUE to "Blue",
                        DisplayTestPattern.DEAD_PIXEL_WHITE to "White",
                        DisplayTestPattern.DEAD_PIXEL_BLACK to "Black"
                    ).forEach { (pattern, shortLabel) ->
                        Chip(
                            label = shortLabel,
                            selected = false,
                            onClick = { onStartTest(pattern) },
                            testTag = "test_pill_${shortLabel.lowercase()}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveProfileDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var draftName by remember(initialName) { mutableStateOf(initialName) }

    Dialog(
        title = "Save Display Profile",
        subtitle = "Store current warmth, RGB tint, gamma & brightness preset",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Save",
                testTag = "save_profile_confirm",
                variant = InkButtonVariant.INK,
                onClick = { onConfirm(draftName) }
            )
        },
        dismissButton = {
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "save_profile_cancel",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
                .padding(spacing.gap)
        ) {
            BasicTextField(
                value = draftName,
                onValueChange = { draftName = it },
                singleLine = true,
                textStyle = typography.panelTitle.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.signalText),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
