package com.shabab.rubidium.ui.lab.tests

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Arrays
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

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
    val abortedReason: String? = null
)

internal object PerformanceComputeKernels {

    fun runPrimeSieve(limit: Int = 32_768): Int {
        val isComposite = BooleanArray(limit + 1)
        var primes = 0
        var p = 2
        while (p * p <= limit) {
            if (!isComposite[p]) {
                var m = p * p
                while (m <= limit) {
                    isComposite[m] = true
                    m += p
                }
            }
            p += 1
        }
        for (i in 2..limit) {
            if (!isComposite[i]) primes += 1
        }
        return primes
    }

    fun runMatrixMultiply(dim: Int = 40): Float {
        val n = dim * dim
        val a = FloatArray(n) { ((it * 13) % 97) * 0.01f }
        val b = FloatArray(n) { ((it * 29) % 89) * 0.01f }
        val c = FloatArray(n)
        for (i in 0 until dim) {
            val rowOff = i * dim
            for (k in 0 until dim) {
                val aik = a[rowOff + k]
                val bOff = k * dim
                for (j in 0 until dim) {
                    c[rowOff + j] += aik * b[bOff + j]
                }
            }
        }
        return c[n - 1]
    }

    fun runSha256Hash(digest: MessageDigest, block: ByteArray, seed: Int): Int {
        block[0] = (seed and 0xFF).toByte()
        block[1] = ((seed ushr 8) and 0xFF).toByte()
        digest.reset()
        digest.update(block)
        val out = digest.digest()
        return out[0].toInt() and 0xFF
    }

    fun runMandelbrot(width: Int = 64, height: Int = 64, maxIter: Int = 28): Int {
        var totalIter = 0
        for (py in 0 until height) {
            val y0 = (py.toFloat() / height) * 2.4f - 1.2f
            for (px in 0 until width) {
                val x0 = (px.toFloat() / width) * 3.0f - 2.0f
                var x = 0f
                var y = 0f
                var iter = 0
                while (x * x + y * y <= 4f && iter < maxIter) {
                    val xTemp = x * x - y * y + x0
                    y = 2f * x * y + y0
                    x = xTemp
                    iter += 1
                }
                totalIter += iter
            }
        }
        return totalIter
    }

    fun runIntSorting(source: IntArray, work: IntArray, seed: Int): Int {
        System.arraycopy(source, 0, work, 0, source.size)
        if (work.isNotEmpty()) {
            work[0] = seed xor 0x5A5A
        }
        Arrays.sort(work)
        return work[work.size / 2]
    }

    fun runKernelOnce(
        kind: CpuKernelKind,
        digest: MessageDigest,
        hashBlock: ByteArray,
        sortSource: IntArray,
        sortWork: IntArray,
        seed: Int
    ): Int = when (kind) {
        CpuKernelKind.PRIME_SIEVE -> runPrimeSieve()
        CpuKernelKind.MATRIX_MULTIPLY -> runMatrixMultiply().toInt()
        CpuKernelKind.SHA256_HASHING -> runSha256Hash(digest, hashBlock, seed)
        CpuKernelKind.MANDELBROT -> runMandelbrot()
        CpuKernelKind.SORTING -> runIntSorting(sortSource, sortWork, seed)
    }
}

