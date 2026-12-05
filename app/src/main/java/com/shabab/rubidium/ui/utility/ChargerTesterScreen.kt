package com.shabab.rubidium.ui.utility

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.tests.readBatteryCurrentMa
import com.shabab.rubidium.ui.lab.tests.resolveBatteryStatusLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

class ChargerTesterViewModel(
    private val utilityRepository: UtilityRepository,
    preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    val comparisons: StateFlow<List<ChargerReadingRecord>> = utilityRepository
        .observeChargerComparisons()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val preferences: StateFlow<InstrumentPreferences> =
        (preferencesRepository?.preferences ?: flowOf(InstrumentPreferences()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = InstrumentPreferences()
            )

    fun saveReading(
        name: String,
        peakWatts: Float,
        avgWatts: Float,
        voltageV: Float,
        currentMa: Int,
        chargerType: String
    ) {
        viewModelScope.launch {
            utilityRepository.saveChargerReading(
                name = name,
                peakWatts = peakWatts,
                avgWatts = avgWatts,
                voltageV = voltageV,
                currentMa = currentMa,
                chargerType = chargerType
            )
        }
    }

    fun deleteReading(id: String) {
        viewModelScope.launch {
            utilityRepository.deleteChargerReading(id)
        }
    }

    fun clearReadings() {
        viewModelScope.launch {
            utilityRepository.clearChargerReadings()
        }
    }

    class Factory(
        private val utilityRepository: UtilityRepository,
        private val preferencesRepository: PreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChargerTesterViewModel(
                utilityRepository = utilityRepository,
                preferencesRepository = preferencesRepository
            ) as T
        }
    }
}

private data class ChargerTelemetrySample(
    val isReady: Boolean = false,
    val isConnected: Boolean = false,
    val chargerType: String = "Battery",
    val statusLabel: String = "Discharging",
    val batteryPercent: Int = 0,
    val voltageV: Float = 0f,
    val currentMa: Int = 0,
    val watts: Float = 0f
)

private fun resolveUtilityChargerType(plugged: Int): String = when {
    plugged == BatteryManager.BATTERY_PLUGGED_AC -> "AC"
    plugged == BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        plugged == BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
    else -> "Battery"
}

