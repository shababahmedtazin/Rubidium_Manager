package com.shabab.rubidium.ui.lab.modules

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.Camera2SupportLevel
import com.shabab.rubidium.data.model.CameraLensSpec
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun CameraPlateHero(
    camera: CameraTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    val isUnsupported = availability is LabAvailability.Unsupported
    val heroText = if (isUnsupported) "—" else "${camera.logicalCameraCount} cameras"

    Numeral(
        text = heroText,
        size = NumeralSize.TITLE_32,
        color = fg
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) "Not on this device" else camera.headlineSummary,
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun cameraSupportHue(level: Camera2SupportLevel): Color {
    val colors = RubidiumTheme.colors
    return when (level) {
        Camera2SupportLevel.LEVEL_3 -> colors.cleanHue
        Camera2SupportLevel.FULL -> colors.appsHue
        Camera2SupportLevel.LIMITED -> colors.filesHue
        Camera2SupportLevel.LEGACY -> colors.warn
        Camera2SupportLevel.EXTERNAL -> colors.filesHue
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.cameraModuleItems(
    camera: CameraTelemetry,
    selectedLensId: String,
    flashlightOn: Boolean,
    onSelectLens: (String) -> Unit,
    onToggleFlashlight: (Boolean) -> Unit,
    onOpenPreviewPermissionSheet: () -> Unit,
    onCopyCameraSpecs: (CameraLensSpec) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = camera.availability
    if (avail is LabAvailability.Unsupported) return
    val lens = camera.lenses.firstOrNull { it.id == selectedLensId } ?: camera.lenses.firstOrNull() ?: return

    item(key = "camera_hardware_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Hardware",
            testTag = "camera_hardware_group"
        ) {
            ExpandRow(
                title = "Supported sensors (${camera.supportedSensors.size})",
                subtitle = "Detected physical image sensor models",
                initialExpanded = false,
                testTag = "camera_supported_sensors_expand"
            ) {
                camera.supportedSensors.forEachIndexed { idx, sensorModel ->
                    if (idx > 0) {
                        Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                    }
                    SpecRow(
                        label = "Sensor ${idx + 1}",
                        value = sensorModel,
                        testTag = "camera_supported_sensor_$idx",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }
    }

    item(key = "camera_lens_picker") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("camera_lens_selector_row"),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            items(camera.lenses, key = { it.id }) { item ->
                Chip(
                    label = item.chipLabel,
                    selected = item.id == lens.id,
                    selectedColor = colors.hardwareHue,
                    leadingDotColor = cameraSupportHue(item.supportLevel),
                    testTag = "camera_lens_chip_${item.id}",
                    onClick = { onSelectLens(item.id) }
                )
            }
        }
    }

    item(key = "camera_summary_and_actions") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography

        Panel(testTag = "camera_summary_panel") {
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Resolution", lens.summaryResolutionMp),
                    DefinitionItem("Aperture", lens.summaryAperture),
                    DefinitionItem("Focal length", lens.summaryFocalLength)
                ),
                columns = 3
            )
            Spacer(Modifier.height(spacing.gap))
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.FlashlightOn,
                        shape = RubidiumShape.SUNNY,
                        hue = if (flashlightOn && lens.hasTorchHardware) colors.filesHue else colors.well,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Flashlight test"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = "Flashlight test",
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !lens.hasTorchHardware -> "Front lens has no LED torch"
                                flashlightOn -> "Rear torch active"
                                else -> "Tap to pulse rear LED torch"
                            },
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
                Spacer(Modifier.width(spacing.sm))
                InkSwitch(
                    checked = flashlightOn && lens.hasTorchHardware,
                    onCheckedChange = onToggleFlashlight,
                    enabled = lens.hasTorchHardware,
                    testTag = "camera_flashlight_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Toggle flashlight test"
                )
            }
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Camera preview test",
                    testTag = "camera_preview_test_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.CameraAlt,
                    onClick = onOpenPreviewPermissionSheet
                )
                InkButton(
                    text = "Copy",
                    testTag = "camera_copy_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = { onCopyCameraSpecs(lens) }
                )
            }
        }
    }

    item(key = "camera_identity_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Module & Resolution",
            testTag = "camera_identity_group"
        ) {
            SpecRow("Camera ID and facing", lens.facing, testTag = "camera_id_facing", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Default resolution", lens.defaultResolution, testTag = "camera_default_res", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Max resolution", lens.maxResolution, testTag = "camera_max_res", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Module type", lens.moduleType, testTag = "camera_module_type", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Multi-lens MP breakdown", lens.multiLensMpBreakdown, testTag = "camera_multilens_mp", availability = avail, onCopyFeedback = onShowToast)
        }
    }

    item(key = "camera_sensor_optics_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Optics & Sensor",
            testTag = "camera_sensor_group"
        ) {
            SpecRow("Aperture", lens.apertures, testTag = "camera_lens_aperture", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Physical focal length", lens.physicalFocalLength, testTag = "camera_physical_focal", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("35 mm equivalent", lens.focalLength35mmEq, testTag = "camera_focal_35mm", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Focus modes", lens.afModes, testTag = "camera_cap_af", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Sensor dimensions", lens.sensorDimensions, testTag = "camera_sensor_dimensions", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Sensor diagonal", lens.sensorDiagonal, testTag = "camera_sensor_diagonal", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Pixel size (native and binned)", lens.pixelSizeNativeAndBinned, testTag = "camera_sensor_pixel", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Max zoom ratio", lens.maxZoomRatio, testTag = "camera_max_zoom", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Angle of view (diagonal and horizontal)", lens.angleOfView, testTag = "camera_angle_of_view", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Crop factor", lens.cropFactor, testTag = "camera_sensor_crop", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Color filter array pattern", lens.colorFilterArrayPattern, testTag = "camera_cfa_pattern", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("OIS support", lens.oisSupport, testTag = "camera_ois_support", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Sensor orientation", lens.sensorOrientation, testTag = "camera_sensor_orientation", availability = avail, onCopyFeedback = onShowToast)
        }
    }

    item(key = "camera_capture_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes

        SpecGroup(
            title = "Capture & Video",
            testTag = "camera_capture_group"
        ) {
            SpecRow("Image formats", lens.supportedImageFormatsAndSizes, testTag = "camera_cap_img", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("ISO range", lens.isoRange, testTag = "camera_cap_iso", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Flash support", lens.flashSupport, testTag = "camera_cap_flash", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Video resolutions", lens.videoResolutionsAndFps, testTag = "camera_cap_video", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("Exposure time range", lens.exposureTimeRange, testTag = "camera_cap_exp", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("RAW support", lens.rawSupport, testTag = "camera_cap_raw", availability = avail, onCopyFeedback = onShowToast)
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow("HDR modes", lens.hdrModes, testTag = "camera_cap_hdr", availability = avail, onCopyFeedback = onShowToast)
        }
    }

    item(key = "camera_footer_hardware_level") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Camera2 API",
            infoTitle = "Camera2 hardware levels",
            infoBody = "LEVEL_3 adds RAW + YUV reprocessing and multiple streams; FULL supports manual per-frame controls; LIMITED lacks full manual 3A guarantees.",
            onOpenInfo = onOpenInfo,
            testTag = "camera_api_footer_group"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Camera2 hardware level",
                        style = typography.label,
                        color = colors.muted
                    )
                    Text(
                        text = lens.facing,
                        style = typography.body,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = lens.supportLevel.label,
                    hue = cameraSupportHue(lens.supportLevel),
                    testTag = "camera_support_level_pill"
                )
            }
        }
    }
}

