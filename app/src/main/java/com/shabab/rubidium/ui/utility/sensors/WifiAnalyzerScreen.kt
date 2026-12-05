package com.shabab.rubidium.ui.utility.sensors

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.WifiAnalyzerSnapshot
import com.shabab.rubidium.data.WifiBandFilter
import com.shabab.rubidium.data.WifiChannelBar
import com.shabab.rubidium.data.fake.FakeUtilityRepository
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityErrorPanel
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import com.shabab.rubidium.ui.utility.UtilityLoadingPanel
import com.shabab.rubidium.ui.utility.UtilityPermissionExplainerPanel
import com.shabab.rubidium.ui.utility.UtilityToolScaffold
import com.shabab.rubidium.ui.utility.UtilityUnsupportedPanel
import com.shabab.rubidium.ui.utility.openUtilityAppSettings

@Composable
fun WifiAnalyzerScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    repository: UtilityRepository = remember { FakeUtilityRepository() },
    wifiSupportedOverride: Boolean? = null
) {
    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    val requiredPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
    }

    var hasNearbyPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, requiredPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    var deniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNearbyPermission = granted
        if (!granted) {
            deniedOnce = true
            onShowSnackbar("Showing estimated Wi-Fi spectrum without scan permission")
        }
    }

    var bandFilter by remember { mutableStateOf(WifiBandFilter.ALL) }
    var scanNonce by remember { mutableIntStateOf(0) }

    val analyzerFlow = remember(repository, bandFilter, scanNonce, hasNearbyPermission) {
        repository.observeWifiAnalyzer(
            bandFilter = bandFilter,
            scanNonce = scanNonce,
            hasNearbyPermission = hasNearbyPermission
        )
    }
    val resourceState by analyzerFlow.collectAsStateWithLifecycle(
        initialValue = ResourceState.Loading
    )

    val isUnsupported = wifiSupportedOverride == false ||
        (resourceState as? ResourceState.Success)?.data?.availability is LabAvailability.Unsupported

    UtilityToolScaffold(
        title = "Wi-Fi analyzer",
        overline = "Hardware · Spectrum",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "wifi_analyzer_title",
        backTestTag = "wifi_analyzer_back_btn",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Rescan channels",
                testTag = "wifi_analyzer_rescan_btn",
                onClick = {
                    triggerHaptic(false)
                    scanNonce += 1
                }
            )
        },
        modifier = modifier
    ) {
        when {
            isUnsupported -> {
                item(key = "wifi_unsupported") {
                    UtilityUnsupportedPanel(
                        sensorName = "Wi-Fi radio",
                        explanation = "This device does not advertise a Wi-Fi hardware adapter for spectrum analysis.",
                        testTag = "wifi_unsupported_panel"
                    )
                }
            }
            resourceState is ResourceState.Loading -> {
                item(key = "wifi_loading") {
                    UtilityLoadingPanel(
                        label = "Sampling Wi-Fi channels…",
                        accentColor = accent,
                        testTag = "wifi_loading_panel"
                    )
                }
            }
            resourceState is ResourceState.Error -> {
                val err = resourceState as ResourceState.Error
                item(key = "wifi_error") {
                    UtilityErrorPanel(
                        title = "Wi-Fi analyzer error",
                        message = err.message,
                        accentColor = accent,
                        onRetry = {
                            triggerHaptic(false)
                            scanNonce += 1
                        },
                        testTag = "wifi_error_panel"
                    )
                }
            }
            resourceState is ResourceState.Success -> {
                val snap = (resourceState as ResourceState.Success<WifiAnalyzerSnapshot>).data

                if (snap.availability is LabAvailability.Limited) {
                    item(key = "wifi_limited") {
                        AvailabilityBanner(
                            availability = snap.availability,
                            testTag = "wifi_limited_banner"
                        )
                    }
                }

                if (!hasNearbyPermission) {
                    item(key = "wifi_permission_explainer") {
                        UtilityPermissionExplainerPanel(
                            title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "Nearby Wi-Fi devices"
                            } else {
                                "Fine location for Wi-Fi scan"
                            },
                            reason = "Android requires nearby Wi-Fi access to inspect live surrounding access points. Without it, sample channel congestion data is displayed.",
                            deniedOnce = deniedOnce,
                            accentColor = accent,
                            onRequestPermission = { permissionLauncher.launch(requiredPermission) },
                            onOpenSettings = { openUtilityAppSettings(context) },
                            testTag = "wifi_permission_panel"
                        )
                    }
                }

                // Live signal meter hero panel
                item(key = "wifi_signal_meter") {
                    Panel(hue = accent, testTag = "wifi_signal_hero") {
                        val fg = LocalContentColor.current
                        val signalNorm = ((snap.telemetry.rssiDbm + 100) / 60f).coerceIn(0.06f, 1f)
                        val qualityLabel = when {
                            snap.telemetry.rssiDbm >= -55 -> "Strong"
                            snap.telemetry.rssiDbm >= -70 -> "Good"
                            snap.telemetry.rssiDbm >= -82 -> "Fair"
                            else -> "Weak"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                LabPill(
                                    text = "$qualityLabel · Estimated",
                                    hue = colors.ink,
                                    testTag = "wifi_signal_quality_pill"
                                )
                                LabPill(
                                    text = snap.telemetry.activeBand,
                                    hue = colors.surface,
                                    testTag = "wifi_active_band_pill"
                                )
                            }
                            ShapeTile(
                                icon = Icons.Rounded.Wifi,
                                shape = RubidiumShape.FLOWER,
                                hue = colors.ink,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Wi-Fi signal meter"
                            )
                        }
                        Spacer(Modifier.height(spacing.gap))
                        Numeral(
                            text = "${snap.telemetry.rssiDbm}",
                            unit = "dBm",
                            size = NumeralSize.DISPLAY_72,
                            color = fg,
                            modifier = Modifier.testTag("wifi_rssi_value")
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Link ${snap.telemetry.txLinkMbps} Mbps · Ch ${snap.telemetry.channel} · ${snap.telemetry.wifiGeneration}",
                            style = typography.label,
                            color = colors.mutedOn(accent, fg)
                        )
                        Spacer(Modifier.height(spacing.md))
                        SegBar(
                            progress = signalNorm,
                            hue = colors.ink,
                            trackColor = colors.surface.copy(alpha = 0.45f)
                        )
                    }
                }

                // Best channel suggestion
                item(key = "wifi_best_channel") {
                    Panel(testTag = "wifi_best_channel_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Router,
                                shape = RubidiumShape.GEM,
                                hue = colors.cleanHue,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Best channel"
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Best channel",
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                    LabPill(
                                        text = "Sample scan",
                                        hue = colors.cleanHue
                                    )
                                }
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = snap.bestChannelLabel,
                                    style = typography.title,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("wifi_best_channel_label")
                                )
                                Text(
                                    text = snap.bestChannelReason,
                                    style = typography.body,
                                    color = colors.muted
                                )
                            }
                        }
                    }
                }

                // Band filter + Channel congestion graph
                item(key = "wifi_channel_graph") {
                    Panel(testTag = "wifi_channel_graph_panel") {
                        SectionHeader(
                            title = "Channel congestion",
                            actionLabel = "${snap.channelBars.size} channels",
                            actionColor = accent
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Segmented(
                            options = WifiBandFilter.entries.map { it to it.label },
                            selected = bandFilter,
                            onSelect = { selected ->
                                triggerHaptic(false)
                                bandFilter = selected
                            },
                            testTagPrefix = "wifi_band_filter"
                        )
                        Spacer(Modifier.height(spacing.md))
                        if (snap.channelBars.isEmpty()) {
                            Text(
                                text = "No channels detected in ${bandFilter.label}. Switch bands or tap Rescan.",
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.testTag("wifi_channels_empty")
                            )
                        } else {
                            ChannelCongestionGraph(
                                bars = snap.channelBars,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wifi_channel_canvas")
                            )
                            Spacer(Modifier.height(spacing.md))
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                snap.channelBars.forEach { bar ->
                                    val barHue = if (bar.isRecommended) colors.cleanHue else accent
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                    ) {
                                        Text(
                                            text = "${bar.band} Ch ${bar.channel}",
                                            style = typography.label,
                                            color = colors.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(0.36f)
                                        )
                                        SegBar(
                                            progress = bar.congestionScore.coerceIn(0.05f, 1f),
                                            hue = barHue,
                                            modifier = Modifier.weight(0.44f)
                                        )
                                        Text(
                                            text = if (bar.isRecommended) "Best" else "${bar.networkCount} APs",
                                            style = typography.label,
                                            color = if (bar.isRecommended) colors.ink else colors.muted,
                                            modifier = Modifier.weight(0.20f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Connection details grid
                item(key = "wifi_details") {
                    Panel(testTag = "wifi_details_panel") {
                        DefinitionGrid(
                            items = listOf(
                                DefinitionItem("Frequency", "${snap.telemetry.frequencyMhz} MHz"),
                                DefinitionItem("TX / RX", "${snap.telemetry.txLinkMbps} / ${snap.telemetry.rxLinkMbps} Mbps"),
                                DefinitionItem("Channel", "Ch ${snap.telemetry.channel}"),
                                DefinitionItem("Standard", snap.telemetry.wifiGeneration)
                            )
                        )
                    }
                }

                item(key = "wifi_export") {
                    UtilityExportFooter(
                        toolTitle = "Wi-Fi analyzer",
                        reportText = "Rubidium Wi-Fi Analyzer (Sample/Estimated)\n" +
                            "Signal: ${snap.telemetry.rssiDbm} dBm · ${snap.telemetry.activeBand} Ch ${snap.telemetry.channel}\n" +
                            "Link: ${snap.telemetry.txLinkMbps} Mbps · ${snap.telemetry.wifiGeneration}\n" +
                            "Best channel: ${snap.bestChannelLabel} (${snap.bestChannelReason})",
                        onShowSnackbar = onShowSnackbar,
                        testTag = "wifi_export_bar"
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelCongestionGraph(
    bars: List<WifiChannelBar>,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val count = bars.size.coerceAtLeast(1)
            val gapPx = spacing.sm.toPx()
            val barWidth = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(12f)
            val cornerPx = radii.chip.toPx()
            val maxBarHeight = (size.height - spacing.sm.toPx()).coerceAtLeast(1f)

            // Baseline well
            drawLine(
                color = colors.well,
                start = Offset(0f, size.height - 2f),
                end = Offset(size.width, size.height - 2f),
                strokeWidth = 2f
            )

            bars.forEachIndexed { idx, bar ->
                val x = idx * (barWidth + gapPx)
                // Lower congestion = taller quality score OR show congestion bar clearly
                val fillFraction = bar.congestionScore.coerceIn(0.10f, 1f)
                val barHeight = maxBarHeight * fillFraction
                val topY = size.height - barHeight
                val barColor = when {
                    bar.isRecommended -> colors.cleanHue
                    bar.congestionScore >= 0.72f -> colors.danger
                    else -> colors.hardwareHue
                }

                drawRoundRect(
                    color = colors.well,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, topY),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            bars.forEach { bar ->
                Text(
                    text = "Ch${bar.channel}",
                    style = typographyLabel(),
                    color = if (bar.isRecommended) colors.ink else colors.muted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun typographyLabel() = RubidiumTheme.typography.label
