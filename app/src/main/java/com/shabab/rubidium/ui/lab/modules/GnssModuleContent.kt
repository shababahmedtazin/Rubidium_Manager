package com.shabab.rubidium.ui.lab.modules

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.GnssConstellationKind
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.real.connectivity.GnssMath
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
private data class SkyPlotPoint(
    val normX: Float,
    val normY: Float,
    val color: Color,
    val usedInFix: Boolean
)

@Composable
fun GnssPlateHero(
    gnss: GnssTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported
    val isLimited = availability is LabAvailability.Limited

    if (isUnsupported) {
        Numeral(text = "—", size = NumeralSize.TITLE_32, color = fg)
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Not on this device",
            style = typography.label,
            color = colors.mutedOn(colors.hardwareHue, fg)
        )
        return
    }

    Text(
        text = gnss.fixState,
        style = typography.panelTitle,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    Spacer(Modifier.height(spacing.xs))
    Numeral(
        text = if (isLimited) "—" else "Satellites in use ${gnss.satsInUse} / ${gnss.satsInView}",
        size = NumeralSize.VITAL_22,
        color = fg,
        modifier = Modifier.testTag("gnss_hero_sats")
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        // W6.4: the "Dual-band L1+L5" suffix was hardcoded — show it
        // only when a live satellite actually carries an L5/E5a/B2a
        // carrier; accuracy is "—" until a fix exists.
        text = if (gnss.hasFix) {
            "Accuracy ${String.format(Locale.US, "%.1f", gnss.accuracyMeters)} m" +
                if (gnss.isDualFrequency) " · Dual-band L1+L5" else ""
        } else {
            "Accuracy —"
        },
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg)
    )
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.gnssModuleItems(
    gnss: GnssTelemetry,
    liveActive: Boolean,
    samplingRate: LabSamplingRate,
    onToggleLive: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onGrantPermission: () -> Unit,
    onOpenPermissionExplainer: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (gnss.availability is LabAvailability.Unsupported) return
    val avail = gnss.availability

    if (!gnss.hasLocationPermission && avail is LabAvailability.Available) {
        item(key = "gnss_local_permission_banner") {
            AvailabilityBanner(
                availability = LabAvailability.NeedsPermission(
                    permissionType = "Location (GPS / GNSS)",
                    reason = "Satellite azimuth, elevation, and coordinates require fine location access.",
                    worksWithoutIt = "GNSS chipset capability flags remain visible."
                ),
                onGrantPermission = onGrantPermission,
                testTag = "gnss_permission_banner"
            )
        }
    }

    // W6.4 — location master switch off: EmptyState with a button to
    // Location settings (the scaffold banner above only explains).
    if (!gnss.isLocationEnabled) {
        item(key = "gnss_location_off_state") {
            val settingsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                // The next telemetry tick re-reads the location switch.
                onShowToast("Location state updated")
            }
            EmptyState(
                title = "Location is off",
                subtitle = "Turn on location to see live satellites and fix metrics. Capability flags below do not need it.",
                accentColor = RubidiumTheme.colors.hardwareHue,
                actionLabel = "Open location settings",
                actionTestTag = "gnss_location_settings_btn",
                onAction = {
                    runCatching {
                        settingsLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }.onFailure { onShowToast("Could not open location settings") }
                }
            )
        }
    }

    item(key = "gnss_controls_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        Panel(testTag = "gnss_controls_panel") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = if (liveActive) "Stop live" else "Start live",
                    testTag = "gnss_live_toggle_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = if (liveActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    onClick = {
                        onToggleLive()
                        onShowToast(if (liveActive) "GNSS live tracking paused" else "GNSS live tracking active")
                    }
                )
                InkButton(
                    text = "Permission info",
                    testTag = "gnss_perm_explainer_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.LockOpen,
                    onClick = onOpenPermissionExplainer
                )
            }
            Spacer(Modifier.height(spacing.md))
            Segmented(
                options = LabSamplingRate.entries.map { it to it.label },
                selected = samplingRate,
                onSelect = onSelectSamplingRate,
                testTagPrefix = "gnss_rate"
            )
        }
    }

    item(key = "gnss_status_group") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Receiver & Fix",
            infoTitle = "GNSS fix metrics",
            infoBody = "Coordinates stay masked by default and are excluded from shared hardware reports unless opted in.",
            onOpenInfo = onOpenInfo,
            testTag = "gnss_group_status"
        ) {
            SpecRow(
                label = "Provider status",
                value = gnss.providerStatus,
                testTag = "gnss_row_provider",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Coordinates",
                value = gnss.coordinatesMaskedPreview,
                testTag = "gnss_row_coords",
                availability = avail,
                isSensitive = true,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Accuracy",
                // W6.4: "—" until a fix exists, never a 0.0 m reading.
                value = if (gnss.hasFix) "${String.format(Locale.US, "%.1f", gnss.accuracyMeters)} m CEP" else "—",
                testTag = "gnss_row_accuracy",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Altitude",
                value = if (gnss.hasFix) "${String.format(Locale.US, "%.1f", gnss.altitudeMeters)} m (WGS84)" else "—",
                testTag = "gnss_row_altitude",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Speed",
                // W6.4: m/s and km/h side by side.
                value = if (gnss.hasFix) {
                    "${String.format(Locale.US, "%.1f", gnss.speedMetersPerSec)} m/s · " +
                        "${String.format(Locale.US, "%.1f", GnssMath.msToKmh(gnss.speedMetersPerSec))} km/h"
                } else {
                    "—"
                },
                testTag = "gnss_row_speed",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Bearing",
                value = if (gnss.hasFix && gnss.bearingDeg != null) {
                    "${String.format(Locale.US, "%.1f", gnss.bearingDeg)}°"
                } else {
                    "—"
                },
                testTag = "gnss_row_bearing",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Vertical accuracy",
                value = if (gnss.hasFix && gnss.verticalAccuracyMeters != null) {
                    "${String.format(Locale.US, "%.1f", gnss.verticalAccuracyMeters)} m"
                } else {
                    "—"
                },
                testTag = "gnss_row_vertical_accuracy",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Speed accuracy",
                value = if (gnss.hasFix && gnss.speedAccuracyMetersPerSec != null) {
                    "${String.format(Locale.US, "%.1f", gnss.speedAccuracyMetersPerSec)} m/s"
                } else {
                    "—"
                },
                testTag = "gnss_row_speed_accuracy",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Fix age",
                value = if (gnss.hasFix && gnss.locationAgeMs != null) {
                    "${gnss.locationAgeMs / 1000} s ago"
                } else {
                    "—"
                },
                testTag = "gnss_row_fix_age",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            SpecRow(
                label = "Time to first fix",
                value = if (gnss.ttffMs != null) {
                    "${String.format(Locale.US, "%.1f", gnss.ttffMs / 1000f)} s"
                } else {
                    "—"
                },
                testTag = "gnss_row_ttff",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            GnssRowDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Mock location detection",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = if (gnss.mockLocationDetected) "Mock active" else "No mock provider",
                    hue = if (gnss.mockLocationDetected) colors.warn else colors.cleanHue,
                    testTag = "gnss_mock_pill"
                )
            }
        }
    }

    item(key = "gnss_sky_plot_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography

        val gpsColor = colors.hardwareHue
        val galileoColor = colors.appsHue
        val glonassColor = colors.cleanHue
        val beidouColor = colors.filesHue
        val qzssColor = colors.ink
        val otherColor = colors.muted

        val skyPoints = remember(gnss.satellites, gpsColor, galileoColor, glonassColor, beidouColor, qzssColor, otherColor) {
            gnss.satellites.map { sat ->
                val radiusFrac = ((90f - sat.elevationDeg) / 90f).coerceIn(0f, 0.96f)
                val rad = (sat.azimuthDeg - 90f) * (PI / 180.0)
                val dotColor = when (sat.constellation) {
                    GnssConstellationKind.GPS -> gpsColor
                    GnssConstellationKind.GALILEO -> galileoColor
                    GnssConstellationKind.GLONASS -> glonassColor
                    GnssConstellationKind.BEIDOU -> beidouColor
                    GnssConstellationKind.QZSS -> qzssColor
                    GnssConstellationKind.NAVIC, GnssConstellationKind.SBAS -> otherColor
                }
                SkyPlotPoint(
                    normX = (cos(rad) * radiusFrac).toFloat(),
                    normY = (sin(rad) * radiusFrac).toFloat(),
                    color = dotColor,
                    usedInFix = sat.usedInFix
                )
            }
        }

        Panel(testTag = "gnss_sky_plot_panel") {
            SectionHeader(
                title = "Sky plot",
                actionLabel = "${gnss.satsInUse} in fix · ${gnss.satsInView} visible",
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.sm))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val ringColor = colors.muted.copy(alpha = 0.28f)
                val strokeWidthPx = sizes.gridLineStroke
                val dotFixedRadius = sizes.signalDot
                val dotTrackRadius = sizes.segBarGap * 3f
                Canvas(
                    modifier = Modifier
                        .size(sizes.treemapHeight)
                        .testTag("gnss_sky_plot_canvas")
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val outerR = (size.minDimension / 2f) - dotFixedRadius.toPx()
                    val strokePx = strokeWidthPx.toPx() * 0.75f
                    val fixedR = dotFixedRadius.toPx() * 0.65f
                    val trackR = dotTrackRadius.toPx() * 0.65f

                    // Horizon (0°), 30°, and 60° flat elevation circles
                    drawCircle(color = ringColor, radius = outerR, center = Offset(cx, cy), style = Stroke(width = strokePx))
                    drawCircle(color = ringColor, radius = outerR * 0.667f, center = Offset(cx, cy), style = Stroke(width = strokePx))
                    drawCircle(color = ringColor, radius = outerR * 0.333f, center = Offset(cx, cy), style = Stroke(width = strokePx))

                    // N/S and E/W crosshairs
                    drawLine(color = ringColor, start = Offset(cx, cy - outerR), end = Offset(cx, cy + outerR), strokeWidth = strokePx)
                    drawLine(color = ringColor, start = Offset(cx - outerR, cy), end = Offset(cx + outerR, cy), strokeWidth = strokePx)

                    skyPoints.forEach { pt ->
                        val px = cx + pt.normX * outerR
                        val py = cy + pt.normY * outerR
                        drawCircle(
                            color = pt.color,
                            radius = if (pt.usedInFix) fixedR else trackR,
                            center = Offset(px, py)
                        )
                    }
                }
            }
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                GnssLegendDot("GPS", gpsColor, typography)
                GnssLegendDot("Galileo", galileoColor, typography)
                GnssLegendDot("GLONASS", glonassColor, typography)
                GnssLegendDot("BeiDou", beidouColor, typography)
                GnssLegendDot("QZSS", qzssColor, typography)
            }
        }
    }

    item(key = "gnss_cn0_chart_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val topSats = gnss.satellites.sortedByDescending { it.cn0DbHz }.take(10)
        Panel(testTag = "gnss_cn0_chart_panel") {
            SectionHeader(
                title = "Per-satellite C/N0 (dB-Hz)",
                actionLabel = "Top 10",
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.sm))
            BarChart(
                values = topSats.map { it.cn0DbHz },
                maxValue = 50f,
                columnColors = topSats.map { sat ->
                    if (sat.usedInFix) colors.hardwareHue else colors.muted
                },
                bottomLabels = topSats.map { it.prn },
                secondaryLabels = topSats.map { it.cn0DbHz.toInt().toString() },
                modifier = Modifier.testTag("gnss_cn0_barchart")
            )
        }
    }

    item(key = "gnss_constellations_group") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Constellations",
            testTag = "gnss_group_constellations"
        ) {
            gnss.constellations.forEachIndexed { idx, stat ->
                if (idx > 0) GnssRowDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.sm, vertical = spacing.xs)
                        .testTag("gnss_constellation_${stat.kind.name.lowercase()}"),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stat.kind.label,
                            style = typography.body,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(spacing.sm))
                        Text(
                            text = "${stat.inUse} in use / ${stat.inView} in view",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    SegBar(
                        progress = if (stat.inView > 0) (stat.inUse.toFloat() / stat.inView) else 0f,
                        hue = if (stat.inUse > 0) colors.hardwareHue else colors.muted,
                        height = sizes.miniBarHeight
                    )
                }
            }
        }
    }

    item(key = "gnss_capabilities_group") {
        SpecGroup(
            title = "GNSS capabilities (${gnss.capabilities.size})",
            testTag = "gnss_group_capabilities"
        ) {
            ChipFlow(
                labels = gnss.capabilities,
                accentColor = RubidiumTheme.colors.hardwareHue,
                testTagPrefix = "gnss_cap",
                // W6.4: real flags are "Name: Yes/No/Unknown" — toasting
                // "$flag supported" would lie about the "No" ones.
                onChipClick = { flag -> onShowToast(flag) }
            )
        }
    }
}

@Composable
fun GnssPermissionExplainerSheet(
    hasPermission: Boolean,
    onGrantPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = "Location permission",
        subtitle = "Explain before requesting access",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("gnss_permission_sheet")) {
            Text(
                text = "Fine location (ACCESS_FINE_LOCATION) lets Hardware Lab read live satellite C/N0, constellation sky positions, and dual-frequency L1/L5 fix metrics. Coordinates remain masked unless revealed.",
                style = typography.body,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Close",
                    testTag = "gnss_perm_close_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                if (!hasPermission) {
                    InkButton(
                        text = "Grant access",
                        testTag = "gnss_perm_grant_btn",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.hardwareHue,
                        icon = Icons.Rounded.GpsFixed,
                        onClick = onGrantPermission,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun GnssLegendDot(
    label: String,
    color: Color,
    typography: com.shabab.rubidium.ui.design.tokens.RubidiumTypographyTokens
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SignalDot(color = color)
        Spacer(Modifier.width(RubidiumTheme.spacing.xs))
        Text(text = label, style = typography.label, color = RubidiumTheme.colors.ink)
    }
}

@Composable
private fun GnssRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
