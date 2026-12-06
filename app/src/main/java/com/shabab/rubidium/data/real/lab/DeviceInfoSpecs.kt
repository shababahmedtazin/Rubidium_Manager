package com.shabab.rubidium.data.real.lab

import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CpuCoreMetric
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DeviceInfoTab
import com.shabab.rubidium.data.model.DeviceSpecItem
import com.shabab.rubidium.data.model.LabHubSummary
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.data.real.BatteryReading
import com.shabab.rubidium.data.real.healthPercent
import com.shabab.rubidium.data.real.watts
import com.shabab.rubidium.domain.Formatters
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W10.1b — real Device info + Lab hub summary builders.
 *
 * Pure: the repository reads the telemetry (SoC/CPU, System, Memory,
 * Storage, Screen, Battery, Wi-Fi, Telephony, Bluetooth, sensor
 * count, thermal) and this object turns it into the models the Device
 * info screen and the Tools hub render.
 *
 * The old fake invented the CPU cores (fixed 4× EFF + 3× PERF + 1×
 * PRIME clusters with random-walk loads), the seeded charging
 * sessions and the "RB-8400G · 4nm" hub headline. Here the cores come
 * from [SocTelemetry.allCores], the hub headline from the same live
 * readers, and anything without a real source reads "—" — never a
 * seed. The governor mapping shares the convention of
 * RealSystemRepository.readGovernor (anything not performance /
 * powersave reads as schedutil; see [LabModuleSpecs.mapGovernorName]).
 */
object DeviceInfoSpecs {

    private const val DASH = "—"

    /** Everything observeDeviceInfo needs; null = that reader failed / is absent. */
    data class DeviceInfoInputs(
        val soc: SocTelemetry?,
        val system: SystemModuleTelemetry?,
        val memory: MemoryTelemetry?,
        val storage: StorageMountsTelemetry?,
        val screen: ScreenTelemetry?,
        val battery: BatteryReading?,
        val wifi: WifiTelemetry?,
        val telephony: NetworkSimTelemetry?,
        val bluetooth: BluetoothTelemetry?
    )

    /** Everything observeLabHubSummary needs. */
    data class HubSummaryInputs(
        val soc: SocTelemetry?,
        val battery: BatteryReading?,
        val sensorCount: Int,
        val screen: ScreenTelemetry?,
        /** Hottest thermal zone in °C, null when unreadable. */
        val thermalHighestTempC: Float?,
        /** ThermalSeverityLevel.label, null when unreadable. */
        val thermalSeverityLabel: String?
    )

    fun buildDeviceInfo(inputs: DeviceInfoInputs): DeviceInfoSnapshot {
        val soc = inputs.soc
        val system = inputs.system
        val memory = inputs.memory
        val screen = inputs.screen
        val battery = inputs.battery

        val socName = soc?.chipsetName?.takeIf { it != DASH }
            ?: system?.model ?: DASH
        val socSubtitle = when {
            soc == null -> DASH
            soc.chipsetName != DASH -> "${soc.chipsetName} · ${soc.totalCores}-core ${soc.architecturePill} · ${soc.processNode}"
            else -> "${soc.totalCores}-core ${soc.architecturePill}"
        }
        val cores = soc?.allCores.orEmpty().map { core ->
            CpuCoreMetric(
                index = core.index,
                cluster = LabModuleSpecs.clusterShortLabel(core.cluster),
                currentMhz = core.currentMhz,
                maxMhz = core.maxMhz,
                loadPercent = core.loadPercent
            )
        }
        val governor = soc?.clusters?.firstOrNull()?.activeGovernor
            ?.let { LabModuleSpecs.mapGovernorName(it) } ?: CpuGovernor.SCHEDUTIL

        val specs = linkedMapOf<DeviceInfoTab, List<DeviceSpecItem>>()
        specs[DeviceInfoTab.SOC] = socTab(soc, system)
        specs[DeviceInfoTab.CPU] = cpuTab(soc)
        specs[DeviceInfoTab.GPU] = gpuTab(soc)
        specs[DeviceInfoTab.MEMORY] = memoryTab(memory, inputs.storage)
        specs[DeviceInfoTab.SCREEN] = screenTab(screen)
        specs[DeviceInfoTab.BATTERY] = batteryTab(battery)
        specs[DeviceInfoTab.SYSTEM] = systemTab(system)
        specs[DeviceInfoTab.KERNEL] = kernelTab(system, soc)
        specs[DeviceInfoTab.NETWORK] = networkTab(inputs.wifi, inputs.telephony, inputs.bluetooth)

        return DeviceInfoSnapshot(
            socName = socName,
            socSubtitle = socSubtitle,
            specsByTab = specs,
            cpuCores = cores,
            governor = governor
        )
    }

    private fun item(id: String, label: String, value: String) = DeviceSpecItem(id, label, value)

