package com.shabab.rubidium.data.model

enum class LabSamplingRate(val label: String, val millis: Long) {
    S_0_5("0.5s", 500L),
    S_1("1s", 1_000L),
    S_2("2s", 2_000L),
    S_5("5s", 5_000L)
}

/**
 * W10.6 — the Settings "Monitoring interval" ([SamplingRate]) is the
 * one interval for every live sampler. Lab modules take a
 * [LabSamplingRate]; both enums share the same four steps, so the
 * mapping is by interval millis, never by ordinal.
 */
fun samplingRateToLab(rate: SamplingRate): LabSamplingRate =
    LabSamplingRate.entries.firstOrNull { it.millis == rate.millis }
        ?: LabSamplingRate.S_1

enum class CpuClusterKind(val label: String, val coreTitle: String) {
    PRIME("Prime", "Cortex-A720"),
    PERFORMANCE("Performance", "Cortex-A720"),
    EFFICIENCY("Efficiency", "Cortex-A520")
}

data class CpuCoreTelemetry(
    val index: Int,
    val label: String,
    val cluster: CpuClusterKind,
    val isOnline: Boolean,
    val currentMhz: Int,
    val minMhz: Int,
    val maxMhz: Int,
    val loadPercent: Float,
    val activeGovernor: String,
    val availableFrequenciesMhz: List<Int>,
    val history60s: List<Float>
)

data class CpuClusterTelemetry(
    val kind: CpuClusterKind,
    val title: String,
    val cacheLabel: String,
    val availableGovernors: List<String>,
    val activeGovernor: String,
    val cores: List<CpuCoreTelemetry>
)

data class GpuTelemetry(
    val renderer: String,
    val vendor: String,
    val openGlEsVersion: String,
    val vulkanVersion: String,
    val vulkanFeatureFlags: List<String>,
    val currentFreqMhz: Int,
    val maxFreqMhz: Int,
    val loadPercent: Float,
    val freqAndLoadLimited: Boolean,
    val extensions: List<String>,
    /** W3.1 — "—" until the W3.3 EGL probe fills it in. */
    val openGlDriverBuildAndDate: String = "—",
    /** W3.3 — rolling 60-sample live histories; empty until real samples exist. */
    val freqHistory60s: List<Float> = emptyList(),
    val loadHistory60s: List<Float> = emptyList()
)

data class SocTopologyCluster(
    val kind: CpuClusterKind,
    val title: String,
    val coreCount: Int,
    val maxClockLabel: String,
    val l2CacheLabel: String
)

data class SocTelemetry(
    val availability: LabAvailability,
    val chipsetName: String,
    val socCode: String,
    val architecturePill: String,
    val totalCores: Int,
    val maxFrequencyLabel: String,
    val processNode: String,
    val abiSummary: String,
    val clusters: List<CpuClusterTelemetry>,
    val instructionSets: List<String>,
    val bogomips: String,
    val cpuFamily: String,
    val hardwareString: String,
    val gpu: GpuTelemetry,
    val cpuFlags: List<String>,
    val abiList: List<String>,
    val topologyClusters: List<SocTopologyCluster>,
    val sharedL3Label: String,
    /**
     * W3.1 — these used to default to the fake Snapdragon 7 Gen 4 values.
     * They are "—"/empty now; the real reader (and the fake catalog) pass
     * explicit values, so a forgotten field can never leak a fake SoC.
     */
    val vendorName: String = "—",
    val vendorMonogram: String = "—",
    val modelCodename: String = "—",
    val clusterCount: Int = 0,
    val clusterSummaries: List<String> = emptyList(),
    val microarchitecturePerCluster: String = "—",
    val cpuMode: String = "—",
    val machineArchitecture: String = "—",
    val processTechnology: String = "—",
    val foundryAndNode: String = "—",
    val revisionPerCluster: String = "—",
    val clockSpeedRange: String = "—"
) {
    val allCores: List<CpuCoreTelemetry>
        get() = clusters.flatMap { it.cores }.sortedBy { it.index }
}

enum class TimeInStateBaseline(val label: String) {
    SINCE_BOOT("Since boot"),
    SINCE_RESET("Since reset")
}

data class CpuFrequencyStateEntry(
    val freqMhz: Int,
    val label: String,
    val isDeepSleep: Boolean = false,
    val sinceBootSeconds: Long,
    val sinceResetSeconds: Long
)

data class CpuClusterTimeInState(
    val cluster: CpuClusterKind,
    val entries: List<CpuFrequencyStateEntry>,
    val totalSinceBootSeconds: Long,
    val totalSinceResetSeconds: Long
)

data class CpuTimeInStateTelemetry(
    val availability: LabAvailability,
    val totalSinceBootSeconds: Long,
    val totalSinceResetSeconds: Long,
    val clusters: List<CpuClusterTimeInState>
)

