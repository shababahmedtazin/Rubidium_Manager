package com.shabab.rubidium.ui.lab.tests

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import java.util.Locale

data class PerformanceSafetySnapshot(
    val batteryPct: Int = 100,
    val isCharging: Boolean = false,
    val temperatureC: Float = 30.0f,
    val thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
    val cpuClockAvgMhz: Int = 0,
    val lowMemoryWarning: Boolean = false
) {
    val isLowBatteryWarning: Boolean
        get() = batteryPct in 0..19 && !isCharging

    val isThermalSevereOrHigher: Boolean
        get() = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

    val thermalStatusLabel: String
        get() = thermalStatusToLabel(thermalStatus)
}

internal fun thermalStatusToLabel(status: Int): String = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> "Nominal"
    PowerManager.THERMAL_STATUS_LIGHT -> "Light"
    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
    PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
    PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
    PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
    else -> "Unknown"
}

internal fun readCpuAverageMhz(): Int {
    var totalKhz = 0L
    var count = 0
    for (cpuIdx in 0 until 16) {
        val f = File("/sys/devices/system/cpu/cpu$cpuIdx/cpufreq/scaling_cur_freq")
        if (!f.exists()) continue
        val khz = runCatching { f.readText().trim().toLong() }.getOrNull()
        if (khz != null && khz > 0L) {
            totalKhz += khz
            count += 1
        }
    }
    return if (count > 0) ((totalKhz / count) / 1000L).toInt() else 0
}

internal fun readThermalZoneTempC(): Float? {
    for (zone in 0..10) {
        val f = File("/sys/class/thermal/thermal_zone$zone/temp")
        if (!f.exists()) continue
        val raw = runCatching { f.readText().trim().toFloatOrNull() }.getOrNull() ?: continue
        val tempC = if (raw > 200f) raw / 1000f else raw
        if (tempC in 10f..110f) return tempC
    }
    return null
}

/**
 * W3.5 stress-test sampling: average CPU frequency as a percentage of the
 * per-core maximum (scaling_cur_freq / scaling_max_freq, averaged over all
 * readable cores). Null when cpufreq sysfs is unreadable (SELinux masks it
 * on some phones) — the caller then shows "—" instead of inventing a value.
 */
internal fun readCpuFreqLoadPercent(): Float? {
    var totalPct = 0f
    var count = 0
    for (cpuIdx in 0 until 16) {
        val cur = File("/sys/devices/system/cpu/cpu$cpuIdx/cpufreq/scaling_cur_freq")
        val max = File("/sys/devices/system/cpu/cpu$cpuIdx/cpufreq/scaling_max_freq")
        if (!cur.exists() || !max.exists()) continue
        val curKhz = runCatching { cur.readText().trim().toLong() }.getOrNull() ?: continue
        val maxKhz = runCatching { max.readText().trim().toLong() }.getOrNull() ?: continue
        if (curKhz > 0L && maxKhz > 0L) {
            totalPct += (curKhz.toFloat() / maxKhz.toFloat()) * 100f
            count += 1
        }
    }
    return if (count > 0) (totalPct / count).coerceIn(0f, 100f) else null
}

internal fun readPerformanceSafetySnapshot(
    context: Context,
    trimMemoryTriggered: Boolean,
    thermalOverride: Int? = null,
    batteryPctOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    tempOverrideC: Float? = null,
    lowMemoryOverride: Boolean? = null
): PerformanceSafetySnapshot {
    val stickyBattery = runCatching {
        ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }.getOrNull()

    val level = stickyBattery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = (stickyBattery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
    val plugged = stickyBattery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val status = stickyBattery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val tempTenths = stickyBattery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1

    val realBatteryPct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 85
    val realCharging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val realTempC = when {
        tempTenths in 50..1200 -> tempTenths / 10f
        else -> readThermalZoneTempC() ?: 31.0f
    }

    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val realThermal = runCatching { pm?.currentThermalStatus }.getOrNull() ?: PowerManager.THERMAL_STATUS_NONE

    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am?.getMemoryInfo(memInfo) }

    val realLowMem = trimMemoryTriggered || memInfo.lowMemory

    return PerformanceSafetySnapshot(
        batteryPct = batteryPctOverride ?: realBatteryPct,
        isCharging = isChargingOverride ?: realCharging,
        temperatureC = tempOverrideC ?: realTempC,
        thermalStatus = thermalOverride ?: realThermal,
        cpuClockAvgMhz = readCpuAverageMhz(),
        lowMemoryWarning = lowMemoryOverride ?: realLowMem
    )
}

