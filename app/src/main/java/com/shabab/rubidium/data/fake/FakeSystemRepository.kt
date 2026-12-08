package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.model.CpuCoreMetric
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ProcessEntry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlin.math.roundToInt
import kotlin.random.Random

class FakeSystemRepository : SystemRepository {

    private val random = Random(37)
    private val errorFlag = MutableStateFlow(false)
    private val governorFlow = MutableStateFlow(CpuGovernor.SCHEDUTIL)
    private val transportFlow = MutableStateFlow(NetworkTransport.WIFI)
    private val thermalOverrideFlow = MutableStateFlow<ThermalStatus?>(null)

    private var cpuWalk = 38f
    private var ramWalkMb = 7120f
    private var cachedWalkMb = 1680f
    private var swapWalkMb = 640f
    private var netDownWalk = 620f
    private var netUpWalk = 140f
    private var sessionDownMb = 412.6f
    private var sessionUpMb = 68.4f
    private var peakDownKbps = 4820
    private var cpuTempWalk = 41.2f
    private var batTempWalk = 33.4f

    private val ramTotalMb = 12288
    private val swapTotalMb = 4096
    private val storagePct = 71f
    private val batteryPct = 82f

    private val cpuHist = ArrayDeque<Float>(60)
    private val ramHist = ArrayDeque<Float>(60)
    private val netHist = ArrayDeque<Float>(60)
    private val thermHist = ArrayDeque<Float>(60)

    private data class SeedProc(
        val pid: Int,
        val name: String,
        val pkg: String,
        var cpu: Float,
        var ram: Int,
        val threads: Int,
        val uptime: String,
        val history: ArrayDeque<Float>
    )

    private val procSeeds = listOf(
        SeedProc(1842, "Rubidium Core", "com.shabab.rubidium", 3.4f, 128, 22, "00h 42m", ArrayDeque()),
        SeedProc(2190, "Firefox Nightly", "org.mozilla.fenix", 14.2f, 742, 68, "02h 15m", ArrayDeque()),
        SeedProc(2408, "Signal Messenger", "org.thoughtcrime.securesms", 6.1f, 312, 41, "05h 08m", ArrayDeque()),
        SeedProc(101, "system_server", "android", 4.8f, 438, 154, "19h 11m", ArrayDeque()),
        SeedProc(3105, "Spotify Audio", "com.spotify.music", 3.9f, 256, 28, "03h 44m", ArrayDeque()),
        SeedProc(214, "surfaceflinger", "android.hardware.graphics", 3.2f, 204, 44, "19h 11m", ArrayDeque()),
        SeedProc(3774, "Termux Shell", "com.termux", 7.8f, 184, 16, "01h 04m", ArrayDeque()),
        SeedProc(4012, "Obsidian Vault", "md.obsidian", 1.1f, 218, 19, "04h 22m", ArrayDeque()),
        SeedProc(4490, "Play Services", "com.google.android.gms", 2.0f, 326, 56, "19h 09m", ArrayDeque()),
        SeedProc(5120, "Media Provider", "com.android.providers.media", 0.6f, 98, 12, "07h 30m", ArrayDeque())
    )

    init {
        for (i in 0 until 60) {
            cpuWalk = (cpuWalk + (random.nextFloat() - 0.49f) * 4.2f).coerceIn(14f, 88f)
            ramWalkMb = (ramWalkMb + (random.nextFloat() - 0.5f) * 48f).coerceIn(5200f, 9600f)
            netDownWalk = (netDownWalk + (random.nextFloat() - 0.48f) * 180f).coerceIn(40f, 3600f)
            cpuTempWalk = (cpuTempWalk + (random.nextFloat() - 0.5f) * 0.6f).coerceIn(34f, 62f)
            cpuHist.addLast(cpuWalk)
            ramHist.addLast((ramWalkMb / ramTotalMb) * 100f)
            netHist.addLast((netDownWalk / 4096f * 100f).coerceIn(4f, 98f))
            thermHist.addLast(((cpuTempWalk - 25f) / 55f * 100f).coerceIn(10f, 95f))
        }
        procSeeds.forEach { seed ->
            repeat(16) {
                seed.cpu = (seed.cpu + (random.nextFloat() - 0.5f) * 1.6f).coerceIn(0.2f, 35f)
                seed.history.addLast((seed.cpu * 2.8f).coerceIn(5f, 95f))
            }
        }
    }

