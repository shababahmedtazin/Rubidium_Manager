package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.AudioOutputDeviceSpec
import com.shabab.rubidium.data.model.BusDeviceEntry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.DeviceFeatureEntry
import com.shabab.rubidium.data.model.HardwareComponentEntry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.MediaCodecSpec
import com.shabab.rubidium.data.model.MountEntry
import com.shabab.rubidium.data.model.PartitionEntry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemFeatureCategory
import com.shabab.rubidium.data.model.SystemModuleTelemetry

internal object FakeLabExtraTelemetryCatalog {

    fun buildSystem(availability: LabAvailability): SystemModuleTelemetry {
        val features = listOf(
            DeviceFeatureEntry("android.hardware.bluetooth_le", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.wifi.passpoint", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.wifi.rtt", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.nfc.hce", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.uwb", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.usb.host", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.vulkan.level", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.hardware.fingerprint", SystemFeatureCategory.HARDWARE),
            DeviceFeatureEntry("android.software.verified_boot", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.software.file_based_encryption", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.software.credentials", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.software.autofill", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.software.picture_in_picture", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.software.cant_save_state", SystemFeatureCategory.SOFTWARE),
            DeviceFeatureEntry("android.hardware.camera.any", SystemFeatureCategory.CAMERA),
            DeviceFeatureEntry("android.hardware.camera.autofocus", SystemFeatureCategory.CAMERA),
            DeviceFeatureEntry("android.hardware.camera.capability.raw", SystemFeatureCategory.CAMERA),
            DeviceFeatureEntry("android.hardware.camera.level.full", SystemFeatureCategory.CAMERA),
            DeviceFeatureEntry("android.hardware.camera.flash", SystemFeatureCategory.CAMERA),
            DeviceFeatureEntry("android.hardware.sensor.accelerometer", SystemFeatureCategory.SENSORS),
            DeviceFeatureEntry("android.hardware.sensor.gyroscope", SystemFeatureCategory.SENSORS),
            DeviceFeatureEntry("android.hardware.sensor.barometer", SystemFeatureCategory.SENSORS),
            DeviceFeatureEntry("android.hardware.sensor.compass", SystemFeatureCategory.SENSORS),
            DeviceFeatureEntry("android.hardware.sensor.stepcounter", SystemFeatureCategory.SENSORS),
            DeviceFeatureEntry("android.hardware.telephony.ims", SystemFeatureCategory.OTHER),
            DeviceFeatureEntry("android.hardware.audio.pro", SystemFeatureCategory.OTHER),
            DeviceFeatureEntry("android.hardware.strongbox_keystore", SystemFeatureCategory.OTHER)
        )
        return SystemModuleTelemetry(
            availability = availability,
            heroTitle = "Android 16 · API 36",
            oemSkin = "Rubidium UI 7.0",
            androidVersion = "16",
            apiLevel = "36",
            codename = "Baklava",
            securityPatch = "2026-03-05",
            playSystemUpdate = "2026-02-01 (Mainline Apex)",
            googlePlayServicesVersion = "25.09.32 (260400-731920)",
            javaVm = "ART 2.1.0 (64-bit · Zygote64)",
            language = "English (United States) · en-US",
            kernelVersion = "6.6.58-android16-4-g8b12d4a #1 SMP PREEMPT",
            uptimeLabel = "14h 28m 42s (deep sleep 38%)",
            fingerprint = "rubidium/parrot_global/parrot:16/BP2A.260305.012/2603051942:user/release-keys",
            buildId = "BP2A.260305.012",
            incremental = "2603051942",
            buildTypeAndTags = "user · release-keys",
            buildDate = "2026-03-02 19:42 UTC",
            rootStatusLabel = "Not detected",
            rootConfidenceLabel = "Not detected (heuristic)",
            bootloaderState = "Locked (Verified Boot Green)",
            selinuxMode = "Enforcing",
            trebleStatus = "Supported · Full VNDK 36",
            abUpdatesStatus = "Virtual A/B · Active slot _a",
            encryptionType = "File-Based Encryption (FBE · AES-256-XTS)",
            hardwareBoard = "parrot",
            hardwareString = "Qualcomm Technologies, Inc SM7675",
            productName = "parrot_global",
            deviceName = "parrot",
            detectionDetailsProps = listOf(
                "ro.build.version.release" to "16",
                "ro.build.version.sdk" to "36",
                "ro.build.version.codename" to "REL (Baklava)",
                "ro.rubidium.ui.version" to "Rubidium UI 7.0",
                "ro.system.build.fingerprint" to "rubidium/parrot_global/parrot:16/BP2A.260305.012/2603051942:user/release-keys",
                "ro.boot.verifiedbootstate" to "green",
                "ro.boot.flash.locked" to "1",
                "ro.crypto.type" to "file",
                "ro.treble.enabled" to "true",
                "ro.build.ab_update" to "true",
                "sys.boot.reason" to "reboot,userrequested",
                "persist.sys.timezone" to "America/Los_Angeles"
            ),
            brandMonogram = "R",
            manufacturer = "Rubidium Devices Inc.",
            brand = "Rubidium",
            model = "Rubidium Reference R4",
            platform = "SM7675 (Snapdragon 7 Gen 4)",
            basebandVersion = "MPSS.DE.3.1-00912-SM7675_GEN_PACK",
            gpsFirmwareVersion = "QTI GNSS 12.4.18 (Restricted)",
            buildType = "user",
            buildTags = "release-keys",
            buildDescription = "parrot_global-user 16 BP2A.260305.012 2603051942 release-keys",
            builderHost = "rbuild-ci-14.rubidium.internal",
            bootloaderVersion = "rb-bl-26.03.02-1942",
            googlePlayServicesCode = "250932038",
            timezone = "America/Los_Angeles (UTC-08:00)",
            deviceFeatures = features
        )
    }

    fun buildStorageMounts(availability: LabAvailability): StorageMountsTelemetry {
        val mounts = listOf(
            MountEntry(
                id = "mnt_data",
                mountPoint = "/data",
                device = "/dev/block/dm-52",
                filesystem = "f2fs",
                isReadWrite = true,
                isPseudo = false,
                totalGb = 232.0f,
                usedGb = 114.0f,
                availableGb = 118.0f
            ),
            MountEntry(
                id = "mnt_emulated",
                mountPoint = "/storage/emulated/0",
                device = "/data/media",
                filesystem = "fuse",
                isReadWrite = true,
                isPseudo = false,
                totalGb = 232.0f,
                usedGb = 114.0f,
                availableGb = 118.0f
            ),
            MountEntry(
                id = "mnt_system",
                mountPoint = "/system",
                device = "/dev/block/dm-0",
                filesystem = "erofs",
                isReadWrite = false,
                isPseudo = false,
                totalGb = 6.4f,
                usedGb = 6.2f,
                availableGb = 0.2f
            ),
            MountEntry(
                id = "mnt_vendor",
                mountPoint = "/vendor",
                device = "/dev/block/dm-2",
                filesystem = "erofs",
                isReadWrite = false,
                isPseudo = false,
                totalGb = 2.8f,
                usedGb = 2.7f,
                availableGb = 0.1f
            ),
            MountEntry(
                id = "mnt_persist",
                mountPoint = "/mnt/vendor/persist",
                device = "/dev/block/sda6",
                filesystem = "ext4",
                isReadWrite = true,
                isPseudo = false,
                totalGb = 0.06f,
                usedGb = 0.02f,
                availableGb = 0.04f
            ),
            MountEntry(
                id = "mnt_sdcard",
                mountPoint = "/storage/38F2-1A09",
                device = "/dev/block/vold/public:179,1",
                filesystem = "ext4",
                isReadWrite = true,
                isPseudo = false,
                totalGb = 64.0f,
                usedGb = 21.6f,
                availableGb = 42.4f
            ),
            MountEntry(
                id = "mnt_tmpfs_mnt",
                mountPoint = "/mnt",
                device = "tmpfs",
                filesystem = "tmpfs",
                isReadWrite = true,
                isPseudo = true,
                totalGb = 3.8f,
                usedGb = 0.1f,
                availableGb = 3.7f
            ),
            MountEntry(
                id = "mnt_apex",
                mountPoint = "/apex",
                device = "tmpfs",
                filesystem = "tmpfs",
                isReadWrite = false,
                isPseudo = true,
                totalGb = null,
                usedGb = null,
                availableGb = null
            ),
            MountEntry(
                id = "mnt_overlay",
                mountPoint = "/system/etc/hosts",
                device = "overlay",
                filesystem = "overlay",
                isReadWrite = false,
                isPseudo = true,
                totalGb = null,
                usedGb = null,
                availableGb = null
            )
        )

        val partitions = listOf(
            PartitionEntry("part_super", "super (dynamic)", "12.0 GB", "Active _a", true, "erofs"),
            PartitionEntry("part_userdata", "userdata", "232.0 GB (Estimated)", "Shared", false, "f2fs"),
            PartitionEntry("part_boot", "boot_a / boot_b", "96 MB × 2", "_a active", false, "raw"),
            PartitionEntry("part_vendor_boot", "vendor_boot_a / _b", "96 MB × 2", "_a active", false, "raw"),
            PartitionEntry("part_init_boot", "init_boot_a / _b", "8 MB × 2", "_a active", false, "raw"),
            PartitionEntry("part_dtbo", "dtbo_a / dtbo_b", "24 MB × 2", "_a active", false, "raw"),
            PartitionEntry("part_metadata", "metadata", "16 MB", "Shared", false, "ext4"),
            PartitionEntry("part_persist", "persist", "64 MB", "Shared", false, "ext4"),
            PartitionEntry("part_modem", "modem_a / modem_b", "256 MB × 2", "_a active", false, "vfat")
        )

        return StorageMountsTelemetry(
            availability = availability,
            internalUsedGb = 114.0f,
            internalTotalGb = 256.0f,
            internalAppsGb = 46.2f,
            internalMediaGb = 52.8f,
            internalSystemGb = 15.0f,
            sdCardPresent = true,
            sdCardLabel = "SDXC Card (38F2-1A09)",
            sdUsedGb = 21.6f,
            sdTotalGb = 64.0f,
            storageTypeLimitedLabel = "UFS 4.0 · 2-Lane Gear 5 (Estimated)",
            storageTypeExplanation = "Android does not provide a public API for NAND controller generation or wear level. UFS 4.0 is estimated from sequential I/O throughput and kernel block queues.",
            activeSlot = "_a",
            mounts = mounts,
            partitions = partitions
        )
    }

    fun buildCodecsDrm(availability: LabAvailability): CodecsDrmTelemetry {
        val codecs = listOf(
            MediaCodecSpec(
                id = "vid_av1_dec",
                name = "c2.qti.av1.decoder",
                mimeType = "video/av01",
                isVideo = true,
                isEncoder = false,
                isHardware = true,
                isSecureSupported = true,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "1 kbps – 120 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K · 120 fps @ 1080p",
                profilesAndLevels = listOf("Main Profile 8-bit", "Main Profile 10-bit", "Level 5.1"),
                colorFormatsOrPcm = listOf("COLOR_FormatYUV420Flexible", "COLOR_Format32bitABGR2101010", "QCOM NV12_UBWC")
            ),
            MediaCodecSpec(
                id = "vid_hevc_dec",
                name = "c2.qti.hevc.decoder",
                mimeType = "video/hevc",
                isVideo = true,
                isEncoder = false,
                isHardware = true,
                isSecureSupported = true,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "1 kbps – 160 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K · 240 fps @ 1080p",
                profilesAndLevels = listOf("Main", "Main10", "Main10 HDR10+", "Level 5.1 High Tier"),
                colorFormatsOrPcm = listOf("COLOR_FormatYUV420Flexible", "P010 10-bit", "QCOM TP10_UBWC")
            ),
            MediaCodecSpec(
                id = "vid_hevc_enc",
                name = "c2.qti.hevc.encoder",
                mimeType = "video/hevc",
                isVideo = true,
                isEncoder = true,
                isHardware = true,
                isSecureSupported = false,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "64 kbps – 100 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K · 120 fps @ 1080p",
                profilesAndLevels = listOf("Main", "Main10 HLG", "Level 5.1"),
                colorFormatsOrPcm = listOf("COLOR_FormatSurface", "COLOR_FormatYUV420Flexible", "P010")
            ),
            MediaCodecSpec(
                id = "vid_avc_dec",
                name = "c2.qti.avc.decoder",
                mimeType = "video/avc",
                isVideo = true,
                isEncoder = false,
                isHardware = true,
                isSecureSupported = true,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "1 kbps – 100 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K · 240 fps @ 1080p",
                profilesAndLevels = listOf("Baseline", "Main", "High Profile Level 5.2"),
                colorFormatsOrPcm = listOf("COLOR_FormatYUV420Flexible", "NV12")
            ),
            MediaCodecSpec(
                id = "vid_avc_enc",
                name = "c2.qti.avc.encoder",
                mimeType = "video/avc",
                isVideo = true,
                isEncoder = true,
                isHardware = true,
                isSecureSupported = false,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "64 kbps – 80 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K",
                profilesAndLevels = listOf("Baseline", "Main", "High Level 5.1"),
                colorFormatsOrPcm = listOf("COLOR_FormatSurface", "COLOR_FormatYUV420Flexible")
            ),
            MediaCodecSpec(
                id = "vid_vp9_dec",
                name = "c2.qti.vp9.decoder",
                mimeType = "video/x-vnd.on2.vp9",
                isVideo = true,
                isEncoder = false,
                isHardware = true,
                isSecureSupported = true,
                maxResolutionOrRate = "3840 × 2160 (4K UHD)",
                bitrateRange = "1 kbps – 80 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 4K",
                profilesAndLevels = listOf("Profile 0 (8-bit)", "Profile 2 (10-bit HDR)", "Level 5.1"),
                colorFormatsOrPcm = listOf("COLOR_FormatYUV420Flexible", "P010")
            ),
            MediaCodecSpec(
                id = "vid_av1_sw",
                name = "c2.android.av1-dav1d.decoder",
                mimeType = "video/av01",
                isVideo = true,
                isEncoder = false,
                isHardware = false,
                isSecureSupported = false,
                maxResolutionOrRate = "1920 × 1080 (FHD)",
                bitrateRange = "1 kbps – 40 Mbps",
                frameRatesOrChannels = "Up to 60 fps @ 1080p",
                profilesAndLevels = listOf("Main 8-bit", "Main 10-bit", "Film Grain synthesis"),
                colorFormatsOrPcm = listOf("COLOR_FormatYUV420Planar", "COLOR_FormatYUV420Flexible")
            ),
            MediaCodecSpec(
                id = "aud_aac_dec",
                name = "c2.android.aac.decoder",
                mimeType = "audio/mp4a-latm",
                isVideo = false,
                isEncoder = false,
                isHardware = false,
                isSecureSupported = false,
                maxResolutionOrRate = "96 kHz max sample rate",
                bitrateRange = "8 kbps – 512 kbps",
                frameRatesOrChannels = "Up to 8 channels (7.1)",
                profilesAndLevels = listOf("AAC-LC", "HE-AAC v1", "HE-AAC v2", "xHE-AAC"),
                colorFormatsOrPcm = listOf("PCM 16-bit", "PCM Float 32-bit")
            ),
            MediaCodecSpec(
                id = "aud_aac_enc",
                name = "c2.android.aac.encoder",
                mimeType = "audio/mp4a-latm",
                isVideo = false,
                isEncoder = true,
                isHardware = false,
                isSecureSupported = false,
                maxResolutionOrRate = "96 kHz max sample rate",
                bitrateRange = "16 kbps – 512 kbps",
                frameRatesOrChannels = "Up to 6 channels (5.1)",
                profilesAndLevels = listOf("AAC-LC", "HE-AAC", "AAC-ELD"),
                colorFormatsOrPcm = listOf("PCM 16-bit")
            ),
            MediaCodecSpec(
                id = "aud_opus_dec",
                name = "c2.android.opus.decoder",
                mimeType = "audio/opus",
                isVideo = false,
                isEncoder = false,
                isHardware = false,
                isSecureSupported = false,
                maxResolutionOrRate = "48 kHz max sample rate",
                bitrateRange = "6 kbps – 510 kbps",
                frameRatesOrChannels = "Up to 8 channels (Ambisonics / Stereo)",
                profilesAndLevels = listOf("Opus Multistream", "Low Delay CELT + SILK"),
                colorFormatsOrPcm = listOf("PCM 16-bit", "PCM Float")
            ),
            MediaCodecSpec(
                id = "aud_ac3_offload",
                name = "c2.qti.eac3.decoder",
                mimeType = "audio/eac3",
                isVideo = false,
                isEncoder = false,
                isHardware = true,
                isSecureSupported = true,
                maxResolutionOrRate = "48 kHz · Dolby Atmos JOC",
                bitrateRange = "32 kbps – 6.14 Mbps",
                frameRatesOrChannels = "Up to 8 channels + Object Audio",
                profilesAndLevels = listOf("E-AC-3", "E-AC-3 JOC"),
                colorFormatsOrPcm = listOf("PCM 24-bit", "IEC61937 Passthrough")
            ),
            MediaCodecSpec(
                id = "aud_flac_dec",
                name = "c2.android.flac.decoder",
                mimeType = "audio/flac",
                isVideo = false,
                isEncoder = false,
                isHardware = false,
                isSecureSupported = false,
                maxResolutionOrRate = "192 kHz Hi-Res",
                bitrateRange = "Lossless variable",
                frameRatesOrChannels = "Up to 8 channels",
                profilesAndLevels = listOf("FLAC Level 0 – 8"),
                colorFormatsOrPcm = listOf("PCM 16-bit", "PCM 24-bit")
            )
        )

        val audioDevices = listOf(
            AudioOutputDeviceSpec(
                id = "dev_speaker",
                name = "Built-in Stereo Speakers",
                kindLabel = "Internal",
                sampleRates = listOf("44.1 kHz", "48 kHz"),
                channels = "2 channels (Stereo Smart-PA)",
                lowLatency = true,
                proAudio = false,
                encodingSummary = "PCM 16-bit, PCM 24-bit, PCM Float"
            ),
            AudioOutputDeviceSpec(
                id = "dev_earpiece",
                name = "Earpiece Receiver",
                kindLabel = "Voice",
                sampleRates = listOf("16 kHz", "48 kHz"),
                channels = "1 channel (Mono)",
                lowLatency = true,
                proAudio = false,
                encodingSummary = "PCM 16-bit"
            ),
            AudioOutputDeviceSpec(
                id = "dev_bt",
                name = "Bluetooth A2DP / LE Audio",
                kindLabel = "Wireless",
                sampleRates = listOf("44.1 kHz", "48 kHz", "96 kHz"),
                channels = "2 channels (Binaural / LC3)",
                lowLatency = false,
                proAudio = false,
                encodingSummary = "LDAC, aptX Adaptive, LC3, AAC, SBC"
            ),
            AudioOutputDeviceSpec(
                id = "dev_usb",
                name = "USB-C Direct DAC Host",
                kindLabel = "USB Audio 2.0",
                sampleRates = listOf("44.1 kHz", "48 kHz", "96 kHz", "192 kHz", "384 kHz"),
                channels = "2 – 8 channels (USB Direct)",
                lowLatency = true,
                proAudio = true,
                encodingSummary = "PCM 16/24/32-bit, DSD DoP"
            )
        )

        return CodecsDrmTelemetry(
            availability = availability,
            codecs = codecs,
            widevineVendor = "Google Widevine Modular DRM",
            widevineVersion = "19.0.0 (TEE Secure Session)",
            widevineSecurityLevel = "L1",
            widevineSystemId = "24891",
            widevineMaxHdcp = "HDCP 2.3 (Connected: Unprotected)",
            clearKeyVersion = "ClearKey CDM v1.4",
            clearKeyStatus = "Supported (ISO Common Encryption cenc/cbcs)",
            playReadyStatus = null,
            audioDevices = audioDevices,
            spatializerSupported = true,
            spatializerDetails = "Spatializer HAL active · Head tracking available over Bluetooth LE Audio & USB-C"
        )
    }

    private val unknownHardwareNodes: List<String> = listOf(
        "/sys/bus/i2c/devices/2-0049 (Unidentified ADC node)",
        "/sys/bus/spi/devices/spi2.0 (OEM companion MCU)",
        "/sys/bus/platform/devices/soc:qcom,cam-sync (Proprietary sync node)",
        "/sys/class/power_supply/qcom-battmngr-aux (Vendor telemetry bridge)",
        "/sys/bus/spmi/devices/0-04 (Restricted SPMI peripheral)"
    )

    private fun buildDetectedHardwareEntries(): List<HardwareComponentEntry> = listOf(
        HardwareComponentEntry(
            id = "cmp_touch",
            category = "Input",
            label = "Touchscreen driver",
            detectedValue = "Goodix GT9916S · goodix_brl (240 Hz)",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_accel",
            category = "Sensors",
            label = "Accelerometer",
            detectedValue = "Bosch BMI323 · bmi323_spi",
            isDetected = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_als_prox",
            category = "Sensors",
            label = "Ambient light and proximity",
            detectedValue = "AMS TCS3701 · tcs3701_i2c",
            isDetected = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_mag",
            category = "Sensors",
            label = "Magnetometer",
            detectedValue = "AKM AK09918C · ak0991x_i2c",
            isDetected = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_gyro",
            category = "Sensors",
            label = "Gyroscope",
            detectedValue = "Bosch BMI323 Gyro · bmi323_spi",
            isDetected = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_charger",
            category = "Power",
            label = "Charger IC",
            detectedValue = "",
            isDetected = false,
            isLimited = true,
            state = HardwareDetectionState.NEEDS_ROOT
        ),
        HardwareComponentEntry(
            id = "cmp_pmic",
            category = "Power",
            label = "PMIC drivers",
            detectedValue = "",
            isDetected = false,
            isLimited = true,
            state = HardwareDetectionState.NEEDS_ROOT
        ),
        HardwareComponentEntry(
            id = "cmp_audio_amp",
            category = "Audio",
            label = "Audio amplifier",
            detectedValue = "NXP TFA9874 Smart-PA · tfa98xx",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_fingerprint",
            category = "Biometrics",
            label = "Fingerprint sensor",
            detectedValue = "Goodix Optical FOD · goodix_fp",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_wifi",
            category = "Wireless",
            label = "Wi-Fi chipset",
            detectedValue = "Qualcomm WCN7851 FastConnect 7800",
            isDetected = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_sound_card",
            category = "Audio",
            label = "Sound card",
            detectedValue = "Qualcomm WCD9385 · snd_soc_wcd938x",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_ram",
            category = "Memory",
            label = "RAM capacity and type",
            detectedValue = "8 GB Micron LPDDR5X @ 8533 MT/s",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_flash",
            category = "Storage",
            label = "Flash storage type",
            detectedValue = "256 GB SK hynix UFS 4.0",
            isDetected = true,
            isLimited = true,
            state = HardwareDetectionState.DETECTED
        ),
        HardwareComponentEntry(
            id = "cmp_ir_transceiver",
            category = "Auxiliary",
            label = "IR transceiver",
            detectedValue = "",
            isDetected = false,
            isLimited = false,
            state = HardwareDetectionState.NOT_DETECTED
        )
    )

    fun buildHardwareOverview(availability: LabAvailability): HardwareOverviewTelemetry {
        val entries = buildDetectedHardwareEntries()
        val detected = entries.count { it.state == HardwareDetectionState.DETECTED }
        return HardwareOverviewTelemetry(
            availability = availability,
            deviceModel = "Rubidium Reference R4",
            resolutionPx = "2392 × 1080",
            platformName = "Qualcomm Snapdragon 7 Gen 4 (SM7675 / parrot)",
            androidVersion = "Android 16 · API 36 (Baklava)",
            kernelVersionAndBuild = "6.6.58-android16-4-g8b12d4a · #1 SMP PREEMPT Thu Feb 19 04:12:08 UTC 2026",
            detectedCount = detected,
            totalCount = entries.size,
            hardwareItems = entries,
            unknownNodes = unknownHardwareNodes
        )
    }

    fun buildComponents(availability: LabAvailability): ComponentsTelemetry {
        val entries = buildDetectedHardwareEntries()
        val detected = entries.count { it.state == HardwareDetectionState.DETECTED }

        val drivers = listOf(
            "msm_drm (Adreno / DSI panel)",
            "goodix_brl (Touch SPI IRQ)",
            "qcom_camx_isp (IFE/CSID pipeline)",
            "ufshcd_qcom (UFS 4.0 host)",
            "snd_soc_wcd938x (Audio CODEC)",
            "tfa98xx (NXP Smart-PA amp)",
            "goodix_fp (Optical FOD sensor)",
            "nxp_nci_i2c (SN220 NFC)",
            "qcom_spmi_pmic (PM7550 / PM7550BA)",
            "bmi323_spi (6-axis IMU)",
            "ak0991x_i2c (Magnetometer)",
            "cnss_pci (WCN7851 Wi-Fi/BT)"
        )

        val buses = listOf(
            BusDeviceEntry("bus_i2c_1", "I2C", "NXP SN220 NFC", "nxp-nci", "i2c-1 @ 0x28", "i2c-1 @ 0x••"),
            BusDeviceEntry("bus_i2c_2", "I2C", "AKM AK09918C Magnetometer", "ak0991x", "i2c-2 @ 0x0C", "i2c-2 @ 0x••"),
            BusDeviceEntry("bus_i2c_3", "I2C", "TFA9874 Smart-PA Left/Right", "tfa98xx", "i2c-3 @ 0x34 / 0x35", "i2c-3 @ 0x••"),
            BusDeviceEntry("bus_i2c_4", "I2C", "AMS TCS3701 ALS/Prox", "tcs3701", "i2c-4 @ 0x39", "i2c-4 @ 0x••"),
            BusDeviceEntry("bus_spi_0", "SPI", "Goodix GT9916S Touch IC", "goodix_brl", "spi0.0 @ CS0 (32 MHz)", "spi0.0 @ ••••"),
            BusDeviceEntry("bus_spi_1", "SPI", "Bosch BMI323 IMU + BMP581", "bmi323_spi", "spi1.0 @ CS0 (10 MHz)", "spi1.0 @ ••••")
        )

        return ComponentsTelemetry(
            availability = availability,
            detectedCount = detected,
            totalCount = entries.size,
            rootExplanation = "Standard Android user builds restrict direct /sys/bus/i2c, /sys/kernel/debug, and PMIC regulator voltage nodes. Enabling Root mode previews elevated diagnostics UI without modifying device state.",
            components = entries,
            unknownNodes = unknownHardwareNodes,
            drivers = drivers,
            busDevices = buses
        )
    }
}
