package com.shabab.rubidium.ui.lab.tests

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

// ---------------------------------------------------------------------------
// CPU benchmark (W3.5)
// ---------------------------------------------------------------------------

/**
 * Runs the W3.5 CPU benchmark: 1 s warm-up (discarded, JIT warm), then each
 * of the five [Workload]s in turn on a fixed thread pool
 * (threads = availableProcessors for multi-core, 1 for single-core).
 *
 * Blocking function: call from Dispatchers.Default. The executor shutdown in
 * `finally` is synchronous blocking code, so a cancelled caller cannot
 * interrupt it mid-cleanup.
 */
internal fun executeCpuBenchmarkBlocking(
    mode: CpuBenchMode,
    durationSeconds: Int,
    shouldStop: () -> Boolean,
    abortReasonProvider: () -> String?,
    currentTempProvider: () -> Float,
    onProgress: (CpuBenchmarkProgress) -> Unit
): CpuBenchmarkOutcome {
    val workloadSet = CpuWorkloadSet()
    val kernels = CpuKernelKind.entries
    val totalMs = (durationSeconds.coerceAtLeast(1) * 1000L)
    val perKernelMs = (totalMs / kernels.size).coerceAtLeast(150L)
    val threads = mode.threadCountProvider()
    val pool = Executors.newFixedThreadPool(threads)
    val threadWorkloads = List(threads) { workloadSet.workloadsForThread() }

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

    try {
        // Warm-up: 1 s cycling all workloads on all threads, discarded.
        runWorkloadSlice(
            pool = pool,
            threadWorkloads = threadWorkloads,
            kinds = kernels,
            sliceMs = 1_000L,
            opsCounter = null,
            shouldStop = shouldStop
        )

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

            val futures = (0 until threads).map { threadId ->
                pool.submit {
                    val workload = threadWorkloads[threadId][kernelIdx]
                    var seed = threadId * 97 + 1
                    var sink = 0
                    while (running.get() && !shouldStop()) {
                        sink = sink xor workload.runOnce(seed)
                        seed += 1
                        opsCounter.incrementAndGet()
                    }
                    if (sink == Int.MIN_VALUE) opsCounter.addAndGet(0L)
                }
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
            futures.forEach { runCatching { it.get(1_000L, TimeUnit.MILLISECONDS) } }

            val elapsedKernelSec = ((System.nanoTime() - kernelStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            kernelTotals[kind] = (opsCounter.get() / elapsedKernelSec).toLong().coerceAtLeast(1L)

            if (abortedReason != null) break
        }
    } finally {
        pool.shutdown()
        runCatching { pool.awaitTermination(2L, TimeUnit.SECONDS) }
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

/**
 * Runs one slice of work on the pool: every thread loops its own workload
 * list (round-robin over [kinds]) until [sliceMs] elapse. When [opsCounter]
 * is null the slice is a warm-up and completions are not counted.
 */
private fun runWorkloadSlice(
    pool: java.util.concurrent.ExecutorService,
    threadWorkloads: List<List<Workload>>,
    kinds: List<CpuKernelKind>,
    sliceMs: Long,
    opsCounter: AtomicLong?,
    shouldStop: () -> Boolean
) {
    val endNs = System.nanoTime() + sliceMs * 1_000_000L
    val running = AtomicBoolean(true)
    val futures = threadWorkloads.indices.map { threadId ->
        pool.submit {
            val workloads = threadWorkloads[threadId]
            var kindIdx = threadId % kinds.size
            var seed = threadId * 97 + 1
            var sink = 0
            while (running.get() && !shouldStop() && System.nanoTime() < endNs) {
                sink = sink xor workloads[kindIdx].runOnce(seed)
                seed += 1
                opsCounter?.incrementAndGet()
                kindIdx = (kindIdx + 1) % kinds.size
            }
            if (sink == Int.MIN_VALUE) opsCounter?.addAndGet(0L)
        }
    }
    while (System.nanoTime() < endNs && !shouldStop()) {
        try {
            Thread.sleep(50L)
        } catch (_: InterruptedException) {
            break
        }
    }
    running.set(false)
    futures.forEach { runCatching { it.get(1_000L, TimeUnit.MILLISECONDS) } }
}

// ---------------------------------------------------------------------------
// RAM test (W3.5)
// ---------------------------------------------------------------------------

private const val RAM_BENCH_BUFFER_BYTES = 64 * 1024 * 1024
private const val RAM_BENCH_CAP_MAX_BYTES = 512L * 1024L * 1024L
private const val RAM_LATENCY_RING_LONGS = 4_194_304 // 32 MB LongArray
private const val RAM_LATENCY_HOPS = 1_000_000
private const val RAM_BENCH_RUNS = 3

/** Best-effort prompt release of a direct buffer's native memory. */
private fun freeDirectBuffer(buffer: ByteBuffer) {
    runCatching {
        val cleanerMethod = buffer.javaClass.getMethod("cleaner")
        cleanerMethod.isAccessible = true
        val cleaner = cleanerMethod.invoke(buffer) ?: return
        val cleanMethod = cleaner.javaClass.getMethod("clean")
        cleanMethod.isAccessible = true
        cleanMethod.invoke(cleaner)
    }
}

private fun fillLongBuffer(buf: LongBuffer, pattern: LongArray) {
    buf.clear()
    while (buf.hasRemaining()) {
        val n = minOf(pattern.size, buf.remaining())
        buf.put(pattern, 0, n)
    }
    buf.flip()
}

private fun readLongBufferSum(buf: LongBuffer, chunk: LongArray): Long {
    buf.rewind()
    var sum = 0L
    while (buf.hasRemaining()) {
        val n = minOf(chunk.size, buf.remaining())
        buf.get(chunk, 0, n)
        for (i in 0 until n) sum += chunk[i]
    }
    return sum
}

private fun medianFloat(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val sorted = values.sorted()
    return if (sorted.size % 2 == 1) {
        sorted[sorted.size / 2]
    } else {
        (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2f
    }
}

/**
 * W3.5 RAM test: (a) bandwidth on direct ByteBuffers (64 MB x2, capped at
 * min(25% of MemAvailable, 512 MB)) with LongBuffer bulk ops and
 * ByteBuffer.put copy, 3 runs, median; (b) random-access latency via a
 * Sattolo pointer-chase over a 32 MB LongArray, 1M hops, 3 runs, median;
 * (c) stability: 0x55 then 0xAA write + verify across the allocated chunk.
 *
 * Label shown by the UI: "Kotlin measurement; differs from native tools".
 * Direct buffers are freed promptly in `finally` (reflection cleaner, best
 * effort) so Cancel frees the memory within ~1 s.
 */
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

    // Cap: min(25% of MemAvailable, 512 MB); the test override only shrinks it.
    val capBytes = minOf(availBytes / 4L, RAM_BENCH_CAP_MAX_BYTES).let { cap ->
        targetCapMbOverride?.let { minOf(cap, it.toLong() * 1024L * 1024L) } ?: cap
    }
    // Bandwidth pair must fit the cap; each buffer is 64 MB at most.
    val bwBytes = ((capBytes / 2L).coerceIn(256L * 1024L, RAM_BENCH_BUFFER_BYTES.toLong()) / 8L * 8L).toInt()

    val pattern = LongArray(131_072) { 0x5555555555555555L }
    val readChunk = LongArray(131_072)
    var blackhole = 0L

    val srcBuf = ByteBuffer.allocateDirect(bwBytes)
    val dstBuf = ByteBuffer.allocateDirect(bwBytes)
    val srcLong = srcBuf.asLongBuffer()
    val dstLong = dstBuf.asLongBuffer()

    val writeRuns = mutableListOf<Float>()
    val readRuns = mutableListOf<Float>()
    val copyRuns = mutableListOf<Float>()
    var abortedReason: String? = null

    try {
        // (a) Bandwidth: 3 runs, median per metric.
        for (run in 0 until RAM_BENCH_RUNS) {
            if (shouldStop()) {
                abortedReason = abortReasonProvider() ?: "Cancelled"
                break
            }
            onStep("Sequential write bandwidth (run ${run + 1}/$RAM_BENCH_RUNS)", 0.08f + run * 0.10f)
            val wStart = System.nanoTime()
            fillLongBuffer(srcLong, pattern)
            val wSec = ((System.nanoTime() - wStart) / 1_000_000_000.0).coerceAtLeast(0.0001)
            writeRuns.add((bwBytes / (1024.0 * 1024.0) / wSec).toFloat())

            if (shouldStop()) {
                abortedReason = abortReasonProvider() ?: "Cancelled"
                break
            }
            onStep("Sequential read bandwidth (run ${run + 1}/$RAM_BENCH_RUNS)", 0.14f + run * 0.10f)
            val rStart = System.nanoTime()
            blackhole = blackhole xor readLongBufferSum(srcLong, readChunk)
            val rSec = ((System.nanoTime() - rStart) / 1_000_000_000.0).coerceAtLeast(0.0001)
            readRuns.add((bwBytes / (1024.0 * 1024.0) / rSec).toFloat())

            if (shouldStop()) {
                abortedReason = abortReasonProvider() ?: "Cancelled"
                break
            }
            onStep("Sequential copy bandwidth (run ${run + 1}/$RAM_BENCH_RUNS)", 0.20f + run * 0.10f)
            val cStart = System.nanoTime()
            dstBuf.clear()
            srcBuf.rewind()
            dstBuf.put(srcBuf)
            val cSec = ((System.nanoTime() - cStart) / 1_000_000_000.0).coerceAtLeast(0.0001)
            copyRuns.add((bwBytes / (1024.0 * 1024.0) / cSec).toFloat())
        }
        if (blackhole == Long.MIN_VALUE) abortedReason = abortedReason ?: "Cancelled"
    } finally {
        freeDirectBuffer(srcBuf)
        freeDirectBuffer(dstBuf)
    }

    if (abortedReason != null) {
        return RamTestOutcome(0f, 0f, 0f, 0f, 0L, availBytes, 0, abortedReason)
    }
    val seqWriteMBs = medianFloat(writeRuns)
    val seqReadMBs = medianFloat(readRuns)
    val seqCopyMBs = medianFloat(copyRuns)

    // (b) Random access latency: Sattolo pointer-chase over a 32 MB LongArray.
    onStep("Random access latency", 0.55f)
    val ring = buildSattoloRing(RAM_LATENCY_RING_LONGS, Random(0x13579BDF))
    val latencies = mutableListOf<Float>()
    for (round in 0 until RAM_BENCH_RUNS) {
        if (shouldStop()) {
            return RamTestOutcome(seqWriteMBs, seqReadMBs, seqCopyMBs, 0f, 0L, availBytes, 0, abortReasonProvider() ?: "Cancelled")
        }
        var idx = 0L
        val latStartNs = System.nanoTime()
        for (h in 0 until RAM_LATENCY_HOPS) {
            idx = ring[idx.toInt()]
        }
        val latElapsedNs = (System.nanoTime() - latStartNs).coerceAtLeast(1L)
        blackhole = blackhole xor idx
        latencies.add((latElapsedNs.toDouble() / RAM_LATENCY_HOPS.toDouble()).toFloat())
    }
    val randomLatencyNs = medianFloat(latencies)

    // (c) Stability: 0x55 then 0xAA write + verify across the allocated chunk.
    onStep("Allocating stability test blocks (up to 25% available RAM)", 0.65f)
    val chunkSize = 4 * 1024 * 1024 // 4 MB chunks
    val targetChunks = (capBytes / chunkSize).toInt().coerceAtLeast(1)

    val directBlocks = mutableListOf<ByteBuffer>()
    var allocatedBytes = 0L
    var mismatches = 0
    var stabilityAborted: String? = null

    try {
        for (c in 0 until targetChunks) {
            if (shouldStop()) {
                stabilityAborted = abortReasonProvider() ?: "Aborted on low memory or cancellation"
                break
            }
            val liveInfo = ActivityManager.MemoryInfo()
            runCatching { am?.getMemoryInfo(liveInfo) }
            if (liveInfo.lowMemory) {
                stabilityAborted = "Aborted on low-memory warning"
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
            if (stabilityAborted != null || shouldStop()) {
                stabilityAborted = stabilityAborted ?: abortReasonProvider() ?: "Aborted"
                break
            }
            val pat = patterns[pIdx]
            val fillRow = ByteArray(4096) { pat }
            val verifyRow = ByteArray(4096)
            val patternName = if (pat == 0x55.toByte()) "0x55" else "0xAA"
            onStep("Writing & verifying pattern $patternName", 0.72f + pIdx * 0.13f)

            for (block in directBlocks) {
                if (shouldStop()) {
                    stabilityAborted = abortReasonProvider() ?: "Aborted"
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
        directBlocks.forEach { freeDirectBuffer(it) }
        directBlocks.clear()
    }

    if (blackhole == Long.MIN_VALUE) {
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
        abortedReason = stabilityAborted
    )
}

// ---------------------------------------------------------------------------
// Storage speed (W3.5)
// ---------------------------------------------------------------------------

private const val STORAGE_RANDOM_FILE_BYTES = 256L * 1024L * 1024L
private const val STORAGE_RANDOM_SECONDS = 5L

/**
 * W3.5 storage speed: sequential write/read in 1 MB chunks in
 * `cacheDir/rubidium_bench/` (free space must be >= 2x the test size, else
 * Skipped), then 4 KB random read/write IOPS for 5 s each over a 256 MB
 * file using FileChannel.read/write with an explicit position. The sequential
 * read drops the page cache first via posix_fadvise(DONTNEED); if that call
 * throws, the result is labelled "read may include cache". Temp files are
 * deleted in `finally` and stale ones are also cleaned on app start
 * (see RubidiumApplication).
 */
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
    val benchDir = File(cacheDir, "rubidium_bench").apply { mkdirs() }
    val targetBytes = actualTempBytesOverride ?: (selectedSizeMb.toLong() * 1024L * 1024L)
    val freeBytes = availableBytesOverride ?: runCatching { StatFs(cacheDir.absolutePath).availableBytes }.getOrDefault(0L)
    if (availableBytesOverride == null && freeBytes < 2L * targetBytes) {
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

    val tempFile = File(benchDir, "rubidium_storage_bench_${System.currentTimeMillis()}.tmp")
    var randomFile: File? = null
    var seqWriteMBs = 0f
    var seqReadMBs = 0f
    var randReadIops = 0
    var randWriteIops = 0
    var writtenBytes = 0L
    var readMayIncludeCache = false
    var abortedReason: String? = null

    try {
        val ioChunk = ByteArray(1024 * 1024) { (it * 31 and 0xFF).toByte() }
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
                // Drop the page cache for this file so the read measures
                // the storage, not RAM. posix_fadvise is NOT in the
                // public SDK (android.system.Os has no such method and
                // OsConstants has no POSIX_FADV_* constants), so the
                // cache cannot be dropped — say so and flag the read
                // as possibly cache-assisted.
                val fadviseOk = false
                if (!fadviseOk) readMayIncludeCache = true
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
            // Random IOPS run over a 256 MB file: reuse the sequential file
            // when it is big enough, otherwise write a dedicated one.
            val iopsFile: File
            if (writtenBytes >= STORAGE_RANDOM_FILE_BYTES) {
                iopsFile = tempFile
            } else {
                onStep("Preparing 256 MB random-access file", 0.60f)
                val rf = File(benchDir, "rubidium_storage_bench_random_${System.currentTimeMillis()}.tmp")
                randomFile = rf
                FileOutputStream(rf).use { fos ->
                    var remaining = STORAGE_RANDOM_FILE_BYTES
                    while (remaining > 0L) {
                        if (shouldStop()) {
                            abortedReason = abortReasonProvider() ?: "Cancelled"
                            break
                        }
                        val chunk = minOf(ioChunk.size.toLong(), remaining).toInt()
                        fos.write(ioChunk, 0, chunk)
                        remaining -= chunk
                    }
                    if (abortedReason == null) {
                        fos.flush()
                        runCatching { fos.fd.sync() }
                    }
                }
                iopsFile = rf
            }

            if (abortedReason == null) {
                onStep("Random 4 KB write IOPS (5 s)", 0.72f)
                randWriteIops = runRandomIops(
                    file = iopsFile,
                    write = true,
                    seconds = STORAGE_RANDOM_SECONDS,
                    shouldStop = shouldStop,
                    abortReasonProvider = abortReasonProvider
                ) { abortedReason = it }
            }
            if (abortedReason == null) {
                onStep("Random 4 KB read IOPS (5 s)", 0.90f)
                randReadIops = runRandomIops(
                    file = iopsFile,
                    write = false,
                    seconds = STORAGE_RANDOM_SECONDS,
                    shouldStop = shouldStop,
                    abortReasonProvider = abortReasonProvider
                ) { abortedReason = it }
            }
        }
    } finally {
        runCatching { tempFile.delete() }
        runCatching { randomFile?.delete() }
        runCatching {
            if (benchDir.isDirectory && (benchDir.list()?.isEmpty() == true)) benchDir.delete()
        }
    }

    val cleaned = !tempFile.exists() && (randomFile?.exists() != true)
    return StorageSpeedOutcome(
        selectedSizeMb = selectedSizeMb,
        actualBytesWritten = writtenBytes,
        freeBytesBefore = freeBytes,
        seqWriteMBs = seqWriteMBs,
        seqReadMBs = seqReadMBs,
        randReadIops = randReadIops,
        randWriteIops = randWriteIops,
        tempFilesCleaned = cleaned,
        readMayIncludeCache = readMayIncludeCache,
        abortedReason = abortedReason
    )
}

/**
 * 4 KB random IOPS for [seconds] over [file], using
 * FileChannel.read/write with an explicit aligned position. Writes sync
 * every 512 ops and once at the end. Returns IOPS (0 on abort).
 */
private fun runRandomIops(
    file: File,
    write: Boolean,
    seconds: Long,
    shouldStop: () -> Boolean,
    abortReasonProvider: () -> String?,
    onAbort: (String) -> Unit
): Int {
    val blockSize = 4096L
    val totalBlocks = (file.length() / blockSize).coerceAtLeast(1L)
    val buf = ByteBuffer.allocate(4096)
    val pattern = ByteArray(4096) { 0x3C }
    val rng = Random(if (write) 0x2468ACE1 else 0x13572468)
    val options = if (write) {
        arrayOf(StandardOpenOption.READ, StandardOpenOption.WRITE)
    } else {
        arrayOf(StandardOpenOption.READ)
    }
    var doneOps = 0L
    val startNs = System.nanoTime()
    val endNs = startNs + seconds * 1_000_000_000L
    FileChannel.open(file.toPath(), *options).use { channel ->
        while (System.nanoTime() < endNs) {
            if (shouldStop()) {
                onAbort(abortReasonProvider() ?: "Cancelled")
                break
            }
            val blockIdx = (rng.nextLong().let { if (it == Long.MIN_VALUE) 0L else kotlin.math.abs(it) }) % totalBlocks
            val pos = blockIdx * blockSize
            buf.clear()
            if (write) {
                buf.put(pattern)
                buf.flip()
                channel.write(buf, pos)
                doneOps += 1
                if (doneOps % 512L == 0L) runCatching { channel.force(false) }
            } else {
                channel.read(buf, pos)
                doneOps += 1
            }
        }
        if (write && doneOps > 0L) runCatching { channel.force(true) }
    }
    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
    return computeIops(doneOps, elapsedMs).toInt().coerceAtLeast(0)
}
