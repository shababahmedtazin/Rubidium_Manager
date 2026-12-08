package com.shabab.rubidium.nav

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Navigation Compose 2.8 generates NavDestination.id from serializer.generateHashCode() and calls
// Resources.getResourceName(id) whenever id > 0x00FFFFFF. These @SerialName values keep every
// route hash negative (<= 0x00FFFFFF) so AssetManager2 never logs a missing package ID error.

@Serializable
@SerialName("rubidium.onboarding")
data object OnboardingRoute

@Serializable
@SerialName("rubidium.now")
data object NowRoute

@Serializable
@SerialName("rubidium.tools.10")
data object ToolsRoute

@Serializable
@SerialName("rubidium.files.10")
data object FilesRoute

@Serializable
@SerialName("rubidium.clean")
data class CleanRoute(
    val autoStartScan: Boolean = false,
    val scanNonce: Long = 0L
)

@Serializable
@SerialName("rubidium.apps.10000")
data object AppsRoute

@Serializable
@SerialName("rubidium.settings.1")
data object SettingsRoute

@Serializable
@SerialName("rubidium.design_lab")
data object DesignLabRoute

@Serializable
@SerialName("rubidium.perf.100")
data class PerfRoute(val initialTab: String = "CPU")

@Serializable
@SerialName("rubidium.tool_placeholder")
data class ToolPlaceholderRoute(val toolId: String)

@Serializable
@SerialName("rubidium.file_browser.1")
data object FileBrowserRoute

@Serializable
@SerialName("rubidium.duplicates.1000")
data object DuplicatesRoute

@Serializable
@SerialName("rubidium.trash.1")
data object TrashRoute

@Serializable
@SerialName("rubidium.screenshots")
data object ScreenshotsRoute

@Serializable
@SerialName("rubidium.app_detail")
data class AppDetailRoute(val packageName: String)

@Serializable
@SerialName("rubidium.usage.10")
data object UsageRoute

@Serializable
@SerialName("rubidium.backup")
data class BackupRoute(val preselectedPackages: List<String> = emptyList())

@Serializable
@SerialName("rubidium.device_info.100")
data object DeviceInfoRoute

@Serializable
@SerialName("rubidium.battery.1000")
data object BatteryRoute

@Serializable
@SerialName("rubidium.sensors")
data object SensorsRoute

@Serializable
@SerialName("rubidium.sensor_detail.1")
data class SensorDetailRoute(val sensorId: String)

@Serializable
@SerialName("rubidium.display")
data object DisplayRoute

@Serializable
@SerialName("rubidium.permission_rationale.1")
data class PermissionRationaleRoute(
    val targetKind: String,
    val returnTo: String = ""
)

@Serializable
@SerialName("rubidium.lab")
data object LabRoute

@Serializable
@SerialName("rubidium.lab_module.10")
data class LabModuleRoute(val moduleId: String)

@Serializable
@SerialName("rubidium.report")
data class ReportRoute(val preselectedModules: List<String> = emptyList())

@Serializable
@SerialName("rubidium.cpu_monitor")
data object CpuMonitorRoute

@Serializable
@SerialName("rubidium.cpu_tis.10")
data object CpuTimeInStateRoute

@Serializable
@SerialName("rubidium.screen_tools.10")
data class DisplayToolsRoute(val section: String = "TESTS")

@Serializable
@SerialName("rubidium.app_analyzer.1")
data object AppAnalyzerRoute

@Serializable
@SerialName("rubidium.tests.1")
data class TestsRoute(
    /** Deep link: start the queue of one catalog group on entry (e.g. "SCREEN"). Empty = open the list. */
    val initialGroup: String = "",
    /** Deep link: start a queue from these comma-separated test ids on entry (e.g. "camera_preview,flashlight"). Empty = open the list. Takes precedence over [initialGroup]. */
    val initialTestIds: String = ""
)

