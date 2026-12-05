package com.shabab.rubidium.ui.utility.sensors

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.fake.FakeUtilityRepository
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityErrorPanel
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import com.shabab.rubidium.ui.utility.UtilityLoadingPanel
import com.shabab.rubidium.ui.utility.UtilityToolScaffold
import com.shabab.rubidium.ui.utility.UtilityUnsupportedPanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private const val MAX_CHARGER_TRACE_POINTS = 60

private data class LiveChargerTelemetry(
    val watts: Float = 0f,
    val voltageV: Float = 0f,
    val currentMa: Int = 0,
    val rawCurrentMa: Int = 0,
    val chargerType: String = "Battery",
    val statusLabel: String = "Sampling",
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false
)

@Composable
fun ChargerTesterScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    repository: UtilityRepository = remember { FakeUtilityRepository() },
    sensorPresentOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val triggerHaptic = rememberInstrumentHaptic()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    val batteryManager = remember(context) {
        context.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    }
    val isUnsupported = sensorPresentOverride == false || batteryManager == null

    var isLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var liveTelemetry by remember { mutableStateOf<LiveChargerTelemetry?>(null) }

    val wattHistory = remember { mutableStateListOf<Float>() }
    var minWatts by remember { mutableStateOf<Float?>(null) }
    var maxWatts by remember { mutableFloatStateOf(0f) }
    var peakWatts by remember { mutableFloatStateOf(0f) }
    var sumWatts by remember { mutableFloatStateOf(0f) }
    var sampleCount by remember { mutableIntStateOf(0) }

    var showSaveSheet by remember { mutableStateOf(false) }
    var readingName by rememberSaveable { mutableStateOf("") }

    val savedComparisons by repository.observeChargerComparisons()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val sortedComparisons = remember(savedComparisons) {
        savedComparisons.sortedByDescending { it.peakWatts }
    }

    fun recordSample(sample: LiveChargerTelemetry) {
        liveTelemetry = sample
        if (wattHistory.size >= MAX_CHARGER_TRACE_POINTS) {
            wattHistory.removeAt(0)
        }
        wattHistory.add(sample.watts)
        minWatts = minWatts?.let { minOf(it, sample.watts) } ?: sample.watts
        maxWatts = maxOf(maxWatts, sample.watts)
        peakWatts = maxOf(peakWatts, sample.watts)
        sumWatts += sample.watts
        sampleCount += 1
        isLoading = false
        errorMessage = null
    }

    // Listen to plug/unplug events only while screen lifecycle is started
    DisposableEffect(context, lifecycleOwner, isUnsupported) {
        if (isUnsupported) return@DisposableEffect onDispose {}

        var registered = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                readBatteryTelemetry(context, batteryManager)?.let(::recordSample)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }

        fun registerIfNeeded() {
            if (!registered) {
                runCatching { context.registerReceiver(receiver, filter) }
                registered = true
            }
        }

        fun unregisterIfNeeded() {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
                registered = false
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            registerIfNeeded()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> registerIfNeeded()
                Lifecycle.Event.ON_STOP -> unregisterIfNeeded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterIfNeeded()
        }
    }

    // Poll real BatteryManager once per second ONLY while visible (STARTED)
    LaunchedEffect(lifecycleOwner, isUnsupported, retryNonce) {
        if (isUnsupported) {
            isLoading = false
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (liveTelemetry == null) isLoading = true
            while (isActive) {
                val sample = readBatteryTelemetry(context, batteryManager)
                if (sample != null) {
                    recordSample(sample)
                } else {
                    isLoading = false
                    errorMessage = "Unable to read battery telemetry from BatteryManager."
                }
                delay(1_000L)
            }
        }
    }

    val current = liveTelemetry
    val avgWatts = if (sampleCount > 0) sumWatts / sampleCount.toFloat() else 0f
    val verdict = ChargerVerdict.fromWatts(peakWatts.coerceAtLeast(current?.watts ?: 0f))
    val verdictHue = when (verdict) {
        ChargerVerdict.FAST -> colors.cleanHue
        ChargerVerdict.NORMAL -> colors.hardwareHue
        ChargerVerdict.SLOW -> colors.warn
    }

    UtilityToolScaffold(
        title = "Charger tester",
        overline = "Hardware · Power Lab",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "charger_screen_title",
        backTestTag = "charger_back_btn",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Reset charger session",
                testTag = "charger_reset_btn",
                onClick = {
                    triggerHaptic(false)
                    wattHistory.clear()
                    minWatts = null
                    maxWatts = 0f
                    peakWatts = 0f
                    sumWatts = 0f
                    sampleCount = 0
                    errorMessage = null
                    retryNonce += 1
                }
            )
        },
        modifier = modifier
    ) {
        when {
            isUnsupported -> {
                item(key = "charger_unsupported") {
                    UtilityUnsupportedPanel(
                        sensorName = "BatteryManager",
                        explanation = "This device does not expose battery telemetry for charger power estimates.",
                        testTag = "charger_unsupported_panel"
                    )
                }
            }
            errorMessage != null && current == null -> {
                item(key = "charger_error") {
                    UtilityErrorPanel(
                        title = "Charger sensor unavailable",
                        message = errorMessage ?: "Unable to read power status.",
                        accentColor = accent,
                        onRetry = {
                            triggerHaptic(false)
                            errorMessage = null
                            isLoading = true
                            retryNonce += 1
                        },
                        testTag = "charger_error_panel"
                    )
                }
            }
            isLoading || current == null -> {
                item(key = "charger_loading") {
                    UtilityLoadingPanel(
                        label = "Sampling BatteryManager…",
                        accentColor = accent,
                        testTag = "charger_loading_panel"
                    )
                }
            }
            else -> {
                // Hero live power panel
                item(key = "charger_hero") {
                    Panel(hue = accent, testTag = "charger_hero_panel") {
                        val fg = LocalContentColor.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LabPill(
                                    text = "${verdict.label} · Estimated",
                                    hue = verdictHue,
                                    testTag = "charger_verdict_pill"
                                )
                                LabPill(
                                    text = current.chargerType,
                                    hue = colors.ink,
                                    testTag = "charger_type_pill"
                                )
                            }
                            ShapeTile(
                                icon = Icons.Rounded.Bolt,
                                shape = RubidiumShape.BURST,
                                hue = colors.ink,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Power flow"
                            )
                        }
                        Spacer(Modifier.height(spacing.gap))
                        Numeral(
                            value = current.watts,
                            unit = "W",
                            decimals = 1,
                            size = NumeralSize.DISPLAY_72,
                            color = fg,
                            modifier = Modifier.testTag("charger_live_watts")
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "${current.statusLabel} · ${current.batteryPercent}% · Estimated from V × mA",
                            style = typography.label,
                            color = colors.mutedOn(accent, fg)
                        )
                    }
                }

                // Live Voltage & Current
                item(key = "charger_volts_amps") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        Panel(
                            testTag = "charger_voltage_panel",
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Text(text = "Voltage", style = typography.label, color = colors.muted)
                            Spacer(Modifier.height(spacing.xs))
                            Numeral(
                                value = current.voltageV,
                                unit = "V",
                                decimals = 2,
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("charger_live_voltage")
                            )
                        }
                        Panel(
                            testTag = "charger_current_panel",
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Text(text = "Current", style = typography.label, color = colors.muted)
                            Spacer(Modifier.height(spacing.xs))
                            Numeral(
                                text = "${current.currentMa}",
                                unit = "mA",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("charger_live_current")
                            )
                            Text(
                                text = "Raw ${current.rawCurrentMa} mA",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                }

                // 60-point chart + min/avg/max/peak + Save reading
                item(key = "charger_chart_panel") {
                    Panel(testTag = "charger_chart_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "60-second power trace",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Text(
                                    text = "Estimated · Updates 1/s while visible",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            InkButton(
                                text = "Save reading",
                                testTag = "charger_save_btn",
                                variant = InkButtonVariant.INK,
                                icon = Icons.Rounded.BookmarkAdd,
                                compact = true,
                                onClick = {
                                    triggerHaptic(false)
                                    if (readingName.isBlank()) {
                                        readingName = "${current.chargerType} ${String.format(Locale.US, "%.0f", peakWatts)}W cable"
                                    }
                                    showSaveSheet = true
                                }
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        LineChart(
                            values = if (wattHistory.size >= 2) wattHistory.toList() else listOf(current.watts, current.watts),
                            lineColor = colors.ink,
                            dotColor = accent,
                            modifier = Modifier.testTag("charger_watt_chart")
                        )
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ChargerStatCell("Min", minWatts ?: current.watts, "charger_stat_min")
                            ChargerStatCell("Avg", avgWatts, "charger_stat_avg")
                            ChargerStatCell("Max", maxWatts, "charger_stat_max")
                            ChargerStatCell("Peak", peakWatts, "charger_stat_peak")
                        }
                    }
                }

                // Testing tip + current direction note
                item(key = "charger_tip_note") {
                    Panel(hue = colors.surfaceTonal, testTag = "charger_tip_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.Top
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Info,
                                shape = RubidiumShape.PENTAGON,
                                hue = accent,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Charger testing tip"
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Charging thresholds & sign convention",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = "Fast ≥ 18 W · Normal 7.5–18 W · Slow < 7.5 W (Estimated). " +
                                        "Tip: test with screen brightness down below 80% battery—phones throttle wattage near full.",
                                    style = typography.body,
                                    color = colors.ink
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = "Note: Current direction (positive vs. negative µA/mA while charging) varies by device firmware.",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                    }
                }

                // Comparison list sorted by peak watts
                item(key = "charger_comparisons") {
                    Panel(testTag = "charger_comparisons_panel") {
                        SectionHeader(
                            title = "Charger comparisons",
                            actionLabel = if (sortedComparisons.isEmpty()) null else "Peak W ↓",
                            actionColor = accent
                        )
                        Spacer(Modifier.height(spacing.sm))
                        if (sortedComparisons.isEmpty()) {
                            Text(
                                text = "No saved charger readings yet. Tap Save reading to compare bricks and cables.",
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.testTag("charger_comparisons_empty")
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                sortedComparisons.forEach { record ->
                                    val recHue = when (record.verdict) {
                                        ChargerVerdict.FAST -> colors.cleanHue
                                        ChargerVerdict.NORMAL -> colors.hardwareHue
                                        ChargerVerdict.SLOW -> colors.warn
                                    }
                                    ListRow(
                                        title = record.name,
                                        subtitle = String.format(
                                            Locale.US,
                                            "Peak %.1f W · Avg %.1f W · %.2f V · %s",
                                            record.peakWatts,
                                            record.avgWatts,
                                            record.voltageV,
                                            record.chargerType
                                        ),
                                        icon = Icons.Rounded.Power,
                                        shape = RubidiumShape.GEM,
                                        hue = recHue,
                                        testTag = "charger_cmp_${record.id}",
                                        onClick = {
                                            triggerHaptic(false)
                                            onShowSnackbar("${record.name}: ${String.format(Locale.US, "%.1f", record.peakWatts)} W peak")
                                        },
                                        trailingContent = {
                                            LabPill(
                                                text = record.verdict.label,
                                                hue = recHue
                                            )
                                            Spacer(Modifier.width(spacing.xs))
                                            InkButton(
                                                text = "Delete reading",
                                                testTag = "charger_cmp_del_${record.id}",
                                                variant = InkButtonVariant.ICON,
                                                icon = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete ${record.name}",
                                                onClick = {
                                                    triggerHaptic(false)
                                                    scope.launch {
                                                        repository.deleteChargerReading(record.id)
                                                        onShowSnackbar("Removed ${record.name}")
                                                    }
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Export summary footer
                item(key = "charger_export") {
                    UtilityExportFooter(
                        toolTitle = "Charger tester",
                        reportText = buildChargerReport(current, avgWatts, peakWatts, verdict),
                        onShowSnackbar = onShowSnackbar,
                        testTag = "charger_export_bar"
                    )
                }
            }
        }
    }

    if (showSaveSheet && current != null) {
        Sheet(
            onDismiss = { showSaveSheet = false },
            title = "Save charger reading",
            subtitle = String.format(Locale.US, "Peak %.1f W · Avg %.1f W · %s", peakWatts, avgWatts, current.chargerType),
            accentColor = accent
        ) {
            val fieldShape = RoundedCornerShape(radii.inner)
            Text(
                text = "Brick or cable label",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.sm),
                contentAlignment = Alignment.CenterStart
            ) {
                if (readingName.isEmpty()) {
                    Text(
                        text = "e.g., 30W USB-C PD brick",
                        style = typography.body,
                        color = colors.muted
                    )
                }
                BasicTextField(
                    value = readingName,
                    onValueChange = { readingName = it },
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("charger_save_name_input")
                )
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Save to comparison list",
                testTag = "charger_save_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                enabled = readingName.trim().isNotEmpty(),
                onClick = {
                    val cleanName = readingName.trim()
                    if (cleanName.isNotEmpty()) {
                        triggerHaptic(false)
                        scope.launch {
                            repository.saveChargerReading(
                                name = cleanName,
                                peakWatts = peakWatts.coerceAtLeast(current.watts),
                                avgWatts = avgWatts.coerceAtLeast(current.watts),
                                voltageV = current.voltageV,
                                currentMa = current.currentMa,
                                chargerType = current.chargerType
                            )
                        }
                        showSaveSheet = false
                        readingName = ""
                        onShowSnackbar("Saved \"$cleanName\"")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ChargerStatCell(
    label: String,
    watts: Float,
    testTag: String
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Column(modifier = Modifier.testTag(testTag)) {
        Text(text = label, style = typography.label, color = colors.muted)
        Text(
            text = String.format(Locale.US, "%.1f W", watts),
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun readBatteryTelemetry(
    context: Context,
    batteryManager: BatteryManager?
): LiveChargerTelemetry? {
    batteryManager ?: return null
    val intent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull() ?: return null

    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val percent = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

    val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
    val voltageV = if (voltageMv > 100) voltageMv / 1000f else 0f

    val rawMicroAmps = runCatching {
        batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    }.getOrDefault(0)
    val rawMa = if (rawMicroAmps == Int.MIN_VALUE) 0 else rawMicroAmps / 1000
    val absMa = abs(rawMa)

    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    val chargerType = when {
        (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC"
        (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
        (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "Wireless"
        (plugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> "Dock"
        else -> "Battery"
    }

    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val statusLabel = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
        else -> "Unknown"
    }

    val watts = (voltageV * (absMa / 1000f)).coerceAtLeast(0f)
    return LiveChargerTelemetry(
        watts = watts,
        voltageV = voltageV,
        currentMa = absMa,
        rawCurrentMa = rawMa,
        chargerType = chargerType,
        statusLabel = statusLabel,
        batteryPercent = percent,
        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0
    )
}

private fun buildChargerReport(
    current: LiveChargerTelemetry,
    avgWatts: Float,
    peakWatts: Float,
    verdict: ChargerVerdict
): String = String.format(
    Locale.US,
    "Rubidium Charger Tester (Estimated)\n" +
        "Power: %.1f W · Peak %.1f W · Avg %.1f W\n" +
        "Voltage: %.2f V · Current: %d mA (raw %d mA)\n" +
        "Charger: %s (%s) · Verdict: %s",
    current.watts,
    peakWatts,
    avgWatts,
    current.voltageV,
    current.currentMa,
    current.rawCurrentMa,
    current.chargerType,
    current.statusLabel,
    verdict.label
)
