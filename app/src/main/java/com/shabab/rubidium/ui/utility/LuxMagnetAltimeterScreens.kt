package com.shabab.rubidium.ui.utility

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompassCalibration
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private data class LuxReferenceTier(
    val id: String,
    val label: String,
    val minLux: Float,
    val description: String
)

private val luxTiers = listOf(
    LuxReferenceTier("candle", "Candle", 0f, "Candlelight / dim night room (1–15 lx)"),
    LuxReferenceTier("indoor", "Indoor", 50f, "Living room / hallway lighting (50–150 lx)"),
    LuxReferenceTier("office", "Office", 300f, "Workstation / classroom lighting (300–500 lx)"),
    LuxReferenceTier("overcast", "Overcast", 1_000f, "Cloudy outdoor daylight (1,000–5,000 lx)"),
    LuxReferenceTier("daylight", "Daylight", 10_000f, "Direct outdoor sunlight (10,000+ lx)")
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

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var currentLux by remember { mutableFloatStateOf(0f) }
    var minLux by remember { mutableStateOf<Float?>(null) }
    var maxLux by remember { mutableFloatStateOf(0f) }
    var sumLux by remember { mutableFloatStateOf(0f) }
    var sampleCount by remember { mutableIntStateOf(0) }
    var selectedChipId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }

    val sensor = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(Sensor.TYPE_LIGHT),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onSensorEvent = { event ->
            showLoading = false
            val lux = event.values.firstOrNull()?.coerceAtLeast(0f) ?: return@rememberUtilityLifecycleSensor
            currentLux = lux
            minLux = minLux?.let { minOf(it, lux) } ?: lux
            if (lux > maxLux) maxLux = lux
            sumLux += lux
            sampleCount += 1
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

    val avgLux = if (sampleCount > 0) sumLux / sampleCount else currentLux
    val matchedTier = luxTiers.lastOrNull { currentLux >= it.minLux } ?: luxTiers.first()
    val accent = colors.filesHue

    val reportText = remember(currentLux, minLux, avgLux, maxLux, matchedTier) {
        buildString {
            appendLine("Rubidium · Lux Meter")
            appendLine(String.format(Locale.US, "Illuminance: %.0f lx (%s)", currentLux, matchedTier.label))
            appendLine(String.format(Locale.US, "Min %.0f lx | Avg %.0f lx | Max %.0f lx", minLux ?: currentLux, avgLux, maxLux))
        }
    }

    UtilityToolScaffold(
        title = "Lux Meter",
        overline = "Utility · Ambient Light Sensor",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "lux_meter_title",
        backTestTag = "lux_meter_back_btn",
        modifier = modifier.testTag("lux_meter_screen")
    ) {
        if (isUnsupported) {
            item(key = "lux_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Ambient light sensor",
                    explanation = "No hardware light sensor was detected on this device.",
                    testTag = "lux_unsupported_panel"
                )
            }
        } else if (showLoading) {
            item(key = "lux_loading") {
                UtilityLoadingPanel(
                    label = "Reading ambient light sensor…",
                    accentColor = accent,
                    testTag = "lux_loading_panel"
                )
            }
        } else {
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
                            text = matchedTier.label,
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
                            minLux = currentLux
                            maxLux = currentLux
                            sumLux = currentLux
                            sampleCount = 1
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "lux_references") {
                Panel(testTag = "lux_reference_panel") {
                    Text(
                        text = "Lighting scale",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    val activeLuxTier = luxTiers.firstOrNull { it.id == (selectedChipId ?: matchedTier.id) } ?: matchedTier
                    ChipFlow(
                        labels = luxTiers.map { it.label },
                        selectedLabel = activeLuxTier.label,
                        onChipClick = { label ->
                            selectedChipId = luxTiers.firstOrNull { it.label == label }?.id
                        },
                        testTagPrefix = "lux_chip",
                        accentColor = colors.ink
                    )
                    val shown = luxTiers.firstOrNull { it.id == (selectedChipId ?: matchedTier.id) }
                    if (shown != null) {
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = shown.description,
                            style = typography.label,
                            color = colors.muted
                        )
                    }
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
}

@Composable
fun MagnetDetectorScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    preferencesRepository: PreferencesRepository? = null,
    sensorPresentOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var rawUt by remember { mutableFloatStateOf(46f) }
    var baselineUt by rememberSaveable { mutableFloatStateOf(0f) }
    var peakUt by remember { mutableFloatStateOf(0f) }
    var beepEnabled by rememberSaveable { mutableStateOf(false) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var beepJob by remember { mutableStateOf<Job?>(null) }

    val sensor = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(Sensor.TYPE_MAGNETIC_FIELD),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onSensorEvent = { event ->
            showLoading = false
            if (event.values.size >= 3) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt(x * x + y * y + z * z)
                rawUt = mag
                val relative = abs(mag - baselineUt)
                if (relative > peakUt) peakUt = relative
            }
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

    val displayUt = abs(rawUt - baselineUt)
    val latestDisplayUt by rememberUpdatedState(displayUt)

    val stopBeep: () -> Unit = {
        beepJob?.cancel()
        beepJob = null
    }

    LaunchedEffect(beepEnabled, isUnsupported) {
        stopBeep()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (beepEnabled && !isUnsupported && !callBusy) {
            beepJob = scope.launch {
                runMagnetBeepLoop(
                    audioManager = audioManager,
                    getFieldUt = { latestDisplayUt },
                    onStopRequested = { beepEnabled = false }
                )
            }
        } else if (callBusy && beepEnabled) {
            beepEnabled = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopBeep()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopBeep()
        }
    }

    val accent = colors.hardwareHue
    val reportText = remember(displayUt, baselineUt, peakUt) {
        buildString {
            appendLine("Rubidium · Magnet Detector")
            appendLine(String.format(Locale.US, "Field strength: %.1f µT (Baseline %.1f µT)", displayUt, baselineUt))
            appendLine(String.format(Locale.US, "Peak: %.1f µT", peakUt))
        }
    }

    UtilityToolScaffold(
        title = "Magnet Detector",
        overline = "Utility · Magnetometer",
        plateHue = accent,
        onBack = {
            stopBeep()
            onBack()
        },
        titleTestTag = "magnet_title",
        backTestTag = "magnet_back_btn",
        modifier = modifier.testTag("magnet_screen")
    ) {
        if (isUnsupported) {
            item(key = "magnet_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Magnetometer sensor",
                    explanation = "This device does not include a 3-axis magnetometer.",
                    testTag = "magnet_unsupported_panel"
                )
            }
        } else if (showLoading) {
            item(key = "magnet_loading") {
                UtilityLoadingPanel(
                    label = "Sampling magnetometer…",
                    accentColor = accent,
                    testTag = "magnet_loading_panel"
                )
            }
        } else {
            item(key = "magnet_hero") {
                Panel(
                    hue = accent,
                    testTag = "magnet_hero_panel"
                ) {
                    val fg = LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = if (baselineUt > 0f) "Zeroed" else "Absolute",
                            hue = colors.ink,
                            testTag = "magnet_mode_pill"
                        )
                        ShapeTile(
                            icon = Icons.Rounded.CompassCalibration,
                            shape = RubidiumShape.PENTAGON,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Magnet detector"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Numeral(
                        value = displayUt,
                        unit = "µT",
                        decimals = 1,
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("magnet_ut_numeral")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Peak %.1f µT · Earth ambient ~25–65 µT",
                            peakUt.coerceAtLeast(displayUt)
                        ),
                        style = typography.label,
                        color = colors.mutedOn(accent, fg)
                    )
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = (displayUt / 250f).coerceIn(0f, 1f),
                        hue = colors.ink,
                        trackColor = colors.surface.copy(alpha = 0.45f),
                        modifier = Modifier.testTag("magnet_strength_bar")
                    )
                }
            }

            item(key = "magnet_controls") {
                Panel(testTag = "magnet_controls_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Zero baseline",
                            testTag = "magnet_zero_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                baselineUt = rawUt
                                peakUt = 0f
                                onShowSnackbar(String.format(Locale.US, "Zeroed at %.1f µT", rawUt))
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (baselineUt > 0f) {
                            InkButton(
                                text = "Reset",
                                testTag = "magnet_reset_zero_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = {
                                    baselineUt = 0f
                                    peakUt = rawUt
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Proximity tone",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Quiet pulse rising in pitch with magnetic strength. Stops on pause or calls.",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = beepEnabled,
                            onCheckedChange = { beepEnabled = it },
                            testTag = "magnet_beep_switch",
                            onColor = accent,
                            contentDescription = "Toggle magnet proximity beep"
                        )
                    }
                }
            }

            item(key = "magnet_export") {
                UtilityExportFooter(
                    toolTitle = "Magnet Detector",
                    reportText = reportText,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "magnet_export_bar"
                )
            }
        }
    }
}

