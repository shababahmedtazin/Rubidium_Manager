package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow

@Composable
fun ScreenPlateHero(
    screen: ScreenTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    val isUnsupported = availability is LabAvailability.Unsupported
    val heroText = if (isUnsupported) "—" else "${screen.currentRefreshHz}"
    val heroSub = when (availability) {
        LabAvailability.Unsupported -> "Not on this device"
        is LabAvailability.Limited -> "${screen.resolutionPx.substringBefore(" (")} · Limited panel probe"
        is LabAvailability.NeedsPermission -> screen.resolutionPx.substringBefore(" (")
        LabAvailability.Available -> screen.resolutionPx.substringBefore(" (")
    }

    Numeral(
        text = heroText,
        unit = if (isUnsupported) null else "Hz",
        size = NumeralSize.TITLE_32,
        color = fg
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = heroSub,
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.screenModuleItems(
    screen: ScreenTelemetry,
    onOpenDisplayTests: () -> Unit,
    onOpenCalibration: () -> Unit,
    onStartRefreshRateTest: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = screen.availability
    if (avail is LabAvailability.Unsupported) return

    item(key = "screen_summary_actions") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing

        Panel(testTag = "screen_summary_panel") {
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Resolution", screen.resolutionPx.substringBefore(" px")),
                    DefinitionItem("Density", screen.densityLabel.substringBefore(" ·")),
                    DefinitionItem("Refresh rate", "${screen.currentRefreshHz} Hz")
                ),
                columns = 3
            )
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Refresh rate test",
                    testTag = "screen_refresh_rate_test_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.Speed,
                    onClick = onStartRefreshRateTest
                )
                InkButton(
                    text = "Display tests",
                    testTag = "screen_display_tests_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.DisplaySettings,
                    onClick = onOpenDisplayTests
                )
                InkButton(
                    text = "Calibration",
                    testTag = "screen_calibration_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Tune,
                    onClick = onOpenCalibration
                )
            }
        }
    }

    item(key = "screen_phone_outline") {
        ScreenPhoneOutlinePanel(screen = screen)
    }

    item(key = "screen_geometry_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Resolution & Physical Geometry",
            testTag = "screen_geometry_group"
        ) {
            SpecRow(
                label = "Resolution (px)",
                value = screen.resolutionPx,
                testTag = "screen_resolution_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Aspect ratio",
                value = screen.aspectRatioLabel,
                testTag = "screen_aspect_ratio_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Diagonal",
                value = screen.diagonalLabel,
                testTag = "screen_diagonal_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Physical dimensions",
                value = screen.physicalDimensionsMm,
                testTag = "screen_physical_dimensions_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Density (dpi + bucket)",
                value = screen.densityLabel,
                testTag = "screen_density_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "X DPI",
                value = screen.xDpi,
                testTag = "screen_xdpi_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Y DPI",
                value = screen.yDpi,
                testTag = "screen_ydpi_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "PPI",
                value = screen.ppi,
                testTag = "screen_ppi_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "screen_refresh_panel_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Refresh Rate & Panel",
            infoTitle = "Variable refresh rate & panel type",
            infoBody = screen.panelTypeExplanation,
            onOpenInfo = onOpenInfo,
            testTag = "screen_refresh_panel_group"
        ) {
            SpecRow(
                label = "Current refresh rate",
                value = "${screen.currentRefreshHz} Hz",
                testTag = "screen_current_hz_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Adaptive / VRR",
                value = screen.adaptiveVrrLabel,
                testTag = "screen_vrr_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_supported_modes_section"),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = "Supported refresh modes",
                    style = typography.label,
                    color = colors.muted
                )
                ChipFlow(
                    labels = screen.supportedModes,
                    selectedLabel = "${screen.currentRefreshHz} Hz (Active)",
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "screen_mode_chip",
                    onChipClick = { mode ->
                        onShowToast("Display mode: $mode")
                    }
                )
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_display_modes_list"),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = "Supported display modes",
                    style = typography.label,
                    color = colors.muted
                )
                screen.displayModeStrings.forEachIndexed { idx, modeLine ->
                    if (idx > 0) {
                        Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                    }
                    SpecRow(
                        label = if (idx == 0) "Active mode" else "Mode ${idx + 1}",
                        value = modeLine,
                        testTag = "screen_display_mode_row_$idx",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Panel type",
                value = screen.panelTypeEstimated,
                testTag = "screen_panel_type",
                availability = avail,
                alwaysMarkLimited = true,
                infoExplanation = screen.panelTypeExplanation,
                onInfoClick = {
                    onOpenInfo("Panel type (Estimated)", screen.panelTypeExplanation)
                },
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "screen_color_hdr_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Color Gamut & HDR",
            infoTitle = "HDR & wide color gamut",
            infoBody = "Wide Color / DCI-P3 covers a broader red-green triangle than sRGB. Peak nit targets above 1,000 nits apply to small HDR highlights.",
            onOpenInfo = onOpenInfo,
            testTag = "screen_color_hdr_group"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs)
                    .testTag("screen_wide_gamut_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Wide color gamut",
                        style = typography.label,
                        color = colors.muted
                    )
                    Text(
                        text = screen.wideColorGamutLabel,
                        style = typography.body,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = if (screen.wideColorGamutSupported) "Supported" else "Not supported",
                    hue = if (screen.wideColorGamutSupported) colors.cleanHue else colors.well,
                    testTag = "screen_wide_gamut_pill"
                )
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = "Color gamut",
                    style = typography.label,
                    color = colors.muted
                )
                ChipFlow(
                    labels = screen.colorGamuts,
                    selectedLabel = screen.activeGamut,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "screen_gamut_chip",
                    onChipClick = { gamut ->
                        onShowToast("$gamut gamut supported")
                    }
                )
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_hdr_formats_row"),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = "Supported HDR formats",
                    style = typography.label,
                    color = colors.muted
                )
                ChipFlow(
                    labels = screen.hdrFormats,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "screen_hdr_chip",
                    onChipClick = { fmt ->
                        onShowToast("$fmt supported")
                    }
                )
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Max luminance",
                value = screen.hdrMaxLuminance,
                testTag = "screen_hdr_max_lum",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Average luminance",
                value = screen.hdrAverageLuminance,
                testTag = "screen_hdr_avg_lum",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Min luminance",
                value = screen.hdrMinLuminance,
                testTag = "screen_hdr_min_lum",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "screen_edid_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val edidExplanation =
            "Internal MIPI DSI panels do not expose full EDID blocks to user-space Android apps. Model and manufacturing week are estimated from panel metadata."
        SpecGroup(
            title = "EDID",
            infoTitle = "Panel EDID metadata",
            infoBody = edidExplanation,
            onOpenInfo = onOpenInfo,
            testTag = "screen_edid_group"
        ) {
            SpecRow(
                label = "Model",
                value = screen.edidModel,
                testTag = "screen_edid_model",
                availability = avail,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = edidExplanation,
                onInfoClick = { onOpenInfo("Limited: EDID Model", edidExplanation) },
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Build date",
                value = screen.edidBuildDate,
                testTag = "screen_edid_build_date",
                availability = avail,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = edidExplanation,
                onInfoClick = { onOpenInfo("Limited: EDID Build date", edidExplanation) },
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "screen_range_cutout_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Brightness, Cutout & Scale",
            testTag = "screen_range_cutout_group"
        ) {
            SpecRow(
                label = "Brightness range",
                value = screen.brightnessRange,
                testTag = "screen_brightness_range_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Cutout / insets",
                value = screen.cutoutAndInsets,
                testTag = "screen_cutout_insets_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Font scale",
                value = screen.fontScaleLabel,
                testTag = "screen_font_scale_row",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    if (screen.advancedSpecs.isNotEmpty()) {
        item(key = "screen_advanced") {
            val colors = RubidiumTheme.colors
            val sizes = RubidiumTheme.sizes
            ExpandRow(
                title = "Advanced",
                subtitle = "${screen.advancedSpecs.size} panel metrics",
                initialExpanded = false,
                testTag = "screen_advanced_row"
            ) {
                screen.advancedSpecs.forEachIndexed { idx, row ->
                    if (idx > 0) {
                        Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                    }
                    SpecRow(
                        label = row.label,
                        value = row.value,
                        testTag = "screen_adv_${row.id}",
                        availability = avail,
                        isLimitedAffected = row.isLimitedAffected,
                        infoExplanation = row.infoExplanation,
                        onInfoClick = {
                            onOpenInfo(
                                row.label,
                                row.infoExplanation ?: "Estimated hardware panel property."
                            )
                        },
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenPhoneOutlinePanel(screen: ScreenTelemetry) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val aspect = (screen.widthPx.toFloat() / screen.heightPx.coerceAtLeast(1).toFloat())
        .coerceIn(0.35f, 0.75f)
    val outlineMinHeight = sizes.batteryArtHeight
    val outlineMinWidth = outlineMinHeight * aspect
    val resolutionShort = "${screen.heightPx} × ${screen.widthPx}"

    Panel(testTag = "screen_phone_outline_panel") {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = outlineMinWidth)
                    .heightIn(min = outlineMinHeight)
                    .testTag("screen_phone_outline_graphic"),
                contentAlignment = Alignment.Center
            ) {
                val frameColor = colors.ink
                val screenFill = colors.well
                val accentColor = colors.hardwareHue
                val strokeDp = sizes.focusRingStroke
                val outerRadiusDp = radii.inner
                val innerRadiusDp = radii.chip
                val dotOffsetDp = spacing.sm
                val dotRadiusDp = spacing.xs
                Canvas(modifier = Modifier.matchParentSize()) {
                    val strokePx = strokeDp.toPx()
                    val inset = strokePx * 1.5f
                    val outerRadius = outerRadiusDp.toPx()
                    val innerRadius = innerRadiusDp.toPx()

                    drawRoundRect(
                        color = screenFill,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                        cornerRadius = CornerRadius(innerRadius, innerRadius)
                    )
                    drawRoundRect(
                        color = frameColor,
                        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(outerRadius, outerRadius),
                        style = Stroke(width = strokePx)
                    )
                    drawCircle(
                        color = accentColor,
                        radius = dotRadiusDp.toPx(),
                        center = Offset(size.width * 0.5f, inset + dotOffsetDp.toPx())
                    )
                }
                Column(
                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = resolutionShort,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = screen.aspectRatioLabel,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "To-scale panel outline · ${screen.diagonalLabel} · ${screen.physicalDimensionsMm}",
                style = typography.label,
                color = colors.muted
            )
        }
    }
}