private fun readBatterySnapshot(context: Context, stickyIntent: Intent?): ChargerTelemetrySample {
    val plugged = stickyIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val status = stickyIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val voltageMv = stickyIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val level = stickyIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
    val scale = (stickyIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
    val currentMa = readBatteryCurrentMa(context)
    val voltageV = (voltageMv / 1000f).takeIf { it > 0f } ?: 0f
    val watts = (abs(currentMa) / 1000f) * voltageV
    return ChargerTelemetrySample(
        isReady = true,
        isConnected = plugged != 0,
        chargerType = resolveUtilityChargerType(plugged),
        statusLabel = resolveBatteryStatusLabel(status),
        batteryPercent = ((level * 100f) / scale).toInt().coerceIn(0, 100),
        voltageV = voltageV,
        currentMa = currentMa,
        watts = watts
    )
}

@Composable
fun ChargerTesterScreen(
    viewModel: ChargerTesterViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    batteryUnsupportedOverride: Boolean? = null,
    batteryErrorOverride: String? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    val comparisons by viewModel.comparisons.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    val isUnsupported = batteryUnsupportedOverride
        ?: (prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED ||
            context.applicationContext.getSystemService(Context.BATTERY_SERVICE) == null)

    var errorMessage by remember(batteryErrorOverride) { mutableStateOf(batteryErrorOverride) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var sample by remember { mutableStateOf(ChargerTelemetrySample()) }
    val wattHistory = remember { mutableStateListOf<Float>() }
    var minWatts by remember { mutableStateOf<Float?>(null) }
    var maxWatts by remember { mutableStateOf(0f) }
    var sumWatts by remember { mutableStateOf(0f) }
    var countSamples by remember { mutableIntStateOf(0) }

    var showSaveSheet by rememberSaveable { mutableStateOf(false) }
    var readingNameDraft by rememberSaveable { mutableStateOf("45W brick + USB-C cable") }

    fun pushSample(next: ChargerTelemetrySample) {
        sample = next
        if (wattHistory.size >= 60) wattHistory.removeAt(0)
        wattHistory.add(next.watts)
        minWatts = minWatts?.let { minOf(it, next.watts) } ?: next.watts
        if (next.watts > maxWatts) maxWatts = next.watts
        sumWatts += next.watts
        countSamples += 1
    }

    LaunchedEffect(isUnsupported, errorMessage, retryNonce) {
        if (isUnsupported || errorMessage != null) return@LaunchedEffect
        val initialSticky = runCatching {
            ContextCompat.registerReceiver(
                context,
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()
        pushSample(readBatterySnapshot(context, initialSticky))
        while (isActive) {
            delay(1_000L)
            val sticky = runCatching {
                ContextCompat.registerReceiver(
                    context,
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }.getOrNull()
            pushSample(readBatterySnapshot(context, sticky))
        }
    }

    DisposableEffect(context, lifecycleOwner, isUnsupported, errorMessage) {
        if (isUnsupported || errorMessage != null) {
            return@DisposableEffect onDispose {}
        }
        var registered = false
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> pushSample(readBatterySnapshot(context, intent))
                    Intent.ACTION_POWER_CONNECTED,
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        val sticky = runCatching {
                            ContextCompat.registerReceiver(
                                context,
                                null,
                                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                                ContextCompat.RECEIVER_NOT_EXPORTED
                            )
                        }.getOrNull()
                        pushSample(readBatterySnapshot(context, sticky))
                    }
                }
            }
        }

        fun register() {
            if (!registered) {
                runCatching {
                    ContextCompat.registerReceiver(
                        context,
                        receiver,
                        filter,
                        ContextCompat.RECEIVER_EXPORTED
                    )
                    registered = true
                }
            }
        }

        fun unregister() {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
                registered = false
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            register()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    val avgWatts = if (countSamples > 0) sumWatts / countSamples else 0f
    val peakWatts = maxWatts.coerceAtLeast(sample.watts)
    val verdict = ChargerVerdict.fromWatts(peakWatts.takeIf { it > 0f } ?: sample.watts)
    val accent = colors.hardwareHue

    val reportSummary = remember(sample, minWatts, avgWatts, peakWatts, verdict, comparisons) {
        buildString {
            appendLine("Rubidium · Charger & Cable Tester (Estimated)")
            appendLine(String.format(Locale.US, "Live Power: %.1f W (%s)", sample.watts, verdict.label))
            appendLine(String.format(Locale.US, "Voltage: %.2f V | Current: %d mA", sample.voltageV, sample.currentMa))
            appendLine("Charger type: ${sample.chargerType} (${sample.statusLabel})")
            appendLine(
                String.format(
                    Locale.US,
                    "Min %.1f W | Avg %.1f W | Max %.1f W | Peak %.1f W",
                    minWatts ?: 0f,
                    avgWatts,
                    maxWatts,
                    peakWatts
                )
            )
            if (comparisons.isNotEmpty()) {
                appendLine("Saved comparisons (sorted by peak W):")
                comparisons.forEach { rec ->
                    appendLine(String.format(Locale.US, "- %s: %.1f W (%s)", rec.name, rec.peakWatts, rec.verdict.label))
                }
            }
        }
    }

    UtilityToolScaffold(
        title = "Charger & Cable",
        overline = "Utility · BatteryManager",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "charger_tester_title",
        backTestTag = "charger_tester_back_btn",
        modifier = modifier.testTag("charger_tester_screen")
    ) {
        if (errorMessage != null) {
            item(key = "charger_error") {
                UtilityErrorPanel(
                    title = "Battery telemetry error",
                    message = errorMessage ?: "Unable to read battery property.",
                    accentColor = accent,
                    onRetry = {
                        errorMessage = null
                        retryNonce += 1
                    },
                    testTag = "charger_error_panel"
                )
            }
        } else if (isUnsupported) {
            item(key = "charger_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "BatteryManager power telemetry",
                    explanation = "This device does not expose battery current and voltage properties.",
                    testTag = "charger_unsupported_panel"
                )
            }
        } else if (!sample.isReady) {
            item(key = "charger_loading") {
                UtilityLoadingPanel(
                    label = "Reading BatteryManager properties…",
                    accentColor = accent,
                    testTag = "charger_loading_panel"
                )
            }
        } else {
            if (prefs.simulatedAvailability == SimulatedAvailability.LIMITED) {
                item(key = "charger_limited_banner") {
                    AvailabilityBanner(
                        availability = LabAvailability.Limited(
                            reason = "Fuel gauge updates are averaged on this device.",
                            explanation = "Current direction and polling cadence depend on kernel PMIC drivers."
                        ),
                        testTag = "charger_limited_banner"
                    )
                }
            }

            // Live Power hero panel (only hue panel = 1)
            item(key = "charger_live_hero") {
                Panel(
                    hue = accent,
                    testTag = "charger_hero_panel"
                ) {
                    val fg = androidx.compose.material3.LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            LabPill(
                                text = "${verdict.label} · Estimated",
                                hue = colors.ink,
                                testTag = "charger_verdict_pill"
                            )
                            LabPill(
                                text = sample.chargerType,
                                hue = colors.surface,
                                testTag = "charger_type_pill"
                            )
                        }
                        ShapeTile(
                            icon = Icons.Rounded.ElectricalServices,
                            shape = RubidiumShape.COOKIE_9,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Charger power"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Numeral(
                        value = sample.watts,
                        unit = "W",
                        decimals = 1,
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("charger_live_watts")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "${sample.statusLabel} · Battery ${sample.batteryPercent}%",
                        style = typography.label,
                        color = colors.mutedOn(accent, fg),
                        modifier = Modifier.testTag("charger_status_line")
                    )
                }
            }

            // Voltage & Current live Numerals
            item(key = "charger_volts_amps") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    Panel(
                        hue = null,
                        testTag = "charger_voltage_panel",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Text(text = "Voltage", style = typography.label, color = colors.muted)
                        Spacer(Modifier.height(spacing.xs))
                        Numeral(
                            value = sample.voltageV,
                            unit = "V",
                            decimals = 2,
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("charger_live_voltage")
                        )
                    }
                    Panel(
                        hue = null,
                        testTag = "charger_current_panel",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Text(text = "Current", style = typography.label, color = colors.muted)
                        Spacer(Modifier.height(spacing.xs))
                        Numeral(
                            text = "${sample.currentMa}",
                            unit = "mA",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("charger_live_current")
                        )
                    }
                }
            }

            // 60-second LineChart + Min/Avg/Max/Peak
            item(key = "charger_chart_panel") {
                Panel(testTag = "charger_chart_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "60-second power trace",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        InkButton(
                            text = "Save reading",
                            testTag = "charger_save_reading_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.BookmarkAdd,
                            compact = true,
                            onClick = { showSaveSheet = true }
                        )
                    }
                    Spacer(Modifier.height(spacing.md))
                    LineChart(
                        values = if (wattHistory.size >= 2) wattHistory.toList() else listOf(sample.watts, sample.watts),
                        lineColor = colors.ink,
                        dotColor = accent,
                        modifier = Modifier.testTag("charger_watt_chart")
                    )
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ChargerStatItem("Min", minWatts ?: sample.watts, "charger_stat_min")
                        ChargerStatItem("Avg", avgWatts, "charger_stat_avg")
                        ChargerStatItem("Max", maxWatts, "charger_stat_max")
                        ChargerStatItem("Peak", peakWatts, "charger_stat_peak")
                    }
                }
            }

            // Tip & current direction note
            item(key = "charger_notes") {
                Panel(
                    hue = colors.well,
                    testTag = "charger_notes_panel"
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = accent)
                        Text(
                            text = "Testing tips & notes",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Tip: Compare chargers with the screen off and battery under 80%.",
                        style = typography.body,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Note: Current direction varies by device (some report positive mA while charging, others negative). Power (W) is estimated from V × |A|.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }

            // Saved comparison list
            item(key = "charger_comparisons_header") {
                SectionHeader(
                    title = "Saved comparisons",
                    actionLabel = if (comparisons.isNotEmpty()) "Clear" else null,
                    onActionClick = if (comparisons.isNotEmpty()) viewModel::clearReadings else null,
                    actionColor = colors.signalText
                )
            }

            if (comparisons.isEmpty()) {
                item(key = "charger_comparisons_empty") {
                    EmptyState(
                        title = "No saved charger readings",
                        subtitle = "Plug in a brick or cable, let wattage stabilize, and save a reading to compare peak output.",
                        accentColor = accent,
                        actionLabel = "Save current reading",
                        actionTestTag = "charger_empty_save_btn",
                        onAction = { showSaveSheet = true }
                    )
                }
            } else {
                items(
                    count = comparisons.size,
                    key = { idx -> comparisons[idx].id }
                ) { idx ->
                    val record = comparisons[idx]
                    Panel(testTag = "charger_comparison_${record.id}") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.md)
                            ) {
                                ShapeTile(
                                    icon = Icons.Rounded.BatteryChargingFull,
                                    shape = RubidiumShape.SUNNY,
                                    hue = if (record.verdict == ChargerVerdict.FAST) colors.cleanHue else accent,
                                    size = sizes.shapeTileSmall,
                                    contentDescription = record.name
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = record.name,
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(spacing.xs))
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s · Avg %.1f W · %.2f V · %d mA",
                                            record.chargerType,
                                            record.avgWatts,
                                            record.voltageV,
                                            record.currentMa
                                        ),
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Numeral(
                                        value = record.peakWatts,
                                        unit = "W",
                                        decimals = 1,
                                        size = NumeralSize.VITAL_22,
                                        color = colors.ink
                                    )
                                    LabPill(
                                        text = record.verdict.label,
                                        hue = if (record.verdict == ChargerVerdict.FAST) colors.cleanHue else colors.well
                                    )
                                }
                                InkButton(
                                    text = "Delete",
                                    testTag = "charger_delete_${record.id}",
                                    variant = InkButtonVariant.ICON,
                                    icon = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete ${record.name}",
                                    onClick = { viewModel.deleteReading(record.id) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "charger_export") {
                UtilityExportFooter(
                    toolTitle = "Charger & Cable",
                    reportText = reportSummary,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "charger_export_bar"
                )
            }
        }
    }

    if (showSaveSheet) {
        val fieldShape = androidx.compose.foundation.shape.RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showSaveSheet = false },
            title = "Save charger reading",
            subtitle = String.format(Locale.US, "Peak %.1f W · Avg %.1f W · Estimated", peakWatts, avgWatts),
            accentColor = accent
        ) {
            Text(
                text = "Adapter & cable label",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            BasicTextField(
                value = readingNameDraft,
                onValueChange = { readingNameDraft = it },
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("charger_save_name_input")
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Save to comparison list",
                testTag = "charger_save_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                onClick = {
                    viewModel.saveReading(
                        name = readingNameDraft,
                        peakWatts = peakWatts,
                        avgWatts = avgWatts,
                        voltageV = sample.voltageV,
                        currentMa = sample.currentMa,
                        chargerType = sample.chargerType
                    )
                    showSaveSheet = false
                    onShowSnackbar("Saved ${readingNameDraft.ifBlank { "Charger reading" }}")
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ChargerStatItem(label: String, watts: Float, testTag: String) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Column(modifier = Modifier.testTag(testTag)) {
        Text(text = label, style = typography.label, color = colors.muted)
        Numeral(
            value = watts,
            unit = "W",
            decimals = 1,
            size = NumeralSize.PANEL_16,
            color = colors.ink
        )
    }
}