    private var cachedSnapshot: SystemSnapshot = buildSnapshot()

    override fun observeSystem(
        samplingRate: SamplingRate,
        isPaused: Boolean
    ): Flow<ResourceState<SystemSnapshot>> = flow {
        emit(ResourceState.Loading)
        delay(180L)
        while (true) {
            if (errorFlag.value) {
                emit(ResourceState.Error("Sensor telemetry pipe interrupted"))
            } else {
                if (!isPaused) {
                    stepRandomWalk(samplingRate.millis / 1000f)
                    cachedSnapshot = buildSnapshot()
                } else {
                    cachedSnapshot = buildSnapshot()
                }
                emit(ResourceState.Success(cachedSnapshot))
            }
            delay(samplingRate.millis)
        }
    }

    override suspend fun setGovernor(governor: CpuGovernor) {
        governorFlow.value = governor
    }

    override suspend fun setNetworkTransport(transport: NetworkTransport) {
        transportFlow.value = transport
    }

    override suspend fun cycleThermalOverride() {
        val next = when (thermalOverrideFlow.value) {
            null -> ThermalStatus.LIGHT
            ThermalStatus.LIGHT -> ThermalStatus.MODERATE
            ThermalStatus.MODERATE -> ThermalStatus.SEVERE
            ThermalStatus.SEVERE -> ThermalStatus.NONE
            ThermalStatus.NONE -> null
        }
        thermalOverrideFlow.value = next
    }

    override suspend fun simulateError() {
        errorFlag.value = true
    }

    override suspend fun recover() {
        delay(180L)
        errorFlag.value = false
    }

    private fun stepRandomWalk(secondsStep: Float) {
        val govBias = when (governorFlow.value) {
            CpuGovernor.PERFORMANCE -> 1.15f
            CpuGovernor.POWERSAVE -> 0.78f
            CpuGovernor.SCHEDUTIL -> 1.0f
        }
        val cpuTarget = (36f * govBias)
        val pullToCenter = (cpuTarget - cpuWalk) * 0.08f
        cpuWalk = (cpuWalk + pullToCenter + (random.nextFloat() - 0.5f) * 6.5f).coerceIn(10f, 94f)

        ramWalkMb = (ramWalkMb + (random.nextFloat() - 0.5f) * 64f).coerceIn(5400f, 9800f)
        cachedWalkMb = (cachedWalkMb + (random.nextFloat() - 0.5f) * 28f).coerceIn(1100f, 2600f)
        swapWalkMb = (swapWalkMb + (random.nextFloat() - 0.5f) * 16f).coerceIn(320f, 1600f)

        val netCeiling = if (transportFlow.value == NetworkTransport.WIFI) 5200f else 2800f
        netDownWalk = (netDownWalk + (random.nextFloat() - 0.48f) * 320f).coerceIn(24f, netCeiling)
        netUpWalk = (netUpWalk + (random.nextFloat() - 0.49f) * 95f).coerceIn(8f, netCeiling * 0.35f)
        val downInt = netDownWalk.roundToInt()
        if (downInt > peakDownKbps) peakDownKbps = downInt
        sessionDownMb += (netDownWalk * secondsStep) / 1024f
        sessionUpMb += (netUpWalk * secondsStep) / 1024f

        val targetCpuTemp = 34f + (cpuWalk / 100f) * 26f
        cpuTempWalk = (cpuTempWalk + (targetCpuTemp - cpuTempWalk) * 0.14f + (random.nextFloat() - 0.5f) * 0.5f)
            .coerceIn(31f, 78f)
        batTempWalk = (batTempWalk + ((30f + (cpuTempWalk - 32f) * 0.24f) - batTempWalk) * 0.12f)
            .coerceIn(27f, 46f)

        pushRing(cpuHist, cpuWalk, 60)
        pushRing(ramHist, (ramWalkMb / ramTotalMb) * 100f, 60)
        pushRing(netHist, (netDownWalk / netCeiling * 100f).coerceIn(4f, 98f), 60)
        pushRing(thermHist, ((cpuTempWalk - 25f) / 55f * 100f).coerceIn(10f, 95f), 60)

        procSeeds.forEach { proc ->
            proc.cpu = (proc.cpu + (random.nextFloat() - 0.5f) * 1.4f).coerceIn(0.2f, 36f)
            proc.ram = (proc.ram + random.nextInt(-6, 7)).coerceIn(64, 1200)
            pushRing(proc.history, (proc.cpu * 2.8f).coerceIn(4f, 96f), 16)
        }
    }

