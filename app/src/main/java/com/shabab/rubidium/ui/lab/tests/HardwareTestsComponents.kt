package com.shabab.rubidium.ui.lab.tests

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.KeyboardCommandKey
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.BenchmarkRunEntry
import com.shabab.rubidium.data.model.DiagnosticRunRecord
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.LocalContainerColor
import com.shabab.rubidium.ui.design.components.LocalPlateColor
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TestStatusLed(
    status: TestStatus,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val containerBg = LocalContainerColor.current.takeIf { it != Color.Unspecified }
        ?: LocalPlateColor.current.takeIf { it != Color.Unspecified }
        ?: colors.paper
    val minDotContrast = if (colors.isHighContrast) 3.5f else 2.2f

    val rawColor = when (status) {
        TestStatus.PASS -> colors.cleanHue
        TestStatus.FAIL -> colors.danger
        TestStatus.SKIPPED -> colors.muted
        TestStatus.NOT_SUPPORTED -> colors.muted.copy(alpha = 0.45f)
        TestStatus.UNTESTED -> colors.muted
    }
    val effectiveColor = if (status == TestStatus.NOT_SUPPORTED) {
        rawColor
    } else if (wcagContrastRatio(rawColor, containerBg) < minDotContrast) {
        colors.ink
    } else {
        rawColor
    }

    val strokeWidth = sizes.gridLineStroke
    val diameter = sizes.liveDotSize

    Canvas(
        modifier = modifier
            .size(diameter)
            .semantics {
                contentDescription = "Status: ${status.label}"
                stateDescription = status.label
            }
    ) {
        if (status == TestStatus.UNTESTED) {
            val strokePx = strokeWidth.toPx()
            val radius = (size.minDimension - strokePx) / 2f
            drawCircle(
                color = effectiveColor,
                radius = radius.coerceAtLeast(1f),
                style = Stroke(width = strokePx)
            )
        } else {
            drawCircle(color = effectiveColor)
        }
    }
}

fun formatLastRunTime(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0L) return "Not yet run"
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    return "Last run ${fmt.format(Date(timestamp))}"
}

fun hardwareTestIcon(testId: String): ImageVector = when (testId) {
    "lcd_color_dead_pixel" -> Icons.Rounded.DisplaySettings
    "multi_touch" -> Icons.Rounded.TouchApp
    "touch_drawing" -> Icons.Rounded.Draw
    "touch_pressure_size" -> Icons.Rounded.TouchApp
    "panel_type_check" -> Icons.Rounded.Contrast
    "display_patterns" -> Icons.Rounded.GridView
    "burn_in_check" -> Icons.Rounded.Contrast
    "speaker" -> Icons.Rounded.VolumeUp
    "microphone" -> Icons.Rounded.Mic
    "vibration" -> Icons.Rounded.Vibration
    "flashlight" -> Icons.Rounded.FlashlightOn
    "headset_jack" -> Icons.Rounded.SettingsInputComponent
    "headset_audio" -> Icons.Rounded.Headphones
    "headset_microphone" -> Icons.Rounded.HeadsetMic
    "secondary_mics" -> Icons.Rounded.GraphicEq
    "acoustic_loopback" -> Icons.Rounded.SpeakerGroup
    "ringer_switch" -> Icons.Rounded.NotificationsOff
    "accelerometer" -> Icons.Rounded.Speed
    "gyroscope" -> Icons.Rounded.ScreenRotation
    "magnetometer" -> Icons.Rounded.Explore
    "proximity" -> Icons.Rounded.Sensors
    "light" -> Icons.Rounded.LightMode
    "barometer" -> Icons.Rounded.Speed
    "step_counter" -> Icons.Rounded.DirectionsWalk
    "ambient_temperature" -> Icons.Rounded.Thermostat
    "relative_humidity" -> Icons.Rounded.WaterDrop
    "buttons" -> Icons.Rounded.Tune
    "fingerprint" -> Icons.Rounded.Fingerprint
    "face_unlock" -> Icons.Rounded.Face
    "programmable_keys" -> Icons.Rounded.KeyboardCommandKey
    "charger" -> Icons.Rounded.BatteryChargingFull
    "usb" -> Icons.Rounded.Usb
    "camera_preview" -> Icons.Rounded.CameraAlt
    "wifi_module" -> Icons.Rounded.Wifi
    "bluetooth_module" -> Icons.Rounded.Bluetooth
    "gps" -> Icons.Rounded.SatelliteAlt
    "cellular_sim" -> Icons.Rounded.CellTower
    "call_function" -> Icons.Rounded.Call
    "nfc" -> Icons.Rounded.Nfc
    "wireless_charging" -> Icons.Rounded.Bolt
    "cpu_benchmark" -> Icons.Rounded.Speed
    "ram_test" -> Icons.Rounded.Memory
    "storage_speed_test" -> Icons.Rounded.Storage
    "stress_test" -> Icons.Rounded.LocalFireDepartment
    else -> Icons.Rounded.Sensors
}