data class MemoryTelemetry(
    val availability: LabAvailability,
    val totalGb: Float,
    val usedGb: Float,
    val cachedGb: Float,
    val freeGb: Float,
    val availableGb: Float,
    val buffersGb: Float,
    val sharedGb: Float,
    val usedHistory60s: List<Float>,
    val zramEnabled: Boolean,
    val zramSizeGb: Float,
    val zramUsedGb: Float,
    val zramAlgorithm: String,
    val zramRatio: String,
    val swapTotalGb: Float,
    val swapUsedGb: Float,
    val memoryClassMb: Int,
    val largeMemoryClassMb: Int,
    val isLowRamDevice: Boolean,
    val ramTypeAndSpeed: String,
    val ramSpecLabel: String = "LPDDR5X",
    val internalStorageTotalGb: Float = 256.0f,
    val internalStorageUsedGb: Float = 114.0f,
    val internalStorageFreeGb: Float = 142.0f,
    val internalStoragePrimaryMount: String = "/data (/storage/emulated/0)"
)

enum class ThermalZoneGroup(val label: String) {
    DEVICE_SHELL("Device shell"),
    AMBIENT("Ambient"),
    ALWAYS_ON("Always-on subsystem"),
    CPU_SUBSYSTEM("CPU subsystem"),
    DSP_NPU("DSP and NPU"),
    GPU("GPU"),
    VIDEO("Video"),
    DDR_MEMORY("DDR memory"),
    CAMERA("Camera"),
    MODEM_SUBSYSTEM("Modem subsystem"),
    BOARD_BUCK_NTCS("Board and buck converter NTCs"),
    RF_PA_NTCS("RF power amplifier NTCs"),
    BATTERY("Battery"),
    USB_PORT("USB port"),
    FLASH_LED("Flash LED"),
    PMICS("PMICs"),
    RF_TRANSCEIVER("RF transceiver"),
    /** W3.4 — fallback for zone types matching no group. */
    OTHER("Other")
}

enum class ThermalSeverityLevel(val label: String) {
    NONE("None"),
    LIGHT("Light"),
    MODERATE("Moderate"),
    SEVERE("Severe")
}

data class ThermalZoneReading(
    val id: String,
    val name: String,
    val group: ThermalZoneGroup,
    val tempC: Float,
    val limitC: Float,
    val history60s: List<Float>,
    val rawName: String = id,
    val isUnreadable: Boolean = false
)

data class ThermalThrottleEvent(
    val id: String,
    val timestamp: String,
    val severity: ThermalSeverityLevel,
    val zoneName: String,
    val peakTempC: Float,
    val deltaC: Float,
    /** W3.4 — severity before the change (null for fake/legacy events). */
    val fromSeverity: ThermalSeverityLevel? = null,
    /** W3.4 — exact PowerManager name (Critical/Emergency/Shutdown), else null. */
    val exactStatusName: String? = null
)

data class ThermalTelemetry(
    val availability: LabAvailability,
    val highestTempC: Float,
    val batteryTempC: Float,
    val severity: ThermalSeverityLevel,
    /** Raw PowerManager headroom: 0 = cool, 1 = severe threshold; −1 when unsupported (meter hidden). */
    val headroomFraction: Float,
    val headroomForecast: String,
    /** W3.4 — API 35 headroom thresholds (Light/Moderate/Severe marks); empty when unavailable. */
    val headroomThresholds: List<Float> = emptyList(),
    val zonesUnreadable: Boolean,
    val zones: List<ThermalZoneReading>,
    val throttlingEvents: List<ThermalThrottleEvent>,
    val hottestZoneName: String = "",
    val hottestZoneRawName: String = ""
)

data class ScreenTelemetry(
    val availability: LabAvailability,
    val currentRefreshHz: Int,
    val resolutionPx: String,
    val densityLabel: String,
    val physicalSizeEstimated: String,
    val adaptiveVrrLabel: String,
    val supportedModes: List<String>,
    val panelTypeEstimated: String,
    val panelTypeExplanation: String,
    val colorGamuts: List<String>,
    val activeGamut: String,
    val hdrFormats: List<String>,
    val hdrMaxLuminance: String,
    val hdrAverageLuminance: String,
    val hdrMinLuminance: String,
    val brightnessRange: String,
    val cutoutAndInsets: String,
    val fontScaleLabel: String,
    val advancedSpecs: List<LabSpecEntry>,
    val widthPx: Int = 1080,
    val heightPx: Int = 2392,
    val aspectRatioLabel: String = "19.93 : 9",
    val diagonalLabel: String = "6.49 in (164.8 mm)",
    val physicalDimensionsMm: String = "67.5 × 150.2 mm",
    val xDpi: String = "403.4 dpi",
    val yDpi: String = "405.8 dpi",
    val ppi: String = "405 ppi",
    val displayModeStrings: List<String> = listOf(
        "2392 × 1080 @ 120 Hz",
        "2392 × 1080 @ 90 Hz",
        "2392 × 1080 @ 60 Hz",
        "2392 × 1080 @ 48 Hz",
        "2392 × 1080 @ 30 Hz",
        "2392 × 1080 @ 1 Hz (AOD)"
    ),
    val wideColorGamutSupported: Boolean = true,
    val wideColorGamutLabel: String = "Supported · DCI-P3 (Wide Color)",
    val edidModel: String = "SDC-S6E3FC3-FHD120",
    val edidBuildDate: String = "Week 42, 2025 (Estimated)"
)