    private fun buildSnapshot(): SystemSnapshot {
        val gov = governorFlow.value
        val cores = List(8) { idx ->
            val (cluster, maxMhz) = when {
                idx < 4 -> "EFF" to 1950
                idx < 7 -> "PERF" to 2600
                else -> "PRIME" to 3100
            }
            val clusterBias = when {
                idx < 4 -> 0.85f
                idx < 7 -> 1.05f
                else -> 1.18f
            }
            val govScale = when (gov) {
                CpuGovernor.PERFORMANCE -> 1.14f
                CpuGovernor.POWERSAVE -> 0.72f
                CpuGovernor.SCHEDUTIL -> 1.0f
            }
            val load = (cpuWalk * clusterBias * govScale + (random.nextFloat() - 0.5f) * 10f)
                .coerceIn(6f, 99f)
            val mhz = (maxMhz * (0.28f + 0.72f * (load / 100f))).roundToInt().coerceIn(480, maxMhz)
            CpuCoreMetric(
                index = idx,
                cluster = cluster,
                currentMhz = mhz,
                maxMhz = maxMhz,
                loadPercent = load
            )
        }

        val ramUsed = ramWalkMb.roundToInt()
        val ramCached = cachedWalkMb.roundToInt()
        val ramFree = (ramTotalMb - ramUsed).coerceAtLeast(256)
        val swapUsed = swapWalkMb.roundToInt()

        val inferredThermal = when {
            cpuTempWalk >= 64f -> ThermalStatus.SEVERE
            cpuTempWalk >= 52f -> ThermalStatus.MODERATE
            cpuTempWalk >= 44f -> ThermalStatus.LIGHT
            else -> ThermalStatus.NONE
        }
        val activeThermal = thermalOverrideFlow.value ?: inferredThermal
        val effectiveCpuTemp = when (thermalOverrideFlow.value) {
            ThermalStatus.SEVERE -> 68.4f
            ThermalStatus.MODERATE -> 55.2f
            ThermalStatus.LIGHT -> 46.5f
            ThermalStatus.NONE -> 37.8f
            null -> cpuTempWalk
        }

        return SystemSnapshot(
            cpuLoadPercent = cpuWalk,
            cpuFreqLoadPercent = cores.map { it.loadPercent }.average().toFloat(),
            cpuCores = cores,
            governor = gov,
            cpuHistory60s = cpuHist.toList(),
            ramTotalMb = ramTotalMb,
            ramUsedMb = ramUsed,
            ramFreeMb = ramFree,
            ramCachedMb = ramCached,
            ramSwapUsedMb = swapUsed,
            ramSwapTotalMb = swapTotalMb,
            ramHistory60s = ramHist.toList(),
            storagePercent = storagePct,
            batteryPercent = batteryPct,
            netDownKbps = netDownWalk.roundToInt(),
            netUpKbps = netUpWalk.roundToInt(),
            netSessionDownMb = sessionDownMb,
            netSessionUpMb = sessionUpMb,
            netPeakDownKbps = peakDownKbps,
            netTransport = transportFlow.value,
            netHistory60s = netHist.toList(),
            cpuTempC = effectiveCpuTemp,
            batteryTempC = batTempWalk,
            // Fake values (fake mode): average per-core load as the freq
            // estimate, a plausible discharge power, and a headroom that
            // follows the active thermal status (0 = cool, 1 = severe).
            batteryPowerW = 2.6f,
            thermalStatus = activeThermal,
            thermalHeadroom = when (activeThermal) {
                ThermalStatus.NONE -> 0.12f
                ThermalStatus.LIGHT -> 0.32f
                ThermalStatus.MODERATE -> 0.58f
                ThermalStatus.SEVERE -> 0.82f
            },
            thermalHistory60s = thermHist.toList(),
            processes = procSeeds.map {
                ProcessEntry(
                    pid = it.pid,
                    name = it.name,
                    packageName = it.pkg,
                    cpuPercent = (it.cpu * 10f).roundToInt() / 10f,
                    ramMb = it.ram,
                    threads = it.threads,
                    uptimeLabel = it.uptime,
                    sparkline = it.history.toList()
                )
            }
        )
    }

    private fun pushRing(deque: ArrayDeque<Float>, value: Float, max: Int) {
        if (deque.size >= max) deque.removeFirst()
        deque.addLast(value)
    }
}