    private fun socTab(soc: SocTelemetry?, system: SystemModuleTelemetry?): List<DeviceSpecItem> {
        if (soc == null) return listOf(item("soc_none", "SoC Model", DASH))
        return listOf(
            item("soc_model", "SoC Model", soc.chipsetName),
            item("soc_process", "Fabrication", soc.foundryAndNode),
            item("soc_arch", "Architecture", "${soc.architecturePill} (${soc.abiSummary})"),
            item("soc_abi", "Supported ABIs", soc.abiList.joinToString(", ")),
            item("soc_bogo", "BogoMIPS", soc.bogomips),
            item("soc_hw", "Hardware", soc.hardwareString),
            item("soc_modem", "Baseband", system?.basebandVersion ?: DASH)
        )
    }

    private fun cpuTab(soc: SocTelemetry?): List<DeviceSpecItem> {
        if (soc == null) return listOf(item("cpu_none", "Core Topology", DASH))
        return listOf(
            item("cpu_clusters", "Core Topology", soc.clusterSummaries.joinToString(" + ")),
            item("cpu_abi", "Supported ABIs", soc.abiList.joinToString(", ")),
            item("cpu_gov", "Scaling Governor", soc.clusters.firstOrNull()?.activeGovernor ?: DASH),
            item(
                "cpu_l2", "L2 Cache",
                soc.topologyClusters.joinToString(" · ") { "${it.title}: ${it.l2CacheLabel}" }.ifBlank { DASH }
            ),
            item("cpu_l3", "Shared L3 Cache", soc.sharedL3Label),
            item("cpu_isa", "Vector Extensions", soc.instructionSets.joinToString(", ").ifBlank { DASH })
        )
    }

    private fun gpuTab(soc: SocTelemetry?): List<DeviceSpecItem> {
        val gpu = soc?.gpu ?: return listOf(item("gpu_none", "GPU Renderer", DASH))
        return listOf(
            item("gpu_name", "GPU Renderer", gpu.renderer),
            item("gpu_api", "Graphics APIs", "Vulkan ${gpu.vulkanVersion} · OpenGL ES ${gpu.openGlEsVersion}"),
            item("gpu_clk", "Peak Clock", if (gpu.maxFreqMhz > 0) "${gpu.maxFreqMhz} MHz" else DASH),
            item(
                "gpu_live", "Live frequency / load",
                if (gpu.freqAndLoadLimited) "Not reported by this device"
                else "${gpu.currentFreqMhz} MHz · ${gpu.loadPercent.roundToInt()}%"
            ),
            item("gpu_vk", "Vulkan version", gpu.vulkanVersion)
        )
    }

    private fun memoryTab(memory: MemoryTelemetry?, storage: StorageMountsTelemetry?): List<DeviceSpecItem> {
        if (memory == null) return listOf(item("mem_none", "Physical RAM", DASH))
        return listOf(
            item("mem_ram", "Physical RAM", "${LabModuleSpecs.fmt2(memory.totalGb)} GB (${(memory.totalGb * 1024).roundToInt()} MB)"),
            item("mem_type", "DRAM Standard", memory.ramTypeAndSpeed),
            item(
                "mem_zram", "zRAM Swap",
                if (memory.zramEnabled) "${LabModuleSpecs.fmt1(memory.zramSizeGb)} GB (${memory.zramAlgorithm})" else "Off"
            ),
            item(
                "mem_ufs", "Flash Storage",
                "${LabModuleSpecs.fmtSmart(memory.internalStorageTotalGb)} GB" +
                    if (storage?.storageTypeLimitedLabel != null && storage.storageTypeLimitedLabel != DASH) {
                        " ${storage.storageTypeLimitedLabel}"
                    } else {
                        ""
                    }
            ),
            item("mem_heap", "Heap limits", "${memory.memoryClassMb} MB normal · ${memory.largeMemoryClassMb} MB large")
        )
    }

    private fun screenTab(screen: ScreenTelemetry?): List<DeviceSpecItem> {
        if (screen == null) return listOf(item("scr_none", "Resolution", DASH))
        return listOf(
            item("scr_res", "Resolution", screen.resolutionPx),
            item("scr_dpi", "Pixel Density", screen.densityLabel),
            item("scr_hz", "Refresh Rate", screen.adaptiveVrrLabel),
            item("scr_hdr", "HDR Formats", screen.hdrFormats.joinToString(", ").ifBlank { DASH }),
            item("scr_gamut", "Color Gamut", screen.colorGamuts.joinToString(", ").ifBlank { DASH })
        )
    }