fun howToFixCauseFor(testId: String): String = when (testId) {
    "lcd_color_dead_pixel" -> "Inspect the panel under uniform lighting with screen protectors removed; persistent stuck or dark subpixels indicate a panel hardware defect."
    "multi_touch" -> "Remove thick glass screen protectors, dry any moisture on the glass, and retest without a charger plugged in to rule out grounding interference."
    "touch_drawing" -> "Clean the glass surface and re-trace slow strokes along the failed edge or corner; repeated dead strips suggest digitizer damage."
    "touch_pressure_size" -> "Most capacitive phone screens do not report force-sensitive pressure levels; tap 'Not pressure sensitive (normal)' unless stylus or force touch is supported."
    "panel_type_check" -> "Run the check in a darkened room at maximum manual brightness with adaptive brightness turned off to judge backlight glow accurately."
    "display_patterns" -> "Disable eye-comfort filters, extra dim, or color-correction modes in Display settings, then retest banding and 120 Hz smoothness."
    "burn_in_check" -> "Persistent dark silhouettes on 50% gray are caused by uneven OLED subpixel wear (burn-in); temporary shadows on LCD usually fade after cooling."
    "speaker" -> "Check that media volume is raised, Bluetooth audio is disconnected, and loudspeaker mesh openings are clear of lint or dust."
    "microphone" -> "Clean the bottom pinhole microphone gently and verify no active voice recorder or call app holds exclusive microphone focus."
    "vibration" -> "Check Settings > Sound & vibration to verify Touch feedback and Notification vibration haptics are enabled before retesting."
    "flashlight" -> "Wait 30 seconds if another camera app recently closed or the device is hot, since thermal protection temporarily locks the rear LED torch."
    "headset_jack" -> "Push the 3.5 mm or USB-C plug firmly all the way in past any thick phone case, and clean pocket lint from the port."
    "headset_audio" -> "Re-seat the headset plug or re-pair Bluetooth headphones, confirm media volume is above zero, and select the device before playing."
    "headset_microphone" -> "Confirm your wired or Bluetooth headset actually includes an inline microphone and keep the mic capsule away from clothing rub."
    "secondary_mics" -> "Remove cases covering top/rear pinhole vents and tap gently near each microphone opening during its active window."
    "acoustic_loopback" -> "Re-run in a quieter room away from fans, keep cases off speaker/mic grilles, and hold the phone unobstructed at arm's length."
    "ringer_switch" -> "Flip the physical alert slider or ringer switch firmly past dust, or toggle Normal / Vibrate / Silent via the Android volume panel."
    "accelerometer" -> "Set the phone on a steady flat desk first without a magnetic kickstand case, then smoothly rotate through each orientation."
    "gyroscope" -> "Hold the phone completely still on a table during the drift check; magnetic cases or bumps during stationary sampling cause drift."
    "magnetometer" -> "Remove magnetic cases or desk accessories and wave the device in a wide figure-8 motion three times to recalibrate."
    "proximity" -> "Wipe smudges near the top speaker bezel and confirm any opaque screen protector does not block the optical emitter window."
    "light" -> "Uncover the top bezel completely and test near an indoor lamp so the ambient sensor registers at least a 5x lux increase."
    "barometer" -> "Keep the phone stationary away from fans or air vents for 5 seconds; avoid squeezing flexible back covers during the hold."
    "step_counter" -> "Walk 10 steady strides with the phone in hand or pocket so the hardware pedometer batches and emits step events."
    "ambient_temperature" -> "Most smartphones do not include an external ambient thermometer sensor; allow 5–10 seconds for thermal changes when present."
    "relative_humidity" -> "Most smartphones omit a hygrometer chip; when present, gently breathe warm air near the sensor vent and wait a few seconds."
    "buttons" -> "Remove stiff protective cases blocking volume or power buttons, and press Power to lock then unlock the screen during the check."
    "fingerprint" -> "Wipe the fingerprint sensor or glass area, ensure at least one finger is enrolled in Security settings, and re-authenticate with a dry finger."
    "face_unlock" -> "Ensure face unlock is enrolled in Security settings with adequate lighting; remember Android may automatically select fingerprint or face."
    "programmable_keys" -> "Check system Settings > Gestures or Button shortcuts to ensure the extra hardware key is not remapped or intercepted by the OS."
    "charger" -> "Try a known-good USB-C cable and wall adapter, and inspect the charging port gently for compacted lint."
    "usb" -> "Flip the USB-C connector, try a data-capable cable instead of a charge-only cord, or test with an OTG flash drive."
    "camera_preview" -> "Close background camera apps, wipe smudge marks off each lens glass, and switch lenses cleanly before capturing."
    "wifi_module" -> "Turn Wi-Fi on, grant Location / Nearby Wi-Fi access for scanning, and verify your router has an active internet uplink."
    "bluetooth_module" -> "Enable Bluetooth, keep a discoverable headset or nearby device within a few meters, and run the 10-second scan again."
    "gps" -> "Step outdoors away from tall buildings, verify Location is enabled in system settings, and wait up to 90 seconds for satellite lock."
    "cellular_sim" -> "Reseat the SIM tray or check eSIM profile activation, verify Mobile data is enabled, and step near a window if signal is below -110 dBm."
    "call_function" -> "Verify cellular registration and VoLTE/Wi-Fi Calling status, and test calling a friend's number or carrier voicemail."
    "nfc" -> "Turn NFC on in settings, remove thick metal cases or MagSafe wallets, and hold the tag flat against the upper-back NFC coil."
    "wireless_charging" -> "Center the back of the phone on a Qi pad without thick metal cases, or tap 'My phone has no wireless charging' if unsupported."
    "cpu_benchmark" -> "Close heavy background apps, let the device cool if warm, and disable battery saver so CPU clocks can boost cleanly."
    "ram_test" -> "Close background apps to free memory before testing; repeated 0x55/0xAA bit mismatches point to hardware RAM instability."
    "storage_speed_test" -> "Free enough storage above the chosen test size and avoid simultaneous heavy file transfers during the speed run."
    "stress_test" -> "Remove thick thermal cases and start at cool ambient temperatures with > 20% battery or charger attached."
    else -> "Clean the affected sensor or port area, remove restrictive cases or accessories, and re-run the check."
}

