package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabLiveMetric
import com.shabab.rubidium.data.model.LabModuleIcon
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecGroupData
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

internal object FakeLabCatalog {
    const val MODULE_COUNT = 23

    fun buildModules(
        tick: Long,
        simulatedAvailability: SimulatedAvailability,
        pinnedIds: Set<String>
    ): List<LabModuleSpec> {
        val waveA = sin(tick * 0.55f).toFloat()
        val waveB = sin(tick * 0.37f + 1.1f).toFloat()
        val cpuLoad = (34f + waveA * 12f).roundToInt().coerceIn(12, 82)
        val primeClockGhz = 2.4f + (waveA * 0.25f)
        val gpuLoad = (28f + waveB * 14f).roundToInt().coerceIn(8, 86)
        val ramFreeGb = 5.2f + (waveA * 0.2f)
        val ramUsedGb = (8.0f - ramFreeGb).coerceIn(3.8f, 6.2f)
        val tempC = 36.4f + (waveB * 0.8f)
        val wifiMbps = (840 + (waveA * 46f).roundToInt()).coerceIn(580, 1120)
        val cellDbm = (-91 + (waveB * 4f).roundToInt()).coerceIn(-108, -74)
        val satsInUse = (18 + (waveA * 2f).roundToInt()).coerceIn(12, 24)
        val fpsLive = if ((tick % 5L) == 0L) 60 else 120

        val raw = listOf(
            // 0. HARDWARE OVERVIEW (first row in Lab hub, above Core)
            LabModuleSpec(
                id = "overview",
                name = "Overview",
                group = LabGroup.CORE,
                shape = RubidiumShape.CLOVER_4,
                icon = LabModuleIcon.OVERVIEW,
                heroValue = "Rubidium Reference R4",
                heroUnit = null,
                heroSubtitle = "2392 × 1080 · Detected 11 of 14",
                shortSummary = "Detected 11 of 14 · SM7675 · 2392 × 1080",
                summaryStats = listOf(
                    LabLiveMetric("ov_det", "Detected hardware", "11", "of 14", listOf(11f, 11f, 11f, 11f))
                ),
                capabilityChips = listOf("SM7675", "Android 16", "2392 × 1080", "LPDDR5X", "UFS 4.0"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "ov_platform",
                        title = "Platform",
                        rows = listOf(
                            LabSpecEntry("ov_plat", "Platform", "Qualcomm Snapdragon 7 Gen 4 (SM7675 / parrot)"),
                            LabSpecEntry("ov_android", "Android version", "Android 16 · API 36 (Baklava)"),
                            LabSpecEntry("ov_kernel", "Kernel version and build", "6.6.58-android16-4-g8b12d4a · #1 SMP PREEMPT"),
                            LabSpecEntry("ov_res", "Resolution", "2392 × 1080")
                        )
                    ),
                    LabSpecGroupData(
                        id = "ov_hw",
                        title = "Detected hardware",
                        rows = listOf(
                            LabSpecEntry("ov_touch", "Touchscreen driver", "Goodix GT9916S · goodix_brl (240 Hz)", isLimitedAffected = true),
                            LabSpecEntry("ov_accel", "Accelerometer", "Bosch BMI323 · bmi323_spi"),
                            LabSpecEntry("ov_als", "Ambient light and proximity", "AMS TCS3701 · tcs3701_i2c"),
                            LabSpecEntry("ov_mag", "Magnetometer", "AKM AK09918C · ak0991x_i2c"),
                            LabSpecEntry("ov_gyro", "Gyroscope", "Bosch BMI323 Gyro · bmi323_spi"),
                            LabSpecEntry("ov_chg", "Charger IC", "Needs root", isLimitedAffected = true),
                            LabSpecEntry("ov_pmic", "PMIC drivers", "Needs root", isLimitedAffected = true),
                            LabSpecEntry("ov_amp", "Audio amplifier", "NXP TFA9874 Smart-PA · tfa98xx", isLimitedAffected = true),
                            LabSpecEntry("ov_fp", "Fingerprint sensor", "Goodix Optical FOD · goodix_fp", isLimitedAffected = true),
                            LabSpecEntry("ov_wifi", "Wi-Fi chipset", "Qualcomm WCN7851 FastConnect 7800"),
                            LabSpecEntry("ov_snd", "Sound card", "Qualcomm WCD9385 · snd_soc_wcd938x", isLimitedAffected = true),
                            LabSpecEntry("ov_ram", "RAM capacity and type", "8 GB Micron LPDDR5X @ 8533 MT/s", isLimitedAffected = true),
                            LabSpecEntry("ov_flash", "Flash storage type", "256 GB SK hynix UFS 4.0", isLimitedAffected = true),
                            LabSpecEntry("ov_ir", "IR transceiver", "Not detected")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("ov_unknown", "Other unknown nodes (5)", "5 unmapped sysfs / bus endpoints")
                )
            ),

            // 1. CORE (5)
            LabModuleSpec(
                id = "soc",
                name = "SoC & CPU",
                group = LabGroup.CORE,
                shape = RubidiumShape.COOKIE_9,
                icon = LabModuleIcon.SOC,
                heroValue = "8 cores",
                heroUnit = null,
                heroSubtitle = "Snapdragon 7 Gen 4 (SM7675) · ARMv9",
                shortSummary = "8 cores · $cpuLoad% load · ${String.format(Locale.US, "%.2f", primeClockGhz)} GHz",
                summaryStats = listOf(
                    LabLiveMetric("soc_clock", "Max frequency", "2.63", "GHz", history(tick, 2.3f, 0.35f)),
                    LabLiveMetric("soc_node", "Process node", "4", "nm", listOf(4f, 4f, 4f, 4f)),
                    LabLiveMetric("soc_abi", "ABIs", "arm64-v8a", "64-bit", listOf(64f, 64f, 64f, 64f))
                ),
                capabilityChips = listOf("NEON", "AES", "SHA1", "SHA2", "CRC32", "ASIMD", "FP16", "DOTPROD", "SVE"),
                subTabs = listOf("CPU", "GPU", "Features"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "soc_sil",
                        title = "Processor Details",
                        infoTitle = "System-on-Chip topology",
                        infoBody = "Modern mid-range 2026 chips split work across Prime, Performance, and Efficiency cores to balance burst speed and thermal headroom.",
                        subTab = "CPU",
                        rows = listOf(
                            LabSpecEntry("soc_name", "Model / codename", "Snapdragon 7 Gen 4 (SM7675 / parrot)", infoExplanation = "Main application processor integrating CPU, GPU, NPU, and modem."),
                            LabSpecEntry("soc_vendor", "Vendor", "Qualcomm"),
                            LabSpecEntry("soc_cores", "Core count", "8 cores · 3 clusters"),
                            LabSpecEntry("soc_clusters", "Clusters", "1 × 2.63 GHz · 3 × 2.40 GHz · 4 × 1.80 GHz"),
                            LabSpecEntry("soc_fam", "Family", "1× Cortex-A720 · 3× Cortex-A720 · 4× Cortex-A520"),
                            LabSpecEntry("soc_mode", "Mode & architecture", "64-bit · aarch64 · arm64-v8a"),
                            LabSpecEntry("soc_foundry", "Foundry and node", "TSMC · 4 nm (N4P)"),
                            LabSpecEntry("soc_bogo", "BogoMIPS", "38.40"),
                            LabSpecEntry("soc_hw", "Hardware", "Qualcomm Technologies, Inc SM7675")
                        )
                    ),
                    LabSpecGroupData(
                        id = "soc_gpu",
                        title = "Graphics Core",
                        subTab = "GPU",
                        rows = listOf(
                            LabSpecEntry("gpu_ren", "Model", "Adreno (TM) 732"),
                            LabSpecEntry("gpu_ven", "Vendor", "Qualcomm"),
                            LabSpecEntry("gpu_gl", "OpenGL ES version", "OpenGL ES 3.2 V@0762.0 (GIT@4c8a91e, 2026-01-18)"),
                            LabSpecEntry("gpu_vk", "Vulkan version", "1.3.284"),
                            LabSpecEntry("gpu_freq", "Live frequency", "${(520 + waveB * 90).roundToInt()} MHz", isLimitedAffected = true)
                        )
                    ),
                    LabSpecGroupData(
                        id = "soc_feat",
                        title = "ABI & Topology",
                        subTab = "Features",
                        rows = listOf(
                            LabSpecEntry("soc_abi_prim", "Primary ABI", "arm64-v8a (64-bit)"),
                            LabSpecEntry("soc_topo", "Cluster layout", "1× Prime · 3× Perf · 4× Eff")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("soc_l3", "Shared L3 cache", "4 MB DSU-120"),
                    LabSpecEntry("soc_rev", "Revision per cluster", "Prime r0p2 · Perf r0p2 · Eff r0p1")
                )
            ),
            LabModuleSpec(
                id = "gpu",
                name = "GPU & Graphics",
                group = LabGroup.CORE,
                shape = RubidiumShape.BURST,
                icon = LabModuleIcon.GPU,
                heroValue = "$gpuLoad",
                heroUnit = "%",
                heroSubtitle = "Adreno 732 · Vulkan 1.3 · OpenGL ES 3.2",
                shortSummary = "Vulkan 1.3 · $gpuLoad% utilization",
                summaryStats = listOf(
                    LabLiveMetric("gpu_util", "GPU load", "$gpuLoad", "%", history(tick, 28f, 12f)),
                    LabLiveMetric("gpu_clk", "Shader clock", "${(520 + waveB * 90).roundToInt()}", "MHz", history(tick, 520f, 70f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("Vulkan 1.3", "OpenGL ES 3.2", "Ray query", "ASTC HDR"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "gpu_core",
                        title = "Graphics Pipeline",
                        infoTitle = "Graphics APIs",
                        infoBody = "Vulkan provides low-overhead GPU access for 3D rendering and HWUI compositing.",
                        rows = listOf(
                            LabSpecEntry("gpu_vendor", "Renderer", "Qualcomm Adreno 732"),
                            LabSpecEntry("gpu_vulkan", "Vulkan API", "1.3.284 · Hardware level Full"),
                            LabSpecEntry("gpu_gles", "OpenGL ES", "3.2 V@0762.0"),
                            LabSpecEntry("gpu_vram", "Unified shader pool", "Shared LPDDR5X", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("gpu_ext", "Compute workgroups", "1024 max threads"),
                    LabSpecEntry("gpu_angle", "ANGLE backend", "Vulkan native")
                )
            ),
            LabModuleSpec(
                id = "memory",
                name = "Memory",
                group = LabGroup.CORE,
                shape = RubidiumShape.PENTAGON,
                icon = LabModuleIcon.MEMORY,
                heroValue = "${String.format(Locale.US, "%.1f", ramUsedGb)} / 8",
                heroUnit = "GB used",
                heroSubtitle = "LPDDR5X · 8 GB total (Estimated)",
                shortSummary = "8 GB LPDDR5X · ${String.format(Locale.US, "%.1f", ramUsedGb)} GB used",
                summaryStats = listOf(
                    LabLiveMetric("mem_used", "Used RAM", String.format(Locale.US, "%.1f", ramUsedGb), "GB", history(tick, 4.9f, 0.25f)),
                    LabLiveMetric("mem_zram", "zRAM swap", "4.0", "GB", listOf(4.0f, 4.0f, 4.0f, 4.0f, 4.0f))
                ),
                capabilityChips = listOf("LPDDR5X-8533", "Quad-channel", "zRAM LZ4"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "mem_bank",
                        title = "RAM Breakdown",
                        infoTitle = "Physical vs usable RAM",
                        infoBody = "Part of DRAM is reserved for modem, camera ISP, and secure enclave firmware before Android sees the usable total.",
                        rows = listOf(
                            LabSpecEntry("mem_total", "Total", "8.00 GB (Estimated)"),
                            LabSpecEntry("mem_used_row", "Used", "${String.format(Locale.US, "%.2f", ramUsedGb)} GB"),
                            LabSpecEntry("mem_cached_row", "Cached", "1.82 GB"),
                            LabSpecEntry("mem_free_row", "Free", "1.28 GB"),
                            LabSpecEntry("mem_zram_row", "ZRAM", "On · 4.0 GB (lz4 · 3.12:1)"),
                            LabSpecEntry("mem_swap_row", "Swap", "1.42 / 4.00 GB used"),
                            LabSpecEntry("mem_heap_row", "Heap limits", "256 MB normal · 512 MB large"),
                            LabSpecEntry("mem_ram_spec", "RAM spec", "LPDDR5X", isLimitedAffected = true),
                            LabSpecEntry("mem_bw", "RAM type & speed", "LPDDR5X · 8533 MT/s", isLimitedAffected = true),
                            LabSpecEntry("mem_int_storage", "Internal storage", "114.0 / 256.0 GB used (44.5%) · /data")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("mem_page", "Page size", "4 KB · THP madvise"),
                    LabSpecEntry("mem_zram_alg", "zRAM compression", "lz4 (3.12:1 ratio)")
                )
            ),
            LabModuleSpec(
                id = "storage",
                name = "Storage & Mounts",
                group = LabGroup.CORE,
                shape = RubidiumShape.GEM,
                icon = LabModuleIcon.STORAGE,
                heroValue = "142",
                heroUnit = "GB",
                heroSubtitle = "Free of 256 GB UFS 4.0 (Estimated)",
                shortSummary = "256 GB UFS 4.0 · 142 GB free",
                summaryStats = listOf(
                    LabLiveMetric("sto_free", "Free space", "142", "GB", listOf(142f, 142f, 142f, 142f)),
                    LabLiveMetric("sto_io", "Queue depth", "${4 + (tick % 3)}", "req", history(tick, 4f, 2f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("UFS 4.0", "FBE Inline Crypto", "f2fs", "erofs", "Virtual A/B"),
                subTabs = listOf("Storage", "Mounts", "Partitions"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "sto_flash",
                        title = "Flash Controller",
                        subTab = "Storage",
                        rows = listOf(
                            LabSpecEntry("sto_type", "Storage type", "UFS 4.0 · 2-Lane Gear 5 (Estimated)", isLimitedAffected = true),
                            LabSpecEntry("sto_cap", "Capacity variant", "256 GB (Estimated)"),
                            LabSpecEntry("sto_fs", "Userdata filesystem", "f2fs · File-Based Encryption")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("sto_life", "Write endurance", "Nominal (0-10% used)", isLimitedAffected = true),
                    LabSpecEntry("sto_wb", "WriteBooster", "Enabled · Shared buffer")
                )
            ),
            LabModuleSpec(
                id = "thermal",
                name = "Thermal",
                group = LabGroup.CORE,
                shape = RubidiumShape.PILL,
                icon = LabModuleIcon.THERMAL,
                heroValue = String.format(Locale.US, "%.1f", tempC),
                heroUnit = "°C",
                heroSubtitle = "Skin zone · Nominal thermal headroom",
                shortSummary = "${String.format(Locale.US, "%.1f", tempC)}°C skin · Nominal",
                summaryStats = listOf(
                    LabLiveMetric("thm_skin", "Skin sensor", String.format(Locale.US, "%.1f", tempC), "°C", history(tick, 36.4f, 0.8f)),
                    LabLiveMetric("thm_soc", "SoC die", String.format(Locale.US, "%.1f", tempC + 4.3f), "°C", history(tick, 40.7f, 1.4f), isLimitedAffected = true),
                    LabLiveMetric("thm_bat", "Battery pack", String.format(Locale.US, "%.1f", tempC - 3.1f), "°C", history(tick, 33.3f, 0.5f))
                ),
                capabilityChips = listOf("Vapor chamber", "IThermal 2.0", "No throttling"),
                subTabs = listOf("Zones", "Limits"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "thm_zones",
                        title = "Thermal Zones",
                        infoTitle = "Thermal throttling",
                        infoBody = "Android lowers peak boost clocks progressively when skin or battery sensors cross safety thresholds.",
                        subTab = "Zones",
                        rows = listOf(
                            LabSpecEntry("thm_stat", "Thermal status", "THERMAL_STATUS_NONE"),
                            LabSpecEntry("thm_headroom", "10s headroom forecast", "0.94 (Cool)", isLimitedAffected = true),
                            LabSpecEntry("thm_skin_z", "Device shell (front / back / max)", "${String.format(Locale.US, "%.1f", tempC)}°C / ${String.format(Locale.US, "%.1f", tempC - 0.6f)}°C"),
                            LabSpecEntry("thm_hottest", "Hottest zone", "CPU Core 0 (Prime) · cpu-0-0-usr")
                        )
                    ),
                    LabSpecGroupData(
                        id = "thm_limits",
                        title = "Mitigation Thresholds",
                        subTab = "Limits",
                        rows = listOf(
                            LabSpecEntry("thm_light", "Light throttle", "41.0°C skin"),
                            LabSpecEntry("thm_mod", "Moderate throttle", "44.0°C skin")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("thm_driver", "Cooling device", "thermal-hal-2.0 · 17 subsystem groups · 36 zones")
                )
            ),

            // 2. SYSTEM (5)
            LabModuleSpec(
                id = "device_id",
                name = "Device Identity",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.CLOVER_4,
                icon = LabModuleIcon.DEVICE_ID,
                heroValue = "SM7675",
                heroSubtitle = "Mid-range 2026 reference · Verified build",
                shortSummary = "Model, board, serial & IMEI",
                summaryStats = listOf(
                    LabLiveMetric("dev_up", "Uptime", "14h", "28m", listOf(14f, 14f, 14f, 14f))
                ),
                capabilityChips = listOf("Project Treble", "A/B Seamless", "VNDK 35"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "dev_hw_id",
                        title = "Board & Hardware IDs",
                        infoTitle = "Protected identifiers",
                        infoBody = "IMEI and hardware serial numbers are sensitive identifiers masked by default and excluded from reports unless you opt in.",
                        rows = listOf(
                            LabSpecEntry("dev_model", "Model code", "RB-2026-MID"),
                            LabSpecEntry("dev_board", "Board / Platform", "parrot · arm64"),
                            LabSpecEntry("dev_serial", "Hardware serial", "RB9X26048102A", isSensitive = true),
                            LabSpecEntry("dev_imei1", "IMEI 1", "358912094418271", isSensitive = true),
                            LabSpecEntry("dev_imei2", "IMEI 2", "358912094418289", isSensitive = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("dev_bl", "Bootloader", "RB26.01.004-signed"),
                    LabSpecEntry("dev_treble", "Treble / A-B", "Full VNDK · Virtual A/B")
                )
            ),
            LabModuleSpec(
                id = "os_build",
                name = "System",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.SUNNY,
                icon = LabModuleIcon.OS_BUILD,
                heroValue = "Android 16 · API 36",
                heroUnit = null,
                heroSubtitle = "Rubidium UI 7.0 · Baklava",
                shortSummary = "Android 16 · API 36 · Rubidium UI 7.0",
                summaryStats = listOf(
                    LabLiveMetric("os_api", "Android API", "36", "Baklava", listOf(36f, 36f, 36f, 36f))
                ),
                capabilityChips = listOf("SELinux Enforcing", "GKI 2.0", "Treble", "A/B Seamless"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "os_kernel",
                        title = "Software & Kernel",
                        rows = listOf(
                            LabSpecEntry("os_model", "Brand & model", "Rubidium Reference R4 (parrot)"),
                            LabSpecEntry("os_kver", "Kernel version", "6.6.58-android16-4-g8b12d4a"),
                            LabSpecEntry("os_art", "Java VM", "ART 2.1.0 (64-bit · Zygote64)"),
                            LabSpecEntry("os_selinux", "SELinux mode", "Enforcing"),
                            LabSpecEntry("os_patch", "Security patch", "2026-03-05"),
                            LabSpecEntry("os_baseband", "Baseband version", "MPSS.DE.3.1-00912-SM7675_GEN_PACK"),
                            LabSpecEntry("os_gps_fw", "GPS firmware version", "QTI GNSS 12.4.18", isLimitedAffected = true),
                            LabSpecEntry("os_features", "Device features (27)", "Hardware · Software · Camera · Sensors · Other"),
                            LabSpecEntry("os_root", "Root status", "Not detected (heuristic)"),
                            LabSpecEntry("os_bootloader", "Bootloader state", "Locked (AVB Green)", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("os_bionic", "Play system update", "2026-02-01 (Mainline)"),
                    LabSpecEntry("os_page", "A/B seamless updates", "Virtual A/B · Slot _a active")
                )
            ),
            LabModuleSpec(
                id = "drm",
                name = "Codecs & DRM",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.FLOWER,
                icon = LabModuleIcon.DRM,
                heroValue = "L1",
                heroUnit = "Widevine",
                heroSubtitle = "HDCP 2.3 · AV1 & HEVC hardware codecs · Spatial audio",
                shortSummary = "Widevine L1 · AV1 hardware · Spatial",
                summaryStats = listOf(
                    LabLiveMetric("drm_lvl", "Widevine", "L1", "HDCP 2.3", listOf(1f, 1f, 1f, 1f))
                ),
                capabilityChips = listOf("Widevine L1", "AV1 HW", "HEVC 10-bit", "VP9 Profile 2", "Spatial Audio"),
                subTabs = listOf("Video", "Audio", "DRM", "Audio devices"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "drm_codec_list",
                        title = "Hardware Video Codecs",
                        subTab = "Video",
                        rows = listOf(
                            LabSpecEntry("cod_av1", "AV1 decoder", "c2.qti.av1.decoder · 4K60"),
                            LabSpecEntry("cod_hevc", "HEVC (H.265)", "c2.qti.hevc.decoder · Main10 4K60"),
                            LabSpecEntry("cod_avc", "H.264 AVC", "c2.qti.avc.decoder / encoder")
                        )
                    ),
                    LabSpecGroupData(
                        id = "drm_audio_list",
                        title = "Audio Codecs",
                        subTab = "Audio",
                        rows = listOf(
                            LabSpecEntry("cod_aac", "AAC-LC / HE-AAC", "c2.android.aac.decoder / encoder"),
                            LabSpecEntry("cod_opus", "Opus", "c2.android.opus.decoder · 48 kHz")
                        )
                    ),
                    LabSpecGroupData(
                        id = "drm_cdm",
                        title = "Content Decryption",
                        infoTitle = "Widevine security levels",
                        infoBody = "L1 performs key decryption and video decoding inside the Trusted Execution Environment (TEE) so HD & 4K streams play cleanly.",
                        subTab = "DRM",
                        rows = listOf(
                            LabSpecEntry("drm_wv_sec", "Widevine CDM security level", "L1 (Hardware TEE)"),
                            LabSpecEntry("drm_wv_ver", "Widevine version", "19.0.0 · Multi-session"),
                            LabSpecEntry("drm_hdcp", "Max HDCP level", "HDCP 2.3", isLimitedAffected = true),
                            LabSpecEntry("drm_clearkey", "ClearKey CDM", "v1.4 supported")
                        )
                    ),
                    LabSpecGroupData(
                        id = "drm_aud_dev",
                        title = "Audio Output Routing",
                        subTab = "Audio devices",
                        rows = listOf(
                            LabSpecEntry("aud_out_spk", "Built-in speaker", "Stereo smart-PA · 48 kHz"),
                            LabSpecEntry("aud_out_spat", "Spatializer", "Supported · Head tracking ready")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("drm_sysid", "Widevine System ID", "24891"),
                    LabSpecEntry("drm_crypto", "MediaCrypto secure buffers", "16 concurrent")
                )
            ),
            LabModuleSpec(
                id = "components",
                name = "Components",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.BURST,
                icon = LabModuleIcon.COMPONENTS,
                heroValue = "Detected 11 of 14",
                heroUnit = null,
                heroSubtitle = "Hardware blocks · 2 need root · 1 not detected",
                shortSummary = "Detected 11 of 14 · I2C & SPI buses",
                summaryStats = listOf(
                    LabLiveMetric("cmp_det", "Detected blocks", "11", "of 14", listOf(11f, 11f, 11f, 11f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("Goodix Touch", "Bosch BMI323", "WCN7851", "I2C / SPI"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "cmp_board",
                        title = "Detected Hardware Blocks",
                        infoTitle = "Sysfs & root probing",
                        infoBody = "Android isolates /sys and I2C/SPI kernel nodes from standard apps. Blocks without public HAL exposure are tagged Needs root.",
                        rows = listOf(
                            LabSpecEntry("cmp_touch", "Touchscreen driver", "Goodix GT9916S · goodix_brl (240 Hz)", isLimitedAffected = true),
                            LabSpecEntry("cmp_accel", "Accelerometer", "Bosch BMI323 · bmi323_spi"),
                            LabSpecEntry("cmp_als_prox", "Ambient light and proximity", "AMS TCS3701 · tcs3701_i2c"),
                            LabSpecEntry("cmp_mag", "Magnetometer", "AKM AK09918C · ak0991x_i2c"),
                            LabSpecEntry("cmp_gyro", "Gyroscope", "Bosch BMI323 Gyro · bmi323_spi"),
                            LabSpecEntry("cmp_chg", "Charger IC", "Needs root", isLimitedAffected = true),
                            LabSpecEntry("cmp_pmic", "PMIC drivers", "Needs root", isLimitedAffected = true),
                            LabSpecEntry("cmp_amp", "Audio amplifier", "NXP TFA9874 Smart-PA · tfa98xx", isLimitedAffected = true),
                            LabSpecEntry("cmp_fp", "Fingerprint sensor", "Goodix Optical FOD · goodix_fp", isLimitedAffected = true),
                            LabSpecEntry("cmp_wifi", "Wi-Fi chipset", "Qualcomm WCN7851 FastConnect 7800"),
                            LabSpecEntry("cmp_snd", "Sound card", "Qualcomm WCD9385 · snd_soc_wcd938x", isLimitedAffected = true),
                            LabSpecEntry("cmp_ram", "RAM capacity and type", "8 GB Micron LPDDR5X @ 8533 MT/s", isLimitedAffected = true),
                            LabSpecEntry("cmp_flash", "Flash storage type", "256 GB SK hynix UFS 4.0", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("cmp_bus", "I2C / SPI buses", "6 controllers enumerated", isLimitedAffected = true)
                )
            ),
            LabModuleSpec(
                id = "security",
                name = "Security & TEE",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.GEM,
                icon = LabModuleIcon.SECURITY,
                heroValue = "StrongBox",
                heroSubtitle = "Hardware KeyMint 3.0 · Verified Boot Green",
                shortSummary = "StrongBox · Verified Boot",
                summaryStats = listOf(
                    LabLiveMetric("sec_km", "KeyMint", "3.0", "TEE + StrongBox", listOf(3f, 3f, 3f, 3f))
                ),
                capabilityChips = listOf("Verified Boot", "StrongBox", "FBE AES-256", "KeyMint 3.0"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "sec_trust",
                        title = "Hardware Trust Root",
                        rows = listOf(
                            LabSpecEntry("sec_avb", "Verified Boot state", "Green · Bootloader locked"),
                            LabSpecEntry("sec_tee", "Trusted environment", "QTEE · KeyMint 3.0"),
                            LabSpecEntry("sec_sb", "StrongBox Keystore", "Discrete Secure Element", isLimitedAffected = true),
                            LabSpecEntry("sec_bio", "Biometric Class", "Class 3 (Strong) Under-display")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("sec_attest", "Remote Key Provisioning", "RKP v3 active"),
                    LabSpecEntry("sec_gate", "Gatekeeper HAL", "v1.0 TEE backed")
                )
            ),
            LabModuleSpec(
                id = "camera",
                name = "Cameras",
                group = LabGroup.SYSTEM,
                shape = RubidiumShape.SOFT_BURST,
                icon = LabModuleIcon.CAMERA,
                heroValue = "3 cameras",
                heroUnit = null,
                heroSubtitle = "50 MP OIS main · 12 MP ultra-wide · 8 MP tele · 32 MP front",
                shortSummary = "3 logical IDs · 50 MP OIS + 32 MP",
                summaryStats = listOf(
                    LabLiveMetric("cam_res_mp", "Resolution", "50.3", "MP", listOf(50.3f, 50.3f, 50.3f)),
                    LabLiveMetric("cam_ap", "Aperture", "f/1.88", "", listOf(1.88f, 1.88f, 1.88f)),
                    LabLiveMetric("cam_fl", "Focal length", "24", "mm eq", listOf(24f, 24f, 24f))
                ),
                capabilityChips = listOf("Camera2 LEVEL_3", "RAW DNG", "OIS", "Ultra HDR", "4K60"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "cam_rear",
                        title = "Back main (Camera 0)",
                        rows = listOf(
                            LabSpecEntry("cam_sensors", "Supported sensors (4)", "Sony IMX890 · Sony IMX355 · Samsung S5K3K1 · OmniVision OV32D"),
                            LabSpecEntry("cam_res", "Max resolution", "50.3 MP (8192 × 6144) · Default 12.6 MP"),
                            LabSpecEntry("cam_ap", "Aperture & focal length", "f/1.88 · 5.58 mm (24 mm eq)"),
                            LabSpecEntry("cam_cfa", "Color filter array pattern", "RGGB (Quad-Bayer)"),
                            LabSpecEntry("cam_lvl", "Camera2 hardware level", "LEVEL_3"),
                            LabSpecEntry("cam_raw", "RAW / Ultra HDR", "10-bit RAW DNG · Ultra HDR", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("cam_ext", "Multi-camera sync", "Logical ID 0 · Physical 0, 2, 3"),
                    LabSpecEntry("cam_front", "Front sensor", "32 MP f/2.2 · Fixed focus")
                )
            ),

            // 3. CONNECTIVITY (5)
            LabModuleSpec(
                id = "wifi",
                name = "Wi-Fi",
                group = LabGroup.CONNECTIVITY,
                shape = RubidiumShape.CLOVER_4,
                icon = LabModuleIcon.WIFI,
                heroValue = "$wifiMbps",
                heroUnit = "Mbps",
                heroSubtitle = "Wi-Fi 6E · 6 GHz 160 MHz · RSSI -54 dBm",
                shortSummary = "Wi-Fi 6E · $wifiMbps Mbps",
                summaryStats = listOf(
                    LabLiveMetric("wifi_link", "Link speed", "$wifiMbps", "Mbps", history(tick, 840f, 55f)),
                    LabLiveMetric("wifi_rssi", "Signal", "-54", "dBm", history(tick, -54f, 4f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("802.11ax (Wi-Fi 6E)", "6 GHz", "MU-MIMO 2x2", "WPA3"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "wifi_assoc",
                        title = "Active Association",
                        infoTitle = "Wi-Fi privacy identifiers",
                        infoBody = "Network SSID and interface MAC address are masked by default and excluded from shared reports unless enabled.",
                        rows = listOf(
                            LabSpecEntry("wifi_std", "Standard", "Wi-Fi 6E (802.11ax)"),
                            LabSpecEntry("wifi_band", "Channel width", "160 MHz · Channel 37 (6 GHz)"),
                            LabSpecEntry("wifi_ssid", "Current SSID", "StudioLab-6E", isSensitive = true, isLimitedAffected = true),
                            LabSpecEntry("wifi_bssid", "BSSID", "A4:2B:8C:19:4E:7D", isSensitive = true, isLimitedAffected = true),
                            LabSpecEntry("wifi_ip", "IP address", "192.168.1.48", isSensitive = true),
                            LabSpecEntry("wifi_mac", "Interface MAC", "02:8A:4C:91:F3:20", isSensitive = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("wifi_rtt", "802.11mc RTT ranging", "Supported"),
                    LabSpecEntry("wifi_p2p", "Wi-Fi Direct / Aware", "NAN & P2P concurrent")
                )
            ),
            LabModuleSpec(
                id = "cellular",
                name = "Network & SIM",
                group = LabGroup.CONNECTIVITY,
                shape = RubidiumShape.PENTAGON,
                icon = LabModuleIcon.CELLULAR,
                heroValue = "$cellDbm",
                heroUnit = "dBm",
                heroSubtitle = "5G NR NSA · Dual SIM + eSIM · NFC · Satellite",
                shortSummary = "5G NSA · $cellDbm dBm · Dual SIM + eSIM",
                subTabs = listOf("Mobile", "SIM", "NFC & UWB", "Satellite"),
                summaryStats = listOf(
                    LabLiveMetric("cell_sig", "5G RSRP", "$cellDbm", "dBm", history(tick, -91f, 5f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("5G NR SA/NSA", "Sub-6 GHz", "VoNR", "Dual eSIM"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "cell_radio",
                        title = "Modem & Radio",
                        subTab = "Mobile",
                        rows = listOf(
                            LabSpecEntry("cell_band", "Active band", "n78 (3500 MHz) + B66 LTE anchor"),
                            LabSpecEntry("cell_sim", "SIM capability", "Nano-SIM + MEP eSIM"),
                            LabSpecEntry("cell_iccid", "ICCID", "89014103211118510720", isSensitive = true, isLimitedAffected = true),
                            LabSpecEntry("cell_phone", "Phone number", "+1 (415) 555-0194", isSensitive = true, isLimitedAffected = true),
                            LabSpecEntry("cell_imei", "Slot 1 IMEI", "358912094418271", isSensitive = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("cell_ca", "Carrier Aggregation", "4CA DL · 2CA UL"),
                    LabSpecEntry("cell_base", "Baseband", "MPSS.DE.3.1-00912")
                )
            ),
            LabModuleSpec(
                id = "bluetooth",
                name = "Bluetooth",
                group = LabGroup.CONNECTIVITY,
                shape = RubidiumShape.COOKIE_9,
                icon = LabModuleIcon.BLUETOOTH,
                heroValue = "On · 5.4",
                heroUnit = null,
                heroSubtitle = "Bluetooth 5.4 Dual-Mode · LE Audio & Auracast",
                shortSummary = "On · BT 5.4 · 2 connected",
                summaryStats = listOf(
                    LabLiveMetric("bt_ver", "Host stack", "5.4", "Dual-mode", listOf(5.4f, 5.4f, 5.4f, 5.4f))
                ),
                capabilityChips = listOf("A2DP", "HFP", "HID", "AVRCP", "GATT", "PAN", "LE Audio"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "bt_ctrl",
                        title = "Controller & Codecs",
                        rows = listOf(
                            LabSpecEntry("bt_addr", "Local BT MAC", "Hidden by Android"),
                            LabSpecEntry("bt_phy", "2M & Coded PHY", "Supported", isLimitedAffected = true),
                            LabSpecEntry("bt_codecs", "A2DP / LE codecs", "SBC, AAC, LDAC, aptX Adaptive, LC3")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("bt_off", "Hardware offload", "Active (A2DP + LE ISO)")
                )
            ),
            LabModuleSpec(
                id = "nfc_uwb",
                name = "NFC & UWB",
                group = LabGroup.CONNECTIVITY,
                shape = RubidiumShape.SUNNY,
                icon = LabModuleIcon.NFC_UWB,
                heroValue = "HCE",
                heroSubtitle = "NFC Type A/B/F · UWB Not present",
                shortSummary = "NFC Type A/B · HCE ready",
                summaryStats = listOf(
                    LabLiveMetric("nfc_state", "NFC stack", "Active", "Polling", listOf(1f, 1f, 1f, 1f))
                ),
                capabilityChips = listOf("NFC-A", "NFC-B", "FeliCa", "HCE"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "nfc_hw",
                        title = "Near-Field Hardware",
                        rows = listOf(
                            LabSpecEntry("nfc_ctrl", "NFC controller", "NXP SN220 · Host Card Emulation"),
                            LabSpecEntry("nfc_sec", "Secure NFC", "Screen-off payment gate enabled"),
                            LabSpecEntry("uwb_hw", "Ultra-Wideband (UWB)", "Not on this device", isUnsupportedRow = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("nfc_apdu", "Extended length APDU", "Supported (65535 bytes)")
                )
            ),
            LabModuleSpec(
                id = "gnss",
                name = "Location (GPS/GNSS)",
                group = LabGroup.CONNECTIVITY,
                shape = RubidiumShape.BURST,
                icon = LabModuleIcon.GNSS,
                heroValue = "$satsInUse / 34",
                heroUnit = "sats",
                heroSubtitle = "3D Multi-band Fix · L1+L5 · 1.4 m CEP",
                shortSummary = "3D Fix · $satsInUse / 34 satellites",
                summaryStats = listOf(
                    LabLiveMetric("gnss_sats", "Locked sats", "$satsInUse", "in fix", history(tick, 18f, 2.5f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("GPS L1+L5", "Galileo E1+E5a", "BeiDou", "QZSS"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "gnss_rx",
                        title = "Receiver Capabilities",
                        rows = listOf(
                            LabSpecEntry("gnss_dual", "Dual-frequency", "L1 + L5 concurrent", isLimitedAffected = true),
                            LabSpecEntry("gnss_raw", "Raw GNSS measurements", "Carrier phase & pseudorange"),
                            LabSpecEntry("gnss_nav", "Constellations", "GPS, Galileo, GLONASS, BeiDou, QZSS, NavIC, SBAS"),
                            LabSpecEntry("gnss_coords", "Coordinates", "37.7749° N, 122.4194° W", isSensitive = true, isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("gnss_hal", "GNSS HAL", "android.hardware.gnss-V3")
                )
            ),

            // 4. INPUTS & TESTS (4)
            LabModuleSpec(
                id = "display",
                name = "Display",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.GEM,
                icon = LabModuleIcon.DISPLAY,
                heroValue = "120",
                heroUnit = "Hz",
                heroSubtitle = "2392 × 1080",
                shortSummary = "$fpsLive Hz · 2392 × 1080 · DCI-P3",
                summaryStats = listOf(
                    LabLiveMetric("disp_hz", "Refresh rate", "$fpsLive", "Hz", listOf(120f, 120f, 60f, 120f, fpsLive.toFloat())),
                    LabLiveMetric("disp_nit", "Peak HDR", "1800", "nits", listOf(1800f, 1800f, 1800f))
                ),
                capabilityChips = listOf("sRGB", "DCI-P3", "Wide Color", "HDR10+", "Dolby Vision"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "disp_panel",
                        title = "Resolution & Refresh Rate",
                        infoTitle = "Refresh rate & panel",
                        infoBody = "LTPO backplanes dynamically drop refresh rate down to 1 Hz on still content and ramp smoothly to 120 Hz during touch scroll.",
                        rows = listOf(
                            LabSpecEntry("disp_res", "Resolution", "2392 × 1080 px (FHD+)"),
                            LabSpecEntry("disp_aspect", "Aspect ratio", "19.93 : 9"),
                            LabSpecEntry("disp_diag", "Diagonal", "6.49 in (164.8 mm)"),
                            LabSpecEntry("disp_dims", "Physical dimensions", "67.5 × 150.2 mm"),
                            LabSpecEntry("disp_dpi", "Density", "405 dpi · xxhdpi (403.4 × 405.8 dpi · 405 ppi)"),
                            LabSpecEntry("disp_rr", "Refresh rate", "120 Hz · Adaptive VRR (1–120 Hz)", infoExplanation = "Hardware VRR modes exposed via Display.Mode."),
                            LabSpecEntry("disp_panel_type", "Panel type", "AMOLED (estimated)", isLimitedAffected = true),
                            LabSpecEntry("disp_hdr", "HDR", "HDR10, HDR10+, HLG, Dolby Vision"),
                            LabSpecEntry("disp_edid", "EDID model", "SDC-S6E3FC3-FHD120 · Week 42, 2025", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("disp_wide", "Wide color gamut", "Supported · DCI-P3 (Wide Color)"),
                    LabSpecEntry("disp_lum", "HDR luminance", "Max 1800 · Avg 1100 · Min 2.0 nits (Estimated)")
                )
            ),
            LabModuleSpec(
                id = "sensors",
                name = "Sensors",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.FLOWER,
                icon = LabModuleIcon.SENSORS,
                heroValue = "15",
                heroUnit = "active",
                heroSubtitle = "Motion · Position · Environment · 400 Hz IMU",
                shortSummary = "15 active · ${(396 + waveA * 6f).roundToInt()} Hz IMU",
                summaryStats = listOf(
                    LabLiveMetric("sen_cnt", "Active sensors", "15", "of 16", listOf(15f, 15f, 15f, 15f)),
                    LabLiveMetric("sen_hz", "IMU sample rate", "${(396 + waveA * 6f).roundToInt()}", "Hz", history(tick, 400f, 8f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("6-axis IMU", "Magnetometer", "Barometer", "Step counter", "Proximity"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "sen_list",
                        title = "Sensor Array",
                        infoTitle = "Direct-channel & wake sensors",
                        infoBody = "Batching hardware FIFO buffers let low-power step and motion detectors run without waking the main CPU cluster.",
                        rows = listOf(
                            LabSpecEntry("sen_acc", "Accelerometer", "Bosch BMI323 · ±16g · 0.13 mA"),
                            LabSpecEntry("sen_gyr", "Gyroscope", "Bosch BMI323 · ±2000 dps"),
                            LabSpecEntry("sen_mag", "Magnetometer", "AKM AK09918C · 16-bit"),
                            LabSpecEntry("sen_baro", "Barometer", "Bosch BMP581 · 0.08 hPa", isLimitedAffected = true)
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("sen_fifo", "Max batch FIFO", "3000 events · Hardware wake")
                )
            ),
            LabModuleSpec(
                id = "input",
                name = "Input",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.COOKIE_9,
                icon = LabModuleIcon.INPUT,
                heroValue = "10-pt",
                heroUnit = "touch",
                heroSubtitle = "Touch lab · Hardware keys · 6 input devices",
                shortSummary = "10-point digitizer · Keys · 6 input devices",
                summaryStats = listOf(
                    LabLiveMetric("inp_pts", "Multi-touch", "10", "pointers", listOf(10f, 10f, 10f, 10f)),
                    LabLiveMetric("inp_lat", "Touch latency", "14.2", "ms", listOf(14.0f, 14.4f, 14.1f, 14.2f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("Touchscreen", "Keyboard", "Mouse", "Gamepad", "Stylus", "X-axis LRA"),
                subTabs = listOf("Touch", "Keys", "Devices"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "inp_touch",
                        title = "Digitizer & Latency",
                        subTab = "Touch",
                        rows = listOf(
                            LabSpecEntry("inp_scan", "Touch digitizer", "Goodix GT9916S · 240 Hz scan"),
                            LabSpecEntry("inp_latency", "Touch latency", "~14.2 ms (Estimated)", isLimitedAffected = true)
                        )
                    ),
                    LabSpecGroupData(
                        id = "inp_keys",
                        title = "Hardware Keys",
                        subTab = "Keys",
                        rows = listOf(
                            LabSpecEntry("inp_vol", "Capturable keys", "Volume Up, Volume Down, Media keys"),
                            LabSpecEntry("inp_pwr", "Power key", "Intercepted by Android (cannot be captured)")
                        )
                    ),
                    LabSpecGroupData(
                        id = "inp_dev",
                        title = "Devices & Haptics",
                        subTab = "Devices",
                        rows = listOf(
                            LabSpecEntry("inp_ext", "External peripherals", "4 profiles · 2 active over Bluetooth HID"),
                            LabSpecEntry("inp_hap", "Haptics actuator", "0809 X-axis LRA · Amplitude control")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("inp_pwle", "Haptics waveform engine", "PWLE v2 · 7 hardware primitives")
                )
            ),
            LabModuleSpec(
                id = "tests",
                name = "Hardware tests",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.SUNNY,
                icon = LabModuleIcon.TESTS,
                heroValue = "44",
                heroUnit = "checks",
                heroSubtitle = "Interactive diagnostic suite · Saved locally",
                shortSummary = "44 guided checks · Screen, audio, sensors, controls, connectivity & performance",
                summaryStats = listOf(
                    LabLiveMetric("tst_cnt", "Diagnostic suite", "44", "tests", listOf(44f, 44f, 44f, 44f))
                ),
                capabilityChips = listOf("Screen", "Sound and feel", "Sensors", "Controls", "Connections", "Performance"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "tst_suite",
                        title = "Diagnostic Groups",
                        rows = listOf(
                            LabSpecEntry("tst_vis", "Screen", "LCD color, Multi-touch, Touch drawing, Pressure & size, Panel type, Patterns, Burn-in"),
                            LabSpecEntry("tst_aud", "Sound and feel", "Speaker, Mic, Vibration, Flashlight, Headset jack/audio/mic, Mics array, Loopback, Ringer switch"),
                            LabSpecEntry("tst_sns", "Sensors", "Accelerometer, Gyro, Mag, Proximity, Light, Barometer, Step counter, Temp, Humidity"),
                            LabSpecEntry("tst_ctrl", "Controls & Connections", "Buttons + Power, Fingerprint, Face unlock, Programmable keys, Charger, USB, Camera, Wi-Fi, BT, GPS, Cellular, Call, NFC, Wireless"),
                            LabSpecEntry("tst_perf", "Performance", "CPU benchmark, RAM test, Storage speed test, 5-minute stress test")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("tst_store", "Result persistence", "Local DataStore · Last 5 run history · Re-test failed")
                )
            ),
            LabModuleSpec(
                id = "audio",
                name = "Audio & Mics",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.SOFT_BURST,
                icon = LabModuleIcon.AUDIO,
                heroValue = "48",
                heroUnit = "kHz",
                heroSubtitle = "Dual stereo · 3 MEMS mics · Spatial head-track",
                shortSummary = "Stereo · 48 kHz spatial",
                summaryStats = listOf(
                    LabLiveMetric("aud_lat", "Roundtrip latency", "18", "ms", listOf(18f, 19f, 18f, 18f), isLimitedAffected = true)
                ),
                capabilityChips = listOf("AAudio MMAP", "Low Latency", "Spatial Audio", "3 Mics"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "aud_io",
                        title = "Input & Output Paths",
                        rows = listOf(
                            LabSpecEntry("aud_spk", "Speakers", "Dual smart-PA stereo"),
                            LabSpecEntry("aud_dac", "USB-C / Internal DAC", "32-bit / 384 kHz PCM"),
                            LabSpecEntry("aud_mics", "Microphones", "3× High-SNR MEMS array")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("aud_frames", "Native burst size", "192 frames @ 48 kHz")
                )
            ),
            LabModuleSpec(
                id = "haptics_usb",
                name = "USB",
                group = LabGroup.INPUTS_AND_TESTS,
                shape = RubidiumShape.PILL,
                icon = LabModuleIcon.HAPTICS_USB,
                heroValue = "USB 3.2",
                heroSubtitle = "Charging · OTG Host · PD 27 W · X-axis LRA",
                shortSummary = "USB 3.2 Gen 1 · 3 peripherals",
                summaryStats = listOf(
                    LabLiveMetric("hap_bw", "Port link", "5.0", "Gbps", listOf(5f, 5f, 5f, 5f))
                ),
                capabilityChips = listOf("Charging", "MTP", "PTP", "MIDI", "Tethering", "OTG Host"),
                specGroups = listOf(
                    LabSpecGroupData(
                        id = "hap_hw",
                        title = "Type-C & Actuator",
                        rows = listOf(
                            LabSpecEntry("usb_spec", "USB-C port", "USB 3.2 Gen 1 · PD 3.0 PPS 27W", isLimitedAffected = true),
                            LabSpecEntry("usb_serial", "USB peripheral serial", "RB-DAC-948201", isSensitive = true, isLimitedAffected = true),
                            LabSpecEntry("hap_lra", "Haptic actuator", "0809 X-axis LRA · 175 Hz resonant"),
                            LabSpecEntry("hap_comp", "VibrationEffect", "Envelope & Composition primitives")
                        )
                    )
                ),
                advancedSpecs = listOf(
                    LabSpecEntry("usb_alt", "DisplayPort Alt Mode", "1.4 up to 4K60 over USB-C")
                )
            )
        )

        return raw.map { mod ->
            val effectiveAvail = resolveAvailability(mod.id, simulatedAvailability)
            val patchedSummary = when (effectiveAvail) {
                is LabAvailability.Unsupported -> "Not on this device"
                is LabAvailability.NeedsPermission -> "Needs ${effectiveAvail.permissionType} · ${mod.shortSummary}"
                is LabAvailability.Limited -> "Limited · ${mod.shortSummary}"
                LabAvailability.Available -> mod.shortSummary
            }
            mod.copy(
                availability = effectiveAvail,
                shortSummary = patchedSummary,
                isPinned = mod.id in pinnedIds
            )
        }
    }

    internal fun resolveAvailability(
        moduleId: String,
        sim: SimulatedAvailability
    ): LabAvailability = when (sim) {
        SimulatedAvailability.AVAILABLE -> LabAvailability.Available
        SimulatedAvailability.NEEDS_PERMISSION -> when (moduleId) {
            "wifi" -> LabAvailability.NeedsPermission(
                permissionType = "Location / Nearby Wi-Fi",
                reason = "Android requires runtime location or nearby-device access to inspect current SSID and BSSID.",
                worksWithoutIt = "Wi-Fi standard, channel width, and link capability details stay visible."
            )
            "cellular" -> LabAvailability.NeedsPermission(
                permissionType = "Phone state",
                reason = "Reading live cell tower band, RSRP, and dual-SIM slot status requires Read Phone State.",
                worksWithoutIt = "Modem baseband and 5G band capabilities stay readable."
            )
            "bluetooth" -> LabAvailability.NeedsPermission(
                permissionType = "Bluetooth Connect",
                reason = "Android 12+ gates paired codec negotiation and LE Audio state behind Bluetooth Connect.",
                worksWithoutIt = "Controller version (BT 5.4) and supported codec list remain available."
            )
            else -> LabAvailability.NeedsPermission(
                permissionType = "Hardware Telemetry",
                reason = "Full live telemetry for this module requires extended diagnostic permission.",
                worksWithoutIt = "Static hardware specs and device capabilities remain available below."
            )
        }
        SimulatedAvailability.LIMITED -> LabAvailability.Limited(
            reason = "Restricted telemetry counters return estimated placeholders on this build.",
            explanation = "OEM vendor HALs or Android privacy sandboxes mask certain real-time hardware registers while keeping static architecture details accessible."
        )
        SimulatedAvailability.UNSUPPORTED -> LabAvailability.Unsupported
    }

    private fun history(tick: Long, base: Float, amp: Float): List<Float> =
        (0..9).map { offset ->
            val t = (tick - (9 - offset)).coerceAtLeast(0L)
            (base + sin(t * 0.65f).toFloat() * amp).coerceAtLeast(0.1f)
        }
}
