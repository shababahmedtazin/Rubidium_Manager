package com.shabab.rubidium.data.real.lab

import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.fake.FakeLabCatalog
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabLiveMetric
import com.shabab.rubidium.data.model.LabModuleIcon
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecGroupData
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.data.real.report.ReportModelBuilder
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W10.1b — real Lab module specs.
 *
 * Pure mappers: every `LabModuleSpec` the hub, the module screens and
 * the report builder render is built here from the REAL typed telemetry
 * the W2–W6 readers already produce. Nothing is invented: a value with
 * no real source reads "—" (or the row is omitted) and carries
 * `isLimitedAffected` / `isUnsupportedRow` so the hub and the report
 * writers mark it honestly.
 *
 * Static structure only (names, groups, shapes, icons, sub-tabs, the
 * infoTitle/infoBody explainers) is copied from the fake catalog —
 * that is UI structure, not measurements. Every value, hero, chip and
 * row comes from telemetry.
 *
 * Availability: each mapper takes the telemetry's own availability;
 * when the "Simulate availability" dev setting is not AVAILABLE the
 * simulated availability replaces it via
 * [FakeLabCatalog.resolveAvailability] — the same plumbing the
 * telemetry flows use, so the dev preview keeps working.
 */
object LabModuleSpecs {

    const val DASH = "—"

    /** One snapshot of every telemetry source a spec can need. Null = not collected (yet). */
    data class LabBundle(
        val system: SystemModuleTelemetry? = null,
        val soc: SocTelemetry? = null,
        val memory: MemoryTelemetry? = null,
        val storage: StorageMountsTelemetry? = null,
        val overview: HardwareOverviewTelemetry? = null,
        val components: ComponentsTelemetry? = null,
        val thermal: ThermalTelemetry? = null,
        val screen: ScreenTelemetry? = null,
        val camera: CameraTelemetry? = null,
        val codecs: CodecsDrmTelemetry? = null,
        val wifi: WifiTelemetry? = null,
        val bluetooth: BluetoothTelemetry? = null,
        val networkSim: NetworkSimTelemetry? = null,
        val gnss: GnssTelemetry? = null,
        val usb: UsbTelemetry? = null,
        val sensors: SensorsModuleTelemetry? = null,
        val input: InputModuleTelemetry? = null,
        val testsSnapshot: HardwareTestSuiteState? = null,
        val imei: ImeiData = ImeiData(),
        val serial: String = DASH,
        val security: SecurityModuleInputs? = null,
        val sim: SimulatedAvailability = SimulatedAvailability.AVAILABLE,
        val pinned: Set<String> = emptySet()
    )

    /** Inputs for the Security module that only the repository can read (PackageManager / BiometricManager). */
    data class SecurityModuleInputs(
        val strongBoxSupported: Boolean,
        val fingerprintSupported: Boolean,
        val biometricClass: String,
        /** Days since the security patch, -1 when the patch string is unparseable/missing. */
        val patchAgeDays: Long
    )

    data class ModuleIdentity(
        val id: String,
        val name: String,
        val group: LabGroup,
        val shape: RubidiumShape,
        val icon: LabModuleIcon,
        val subTabs: List<String> = emptyList()
    )

    /** Catalog order — the hub renders in this order, same as the fake catalog. */
    val IDENTITIES: List<ModuleIdentity> = listOf(
        ModuleIdentity("overview", "Overview", LabGroup.CORE, RubidiumShape.CLOVER_4, LabModuleIcon.OVERVIEW),
        ModuleIdentity("soc", "SoC & CPU", LabGroup.CORE, RubidiumShape.COOKIE_9, LabModuleIcon.SOC, listOf("CPU", "GPU", "Features")),
        ModuleIdentity("gpu", "GPU & Graphics", LabGroup.CORE, RubidiumShape.BURST, LabModuleIcon.GPU),
        ModuleIdentity("memory", "Memory", LabGroup.CORE, RubidiumShape.PENTAGON, LabModuleIcon.MEMORY),
        ModuleIdentity("storage", "Storage & Mounts", LabGroup.CORE, RubidiumShape.GEM, LabModuleIcon.STORAGE, listOf("Storage", "Mounts", "Partitions")),
        ModuleIdentity("thermal", "Thermal", LabGroup.CORE, RubidiumShape.PILL, LabModuleIcon.THERMAL, listOf("Zones", "Limits")),
        ModuleIdentity("device_id", "Device Identity", LabGroup.SYSTEM, RubidiumShape.CLOVER_4, LabModuleIcon.DEVICE_ID),
        ModuleIdentity("os_build", "System", LabGroup.SYSTEM, RubidiumShape.SUNNY, LabModuleIcon.OS_BUILD),
        ModuleIdentity("drm", "Codecs & DRM", LabGroup.SYSTEM, RubidiumShape.FLOWER, LabModuleIcon.DRM, listOf("Video", "Audio", "DRM", "Audio devices")),
        ModuleIdentity("components", "Components", LabGroup.SYSTEM, RubidiumShape.BURST, LabModuleIcon.COMPONENTS),
        ModuleIdentity("security", "Security & TEE", LabGroup.SYSTEM, RubidiumShape.GEM, LabModuleIcon.SECURITY),
        ModuleIdentity("camera", "Cameras", LabGroup.SYSTEM, RubidiumShape.SOFT_BURST, LabModuleIcon.CAMERA),
        ModuleIdentity("wifi", "Wi-Fi", LabGroup.CONNECTIVITY, RubidiumShape.CLOVER_4, LabModuleIcon.WIFI),
        ModuleIdentity("cellular", "Network & SIM", LabGroup.CONNECTIVITY, RubidiumShape.PENTAGON, LabModuleIcon.CELLULAR, listOf("Mobile", "SIM", "NFC & UWB", "Satellite")),
        ModuleIdentity("bluetooth", "Bluetooth", LabGroup.CONNECTIVITY, RubidiumShape.COOKIE_9, LabModuleIcon.BLUETOOTH),
        ModuleIdentity("nfc_uwb", "NFC & UWB", LabGroup.CONNECTIVITY, RubidiumShape.SUNNY, LabModuleIcon.NFC_UWB),
        ModuleIdentity("gnss", "Location (GPS/GNSS)", LabGroup.CONNECTIVITY, RubidiumShape.BURST, LabModuleIcon.GNSS),
        ModuleIdentity("display", "Display", LabGroup.INPUTS_AND_TESTS, RubidiumShape.GEM, LabModuleIcon.DISPLAY),
        ModuleIdentity("sensors", "Sensors", LabGroup.INPUTS_AND_TESTS, RubidiumShape.FLOWER, LabModuleIcon.SENSORS),
        ModuleIdentity("input", "Input", LabGroup.INPUTS_AND_TESTS, RubidiumShape.COOKIE_9, LabModuleIcon.INPUT, listOf("Touch", "Keys", "Devices")),
        ModuleIdentity("tests", "Hardware tests", LabGroup.INPUTS_AND_TESTS, RubidiumShape.SUNNY, LabModuleIcon.TESTS),
        ModuleIdentity("audio", "Audio & Mics", LabGroup.INPUTS_AND_TESTS, RubidiumShape.SOFT_BURST, LabModuleIcon.AUDIO),
        ModuleIdentity("haptics_usb", "USB", LabGroup.INPUTS_AND_TESTS, RubidiumShape.PILL, LabModuleIcon.HAPTICS_USB)
    )

    val MODULE_IDS: List<String> get() = IDENTITIES.map { it.id }

    fun identity(id: String): ModuleIdentity? = IDENTITIES.firstOrNull { it.id == id }

    /** The availability a spec shows: the telemetry's own, or the simulated one when the dev setting says so. */
    fun effectiveAvailability(moduleId: String, sim: SimulatedAvailability, real: LabAvailability): LabAvailability =
        if (sim == SimulatedAvailability.AVAILABLE) real
        else FakeLabCatalog.resolveAvailability(moduleId, sim)

    /**
     * Patches a spec's availability + short summary exactly like the
     * fake catalog did, so hub rows read consistently ("Not on this
     * device" / "Needs … · …" / "Limited · …").
     */
    fun applyAvailability(spec: LabModuleSpec, availability: LabAvailability): LabModuleSpec {
        val patchedSummary = when (availability) {
            is LabAvailability.Unsupported -> "Not on this device"
            is LabAvailability.NeedsPermission -> "Needs ${availability.permissionType} · ${spec.shortSummary}"
            is LabAvailability.Limited -> "Limited · ${spec.shortSummary}"
            LabAvailability.Available -> spec.shortSummary
        }
        return spec.copy(availability = availability, shortSummary = patchedSummary)
    }

    /** Placeholder for a module whose telemetry never arrived: listed, Limited, no invented rows. */
    fun notCollected(id: String, sim: SimulatedAvailability, pinned: Set<String>): LabModuleSpec {
        val ident = identity(id) ?: return LabModuleSpec(
            id = id, name = id, group = LabGroup.CORE, shape = RubidiumShape.CLOVER_4,
            icon = LabModuleIcon.OVERVIEW, heroValue = DASH, heroSubtitle = "Not collected",
            shortSummary = "Not collected — no data was available."
        )
        return LabModuleSpec(
            id = ident.id,
            name = ident.name,
            group = ident.group,
            shape = ident.shape,
            icon = ident.icon,
            heroValue = DASH,
            heroSubtitle = "Not collected",
            shortSummary = "Not collected — no data was available.",
            availability = LabAvailability.Limited("Not collected"),
            subTabs = ident.subTabs,
            isPinned = ident.id in pinned
        )
    }

    /** Builds one module from a bundle; null when the id is unknown. */
    fun buildOne(id: String, bundle: LabBundle): LabModuleSpec? {
        val ident = identity(id) ?: return null
        val pinned = id in bundle.pinned
        val spec = when (id) {
            "overview" -> overviewSpec(bundle)
            "soc" -> socSpec(bundle)
            "gpu" -> gpuSpec(bundle)
            "memory" -> memorySpec(bundle)
            "storage" -> storageSpec(bundle)
            "thermal" -> thermalSpec(bundle)
            "device_id" -> deviceIdSpec(bundle)
            "os_build" -> osBuildSpec(bundle)
            "drm" -> drmSpec(bundle)
            "components" -> componentsSpec(bundle)
            "security" -> securitySpec(bundle)
            "camera" -> cameraSpec(bundle)
            "wifi" -> wifiSpec(bundle)
            "cellular" -> cellularSpec(bundle)
            "bluetooth" -> bluetoothSpec(bundle)
            "nfc_uwb" -> nfcUwbSpec(bundle)
            "gnss" -> gnssSpec(bundle)
            "display" -> displaySpec(bundle)
            "sensors" -> sensorsSpec(bundle)
            "input" -> inputSpec(bundle)
            "tests" -> testsSpec(bundle)
            "audio" -> audioSpec(bundle)
            "haptics_usb" -> hapticsUsbSpec(bundle)
            else -> return null
        }
        return spec.copy(isPinned = pinned)
    }