@Composable
internal fun rememberPerformanceSafetyMonitor(
    thermalStatusOverride: Int? = null,
    batteryPctOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    tempOverrideC: Float? = null,
    lowMemoryOverride: Boolean? = null
): PerformanceSafetySnapshot {
    val context = LocalContext.current
    var trimTriggered by remember { mutableStateOf(false) }
    var listenerThermal by remember { mutableIntStateOf(PowerManager.THERMAL_STATUS_NONE) }
    var hasListenerThermal by remember { mutableStateOf(false) }
    var snapshot by remember {
        mutableStateOf(
            readPerformanceSafetySnapshot(
                context = context,
                trimMemoryTriggered = false,
                thermalOverride = thermalStatusOverride,
                batteryPctOverride = batteryPctOverride,
                isChargingOverride = isChargingOverride,
                tempOverrideC = tempOverrideC,
                lowMemoryOverride = lowMemoryOverride
            )
        )
    }

    DisposableEffect(context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
            listenerThermal = status
            hasListenerThermal = true
        }
        runCatching { pm?.addThermalStatusListener(thermalListener) }

        val memCallback = object : ComponentCallbacks2 {
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                // W3.5: abort at RUNNING_CRITICAL, not RUNNING_LOW — the RAM
                // test itself allocates heavily and would trip the lower
                // threshold on its own.
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                    trimTriggered = true
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Suppress("DEPRECATION")
            override fun onLowMemory() {
                trimTriggered = true
            }
        }
        runCatching { context.applicationContext.registerComponentCallbacks(memCallback) }

        onDispose {
            runCatching { pm?.removeThermalStatusListener(thermalListener) }
            runCatching { context.applicationContext.unregisterComponentCallbacks(memCallback) }
        }
    }

    LaunchedEffect(
        trimTriggered,
        hasListenerThermal,
        listenerThermal,
        thermalStatusOverride,
        batteryPctOverride,
        isChargingOverride,
        tempOverrideC,
        lowMemoryOverride
    ) {
        while (isActive) {
            val base = readPerformanceSafetySnapshot(
                context = context,
                trimMemoryTriggered = trimTriggered,
                thermalOverride = thermalStatusOverride ?: if (hasListenerThermal) listenerThermal else null,
                batteryPctOverride = batteryPctOverride,
                isChargingOverride = isChargingOverride,
                tempOverrideC = tempOverrideC,
                lowMemoryOverride = lowMemoryOverride
            )
            snapshot = base
            delay(500L)
        }
    }

    return snapshot
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PerformanceSafetyBanner(
    safety: PerformanceSafetySnapshot,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        if (safety.isLowBatteryWarning) {
            Panel(
                hue = colors.warn,
                testTag = "perf_low_battery_warning"
            ) {
                val fg = colors.onHue(colors.warn)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.WarningAmber,
                        shape = RubidiumShape.PENTAGON,
                        hue = colors.surface,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Low battery warning"
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Battery low (${safety.batteryPct}%)",
                            style = typography.panelTitle,
                            color = fg
                        )
                        Text(
                            text = "Battery is under 20% and not charging. Benchmarks consume heavy power — connect a charger before long runs.",
                            style = typography.body,
                            color = colors.mutedOn(colors.warn, fg)
                        )
                    }
                }
            }
        }

        Panel(
            hue = colors.well,
            testTag = "perf_live_thermal_panel"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Live temperature",
                        style = typography.label,
                        color = colors.muted
                    )
                    Numeral(
                        text = String.format(Locale.US, "%.1f", safety.temperatureC),
                        unit = "°C",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("perf_live_temp_numeral")
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    LabPill(
                        text = "Thermal: ${safety.thermalStatusLabel}",
                        hue = when {
                            safety.isThermalSevereOrHigher -> colors.danger
                            safety.thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> colors.warn
                            else -> colors.surface
                        },
                        testTag = "perf_thermal_status_pill"
                    )
                    LabPill(
                        text = if (safety.isCharging) "${safety.batteryPct}% Charging" else "${safety.batteryPct}% Battery",
                        hue = if (safety.isLowBatteryWarning) colors.warn else colors.surface,
                        testTag = "perf_battery_pill"
                    )
                }
            }
        }
    }
}

@Composable
internal fun PerformanceRelativeNotePanel(
    extraNote: String? = null,
    testTag: String = "perf_relative_note_panel"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    Panel(hue = colors.well, testTag = testTag) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            SignalDot(color = colors.hardwareHue)
            Text(
                text = if (extraNote.isNullOrBlank()) {
                    "Scores and timings are relative to this app only; not comparable to other benchmarks."
                } else {
                    "$extraNote Scores and timings are relative to this app only; not comparable to other benchmarks."
                },
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * W3.5 kill switch: when the app goes to the background mid-test, abort the
 * run (the benchmark numbers are meaningless if the run was throttled or
 * frozen in the background, and a runaway test must not keep burning power
 * unseen). The stress test is EXEMPT per the prompt — its keep-screen-on
 * keeps it in the foreground, and it is the one long run the user watches.
 */
@Composable
internal fun PerformanceBackgroundAbortEffect(
    enabled: Boolean,
    onBackground: () -> Unit
) {
    if (!enabled) return
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        onBackground()
    }
}