enum class Camera2SupportLevel(val label: String) {
    LEGACY("LEGACY"),
    LIMITED("LIMITED"),
    FULL("FULL"),
    LEVEL_3("LEVEL_3"),
    /** W5.1 — external (e.g. USB) cameras, INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL. */
    EXTERNAL("EXTERNAL")
}

data class CameraLensSpec(
    val id: String,
    val chipLabel: String,
    val camera2Id: String,
    val summaryResolutionMp: String,
    val summaryAperture: String,
    val summaryFocalLength: String,
    val sensorResolution: String,
    val pixelSize: String,
    val sensorSize: String,
    val cropFactor: String,
    val focalLengthsWith35mmEq: String,
    val apertures: String,
    val minFocusDistance: String,
    val stabilizationOisEis: String,
    val afModes: String,
    val flashModes: String,
    val hasTorchHardware: Boolean,
    val isoRange: String,
    val exposureTimeRange: String,
    val rawSupport: String,
    val faceDetectionModes: String,
    val supportedImageFormatsAndSizes: String,
    val videoResolutionsAndFps: String,
    val hdrModes: String,
    val supportLevel: Camera2SupportLevel,
    val multiCameraInfo: String,
    val facing: String = "Back",
    val defaultResolution: String = sensorResolution,
    val maxResolution: String = sensorResolution,
    val moduleType: String = multiCameraInfo,
    val multiLensMpBreakdown: String = summaryResolutionMp,
    val physicalFocalLength: String = summaryFocalLength,
    val focalLength35mmEq: String = focalLengthsWith35mmEq,
    val sensorDimensions: String = sensorSize,
    val sensorDiagonal: String = "—",
    val pixelSizeNativeAndBinned: String = pixelSize,
    val maxZoomRatio: String = "1.0×",
    val angleOfView: String = "—",
    val colorFilterArrayPattern: String = "RGGB",
    val oisSupport: String = stabilizationOisEis,
    val sensorOrientation: String = "90°",
    val flashSupport: String = flashModes
)

data class CameraTelemetry(
    val availability: LabAvailability,
    val logicalCameraCount: Int,
    val headlineSummary: String,
    val lenses: List<CameraLensSpec>,
    val supportedSensors: List<String> = emptyList()
)

enum class SystemFeatureCategory(val label: String) {
    HARDWARE("Hardware"),
    SOFTWARE("Software"),
    CAMERA("Camera"),
    SENSORS("Sensors"),
    OTHER("Other"),
    /**
     * W2.1 — shared libraries from PackageManager.getSystemSharedLibraryNames().
     * The features dialog builds its filter chips from this enum, so this
     * category gets its own "Shared libraries" chip with no UI change.
     */
    SHARED_LIBRARY("Shared libraries")
}

data class DeviceFeatureEntry(
    val name: String,
    val category: SystemFeatureCategory
)

data class SystemModuleTelemetry(
    val availability: LabAvailability,
    val heroTitle: String,
    val oemSkin: String,
    val androidVersion: String,
    val apiLevel: String,
    val codename: String,
    val securityPatch: String,
    val playSystemUpdate: String,
    val googlePlayServicesVersion: String,
    val javaVm: String,
    val language: String,
    val kernelVersion: String,
    val uptimeLabel: String,
    val fingerprint: String,
    val buildId: String,
    val incremental: String,
    val buildTypeAndTags: String,
    val buildDate: String,
    val rootStatusLabel: String,
    val rootConfidenceLabel: String,
    val bootloaderState: String,
    val selinuxMode: String,
    val trebleStatus: String,
    val abUpdatesStatus: String,
    val encryptionType: String,
    val hardwareBoard: String,
    val hardwareString: String,
    val productName: String,
    val deviceName: String,
    val detectionDetailsProps: List<Pair<String, String>>,
    val brandMonogram: String = "R",
    val manufacturer: String = "Rubidium Devices Inc.",
    val brand: String = "Rubidium",
    val model: String = "Rubidium Reference R4",
    val platform: String = "SM7675 (Snapdragon 7 Gen 4)",
    val basebandVersion: String = "MPSS.DE.3.1-00912-SM7675_GEN_PACK",
    val gpsFirmwareVersion: String = "QTI GNSS 12.4.18",
    val buildType: String = "user",
    val buildTags: String = "release-keys",
    val buildDescription: String = "parrot_global-user 16 BP2A.260305.012 2603051942 release-keys",
    val builderHost: String = "rbuild-ci-14.rubidium.internal",
    val bootloaderVersion: String = "rb-bl-26.03.02-1942",
    val googlePlayServicesCode: String = "250932038",
    val timezone: String = "America/Los_Angeles (UTC-08:00)",
    val deviceFeatures: List<DeviceFeatureEntry> = emptyList()
)