    private fun batteryTab(battery: BatteryReading?): List<DeviceSpecItem> {
        if (battery == null) return listOf(item("bat_none", "Design Capacity", DASH))
        val watts = battery.watts()
        val health = battery.healthPercent()
        return listOf(
            item("bat_cap", "Design Capacity", battery.designCapacityMah?.let { "%,d mAh".format(Locale.US, it) } ?: DASH),
            item(
                "bat_est", "Estimated Actual",
                battery.fullCapacityMah?.let { full ->
                    "%,d mAh".format(Locale.US, full) + (health?.let { " ($it% Health)" } ?: "")
                } ?: DASH
            ),
            item("bat_chem", "Chemistry", battery.technology),
            item(
                "bat_chg", "Live charging power",
                if (battery.isCharging) (watts?.let { "${LabModuleSpecs.fmt1(it)} W" } ?: "Charging") else "Not charging"
            ),
            item("bat_volt", "Nominal Voltage", if (battery.voltageMv > 0) "${LabModuleSpecs.fmt2(battery.voltageMv / 1000f)} V" else DASH),
            item("bat_temp", "Temperature", battery.tempC?.let { Formatters.formatCelsius(it) } ?: DASH),
            item("bat_cycles", "Cycle count", battery.cycleCount?.toString() ?: DASH)
        )
    }

    private fun systemTab(system: SystemModuleTelemetry?): List<DeviceSpecItem> {
        if (system == null) return listOf(item("sys_none", "Android Release", DASH))
        return listOf(
            item("sys_os", "Android Release", "Android ${system.androidVersion} (API ${system.apiLevel})"),
            item("sys_patch", "Security Patch", system.securityPatch),
            item("sys_build", "Build Fingerprint", system.fingerprint),
            item("sys_treble", "Project Treble", system.trebleStatus),
            item("sys_selinux", "SELinux Mode", system.selinuxMode),
            item("sys_enc", "Encryption", system.encryptionType),
            item("sys_boot", "Bootloader", system.bootloaderState)
        )
    }

    /**
     * W10.1b — the machine architecture lives on the SoC telemetry
     * (SocTelemetry.machineArchitecture), not the System telemetry.
     */
    private fun kernelTab(system: SystemModuleTelemetry?, soc: SocTelemetry?): List<DeviceSpecItem> {
        if (system == null) return listOf(item("ker_none", "Kernel Release", DASH))
        return listOf(
            item("ker_ver", "Kernel Release", system.kernelVersion),
            item("ker_arch", "Machine", soc?.machineArchitecture ?: DASH),
            item("ker_uptime", "System Uptime", LabModuleSpecs.shortUptime(system.uptimeLabel))
        )
    }

    private fun networkTab(
        wifi: WifiTelemetry?,
        telephony: NetworkSimTelemetry?,
        bluetooth: BluetoothTelemetry?
    ): List<DeviceSpecItem> {
        return listOf(
            item(
                "net_wifi", "Wi-Fi Radio",
                wifi?.let {
                    if (it.connectedSsid != DASH) "${it.wifiStandard} · ${it.activeBand}" else it.wifiStandard
                } ?: DASH
            ),
            item(
                "net_link", "Link Rate",
                wifi?.let {
                    if (it.connectedSsid != DASH && it.maxLinkMbps > 0) "${it.maxLinkMbps} Mbps (${it.activeBand})" else "Not connected"
                } ?: DASH
            ),
            item(
                "net_cell", "Cellular Modem",
                telephony?.let { "${it.networkType} · ${it.operatorName}" } ?: DASH
            ),
            item("net_bt", "Bluetooth", bluetooth?.btVersion ?: DASH),
            item(
                "net_nfc", "NFC / UWB",
                telephony?.let {
                    "NFC ${if (it.nfcEnabled) "on" else "off"} · UWB ${if (it.uwbSupported) "present" else "not present"}"
                } ?: DASH
            )
        )
    }

    fun buildLabHubSummary(inputs: HubSummaryInputs): LabHubSummary {
        val soc = inputs.soc
        val battery = inputs.battery
        val socHeadline = when {
            soc == null || soc.chipsetName == DASH -> DASH
            soc.processNode != DASH -> "${soc.chipsetName.substringBefore(" (")} · ${soc.processNode}"
            else -> soc.chipsetName.substringBefore(" (")
        }
        val watts = battery?.watts()
        val batteryHeadline = when {
            battery == null -> DASH
            battery.isCharging && watts != null -> "${battery.levelPercent}% · ${LabModuleSpecs.fmt1(watts)} W"
            battery.isCharging -> "${battery.levelPercent}% · Charging"
            else -> "${battery.levelPercent}% · Discharging"
        }
        val displayHeadline = inputs.screen?.let { "${it.currentRefreshHz} Hz" } ?: DASH
        val thermalHeadline = if (inputs.thermalHighestTempC != null) {
            "${LabModuleSpecs.fmt1(inputs.thermalHighestTempC)}°C · ${inputs.thermalSeverityLabel ?: DASH}"
        } else {
            DASH
        }
        return LabHubSummary(
            socHeadline = socHeadline,
            batteryHeadline = batteryHeadline,
            sensorsHeadline = "${inputs.sensorCount} sensors",
            displayHeadline = displayHeadline,
            thermalHeadline = thermalHeadline
        )
    }
}