private suspend fun runMagnetBeepLoop(
    audioManager: AudioManager?,
    getFieldUt: () -> Float,
    onStopRequested: () -> Unit
) = withContext(Dispatchers.IO) {
    val sampleRate = 22_050
    val minBuf = runCatching {
        AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
    }.getOrDefault(0).coerceAtLeast(1024)

    val track = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { if (it.state == AudioTrack.STATE_INITIALIZED) it.play() }
    }.getOrNull()

    val chunk = ShortArray(1024)
    var phase = 0.0
    try {
        while (isActive) {
            val mode = audioManager?.mode
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE) {
                withContext(Dispatchers.Main) { onStopRequested() }
                break
            }
            val strength = getFieldUt().coerceIn(0f, 300f)
            val norm = (strength / 250f).coerceIn(0f, 1f)
            val freqHz = 360.0 + norm * 740.0
            // Safety: start quiet (max 15% amplitude)
            val gain = 0.08f + norm * 0.07f
            for (i in chunk.indices) {
                phase += 2.0 * PI * freqHz / sampleRate
                if (phase > 2.0 * PI) phase -= 2.0 * PI
                chunk[i] = (sin(phase) * gain * Short.MAX_VALUE)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                runCatching { track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING) }
            }
            val pauseMs = (320L - (norm * 240f).toLong()).coerceAtLeast(60L)
            delay(pauseMs)
        }
    } finally {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
    }
}