@Composable
fun TestHistorySheet(
    history: List<DiagnosticRunRecord>,
    benchmarkHistory: Map<String, List<BenchmarkRunEntry>> = emptyMap(),
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val dateFmt = SimpleDateFormat("MMM d · HH:mm", Locale.US)

    BackHandler(onBack = onDismiss)

    val allBenchEntries = benchmarkHistory.values
        .flatten()
        .sortedByDescending { it.timestamp }
    val cpuScores = benchmarkHistory["cpu_benchmark"]
        .orEmpty()
        .asReversed()
        .map { it.primaryScore }
    val diagPassValues = history
        .take(5)
        .asReversed()
        .map { run ->
            val denom = (run.passCount + run.failCount + run.skippedCount).coerceAtLeast(1)
            (run.passCount * 100f) / denom.toFloat()
        }
    val chartValues = when {
        cpuScores.size >= 2 -> cpuScores
        diagPassValues.size >= 2 -> diagPassValues
        else -> emptyList()
    }
    val chartTitle = if (cpuScores.size >= 2) {
        "CPU benchmark history trend (relative to this app only)"
    } else {
        "Diagnostic pass rate trend (%)"
    }

    Sheet(
        onDismiss = onDismiss,
        title = "Diagnostic history",
        subtitle = "Last 5 full diagnostic runs & benchmark history",
        accentColor = colors.hardwareHue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hw_tests_history_sheet"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            if (chartValues.size >= 2) {
                Panel(hue = colors.well, testTag = "hw_tests_history_chart_panel") {
                    Text(
                        text = chartTitle,
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.xs))
                    LineChart(
                        values = chartValues,
                        lineColor = colors.ink,
                        dotColor = colors.hardwareHue,
                        height = sizes.miniChartHeight,
                        compact = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hw_tests_history_chart")
                    )
                }
            }

            if (allBenchEntries.isNotEmpty()) {
                Panel(hue = colors.well, testTag = "hw_tests_benchmark_history_panel") {
                    Text(
                        text = "Performance benchmark runs",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    allBenchEntries.take(6).forEachIndexed { idx, entry ->
                        val title = HardwareTestCatalog.findById(entry.testId)?.title ?: entry.testId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xs)
                                .testTag("hw_tests_bench_history_item_$idx"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "$title · ${dateFmt.format(Date(entry.timestamp))}",
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.secondaryLabel ?: entry.primaryLabel,
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            Spacer(Modifier.width(spacing.sm))
                            LabPill(
                                text = entry.primaryLabel,
                                hue = colors.surface
                            )
                        }
                    }
                }
            }

            if (history.isEmpty() && allBenchEntries.isEmpty()) {
                Panel(hue = colors.well) {
                    Text(
                        text = "No completed diagnostic runs yet. Run the full diagnostic or any performance benchmark to record history.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            } else {
                history.take(5).forEachIndexed { idx, run ->
                    Panel(
                        hue = colors.well,
                        testTag = "hw_tests_history_item_$idx"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = dateFmt.format(Date(run.timestamp)),
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${run.passCount} passed · ${run.failCount} failed · ${run.skippedCount} skipped",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            Spacer(Modifier.width(spacing.sm))
                            LabPill(
                                text = "${run.passCount + run.failCount + run.skippedCount}/${run.totalCount}",
                                hue = colors.surface
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Done",
                testTag = "hw_tests_history_done_btn",
                variant = InkButtonVariant.INK,
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs)
            )
        }
    }
}
