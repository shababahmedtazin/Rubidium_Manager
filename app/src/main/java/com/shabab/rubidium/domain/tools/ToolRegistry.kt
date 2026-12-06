package com.shabab.rubidium.domain.tools

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CompassCalibration
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

enum class ToolGroup(val id: String, val label: String) {
    DIAGNOSE("diagnose", "Diagnose"),
    USED_PHONE("used_phone", "UsedPhone"),
    INSPECT("inspect", "Inspect"),
    MONITOR("monitor", "Monitor"),
    UTILITY("utility", "Utility"),
    FILES("files", "Files")
}

enum class ToolHue(val id: String) {
    FLAME("flame"),
    BUTTER("butter"),
    COBALT("cobalt"),
    LIME("lime"),
    NEUTRAL("neutral");

    @Composable
    fun resolveColor(): Color {
        val colors = RubidiumTheme.colors
        return when (this) {
            FLAME -> colors.hardwareHue
            BUTTER -> colors.filesHue
            COBALT -> colors.appsHue
            LIME -> colors.cleanHue
            NEUTRAL -> colors.signal
        }
    }
}

enum class ToolVisualKind {
    SEG_BAR,
    WAVE_CHART,
    GAUGE_BAR,
    STEP_LIST,
    STACKED_FOLDERS,
    APP_STACK,
    SHAPE_ROW,
    BATTERY_CELL,
    GRID_BARS,
    DIAL_ARC,
    BUBBLE_LEVEL,
    LUX_SCALE,
    MAGNET_BAR,
    ALTITUDE_TREND,
    CHANNEL_BARS,
    PING_DOTS,
    CATALOG_MATCH,
    REPORT_CARD,
    USAGE_SPLIT,
    STORAGE_MAP,
    SYSTEM_DIAL,
    POWER_TRACE
}

data class ToolRegistryStatusContext(
    val cleanReclaimableLabel: String = "2.4 GB reclaimable",
    val duplicatePairsLabel: String = "12 sets ready",
    val screenshotsLabel: String = "18 shots queued",
    val storageUsedLabel: String = "128 of 256 GB",
    val installedAppsLabel: String = "86 installed",
    val backupLabel: String = "6 APKs synced",
    val labModulesLabel: String = "20 modules",
    val cpuLoadLabel: String = "26% · schedutil",
    val batteryLabel: String = "82% · 18 W",
    val usedCheckLabel: String = "9-step check",
    val testsProgressLabel: String = "Full hardware checkup",
    val savedChargerPeakLabel: String? = null,
    val lastPingLabel: String? = null
)

data class ToolEntry(
    val id: String,
    val name: String,
    val group: ToolGroup,
    val shape: RubidiumShape,
    val hue: ToolHue,
    val description: String,
    val route: String,
    val keywords: List<String>,
    val visualKind: ToolVisualKind,
    val icon: ImageVector,
    val isNew: Boolean = false,
    val statusProvider: ((ToolRegistryStatusContext) -> String)? = null
) {
    val shapeName: String
        get() = shape.displayName

    val isComingSoon: Boolean
        get() = route.startsWith("coming_soon/")
}

object ToolRegistry {