internal fun executeCpuBenchmarkBlocking(
    mode: CpuBenchMode,
    durationSeconds: Int,
    shouldStop: () -> Boolean,
    abortReasonProvider: () -> String?,
    currentTempProvider: () -> Float,
    onProgress: (CpuBenchmarkProgress) -> Unit
): CpuBenchmarkOutcome {
    val kernels = CpuKernelKind.entries
    val totalMs = (durationSeconds.coerceAtLeast(1) * 1000L)
    val perKernelMs = (totalMs / kernels.size).coerceAtLeast(150L)
    val threads = mode.threadCountProvider()

    val speedSamples = mutableListOf<Float>()
    val firstWindowSamples = mutableListOf<Float>()
    val lastWindowSamples = mutableListOf<Float>()
    val kernelTotals = mutableMapOf<CpuKernelKind, Long>()
    var peakTemp = currentTempProvider()
    var abortedReason: String? = null

    val startAllNs = System.nanoTime()
    val sampleIntervalNs = if (totalMs >= 5_000L) 500_000_000L else (totalMs * 1_000_000L / 8L).coerceAtLeast(40_000_000L)
    val firstWindowCutoffMs = if (totalMs >= 6_000L) 3_000L else (totalMs / 3L).coerceAtLeast(100L)
    val lastWindowStartMs = (totalMs - firstWindowCutoffMs).coerceAtLeast(firstWindowCutoffMs)

    val sortSource = IntArray(8_192) { (it * 1103515245 + 12345) }

    for (kernelIdx in kernels.indices) {
        if (shouldStop()) {
            abortedReason = abortReasonProvider() ?: "Cancelled"
            break
        }
        val kind = kernels[kernelIdx]
        val kernelStartNs = System.nanoTime()
        val kernelEndNs = kernelStartNs + perKernelMs * 1_000_000L
        val opsCounter = AtomicLong(0L)
        val running = AtomicBoolean(true)

        val workers = (0 until threads).map { threadId ->
            Thread({
                val digest = MessageDigest.getInstance("SHA-256")
                val hashBlock = ByteArray(16_384) { ((it + threadId) and 0xFF).toByte() }
                val sortWork = IntArray(sortSource.size)
                var seed = threadId * 97 + 1
                var sink = 0
                while (running.get() && !shouldStop()) {
                    sink = sink xor PerformanceComputeKernels.runKernelOnce(
                        kind = kind,
                        digest = digest,
                        hashBlock = hashBlock,
                        sortSource = sortSource,
                        sortWork = sortWork,
                        seed = seed
                    )
                    seed += 1
                    opsCounter.incrementAndGet()
                }
                if (sink == Int.MIN_VALUE) opsCounter.addAndGet(0L)
            }, "rb-cpu-bench-$threadId").apply { start() }
        }

        var prevTickOps = 0L
        var prevTickNs = System.nanoTime()

        while (System.nanoTime() < kernelEndNs) {
            if (shouldStop()) {
                abortedReason = abortReasonProvider() ?: "Cancelled"
                break
            }
            val sleepMs = minOf(80L, ((kernelEndNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L))
            try {
                Thread.sleep(sleepMs)
            } catch (_: InterruptedException) {
                abortedReason = "Cancelled"
                break
            }
            val nowNs = System.nanoTime()
            if (nowNs - prevTickNs >= sampleIntervalNs || nowNs >= kernelEndNs) {
                val curOps = opsCounter.get()
                val deltaOps = (curOps - prevTickOps).coerceAtLeast(1L)
                val deltaSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.01)
                val opsPerSec = (deltaOps / deltaSec).toFloat()
                prevTickOps = curOps
                prevTickNs = nowNs

                val elapsedMs = (nowNs - startAllNs) / 1_000_000L
                speedSamples.add(opsPerSec)
                if (elapsedMs <= firstWindowCutoffMs) firstWindowSamples.add(opsPerSec)
                if (elapsedMs >= lastWindowStartMs) lastWindowSamples.add(opsPerSec)

                val t = currentTempProvider()
                if (t > peakTemp) peakTemp = t

                val kernelFrac = ((nowNs - kernelStartNs).toFloat() / (perKernelMs * 1_000_000f)).coerceIn(0f, 1f)
                val overallProgress = ((kernelIdx + kernelFrac) / kernels.size.toFloat()).coerceIn(0f, 1f)
                val snapshotMap = kernelTotals.toMutableMap().apply {
                    val elapsedKernelSec = ((nowNs - kernelStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    put(kind, (curOps / elapsedKernelSec).toLong().coerceAtLeast(1L))
                }
                val liveScore = computeNormalizedCpuScore(speedSamples, threads)
                onProgress(
                    CpuBenchmarkProgress(
                        currentKernel = kind,
                        progress = overallProgress,
                        elapsedMs = elapsedMs,
                        liveScore = liveScore,
                        speedSeries = speedSamples.toList(),
                        kernelOpsPerSec = snapshotMap
                    )
                )
            }
        }

        running.set(false)
        workers.forEach { runCatching { it.join(1_000L) } }

        val elapsedKernelSec = ((System.nanoTime() - kernelStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        kernelTotals[kind] = (opsCounter.get() / elapsedKernelSec).toLong().coerceAtLeast(1L)

        if (abortedReason != null) break
    }

    val firstAvg = firstWindowSamples.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        ?: speedSamples.firstOrNull()
        ?: 1f
    val lastAvg = lastWindowSamples.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        ?: speedSamples.lastOrNull()
        ?: firstAvg
    val sustainedPct = if (firstAvg > 0f) {
        ((lastAvg / firstAvg) * 100f).coerceIn(10f, 120f)
    } else {
        100f
    }

    val finalScore = computeNormalizedCpuScore(speedSamples, threads)
    return CpuBenchmarkOutcome(
        mode = mode,
        totalScore = finalScore,
        sustainedPct = sustainedPct,
        speedSeries = if (speedSamples.size >= 2) speedSamples else listOf(finalScore.toFloat(), finalScore.toFloat()),
        kernelOpsPerSec = kernelTotals.toMap(),
        peakTempC = peakTemp,
        abortedReason = abortedReason
    )
}

private fun computeNormalizedCpuScore(samples: List<Float>, threads: Int): Int {
    if (samples.isEmpty()) return 0
    val meanOps = samples.average().toFloat()
    // Relative arbitrary scale calibrated inside Rubidium only
    return (meanOps * 18f + threads * 25f).toInt().coerceAtLeast(1)
}

internal fun executeRamBenchmarkBlocking(
    context: Context,
    targetCapMbOverride: Int? = null,
    shouldStop: () -> Boolean,
    abortReasonProvider: () -> String?,
    onStep: (phaseLabel: String, progress: Float) -> Unit
): RamTestOutcome {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am?.getMemoryInfo(memInfo) }
    val availBytes = memInfo.availMem.coerceAtLeast(32L * 1024L * 1024L)

    // Bandwidth buffer (4 MB on device, 2 MB if tight)
    val bwBytes = if (targetCapMbOverride != null) {
        (targetCapMbOverride.coerceIn(1, 32) * 1024 * 1024)
    } else {
        (4 * 1024 * 1024).coerceAtMost((availBytes / 16L).toInt().coerceAtLeast(1 * 1024 * 1024))
    }

    onStep("Sequential write bandwidth", 0.10f)
    val srcBuf = ByteArray(bwBytes)
    val dstBuf = ByteArray(bwBytes)
    var blackhole = 0

    // Sequential Write
    val writeRounds = 6
    val writeStartNs = System.nanoTime()
    for (r in 0 until writeRounds) {
        if (shouldStop()) {
            return RamTestOutcome(0f, 0f, 0f, 0f, 0L, availBytes, 0, abortReasonProvider() ?: "Cancelled")
        }
        Arrays.fill(srcBuf, (0x55 xor r).toByte())
    }
    val writeSec = ((System.nanoTime() - writeStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
    val seqWriteMBs = ((bwBytes.toDouble() * writeRounds) / (1024.0 * 1024.0) / writeSec).toFloat()

    // Sequential Read
    onStep("Sequential read bandwidth", 0.25f)
    val readStartNs = System.nanoTime()
    var sum = 0L
    for (r in 0 until writeRounds) {
        if (shouldStop()) {
            return RamTestOutcome(seqWriteMBs, 0f, 0f, 0f, 0L, availBytes, 0, abortReasonProvider() ?: "Cancelled")
        }
        var i = 0
        while (i < srcBuf.size) {
            sum += srcBuf[i]
            i += 16
        }
    }
    blackhole = blackhole xor sum.toInt()
    val readSec = ((System.nanoTime() - readStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
    val seqReadMBs = ((bwBytes.toDouble() * writeRounds) / (1024.0 * 1024.0) / readSec).toFloat()

    // Sequential Copy
    onStep("Sequential copy bandwidth", 0.40f)
    val copyStartNs = System.nanoTime()
    for (r in 0 until writeRounds) {
        if (shouldStop()) {
            return RamTestOutcome(seqWriteMBs, seqReadMBs, 0f, 0f, 0L, availBytes, 0, abortReasonProvider() ?: "Cancelled")
        }
        System.arraycopy(srcBuf, 0, dstBuf, 0, bwBytes)
    }
    val copySec = ((System.nanoTime() - copyStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
    val seqCopyMBs = ((bwBytes.toDouble() * writeRounds) / (1024.0 * 1024.0) / copySec).toFloat()

    // Random access latency via Sattolo pointer-chase ring
    onStep("Random access latency", 0.55f)
    val ringSize = 262_144 // 1 MB ring (exceeds small L1 cache cleanly)
    val ring = IntArray(ringSize) { it }
    var rng = 0x13579BDF
    for (i in ringSize - 1 downTo 1) {
        rng = rng * 1664525 + 1013904223
        val j = ((rng ushr 1) % i).coerceIn(0, i - 1)
        val tmp = ring[i]
        ring[i] = ring[j]
        ring[j] = tmp
    }
    val hops = 600_000
    var idx = 0
    val latStartNs = System.nanoTime()
    for (h in 0 until hops) {
        idx = ring[idx]
    }
    val latElapsedNs = (System.nanoTime() - latStartNs).coerceAtLeast(1L)
    blackhole = blackhole xor idx
    val randomLatencyNs = (latElapsedNs.toDouble() / hops.toDouble()).toFloat()

    // Stability check: up to 25% of available RAM (direct buffers capped cleanly before OOM)
    onStep("Allocating stability test blocks (up to 25% available RAM)", 0.65f)
    val quarterAvailBytes = availBytes / 4L
    val capBytes = targetCapMbOverride?.let { it.toLong() * 1024L * 1024L }
        ?: quarterAvailBytes.coerceAtMost(Runtime.getRuntime().maxMemory().coerceAtLeast(64L * 1024L * 1024L))
    val chunkSize = 4 * 1024 * 1024 // 4 MB chunks
    val targetChunks = (capBytes / chunkSize).toInt().coerceAtLeast(1)

    val directBlocks = mutableListOf<ByteBuffer>()
    var allocatedBytes = 0L
    var mismatches = 0
    var abortedReason: String? = null

    try {
        for (c in 0 until targetChunks) {
            if (shouldStop()) {
                abortedReason = abortReasonProvider() ?: "Aborted on low memory or cancellation"
                break
            }
            val liveInfo = ActivityManager.MemoryInfo()
            runCatching { am?.getMemoryInfo(liveInfo) }
            if (liveInfo.lowMemory) {
                abortedReason = "Aborted on low-memory warning"
                break
            }
            val allocOk = try {
                val buf = ByteBuffer.allocateDirect(chunkSize)
                directBlocks.add(buf)
                allocatedBytes += chunkSize
                true
            } catch (_: OutOfMemoryError) {
                false
            }
            if (!allocOk) break
        }

        val patterns = byteArrayOf(0x55.toByte(), 0xAA.toByte())
        for (pIdx in patterns.indices) {
            if (abortedReason != null || shouldStop()) {
                abortedReason = abortedReason ?: abortReasonProvider() ?: "Aborted"
                break
            }
            val pat = patterns[pIdx]
            val fillRow = ByteArray(4096) { pat }
            val verifyRow = ByteArray(4096)
            val patternName = if (pat == 0x55.toByte()) "0x55" else "0xAA"
            onStep("Writing & verifying pattern $patternName", 0.72f + pIdx * 0.13f)

            for (block in directBlocks) {
                if (shouldStop()) {
                    abortedReason = abortReasonProvider() ?: "Aborted"
                    break
                }
                block.clear()
                while (block.hasRemaining()) {
                    val toPut = minOf(fillRow.size, block.remaining())
                    block.put(fillRow, 0, toPut)
                }
                block.flip()
                while (block.hasRemaining()) {
                    val toRead = minOf(verifyRow.size, block.remaining())
                    block.get(verifyRow, 0, toRead)
                    for (k in 0 until toRead) {
                        if (verifyRow[k] != pat) {
                            mismatches += 1
                        }
                    }
                }
            }
        }
    } finally {
        directBlocks.clear()
    }

    if (blackhole == Int.MIN_VALUE) {
        mismatches += 0
    }

    return RamTestOutcome(
        seqWriteMBs = seqWriteMBs,
        seqReadMBs = seqReadMBs,
        seqCopyMBs = seqCopyMBs,
        randomLatencyNs = randomLatencyNs,
        verifiedBytes = allocatedBytes,
        totalAvailRamBytes = availBytes,
        mismatches = mismatches,
        abortedReason = abortedReason
    )
}

internal fun cleanupStaleStorageBenchFiles(cacheDir: File) {
    runCatching {
        cacheDir.listFiles { file ->
            file.isFile && file.name.startsWith("rubidium_storage_bench_") && file.name.endsWith(".tmp")
        }?.forEach { stale ->
            runCatching { stale.delete() }
        }
    }
}

internal fun executeStorageBenchmarkBlocking(
    cacheDir: File,
    selectedSizeMb: Int,
    actualTempBytesOverride: Long? = null,
    availableBytesOverride: Long? = null,
    shouldStop: () -> Boolean,
    abortReasonProvider: () -> String?,
    onStep: (phaseLabel: String, progress: Float) -> Unit
): StorageSpeedOutcome {
    cleanupStaleStorageBenchFiles(cacheDir)
    val targetBytes = actualTempBytesOverride ?: (selectedSizeMb.toLong() * 1024L * 1024L)
    val freeBytes = availableBytesOverride ?: runCatching { StatFs(cacheDir.absolutePath).availableBytes }.getOrDefault(0L)
    val minRequired = targetBytes + 32L * 1024L * 1024L
    if (availableBytesOverride == null && freeBytes < minRequired) {
        return StorageSpeedOutcome(
            selectedSizeMb = selectedSizeMb,
            actualBytesWritten = 0L,
            freeBytesBefore = freeBytes,
            seqWriteMBs = 0f,
            seqReadMBs = 0f,
            randReadIops = 0,
            randWriteIops = 0,
            tempFilesCleaned = true,
            abortedReason = "Insufficient free space for ${selectedSizeMb} MB test"
        )
    }

    val tempFile = File(cacheDir, "rubidium_storage_bench_${System.currentTimeMillis()}.tmp")
    var seqWriteMBs = 0f
    var seqReadMBs = 0f
    var randReadIops = 0
    var randWriteIops = 0
    var writtenBytes = 0L
    var abortedReason: String? = null

    try {
        val ioChunk = ByteArray(256 * 1024) { (it * 31 and 0xFF).toByte() }
        onStep("Sequential write (${selectedSizeMb} MB)", 0.15f)
        val writeStartNs = System.nanoTime()
        FileOutputStream(tempFile).use { fos ->
            var remaining = targetBytes
            while (remaining > 0L) {
                if (shouldStop()) {
                    abortedReason = abortReasonProvider() ?: "Cancelled"
                    break
                }
                val chunk = minOf(ioChunk.size.toLong(), remaining).toInt()
                fos.write(ioChunk, 0, chunk)
                writtenBytes += chunk
                remaining -= chunk
            }
            if (abortedReason == null) {
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        }
        val writeSec = ((System.nanoTime() - writeStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
        seqWriteMBs = (writtenBytes / (1024.0 * 1024.0) / writeSec).toFloat()

        if (abortedReason == null) {
            onStep("Sequential read (${selectedSizeMb} MB)", 0.45f)
            val readStartNs = System.nanoTime()
            var totalRead = 0L
            FileInputStream(tempFile).use { fis ->
                while (true) {
                    if (shouldStop()) {
                        abortedReason = abortReasonProvider() ?: "Cancelled"
                        break
                    }
                    val n = fis.read(ioChunk)
                    if (n <= 0) break
                    totalRead += n
                }
            }
            val readSec = ((System.nanoTime() - readStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
            seqReadMBs = (totalRead / (1024.0 * 1024.0) / readSec).toFloat()
        }

        if (abortedReason == null && writtenBytes >= 4096L) {
            val block4k = ByteArray(4096) { 0x3C }
            val totalBlocks = (writtenBytes / 4096L).coerceAtLeast(1L)
            val randOps = 512

            onStep("Random 4 KB write IOPS", 0.72f)
            RandomAccessFile(tempFile, "rw").use { raf ->
                var rng = 0x2468ACE1
                val rwStartNs = System.nanoTime()
                var doneOps = 0
                for (op in 0 until randOps) {
                    if (shouldStop()) {
                        abortedReason = abortReasonProvider() ?: "Cancelled"
                        break
                    }
                    rng = rng * 1664525 + 1013904223
                    val blockIdx = abs(rng.toLong()) % totalBlocks
                    raf.seek(blockIdx * 4096L)
                    raf.write(block4k)
                    doneOps += 1
                }
                runCatching { raf.fd.sync() }
                val rwSec = ((System.nanoTime() - rwStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
                randWriteIops = (doneOps / rwSec).toInt().coerceAtLeast(1)
            }

            if (abortedReason == null) {
                onStep("Random 4 KB read IOPS", 0.90f)
                RandomAccessFile(tempFile, "r").use { raf ->
                    var rng = 0x13572468
                    val rrStartNs = System.nanoTime()
                    var doneOps = 0
                    for (op in 0 until randOps) {
                        if (shouldStop()) {
                            abortedReason = abortReasonProvider() ?: "Cancelled"
                            break
                        }
                        rng = rng * 1664525 + 1013904223
                        val blockIdx = abs(rng.toLong()) % totalBlocks
                        raf.seek(blockIdx * 4096L)
                        raf.read(block4k)
                        doneOps += 1
                    }
                    val rrSec = ((System.nanoTime() - rrStartNs) / 1_000_000_000.0).coerceAtLeast(0.0001)
                    randReadIops = (doneOps / rrSec).toInt().coerceAtLeast(1)
                }
            }
        }
    } finally {
        runCatching { tempFile.delete() }
    }

    val cleaned = !tempFile.exists()
    return StorageSpeedOutcome(
        selectedSizeMb = selectedSizeMb,
        actualBytesWritten = writtenBytes,
        freeBytesBefore = freeBytes,
        seqWriteMBs = seqWriteMBs,
        seqReadMBs = seqReadMBs,
        randReadIops = randReadIops,
        randWriteIops = randWriteIops,
        tempFilesCleaned = cleaned,
        abortedReason = abortedReason
    )
}
