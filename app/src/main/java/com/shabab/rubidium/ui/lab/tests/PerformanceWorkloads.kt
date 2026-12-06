package com.shabab.rubidium.ui.lab.tests

import java.security.MessageDigest
import java.util.Arrays
import kotlin.random.Random

/**
 * Pure-Kotlin CPU workloads for the W3.5 benchmark and stress test.
 *
 * Sizes are the prompt sizes, not the old small-kernel sizes:
 * PrimeSieve(2M), MatrixMultiply(256x256 double), SHA-256 over a 32 MB
 * buffer, Mandelbrot(1024x768, 200 iter), SortInts(3M).
 *
 * One [runOnce] call is one unit of work ("op" in the score math). Each
 * implementation reuses its own buffers across calls so the benchmark
 * measures compute, not allocation. The two big read-only inputs (the 32 MB
 * SHA-256 buffer and the 3M sort source) are shared across all worker
 * threads through [CpuWorkloadSet]; they are never written after
 * construction, so sharing is safe. Per-thread state is the digest, the
 * sieve array, the matrix arrays and the sort work array (~15.5 MB per
 * thread; ~8 threads is ~124 MB plus the 44 MB of shared inputs).
 *
 * The returned Int is a checksum sink: callers must consume it (xor into an
 * accumulator) so the JIT cannot eliminate the work as dead code.
 */
internal interface Workload {
    val kind: CpuKernelKind
    fun runOnce(seed: Int): Int
}

private const val PRIME_SIEVE_LIMIT = 2_000_000
private const val MATRIX_DIM = 256
private const val SHA_BUFFER_BYTES = 32 * 1024 * 1024
private const val MANDELBROT_WIDTH = 1024
private const val MANDELBROT_HEIGHT = 768
private const val MANDELBROT_MAX_ITER = 200
private const val SORT_SIZE = 3_000_000

internal class PrimeSieveWorkload : Workload {
    override val kind: CpuKernelKind = CpuKernelKind.PRIME_SIEVE
    private val isComposite = BooleanArray(PRIME_SIEVE_LIMIT + 1)

    override fun runOnce(seed: Int): Int {
        Arrays.fill(isComposite, false)
        var p = 2
        while (p * p <= PRIME_SIEVE_LIMIT) {
            if (!isComposite[p]) {
                var m = p * p
                while (m <= PRIME_SIEVE_LIMIT) {
                    isComposite[m] = true
                    m += p
                }
            }
            p += 1
        }
        var primes = 0
        for (i in 2..PRIME_SIEVE_LIMIT) {
            if (!isComposite[i]) primes += 1
        }
        return primes xor seed
    }
}

internal class MatrixMultiplyWorkload : Workload {
    override val kind: CpuKernelKind = CpuKernelKind.MATRIX_MULTIPLY
    private val n = MATRIX_DIM * MATRIX_DIM
    private val a = DoubleArray(n) { ((it * 13) % 97) * 0.01 }
    private val b = DoubleArray(n) { ((it * 29) % 89) * 0.01 }
    private val c = DoubleArray(n)

    override fun runOnce(seed: Int): Int {
        Arrays.fill(c, 0.0)
        val dim = MATRIX_DIM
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
        // Checksum over a strided sample so the whole result stays live.
        var acc = 0.0
        var idx = seed % 97
        while (idx < n) {
            acc += c[idx]
            idx += 997
        }
        return acc.toBits().toInt() xor seed
    }
}

internal class Sha256Workload(private val sharedInput: ByteArray) : Workload {
    override val kind: CpuKernelKind = CpuKernelKind.SHA256_HASHING
    private val digest: MessageDigest = MessageDigest.getInstance("SHA-256")

    override fun runOnce(seed: Int): Int {
        digest.reset()
        digest.update(sharedInput)
        // Vary the input cheaply without rewriting 32 MB: one extra block.
        val tail = byteArrayOf(
            (seed and 0xFF).toByte(),
            ((seed ushr 8) and 0xFF).toByte(),
            ((seed ushr 16) and 0xFF).toByte(),
            ((seed ushr 24) and 0xFF).toByte()
        )
        digest.update(tail)
        val out = digest.digest()
        var acc = 0
        for (b in out) acc = acc * 31 + (b.toInt() and 0xFF)
        return acc
    }
}

internal class MandelbrotWorkload : Workload {
    override val kind: CpuKernelKind = CpuKernelKind.MANDELBROT

    override fun runOnce(seed: Int): Int {
        // Slight per-seed pan so repeated runs are not bit-identical work.
        val xShift = (seed % 17) * 0.001
        val yShift = (seed % 13) * 0.001
        var totalIter = 0
        for (py in 0 until MANDELBROT_HEIGHT) {
            val y0 = (py.toDouble() / MANDELBROT_HEIGHT) * 2.4 - 1.2 + yShift
            for (px in 0 until MANDELBROT_WIDTH) {
                val x0 = (px.toDouble() / MANDELBROT_WIDTH) * 3.0 - 2.0 + xShift
                var x = 0.0
                var y = 0.0
                var iter = 0
                while (x * x + y * y <= 4.0 && iter < MANDELBROT_MAX_ITER) {
                    val xTemp = x * x - y * y + x0
                    y = 2.0 * x * y + y0
                    x = xTemp
                    iter += 1
                }
                totalIter += iter
            }
        }
        return totalIter xor seed
    }
}

internal class SortIntsWorkload(private val sharedSource: IntArray) : Workload {
    override val kind: CpuKernelKind = CpuKernelKind.SORTING
    private val work = IntArray(sharedSource.size)

    override fun runOnce(seed: Int): Int {
        System.arraycopy(sharedSource, 0, work, 0, sharedSource.size)
        // Fisher-Yates shuffle with a per-call seed, then sort.
        val rng = Random(seed * 1103515245 + 12345)
        for (i in work.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = work[i]
            work[i] = work[j]
            work[j] = tmp
        }
        Arrays.sort(work)
        return work[work.size / 2] xor work[0] xor work[work.size - 1] xor seed
    }
}

/**
 * Owns the two big read-only inputs and hands out one fresh workload list
 * per worker thread. The shared buffers are filled once, deterministically.
 * Creating the set costs ~44 MB (32 MB SHA input + 12 MB sort source) and
 * ~100 ms of fill time; callers should create one set per benchmark run and
 * reuse it for the warm-up and all phases.
 */
internal class CpuWorkloadSet {
    private val shaInput: ByteArray = ByteArray(SHA_BUFFER_BYTES) { ((it * 31) and 0xFF).toByte() }
    private val sortSource: IntArray = IntArray(SORT_SIZE) { (it * 1103515245 + 12345) }

    fun workloadsForThread(): List<Workload> = listOf(
        PrimeSieveWorkload(),
        MatrixMultiplyWorkload(),
        Sha256Workload(shaInput),
        MandelbrotWorkload(),
        SortIntsWorkload(sortSource)
    )
}
