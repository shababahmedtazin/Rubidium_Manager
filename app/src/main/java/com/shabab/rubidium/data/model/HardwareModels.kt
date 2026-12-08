package com.shabab.rubidium.data.model

enum class DeviceInfoTab(val label: String) {
    SOC("SoC"),
    CPU("CPU"),
    GPU("GPU"),
    MEMORY("Memory"),
    SCREEN("Screen"),
    BATTERY("Battery"),
    SYSTEM("System"),
    KERNEL("Kernel"),
    NETWORK("Network")
}

data class DeviceSpecItem(
    val id: String,
    val label: String,
    val value: String
)

data class DeviceInfoSnapshot(
    val socName: String,
    val socSubtitle: String,
    val specsByTab: Map<DeviceInfoTab, List<DeviceSpecItem>>,
    val cpuCores: List<CpuCoreMetric>,
    val governor: CpuGovernor
) {
    fun buildFullReport(): String = buildString {
        appendLine("Rubidium Hardware Report")
        appendLine("SoC: $socName ($socSubtitle)")
        DeviceInfoTab.entries.forEach { tab ->
            appendLine()
            appendLine("[${tab.label}]")
            specsByTab[tab].orEmpty().forEach { item ->
                appendLine("${item.label}: ${item.value}")
            }
        }
    }
}

data class ChargingSessionRecord(
    val id: String,
    val dateLabel: String,
    val windowLabel: String,
    val rangeLabel: String,
    val peakWatts: Float,
    val durationLabel: String
)

data class ChargingSpan(
    val startIndex: Int,
    val endIndex: Int
)

enum class BatteryChargerType(val label: String) {
    AC("AC"),
    USB("USB"),
    WIRELESS("Wireless"),
    NONE("Battery")
}

data class BatteryTelemetry(
    val levelPercent: Float,
    val isCharging: Boolean,
    val chargeWatts: Float,
    val currentMa: Int,
    val healthPercent: Int,
    val cycles: Int,
    val tempC: Float,
    val voltageMv: Int,
    val technology: String,
    val designCapacityMah: Int,
    val currentCapacityMah: Int,
    val timeEstimateLabel: String,
    val history24h: List<Float>,
    val chargingSpans: List<ChargingSpan>,
    val screenOnTimeLabel: String,
    val drainPerHourLabel: String,
    val deepSleepRatioLabel: String,
    val chargingHistory: List<ChargingSessionRecord>,
    val chargeLimitAlertPct: Int,
    val healthStateLabel: String = "Good",
    val chargerType: BatteryChargerType = if (isCharging) BatteryChargerType.AC else BatteryChargerType.NONE,
    val chargerTypeDetail: String = if (isCharging) "AC · USB-PD 3.0 PPS" else "None (Discharging)",
    val dischargePerHourPct: Float = 6.4f,
    val powerProfileLabel: String = "5,000 mAh nominal · power_profile.xml (Estimated)",
    val kernelProfileLabel: String = "bms_fuelgauge · Thermal taper 41.0°C",
    val voltageHistory: List<Float> = emptyList(),
    val currentHistory: List<Float> = emptyList(),
    val thermalThrottlingStatus: String = "None",
    val isThermallyThrottled: Boolean = false
)

enum class SensorType(val shortName: String) {
    ACCELEROMETER("Accelerometer"),
    GYROSCOPE("Gyroscope"),
    MAGNETOMETER("Magnetometer"),
    LIGHT("Ambient Light"),
    PROXIMITY("Proximity"),
    BAROMETER("Barometer"),
    GRAVITY("Gravity"),
    STEP_COUNTER("Steps")
}

enum class SensorRate(val label: String, val millis: Long) {
    SLOW("Slow", 450L),
    NORMAL("Normal", 220L),
    FAST("Fast", 100L)
}

enum class SensorTestStatus(val label: String) {
    IDLE("Ready"),
    RUNNING("Testing"),
    PASS("Pass"),
    FAIL("Fail")
}

data class SensorReading(
    val id: String,
    val type: SensorType,
    val name: String,
    val vendor: String,
    val unit: String,
    val hasThreeAxes: Boolean,
    val x: Float,
    val y: Float,
    val z: Float,
    val minMagnitude: Float,
    val maxMagnitude: Float,
    val history: List<Float>,
    val testStatus: SensorTestStatus = SensorTestStatus.IDLE,
    val testNote: String = "Tap Run test to verify calibration"
) {
    val primarySummary: String
        get() = when (type) {
            SensorType.LIGHT -> "${x.toInt()} $unit"
            SensorType.PROXIMITY -> if (x < 2f) "Near (0 cm)" else "Far (5 cm)"
            SensorType.BAROMETER -> String.format(java.util.Locale.US, "%.1f %s", x, unit)
            SensorType.STEP_COUNTER -> "${x.toInt()} $unit"
            else -> String.format(java.util.Locale.US, "%.2f %s", x, unit)
        }
}

enum class DisplayPreset(val label: String) {
    NATURAL("Natural"),
    VIVID("Vivid"),
    CINEMA("Cinema"),
    WARM_NIGHT("Warm night"),
    PAPER("Paper")
}

data class DisplayPanelInfo(
    val resolution: String,
    val density: String,
    val refreshRate: String,
    val hdr: String,
    val gamut: String,
    val diagonal: String
)

data class DisplayCalibration(
    val brightness: Float = 0.78f,
    val warmth: Float = 0.32f,
    val redTint: Float = 0.50f,
    val greenTint: Float = 0.50f,
    val blueTint: Float = 0.50f,
    val saturation: Float = 0.58f,
    val contrast: Float = 0.54f,
    val gamma: Float = 0.50f,
    val activePreset: DisplayPreset? = DisplayPreset.NATURAL,
    val savedProfileName: String = "Default Natural",
    val savedAtLabel: String = "Built-in"
)

/** System brightness, read live from Settings.System. -1 = unreadable. */
data class SystemBrightnessState(
    val brightness255: Int = -1,
    val auto: Boolean = false,
    val canWrite: Boolean = false
) {
    /** 0..1 for sliders; -1 when unreadable. */
    val brightness01: Float
        get() = if (brightness255 < 0) -1f else brightness255 / 255f
}

enum class DisplayTestPattern(val title: String, val subtitle: String) {
    DEAD_PIXEL_RED("Red Field", "Inspect for stuck dark or off-hue subpixels"),
    DEAD_PIXEL_GREEN("Green Field", "Inspect green subpixel uniformity"),
    DEAD_PIXEL_BLUE("Blue Field", "Inspect blue subpixel uniformity"),
    DEAD_PIXEL_WHITE("White Field", "Check tint uniformity and bright defects"),
    DEAD_PIXEL_BLACK("Black Field", "Check OLED pixel-off uniformity and glow"),
    BANDING("Gradient Banding", "Inspect smooth bit-depth transitions"),
    GRAYSCALE("Grayscale Steps", "16 tonal steps from black to white"),
    COLOR_BARS("Color Bars", "Primary and secondary gamut separation"),
    MULTITOUCH("Multi-Touch Grid", "Touch anywhere to trace coordinates"),
    REFRESH_RATE("120 Hz Motion Bar", "Verify smooth high-refresh frame pacing")
}

data class LabHubSummary(
    val socHeadline: String,
    val batteryHeadline: String,
    val sensorsHeadline: String,
    val displayHeadline: String,
    val thermalHeadline: String
)