data class MountEntry(
    val id: String,
    val mountPoint: String,
    val device: String,
    val filesystem: String,
    val isReadWrite: Boolean,
    val isPseudo: Boolean,
    val totalGb: Float?,
    val usedGb: Float?,
    val availableGb: Float?
)

data class PartitionEntry(
    val id: String,
    val name: String,
    val sizeLabel: String,
    val slotSuffix: String,
    val isDynamic: Boolean,
    val filesystem: String
)

data class StorageMountsTelemetry(
    val availability: LabAvailability,
    val internalUsedGb: Float,
    val internalTotalGb: Float,
    val internalAppsGb: Float,
    val internalMediaGb: Float,
    val internalSystemGb: Float,
    val sdCardPresent: Boolean,
    val sdCardLabel: String,
    val sdUsedGb: Float,
    val sdTotalGb: Float,
    val storageTypeLimitedLabel: String,
    val storageTypeExplanation: String,
    val activeSlot: String,
    val mounts: List<MountEntry>,
    val partitions: List<PartitionEntry>
)

data class MediaCodecSpec(
    val id: String,
    val name: String,
    val mimeType: String,
    val isVideo: Boolean,
    val isEncoder: Boolean,
    val isHardware: Boolean,
    val isSecureSupported: Boolean,
    /** Extra capability features, e.g. "Tunneled playback", "Low latency". Empty when none are reported. */
    val features: List<String> = emptyList(),
    val maxResolutionOrRate: String,
    val bitrateRange: String,
    val frameRatesOrChannels: String,
    val profilesAndLevels: List<String>,
    val colorFormatsOrPcm: List<String>
)

data class AudioOutputDeviceSpec(
    val id: String,
    val name: String,
    val kindLabel: String,
    val sampleRates: List<String>,
    val channels: String,
    val lowLatency: Boolean,
    val proAudio: Boolean,
    val encodingSummary: String
)

data class CodecsDrmTelemetry(
    val availability: LabAvailability,
    val codecs: List<MediaCodecSpec>,
    val widevineVendor: String,
    val widevineVersion: String,
    val widevineSecurityLevel: String,
    val widevineSystemId: String,
    val widevineMaxHdcp: String,
    val clearKeyVersion: String,
    val clearKeyStatus: String,
    val playReadyStatus: String?,
    val audioDevices: List<AudioOutputDeviceSpec>,
    val spatializerSupported: Boolean,
    val spatializerDetails: String,
    /** W5.4 — real output capabilities, e.g. "48 kHz · 192 frames/buffer". "—" when unreadable. */
    val audioCapabilitiesSummary: String = "—"
)

enum class HardwareDetectionState {
    DETECTED,
    NEEDS_ROOT,
    NOT_DETECTED
}

data class HardwareComponentEntry(
    val id: String,
    val category: String,
    val label: String,
    val detectedValue: String,
    val isDetected: Boolean,
    val isLimited: Boolean = false,
    val state: HardwareDetectionState = if (isDetected) HardwareDetectionState.DETECTED else HardwareDetectionState.NEEDS_ROOT
)

data class BusDeviceEntry(
    val id: String,
    val busType: String,
    val name: String,
    val driverName: String,
    val rawAddress: String,
    val maskedAddress: String
)

data class ComponentsTelemetry(
    val availability: LabAvailability,
    val detectedCount: Int,
    val totalCount: Int,
    val rootExplanation: String,
    val components: List<HardwareComponentEntry>,
    val unknownNodes: List<String> = emptyList(),
    val drivers: List<String>,
    val busDevices: List<BusDeviceEntry>
)

data class HardwareOverviewTelemetry(
    val availability: LabAvailability,
    val deviceModel: String,
    val resolutionPx: String,
    val platformName: String,
    val androidVersion: String,
    val kernelVersionAndBuild: String,
    val detectedCount: Int,
    val totalCount: Int,
    val hardwareItems: List<HardwareComponentEntry>,
    val unknownNodes: List<String>
)


