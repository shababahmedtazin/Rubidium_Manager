package com.shabab.rubidium.data.real.gpu

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.shabab.rubidium.data.model.GpuTelemetry
import java.io.File

/**
 * W3.3 — real GPU telemetry for the Lab SoC module's GPU tab.
 *
 * Three sources, all read-only:
 * - [GlInfoProbe]: an offscreen EGL context (created once per launch)
 *   for renderer, vendor, GL_VERSION, driver build and extensions.
 * - PackageManager system features: Vulkan version (decoded from the
 *   `android.hardware.vulkan.version` feature int), level, compute and
 *   the OpenGL ES extension pack. The Vulkan *device name* and driver
 *   version need a native query and are not invented — see blockers.md.
 * - Sysfs counters, first readable wins per value: Adreno (kgsl
 *   gpuclk / gpu_busy_percentage), generic devfreq (cur_freq in a
 *   gpu/mali dir), `/sys/kernel/gpu/gpu_busy`, Mali utilization.
 *   When no counter is readable by apps, freq/load read 0 and
 *   [GpuTelemetry.freqAndLoadLimited] is true.
 *
 * The live frequency/load histories are 60-sample rolling windows,
 * appended only when the value was actually read.
 */
class RealGpuRepository(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val glProbe = GlInfoProbe()

    private var countersDetected = false
    private var freqPath: File? = null
    private var busyPath: File? = null
    private var maxFreqPath: File? = null

    private val freqHistory = ArrayDeque<Float>()
    private val loadHistory = ArrayDeque<Float>()

    fun readSnapshot(): GpuTelemetry {
        detectCounters()
        val gl = glProbe.probe()
        val parsed = gl?.let { GpuInfo.parseGlVersion(it.versionString) }
        val vulkan = readVulkanInfo()

        val freqMhz = freqPath?.let { readSysfsLong(it) }
            ?.takeIf { it > 0 }
            ?.let { (it / 1_000_000).toInt() }
        val load = busyPath?.let { readSysfsLong(it) }
            ?.toFloat()
            ?.coerceIn(0f, 100f)
        val maxMhz = maxFreqPath?.let { readMaxFreqMhz(it) } ?: 0

        if (freqMhz != null && freqMhz > 0) pushHistory(freqHistory, freqMhz.toFloat())
        if (load != null) pushHistory(loadHistory, load)

        val esVersion = parsed?.esVersion
            ?: reqGlEsVersionFallback()
            ?: "—"
        return GpuTelemetry(
            renderer = gl?.renderer ?: "—",
            vendor = gl?.vendor ?: "—",
            openGlEsVersion = esVersion,
            vulkanVersion = vulkan.version,
            vulkanFeatureFlags = vulkan.flags,
            currentFreqMhz = freqMhz ?: 0,
            maxFreqMhz = maxMhz,
            loadPercent = load ?: 0f,
            freqAndLoadLimited = freqMhz == null || load == null,
            extensions = gl?.extensions ?: emptyList(),
            openGlDriverBuildAndDate = parsed?.driverBuildAndDate ?: "—",
            freqHistory60s = freqHistory.toList(),
            loadHistory60s = loadHistory.toList()
        )
    }

    /**
     * Fallback ES version from the system config when the EGL probe
     * failed (no GL_VERSION string to parse). Null when unknown.
     */
    private fun reqGlEsVersionFallback(): String? {
        val reqGlEs = runCatching {
            activityManager.deviceConfigurationInfo.reqGlEsVersion
        }.getOrNull() ?: 0
        if (reqGlEs == 0) return null
        return "OpenGL ES ${GpuInfo.decodeReqGlEsVersion(reqGlEs)}"
    }

    private data class VulkanInfo(val version: String, val flags: List<String>)

    private fun readVulkanInfo(): VulkanInfo {
        val features = runCatching { packageManager.systemAvailableFeatures }.getOrNull()
            ?: emptyArray()
        val versionInt = features
            .firstOrNull { it.name == "android.hardware.vulkan.version" }
            ?.version ?: 0
        val version = if (versionInt != 0) {
            GpuInfo.decodeVulkanVersion(versionInt)
        } else {
            "Not supported"
        }
        val level = features
            .firstOrNull { it.name == "android.hardware.vulkan.level" }
            ?.version
        val compute = features.any { it.name == "android.hardware.vulkan.compute" }
        val extensionPack = runCatching {
            packageManager.hasSystemFeature(PackageManager.FEATURE_OPENGLES_EXTENSION_PACK)
        }.getOrDefault(false)
        val flags = buildList {
            if (versionInt != 0) add("Vulkan $version")
            if (level != null) add("Level $level")
            if (compute) add("Compute")
            if (extensionPack) add("Extension pack")
        }
        return VulkanInfo(version, flags)
    }

    /**
     * Detect the counter files once. Freq and busy are detected
     * independently (first readable wins per value); a file only
     * counts when it parses to a number.
     */
    private fun detectCounters() {
        if (countersDetected) return
        countersDetected = true

        val kgsl = File("/sys/class/kgsl/kgsl-3d0")
        val freqCandidates = mutableListOf<File>()
        freqCandidates += File(kgsl, "gpuclk")
        freqCandidates += File(kgsl, "devfreq/cur_freq")
        freqCandidates += devfreqDirs().map { File(it, "cur_freq") }
        freqPath = freqCandidates.firstOrNull { readSysfsLong(it) != null }

        val busyCandidates = mutableListOf<File>()
        busyCandidates += File(kgsl, "gpu_busy_percentage")
        busyCandidates += File("/sys/kernel/gpu/gpu_busy")
        busyCandidates += maliPlatformDirs().map { File(it, "utilization") }
        busyPath = busyCandidates.firstOrNull { readSysfsLong(it) != null }

        val maxCandidates = mutableListOf<File>()
        maxCandidates += File(kgsl, "devfreq/available_frequencies")
        maxCandidates += File(kgsl, "max_gpuclk")
        freqPath?.parentFile?.let { maxCandidates += File(it, "available_frequencies") }
        maxFreqPath = maxCandidates.firstOrNull { readMaxFreqMhz(it) != null }
        Log.d(
            TAG,
            "GPU counters: freq=${freqPath?.path} busy=${busyPath?.path} max=${maxFreqPath?.path}"
        )
    }

    /** Devfreq dirs whose name mentions gpu or mali. */
    private fun devfreqDirs(): List<File> {
        return File("/sys/class/devfreq").listFiles()
            ?.filter { it.name.contains("gpu", ignoreCase = true) || it.name.contains("mali", ignoreCase = true) }
            ?: emptyList()
    }

    /** Platform dirs whose name mentions mali. */
    private fun maliPlatformDirs(): List<File> {
        return File("/sys/devices/platform").listFiles()
            ?.filter { it.name.contains("mali", ignoreCase = true) }
            ?: emptyList()
    }

    /** A sysfs long (first token); null when unreadable or unparsable. */
    private fun readSysfsLong(file: File): Long? {
        return try {
            if (!file.canRead()) return null
            file.bufferedReader().useLines { lines ->
                lines.firstOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toLongOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Max frequency in MHz from an available_frequencies list
     * (space-separated Hz) or a max_gpuclk file (single Hz value).
     */
    private fun readMaxFreqMhz(file: File): Int? {
        return try {
            if (!file.canRead()) return null
            val text = file.readText().trim()
            if (text.isEmpty()) return null
            val hz = text.split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.maxOrNull()
                ?: return null
            if (hz <= 0) null else (hz / 1_000_000).toInt().takeIf { it > 0 }
        } catch (_: Exception) {
            null
        }
    }

    private fun pushHistory(history: ArrayDeque<Float>, value: Float) {
        history.addLast(value)
        while (history.size > HISTORY_POINTS) history.removeFirst()
    }

    companion object {
        private const val TAG = "RealGpuRepository"
        private const val HISTORY_POINTS = 60
    }
}