@Composable
fun AltimeterScreen(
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
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var pressureHpa by remember { mutableFloatStateOf(SensorManager.PRESSURE_STANDARD_ATMOSPHERE) }
    var seaLevelHpa by rememberSaveable { mutableFloatStateOf(1013.25f) }
    val historyAltitudes = remember { mutableStateListOf<Float>() }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var showSeaLevelSheet by rememberSaveable { mutableStateOf(false) }
    var showKnownAltSheet by rememberSaveable { mutableStateOf(false) }
    var seaLevelInput by rememberSaveable { mutableStateOf("1013.25") }
    var knownAltitudeInput by rememberSaveable { mutableStateOf("45") }

    val sensor = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(Sensor.TYPE_PRESSURE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onSensorEvent = { event ->
            showLoading = false
            val hpa = event.values.firstOrNull()?.takeIf { it > 0f } ?: return@rememberUtilityLifecycleSensor
            pressureHpa = hpa
            val alt = SensorManager.getAltitude(seaLevelHpa, hpa)
            if (historyAltitudes.size >= 40) historyAltitudes.removeAt(0)
            historyAltitudes.add(alt)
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

    val estimatedAltitudeM = SensorManager.getAltitude(seaLevelHpa, pressureHpa)
    val trendLabel = when {
        historyAltitudes.size < 2 -> "Steady"
        historyAltitudes.last() - historyAltitudes.first() > 1.2f -> "Rising"
        historyAltitudes.last() - historyAltitudes.first() < -1.2f -> "Falling"
        else -> "Steady"
    }
    val accent = colors.appsHue

    val reportText = remember(pressureHpa, estimatedAltitudeM, seaLevelHpa, trendLabel) {
        buildString {
            appendLine("Rubidium · Altimeter (Estimated)")
            appendLine(String.format(Locale.US, "Altitude: %.1f m (%s)", estimatedAltitudeM, trendLabel))
            appendLine(String.format(Locale.US, "Pressure: %.2f hPa | Sea-level ref: %.2f hPa", pressureHpa, seaLevelHpa))
        }
    }

    UtilityToolScaffold(
        title = "Altimeter",
        overline = "Utility · Barometric Pressure",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "altimeter_title",
        backTestTag = "altimeter_back_btn",
        modifier = modifier.testTag("altimeter_screen")
    ) {
        if (isUnsupported) {
            item(key = "altimeter_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Barometer (pressure) sensor",
                    explanation = "This device does not include a barometric pressure sensor.",
                    testTag = "altimeter_unsupported_panel"
                )
            }
        } else if (showLoading) {
            item(key = "altimeter_loading") {
                UtilityLoadingPanel(
                    label = "Sampling barometric pressure…",
                    accentColor = accent,
                    testTag = "altimeter_loading_panel"
                )
            }
        } else {
            item(key = "altimeter_hero") {
                Panel(
                    hue = accent,
                    testTag = "altimeter_hero_panel"
                ) {
                    val fg = LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = "$trendLabel · Estimated",
                            hue = colors.ink,
                            testTag = "altimeter_trend_pill"
                        )
                        ShapeTile(
                            icon = Icons.Rounded.Terrain,
                            shape = RubidiumShape.GEM,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Altimeter"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Numeral(
                        value = estimatedAltitudeM,
                        unit = "m",
                        decimals = 1,
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("altimeter_altitude_numeral")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.2f hPa · Ref %.2f hPa",
                            pressureHpa,
                            seaLevelHpa
                        ),
                        style = typography.label,
                        color = colors.mutedOn(accent, fg),
                        modifier = Modifier.testTag("altimeter_pressure_label")
                    )
                }
            }

            item(key = "altimeter_chart_and_cal") {
                Panel(testTag = "altimeter_calibration_panel") {
                    Text(
                        text = "Elevation trend",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.md))
                    if (historyAltitudes.isEmpty()) {
                        EmptyState(
                            title = "Awaiting pressure samples",
                            subtitle = "Trend fills automatically as barometric pressure readings arrive.",
                            accentColor = accent
                        )
                    } else {
                        LineChart(
                            values = if (historyAltitudes.size >= 2) historyAltitudes.toList() else listOf(estimatedAltitudeM, estimatedAltitudeM),
                            lineColor = colors.ink,
                            dotColor = accent,
                            modifier = Modifier.testTag("altimeter_trend_chart")
                        )
                    }
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Set sea-level hPa",
                            testTag = "altimeter_sea_level_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                seaLevelInput = String.format(Locale.US, "%.2f", seaLevelHpa)
                                showSeaLevelSheet = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "Calibrate to known altitude",
                            testTag = "altimeter_known_alt_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                knownAltitudeInput = String.format(Locale.US, "%.0f", estimatedAltitudeM)
                                showKnownAltSheet = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "altimeter_export") {
                UtilityExportFooter(
                    toolTitle = "Altimeter",
                    reportText = reportText,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "altimeter_export_bar"
                )
            }
        }
    }

    if (showSeaLevelSheet) {
        val fieldShape = RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showSeaLevelSheet = false },
            title = "Sea-level reference pressure",
            subtitle = "Default standard atmosphere is 1013.25 hPa",
            accentColor = accent
        ) {
            BasicTextField(
                value = seaLevelInput,
                onValueChange = { seaLevelInput = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("altimeter_sea_level_input")
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Reset 1013.25",
                    testTag = "altimeter_reset_1013_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = {
                        seaLevelHpa = 1013.25f
                        showSeaLevelSheet = false
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Apply",
                    testTag = "altimeter_apply_sea_level_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = {
                        val parsed = seaLevelInput.toFloatOrNull()
                        if (parsed != null && parsed in 850f..1100f) {
                            seaLevelHpa = parsed
                            showSeaLevelSheet = false
                        } else {
                            onShowSnackbar("Enter pressure between 850 and 1100 hPa")
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showKnownAltSheet) {
        val fieldShape = RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showKnownAltSheet = false },
            title = "Calibrate to known altitude",
            subtitle = "Adjusts sea-level reference to match your known elevation (meters)",
            accentColor = accent
        ) {
            BasicTextField(
                value = knownAltitudeInput,
                onValueChange = { knownAltitudeInput = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("altimeter_known_alt_input")
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Calibrate",
                testTag = "altimeter_calibrate_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                onClick = {
                    val knownMeters = knownAltitudeInput.toFloatOrNull()
                    if (knownMeters != null && knownMeters in -500f..10_000f) {
                        val factor = (1.0 - (knownMeters / 44_330.0)).coerceAtLeast(0.1)
                        val derivedSeaLevel = (pressureHpa / factor.pow(5.255)).toFloat()
                        seaLevelHpa = derivedSeaLevel.coerceIn(850f, 1100f)
                        showKnownAltSheet = false
                        onShowSnackbar(String.format(Locale.US, "Reference set to %.2f hPa", seaLevelHpa))
                    } else {
                        onShowSnackbar("Enter altitude in meters (-500 to 10,000)")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
