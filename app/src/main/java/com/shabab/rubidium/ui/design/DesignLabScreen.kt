package com.shabab.rubidium.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.Dock
import com.shabab.rubidium.ui.design.components.DockItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkScaffold
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SearchOrb
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.components.StatTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.ExportBar
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LiveStat
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesignLabScreen(
    currentPackId: String,
    onSelectPack: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    var plateHueIndex by remember { mutableIntStateOf(0) }
    var switchOn by remember { mutableStateOf(true) }
    var switchOff by remember { mutableStateOf(false) }
    var sliderVal by remember { mutableFloatStateOf(0.68f) }
    var segIndex by remember { mutableIntStateOf(0) }
    var chipSelected by remember { mutableStateOf(true) }
    var chipIdle by remember { mutableStateOf(false) }
    var demoDockId by remember { mutableStateOf("now") }
    var showSheet by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    var demoStateMode by remember { mutableIntStateOf(0) }

    val plateHue: Color? = when (plateHueIndex) {
        1 -> colors.cleanHue
        2 -> colors.filesHue
        3 -> colors.appsHue
        4 -> colors.hardwareHue
        else -> null
    }

    val sampleSeries = remember {
        listOf(22f, 38f, 44f, 61f, 55f, 72f, 68f, 84f, 59f, 47f, 66f, 79f, 90f, 76f)
    }
    val sampleBars = remember {
        listOf(42f, 68f, 54f, 86f, 64f, 92f, 48f, 74f)
    }

    val shapeShowcase = remember(colors) {
        listOf(
            Triple(RubidiumShape.COOKIE_9, Icons.Rounded.CleaningServices, colors.cleanHue),
            Triple(RubidiumShape.CLOVER_4, Icons.Rounded.Folder, colors.filesHue),
            Triple(RubidiumShape.SUNNY, Icons.Rounded.BatteryChargingFull, colors.cleanHue),
            Triple(RubidiumShape.FLOWER, Icons.Rounded.Apps, colors.appsHue),
            Triple(RubidiumShape.BURST, Icons.Rounded.Thermostat, colors.hardwareHue),
            Triple(RubidiumShape.GEM, Icons.Rounded.Memory, colors.appsHue),
            Triple(RubidiumShape.PENTAGON, Icons.Rounded.DeveloperBoard, colors.hardwareHue),
            Triple(RubidiumShape.SOFT_BURST, Icons.Rounded.Sensors, colors.filesHue),
            Triple(RubidiumShape.PILL, Icons.Rounded.AutoAwesome, colors.signal)
        )
    }

    val previewDockItems = remember {
        listOf(
            DockItem("now", "Now", Icons.Outlined.Home, Icons.Rounded.Home),
            DockItem("tools", "Tools", Icons.Outlined.Build, Icons.Rounded.Build),
            DockItem("files", "Files", Icons.Outlined.Folder, Icons.Rounded.Folder),
            DockItem("apps", "Apps", Icons.Outlined.Apps, Icons.Rounded.Apps)
        )
    }

    InkScaffold(
        title = stringResource(R.string.screen_design_lab),
        overline = "Ink & Signal System",
        plateHue = plateHue,
        titleTestTag = "design_lab_title",
        includeDockClearance = false,
        leadingAction = {
            InkButton(
                text = "Back",
                testTag = "design_lab_back",
                variant = InkButtonVariant.ICON,
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Exit Design Lab",
                hue = colors.surface,
                onClick = onBack
            )
        },
        plateContent = {
            val plateFg = LocalContentColor.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Numeral(
                    value = (sliderVal * 100).roundToInt().toFloat(),
                    unit = "%",
                    size = NumeralSize.DISPLAY_72,
                    color = plateFg
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ThemePackIds.displayName(currentPackId),
                        style = typography.panelTitle,
                        color = plateFg
                    )
                    Text(
                        text = "Bricolage 800 · Geist 500",
                        style = typography.label,
                        color = colors.mutedOn(plateHue ?: colors.plate, plateFg)
                    )
                }
            }
        },
        modifier = modifier
    ) {
        // 1. Palettes & Animated Plate Hue Morph
        Panel {
            SectionHeader(
                title = "Palettes & Plate Hue",
                actionLabel = ThemePackIds.displayName(currentPackId),
                actionColor = colors.signalText
            )
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ThemePackIds.ALL.forEach { packId ->
                    Chip(
                        label = ThemePackIds.displayName(packId),
                        selected = packId == currentPackId,
                        leadingDotColor = colors.signal,
                        testTag = "lab_palette_${packId.lowercase()}",
                        onClick = { onSelectPack(packId) }
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
            Segmented(
                options = listOf(0 to "Ink", 1 to "Clean", 2 to "Files", 3 to "Apps", 4 to "HW"),
                selected = plateHueIndex,
                testTagPrefix = "lab_plate_hue",
                onSelect = { plateHueIndex = it }
            )
        }

        // 2. Family Hue Panels (Solid Full-Saturation, Ink / White on Cobalt)
        SectionHeader(title = "Family Hue Panels")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Panel(hue = colors.cleanHue, modifier = Modifier.weight(1f)) {
                val fg = LocalContentColor.current
                Text("Clean Lime", style = typography.panelTitle, color = fg)
                Spacer(Modifier.height(spacing.xs))
                Numeral(text = "2.4", unit = "GB", size = NumeralSize.TITLE_32, color = fg)
            }
            Panel(hue = colors.filesHue, modifier = Modifier.weight(1f)) {
                val fg = LocalContentColor.current
                Text("Files Butter", style = typography.panelTitle, color = fg)
                Spacer(Modifier.height(spacing.xs))
                Numeral(text = "128", unit = "GB", size = NumeralSize.TITLE_32, color = fg)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Panel(hue = colors.appsHue, modifier = Modifier.weight(1f)) {
                val fg = LocalContentColor.current
                Text("Apps Cobalt", style = typography.panelTitle, color = fg)
                Spacer(Modifier.height(spacing.xs))
                Numeral(text = "42", unit = "apps", size = NumeralSize.TITLE_32, color = fg)
            }
            Panel(hue = colors.hardwareHue, modifier = Modifier.weight(1f)) {
                val fg = LocalContentColor.current
                Text("HW Flame", style = typography.panelTitle, color = fg)
                Spacer(Modifier.height(spacing.xs))
                Numeral(text = "39°", unit = "C", size = NumeralSize.TITLE_32, color = fg)
            }
        }

        // 3. All 9 Expressive ShapeTiles (Tap to morph on press)
        Panel {
            SectionHeader(title = "9 Expressive ShapeTiles")
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                shapeShowcase.forEach { (shape, icon, hue) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ShapeTile(
                            icon = icon,
                            shape = shape,
                            hue = hue,
                            contentDescription = shape.displayName,
                            testTag = "lab_shape_${shape.name.lowercase()}",
                            onClick = { onShowSnackbar("${shape.displayName} morphed") }
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = shape.displayName,
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        // 4. InkButton Variants (56dp Full Pill)
        Panel {
            SectionHeader(title = "Button Variants")
            Spacer(Modifier.height(spacing.gap))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
                InkButton(
                    text = "Ink Primary Action",
                    testTag = "lab_btn_ink",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Bolt,
                    onClick = { onShowSnackbar("Ink button tapped") },
                    modifier = Modifier.fillMaxWidth()
                )
                InkButton(
                    text = "Signal Primary Action",
                    testTag = "lab_btn_signal",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.Speed,
                    onClick = { onShowSnackbar("Signal Toast emitted") },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Quiet",
                        testTag = "lab_btn_quiet",
                        variant = InkButtonVariant.QUIET,
                        onClick = { onShowSnackbar("Quiet button tapped") }
                    )
                    InkButton(
                        text = "Text",
                        testTag = "lab_btn_text",
                        variant = InkButtonVariant.TEXT,
                        onClick = { onShowSnackbar("Text button tapped") }
                    )
                    InkButton(
                        text = "Tune",
                        testTag = "lab_btn_icon",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Tune,
                        hue = colors.signal,
                        onClick = { showSheet = true }
                    )
                }
            }
        }

        // 5. Tactile Switch & Slider + 12dp Chips & Segmented
        Panel {
            SectionHeader(title = "Tactile Controls & 12dp Rects")
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InkSwitch(
                        checked = switchOn,
                        testTag = "lab_switch_on",
                        onCheckedChange = { switchOn = it }
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text("On", style = typography.label, color = colors.muted)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InkSwitch(
                        checked = switchOff,
                        testTag = "lab_switch_off",
                        onCheckedChange = { switchOff = it }
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text("Off", style = typography.label, color = colors.muted)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InkSwitch(
                        checked = true,
                        enabled = false,
                        testTag = "lab_switch_disabled",
                        onCheckedChange = {}
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text("Disabled", style = typography.label, color = colors.muted)
                }
            }
            Spacer(Modifier.height(spacing.gap))
            InkSlider(
                value = sliderVal,
                onValueChange = { sliderVal = it },
                testTag = "lab_slider"
            )
            Spacer(Modifier.height(spacing.gap))
            Segmented(
                options = listOf(0 to "0.5s", 1 to "1s", 2 to "2s", 3 to "5s"),
                selected = segIndex,
                testTagPrefix = "lab_seg",
                onSelect = { segIndex = it }
            )
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Chip(
                    label = "Selected Rect",
                    selected = chipSelected,
                    leadingDotColor = colors.signal,
                    testTag = "lab_chip_selected",
                    onClick = { chipSelected = !chipSelected }
                )
                Chip(
                    label = "Idle Rect",
                    selected = chipIdle,
                    testTag = "lab_chip_idle",
                    onClick = { chipIdle = !chipIdle }
                )
            }
        }

        // 6. Data Viz: Numeral, SegBar, LineChart (3dp ink + signal dot), BarChart
        Panel {
            SectionHeader(
                title = "Data Visualization",
                actionLabel = "See all",
                onActionClick = { onShowSnackbar("See all tapped") },
                actionColor = colors.signalText
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                StatTile(
                    value = "${(sliderVal * 100).roundToInt()}%",
                    label = "Storage used",
                    hue = colors.filesHue,
                    progress = sliderVal,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = "39°C",
                    label = "Die temp",
                    hue = colors.hardwareHue,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(spacing.gap))
            SegBar(
                segments = listOf(
                    0.34f to colors.filesHue,
                    0.26f to colors.appsHue,
                    0.20f to colors.cleanHue
                )
            )
            Spacer(Modifier.height(spacing.gap))
            LineChart(values = sampleSeries)
            Spacer(Modifier.height(spacing.gap))
            BarChart(
                values = sampleBars,
                barColor = colors.ink,
                bottomLabels = listOf("C0", "C1", "C2", "C3", "C4", "C5", "C6", "C7")
            )
        }

        // 7. Flat ListRows (No Container, 72dp), Dock + SearchOrb, ActionCapsule
        SectionHeader(title = "Rows, Dock & SearchOrb")
        ListRow(
            title = "Open Bottom Sheet",
            subtitle = "32dp top corners with single 40x4dp handle",
            icon = Icons.Rounded.BatteryChargingFull,
            shape = RubidiumShape.SUNNY,
            hue = colors.cleanHue,
            testTag = "lab_listrow_sheet",
            onClick = { showSheet = true },
            trailingContent = { SignalDot(color = colors.signal) }
        )
        ListRow(
            title = "Open Dialog & Ink Toast",
            subtitle = "Confirm to emit an ink capsule Toast",
            icon = Icons.Rounded.CheckCircle,
            shape = RubidiumShape.FLOWER,
            hue = colors.appsHue,
            testTag = "lab_listrow_dialog",
            onClick = { showDialog = true }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Dock(
                items = previewDockItems,
                selectedId = demoDockId,
                onSelect = { demoDockId = it },
                modifier = Modifier.weight(1f)
            )
            SearchOrb(
                testTag = "lab_search_orb",
                onClick = { onShowSnackbar("SearchOrb tactile tap") }
            )
        }
        ActionCapsule {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Thermostat,
                        shape = RubidiumShape.BURST,
                        hue = colors.hardwareHue,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(spacing.gap))
                    Column {
                        Text(
                            text = "ActionCapsule",
                            style = typography.panelTitle,
                            color = colors.onDock
                        )
                        Text(
                            text = "Ink pill above Dock",
                            style = typography.label,
                            color = colors.onDockMuted
                        )
                    }
                }
                InkButton(
                    text = "Run",
                    testTag = "lab_capsule_btn",
                    variant = InkButtonVariant.SIGNAL,
                    onClick = { onShowSnackbar("ActionCapsule triggered") }
                )
            }
        }

        // 8. States: MorphLoader, Skeleton, Error & EmptyState
        Panel {
            SectionHeader(title = "States & Loaders")
            Spacer(Modifier.height(spacing.gap))
            Segmented(
                options = listOf(0 to "Loading", 1 to "Error", 2 to "Empty"),
                selected = demoStateMode,
                testTagPrefix = "lab_state_mode",
                onSelect = { demoStateMode = it }
            )
            Spacer(Modifier.height(spacing.gap))
            when (demoStateMode) {
                0 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        MorphLoader(hue = colors.signal, label = "MorphLoader")
                        Skeleton()
                        Skeleton()
                    }
                }
                1 -> {
                    StateContainer<Unit>(
                        state = ResourceState.Error("Simulated fault in Design Lab"),
                        accentColor = colors.danger,
                        onRetry = {
                            demoStateMode = 0
                            onShowSnackbar("Retried state")
                        }
                    ) {}
                }
                else -> {
                    EmptyState(
                        title = "Nothing Found",
                        subtitle = "Two-color flat geometric illustration in ink & signal.",
                        accentColor = colors.signal,
                        actionLabel = "Scan Again",
                        onAction = { onShowSnackbar("Empty state CTA tapped") }
                    )
                }
            }
        }

        // 9. Hardware Lab Components & Availability States
        var labSimMode by remember { mutableStateOf(SimulatedAvailability.LIMITED) }
        var labInfoPair by remember { mutableStateOf<Pair<String, String>?>(null) }
        val demoAvailability: LabAvailability = when (labSimMode) {
            SimulatedAvailability.AVAILABLE -> LabAvailability.Available
            SimulatedAvailability.NEEDS_PERMISSION -> LabAvailability.NeedsPermission(
                permissionType = "Nearby Wi-Fi",
                reason = "Needed to inspect live SSID and band telemetry.",
                worksWithoutIt = "Controller standard and PHY capabilities remain visible."
            )
            SimulatedAvailability.LIMITED -> LabAvailability.Limited(
                reason = "Sensor batch counters are estimated on this firmware.",
                explanation = "Some OEM vendor HALs redact hardware clock registers while keeping static architecture specifications visible."
            )
            SimulatedAvailability.UNSUPPORTED -> LabAvailability.Unsupported
        }

        SectionHeader(
            title = "Hardware Lab Components",
            actionLabel = labSimMode.label,
            actionColor = colors.hardwareHue
        )
        Segmented(
            options = SimulatedAvailability.entries.map { it to it.label },
            selected = labSimMode,
            onSelect = { labSimMode = it },
            testTagPrefix = "designlab_avail"
        )
        AvailabilityBanner(
            availability = demoAvailability,
            onGrantPermission = { onShowSnackbar("Grant CTA preview") },
            onOpenInfo = { t, b -> labInfoPair = t to b }
        )
        if (demoAvailability is LabAvailability.Available) {
            Panel(testTag = "designlab_avail_ok_panel") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(color = colors.cleanHue)
                    Text(
                        text = "Available state · No banner shown; all rows active",
                        style = typography.label,
                        color = colors.ink
                    )
                }
            }
        }
        LiveStat(
            label = "SoC prime clock",
            valueText = "2.48",
            unit = "GHz",
            history = listOf(1.9f, 2.1f, 2.4f, 2.3f, 2.5f, 2.48f),
            availability = demoAvailability,
            isLimitedAffected = true,
            onOpenLimitedInfo = {
                labInfoPair = "LiveStat Limited" to "Telemetry unavailable when firmware restricts live counters."
            }
        )
        SpecGroup(
            title = "SpecGroup & SpecRows",
            infoTitle = "SpecGroup InfoSheet",
            infoBody = "SpecGroup bundles related telemetry SpecRows inside a neutral Panel with optional plain-English guidance.",
            onOpenInfo = { t, b -> labInfoPair = t to b }
        ) {
            SpecRow(
                label = "DRM security level",
                value = "Widevine L1",
                availability = demoAvailability,
                infoExplanation = "Hardware-backed TEE decryption.",
                onInfoClick = { labInfoPair = "Widevine L1" to "Decodes protected HD & 4K video in TEE." },
                onCopyFeedback = onShowSnackbar
            )
            SpecRow(
                label = "Live channel width",
                value = "160 MHz (6 GHz)",
                availability = demoAvailability,
                isLimitedAffected = true,
                onInfoClick = { labInfoPair = "Channel width" to "Masked when limited on this device." },
                onCopyFeedback = onShowSnackbar
            )
            SpecRow(
                label = "Hardware IMEI",
                value = "358912094418271",
                availability = demoAvailability,
                isSensitive = true,
                onCopyFeedback = onShowSnackbar
            )
            SpecRow(
                label = "UWB radar",
                value = "Not on this device",
                availability = demoAvailability,
                isUnsupportedRow = true,
                onCopyFeedback = onShowSnackbar
            )
        }
        ChipFlow(
            labels = listOf("Vulkan 1.3", "Widevine L1", "LTPO 120 Hz", "Wi-Fi 6E"),
            selectedLabel = "Widevine L1",
            onChipClick = { onShowSnackbar("$it chip tapped") }
        )
        ExpandRow(
            title = "Advanced",
            subtitle = "Collapsed by default",
            initialExpanded = false
        ) {
            SpecRow(
                label = "VNDK level",
                value = "35 (Full Treble)",
                onCopyFeedback = onShowSnackbar
            )
        }
        ExportBar(
            onCopySection = { onShowSnackbar("Section copied from Design Lab") },
            onShare = { onShowSnackbar("Share triggered from Design Lab") }
        )

        labInfoPair?.let { (t, b) ->
            InfoSheet(
                title = t,
                explanation = b,
                onDismiss = { labInfoPair = null }
            )
        }
    }

    if (showSheet) {
        Sheet(
            onDismiss = { showSheet = false },
            title = "Ink & Signal Sheet",
            subtitle = "Single 40x4dp handle with 24dp page padding",
            accentColor = colors.signal
        ) {
            Text(
                text = "Flat paper-and-ink surface with tactile controls and zero drop shadows.",
                style = typography.body,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Emit Ink Toast",
                testTag = "lab_sheet_toast_btn",
                variant = InkButtonVariant.SIGNAL,
                onClick = {
                    showSheet = false
                    onShowSnackbar("Ink Toast pulse emitted")
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showDialog) {
        Dialog(
            title = "Ink & Signal Dialog",
            message = "Confirm to emit an ink capsule Toast across the shell.",
            confirmLabel = stringResource(R.string.action_confirm),
            accentColor = colors.signal,
            onConfirm = {
                showDialog = false
                onShowSnackbar("Dialog confirmed")
            },
            onDismiss = { showDialog = false }
        )
    }
}