@Serializable
@SerialName("rubidium.spec_check.1")
data object SpecCheckRoute

@Serializable
@SerialName("rubidium.battery_log.1000")
data object BatteryLogRoute

@Serializable
@SerialName("rubidium.data_usage")
data object DataUsageRoute

@Serializable
@SerialName("rubidium.condition_report.100")
data object ConditionReportRoute

@Serializable
@SerialName("rubidium.used_check")
data class UsedCheckRoute(
    val autoResume: Boolean = false,
    /** Deep link: open the wizard directly at this step id (e.g. "imei_locks", "battery"). Empty = normal entry. */
    val startStepId: String = "",
    /** Deep link: open the wizard directly at the buyer verdict. False = normal entry. Takes precedence over [startStepId]. */
    val startAtVerdict: Boolean = false
)

@Serializable
@SerialName("rubidium.charger_tester")
data object ChargerTesterRoute

@Serializable
@SerialName("rubidium.sound_meter.1")
data object SoundMeterRoute

@Serializable
@SerialName("rubidium.compass")
data object CompassRoute

@Serializable
@SerialName("rubidium.bubble_level")
data object BubbleLevelRoute

@Serializable
@SerialName("rubidium.lux_meter")
data object LuxMeterRoute

@Serializable
@SerialName("rubidium.magnet_detector")
data object MagnetDetectorRoute

@Serializable
@SerialName("rubidium.altimeter")
data object AltimeterRoute

@Serializable
@SerialName("rubidium.wifi_analyzer.1")
data object WifiAnalyzerRoute

@Serializable
@SerialName("rubidium.ping_speed_test")
data object PingSpeedTestRoute

@Serializable
@SerialName("rubidium.special_access_audit")
data object SpecialAccessAuditRoute

@Serializable
@SerialName("rubidium.sideload_audit")
data object SideloadAuditRoute

@Serializable
@SerialName("rubidium.system_props")
data object SystemPropsRoute

@Serializable
@SerialName("rubidium.hidden_codes")
data object HiddenCodesRoute

@Serializable
@SerialName("rubidium.certs_network")
data object CertificatesNetworkRoute

@Serializable
@SerialName("rubidium.apk_inspector")
data class ApkInspectorRoute(val apkPath: String? = null)

@Serializable
@SerialName("rubidium.battery_stats")
data object BatteryStatsRoute

@Serializable
@SerialName("rubidium.battery_monitor_settings")
data object BatteryMonitorSettingsRoute

@Serializable
@SerialName("rubidium.battery_alarms")
data object BatteryAlarmsRoute

@Serializable
@SerialName("rubidium.battery_history")
data object BatteryHistoryRoute

@Serializable
@SerialName("rubidium.battery_health")
data object BatteryHealthRoute

@Serializable
@SerialName("rubidium.water_test")
data object WaterTestRoute

@Serializable
@SerialName("rubidium.water_eject")
data object WaterEjectRoute

// Power UI slice (W11 follow-up, Shabab's 2026-12-06 decision): the
// 4 Power screens. SerialName suffixes are tuned like the others in
// this file so generateHashCode() stays <= 0x00FFFFFF (verified
// against Navigation 2.8.9's algorithm — serialName.hashCode() for
// objects — in ~/workspace/rb-power-ui/shared/route-hash-check.kt):
// freezer.10 = -1509085735, debloater.10 = -1513889584,
// permission_manager.1 = -12200793, logcat.1 = -1935769924,
// dumpsys = -888670190 (safe without a suffix).
@Serializable
@SerialName("rubidium.freezer.10")
data object FreezerRoute

@Serializable
@SerialName("rubidium.debloater.10")
data object DebloaterRoute

@Serializable
@SerialName("rubidium.permission_manager.1")
data object PermissionManagerRoute

@Serializable
@SerialName("rubidium.logcat.1")
data object LogcatRoute

@Serializable
@SerialName("rubidium.dumpsys")
data object DumpsysRoute



