package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.Camera2SupportLevel
import com.shabab.rubidium.data.model.CameraLensSpec
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuClusterTelemetry
import com.shabab.rubidium.data.model.CpuClusterTimeInState
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.model.CpuFrequencyStateEntry
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.GpuTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.SocTopologyCluster
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalThrottleEvent
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.ThermalZoneReading
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal object FakeLabTelemetryCatalog {

    private val primeFreqSteps = listOf(691, 998, 1286, 1574, 1881, 2150, 2400, 2630)
    private val perfFreqSteps = listOf(691, 998, 1286, 1574, 1881, 2150, 2400)
    private val effFreqSteps = listOf(403, 614, 844, 1075, 1344, 1555, 1804)

    fun buildSoc(
        tick: Long,
        availability: LabAvailability,
        governors: Map<CpuClusterKind, String>
    ): SocTelemetry {
        val primeGov = governors[CpuClusterKind.PRIME] ?: "walt"
        val perfGov = governors[CpuClusterKind.PERFORMANCE] ?: "schedutil"
        val effGov = governors[CpuClusterKind.EFFICIENCY] ?: "schedutil"

        val primeCores = listOf(
            buildCore(0, CpuClusterKind.PRIME, 691, 2630, primeFreqSteps, primeGov, tick, baseFrac = 0.62f, phase = 0.1f)
        )
        val perfCores = (1..3).map { idx ->
            buildCore(idx, CpuClusterKind.PERFORMANCE, 691, 2400, perfFreqSteps, perfGov, tick, baseFrac = 0.50f, phase = idx * 0.7f)
        }
        val effCores = (4..7).map { idx ->
            buildCore(idx, CpuClusterKind.EFFICIENCY, 403, 1804, effFreqSteps, effGov, tick, baseFrac = 0.36f, phase = idx * 0.5f)
        }

        val clusters = listOf(
            CpuClusterTelemetry(
                kind = CpuClusterKind.PRIME,
                title = "1× Prime · Cortex-A720",
                cacheLabel = "512 KB L2",
                availableGovernors = listOf("walt", "schedutil", "performance", "powersave", "conservative"),
                activeGovernor = primeGov,
                cores = primeCores
            ),
            CpuClusterTelemetry(
                kind = CpuClusterKind.PERFORMANCE,
                title = "3× Performance · Cortex-A720",
                cacheLabel = "256 KB L2",
                availableGovernors = listOf("walt", "schedutil", "performance", "powersave", "conservative"),
                activeGovernor = perfGov,
                cores = perfCores
            ),
            CpuClusterTelemetry(
                kind = CpuClusterKind.EFFICIENCY,
                title = "4× Efficiency · Cortex-A520",
                cacheLabel = "128 KB L2",
                availableGovernors = listOf("schedutil", "walt", "powersave", "conservative"),
                activeGovernor = effGov,
                cores = effCores
            )
        )

        val gpuWave = sin(tick * 0.42f + 0.6f).toFloat()
        val gpuFreq = (520 + (gpuWave * 110f).roundToInt()).coerceIn(305, 810)
        val gpuLoad = (31f + gpuWave * 15f).coerceIn(8f, 88f)

        return SocTelemetry(
            availability = availability,
            chipsetName = "Snapdragon 7 Gen 4 (SM7675)",
            socCode = "SM7675 · Kryo 64-bit",
            architecturePill = "ARMv9",
            totalCores = 8,
            maxFrequencyLabel = "2.63 GHz",
            processNode = "4 nm FinFET",
            abiSummary = "arm64-v8a",
            clusters = clusters,
            instructionSets = listOf(
                "NEON", "AES", "SHA1", "SHA2", "CRC32",
                "ASIMD", "FP16", "DOTPROD", "SVE", "SVE2", "I8MM", "BF16"
            ),
            bogomips = "38.40",
            cpuFamily = "ARMv9.2-A DynamIQ (1+3+4)",
            hardwareString = "Qualcomm Technologies, Inc SM7675",
            gpu = GpuTelemetry(
                renderer = "Adreno (TM) 732",
                vendor = "Qualcomm",
                openGlEsVersion = "OpenGL ES 3.2 V@0762.0",
                openGlDriverBuildAndDate = "V@0762.0 (GIT@4c8a91e, 2026-01-18)",
                vulkanVersion = "1.3.284",
                vulkanFeatureFlags = listOf(
                    "samplerAnisotropy",
                    "multiDrawIndirect",
                    "geometryShader",
                    "tessellationShader",
                    "shaderInt16",
                    "shaderFloat16",
                    "rayQuery",
                    "dynamicRendering",
                    "maintenance4"
                ),
                currentFreqMhz = gpuFreq,
                maxFreqMhz = 810,
                loadPercent = gpuLoad,
                freqAndLoadLimited = true,
                extensions = listOf(
                    "VK_KHR_swapchain",
                    "VK_KHR_dynamic_rendering",
                    "VK_KHR_synchronization2",
                    "VK_KHR_timeline_semaphore",
                    "VK_KHR_maintenance4",
                    "VK_KHR_ray_query",
                    "VK_KHR_acceleration_structure",
                    "VK_KHR_buffer_device_address",
                    "VK_EXT_mesh_shader",
                    "VK_EXT_descriptor_indexing",
                    "VK_EXT_scalar_block_layout",
                    "VK_QCOM_render_pass_shader_resolve",
                    "VK_QCOM_fragment_density_map_offset",
                    "GL_OES_EGL_image_external",
                    "GL_OES_vertex_array_object",
                    "GL_EXT_texture_filter_anisotropic",
                    "GL_EXT_color_buffer_float",
                    "GL_EXT_multisampled_render_to_texture",
                    "GL_KHR_texture_compression_astc_hdr",
                    "GL_QCOM_tiled_rendering"
                )
            ),
            cpuFlags = listOf(
                "fp", "asimd", "evtstrm", "aes", "pmull", "sha1", "sha2",
                "crc32", "atomics", "fphp", "asimdhp", "cpuid", "asimdrdm",
                "jscvt", "fcma", "lrcpc", "dcpop", "sha3", "sm3", "sm4",
                "asimddp", "sve", "sve2", "bf16", "i8mm"
            ),
            abiList = listOf("arm64-v8a (Primary 64-bit)", "64-bit userspace only"),
            topologyClusters = listOf(
                SocTopologyCluster(
                    kind = CpuClusterKind.PRIME,
                    title = "1× Prime A720",
                    coreCount = 1,
                    maxClockLabel = "2.63 GHz",
                    l2CacheLabel = "512 KB L2"
                ),
                SocTopologyCluster(
                    kind = CpuClusterKind.PERFORMANCE,
                    title = "3× Perf A720",
                    coreCount = 3,
                    maxClockLabel = "2.40 GHz",
                    l2CacheLabel = "256 KB L2"
                ),
                SocTopologyCluster(
                    kind = CpuClusterKind.EFFICIENCY,
                    title = "4× Eff A520",
                    coreCount = 4,
                    maxClockLabel = "1.80 GHz",
                    l2CacheLabel = "128 KB L2"
                )
            ),
            sharedL3Label = "4 MB DSU-120 Shared L3",
            vendorName = "Qualcomm",
            vendorMonogram = "Q",
            modelCodename = "Snapdragon 7 Gen 4 (SM7675 / parrot)",
            clusterCount = 3,
            clusterSummaries = listOf("1 × 2.63 GHz", "3 × 2.40 GHz", "4 × 1.80 GHz"),
            microarchitecturePerCluster = "1× Cortex-A720 · 3× Cortex-A720 · 4× Cortex-A520",
            cpuMode = "64-bit (32-bit / 64-bit capable)",
            machineArchitecture = "aarch64",
            processTechnology = "4 nm FinFET",
            foundryAndNode = "TSMC · 4 nm (N4P)",
            revisionPerCluster = "Prime r0p2 · Perf r0p2 · Eff r0p1",
            clockSpeedRange = "403 MHz – 2,630 MHz"
        )
    }

    fun buildCpuTimeInState(
        availability: LabAvailability,
        hasResetBaseline: Boolean,
        elapsedAfterResetSeconds: Long
    ): CpuTimeInStateTelemetry {
        val totalBoot = 45_296L // 12:34:56

        fun makeCluster(
            kind: CpuClusterKind,
            stepsWithBootSeconds: List<Pair<Int, Long>>
        ): CpuClusterTimeInState {
            val entries = stepsWithBootSeconds.map { (freqMhz, bootSec) ->
                val resetSec = if (!hasResetBaseline) {
                    bootSec / 6L
                } else if (elapsedAfterResetSeconds <= 0L) {
                    0L
                } else {
                    ((bootSec.toDouble() / totalBoot.toDouble()) * elapsedAfterResetSeconds).roundToInt().toLong()
                }
                CpuFrequencyStateEntry(
                    freqMhz = freqMhz,
                    label = if (freqMhz == 0) "Deep sleep" else "$freqMhz MHz",
                    isDeepSleep = freqMhz == 0,
                    sinceBootSeconds = bootSec,
                    sinceResetSeconds = resetSec
                )
            }.sortedWith(compareBy<CpuFrequencyStateEntry> { !it.isDeepSleep }.thenBy { it.freqMhz })

            val totalReset = entries.sumOf { it.sinceResetSeconds }
            return CpuClusterTimeInState(
                cluster = kind,
                entries = entries,
                totalSinceBootSeconds = totalBoot,
                totalSinceResetSeconds = totalReset
            )
        }

        val clusters = listOf(
            makeCluster(
                CpuClusterKind.EFFICIENCY,
                listOf(
                    0 to 21_840L,
                    403 to 9_120L,
                    614 to 5_480L,
                    844 to 3_640L,
                    1075 to 2_280L,
                    1344 to 1_490L,
                    1555 to 896L,
                    1804 to 550L
                )
            ),
            makeCluster(
                CpuClusterKind.PERFORMANCE,
                listOf(
                    0 to 23_100L,
                    691 to 9_560L,
                    998 to 5_120L,
                    1286 to 3_140L,
                    1574 to 1_980L,
                    1881 to 1_240L,
                    2150 to 716L,
                    2400 to 440L
                )
            ),
            makeCluster(
                CpuClusterKind.PRIME,
                listOf(
                    0 to 24_460L,
                    691 to 9_420L,
                    998 to 4_380L,
                    1286 to 2_640L,
                    1574 to 1_760L,
                    1881 to 1_180L,
                    2150 to 720L,
                    2400 to 460L,
                    2630 to 276L
                )
            )
        )

        return CpuTimeInStateTelemetry(
            availability = availability,
            totalSinceBootSeconds = totalBoot,
            totalSinceResetSeconds = clusters.first().totalSinceResetSeconds,
            clusters = clusters
        )
    }

    fun buildMemory(
        tick: Long,
        availability: LabAvailability
    ): MemoryTelemetry {
        val totalGb = 8.0f
        val baseUsed = 4.90f
        val wave = sin(tick * 0.35f).toFloat() * 0.14f + cos(tick * 0.18f).toFloat() * 0.06f
        val usedGb = (baseUsed + wave).coerceIn(3.9f, 6.2f)
        val cachedGb = (1.82f - wave * 0.4f).coerceIn(1.2f, 2.3f)
        val freeGb = (totalGb - usedGb - cachedGb).coerceAtLeast(0.4f)
        val availableGb = cachedGb + freeGb
        val buffersGb = 0.28f + (cos(tick * 0.27f).toFloat() * 0.03f)
        val sharedGb = 0.42f + (sin(tick * 0.22f).toFloat() * 0.04f)
        val zramUsedGb = (1.42f + (wave * 0.25f)).coerceIn(0.9f, 2.4f)

        val history60 = (0 until 60).map { offset ->
            val t = (tick - (59 - offset)).coerceAtLeast(0L)
            val w = sin(t * 0.35f).toFloat() * 0.14f + cos(t * 0.18f).toFloat() * 0.06f
            (baseUsed + w).coerceIn(3.9f, 6.2f)
        }

        return MemoryTelemetry(
            availability = availability,
            totalGb = totalGb,
            usedGb = usedGb,
            cachedGb = cachedGb,
            freeGb = freeGb,
            availableGb = availableGb,
            buffersGb = buffersGb,
            sharedGb = sharedGb,
            usedHistory60s = history60,
            zramEnabled = true,
            zramSizeGb = 4.0f,
            zramUsedGb = zramUsedGb,
            zramAlgorithm = "lz4",
            zramRatio = "3.12 : 1",
            swapTotalGb = 4.0f,
            swapUsedGb = zramUsedGb,
            memoryClassMb = 256,
            largeMemoryClassMb = 512,
            isLowRamDevice = false,
            ramTypeAndSpeed = "LPDDR5X · 8533 MT/s (Estimated)",
            ramSpecLabel = "LPDDR5X",
            internalStorageTotalGb = 256.0f,
            internalStorageUsedGb = 114.0f,
            internalStorageFreeGb = 142.0f,
            internalStoragePrimaryMount = "/data (/storage/emulated/0)"
        )
    }

    fun buildThermal(
        tick: Long,
        simulatedAvailability: SimulatedAvailability,
        availability: LabAvailability
    ): ThermalTelemetry {
        val waveA = sin(tick * 0.32f).toFloat()
        val waveB = cos(tick * 0.24f + 0.8f).toFloat()
        val zonesUnreadable = simulatedAvailability == SimulatedAvailability.LIMITED

        val zones = listOf(
            // 1. Device shell (front, frame, back, max)
            buildZone("tz_skin_f", "Front glass", "skin-front-therm", ThermalZoneGroup.DEVICE_SHELL, 36.4f, 0.7f, 45.0f, tick, 0.2f),
            buildZone("tz_skin_frame", "Side frame", "skin-frame-therm", ThermalZoneGroup.DEVICE_SHELL, 35.9f, 0.6f, 45.0f, tick, 0.5f),
            buildZone("tz_skin_r", "Rear back", "skin-back-therm", ThermalZoneGroup.DEVICE_SHELL, 35.8f, 0.6f, 45.0f, tick, 0.8f),
            buildZone("tz_skin_max", "Shell max", "skin-msm-therm-usr", ThermalZoneGroup.DEVICE_SHELL, 36.8f, 0.7f, 45.0f, tick, 0.3f),

            // 2. Ambient
            buildZone("tz_ambient", "Ambient thermistor", "ambient-therm-usr", ThermalZoneGroup.AMBIENT, 26.2f, 0.2f, 55.0f, tick, 1.0f, isUnreadable = true),

            // 3. Always-on subsystem
            buildZone("tz_aoss_0", "AOSS core", "aoss-0-usr", ThermalZoneGroup.ALWAYS_ON, 37.6f, 0.8f, 80.0f, tick, 1.2f),
            buildZone("tz_aoss_hub", "Always-on sensor hub", "slpi-usr", ThermalZoneGroup.ALWAYS_ON, 36.1f, 0.5f, 75.0f, tick, 1.5f),

            // 4. CPU subsystem (with per-core zones)
            buildZone("tz_cpu_big", "CPU Core 0 (Prime)", "cpu-0-0-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 44.2f, 2.0f, 95.0f, tick, 0.0f),
            buildZone("tz_cpu_c1", "CPU Core 1 (Perf)", "cpu-1-0-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 42.1f, 1.6f, 95.0f, tick, 0.4f),
            buildZone("tz_cpu_c2", "CPU Core 2 (Perf)", "cpu-1-1-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 41.6f, 1.5f, 95.0f, tick, 0.7f),
            buildZone("tz_cpu_c3", "CPU Core 3 (Perf)", "cpu-1-2-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 40.9f, 1.4f, 95.0f, tick, 1.1f),
            buildZone("tz_cpu_lit", "CPU Core 4 (Eff)", "cpu-0-1-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 38.4f, 1.1f, 90.0f, tick, 1.4f),
            buildZone("tz_cpu_c5", "CPU Core 5 (Eff)", "cpu-0-2-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 38.1f, 1.0f, 90.0f, tick, 1.8f),
            buildZone("tz_cpu_c6", "CPU Core 6 (Eff)", "cpu-0-3-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 37.8f, 0.9f, 90.0f, tick, 2.1f),
            buildZone("tz_cpu_c7", "CPU Core 7 (Eff)", "cpu-0-4-usr", ThermalZoneGroup.CPU_SUBSYSTEM, 37.5f, 0.9f, 90.0f, tick, 2.4f),

            // 5. DSP and NPU
            buildZone("tz_npu", "Hexagon NPU / CDSP", "nsp-0-usr", ThermalZoneGroup.DSP_NPU, 39.2f, 1.1f, 85.0f, tick, 2.6f),
            buildZone("tz_adsp", "Audio DSP (ADSP)", "adsp-usr", ThermalZoneGroup.DSP_NPU, 36.7f, 0.7f, 80.0f, tick, 2.9f),

            // 6. GPU
            buildZone("tz_gpu", "Adreno GPU die", "gpuss-0-usr", ThermalZoneGroup.GPU, 40.8f, 1.4f, 85.0f, tick, 1.2f),

            // 7. Video
            buildZone("tz_video", "Video codec engine", "video-usr", ThermalZoneGroup.VIDEO, 38.0f, 0.9f, 80.0f, tick, 3.1f),

            // 8. DDR memory
            buildZone("tz_ddr", "LPDDR5X DRAM die", "ddr-usr", ThermalZoneGroup.DDR_MEMORY, 37.4f, 0.7f, 85.0f, tick, 3.3f, isUnreadable = true),

            // 9. Camera
            buildZone("tz_cam_isp", "Camera ISP / IFE", "camera-0-usr", ThermalZoneGroup.CAMERA, 37.9f, 0.8f, 80.0f, tick, 3.5f),
            buildZone("tz_cam_ntc", "Rear main camera NTC", "cam-flash-therm", ThermalZoneGroup.CAMERA, 34.6f, 0.6f, 65.0f, tick, 3.8f),

            // 10. Modem subsystem
            buildZone("tz_modem_bb", "5G baseband modem", "mdmss-0-usr", ThermalZoneGroup.MODEM_SUBSYSTEM, 39.4f, 1.2f, 75.0f, tick, 3.6f),
            buildZone("tz_modem_q6", "Modem Q6 DSP", "mdm-q6-usr", ThermalZoneGroup.MODEM_SUBSYSTEM, 38.6f, 1.0f, 75.0f, tick, 4.0f),

            // 11. Board and buck converter NTCs
            buildZone("tz_board_ntc", "Main PCB board NTC", "xo-therm-usr", ThermalZoneGroup.BOARD_BUCK_NTCS, 35.2f, 0.6f, 65.0f, tick, 4.2f),
            buildZone("tz_buck_0", "Buck converter VRM 0", "quiet-therm-usr", ThermalZoneGroup.BOARD_BUCK_NTCS, 36.3f, 0.8f, 70.0f, tick, 4.4f),
            buildZone("tz_buck_1", "Buck converter VRM 1", "vrm-buck-1-therm", ThermalZoneGroup.BOARD_BUCK_NTCS, 35.7f, 0.7f, 70.0f, tick, 4.7f),

            // 12. RF power amplifier NTCs (cellular, Wi-Fi, AP)
            buildZone("tz_rf_pa_cell", "Cellular PA NTC", "pa-therm0-usr", ThermalZoneGroup.RF_PA_NTCS, 37.8f, 1.1f, 72.0f, tick, 4.9f),
            buildZone("tz_rf_pa_wifi", "Wi-Fi PA NTC", "wlan-pa-therm-usr", ThermalZoneGroup.RF_PA_NTCS, 36.2f, 0.9f, 72.0f, tick, 5.1f),
            buildZone("tz_rf_pa_ap", "AP RF PA NTC", "pa-therm1-ap", ThermalZoneGroup.RF_PA_NTCS, 35.5f, 0.7f, 72.0f, tick, 5.3f, isUnreadable = true),

            // 13. Battery
            buildZone("tz_bat", "Battery NTC", "battery", ThermalZoneGroup.BATTERY, 33.4f, 0.5f, 45.0f, tick, 1.9f),

            // 14. USB port
            buildZone("tz_usb", "USB-C connector NTC", "usb-conn-therm", ThermalZoneGroup.USB_PORT, 34.1f, 0.6f, 60.0f, tick, 5.5f),

            // 15. Flash LED
            buildZone("tz_flash", "Rear flash LED NTC", "flash-led-therm", ThermalZoneGroup.FLASH_LED, 32.8f, 0.4f, 65.0f, tick, 5.7f),

            // 16. PMICs
            buildZone("tz_pmic_pri", "Primary PMIC PM7550", "pm7550_tz", ThermalZoneGroup.PMICS, 38.2f, 1.0f, 85.0f, tick, 2.3f),
            buildZone("tz_chg", "PMIC Charger IC", "pm7550ba_chg_tz", ThermalZoneGroup.PMICS, 36.8f, 0.9f, 65.0f, tick, 2.5f),

            // 17. RF transceiver
            buildZone("tz_modem", "5G RF transceiver", "sdr735-rf-therm", ThermalZoneGroup.RF_TRANSCEIVER, 38.9f, 1.2f, 72.0f, tick, 3.9f)
        )

        val effectiveZones = if (zonesUnreadable) {
            zones.map { z -> if (z.group == ThermalZoneGroup.BATTERY) z else z.copy(isUnreadable = true) }
        } else {
            zones
        }

        val readableZones = effectiveZones.filter { !it.isUnreadable }
        val batteryTemp = effectiveZones.first { it.id == "tz_bat" }.tempC
        val skinMax = zones.filter { it.group == ThermalZoneGroup.DEVICE_SHELL }.maxOf { it.tempC }
        val hottest = readableZones.maxByOrNull { it.tempC } ?: effectiveZones.first { it.id == "tz_bat" }
        val severity = when {
            skinMax >= 43.0f -> ThermalSeverityLevel.SEVERE
            skinMax >= 40.5f -> ThermalSeverityLevel.MODERATE
            skinMax >= 37.2f || waveA > 0.65f -> ThermalSeverityLevel.LIGHT
            else -> ThermalSeverityLevel.NONE
        }
        // W3.4 — headroom follows the PowerManager convention: 0 = cool,
        // 1 = at the severe-throttling threshold. (Was inverted before.)
        val headroom = when (severity) {
            ThermalSeverityLevel.NONE -> (0.12f + waveB * 0.05f).coerceIn(0.04f, 0.25f)
            ThermalSeverityLevel.LIGHT -> (0.32f + waveA * 0.06f).coerceIn(0.22f, 0.45f)
            ThermalSeverityLevel.MODERATE -> 0.58f
            ThermalSeverityLevel.SEVERE -> 0.82f
        }
        val forecast = when (severity) {
            ThermalSeverityLevel.NONE -> "Nominal · ${((1f - headroom) * 100).roundToInt()}% margin"
            ThermalSeverityLevel.LIGHT -> "Warm · Light clock taper near 41°C skin"
            ThermalSeverityLevel.MODERATE -> "Active mitigation · Reduced boost window"
            ThermalSeverityLevel.SEVERE -> "Heavy throttling active"
        }

        val events = listOf(
            ThermalThrottleEvent(
                id = "evt_1",
                timestamp = "18m ago",
                severity = ThermalSeverityLevel.LIGHT,
                zoneName = "Front glass",
                peakTempC = 41.2f,
                deltaC = +1.8f
            ),
            ThermalThrottleEvent(
                id = "evt_2",
                timestamp = "2h 10m ago",
                severity = ThermalSeverityLevel.MODERATE,
                zoneName = "5G RF transceiver",
                peakTempC = 46.4f,
                deltaC = +4.1f
            ),
            ThermalThrottleEvent(
                id = "evt_3",
                timestamp = "Yesterday · 21:42",
                severity = ThermalSeverityLevel.LIGHT,
                zoneName = "PMIC Charger IC",
                peakTempC = 42.0f,
                deltaC = +2.3f
            )
        )

        return ThermalTelemetry(
            availability = availability,
            highestTempC = hottest.tempC,
            batteryTempC = batteryTemp,
            severity = severity,
            headroomFraction = headroom,
            headroomForecast = forecast,
            zonesUnreadable = zonesUnreadable,
            zones = effectiveZones,
            throttlingEvents = if (zonesUnreadable) emptyList() else events,
            hottestZoneName = hottest.name,
            hottestZoneRawName = hottest.rawName
        )
    }

    private fun buildCore(
        index: Int,
        cluster: CpuClusterKind,
        minMhz: Int,
        maxMhz: Int,
        steps: List<Int>,
        governor: String,
        tick: Long,
        baseFrac: Float,
        phase: Float
    ): CpuCoreTelemetry {
        val govBias = when (governor) {
            "performance" -> 0.34f
            "powersave" -> -0.28f
            "conservative" -> -0.08f
            else -> 0.0f
        }
        val history = (0 until 60).map { offset ->
            val t = (tick - (59 - offset)).coerceAtLeast(0L)
            val w = sin(t * 0.48f + phase).toFloat() * 0.18f + cos(t * 0.21f + phase * 1.3f).toFloat() * 0.10f
            val frac = (baseFrac + govBias + w).coerceIn(0.06f, 1.0f)
            minMhz + (maxMhz - minMhz) * frac
        }
        val currentRaw = history.last()
        val snappedMhz = steps.minByOrNull { kotlin.math.abs(it - currentRaw.roundToInt()) } ?: currentRaw.roundToInt()
        val loadPercent = ((snappedMhz - minMhz).toFloat() / (maxMhz - minMhz).coerceAtLeast(1) * 86f + 10f)
            .coerceIn(4f, 99f)
        val isOnline = !(index == 7 && governor == "powersave" && (tick % 4L) == 0L)

        return CpuCoreTelemetry(
            index = index,
            label = "C$index",
            cluster = cluster,
            isOnline = isOnline,
            currentMhz = if (isOnline) snappedMhz else 0,
            minMhz = minMhz,
            maxMhz = maxMhz,
            loadPercent = if (isOnline) loadPercent else 0f,
            activeGovernor = governor,
            availableFrequenciesMhz = steps,
            history60s = history
        )
    }

    private fun buildZone(
        id: String,
        name: String,
        rawName: String,
        group: ThermalZoneGroup,
        baseC: Float,
        ampC: Float,
        limitC: Float,
        tick: Long,
        phase: Float,
        isUnreadable: Boolean = false
    ): ThermalZoneReading {
        val history = (0 until 60).map { offset ->
            val t = (tick - (59 - offset)).coerceAtLeast(0L)
            val w = sin(t * 0.30f + phase).toFloat() * ampC + cos(t * 0.14f + phase).toFloat() * (ampC * 0.4f)
            (baseC + w).coerceIn(22.0f, limitC - 1.0f)
        }
        return ThermalZoneReading(
            id = id,
            name = name,
            group = group,
            tempC = history.last(),
            limitC = limitC,
            history60s = history,
            rawName = rawName,
            isUnreadable = isUnreadable
        )
    }

    fun buildScreen(availability: LabAvailability): ScreenTelemetry {
        return ScreenTelemetry(
            availability = availability,
            currentRefreshHz = 120,
            resolutionPx = "2392 × 1080 px (FHD+)",
            densityLabel = "405 dpi · xxhdpi (400 bucket · 2.53×)",
            physicalSizeEstimated = "6.49 in diagonal · 67.5 × 150.2 mm (Estimated)",
            adaptiveVrrLabel = "Supported · LTPO dynamic VRR (1–120 Hz)",
            supportedModes = listOf(
                "120 Hz (Active)",
                "90 Hz",
                "60 Hz",
                "30 Hz",
                "10 Hz",
                "1 Hz LTPO"
            ),
            panelTypeEstimated = "AMOLED (estimated)",
            panelTypeExplanation = "Android does not expose panel chemistry (OLED vs LCD) directly via public APIs. AMOLED is inferred from per-pixel HDR dimming bounds, 0.002-nit black floor, and LTPO mode steps.",
            colorGamuts = listOf("sRGB", "DCI-P3", "Wide Color"),
            activeGamut = "DCI-P3",
            hdrFormats = listOf("HDR10", "HDR10+", "HLG", "Dolby Vision"),
            hdrMaxLuminance = "1,800 nits peak (Estimated)",
            hdrAverageLuminance = "1,100 nits full-frame",
            hdrMinLuminance = "2.0 nits minimum",
            brightnessRange = "2.0 – 1,800 nits · 950 nits manual ceiling (Estimated)",
            cutoutAndInsets = "Top center cutout (96 px) · Status 104 px · Nav 60 px",
            fontScaleLabel = "1.00× (System scale)",
            advancedSpecs = listOf(
                LabSpecEntry("disp_adv_touch", "Touch sampling", "240 Hz active / 480 Hz instant", isLimitedAffected = true),
                LabSpecEntry("disp_adv_pwm", "PWM dimming frequency", "2,160 Hz high-frequency", isLimitedAffected = true),
                LabSpecEntry("disp_adv_frame_rate", "Frame Rate API", "Seamless switch · SurfaceControl VRR"),
                LabSpecEntry("disp_adv_aspect", "Aspect ratio", "19.93 : 9 · Rounded corners 108 px")
            ),
            widthPx = 1080,
            heightPx = 2392,
            aspectRatioLabel = "19.93 : 9",
            diagonalLabel = "6.49 in (164.8 mm)",
            physicalDimensionsMm = "67.5 × 150.2 mm",
            xDpi = "403.4 dpi",
            yDpi = "405.8 dpi",
            ppi = "405 ppi",
            displayModeStrings = listOf(
                "2392 × 1080 @ 120 Hz",
                "2392 × 1080 @ 90 Hz",
                "2392 × 1080 @ 60 Hz",
                "2392 × 1080 @ 48 Hz",
                "2392 × 1080 @ 30 Hz",
                "2392 × 1080 @ 1 Hz (AOD)"
            ),
            wideColorGamutSupported = true,
            wideColorGamutLabel = "Supported · DCI-P3 (Wide Color)",
            edidModel = "SDC-S6E3FC3-FHD120",
            edidBuildDate = "Week 42, 2025 (Estimated)"
        )
    }

    fun buildCamera(availability: LabAvailability): CameraTelemetry {
        val lenses = listOf(
            CameraLensSpec(
                id = "back_main",
                chipLabel = "ID 0 · Back main",
                camera2Id = "0",
                summaryResolutionMp = "50.3 MP",
                summaryAperture = "f/1.88",
                summaryFocalLength = "24 mm eq",
                sensorResolution = "8192 × 6144 px (50.3 MP)",
                pixelSize = "1.0 µm (2.0 µm 4-in-1 Quad-Bayer)",
                sensorSize = "1/1.56\" (8.19 × 6.14 mm)",
                cropFactor = "4.30× (35 mm equivalent)",
                focalLengthsWith35mmEq = "5.58 mm (24 mm 35mm eq)",
                apertures = "f/1.88 (Fixed 7-element)",
                minFocusDistance = "8.0 cm (All-pixel PDAF + Laser)",
                stabilizationOisEis = "Hardware OIS + Gyro EIS",
                afModes = "OFF, AUTO, MACRO, CONTINUOUS_VIDEO, CONTINUOUS_PICTURE, EDOF",
                flashModes = "OFF, SINGLE, TORCH (Dual-tone LED)",
                hasTorchHardware = true,
                isoRange = "ISO 50 – 12,800 (Auto ceiling 6,400)",
                exposureTimeRange = "1/16,000 s – 32.0 s",
                rawSupport = "RAW10 / RAW_SENSOR (10-bit & 12-bit DNG)",
                faceDetectionModes = "OFF, SIMPLE, FULL (Up to 10 faces)",
                supportedImageFormatsAndSizes = "JPEG (8192×6144, 4096×3072), HEIC, RAW_SENSOR (DNG), YUV_420_888, JPEG_R",
                videoResolutionsAndFps = "4K @ 60/30 fps · 1080p @ 240/120/60/30 fps · 720p @ 480 fps",
                hdrModes = "Ultra HDR (JPEG_R) · 10-bit HLG · Staggered HDR",
                supportLevel = Camera2SupportLevel.LEVEL_3,
                multiCameraInfo = "Logical multi-camera ID 0 · Physical sensors: 2 (Main 24mm), 3 (Ultra-wide 14mm), 4 (Tele 70mm)",
                facing = "ID 0 (Logical) · Back",
                defaultResolution = "12.6 MP (4096 × 3072)",
                maxResolution = "50.3 MP (8192 × 6144)",
                moduleType = "Logical multi-camera (Wide + Ultra-wide + Tele)",
                multiLensMpBreakdown = "50.3 MP Main + 12.2 MP Ultra-wide + 8.0 MP Telephoto",
                physicalFocalLength = "5.58 mm",
                focalLength35mmEq = "24 mm",
                sensorDimensions = "8.19 × 6.14 mm (1/1.56\")",
                sensorDiagonal = "10.24 mm",
                pixelSizeNativeAndBinned = "1.0 µm native · 2.0 µm 4-in-1 binned",
                maxZoomRatio = "10.0× (0.6× – 10.0×)",
                angleOfView = "84.1° diagonal · 73.7° horizontal",
                colorFilterArrayPattern = "RGGB (Quad-Bayer)",
                oisSupport = "Supported (Hardware OIS + Gyro EIS)",
                sensorOrientation = "90°",
                flashSupport = "Supported · Dual-tone LED (OFF, SINGLE, TORCH)"
            ),
            CameraLensSpec(
                id = "ultra_wide",
                chipLabel = "ID 2 · Ultra-wide",
                camera2Id = "2",
                summaryResolutionMp = "12.2 MP",
                summaryAperture = "f/2.20",
                summaryFocalLength = "14 mm eq",
                sensorResolution = "4032 × 3024 px (12.2 MP)",
                pixelSize = "1.12 µm",
                sensorSize = "1/3.0\" (4.52 × 3.39 mm)",
                cropFactor = "7.78× (35 mm equivalent)",
                focalLengthsWith35mmEq = "1.80 mm (14 mm 35mm eq · 120° FOV)",
                apertures = "f/2.20 (Fixed)",
                minFocusDistance = "3.5 cm (Macro AF)",
                stabilizationOisEis = "Gyro EIS (No OIS)",
                afModes = "OFF, AUTO, MACRO, CONTINUOUS_VIDEO, CONTINUOUS_PICTURE",
                flashModes = "OFF, SINGLE, TORCH (Shared rear LED)",
                hasTorchHardware = true,
                isoRange = "ISO 50 – 6,400",
                exposureTimeRange = "1/8,000 s – 16.0 s",
                rawSupport = "RAW_SENSOR (10-bit DNG)",
                faceDetectionModes = "OFF, SIMPLE, FULL",
                supportedImageFormatsAndSizes = "JPEG (4032×3024, 1920×1080), HEIC, RAW_SENSOR, YUV_420_888",
                videoResolutionsAndFps = "4K @ 60/30 fps · 1080p @ 60/30 fps",
                hdrModes = "Ultra HDR · 10-bit HLG",
                supportLevel = Camera2SupportLevel.FULL,
                multiCameraInfo = "Physical camera ID 2 · Mapped under Logical Rear ID 0 (0.6× zoom handoff)",
                facing = "ID 2 (Physical) · Back",
                defaultResolution = "12.2 MP (4032 × 3024)",
                maxResolution = "12.2 MP (4032 × 3024)",
                moduleType = "Physical sub-camera (Ultra-wide / Macro)",
                multiLensMpBreakdown = "Single physical lens · 12.2 MP (Member of Rear ID 0)",
                physicalFocalLength = "1.80 mm",
                focalLength35mmEq = "14 mm",
                sensorDimensions = "4.52 × 3.39 mm (1/3.0\")",
                sensorDiagonal = "5.65 mm",
                pixelSizeNativeAndBinned = "1.12 µm native · No pixel binning",
                maxZoomRatio = "2.0× (1.0× – 2.0×)",
                angleOfView = "119.8° diagonal · 104.2° horizontal",
                colorFilterArrayPattern = "BGGR (Standard Bayer)",
                oisSupport = "Not supported (Gyro EIS only)",
                sensorOrientation = "90°",
                flashSupport = "Supported · Shared rear LED (OFF, SINGLE, TORCH)"
            ),
            CameraLensSpec(
                id = "telephoto",
                chipLabel = "ID 3 · Telephoto",
                camera2Id = "3",
                summaryResolutionMp = "8.0 MP",
                summaryAperture = "f/2.40",
                summaryFocalLength = "70 mm eq",
                sensorResolution = "3264 × 2448 px (8.0 MP)",
                pixelSize = "1.0 µm",
                sensorSize = "1/4.4\" (3.26 × 2.45 mm)",
                cropFactor = "10.8× (35 mm equivalent)",
                focalLengthsWith35mmEq = "6.48 mm (70 mm 35mm eq · 3× Optical)",
                apertures = "f/2.40 (Fixed)",
                minFocusDistance = "28.0 cm (PDAF)",
                stabilizationOisEis = "Hardware OIS + EIS",
                afModes = "OFF, AUTO, CONTINUOUS_VIDEO, CONTINUOUS_PICTURE",
                flashModes = "OFF, SINGLE, TORCH (Shared rear LED)",
                hasTorchHardware = true,
                isoRange = "ISO 50 – 3,200",
                exposureTimeRange = "1/8,000 s – 8.0 s",
                rawSupport = "RAW_SENSOR (10-bit DNG)",
                faceDetectionModes = "OFF, SIMPLE",
                supportedImageFormatsAndSizes = "JPEG (3264×2448), HEIC, RAW_SENSOR, YUV_420_888",
                videoResolutionsAndFps = "4K @ 30 fps · 1080p @ 60/30 fps",
                hdrModes = "Auto HDR · 10-bit HLG",
                supportLevel = Camera2SupportLevel.FULL,
                multiCameraInfo = "Physical camera ID 3 · Mapped under Logical Rear ID 0 (3×–10× fusion)",
                facing = "ID 3 (Physical) · Back",
                defaultResolution = "8.0 MP (3264 × 2448)",
                maxResolution = "8.0 MP (3264 × 2448)",
                moduleType = "Physical sub-camera (3× Optical Telephoto)",
                multiLensMpBreakdown = "Single physical lens · 8.0 MP (Member of Rear ID 0)",
                physicalFocalLength = "6.48 mm",
                focalLength35mmEq = "70 mm",
                sensorDimensions = "3.26 × 2.45 mm (1/4.4\")",
                sensorDiagonal = "4.08 mm",
                pixelSizeNativeAndBinned = "1.0 µm native · No pixel binning",
                maxZoomRatio = "10.0× (3.0× optical – 10.0× hybrid)",
                angleOfView = "34.4° diagonal · 28.1° horizontal",
                colorFilterArrayPattern = "GRBG (Standard Bayer)",
                oisSupport = "Supported (Hardware OIS + EIS)",
                sensorOrientation = "90°",
                flashSupport = "Supported · Shared rear LED (OFF, SINGLE, TORCH)"
            ),
            CameraLensSpec(
                id = "front",
                chipLabel = "ID 1 · Front",
                camera2Id = "1",
                summaryResolutionMp = "32.0 MP",
                summaryAperture = "f/2.20",
                summaryFocalLength = "22 mm eq",
                sensorResolution = "6528 × 4896 px (32.0 MP)",
                pixelSize = "0.7 µm (1.4 µm 4-in-1)",
                sensorSize = "1/2.74\" (4.57 × 3.43 mm)",
                cropFactor = "7.68× (35 mm equivalent)",
                focalLengthsWith35mmEq = "2.86 mm (22 mm 35mm eq · 90° FOV)",
                apertures = "f/2.20 (Fixed focus)",
                minFocusDistance = "Fixed (Hyperfocal 45 cm – ∞)",
                stabilizationOisEis = "Gyro EIS (Video)",
                afModes = "OFF (Fixed focus)",
                flashModes = "OFF (Display screen-flash fallback)",
                hasTorchHardware = false,
                isoRange = "ISO 50 – 3,200",
                exposureTimeRange = "1/4,000 s – 1.0 s",
                rawSupport = "Not supported (YUV / JPEG / HEIC)",
                faceDetectionModes = "OFF, SIMPLE, FULL (Up to 10 faces)",
                supportedImageFormatsAndSizes = "JPEG (6528×4896, 3264×2448), HEIC, YUV_420_888",
                videoResolutionsAndFps = "4K @ 30 fps · 1080p @ 60/30 fps",
                hdrModes = "Portrait HDR · SDR/HLG",
                supportLevel = Camera2SupportLevel.LIMITED,
                multiCameraInfo = "Standalone Logical Camera ID 1 · No physical sub-cameras",
                facing = "ID 1 (Logical) · Front",
                defaultResolution = "8.0 MP (3264 × 2448)",
                maxResolution = "32.0 MP (6528 × 4896)",
                moduleType = "Standalone single-sensor module",
                multiLensMpBreakdown = "Single lens · 32.0 MP (4-in-1 default 8.0 MP)",
                physicalFocalLength = "2.86 mm",
                focalLength35mmEq = "22 mm",
                sensorDimensions = "4.57 × 3.43 mm (1/2.74\")",
                sensorDiagonal = "5.71 mm",
                pixelSizeNativeAndBinned = "0.7 µm native · 1.4 µm 4-in-1 binned",
                maxZoomRatio = "4.0× (1.0× – 4.0×)",
                angleOfView = "89.8° diagonal · 77.2° horizontal",
                colorFilterArrayPattern = "RGGB (Quad-Bayer)",
                oisSupport = "Not supported (Gyro EIS video only)",
                sensorOrientation = "270°",
                flashSupport = "Not supported (Display screen-flash fallback)"
            )
        )

        return CameraTelemetry(
            availability = availability,
            logicalCameraCount = 3,
            headlineSummary = "3 logical Camera2 IDs (0, 1, 2) · 4 physical lenses",
            lenses = lenses,
            supportedSensors = listOf(
                "Sony IMX890 · 50.3 MP 1/1.56\" (Rear Main · ID 0)",
                "Sony IMX355 · 12.2 MP 1/3.0\" (Rear Ultra-wide · ID 2)",
                "Samsung S5K3K1 · 8.0 MP 1/4.4\" (Rear 3× Telephoto · ID 3)",
                "OmniVision OV32D · 32.0 MP 1/2.74\" (Front Selfie · ID 1)"
            )
        )
    }
}