    val entries: List<ToolEntry> = listOf(
        // --- DIAGNOSE (8) ---
        ToolEntry(
            id = "tests",
            name = "Full phone checkup",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.BURST,
            hue = ToolHue.FLAME,
            description = "Run the complete guided hardware diagnostic suite",
            route = "tests",
            keywords = listOf("full", "checkup", "diagnostic", "hardware", "tests", "suite"),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.FactCheck,
            statusProvider = { it.testsProgressLabel }
        ),
        ToolEntry(
            id = "test_screen_touch",
            name = "Test: Screen and touch",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.GEM,
            hue = ToolHue.FLAME,
            description = "Check LCD colors, burn-in, multi-touch and drawing",
            route = "tests_group_screen",
            keywords = listOf("screen", "touch", "display", "pixels", "burn-in", "multitouch"),
            visualKind = ToolVisualKind.SEG_BAR,
            icon = Icons.Rounded.TouchApp,
            statusProvider = { "${HardwareTestCatalog.definitions.count { it.group == TestGroup.SCREEN }} checks" }
        ),
        ToolEntry(
            id = "test_sound_haptics",
            name = "Sound and haptics",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.SOFT_BURST,
            hue = ToolHue.FLAME,
            description = "Verify speaker, earpiece, microphone and vibration",
            route = "tests_group_sound",
            keywords = listOf("sound", "haptics", "speaker", "mic", "earpiece", "vibration"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.Vibration,
            statusProvider = { "${HardwareTestCatalog.definitions.count { it.group == TestGroup.SOUND_AND_FEEL }} checks" }
        ),
        ToolEntry(
            id = "test_cameras",
            name = "Cameras",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.FLOWER,
            hue = ToolHue.FLAME,
            description = "Inspect front, wide, ultrawide lenses and flash",
            route = "tests_camera",
            keywords = listOf("camera", "cameras", "lens", "flash", "autofocus", "preview"),
            visualKind = ToolVisualKind.SYSTEM_DIAL,
            icon = Icons.Rounded.PhotoCamera,
            statusProvider = { "${HardwareTestCatalog.CAMERA_TEST_IDS.size} checks" }
        ),
        ToolEntry(
            id = "sensors",
            name = "Sensors",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.CLOVER_4,
            hue = ToolHue.FLAME,
            description = "Live IMU, proximity, light, barometer and compass probe",
            route = "sensors",
            keywords = listOf("sensors", "accelerometer", "gyro", "proximity", "compass"),
            visualKind = ToolVisualKind.GRID_BARS,
            icon = Icons.Rounded.Sensors,
            statusProvider = { "Live sensor probe" }
        ),
        ToolEntry(
            id = "water-test",
            name = "Water resistance test",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.COBALT,
            description = "Barometric pressure-rise seal check, saved baselines and evidence card",
            route = "water-test",
            keywords = listOf("water", "resistance", "test", "seal", "ip68", "ip67", "barometer", "pressure", "waterproof"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.WaterDrop,
            isNew = true,
            statusProvider = { "Test one part · Sensors" }
        ),
        ToolEntry(
            id = "test_connections",
            name = "Connections",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.PILL,
            hue = ToolHue.COBALT,
            description = "Verify Wi-Fi, Bluetooth, GPS, NFC and cellular radios",
            route = "tests_group_connections",
            keywords = listOf("connections", "wifi", "bluetooth", "gps", "nfc", "sim", "radio"),
            visualKind = ToolVisualKind.PING_DOTS,
            icon = Icons.Rounded.SettingsInputAntenna,
            statusProvider = { "${HardwareTestCatalog.definitions.count { it.group == TestGroup.CONNECTIONS }} checks" }
        ),
        ToolEntry(
            id = "test_controls",
            name = "Controls",
            group = ToolGroup.DIAGNOSE,
            shape = RubidiumShape.PILL,
            hue = ToolHue.FLAME,
            description = "Test volume keys, power button, biometrics and ports",
            route = "tests_group_controls",
            keywords = listOf("controls", "buttons", "volume", "power", "fingerprint", "biometrics"),
            visualKind = ToolVisualKind.SHAPE_ROW,
            icon = Icons.Rounded.Tune,
            statusProvider = { "${HardwareTestCatalog.definitions.count { it.group == TestGroup.CONTROLS }} checks" }
        ),

        // --- USED PHONE (6) ---
        ToolEntry(
            id = "used-check",
            name = "Used phone check",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.BUTTER,
            description = "Guided 9-step buyer and seller inspection wizard",
            route = "used-check",
            keywords = listOf("used", "phone", "check", "buyer", "seller", "wizard"),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.Verified,
            isNew = true,
            statusProvider = { it.usedCheckLabel }
        ),
        ToolEntry(
            id = "check_imei",
            name = "Check IMEI",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.PENTAGON,
            hue = ToolHue.BUTTER,
            description = "Verify saved IMEI, SIM tray match and carrier lock status",
            route = "used_check_imei",
            keywords = listOf("imei", "lock", "carrier", "sim", "blacklist", "financing"),
            visualKind = ToolVisualKind.CATALOG_MATCH,
            icon = Icons.Rounded.SimCard,
            statusProvider = { "IMEI & locks check" }
        ),
        ToolEntry(
            id = "battery_health_verdict",
            name = "Battery health verdict",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.GEM,
            hue = ToolHue.BUTTER,
            description = "Estimated capacity health, cycle count and discount advice",
            route = "used_check_battery",
            keywords = listOf("battery", "health", "verdict", "cycles", "capacity", "used"),
            visualKind = ToolVisualKind.BATTERY_CELL,
            icon = Icons.Rounded.BatteryChargingFull,
            statusProvider = { "Capacity & cycles" }
        ),
        ToolEntry(
            id = "spec_check",
            name = "Spec check",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.FLOWER,
            hue = ToolHue.BUTTER,
            description = "Compare detected hardware with official catalog specs",
            route = "spec_check",
            keywords = listOf("spec", "authenticity", "fake", "verify", "catalog"),
            visualKind = ToolVisualKind.CATALOG_MATCH,
            icon = Icons.Rounded.VerifiedUser,
            statusProvider = { "Official catalog check" }
        ),
        ToolEntry(
            id = "condition_report",
            name = "Condition report",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.BURST,
            hue = ToolHue.BUTTER,
            description = "4-step grade, resale estimate and PDF or image export",
            route = "condition_report",
            keywords = listOf("condition", "report", "grade", "resale", "pdf", "seller"),
            visualKind = ToolVisualKind.REPORT_CARD,
            icon = Icons.Rounded.Description,
            statusProvider = { "Grade & resale estimate" }
        ),
        ToolEntry(
            id = "buyers_report",
            name = "Buyer's report",
            group = ToolGroup.USED_PHONE,
            shape = RubidiumShape.SOFT_BURST,
            hue = ToolHue.BUTTER,
            description = "Shareable buyer inspection scorecard with deal-breakers",
            route = "used_check_verdict",
            keywords = listOf("buyer", "report", "scorecard", "dealbreakers", "negotiation"),
            visualKind = ToolVisualKind.REPORT_CARD,
            icon = Icons.Rounded.Assignment,
            statusProvider = { "Scorecard & export" }
        ),

        // --- INSPECT (1) ---
        ToolEntry(
            id = "lab",
            name = "Deep check (Hardware Lab)",
            group = ToolGroup.INSPECT,
            shape = RubidiumShape.SUNNY,
            hue = ToolHue.FLAME,
            description = "20 deep modules covering SoC, system, codecs and components",
            route = "lab",
            keywords = listOf("deep", "hardware", "lab", "soc", "codecs", "widevine", "inspect"),
            visualKind = ToolVisualKind.SHAPE_ROW,
            icon = Icons.Rounded.DeveloperBoard,
            statusProvider = { it.labModulesLabel }
        ),

        // --- MONITOR (9) ---
        ToolEntry(
            id = "perf",
            name = "Live performance",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.BURST,
            hue = ToolHue.COBALT,
            description = "Live CPU cores, RAM pressure, network and processes",
            route = "perf",
            keywords = listOf("live", "performance", "cpu", "ram", "processes", "fps"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.Speed,
            statusProvider = { it.cpuLoadLabel }
        ),
        ToolEntry(
            id = "thermal",
            name = "Thermal",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.SUNNY,
            hue = ToolHue.NEUTRAL,
            description = "CPU and battery thermistor temperature zones",
            route = "thermal",
            keywords = listOf("thermal", "temperature", "heat", "throttle", "sensors"),
            visualKind = ToolVisualKind.GAUGE_BAR,
            icon = Icons.Rounded.Thermostat,
            statusProvider = { "Thermistor zones" }
        ),
        ToolEntry(
            id = "battery_log",
            name = "Battery log",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.PILL,
            hue = ToolHue.BUTTER,
            description = "Daily battery snapshots, 30-day trend and CSV export",
            route = "battery_log",
            keywords = listOf("battery", "log", "history", "csv", "trend", "cycles"),
            visualKind = ToolVisualKind.BATTERY_CELL,
            icon = Icons.Rounded.BatteryChargingFull,
            statusProvider = { it.batteryLabel }
        ),
        ToolEntry(
            id = "battery-stats",
            name = "Battery statistics",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.FLAME,
            description = "Active & idle drain, deep sleep, held awake and 24h curve",
            route = "battery-stats",
            keywords = listOf("battery", "statistics", "stats", "drain", "idle", "deep", "sleep", "wakelock", "overnight"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.BatteryChargingFull,
            isNew = true,
            statusProvider = { it.batteryLabel }
        ),
        ToolEntry(
            id = "battery-monitor-settings",
            name = "Battery monitor notification",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.GEM,
            hue = ToolHue.LIME,
            description = "Notification metrics, compact line order, icon choice and preview",
            route = "battery-monitor-settings",
            keywords = listOf("battery", "monitor", "notification", "status", "bar", "preview", "interval", "boot"),
            visualKind = ToolVisualKind.BATTERY_CELL,
            icon = Icons.Rounded.NotificationsActive,
            isNew = true,
            statusProvider = { "Notification preview" }
        ),
        ToolEntry(
            id = "battery-alarms",
            name = "Battery alarms and report",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.PENTAGON,
            hue = ToolHue.BUTTER,
            description = "Charge limit, low battery, thermal alerts and morning report",
            route = "battery-alarms",
            keywords = listOf("battery", "alarms", "charge", "limit", "low", "temperature", "morning", "report"),
            visualKind = ToolVisualKind.GAUGE_BAR,
            icon = Icons.Rounded.NotificationsActive,
            isNew = true,
            statusProvider = { "Charge limit · Morning report" }
        ),
        ToolEntry(
            id = "battery-history",
            name = "Battery history",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.SOFT_BURST,
            hue = ToolHue.COBALT,
            description = "Charge & discharge sessions, average watts and session curves",
            route = "battery-history",
            keywords = listOf("battery", "history", "sessions", "charge", "discharge", "watts", "wear", "chart"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.History,
            isNew = true,
            statusProvider = { "Sessions & curves" }
        ),
        ToolEntry(
            id = "battery-health",
            name = "Battery health",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.FLOWER,
            hue = ToolHue.FLAME,
            description = "Estimated capacity vs design, cycle count and wear tips",
            route = "battery-health",
            keywords = listOf("battery", "health", "capacity", "cycles", "wear", "mah", "design"),
            visualKind = ToolVisualKind.BATTERY_CELL,
            icon = Icons.Rounded.BatteryChargingFull,
            isNew = true,
            statusProvider = { "89% · Good" }
        ),
        ToolEntry(
            id = "data-usage",
            name = "Data usage",
            group = ToolGroup.MONITOR,
            shape = RubidiumShape.CLOVER_4,
            hue = ToolHue.COBALT,
            description = "Wi-Fi and mobile totals, plan limits and app ranking",
            route = "data-usage",
            keywords = listOf("data", "usage", "wifi", "mobile", "plan", "traffic"),
            visualKind = ToolVisualKind.USAGE_SPLIT,
            icon = Icons.Rounded.DataUsage,
            statusProvider = { "Plan & cycle budget" }
        ),

        // --- UTILITY (12) ---
        ToolEntry(
            id = "charger_tester",
            name = "Charger tester",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.FLAME,
            description = "Live watts, voltage, current and adapter comparisons",
            route = "charger_tester",
            keywords = listOf("charger", "cable", "watts", "voltage", "current", "usb", "fast"),
            visualKind = ToolVisualKind.POWER_TRACE,
            icon = Icons.Rounded.ElectricalServices,
            isNew = true,
            statusProvider = { it.savedChargerPeakLabel ?: "Live W / V / mA meter" }
        ),
        ToolEntry(
            id = "sound_meter",
            name = "Sound meter",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.SOFT_BURST,
            hue = ToolHue.LIME,
            description = "Estimated dB loudness, 60s chart and offset calibration",
            route = "sound_meter",
            keywords = listOf("sound", "meter", "db", "decibel", "noise", "microphone"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.GraphicEq,
            isNew = true,
            statusProvider = { "Microphone dB meter" }
        ),
        ToolEntry(
            id = "compass",
            name = "Compass",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.SUNNY,
            hue = ToolHue.COBALT,
            description = "Heading dial, calibration state and bearing lock",
            route = "compass",
            keywords = listOf("compass", "heading", "north", "bearing", "direction"),
            visualKind = ToolVisualKind.DIAL_ARC,
            icon = Icons.Rounded.Explore,
            isNew = true,
            statusProvider = { "Bearing & accuracy" }
        ),
        ToolEntry(
            id = "bubble_level",
            name = "Bubble level",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.CLOVER_4,
            hue = ToolHue.BUTTER,
            description = "2-axis spirit level with horizontal and vertical bar modes",
            route = "bubble_level",
            keywords = listOf("bubble", "level", "spirit", "angle", "tilt", "slope"),
            visualKind = ToolVisualKind.BUBBLE_LEVEL,
            icon = Icons.Rounded.Straighten,
            isNew = true,
            statusProvider = { "2-axis & bar modes" }
        ),
        ToolEntry(
            id = "lux_meter",
            name = "Lux meter",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.SUNNY,
            hue = ToolHue.BUTTER,
            description = "Ambient illuminance with candle-to-daylight chips",
            route = "lux_meter",
            keywords = listOf("lux", "light", "illuminance", "brightness", "candle", "daylight"),
            visualKind = ToolVisualKind.LUX_SCALE,
            icon = Icons.Rounded.LightMode,
            isNew = true,
            statusProvider = { "Ambient light in lx" }
        ),
        ToolEntry(
            id = "magnet_detector",
            name = "Magnet detector",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.PENTAGON,
            hue = ToolHue.FLAME,
            description = "Magnetic field µT meter with zero baseline and audio beep",
            route = "magnet_detector",
            keywords = listOf("magnet", "magnetic", "tesla", "metal", "stud", "detector"),
            visualKind = ToolVisualKind.MAGNET_BAR,
            icon = Icons.Rounded.CompassCalibration,
            isNew = true,
            statusProvider = { "Live µT strength" }
        ),
        ToolEntry(
            id = "altimeter",
            name = "Altimeter",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.GEM,
            hue = ToolHue.COBALT,
            description = "Barometric pressure, altitude calibration and trend chart",
            route = "altimeter",
            keywords = listOf("altimeter", "altitude", "barometer", "pressure", "elevation", "hpa"),
            visualKind = ToolVisualKind.ALTITUDE_TREND,
            icon = Icons.Rounded.Terrain,
            isNew = true,
            statusProvider = { "Pressure & elevation" }
        ),
        ToolEntry(
            id = "water-eject",
            name = "Water eject",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.PILL,
            hue = ToolHue.COBALT,
            description = "165 Hz acoustic tone with volume ramp and 30s auto-stop",
            route = "water-eject",
            keywords = listOf("water", "eject", "speaker", "165hz", "tone", "droplets", "drain", "sound"),
            visualKind = ToolVisualKind.WAVE_CHART,
            icon = Icons.Rounded.GraphicEq,
            isNew = true,
            statusProvider = { "165 Hz · 30s tone" }
        ),
        ToolEntry(
            id = "wifi_analyzer",
            name = "Wi-Fi analyzer",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.FLOWER,
            hue = ToolHue.COBALT,
            description = "Channel crowding graph, signal meter and best channel",
            route = "wifi_analyzer",
            keywords = listOf("wifi", "analyzer", "channel", "signal", "2.4", "5ghz", "6ghz"),
            visualKind = ToolVisualKind.CHANNEL_BARS,
            icon = Icons.Rounded.Wifi,
            isNew = true,
            statusProvider = { "Channel & signal graph" }
        ),
        ToolEntry(
            id = "ping_speed_test",
            name = "Ping and speed",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.BURST,
            hue = ToolHue.LIME,
            description = "HTTP ping latency hosts plus download and upload check",
            route = "ping_speed_test",
            keywords = listOf("ping", "latency", "speed", "test", "download", "upload", "network"),
            visualKind = ToolVisualKind.PING_DOTS,
            icon = Icons.Rounded.NetworkPing,
            isNew = true,
            statusProvider = { it.lastPingLabel ?: "HTTP latency & speed" }
        ),
        ToolEntry(
            id = "special_access_audit",
            name = "Special access audit",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.GEM,
            hue = ToolHue.COBALT,
            description = "Audit accessibility, notification listeners, admins, defaults and gates",
            route = "special_access_audit",
            keywords = listOf(
                "special", "access", "audit", "accessibility",
                "notification", "admin", "overlay", "unknown", "usage", "default"
            ),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.AdminPanelSettings,
            isNew = true,
            statusProvider = { "Elevated access & defaults" }
        ),
        ToolEntry(
            id = "sideload_audit",
            name = "Sideload audit",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.BUTTER,
            description = "Inspect installer source, debuggable flag, SHA-256 cert & drift",
            route = "sideload_audit",
            keywords = listOf(
                "sideload", "audit", "installer", "play store", "adb",
                "debuggable", "signature", "sha256", "certificate", "modded"
            ),
            visualKind = ToolVisualKind.CATALOG_MATCH,
            icon = Icons.Rounded.VerifiedUser,
            isNew = true,
            statusProvider = { "Installers & cert SHA-256" }
        ),
        ToolEntry(
            id = "system_props",
            name = "System properties",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.GEM,
            hue = ToolHue.COBALT,
            description = "Live getprop dump — search, copy, snapshot & compare",
            route = "system_props",
            keywords = listOf(
                "system", "properties", "getprop", "props", "build.prop",
                "snapshot", "compare", "diff", "developer"
            ),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.DeveloperBoard,
            isNew = true,
            statusProvider = { "getprop, snapshots & diff" }
        ),
        ToolEntry(
            id = "hidden_codes",
            name = "Hidden codes",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.BUTTER,
            description = "Safe dialer codes & system test screens for this phone",
            route = "hidden_codes",
            keywords = listOf(
                "hidden", "codes", "dialer", "secret", "imei", "testing",
                "engineering", "mmi", "ussd"
            ),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.Dialpad,
            isNew = true,
            statusProvider = { "Dialer codes & test screens" }
        ),
        ToolEntry(
            id = "certs_network",
            name = "Certificates & network",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.GEM,
            hue = ToolHue.COBALT,
            description = "User CAs, private DNS, VPN & proxy — with a verdict",
            route = "certs_network",
            keywords = listOf(
                "certificates", "ca", "user ca", "private dns", "dns",
                "vpn", "proxy", "https", "security", "network"
            ),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.Security,
            isNew = true,
            statusProvider = { "CAs, DNS, VPN & proxy" }
        ),
        ToolEntry(
            id = "apk_inspector",
            name = "APK inspector",
            group = ToolGroup.UTILITY,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.BUTTER,
            description = "Inspect any APK file — package, permissions, signatures — and install it",
            route = "apk_inspector",
            keywords = listOf(
                "apk", "inspector", "install", "package", "permissions",
                "signatures", "certificate", "version", "split"
            ),
            visualKind = ToolVisualKind.STEP_LIST,
            icon = Icons.Rounded.InstallMobile,
            isNew = true,
            statusProvider = { "Read, compare & install APKs" }
        ),

        // --- FILES (4) ---
        ToolEntry(
            id = "clean",
            name = "Clean up",
            group = ToolGroup.FILES,
            shape = RubidiumShape.COOKIE_9,
            hue = ToolHue.LIME,
            description = "Review temporary caches and residual junk (Estimated)",
            route = "clean",
            keywords = listOf("clean", "junk", "cache", "sweep", "free up space"),
            visualKind = ToolVisualKind.SEG_BAR,
            icon = Icons.Rounded.CleaningServices,
            statusProvider = { it.cleanReclaimableLabel }
        ),
        ToolEntry(
            id = "duplicates",
            name = "Duplicates",
            group = ToolGroup.FILES,
            shape = RubidiumShape.CLOVER_4,
            hue = ToolHue.LIME,
            description = "Review identical photos and duplicate files",
            route = "duplicates",
            keywords = listOf("duplicates", "identical", "copies", "find duplicates"),
            visualKind = ToolVisualKind.GRID_BARS,
            icon = Icons.Rounded.ContentCopy,
            statusProvider = { it.duplicatePairsLabel }
        ),
        ToolEntry(
            id = "screenshots",
            name = "Screenshots",
            group = ToolGroup.FILES,
            shape = RubidiumShape.GEM,
            hue = ToolHue.LIME,
            description = "Clean blurry and old screen captures",
            route = "screenshots",
            keywords = listOf("screenshots", "images", "captures"),
            visualKind = ToolVisualKind.STACKED_FOLDERS,
            icon = Icons.Rounded.Screenshot,
            statusProvider = { it.screenshotsLabel }
        ),
        ToolEntry(
            id = "backup",
            name = "Backup",
            group = ToolGroup.FILES,
            shape = RubidiumShape.PENTAGON,
            hue = ToolHue.COBALT,
            description = "Archive and restore app APKs and snapshots",
            route = "backup",
            keywords = listOf("backup", "restore", "apk", "archive"),
            visualKind = ToolVisualKind.STORAGE_MAP,
            icon = Icons.Rounded.Backup,
            statusProvider = { it.backupLabel }
        )
    )

    private val entriesById: Map<String, ToolEntry> = entries.associateBy { it.id }

    fun byId(id: String): ToolEntry? = entriesById[normalizeId(id)]

    fun normalizeId(raw: String): String = when (raw.trim()) {
        "data_usage" -> "data-usage"
        "used_check", "used-check-resume" -> "used-check"
        "battery_stats" -> "battery-stats"
        "battery_monitor_settings" -> "battery-monitor-settings"
        "battery_alarms" -> "battery-alarms"
        "battery_history" -> "battery-history"
        "battery_health" -> "battery-health"
        "water_test" -> "water-test"
        "water_eject" -> "water-eject"
        else -> raw.trim()
    }

    fun forGroup(group: ToolGroup): List<ToolEntry> = entries.filter { it.group == group }

    fun recents(recentIds: List<String>): List<ToolEntry> =
        recentIds.mapNotNull { byId(it) }.distinctBy { it.id }.take(MAX_RECENT_TOOLS)

    fun search(query: String): List<ToolEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return entries
        return entries.filter { entry ->
            entry.name.contains(trimmed, ignoreCase = true) ||
                entry.description.contains(trimmed, ignoreCase = true) ||
                entry.group.label.contains(trimmed, ignoreCase = true) ||
                entry.keywords.any { kw -> kw.contains(trimmed, ignoreCase = true) }
        }
    }

    fun statusFor(entry: ToolEntry, context: ToolRegistryStatusContext): String =
        entry.statusProvider?.invoke(context).orEmpty().ifBlank { entry.description }

    @Volatile
    private var usageStore: HomeUsageStore? = null
    private val pendingOpens = mutableListOf<Pair<String, Long>>()

    fun attachContext(context: Context) {
        attachUsageStore(HomeUsageStore.get(context.applicationContext))
    }

    fun attachUsageStore(store: HomeUsageStore) {
        val toFlush: List<Pair<String, Long>>
        synchronized(this) {
            usageStore = store
            toFlush = pendingOpens.toList()
            pendingOpens.clear()
        }
        toFlush.forEach { (id, timestampMs) ->
            store.recordOpenAsync(id, timestampMs)
        }
    }

    @JvmOverloads
    fun recordOpen(id: String, nowMillis: Long = System.currentTimeMillis()) {
        val normalized = normalizeId(id)
        if (byId(normalized) == null) return
        val store = synchronized(this) {
            val active = usageStore
            if (active == null) {
                pendingOpens.add(normalized to nowMillis)
            }
            active
        }
        store?.recordOpenAsync(normalized, nowMillis)
    }

    const val MAX_RECENT_TOOLS = 20
}