@Composable
fun CameraPreviewPermissionSheet(
    lensLabel: String,
    onGrantPreviewOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = "Camera access needed",
        subtitle = "Explain before requesting CAMERA permission",
        accentColor = colors.hardwareHue
    ) {
        Text(
            text = "Rubidium requests Camera permission only to open a live $lensLabel viewfinder check for frame rate, focus lock, and exposure response.",
            style = typography.body,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.sm))
        Panel(hue = colors.well, contentPadding = spacing.gap) {
            Text(
                text = "Already available without permission",
                style = typography.panelTitle,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "All sensor dimensions, lens focal lengths, Camera2 API capability levels, and supported video formats stay visible with zero camera access.",
                style = typography.label,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = "Grant Camera access",
            testTag = "camera_perm_sheet_grant_btn",
            variant = InkButtonVariant.SIGNAL,
            hue = colors.hardwareHue,
            onClick = onGrantPreviewOnly,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(spacing.sm))
        InkButton(
            text = "Not now",
            testTag = "camera_perm_sheet_cancel_btn",
            variant = InkButtonVariant.QUIET,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

internal fun buildCameraLensClipboardText(lens: CameraLensSpec): String = buildString {
    appendLine("${lens.chipLabel} (${lens.facing} · Camera2 ${lens.supportLevel.label})")
    appendLine("Default / Max resolution: ${lens.defaultResolution} / ${lens.maxResolution}")
    appendLine("Module: ${lens.moduleType} · ${lens.multiLensMpBreakdown}")
    appendLine("Optics: ${lens.apertures}, ${lens.physicalFocalLength} (${lens.focalLength35mmEq} 35 mm eq), zoom ${lens.maxZoomRatio}")
    appendLine("Sensor: ${lens.sensorDimensions}, diag ${lens.sensorDiagonal}, ${lens.pixelSizeNativeAndBinned}, CFA ${lens.colorFilterArrayPattern}, crop ${lens.cropFactor}")
    appendLine("Angle of view: ${lens.angleOfView} · Orientation: ${lens.sensorOrientation} · OIS: ${lens.oisSupport}")
    appendLine("Focus: ${lens.afModes} · ISO: ${lens.isoRange} · Flash: ${lens.flashSupport}")
    appendLine("Image formats: ${lens.supportedImageFormatsAndSizes}")
    appendLine("Video resolutions: ${lens.videoResolutionsAndFps}")
}.trim()
