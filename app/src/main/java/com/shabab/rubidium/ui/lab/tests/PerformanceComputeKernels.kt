package com.shabab.rubidium.ui.lab.tests

import java.io.File

enum class CpuBenchMode(val label: String, val threadCountProvider: () -> Int) {
    SINGLE_CORE("Single-core", { 1 }),
    MULTI_CORE("Multi-core", { Runtime.getRuntime().availableProcessors().coerceAtLeast(2) })
}

enum class CpuKernelKind(val label: String) {
    PRIME_SIEVE("Prime sieve"),
    MATRIX_MULTIPLY("Matrix multiply"),
    SHA256_HASHING("SHA-256 hashing"),
    MANDELBROT("Mandelbrot"),
    SORTING("Sorting")
}

data class CpuBenchmarkProgress(
    val currentKernel: CpuKernelKind,
    val progress: Float,
    val elapsedMs: Long,
    val liveScore: Int,
    val speedSeries: List<Float>,
    val kernelOpsPerSec: Map<CpuKernelKind, Long>
)

data class CpuBenchmarkOutcome(
    val mode: CpuBenchMode,
    val totalScore: Int,
    val sustainedPct: Float,
    val speedSeries: List<Float>,
    val kernelOpsPerSec: Map<CpuKernelKind, Long>,
    val peakTempC: Float,
    val abortedReason: String? = null
)

data class RamTestOutcome(
    val seqWriteMBs: Float,
    val seqReadMBs: Float,
    val seqCopyMBs: Float,
    val randomLatencyNs: Float,
    val verifiedBytes: Long,
    val totalAvailRamBytes: Long,
    val mismatches: Int,
    val abortedReason: String? = null
)

data class StorageSpeedOutcome(
    val selectedSizeMb: Int,
    val actualBytesWritten: Long,
    val freeBytesBefore: Long,
    val seqWriteMBs: Float,
    val seqReadMBs: Float,
    val randReadIops: Int,
    val randWriteIops: Int,
    val tempFilesCleaned: Boolean,
    val readMayIncludeCache: Boolean = false,
    val abortedReason: String? = null
)

internal fun cleanupStaleStorageBenchFiles(cacheDir: File) {
    runCatching {
        cacheDir.listFiles { file ->
            file.isFile && file.name.startsWith("rubidium_storage_bench_") && file.name.endsWith(".tmp")
        }?.forEach { stale ->
            runCatching { stale.delete() }
        }
    }
    // W3.5: benchmarks run in cacheDir/rubidium_bench/; a crash can leave
    // temp files there. Clean them too, and drop the (empty) dir.
    runCatching {
        val benchDir = File(cacheDir, "rubidium_bench")
        benchDir.listFiles { file ->
            file.isFile && file.name.startsWith("rubidium_storage_bench_") && file.name.endsWith(".tmp")
        }?.forEach { stale ->
            runCatching { stale.delete() }
        }
        if (benchDir.isDirectory && (benchDir.list()?.isEmpty() == true)) {
            benchDir.delete()
        }
    }
}
