package com.shabab.rubidium.data.real.cpu

import android.content.Context
import android.os.Build
import com.shabab.rubidium.data.model.CpuClusterTelemetry
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.real.gpu.RealGpuRepository
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.SocTopologyCluster
import java.util.Locale

/**
 * W3.1 — real SoC / CPU telemetry (Hardware Lab → SoC & CPU tab).
 *
 * Static topology comes from [CpuTopology] (discovered once); every tick
 * re-reads per-core current frequency, online state and governor, and keeps
 * a 60-sample rolling MHz history per core for the core detail sheet and
 * the CPU monitor chart.
 *
 * Honesty rules (W3.1 #11): /proc/stat CPU load is not exposed to apps, so
 * [CpuCoreTelemetry.loadPercent] is the frequency load estimate
 * (current ÷ max), never a system load %. The GPU block is real since
 * W3.3 ([RealGpuRepository]: EGL probe + Vulkan features + sysfs
 * counters); when no counter is readable its freq/load read 0 with the
 * Limited flag instead of the old fake Adreno values.
 */
class CpuTelemetryReader(context: Context) {

    private val appContext = context.applicationContext
    private val topology = CpuTopology(appContext)
    private val gpuRepository = RealGpuRepository(appContext)

    private val coreHistories = mutableMapOf<Int, ArrayDeque<Float>>()

    fun topology(): CpuTopology = topology

    fun readSnapshot(): SocTelemetry {
        val clusters = topology.clusters
        val cpuInfo = topology.cpuInfo
        val socDb = runCatching { SocDb.loadSocDb(appContext) }.getOrDefault(emptyMap())
        val socModel = SocDb.currentSocModel()
        val platform = Build.HARDWARE?.trim()?.takeIf { it.isNotEmpty() }
        val dbEntry = SocDb.lookup(socDb, socModel, platform)

        val availability: LabAvailability = when {
            topology.cpufreqReadable -> LabAvailability.Available
            topology.maxFreqReadable -> LabAvailability.Limited(
                "Only static CPU frequencies are readable; live MHz is not available on this device"
            )
            cpuInfo.processors.isNotEmpty() -> LabAvailability.Limited(
                "CPU frequency files are not readable on this device; showing static info only"
            )
            else -> LabAvailability.Limited(
                "CPU frequency files and /proc/cpuinfo are not readable on this device"
            )
        }

        val clusterTelemetry = clusters.map { cluster ->
            val cores = cluster.coreIndices.map { index ->
                readCore(index, cluster)
            }
            val firstCore = cluster.coreIndices.firstOrNull()
            CpuClusterTelemetry(
                kind = cluster.kind,
                title = cluster.title,
                cacheLabel = cluster.l2CacheLabel,
                availableGovernors = firstCore?.let { topology.readAvailableGovernors(it) }.orEmpty(),
                activeGovernor = firstCore?.let { topology.readGovernor(it) } ?: "—",
                cores = cores
            )
        }

        val allMaxMhz = clusters.flatMap { it.coreIndices }
            .mapNotNull { topology.readMaxMhz(it) }
        val allMinMhz = clusters.flatMap { it.coreIndices }
            .mapNotNull { topology.readMinMhz(it) }
        val maxMhz = allMaxMhz.maxOrNull() ?: 0
        val minMhz = allMinMhz.minOrNull() ?: 0

        val archPill = when {
            topology.cpuInfo.processors.any { CpuinfoParser.isArmV9Part(it.part) } -> "ARMv9"
            topology.cpuInfo.processors.isNotEmpty() -> "ARMv8"
            else -> "—"
        }
        val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS?.isNotEmpty() == true
        val abiList = supportedAbis.mapIndexed { idx, abi ->
            if (idx == 0 && is64Bit) "$abi (Primary 64-bit)" else abi
        }.let { list ->
            if (supportedAbis.isNotEmpty() && supportedAbis.all { "64" in it }) {
                list + "64-bit userspace only"
            } else {
                list
            }
        }

        val chipsetName = when {
            dbEntry != null && socModel != null -> "${dbEntry.marketingName} ($socModel)"
            socModel != null -> socModel
            else -> "—"
        }
        val modelCodename = when {
            dbEntry != null && socModel != null && platform != null ->
                "${dbEntry.marketingName} ($socModel / $platform)"
            else -> chipsetName
        }
        val vendorName = Build.SOC_MANUFACTURER?.trim()?.takeIf { it.isNotEmpty() } ?: "—"
        val processNode = dbEntry?.processNode ?: "—"
        val foundryAndNode = when {
            dbEntry?.foundry != null && dbEntry.processNode != null -> {
                val detail = dbEntry.nodeDetail?.let { " ($it)" }.orEmpty()
                "${dbEntry.foundry} · ${dbEntry.processNode}$detail"
            }
            else -> "—"
        }

        return SocTelemetry(
            availability = availability,
            chipsetName = chipsetName,
            socCode = if (socModel != null && platform != null) "$socModel · $platform"
                else socModel ?: "—",
            architecturePill = archPill,
            totalCores = topology.coreIndices.size,
            maxFrequencyLabel = if (maxMhz > 0) formatGhz(maxMhz) else "—",
            processNode = processNode,
            abiSummary = supportedAbis.firstOrNull() ?: "—",
            clusters = clusterTelemetry,
            instructionSets = CpuinfoParser.instructionChips(cpuInfo.features),
            bogomips = cpuInfo.bogomips ?: "—",
            cpuFamily = if (clusters.size > 1) {
                "$archPill DynamIQ (${clusters.joinToString("+") { it.coreIndices.size.toString() }})"
            } else {
                "$archPill (${topology.coreIndices.size} cores)"
            },
            hardwareString = cpuInfo.hardware ?: "—",
            gpu = gpuRepository.readSnapshot(),
            cpuFlags = cpuInfo.features.distinct(),
            abiList = abiList.ifEmpty { listOf("—") },
            topologyClusters = clusters.map { cluster ->
                SocTopologyCluster(
                    kind = cluster.kind,
                    title = "${cluster.coreIndices.size}× ${cluster.kind.label} ${cluster.microarchShort}",
                    coreCount = cluster.coreIndices.size,
                    maxClockLabel = if (cluster.maxMhz > 0) formatGhz(cluster.maxMhz) else "—",
                    l2CacheLabel = cluster.l2CacheLabel
                )
            },
            sharedL3Label = topology.sharedL3Label(),
            vendorName = vendorName,
            vendorMonogram = if (vendorName == "—") "—" else vendorName.first().uppercaseChar().toString(),
            modelCodename = modelCodename,
            clusterCount = clusters.size,
            clusterSummaries = clusters.map { cluster ->
                "${cluster.coreIndices.size} × ${if (cluster.maxMhz > 0) formatGhz(cluster.maxMhz) else "—"}"
            },
            microarchitecturePerCluster = clusters.joinToString(" · ") { cluster ->
                val name = cluster.microarch ?: run {
                    val part = cpuInfo.processors
                        .firstOrNull { it.index == cluster.coreIndices.firstOrNull() }?.part
                    if (part == null) "Unknown" else "Unknown (0x${part.toString(16)})"
                }
                "${cluster.coreIndices.size}× $name"
            },
            cpuMode = if (is64Bit) "64-bit (32-bit / 64-bit capable)" else "32-bit",
            machineArchitecture = System.getProperty("os.arch") ?: "—",
            processTechnology = processNode,
            foundryAndNode = foundryAndNode,
            revisionPerCluster = clusters.joinToString(" · ") { cluster ->
                "${cluster.kind.label} ${cluster.revisionLabel}"
            },
            clockSpeedRange = if (minMhz > 0 && maxMhz > 0) {
                "${formatMhzGrouped(minMhz)} – ${formatMhzGrouped(maxMhz)}"
            } else {
                "—"
            }
        )
    }

