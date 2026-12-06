package com.shabab.rubidium.ui.utility.sensors

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.real.utility.Welford
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale

private data class LuxReferenceScale(
    val id: String,
    val label: String,
    val minLux: Float,
    val description: String
)

private val luxReferenceScales = listOf(
    LuxReferenceScale("dark", "Dark", 0f, "Candlelight / dim night room (<10 lx)"),
    LuxReferenceScale("dim", "Dim", 10f, "Dim room / hallway lighting (10–200 lx)"),
    LuxReferenceScale("indoor", "Indoor", 200f, "Living room lighting (200–500 lx)"),
    LuxReferenceScale("bright_office", "Bright office", 500f, "Workstation / classroom lighting (500–1,000 lx)"),
    LuxReferenceScale("daylight", "Daylight", 1_000f, "Outdoor daylight (1,000–30,000 lx)"),
    LuxReferenceScale("direct_sun", "Direct sun", 30_000f, "Direct sunlight (>30,000 lx)")
)

@Composable
fun LuxMeterScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    preferencesRepository: PreferencesRepository? = null,
    sensorPresentOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var currentLux by remember { mutableFloatStateOf(0f) }
    var minLux by remember { mutableStateOf<Float?>(null) }
    var maxLux by remember { mutableFloatStateOf(0f) }
    // W4.6 — running average via Welford (stable, no growing sum).
    val welford = remember { Welford() }
    var selectedChipId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }

    val sensor = rememberThrottledSensor(
        sensorTypes = listOf(Sensor.TYPE_LIGHT),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onThrottledUiTick = { event ->
            showLoading = false
            val lux = event.values.firstOrNull()?.coerceAtLeast(0f) ?: return@rememberThrottledSensor
            currentLux = lux
            minLux = minLux?.let { minOf(it, lux) } ?: lux
            if (lux > maxLux) maxLux = lux
            welford.add(lux)
        }
    )

    val hardwareAvailable = sensorPresentOverride ?: (sensor != null)
    val isUnsupported = !hardwareAvailable || prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED

    LaunchedEffect(isLoadingOverride, isUnsupported) {
        if (!isLoadingOverride && !isUnsupported) {
            delay(450L)
            showLoading = false
        }
    }

    val avgLux = if (welford.count > 0) welford.mean else currentLux
    val matchedScale = luxReferenceScales.lastOrNull { currentLux >= it.minLux } ?: luxReferenceScales.first()
    val accent = colors.filesHue

    val reportText = remember(currentLux, minLux, avgLux, maxLux, matchedScale) {
        buildString {
            appendLine("Rubidium · Lux Meter")
            appendLine(String.format(Locale.US, "Illuminance: %.0f lx (%s)", currentLux, matchedScale.label))
            appendLine(String.format(Locale.US, "Min %.0f lx | Avg %.0f lx | Max %.0f lx", minLux ?: currentLux, avgLux, maxLux))
        }
    }

    SensorToolScaffold(
        title = "Lux Meter",
        overline = "Utility · Ambient Light Sensor",
        plateHue = accent,
        isUnsupported = isUnsupported,
        isLoading = showLoading,
        unsupportedSensorName = "Ambient light sensor",
        unsupportedExplanation = "No hardware light sensor was detected on this device.",
        loadingLabel = "Reading ambient light sensor…",
        onBack = onBack,
        titleTestTag = "lux_meter_title",
        backTestTag = "lux_meter_back_btn",
        unsupportedTestTag = "lux_unsupported_panel",
        loadingTestTag = "lux_loading_panel",
        modifier = modifier.testTag("lux_meter_screen")
    ) {
        item(key = "lux_hero") {
            Panel(
                hue = accent,
                testTag = "lux_hero_panel"
            ) {
                val fg = LocalContentColor.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabPill(
                        text = matchedScale.label,
                        hue = colors.ink,
                        testTag = "lux_tier_pill"
                    )
                    ShapeTile(
                        icon = Icons.Rounded.LightMode,
                        shape = RubidiumShape.SUNNY,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Lux meter"
                    )
                }
                Spacer(Modifier.height(spacing.gap))
                Numeral(
                    value = currentLux,
                    unit = "lx",
                    decimals = 0,
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("lux_live_numeral")
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = (currentLux / 10_000f).coerceIn(0f, 1f),
                    hue = colors.ink,
                    trackColor = colors.surface.copy(alpha = 0.45f)
                )
            }
        }

        item(key = "lux_stats") {
            Panel(testTag = "lux_stats_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Min", style = typography.label, color = colors.muted)
                        Numeral(
                            value = minLux ?: currentLux,
                            unit = "lx",
                            size = NumeralSize.PANEL_16,
                            color = colors.ink
                        )
                    }
                    Column {
                        Text("Avg", style = typography.label, color = colors.muted)
                        Numeral(
                            value = avgLux,
                            unit = "lx",
                            size = NumeralSize.PANEL_16,
                            color = colors.ink
                        )
                    }
                    Column {
                        Text("Max", style = typography.label, color = colors.muted)
                        Numeral(
                            value = maxLux,
                            unit = "lx",
                            size = NumeralSize.PANEL_16,
                            color = colors.ink
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Reset min / max",
                    testTag = "lux_reset_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    onClick = {
                        triggerHaptic(false)
                        minLux = currentLux
                        maxLux = currentLux
                        welford.reset()
                        welford.add(currentLux)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "lux_references") {
            Panel(testTag = "lux_reference_panel") {
                Text(
                    text = "Reference lighting",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                // W4.6 — honesty label: phone light sensors are uncalibrated.
                Text(
                    text = "Estimated — phone light sensors vary by device and cover.",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                val activeScale = luxReferenceScales.firstOrNull {
                    it.id == (selectedChipId ?: matchedScale.id)
                } ?: matchedScale
                ChipFlow(
                    labels = luxReferenceScales.map { it.label },
                    selectedLabel = activeScale.label,
                    onChipClick = { label ->
                        selectedChipId = luxReferenceScales.firstOrNull { it.label == label }?.id
                    },
                    testTagPrefix = "lux_chip",
                    accentColor = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = activeScale.description,
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        item(key = "lux_export") {
            UtilityExportFooter(
                toolTitle = "Lux Meter",
                reportText = reportText,
                onShowSnackbar = onShowSnackbar,
                testTag = "lux_export_bar"
            )
        }
    }
}
