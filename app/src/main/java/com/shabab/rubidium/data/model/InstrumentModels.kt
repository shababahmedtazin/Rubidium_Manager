package com.shabab.rubidium.data.model

enum class ThemePolarity {
    LIGHT,
    DARK,
    FOLLOW_SYSTEM
}

enum class AmbientKind {
    NONE,
    HIVE,
    ATOMIC_RUBIDIUM,
    RUBIDIUM_FLAME
}

enum class LivingBackgroundMode(val label: String) {
    ON("On"),
    REDUCED("Reduced"),
    OFF("Off")
}

enum class LivingStrength(val label: String, val multiplier: Float) {
    SUBTLE("Subtle", 1.0f),
    BALANCED("Balanced", 1.5f),
    VIVID("Vivid", 2.0f)
}

enum class ThemePressStyle {
    SPRING,
    HARD_SHIFT
}

enum class PlateStyle(val label: String) {
    PACK_DEFAULT("Pack default"),
    TONAL("Tonal"),
    ACCENT("Accent")
}

object ThemePackIds {
    const val PAPER = "paper"
    const val GRAPHITE = "graphite"
    const val CLOUD = "cloud"
    const val MOSS = "moss"
    const val SAND = "sand"
    const val DYNAMIC = "dynamic"

    const val HIVE = "hive"
    const val ATOMIC_RUBIDIUM = "atomic_rubidium"
    const val RUBIDIUM_FLAME = "rubidium_flame"
    const val CONTRAST = "contrast"
    const val MELLOW = "mellow"

    val STANDARD: List<String> = listOf(PAPER, GRAPHITE, CLOUD, MOSS, SAND, DYNAMIC)
    val SPECIALS: List<String> = listOf(HIVE, ATOMIC_RUBIDIUM, RUBIDIUM_FLAME, CONTRAST, MELLOW)
    val ALL: List<String> = STANDARD + SPECIALS

    fun displayName(id: String): String = when (normalize(id)) {
        PAPER -> "Paper"
        GRAPHITE -> "Graphite"
        CLOUD -> "Cloud"
        MOSS -> "Moss"
        SAND -> "Sand"
        DYNAMIC -> "Dynamic"
        HIVE -> "Hive"
        ATOMIC_RUBIDIUM -> "Atomic Rubidium"
        RUBIDIUM_FLAME -> "Rubidium Flame"
        CONTRAST -> "Contrast"
        MELLOW -> "Mellow"
        else -> "Paper"
    }

    fun normalize(raw: String?): String {
        return when (val candidate = raw?.trim()?.lowercase()) {
            "honeycomb" -> HIVE
            "voltage" -> CONTRAST
            in ALL -> candidate!!
            else -> PAPER
        }
    }
}

enum class AppearanceMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System")
}

enum class DensityMode(val label: String) {
    COMPACT("Compact"),
    COMFORTABLE("Default"),
    SPACIOUS("Spacious")
}

enum class TemperatureUnit(val label: String) {
    CELSIUS("°C"),
    FAHRENHEIT("°F")
}

enum class NetworkSpeedUnit(val label: String) {
    MB_PER_SEC("MB/s"),
    MBPS("Mbps")
}

enum class AppPermissionKind(
    val title: String,
    val description: String,
    val whyNeeded: String
) {
    USAGE_ACCESS(
        title = "Usage access",
        description = "Per-app foreground time and drain metrics",
        whyNeeded = "Measures app activity, background battery wakeups, and unused apps over 30 days."
    ),
    ALL_FILES(
        title = "All-files access",
        description = "Internal storage, downloads, and APKs",
        whyNeeded = "Lets the browser, cleaner, and duplicate finder inspect folders and reclaim space."
    ),
    NOTIFICATIONS(
        title = "Notifications",
        description = "Charge ceiling alerts and clean summaries",
        whyNeeded = "Sends gentle alerts when charging hits your limit or a scheduled scan finishes."
    ),
    WRITE_SETTINGS(
        title = "Write settings",
        description = "Display calibration and brightness profiles",
        whyNeeded = "Applies warmth, RGB balance, and brightness presets cleanly from Display Lab."
    )
}

enum class SimulatedAvailability(val label: String) {
    AVAILABLE("Available"),
    NEEDS_PERMISSION("Needs permission"),
    LIMITED("Limited"),
    UNSUPPORTED("Unsupported")
}

enum class RubidiumSection(val id: String, val label: String) {
    NOW("now", "Home"),
    TOOLS("tools", "Tools"),
    FILES("files", "Files"),
    APPS("apps", "Apps")
}

sealed interface ResourceState<out T> {
    data object Loading : ResourceState<Nothing>
    data class Success<T>(val data: T) : ResourceState<T>
    data class Error(val message: String) : ResourceState<Nothing>
}

data class InstrumentPreferences(
    val packId: String = ThemePackIds.PAPER,
    val plateStyle: PlateStyle = PlateStyle.PACK_DEFAULT,
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    val depthScale: Float = 1.0f,
    val radiusScale: Float = 1.0f,
    val reducedMotion: Boolean = false,
    val highRefreshRate: Boolean = true,
    val livingBackground: LivingBackgroundMode = LivingBackgroundMode.ON,
    val livingStrength: LivingStrength = LivingStrength.SUBTLE,
    val hapticsEnabled: Boolean = true,
    val densityMode: DensityMode = DensityMode.COMFORTABLE,
    val monitoringRate: SamplingRate = SamplingRate.S_1,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val networkSpeedUnit: NetworkSpeedUnit = NetworkSpeedUnit.MB_PER_SEC,
    val permUsageAccess: Boolean = true,
    val permAllFiles: Boolean = true,
    val permNotifications: Boolean = false,
    val permWriteSettings: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val userName: String = "",
    val deviceNameOverride: String = "",
    val systemUiOverride: String = "",
    val simulatedAvailability: SimulatedAvailability = SimulatedAvailability.AVAILABLE,
    /** Battery monitor foreground service running (writes Room samples). */
    val batteryMonitorEnabled: Boolean = false,
    /** Sound meter calibration offset, dB (W5.6, persisted, -20..+20). */
    val soundMeterCalibrationOffsetDb: Float = 0f,
    /** Speed-test provider id, "ndt7" or "cloudflare" (W6.6; unknown ids fall back to NDT7). */
    val speedTestProviderId: String = "ndt7",
    /** The speed-test data disclosure was shown and accepted once (W6.6). */
    val speedTestDisclosureShown: Boolean = false,
    val recentToolIds: List<String> = emptyList()
) {
    fun isPermissionGranted(kind: AppPermissionKind): Boolean = when (kind) {
        AppPermissionKind.USAGE_ACCESS -> permUsageAccess
        AppPermissionKind.ALL_FILES -> permAllFiles
        AppPermissionKind.NOTIFICATIONS -> permNotifications
        AppPermissionKind.WRITE_SETTINGS -> permWriteSettings
    }
}