    private fun readCore(index: Int, cluster: CpuClusterInfo): CpuCoreTelemetry {
        val online = topology.readOnline(index)
        val currentMhz = if (online) topology.readCurrentMhz(index) ?: 0 else 0
        val maxMhz = topology.readMaxMhz(index) ?: 0
        val minMhz = topology.readMinMhz(index) ?: 0
        val history = coreHistories.getOrPut(index) { ArrayDeque() }
        history.addLast(if (online) currentMhz.toFloat() else 0f)
        while (history.size > HISTORY_SAMPLES) history.removeFirst()
        // W3.1 #11 — frequency load estimate (current ÷ max), never a
        // system load %. The UI labels this "Freq. load (est.)".
        val loadPercent = if (online && maxMhz > 0) {
            (currentMhz.toFloat() / maxMhz.toFloat() * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }
        return CpuCoreTelemetry(
            index = index,
            label = "C$index",
            cluster = cluster.kind,
            isOnline = online,
            currentMhz = currentMhz,
            minMhz = minMhz,
            maxMhz = maxMhz,
            loadPercent = loadPercent,
            activeGovernor = topology.readGovernor(index) ?: "—",
            availableFrequenciesMhz = topology.readAvailableFrequenciesMhz(index),
            history60s = history.toList()
        )
    }

    companion object {
        private const val HISTORY_SAMPLES = 60

        fun formatGhz(mhz: Int): String =
            String.format(Locale.US, "%.2f GHz", mhz / 1000f)

        fun formatMhzGrouped(mhz: Int): String =
            "${String.format(Locale.US, "%,d", mhz)} MHz"
    }
}