    /** Builds all 23 modules in catalog order; a missing telemetry becomes a "Not collected" placeholder. */
    fun buildAll(bundle: LabBundle): List<LabModuleSpec> =
        MODULE_IDS.map { id -> buildOne(id, bundle) ?: notCollected(id, bundle.sim, bundle.pinned) }

    // ------------------------------------------------------------------
    // Formatting helpers (all Locale.US — see the W5 number-format fix).
    // ------------------------------------------------------------------

    fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)
    fun fmt2(v: Float): String = String.format(Locale.US, "%.2f", v)
    fun fmtSmart(v: Float): String =
        if (v == v.toInt().toFloat()) v.toInt().toString() else fmt1(v)

    fun fmtGb(v: Float): String = "${fmt1(v)} GB"

    /** "2.63 GHz" -> ("2.63", "GHz"); "—" -> ("—", ""); "50.3 MP" -> ("50.3", "MP"). */
    fun splitValueUnit(text: String): Pair<String, String> {
        val clean = text.trim()
        if (clean.isEmpty() || clean == DASH) return DASH to ""
        val idx = clean.indexOf(' ')
        if (idx < 0) return clean to ""
        return clean.substring(0, idx) to clean.substring(idx + 1).trim()
    }

    /** "14h 28m 42s (awake 13h 59m 11s · deep sleep 3%)" -> "14h 28m 42s". */
    fun shortUptime(uptimeLabel: String): String =
        uptimeLabel.substringBefore(" (").trim().ifBlank { DASH }

    /** "48 kHz output · 192 frames/buffer" -> 48. Null when the summary carries no rate. */
    fun parseOutputSampleRateKhz(summary: String): Int? {
        val match = Regex("(\\d+(?:\\.\\d+)?)\\s*kHz output").find(summary) ?: return null
        return match.groupValues[1].toFloatOrNull()?.roundToInt()
    }

    /** "48 kHz output · 192 frames/buffer" -> 192. Null when the summary carries no frame count. */
    fun parseFramesPerBuffer(summary: String): Int? {
        val match = Regex("(\\d+)\\s*frames/buffer").find(summary) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    /**
     * Maps a cpufreq governor name to the [CpuGovernor] enum. Same
     * convention as RealSystemRepository.readGovernor: anything that is
     * not performance/powersave reads as schedutil (the default on
     * modern devices) — the enum has no other values, so a vendor
     * governor such as "walt" or "sched_pixel" cannot be shown exactly.
     */
    fun mapGovernorName(name: String): CpuGovernor = when (name.trim().lowercase(Locale.US)) {
        "performance" -> CpuGovernor.PERFORMANCE
        "powersave" -> CpuGovernor.POWERSAVE
        else -> CpuGovernor.SCHEDUTIL
    }

    /** "PRIME" / "PERF" / "EFF" — the cluster labels the Device info screen uses. */
    fun clusterShortLabel(kind: CpuClusterKind): String = when (kind) {
        CpuClusterKind.PRIME -> "PRIME"
        CpuClusterKind.PERFORMANCE -> "PERF"
        CpuClusterKind.EFFICIENCY -> "EFF"
    }

    private fun metric(id: String, label: String, value: String, unit: String = "", history: List<Float> = listOf(0f), limited: Boolean = false) =
        LabLiveMetric(id, label, value, unit, history.ifEmpty { listOf(0f) }, limited)

    private fun row(id: String, label: String, value: String, sensitive: Boolean = false, limited: Boolean = false, unsupported: Boolean = false, info: String? = null) =
        // The value is passed through untouched: the report builder maps
        // isUnsupportedRow to "Not on this device" for reports, while the
        // hub shows the honest value ("Not detected", "No SD card", …).
        LabSpecEntry(id, label, value, info, sensitive, limited, unsupported)

    private fun group(id: String, title: String, rows: List<LabSpecEntry>, subTab: String? = null, infoTitle: String? = null, infoBody: String? = null) =
        LabSpecGroupData(id, title, infoTitle, infoBody, subTab, rows)

    private fun base(ident: ModuleIdentity, heroValue: String, heroUnit: String?, heroSubtitle: String, shortSummary: String): LabModuleSpec =
        LabModuleSpec(
            id = ident.id, name = ident.name, group = ident.group, shape = ident.shape,
            icon = ident.icon, heroValue = heroValue, heroUnit = heroUnit,
            heroSubtitle = heroSubtitle, shortSummary = shortSummary, subTabs = ident.subTabs
        )

    // ------------------------------------------------------------------
    // Overview
    // ------------------------------------------------------------------

    fun overviewSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("overview")!!
        val overview = bundle.overview ?: return notCollected("overview", bundle.sim, bundle.pinned)
        val system = bundle.system
        val screen = bundle.screen
        val detected = overview.detectedCount
        val total = overview.totalCount
        val resolution = screen?.resolutionPx ?: overview.resolutionPx
        val chips = buildList {
            overview.platformName.takeIf { it != DASH }?.let { add(it) }
            system?.let { add("Android ${it.androidVersion}") }
            screen?.let { add("${it.heightPx} × ${it.widthPx}") }
        }
        val platformRows = listOf(
            row("ov_plat", "Platform", overview.platformName),
            row("ov_android", "Android version", system?.let { "Android ${it.androidVersion} · API ${it.apiLevel}" } ?: overview.androidVersion),
            row("ov_kernel", "Kernel version and build", overview.kernelVersionAndBuild),
            row("ov_res", "Resolution", resolution)
        )
        val hwRows = overview.hardwareItems.map { item ->
            when (item.state) {
                HardwareDetectionState.NEEDS_ROOT -> row(item.id, item.label, "Needs root", limited = true)
                HardwareDetectionState.NOT_DETECTED -> row(item.id, item.label, "Not detected", unsupported = true)
                HardwareDetectionState.DETECTED -> row(item.id, item.label, item.detectedValue, limited = item.isLimited)
            }
        }
        val advanced = if (overview.unknownNodes.isNotEmpty()) {
            listOf(row("ov_unknown", "Other unknown nodes (${overview.unknownNodes.size})", "${overview.unknownNodes.size} unmapped sysfs / bus endpoints"))
        } else {
            emptyList()
        }
        return applyAvailability(
            base(
                ident, overview.deviceModel, null,
                "$resolution · Detected $detected of $total",
                "Detected $detected of $total · ${overview.platformName} · $resolution"
            ).copy(
                summaryStats = listOf(metric("ov_det", "Detected hardware", "$detected", "of $total", listOf(detected.toFloat()))),
                capabilityChips = chips,
                specGroups = listOf(
                    group("ov_platform", "Platform", platformRows),
                    group("ov_hw", "Detected hardware", hwRows)
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("overview", bundle.sim, overview.availability)
        )
    }

    // ------------------------------------------------------------------
    // SoC & CPU (+ GPU tab data lives in SocTelemetry.gpu)
    // ------------------------------------------------------------------

    fun socSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("soc")!!
        val soc = bundle.soc ?: return notCollected("soc", bundle.sim, bundle.pinned)
        val gpu = soc.gpu
        val (maxFreqValue, maxFreqUnit) = splitValueUnit(soc.maxFrequencyLabel)
        val (nodeValue, nodeUnit) = splitValueUnit(soc.processNode)
        val freqHistory = soc.allCores.firstOrNull()?.history60s?.map { it / 1000f }.orEmpty()
        val cpuRows = listOf(
            row("soc_name", "Model / codename", soc.modelCodename, info = "Main application processor integrating CPU, GPU, NPU, and modem."),
            row("soc_vendor", "Vendor", soc.vendorName),
            row("soc_cores", "Core count", "${soc.totalCores} cores · ${soc.clusterCount} clusters"),
            row("soc_clusters", "Clusters", soc.clusterSummaries.joinToString(" · ").ifBlank { DASH }),
            row("soc_fam", "Family", soc.microarchitecturePerCluster),
            row("soc_mode", "Mode & architecture", "${soc.cpuMode} · ${soc.machineArchitecture} · ${soc.abiSummary}"),
            row("soc_foundry", "Foundry and node", soc.foundryAndNode),
            row("soc_bogo", "BogoMIPS", soc.bogomips),
            row("soc_hw", "Hardware", soc.hardwareString)
        )
        val gpuRows = listOf(
            row("gpu_ren", "Model", gpu.renderer),
            row("gpu_ven", "Vendor", gpu.vendor),
            row(
                "gpu_gl", "OpenGL ES version",
                if (gpu.openGlDriverBuildAndDate != DASH) "${gpu.openGlEsVersion} · ${gpu.openGlDriverBuildAndDate}" else gpu.openGlEsVersion
            ),
            row("gpu_vk", "Vulkan version", gpu.vulkanVersion),
            row(
                "gpu_freq", "Live frequency",
                if (gpu.freqAndLoadLimited) DASH else "${gpu.currentFreqMhz} MHz",
                limited = gpu.freqAndLoadLimited
            )
        )
        val featureRows = listOf(
            row("soc_abi_prim", "Primary ABI", soc.abiList.firstOrNull() ?: DASH),
            row("soc_topo", "Cluster layout", soc.topologyClusters.joinToString(" · ") { it.title }.ifBlank { DASH }),
            row("soc_flags", "Instruction sets", soc.instructionSets.joinToString(", ").ifBlank { DASH })
        )
        val advanced = buildList {
            if (soc.sharedL3Label != DASH) add(row("soc_l3", "Shared L3 cache", soc.sharedL3Label))
            if (soc.revisionPerCluster != DASH) add(row("soc_rev", "Revision per cluster", soc.revisionPerCluster))
        }
        return applyAvailability(
            base(
                ident, "${soc.totalCores} cores", null,
                "${soc.chipsetName} · ${soc.architecturePill}",
                "${soc.totalCores} cores · ${soc.chipsetName}"
            ).copy(
                summaryStats = listOf(
                    metric("soc_clock", "Max frequency", maxFreqValue, maxFreqUnit, freqHistory),
                    metric("soc_node", "Process node", nodeValue, nodeUnit, listOf(0f)),
                    metric("soc_abi", "ABIs", soc.abiSummary, "", listOf(0f))
                ),
                capabilityChips = soc.instructionSets.take(10),
                specGroups = listOf(
                    group(
                        "soc_sil", "Processor Details", cpuRows, subTab = "CPU",
                        infoTitle = "System-on-Chip topology",
                        infoBody = "Modern mid-range chips split work across Prime, Performance, and Efficiency cores to balance burst speed and thermal headroom."
                    ),
                    group("soc_gpu", "Graphics Core", gpuRows, subTab = "GPU"),
                    group("soc_feat", "ABI & Topology", featureRows, subTab = "Features")
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("soc", bundle.sim, soc.availability)
        )
    }

    fun gpuSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("gpu")!!
        val soc = bundle.soc ?: return notCollected("gpu", bundle.sim, bundle.pinned)
        val gpu = soc.gpu
        val limited = gpu.freqAndLoadLimited
        val loadValue = if (limited) DASH else "${gpu.loadPercent.roundToInt()}"
        val chips = buildList {
            add("Vulkan ${gpu.vulkanVersion}")
            add("OpenGL ES ${gpu.openGlEsVersion}")
            addAll(gpu.vulkanFeatureFlags.take(4))
        }
        val rows = listOf(
            row("gpu_vendor", "Renderer", gpu.renderer),
            row("gpu_vulkan", "Vulkan API", if (gpu.vulkanFeatureFlags.isNotEmpty()) "${gpu.vulkanVersion} · ${gpu.vulkanFeatureFlags.joinToString(", ")}" else gpu.vulkanVersion),
            row("gpu_gles", "OpenGL ES", gpu.openGlEsVersion),
            row("gpu_vram", "Unified shader pool", "Shared system memory", limited = true)
        )
        val advanced = buildList {
            if (gpu.extensions.isNotEmpty()) add(row("gpu_ext", "GL extensions", "${gpu.extensions.size} extensions reported"))
            if (gpu.maxFreqMhz > 0) add(row("gpu_max", "Max frequency", "${gpu.maxFreqMhz} MHz"))
        }
        return applyAvailability(
            base(
                ident, loadValue, if (limited) null else "%",
                "${gpu.renderer} · Vulkan ${gpu.vulkanVersion} · OpenGL ES ${gpu.openGlEsVersion}",
                "Vulkan ${gpu.vulkanVersion} · ${if (limited) "load not reported" else "$loadValue% utilization"}"
            ).copy(
                summaryStats = listOf(
                    metric("gpu_util", "GPU load", loadValue, "%", gpu.loadHistory60s, limited),
                    metric(
                        "gpu_clk", "Shader clock",
                        if (limited) DASH else "${gpu.currentFreqMhz}",
                        "MHz", gpu.freqHistory60s, limited
                    )
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group(
                        "gpu_core", "Graphics Pipeline", rows,
                        infoTitle = "Graphics APIs",
                        infoBody = "Vulkan provides low-overhead GPU access for 3D rendering and HWUI compositing."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("gpu", bundle.sim, soc.availability)
        )
    }

    // ------------------------------------------------------------------
    // Memory
    // ------------------------------------------------------------------

    fun memorySpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("memory")!!
        val mem = bundle.memory ?: return notCollected("memory", bundle.sim, bundle.pinned)
        val ramUnknown = mem.ramTypeAndSpeed == DASH
        val usedPct = if (mem.totalGb > 0f) (mem.usedGb / mem.totalGb * 100f).roundToInt() else 0
        val stats = buildList {
            add(metric("mem_used", "Used RAM", fmt1(mem.usedGb), "GB", mem.usedHistory60s))
            if (mem.zramEnabled) {
                add(metric("mem_zram", "zRAM swap", fmt1(mem.zramSizeGb), "GB", listOf(mem.zramSizeGb)))
            } else if (mem.swapTotalGb > 0f) {
                add(metric("mem_swap", "Swap", fmt1(mem.swapTotalGb), "GB", listOf(mem.swapTotalGb)))
            }
        }
        val chips = buildList {
            if (mem.zramEnabled) add("zRAM ${mem.zramAlgorithm}")
            if (mem.isLowRamDevice) add("Low-RAM device")
        }
        val rows = listOf(
            row("mem_total", "Total", "${fmt2(mem.totalGb)} GB"),
            row("mem_used_row", "Used", "${fmt2(mem.usedGb)} GB ($usedPct%)"),
            row("mem_cached_row", "Cached", "${fmt2(mem.cachedGb)} GB"),
            row("mem_free_row", "Free", "${fmt2(mem.freeGb)} GB"),
            row("mem_avail_row", "Available", "${fmt2(mem.availableGb)} GB"),
            row(
                "mem_zram_row", "ZRAM",
                if (mem.zramEnabled) "On · ${fmt1(mem.zramSizeGb)} GB (${mem.zramAlgorithm} · ${mem.zramRatio})" else "Off"
            ),
            row("mem_swap_row", "Swap", "${fmt2(mem.swapUsedGb)} / ${fmt2(mem.swapTotalGb)} GB used"),
            row("mem_heap_row", "Heap limits", "${mem.memoryClassMb} MB normal · ${mem.largeMemoryClassMb} MB large"),
            row("mem_ram_spec", "RAM spec", mem.ramTypeAndSpeed, limited = ramUnknown),
            row(
                "mem_int_storage", "Internal storage",
                "${fmt1(mem.internalStorageUsedGb)} / ${fmt1(mem.internalStorageTotalGb)} GB used · ${mem.internalStoragePrimaryMount}"
            )
        )
        return applyAvailability(
            base(
                ident, "${fmt1(mem.usedGb)} / ${fmt1(mem.totalGb)}", "GB used",
                if (ramUnknown) "${fmt1(mem.totalGb)} GB total · RAM type not reported by Android" else "${fmt1(mem.totalGb)} GB total · ${mem.ramTypeAndSpeed}",
                "${fmt1(mem.totalGb)} GB · ${fmt1(mem.usedGb)} GB used"
            ).copy(
                summaryStats = stats,
                capabilityChips = chips,
                specGroups = listOf(
                    group(
                        "mem_bank", "RAM Breakdown", rows,
                        infoTitle = "Physical vs usable RAM",
                        infoBody = "Part of DRAM is reserved for modem, camera ISP, and secure enclave firmware before Android sees the usable total."
                    )
                )
            ),
            effectiveAvailability("memory", bundle.sim, mem.availability)
        )
    }

    // ------------------------------------------------------------------
    // Storage & Mounts
    // ------------------------------------------------------------------

    fun storageSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("storage")!!
        val storage = bundle.storage ?: return notCollected("storage", bundle.sim, bundle.pinned)
        val typeUnknown = storage.storageTypeLimitedLabel == DASH
        // W10.1b — no free-space field on the telemetry: free = total − used.
        val internalFreeGb = (storage.internalTotalGb - storage.internalUsedGb).coerceAtLeast(0f)
        val dataMount = storage.mounts.firstOrNull { it.mountPoint == "/data" }
        val chips = buildList {
            if (!typeUnknown) add(storage.storageTypeLimitedLabel)
            storage.mounts.filter { !it.isPseudo }.map { it.filesystem }.distinct().take(3).forEach { add(it) }
            if (storage.activeSlot.isNotBlank()) add("Slot ${storage.activeSlot}")
        }
        val storageRows = listOf(
            row("sto_type", "Storage type", storage.storageTypeLimitedLabel, limited = typeUnknown, info = storage.storageTypeExplanation),
            row("sto_cap", "Capacity variant", "${fmtSmart(storage.internalTotalGb)} GB"),
            row("sto_fs", "Userdata filesystem", dataMount?.filesystem ?: DASH, limited = dataMount == null),
            row(
                "sto_sd", "SD card",
                if (storage.sdCardPresent) "${storage.sdCardLabel} · ${fmt1(storage.sdUsedGb)} / ${fmt1(storage.sdTotalGb)} GB" else "No SD card",
                unsupported = !storage.sdCardPresent
            )
        )
        val mountRows = storage.mounts.filter { !it.isPseudo }.map { mount ->
            val size = if (mount.totalGb != null && mount.usedGb != null) {
                " · ${fmt1(mount.usedGb!!)} / ${fmt1(mount.totalGb!!)} GB"
            } else {
                ""
            }
            row(
                "sto_mnt_${mount.id}", mount.mountPoint,
                "${mount.device} · ${mount.filesystem} · ${if (mount.isReadWrite) "rw" else "ro"}$size"
            )
        }
        val partitionRows = storage.partitions.map { part ->
            row(
                "sto_part_${part.id}", part.name,
                "${part.sizeLabel} · slot ${part.slotSuffix} · ${part.filesystem}" +
                    if (part.isDynamic) " · dynamic" else ""
            )
        }
        return applyAvailability(
            base(
                ident, fmtSmart(internalFreeGb), "GB",
                if (typeUnknown) "Free of ${fmtSmart(storage.internalTotalGb)} GB · storage type not reported" else "Free of ${fmtSmart(storage.internalTotalGb)} GB ${storage.storageTypeLimitedLabel}",
                "${fmtSmart(storage.internalTotalGb)} GB · ${fmtSmart(internalFreeGb)} GB free"
            ).copy(
                summaryStats = listOf(
                    metric("sto_free", "Free space", fmtSmart(internalFreeGb), "GB", listOf(internalFreeGb)),
                    metric("sto_used", "Used space", fmtSmart(storage.internalUsedGb), "GB", listOf(storage.internalUsedGb))
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group("sto_flash", "Flash Controller", storageRows, subTab = "Storage"),
                    group("sto_mounts", "Mounts", mountRows, subTab = "Mounts"),
                    group("sto_parts", "Partitions", partitionRows, subTab = "Partitions")
                )
            ),
            effectiveAvailability("storage", bundle.sim, storage.availability)
        )
    }

    // ------------------------------------------------------------------
    // Thermal
    // ------------------------------------------------------------------

    fun thermalSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("thermal")!!
        val thermal = bundle.thermal ?: return notCollected("thermal", bundle.sim, bundle.pinned)
        val hottest = thermal.zones.filter { !it.isUnreadable }.maxByOrNull { it.tempC }
        val hottestHistory = hottest?.history60s.orEmpty()
        val batteryZone = thermal.zones.firstOrNull { it.group == ThermalZoneGroup.BATTERY }
        val severity = thermal.severity
        val stats = buildList {
            add(metric("thm_skin", "Hottest zone", fmt1(thermal.highestTempC), "°C", hottestHistory))
            add(metric("thm_bat", "Battery pack", fmt1(thermal.batteryTempC), "°C", batteryZone?.history60s.orEmpty()))
            if (thermal.headroomFraction >= 0f) {
                add(metric("thm_head", "Headroom", fmt2(thermal.headroomFraction), "", listOf(thermal.headroomFraction)))
            }
        }
        val zoneRows = listOf(
            row("thm_stat", "Thermal status", severity.label),
            row("thm_headroom", "Headroom forecast", thermal.headroomForecast, limited = thermal.headroomFraction < 0f),
            row(
                "thm_hottest", "Hottest zone",
                if (thermal.hottestZoneName.isNotBlank()) "${thermal.hottestZoneName} · ${fmt1(thermal.highestTempC)}°C" else DASH
            ),
            row("thm_bat_row", "Battery temperature", "${fmt1(thermal.batteryTempC)}°C"),
            row(
                "thm_zones", "Thermal zones",
                "${thermal.zones.count { !it.isUnreadable }} of ${thermal.zones.size} readable",
                limited = thermal.zonesUnreadable
            )
        )
        val limitRows = if (thermal.headroomThresholds.isNotEmpty()) {
            val labels = listOf("Light threshold", "Moderate threshold", "Severe threshold")
            thermal.headroomThresholds.mapIndexed { idx, value ->
                row("thm_thr_$idx", labels.getOrElse(idx) { "Threshold ${idx + 1}" }, fmt2(value))
            }
        } else {
            listOf(row("thm_thr_none", "Headroom thresholds", "Not reported by this device", limited = true))
        }
        val advanced = if (thermal.throttlingEvents.isNotEmpty()) {
            listOf(row("thm_events", "Throttling events", "${thermal.throttlingEvents.size} recorded"))
        } else {
            emptyList()
        }
        return applyAvailability(
            base(
                ident, fmt1(thermal.highestTempC), "°C",
                if (thermal.hottestZoneName.isNotBlank()) "${thermal.hottestZoneName} · ${severity.label}" else severity.label,
                "${fmt1(thermal.highestTempC)}°C · ${severity.label}"
            ).copy(
                summaryStats = stats,
                capabilityChips = listOf(
                    if (severity == ThermalSeverityLevel.NONE) "No throttling" else "${severity.label} throttling"
                ),
                specGroups = listOf(
                    group(
                        "thm_zones", "Thermal Zones", zoneRows, subTab = "Zones",
                        infoTitle = "Thermal throttling",
                        infoBody = "Android lowers peak boost clocks progressively when skin or battery sensors cross safety thresholds."
                    ),
                    group("thm_limits", "Mitigation Thresholds", limitRows, subTab = "Limits")
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("thermal", bundle.sim, thermal.availability)
        )
    }

    // ------------------------------------------------------------------
    // Device Identity
    //
    // IMEI rows come ONLY from the user-entered ImeiStore (via the
    // bundle) — TelephonyManager.getImei is never called, and an empty
    // store reads "—", never a fabricated number. The serial is a
    // best-effort Build.getSerial() read in the repository (needs
    // READ_PHONE_STATE); without it the row reads "—".
    // ------------------------------------------------------------------

    fun deviceIdSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("device_id")!!
        val system = bundle.system ?: return notCollected("device_id", bundle.sim, bundle.pinned)
        val socCode = bundle.soc?.socCode ?: DASH
        val hero = socCode.substringBefore(" · ").takeIf { it != DASH } ?: system.platform
        val api = system.apiLevel.toIntOrNull()
        val rows = listOf(
            row("dev_model", "Model code", system.model),
            row("dev_brand", "Brand & model", "${system.brand} ${system.model}"),
            row(
                "dev_board", "Board / Platform",
                "${system.hardwareBoard} · ${system.hardwareString}" +
                    if (system.platform != DASH) " · ${system.platform}" else ""
            ),
            row("dev_serial", "Hardware serial", bundle.serial, sensitive = true, limited = bundle.serial == DASH),
            row("dev_imei1", "IMEI 1", bundle.imei.imei1.ifBlank { DASH }, sensitive = true),
            row("dev_imei2", "IMEI 2", bundle.imei.imei2.ifBlank { DASH }, sensitive = true)
        )
        val advanced = buildList {
            if (system.bootloaderVersion != DASH) add(row("dev_bl", "Bootloader", system.bootloaderVersion))
            add(row("dev_treble", "Treble / A-B", "${system.trebleStatus} · ${system.abUpdatesStatus}"))
        }
        return applyAvailability(
            base(
                ident, hero, null,
                "${system.manufacturer} ${system.model}",
                "Model, board, serial & IMEI"
            ).copy(
                summaryStats = listOf(
                    metric("dev_up", "Uptime", shortUptime(system.uptimeLabel), "", listOf(0f)),
                    metric("dev_api", "Android API", system.apiLevel, "", api?.let { listOf(it.toFloat()) } ?: listOf(0f))
                ),
                capabilityChips = listOf("Android ${system.androidVersion}", "API ${system.apiLevel}", system.oemSkin).filter { it != DASH },
                specGroups = listOf(
                    group(
                        "dev_hw_id", "Board & Hardware IDs", rows,
                        infoTitle = "Protected identifiers",
                        infoBody = "IMEI and hardware serial numbers are sensitive identifiers masked by default and excluded from reports unless you opt in."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("device_id", bundle.sim, system.availability)
        )
    }

    // ------------------------------------------------------------------
    // System (os_build)
    // ------------------------------------------------------------------

    fun osBuildSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("os_build")!!
        val system = bundle.system ?: return notCollected("os_build", bundle.sim, bundle.pinned)
        val api = system.apiLevel.toIntOrNull()
        val featureSummary = system.deviceFeatures.groupBy { it.category }
            .entries.sortedBy { it.key.name }
            .joinToString(" · ") { "${it.key.label} ${it.value.size}" }
            .ifBlank { DASH }
        val chips = buildList {
            add("SELinux ${system.selinuxMode}")
            if ("Enabled" in system.trebleStatus) add("Project Treble")
            if ("A/B" in system.abUpdatesStatus) add("A/B Seamless")
        }
        val rows = listOf(
            row("os_model", "Brand & model", "${system.brand} ${system.model}"),
            row("os_kver", "Kernel version", system.kernelVersion),
            row("os_art", "Java VM", system.javaVm),
            row("os_selinux", "SELinux mode", system.selinuxMode),
            row("os_patch", "Security patch", system.securityPatch),
            row("os_baseband", "Baseband version", system.basebandVersion),
            row("os_gps_fw", "GPS firmware version", system.gpsFirmwareVersion, limited = system.gpsFirmwareVersion == DASH),
            row("os_features", "Device features (${system.deviceFeatures.size})", featureSummary),
            row("os_root", "Root status", "${system.rootStatusLabel} · ${system.rootConfidenceLabel}"),
            row("os_bootloader", "Bootloader state", system.bootloaderState)
        )
        val advanced = buildList {
            if (system.playSystemUpdate != DASH) add(row("os_bionic", "Play system update", system.playSystemUpdate))
            add(row("os_page", "A/B seamless updates", system.abUpdatesStatus))
            add(row("os_enc", "Encryption", system.encryptionType))
        }
        return applyAvailability(
            base(
                ident, system.heroTitle, null,
                "${system.oemSkin} · ${system.codename}",
                "${system.heroTitle} · ${system.oemSkin}"
            ).copy(
                summaryStats = listOf(
                    metric("os_api", "Android API", system.apiLevel, system.codename, api?.let { listOf(it.toFloat()) } ?: listOf(0f))
                ),
                capabilityChips = chips,
                specGroups = listOf(group("os_kernel", "Software & Kernel", rows)),
                advancedSpecs = advanced
            ),
            effectiveAvailability("os_build", bundle.sim, system.availability)
        )
    }

    // ------------------------------------------------------------------
    // Codecs & DRM
    // ------------------------------------------------------------------

    private fun mimeShortLabel(mime: String, isEncoder: Boolean): String {
        val kind = if (isEncoder) "encoder" else "decoder"
        return when (mime.lowercase(Locale.US)) {
            "video/av01" -> "AV1 $kind"
            "video/hevc" -> "HEVC (H.265) $kind"
            "video/avc" -> "H.264 AVC $kind"
            "video/vp9" -> "VP9 $kind"
            "video/vp8" -> "VP8 $kind"
            "video/mp4v-es" -> "MPEG-4 $kind"
            "video/3gpp" -> "H.263 $kind"
            "audio/mp4a-latm" -> "AAC $kind"
            "audio/opus" -> "Opus $kind"
            "audio/vorbis" -> "Vorbis $kind"
            "audio/flac" -> "FLAC $kind"
            "audio/mpeg" -> "MP3 $kind"
            "audio/raw" -> "PCM $kind"
            else -> "$mime $kind"
        }
    }

    fun drmSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("drm")!!
        val codecs = bundle.codecs ?: return notCollected("drm", bundle.sim, bundle.pinned)
        val level = codecs.widevineSecurityLevel
        val hwVideo = codecs.codecs.filter { it.isVideo && it.isHardware }
        val hwAudio = codecs.codecs.filter { !it.isVideo && it.isHardware }
        val chips = buildList {
            if (level != DASH) add("Widevine $level")
            if (hwVideo.any { it.mimeType.equals("video/av01", ignoreCase = true) }) add("AV1 HW")
            if (hwVideo.any { it.mimeType.equals("video/hevc", ignoreCase = true) && it.profilesAndLevels.any { p -> "10" in p } }) add("HEVC 10-bit")
            if (hwVideo.any { it.mimeType.equals("video/vp9", ignoreCase = true) && it.profilesAndLevels.any { p -> "Profile 2" in p } }) add("VP9 Profile 2")
            if (codecs.spatializerSupported) add("Spatial Audio")
        }
        val videoRows = if (hwVideo.isEmpty()) {
            listOf(row("cod_none", "Hardware video codecs", "None reported", limited = true))
        } else {
            hwVideo.map { codec ->
                row(
                    "cod_${codec.id}", mimeShortLabel(codec.mimeType, codec.isEncoder),
                    "${codec.name} · ${codec.maxResolutionOrRate}"
                )
            }
        }
        val audioRows = if (hwAudio.isEmpty()) {
            listOf(row("cod_anone", "Hardware audio codecs", "None reported", limited = true))
        } else {
            hwAudio.map { codec ->
                row(
                    "cod_${codec.id}", mimeShortLabel(codec.mimeType, codec.isEncoder),
                    "${codec.name} · ${codec.maxResolutionOrRate}"
                )
            }
        }
        val drmRows = listOf(
            row(
                "drm_wv_sec", "Widevine CDM security level",
                if (level == "L1") "L1 (Hardware TEE)" else level
            ),
            row("drm_wv_ver", "Widevine version", codecs.widevineVersion),
            row("drm_wv_vendor", "Widevine vendor", codecs.widevineVendor),
            row("drm_hdcp", "Max HDCP level", codecs.widevineMaxHdcp, limited = codecs.widevineMaxHdcp == DASH),
            row("drm_clearkey", "ClearKey CDM", "${codecs.clearKeyVersion} · ${codecs.clearKeyStatus}"),
            row("drm_playready", "PlayReady", codecs.playReadyStatus ?: "Not supported", unsupported = codecs.playReadyStatus == null)
        )
        val deviceRows = buildList {
            codecs.audioDevices.forEach { device ->
                val rates = if (device.sampleRates.isNotEmpty()) " · ${device.sampleRates.joinToString(", ")}" else ""
                add(row("aud_${device.id}", device.name, "${device.kindLabel} · ${device.channels} · ${device.encodingSummary}$rates"))
            }
            add(row("aud_spat", "Spatializer", codecs.spatializerDetails))
        }
        val advanced = buildList {
            // The Widevine system ID is a persistent device identifier:
            // sensitive, so reports omit it unless the switch is on.
            if (codecs.widevineSystemId != DASH) {
                add(row("drm_sysid", "Widevine System ID", codecs.widevineSystemId, sensitive = true))
            }
            if (codecs.audioCapabilitiesSummary != DASH) {
                add(row("drm_aud_cap", "Output capabilities", codecs.audioCapabilitiesSummary))
            }
        }
        return applyAvailability(
            base(
                ident, level, if (level == DASH) null else "Widevine",
                "HDCP ${codecs.widevineMaxHdcp} · ${hwVideo.size} hardware video codecs · " +
                    if (codecs.spatializerSupported) "Spatial audio" else "No spatial audio",
                "Widevine $level · ${hwVideo.size} hardware video codecs"
            ).copy(
                summaryStats = listOf(
                    metric("drm_lvl", "Widevine", level, "HDCP ${codecs.widevineMaxHdcp}", listOf(0f)),
                    metric("drm_hw", "Hardware codecs", "${hwVideo.size + hwAudio.size}", "codecs", listOf((hwVideo.size + hwAudio.size).toFloat()))
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group("drm_codec_list", "Hardware Video Codecs", videoRows, subTab = "Video"),
                    group("drm_audio_list", "Audio Codecs", audioRows, subTab = "Audio"),
                    group(
                        "drm_cdm", "Content Decryption", drmRows, subTab = "DRM",
                        infoTitle = "Widevine security levels",
                        infoBody = "L1 performs key decryption and video decoding inside the Trusted Execution Environment (TEE) so HD & 4K streams play cleanly."
                    ),
                    group("drm_aud_dev", "Audio Output Routing", deviceRows, subTab = "Audio devices")
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("drm", bundle.sim, codecs.availability)
        )
    }

    // ------------------------------------------------------------------
    // Components
    // ------------------------------------------------------------------

    fun componentsSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("components")!!
        val comp = bundle.components ?: return notCollected("components", bundle.sim, bundle.pinned)
        val needsRoot = comp.components.count { it.state == HardwareDetectionState.NEEDS_ROOT }
        val notDetected = comp.components.count { it.state == HardwareDetectionState.NOT_DETECTED }
        val rows = comp.components.map { item ->
            when (item.state) {
                HardwareDetectionState.NEEDS_ROOT -> row(item.id, item.label, "Needs root", limited = true)
                HardwareDetectionState.NOT_DETECTED -> row(item.id, item.label, "Not detected", unsupported = true)
                HardwareDetectionState.DETECTED -> row(item.id, item.label, item.detectedValue, limited = item.isLimited)
            }
        }
        val advanced = buildList {
            if (comp.busDevices.isNotEmpty()) {
                val shown = comp.busDevices.take(3).joinToString(", ") { "${it.busType}: ${it.name} (${it.driverName})" }
                val extra = if (comp.busDevices.size > 3) " · +${comp.busDevices.size - 3} more" else ""
                add(row("cmp_bus", "I2C / SPI buses", "${comp.busDevices.size} devices enumerated · $shown$extra"))
            }
            if (comp.unknownNodes.isNotEmpty()) {
                add(row("cmp_unknown", "Unknown nodes (${comp.unknownNodes.size})", comp.unknownNodes.joinToString(", ")))
            }
        }
        return applyAvailability(
            base(
                ident, "Detected ${comp.detectedCount} of ${comp.totalCount}", null,
                "Hardware blocks · $needsRoot need root · $notDetected not detected",
                "Detected ${comp.detectedCount} of ${comp.totalCount} · I2C & SPI buses"
            ).copy(
                summaryStats = listOf(
                    metric("cmp_det", "Detected blocks", "${comp.detectedCount}", "of ${comp.totalCount}", listOf(comp.detectedCount.toFloat()))
                ),
                capabilityChips = comp.components.filter { it.state == HardwareDetectionState.DETECTED }.map { it.category }.distinct().take(4),
                specGroups = listOf(
                    group(
                        "cmp_board", "Detected Hardware Blocks", rows,
                        infoTitle = "Sysfs & root probing",
                        infoBody = "Android isolates /sys and I2C/SPI kernel nodes from standard apps. Blocks without public HAL exposure are tagged Needs root."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("components", bundle.sim, comp.availability)
        )
    }

    // ------------------------------------------------------------------
    // Security & TEE
    //
    // Only what the platform exposes: Verified Boot / SELinux /
    // encryption / root heuristic from the System reader, StrongBox +
    // fingerprint from PackageManager, biometric class from
    // BiometricManager. KeyMint version, RKP and Gatekeeper have no
    // public API and are omitted — never claimed.
    // ------------------------------------------------------------------

    fun securitySpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("security")!!
        val system = bundle.system ?: return notCollected("security", bundle.sim, bundle.pinned)
        val inputs = bundle.security
        val locked = system.bootloaderState.startsWith("Locked")
        val hero = when {
            inputs?.strongBoxSupported == true -> "StrongBox"
            locked -> "Locked"
            system.bootloaderState.startsWith("Unlocked") -> "Unlocked"
            else -> DASH
        }
        val chips = buildList {
            if (locked) add("Verified Boot")
            if (inputs?.strongBoxSupported == true) add("StrongBox")
            if ("ile-based" in system.encryptionType || "FBE" in system.encryptionType) add("File-based encryption")
        }
        val patchAge = inputs?.patchAgeDays ?: -1L
        val rows = listOf(
            row("sec_avb", "Verified Boot state", system.bootloaderState),
            row("sec_tee", "Trusted environment", if (inputs?.strongBoxSupported == true) "StrongBox secure element" else "TEE (KeyMint)"),
            row(
                "sec_sb", "StrongBox Keystore",
                if (inputs == null) DASH else if (inputs.strongBoxSupported) "Supported" else "Not present",
                limited = inputs == null
            ),
            row("sec_bio", "Biometric Class", inputs?.biometricClass ?: DASH, limited = inputs == null),
            row(
                "sec_fp", "Fingerprint hardware",
                if (inputs == null) DASH else if (inputs.fingerprintSupported) "Present" else "Not present",
                limited = inputs == null
            ),
            row("sec_selinux", "SELinux mode", system.selinuxMode),
            row("sec_enc", "Encryption", system.encryptionType),
            row("sec_root", "Root status", "${system.rootStatusLabel} · ${system.rootConfidenceLabel}"),
            row(
                "sec_patch", "Security patch",
                if (patchAge >= 0) "${system.securityPatch} · $patchAge days ago" else system.securityPatch
            )
        )
        val advanced = listOf(
            row("sec_treble", "Project Treble", system.trebleStatus),
            row("sec_ab", "A/B updates", system.abUpdatesStatus)
        )
        return applyAvailability(
            base(
                ident, hero, null,
                "${system.bootloaderState} · SELinux ${system.selinuxMode}",
                "Verified Boot · SELinux ${system.selinuxMode}"
            ).copy(
                summaryStats = listOf(
                    metric("sec_patch_age", "Patch age", if (patchAge >= 0) "$patchAge" else DASH, "days", listOf(patchAge.coerceAtLeast(0).toFloat())),
                    metric("sec_bio_m", "Biometric", inputs?.biometricClass ?: DASH, "", listOf(0f))
                ),
                capabilityChips = chips,
                specGroups = listOf(group("sec_trust", "Hardware Trust Root", rows)),
                advancedSpecs = advanced
            ),
            effectiveAvailability("security", bundle.sim, system.availability)
        )
    }

    // ------------------------------------------------------------------
    // Cameras
    // ------------------------------------------------------------------

    fun cameraSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("camera")!!
        val cam = bundle.camera ?: return notCollected("camera", bundle.sim, bundle.pinned)
        if (cam.logicalCameraCount == 0 || cam.lenses.isEmpty()) {
            return applyAvailability(
                base(
                    ident, DASH, null, cam.headlineSummary,
                    cam.headlineSummary
                ).copy(
                    specGroups = listOf(
                        group("cam_none", "Cameras", listOf(row("cam_none_row", "Cameras", cam.headlineSummary, unsupported = true)))
                    )
                ),
                effectiveAvailability("camera", bundle.sim, cam.availability)
            )
        }
        val first = cam.lenses.first()
        val (resValue, resUnit) = splitValueUnit(first.summaryResolutionMp)
        val (focalValue, focalUnit) = splitValueUnit(first.summaryFocalLength)
        val chips = buildList {
            cam.lenses.map { it.supportLevel.label }.distinct().forEach { add(it) }
            if (cam.lenses.any { "RAW" in it.rawSupport.uppercase(Locale.US) }) add("RAW DNG")
            if (cam.lenses.any { "OIS" in it.stabilizationOisEis.uppercase(Locale.US) }) add("OIS")
        }
        val groups = cam.lenses.mapIndexed { index, lens ->
            val rows = buildList {
                if (index == 0 && cam.supportedSensors.isNotEmpty()) {
                    add(row("cam_sensors", "Supported sensors (${cam.supportedSensors.size})", cam.supportedSensors.joinToString(", ")))
                }
                add(row("cam_res", "Max resolution", lens.maxResolution))
                add(row("cam_ap", "Aperture & focal length", "${lens.apertures} · ${lens.focalLengthsWith35mmEq}"))
                add(row("cam_cfa", "Color filter array pattern", lens.colorFilterArrayPattern))
                add(row("cam_lvl", "Camera2 hardware level", lens.supportLevel.label))
                add(row("cam_raw", "RAW / Ultra HDR", "${lens.rawSupport} · ${lens.hdrModes}", limited = lens.rawSupport == DASH))
                add(row("cam_sensor", "Sensor size", lens.sensorSize))
                add(row("cam_pixel", "Pixel size", lens.pixelSizeNativeAndBinned))
                add(row("cam_stab", "Stabilization", lens.stabilizationOisEis))
                add(row("cam_af", "Focus", "${lens.afModes} · Min focus ${lens.minFocusDistance}"))
                add(row("cam_flash", "Flash", lens.flashSupport))
                add(row("cam_iso", "ISO range", lens.isoRange))
                add(row("cam_exp", "Exposure time range", lens.exposureTimeRange))
                add(row("cam_video", "Video resolutions & fps", lens.videoResolutionsAndFps))
                add(row("cam_fmt", "Image formats & sizes", lens.supportedImageFormatsAndSizes))
            }
            group("cam_${lens.camera2Id}", lens.chipLabel, rows)
        }
        val advanced = buildList {
            cam.lenses.firstOrNull()?.let { add(row("cam_ext", "Multi-camera sync", it.multiCameraInfo)) }
            cam.lenses.firstOrNull { it.facing.contains("Front", ignoreCase = true) }?.let { front ->
                add(row("cam_front", "Front sensor", "${front.summaryResolutionMp} · ${front.summaryAperture}"))
            }
        }
        return applyAvailability(
            base(
                ident, "${cam.logicalCameraCount}", "cameras",
                cam.headlineSummary,
                "${cam.logicalCameraCount} logical IDs · ${first.summaryResolutionMp}"
            ).copy(
                summaryStats = listOf(
                    metric("cam_res_mp", "Resolution", resValue, resUnit, listOf(resValue.toFloatOrNull() ?: 0f)),
                    metric("cam_ap", "Aperture", first.summaryAperture, "", listOf(0f)),
                    metric("cam_fl", "Focal length", focalValue, focalUnit, listOf(0f))
                ),
                capabilityChips = chips,
                specGroups = groups,
                advancedSpecs = advanced
            ),
            effectiveAvailability("camera", bundle.sim, cam.availability)
        )
    }

    // ------------------------------------------------------------------
    // Wi-Fi
    // ------------------------------------------------------------------

    fun wifiSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("wifi")!!
        val wifi = bundle.wifi ?: return notCollected("wifi", bundle.sim, bundle.pinned)
        // Disconnected telemetry carries SSID/IP "—" and 0 link speed;
        // either signal means "not connected" (txLinkMbps can be 0 on a
        // live connection on some drivers, so it is not the test).
        val connected = wifi.connectedSsid != DASH && wifi.ipAddress != DASH
        val heroValue = when {
            !wifi.wifiEnabled -> "Off"
            connected -> "${wifi.maxLinkMbps}"
            else -> DASH
        }
        val subtitle = when {
            !wifi.wifiEnabled -> "Wi-Fi off"
            connected -> "${wifi.wifiGeneration} · ${wifi.activeBand} · RSSI ${wifi.rssiDbm} dBm"
            else -> "Not connected"
        }
        val chips = buildList {
            add(wifi.wifiStandard)
            if (connected) add(wifi.activeBand)
            if (wifi.supportsWpa3) add("WPA3")
            if (wifi.supportsWifiDirect) add("Wi-Fi Direct")
            if (wifi.supports6GhzBand) add("6 GHz")
        }
        val noPerm = !wifi.hasNearbyPermission
        val rows = listOf(
            row("wifi_std", "Standard", wifi.wifiStandard),
            row(
                "wifi_band", "Channel width",
                if (wifi.channel > 0) "${wifi.channelWidth} · Channel ${wifi.channel} (${wifi.activeBand})" else wifi.channelWidth
            ),
            row("wifi_ssid", "Current SSID", wifi.connectedSsid, sensitive = true, limited = noPerm),
            row("wifi_bssid", "BSSID", wifi.bssid, sensitive = true, limited = noPerm),
            row("wifi_ip", "IP address", wifi.ipAddress, sensitive = true),
            row("wifi_ip6", "IPv6 address", wifi.ipv6Address, sensitive = true),
            row("wifi_gw", "Gateway", wifi.gateway, sensitive = true),
            row("wifi_dns", "DNS servers", wifi.dnsServers, sensitive = true),
            row("wifi_mask", "Subnet mask", wifi.subnetMask),
            row("wifi_mac", "Interface MAC", wifi.deviceMacNote, sensitive = true, info = wifi.deviceMacExplanation)
        )
        val advanced = buildList {
            if (wifi.capabilities.isNotEmpty()) {
                add(row("wifi_caps", "Capabilities", wifi.capabilities.joinToString(", ")))
            }
            add(
                row(
                    "wifi_nearby", "Nearby networks",
                    if (noPerm) "Needs location / nearby permission" else "${wifi.nearbyNetworks.size} in range",
                    limited = noPerm
                )
            )
        }
        return applyAvailability(
            base(
                ident, heroValue, if (connected) "Mbps" else null, subtitle,
                if (connected) "${wifi.wifiGeneration} · ${wifi.maxLinkMbps} Mbps" else subtitle
            ).copy(
                summaryStats = listOf(
                    metric("wifi_link", "Link speed", if (connected) "${wifi.maxLinkMbps}" else DASH, "Mbps", listOf(wifi.maxLinkMbps.toFloat())),
                    metric("wifi_rssi", "Signal", if (connected) "${wifi.rssiDbm}" else DASH, "dBm", listOf(wifi.rssiDbm.toFloat()), limited = !connected)
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group(
                        "wifi_assoc", "Active Association", rows,
                        infoTitle = "Wi-Fi privacy identifiers",
                        infoBody = "Network SSID and interface MAC address are masked by default and excluded from shared reports unless enabled."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("wifi", bundle.sim, wifi.availability)
        )
    }

    // ------------------------------------------------------------------
    // Network & SIM (+ NFC/UWB + satellite live in the same telemetry)
    // ------------------------------------------------------------------

    fun cellularSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("cellular")!!
        val net = bundle.networkSim ?: return notCollected("cellular", bundle.sim, bundle.pinned)
        val noPhonePerm = !net.hasPhoneStatePermission
        val subtitle = buildList {
            add(net.networkType)
            if (net.operatorName.isNotBlank()) add(net.operatorName)
            if (net.simSlots.size > 1) add("Dual SIM")
            if (net.esimSupported) add("eSIM")
        }.joinToString(" · ")
        val mobileRows = listOf(
            row("cell_band", "Active band", net.bandAndArfcn),
            row(
                "cell_sig", "Signal",
                if (net.hasSignal) "${net.signalDbm} dBm (${net.signalAsu} ASU)" else "No signal",
                limited = !net.hasSignal
            ),
            row("cell_op", "Operator", net.operatorName),
            row("cell_roam", "Roaming", if (net.isRoaming) "Yes" else "No"),
            row("cell_data", "Data state", net.dataState),
            row("cell_id", "Cell ID", net.cellId, sensitive = true, limited = noPhonePerm),
            row("cell_tac", "TAC / LAC", net.tacLac, sensitive = true, limited = noPhonePerm),
            row("cell_pci", "PCI", net.pci, sensitive = true, limited = noPhonePerm)
        )
        val simRows = buildList {
            net.simSlots.forEach { slot ->
                add(row("cell_sim_${slot.id}", slot.slotLabel, "${slot.carrier} · ${slot.state}"))
                if (slot.iccid.isNotBlank()) {
                    add(row("cell_iccid_${slot.id}", "${slot.slotLabel} ICCID", slot.iccid, sensitive = true, limited = noPhonePerm))
                }
                if (slot.phoneNumber.isNotBlank()) {
                    add(row("cell_phone_${slot.id}", "${slot.slotLabel} number", slot.phoneNumber, sensitive = true, limited = noPhonePerm))
                }
            }
            add(row("cell_esim", "eSIM", net.esimDetails, unsupported = !net.esimSupported))
            add(row("cell_imei1", "IMEI 1", bundle.imei.imei1.ifBlank { DASH }, sensitive = true))
            add(row("cell_imei2", "IMEI 2", bundle.imei.imei2.ifBlank { DASH }, sensitive = true))
        }
        val nfcRows = listOf(
            row(
                "cell_nfc", "NFC",
                if (!net.nfcSupported) "Not on this device" else if (net.nfcEnabled) "Enabled" else "Disabled",
                unsupported = !net.nfcSupported
            ),
            row("cell_nfc_ctrl", "NFC controller", net.nfcController),
            row("cell_hce", "Host Card Emulation", net.hceDetails),
            row("cell_se", "Secure element", net.secureElementLimited),
            row(
                "cell_uwb", "Ultra-Wideband (UWB)",
                if (net.uwbSupported) "Supported" else "Not on this device · ${net.uwbReason}",
                unsupported = !net.uwbSupported
            )
        )
        val satRows = listOf(
            row("cell_sat", "Satellite support", net.satelliteSupportedLabel, unsupported = !net.satelliteSupported),
            row("cell_sat_det", "Details", net.satelliteDetails)
        )
        val advanced = if (bundle.system?.basebandVersion != null && bundle.system.basebandVersion != DASH) {
            listOf(row("cell_base", "Baseband", bundle.system.basebandVersion))
        } else {
            emptyList()
        }
        return applyAvailability(
            base(
                ident, if (net.hasSignal) "${net.signalDbm}" else DASH, if (net.hasSignal) "dBm" else null,
                subtitle,
                "${net.networkType} · ${net.signalDbm} dBm"
            ).copy(
                summaryStats = listOf(
                    metric("cell_sig", "Signal", if (net.hasSignal) "${net.signalDbm}" else DASH, "dBm", listOf(net.signalDbm.toFloat()), limited = !net.hasSignal)
                ),
                capabilityChips = net.supportedNetworkTypes + (if (net.esimSupported) listOf("eSIM") else emptyList()),
                specGroups = listOf(
                    group("cell_radio", "Modem & Radio", mobileRows, subTab = "Mobile"),
                    group("cell_sim_grp", "SIM slots", simRows, subTab = "SIM"),
                    group("cell_nfc_grp", "NFC & UWB", nfcRows, subTab = "NFC & UWB"),
                    group("cell_sat_grp", "Satellite", satRows, subTab = "Satellite")
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("cellular", bundle.sim, net.availability)
        )
    }

    // ------------------------------------------------------------------
    // Bluetooth
    // ------------------------------------------------------------------

    fun bluetoothSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("bluetooth")!!
        val bt = bundle.bluetooth ?: return notCollected("bluetooth", bundle.sim, bundle.pinned)
        val versionUnknown = bt.btVersion == DASH || bt.btVersion == "Not reported"
        val hero = when {
            !bt.isEnabled -> "Off"
            versionUnknown -> "On"
            else -> "On · ${bt.btVersion}"
        }
        val chips = buildList {
            addAll(bt.supportedProfiles.take(6))
            if ("Supported" in bt.leAudioSupport) add("LE Audio")
        }
        val controllerRows = listOf(
            row("bt_addr", "Local BT MAC", bt.adapterAddressNote, info = bt.adapterAddressExplanation),
            row("bt_phy", "2M & Coded PHY", "${bt.le2mPhy} · ${bt.codedPhy}", limited = bt.le2mPhy == DASH && bt.codedPhy == DASH),
            row("bt_codecs", "A2DP / LE codecs", bt.supportedProfiles.joinToString(", ").ifBlank { DASH }, limited = bt.supportedProfiles.isEmpty()),
            row("bt_le_audio", "LE Audio", bt.leAudioSupport),
            row("bt_ext_adv", "Extended advertising", bt.extendedAdvertising)
        )
        val deviceRows = buildList {
            bt.connectedDevices.forEach { device ->
                val detail = buildList {
                    add("Connected")
                    addAll(device.profiles)
                    device.activeCodec?.let { add(it) }
                    device.batteryPercent?.let { add("$it% battery") }
                    device.rssiDbm?.let { add("${it} dBm") }
                }.joinToString(" · ")
                add(row("bt_dev_${device.id}", device.name, detail))
            }
            bt.pairedDevices.filter { paired -> bt.connectedDevices.none { it.id == paired.id } }.forEach { device ->
                add(row("bt_dev_${device.id}", device.name, "Paired · ${device.profiles.joinToString(", ")}"))
            }
            if (bt.connectedDevices.isEmpty() && bt.pairedDevices.isEmpty()) {
                add(row("bt_dev_none", "Devices", "No paired devices"))
            }
        }
        return applyAvailability(
            base(
                ident, hero, null,
                "${bt.adapterName} · ${bt.connectedDevices.size} connected · ${bt.pairedDevices.size} paired",
                "On · ${if (versionUnknown) "version not reported" else bt.btVersion} · ${bt.connectedDevices.size} connected"
            ).copy(
                summaryStats = listOf(
                    metric("bt_ver", "Host stack", if (versionUnknown) DASH else bt.btVersion, "", listOf(0f)),
                    metric("bt_conn", "Connected", "${bt.connectedDevices.size}", "devices", listOf(bt.connectedDevices.size.toFloat()))
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group("bt_ctrl", "Controller & Codecs", controllerRows),
                    group("bt_devs", "Devices", deviceRows)
                ),
                advancedSpecs = listOf(row("bt_le", "LE support", bt.leSupport))
            ),
            effectiveAvailability("bluetooth", bundle.sim, bt.availability)
        )
    }

    // ------------------------------------------------------------------
    // NFC & UWB (same telemetry as cellular)
    // ------------------------------------------------------------------

    fun nfcUwbSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("nfc_uwb")!!
        val net = bundle.networkSim ?: return notCollected("nfc_uwb", bundle.sim, bundle.pinned)
        val hero = when {
            net.hceSupported -> "HCE"
            net.nfcSupported -> "NFC"
            else -> DASH
        }
        val chips = buildList {
            if (net.hceSupported) add("HCE")
            if (net.uwbSupported) add("UWB")
        }
        val rows = listOf(
            row("nfc_ctrl", "NFC controller", net.nfcController),
            row(
                "nfc_state", "NFC state",
                if (!net.nfcSupported) "Not on this device" else if (net.nfcEnabled) "Enabled · polling" else "Disabled",
                unsupported = !net.nfcSupported
            ),
            row("nfc_sec", "Secure NFC", net.secureElementLimited),
            row("nfc_hce", "Host Card Emulation", net.hceDetails),
            row(
                "uwb_hw", "Ultra-Wideband (UWB)",
                if (net.uwbSupported) "Supported" else "Not on this device · ${net.uwbReason}",
                unsupported = !net.uwbSupported
            )
        )
        return applyAvailability(
            base(
                ident, hero, null,
                "${net.nfcController} · UWB ${if (net.uwbSupported) "present" else "not present"}",
                "NFC ${if (net.nfcEnabled) "on" else "off"} · UWB ${if (net.uwbSupported) "present" else "not present"}"
            ).copy(
                summaryStats = listOf(
                    metric(
                        "nfc_state", "NFC stack",
                        if (!net.nfcSupported) DASH else if (net.nfcEnabled) "Active" else "Off",
                        "", listOf(if (net.nfcEnabled) 1f else 0f)
                    )
                ),
                capabilityChips = chips,
                specGroups = listOf(group("nfc_hw", "Near-Field Hardware", rows))
            ),
            effectiveAvailability("nfc_uwb", bundle.sim, net.availability)
        )
    }

    // ------------------------------------------------------------------
    // Location (GNSS)
    // ------------------------------------------------------------------

    fun gnssSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("gnss")!!
        val gnss = bundle.gnss ?: return notCollected("gnss", bundle.sim, bundle.pinned)
        val usedBands = gnss.satellites.filter { it.usedInFix }.map { it.bandLabel }.distinct().joinToString(" + ")
        val chips = buildList {
            gnss.constellations.map { it.kind.label }.forEach { add(it) }
            if (gnss.isDualFrequency) add("Dual-frequency")
        }
        val rows = buildList {
            add(
                row(
                    "gnss_dual", "Dual-frequency",
                    if (usedBands.isNotBlank()) usedBands else DASH,
                    limited = usedBands.isBlank()
                )
            )
            gnss.capabilities.forEachIndexed { idx, capability ->
                val parts = capability.split(": ", limit = 2)
                add(row("gnss_cap_$idx", parts.getOrElse(0) { capability }, parts.getOrElse(1) { DASH }))
            }
            add(
                row(
                    "gnss_nav", "Constellations",
                    gnss.constellations.joinToString(", ") { "${it.kind.label}: ${it.inUse}/${it.inView}" }.ifBlank { DASH }
                )
            )
            add(row("gnss_fix", "Fix state", gnss.fixState))
            add(row("gnss_prov", "Provider status", gnss.providerStatus))
            if (gnss.hasFix) {
                add(row("gnss_acc", "Accuracy", "${fmt1(gnss.accuracyMeters)} m"))
                add(row("gnss_alt", "Altitude", "${fmt1(gnss.altitudeMeters)} m"))
                add(row("gnss_speed", "Speed", "${fmt1(gnss.speedMetersPerSec)} m/s"))
            }
            add(row("gnss_ttff", "Time to first fix", gnss.ttffMs?.let { "$it ms" } ?: DASH, limited = gnss.ttffMs == null))
            add(
                row(
                    "gnss_mock", "Mock location",
                    if (gnss.mockLocationDetected) "Detected — mock location app active" else "Not detected"
                )
            )
            add(
                row(
                    "gnss_coords", "Coordinates", gnss.coordinatesMaskedPreview,
                    sensitive = true, limited = !gnss.hasLocationPermission
                )
            )
        }
        return applyAvailability(
            base(
                ident, "${gnss.satsInUse} / ${gnss.satsInView}", "sats",
                if (gnss.hasFix) "${gnss.fixState} · ${fmt1(gnss.accuracyMeters)} m accuracy" else "${gnss.fixState} · ${gnss.satsInView} in view",
                "${gnss.fixState} · ${gnss.satsInUse} / ${gnss.satsInView} satellites"
            ).copy(
                summaryStats = listOf(
                    metric("gnss_sats", "Locked sats", "${gnss.satsInUse}", "in fix", listOf(gnss.satsInUse.toFloat()), limited = !gnss.hasFix)
                ),
                capabilityChips = chips,
                specGroups = listOf(group("gnss_rx", "Receiver Capabilities", rows))
            ),
            effectiveAvailability("gnss", bundle.sim, gnss.availability)
        )
    }

    // ------------------------------------------------------------------
    // Display
    // ------------------------------------------------------------------

    fun displaySpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("display")!!
        val screen = bundle.screen ?: return notCollected("display", bundle.sim, bundle.pinned)
        val (hdrMaxValue, hdrMaxUnit) = splitValueUnit(screen.hdrMaxLuminance)
        val panelEstimated = screen.panelTypeEstimated.contains("estimated", ignoreCase = true)
        val edidUnknown = screen.edidModel == "Not exposed"
        val rows = listOf(
            row("disp_res", "Resolution", screen.resolutionPx),
            row("disp_aspect", "Aspect ratio", screen.aspectRatioLabel),
            row("disp_diag", "Diagonal", screen.diagonalLabel),
            row("disp_dims", "Physical dimensions", screen.physicalDimensionsMm),
            row("disp_dpi", "Density", screen.densityLabel),
            row("disp_rr", "Refresh rate", screen.adaptiveVrrLabel, info = "Hardware VRR modes exposed via Display.Mode."),
            row("disp_panel_type", "Panel type", screen.panelTypeEstimated, limited = panelEstimated || screen.panelTypeEstimated == DASH, info = screen.panelTypeExplanation),
            row("disp_hdr", "HDR", screen.hdrFormats.joinToString(", ").ifBlank { DASH }),
            row("disp_edid", "EDID model", "${screen.edidModel} · ${screen.edidBuildDate}", limited = edidUnknown)
        )
        val advanced = buildList {
            addAll(screen.advancedSpecs)
            add(row("disp_wide", "Wide color gamut", screen.wideColorGamutLabel))
            if (screen.hdrMaxLuminance != DASH || screen.hdrAverageLuminance != DASH || screen.hdrMinLuminance != DASH) {
                add(
                    row(
                        "disp_lum", "HDR luminance",
                        "Max ${screen.hdrMaxLuminance} · Avg ${screen.hdrAverageLuminance} · Min ${screen.hdrMinLuminance}"
                    )
                )
            }
        }
        return applyAvailability(
            base(
                ident, "${screen.currentRefreshHz}", "Hz",
                screen.resolutionPx,
                "${screen.currentRefreshHz} Hz · ${screen.resolutionPx} · ${screen.colorGamuts.joinToString("/")}"
            ).copy(
                summaryStats = listOf(
                    metric("disp_hz", "Refresh rate", "${screen.currentRefreshHz}", "Hz", listOf(screen.currentRefreshHz.toFloat())),
                    metric("disp_nit", "Peak HDR", hdrMaxValue, hdrMaxUnit, listOf(hdrMaxValue.toFloatOrNull() ?: 0f), limited = screen.hdrMaxLuminance == DASH)
                ),
                capabilityChips = screen.colorGamuts + screen.hdrFormats,
                specGroups = listOf(
                    group(
                        "disp_panel", "Resolution & Refresh Rate", rows,
                        infoTitle = "Refresh rate & panel",
                        infoBody = "LTPO backplanes dynamically drop refresh rate down to 1 Hz on still content and ramp smoothly to 120 Hz during touch scroll."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("display", bundle.sim, screen.availability)
        )
    }

    // ------------------------------------------------------------------
    // Sensors
    //
    // Hero: live active count once the module has listened; before any
    // listen the one-shot snapshot has no live values, so the hero
    // falls back to the enumerated count ("15 sensors") instead of
    // claiming "0 active".
    // ------------------------------------------------------------------

    fun sensorsSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("sensors")!!
        val sensors = bundle.sensors ?: return notCollected("sensors", bundle.sim, bundle.pinned)
        val live = sensors.activeCount > 0
        val groupsPresent = sensors.sensors.map { it.group }.distinct().sortedBy { it.sortOrder }
        val rows = sensors.sensors.map { entry ->
            val limited = entry.availability is LabAvailability.Limited
            val unsupported = entry.availability is LabAvailability.Unsupported
            row(
                "sen_${entry.id}", entry.name, entry.liveSummary,
                limited = limited, unsupported = unsupported,
                info = "${entry.vendor} · Power ${entry.powerMa} · ${entry.sensorTypeString}"
            )
        }
        val maxFifo = sensors.sensors.mapNotNull { entry ->
            Regex("(\\d+) events").find(entry.fifoSize)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.maxOrNull()
        val advanced = if (maxFifo != null && maxFifo > 0) {
            listOf(row("sen_fifo", "Max batch FIFO", "$maxFifo events · Hardware wake"))
        } else {
            emptyList()
        }
        return applyAvailability(
            base(
                ident, if (live) "${sensors.activeCount}" else "${sensors.totalCount}", if (live) "active" else "sensors",
                groupsPresent.joinToString(" · ") { it.title } + " · ${sensors.totalCount} sensors" +
                    if (live) "" else " · Open for live values",
                "${sensors.activeCount} active of ${sensors.totalCount}"
            ).copy(
                summaryStats = listOf(
                    metric("sen_cnt", "Active sensors", "${sensors.activeCount}", "of ${sensors.totalCount}", listOf(sensors.activeCount.toFloat()))
                ),
                capabilityChips = groupsPresent.map { it.title },
                specGroups = listOf(
                    group(
                        "sen_list", "Sensor Array", rows,
                        infoTitle = "Direct-channel & wake sensors",
                        infoBody = "Batching hardware FIFO buffers let low-power step and motion detectors run without waking the main CPU cluster."
                    )
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("sensors", bundle.sim, sensors.availability)
        )
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    fun inputSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("input")!!
        val input = bundle.input ?: return notCollected("input", bundle.sim, bundle.pinned)
        val touchDevice = input.devices.firstOrNull { device ->
            device.sources.any { it.contains("touchscreen", ignoreCase = true) }
        }
        val keyboardDevices = input.devices.filter { device ->
            device.sources.any { it.contains("keyboard", ignoreCase = true) }
        }
        val chips = input.devices.flatMap { it.sources }.distinct()
            .map { it.replaceFirstChar { c -> c.uppercaseChar() } }.take(6)
        val touchRows = listOf(
            row(
                "inp_scan", "Touch digitizer",
                touchDevice?.let { "${it.name}${it.touchDimensions?.let { d -> " · $d" } ?: ""}" } ?: DASH,
                limited = touchDevice == null
            ),
            row("inp_latency", "Touch latency", input.touchLatencyValue, limited = true, info = input.touchLatencyInfoBody)
        )
        val keyRows = listOf(
            row(
                "inp_vol", "Capturable keys",
                if (keyboardDevices.isNotEmpty()) keyboardDevices.joinToString(", ") { it.name } else "None detected"
            ),
            row("inp_pwr", "Power key", "Intercepted by Android (cannot be captured)")
        )
        val deviceRows = buildList {
            add(row("inp_ext", "External peripherals", input.externalPeripheralSummary))
            input.devices.filter { it.isExternal }.forEach { device ->
                add(row("inp_dev_${device.id}", device.name, "${device.sources.joinToString(", ")} · ${device.statusLabel}"))
            }
            add(row("inp_hap", "Haptics actuator", input.hapticsActuator))
            add(row("inp_hap_amp", "Amplitude control", input.hapticsAmplitudeControl))
        }
        val advanced = if (input.hapticsPrimitives.isNotEmpty()) {
            listOf(
                row(
                    "inp_pwle", "Haptics waveform engine",
                    "${input.hapticsPrimitives.joinToString(", ")} · ${input.hapticsEnvelopeSupport}"
                )
            )
        } else {
            emptyList()
        }
        return applyAvailability(
            base(
                ident, "${input.devices.size}", "devices",
                "${input.externalPeripheralSummary} · ${input.devices.size} devices",
                "${input.devices.size} input devices · ${input.externalPeripheralCount} external"
            ).copy(
                summaryStats = listOf(
                    metric("inp_devs", "Input devices", "${input.devices.size}", "devices", listOf(input.devices.size.toFloat())),
                    metric("inp_lat", "Touch latency", input.touchLatencyValue, "", listOf(0f), limited = true)
                ),
                capabilityChips = chips,
                specGroups = listOf(
                    group("inp_touch", "Digitizer & Latency", touchRows, subTab = "Touch"),
                    group("inp_keys", "Hardware Keys", keyRows, subTab = "Keys"),
                    group("inp_dev", "Devices & Haptics", deviceRows, subTab = "Devices")
                ),
                advancedSpecs = advanced
            ),
            effectiveAvailability("input", bundle.sim, input.availability)
        )
    }

    // ------------------------------------------------------------------
    // Hardware tests — static rows come from the real test catalog;
    // a live suite snapshot (when the repository has one) replaces
    // them with real pass/fail counts via ReportModelBuilder.
    // ------------------------------------------------------------------

    fun testsSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("tests")!!
        val definitions = HardwareTestCatalog.definitions
        val groupTitles = TestGroup.entries.sortedBy { it.sortOrder }.map { it.title }
        val staticGroups = TestGroup.entries.sortedBy { it.sortOrder }.map { group ->
            val items = definitions.filter { it.group == group }
            group(
                "tst_${group.name.lowercase(Locale.US)}", group.title,
                items.map { def -> row("tst_item_${def.id}", def.title, "Not run") }
            )
        }.filter { it.rows.isNotEmpty() }
        val baseSpec = base(
            ident, "${definitions.size}", "checks",
            "Interactive diagnostic suite · Saved locally",
            "${definitions.size} guided checks · ${groupTitles.joinToString(", ")}"
        ).copy(
            summaryStats = listOf(
                metric("tst_cnt", "Diagnostic suite", "${definitions.size}", "tests", listOf(definitions.size.toFloat()))
            ),
            capabilityChips = groupTitles,
            specGroups = staticGroups,
            advancedSpecs = listOf(
                row("tst_store", "Result persistence", "Local DataStore · Last 5 run history · Re-test failed")
            )
        )
        val snapshot = bundle.testsSnapshot
        val enriched = if (snapshot != null) ReportModelBuilder.enrichTestsModule(baseSpec, snapshot) else baseSpec
        return applyAvailability(
            enriched,
            effectiveAvailability("tests", bundle.sim, snapshot?.availability ?: LabAvailability.Available)
        )
    }

    // ------------------------------------------------------------------
    // Audio & Mics
    // ------------------------------------------------------------------

    fun audioSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("audio")!!
        val codecs = bundle.codecs ?: return notCollected("audio", bundle.sim, bundle.pinned)
        val khz = parseOutputSampleRateKhz(codecs.audioCapabilitiesSummary)
        val frames = parseFramesPerBuffer(codecs.audioCapabilitiesSummary)
        val mics = codecs.audioDevices.filter { it.kindLabel == "Microphone" }
        val outputs = codecs.audioDevices.filter { it.kindLabel != "Microphone" }
        val chips = buildList {
            if (codecs.audioDevices.any { it.lowLatency }) add("Low Latency")
            if (codecs.audioDevices.any { it.proAudio }) add("Pro Audio")
            if (codecs.spatializerSupported) add("Spatial Audio")
            if (mics.isNotEmpty()) add("${mics.size} Mics")
        }
        val rows = buildList {
            codecs.audioDevices.forEach { device ->
                val rates = if (device.sampleRates.isNotEmpty()) " · ${device.sampleRates.joinToString(", ")}" else ""
                add(row("aud_${device.id}", device.name, "${device.kindLabel} · ${device.channels} · ${device.encodingSummary}$rates"))
            }
            add(row("aud_spat", "Spatializer", codecs.spatializerDetails))
        }
        val advanced = buildList {
            if (codecs.audioCapabilitiesSummary != DASH) {
                add(row("aud_cap", "Output capabilities", codecs.audioCapabilitiesSummary))
            }
            if (frames != null && khz != null) {
                add(row("aud_frames", "Native burst size", "$frames frames @ $khz kHz"))
            }
        }
        val stats = buildList {
            if (khz != null) add(metric("aud_rate", "Output sample rate", "$khz", "kHz", listOf(khz.toFloat())))
            add(metric("aud_devs", "Audio devices", "${codecs.audioDevices.size}", "devices", listOf(codecs.audioDevices.size.toFloat())))
        }
        return applyAvailability(
            base(
                ident, khz?.toString() ?: DASH, if (khz != null) "kHz" else null,
                "${outputs.size} outputs · ${mics.size} mics" + if (codecs.spatializerSupported) " · Spatial head-track" else "",
                "${outputs.size} outputs · ${mics.size} mics · ${khz?.let { "$it kHz" } ?: "rate unknown"}"
            ).copy(
                summaryStats = stats,
                capabilityChips = chips,
                specGroups = listOf(group("aud_io", "Input & Output Paths", rows)),
                advancedSpecs = advanced
            ),
            effectiveAvailability("audio", bundle.sim, codecs.availability)
        )
    }

    // ------------------------------------------------------------------
    // USB (+ haptics live in the Input telemetry)
    //
    // The USB link speed / generation is NOT exposed to apps
    // (UsbTelemetry.usbVersionLimited) — no "USB 3.2 · 5 Gbps" claim.
    // ------------------------------------------------------------------

    fun hapticsUsbSpec(bundle: LabBundle): LabModuleSpec {
        val ident = identity("haptics_usb")!!
        val usb = bundle.usb ?: return notCollected("haptics_usb", bundle.sim, bundle.pinned)
        val input = bundle.input
        val connected = usb.connectedState.startsWith("Connected")
        val watts = if (usb.chargingVolts > 0f && usb.chargingAmps > 0f) usb.chargingVolts * usb.chargingAmps else 0f
        val chips = buildList {
            add(usb.activeMode.label)
            if (usb.otgHostSupported) add("OTG Host")
            if (usb.accessorySupported) add("Accessory")
            if (usb.adbActive) add("ADB")
        }
        val rows = buildList {
            add(row("usb_spec", "USB-C port", usb.usbVersionLimited, limited = true))
            add(row("usb_mode", "USB mode", "${usb.activeMode.label} · ${usb.connectedState}"))
            add(
                row(
                    "usb_chg", "Charging",
                    if (watts > 0f) "${fmt1(usb.chargingVolts)} V · ${fmt1(usb.chargingAmps)} A · ${usb.chargingProtocol}" else usb.chargingProtocol
                )
            )
            usb.peripherals.forEach { peripheral ->
                add(
                    row(
                        "usb_per_${peripheral.id}", peripheral.name,
                        "VID:PID ${peripheral.vidPidHex} · ${peripheral.deviceClass} · ${peripheral.manufacturer}"
                    )
                )
                add(
                    row(
                        "usb_ser_${peripheral.id}", "${peripheral.name} serial",
                        peripheral.serialNumber.ifBlank { DASH },
                        sensitive = true, limited = !peripheral.accessGranted
                    )
                )
            }
            input?.let {
                add(row("hap_lra", "Haptic actuator", it.hapticsActuator))
                add(row("hap_amp", "Amplitude control", it.hapticsAmplitudeControl))
            }
        }
        val advanced = buildList {
            usb.accessories.forEach { accessory ->
                add(row("usb_acc_${accessory.model}", "Accessory", "${accessory.manufacturer} ${accessory.model} · ${accessory.version}"))
            }
            input?.let {
                if (it.hapticsPrimitives.isNotEmpty()) {
                    add(
                        row(
                            "hap_prim", "VibrationEffect",
                            "${it.hapticsPrimitives.joinToString(", ")} · ${it.hapticsEnvelopeSupport}"
                        )
                    )
                }
            }
        }
        return applyAvailability(
            base(
                ident, if (connected) usb.activeMode.label else "Not connected", null,
                "${usb.chargingProtocol} · ${usb.peripherals.size} peripherals",
                "${usb.activeMode.label} · ${usb.peripherals.size} peripherals"
            ).copy(
                summaryStats = listOf(
                    metric("usb_per", "Peripherals", "${usb.peripherals.size}", "", listOf(usb.peripherals.size.toFloat())),
                    metric("usb_w", "Charging", if (watts > 0f) fmt1(watts) else DASH, "W", listOf(watts), limited = watts <= 0f)
                ),
                capabilityChips = chips,
                specGroups = listOf(group("hap_hw", "Type-C & Actuator", rows)),
                advancedSpecs = advanced
            ),
            effectiveAvailability("haptics_usb", bundle.sim, usb.availability)
        )
    }
}


