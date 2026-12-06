package com.shabab.rubidium.data.real.apps

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile

/**
 * W7.2 — APK signature-scheme detection + native-library scan.
 *
 * Pure JVM (java.util.zip / java.io only): no Android classes, so it is
 * unit-testable with fixture APKs built in the test.
 *
 * Scheme sources (Android APK Signature Scheme docs):
 * - v1 (JAR signing): a META-INF entry ending in .RSA / .DSA / .EC.
 * - v2 / v3 / v3.1 / v4: ID-value pairs inside the APK Signing Block, which
 *   sits immediately before the ZIP central directory:
 *   [uint64 size][pairs][uint64 size][16-byte magic "APK Sig Block 42"].
 *   Pair IDs: v2 = 0x7109871a, v3 = 0xf05368c0, v3.1 = 0x1b93ad61,
 *   v4 = 0x42726577.
 *
 * Any corrupt or unsigned APK yields an empty set — never a crash. The
 * detail loader treats "no schemes found" as unknown, not as unsigned.
 */
enum class ApkScheme {
    V1, V2, V3, V3_1, V4
}

data class NativeLibraryScan(
    val abis: List<String>,
    val libraries: List<String>
)

object ApkSignatureSchemes {

    const val ID_V2: Int = 0x7109871a
    // 0xf05368c0 as a signed Int (the hex literal overflows Int).
    const val ID_V3: Int = -263039296
    const val ID_V3_1: Int = 0x1b93ad61
    const val ID_V4: Int = 0x42726577

    private const val EOCD_SIG: Int = 0x06054b50
    private const val EOCD_SIZE: Int = 22
    private const val MAX_COMMENT_SIZE: Int = 0xFFFF
    private const val SIGNING_BLOCK_FOOTER_SIZE: Int = 24 // size(8) + magic(16)
    private val SIGNING_BLOCK_MAGIC: ByteArray =
        "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    /** All schemes found in the APK at [apkPath]; empty on any read failure. */
    fun detectSchemes(apkPath: String): Set<ApkScheme> {
        if (apkPath.isBlank()) return emptySet()
        val found = mutableSetOf<ApkScheme>()
        runCatching { found += detectV1(File(apkPath)) }
        runCatching { found += detectSigningBlockSchemes(File(apkPath)) }
        return found
    }

    /** UI flags for [schemes], in the order the Signing tab renders them. */
    fun schemeFlags(schemes: Set<ApkScheme>): List<String> {
        val ordered = listOf(
            ApkScheme.V1 to "v1",
            ApkScheme.V2 to "v2",
            ApkScheme.V3 to "v3",
            ApkScheme.V3_1 to "v3.1",
            ApkScheme.V4 to "v4"
        )
        return ordered.filter { (scheme, _) -> scheme in schemes }.map { (_, label) -> label }
    }

    /**
     * Scan base + split APKs for lib/<abi>/name.so entries.
     * Returns sorted, de-duplicated ABIs and library file names.
     */
    fun scanNativeLibraries(apkPaths: List<String>): NativeLibraryScan {
        val abis = sortedSetOf<String>()
        val libraries = sortedSetOf<String>()
        for (path in apkPaths) {
            if (path.isBlank()) continue
            runCatching {
                ZipFile(File(path)).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (!name.startsWith("lib/") || !name.endsWith(".so")) continue
                        val parts = name.split('/')
                        if (parts.size != 3) continue
                        abis += parts[1]
                        libraries += parts[2]
                    }
                }
            }
        }
        return NativeLibraryScan(abis.toList(), libraries.toList())
    }

    private fun detectV1(apk: File): Set<ApkScheme> {
        ZipFile(apk).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val name = entries.nextElement().name
                if (name.startsWith("META-INF/") &&
                    (name.endsWith(".RSA", ignoreCase = true) ||
                        name.endsWith(".DSA", ignoreCase = true) ||
                        name.endsWith(".EC", ignoreCase = true))
                ) {
                    return setOf(ApkScheme.V1)
                }
            }
        }
        return emptySet()
    }

    private fun detectSigningBlockSchemes(apk: File): Set<ApkScheme> {
        RandomAccessFile(apk, "r").use { raf ->
            val fileSize = raf.length()
            if (fileSize < EOCD_SIZE) return emptySet()
            // EOCD lives in the last (64 KiB + 22) bytes (max comment + record).
            val searchStart = maxOf(0L, fileSize - (MAX_COMMENT_SIZE + EOCD_SIZE).toLong())
            val tailSize = (fileSize - searchStart).toInt()
            val tail = ByteArray(tailSize)
            raf.seek(searchStart)
            raf.readFully(tail)
            var eocdPos = -1
            var i = tailSize - EOCD_SIZE
            while (i >= 0) {
                if (readIntLE(tail, i) == EOCD_SIG) {
                    eocdPos = i
                    break
                }
                i--
            }
            if (eocdPos < 0) return emptySet()
            // EOCD: sig(4) disk(2) cdDisk(2) entriesDisk(2) entriesTotal(2)
            // cdSize(4) cdOffset(4) commentLen(2) — cdOffset at +16.
            val cdOffset = readIntLE(tail, eocdPos + 16).toLong() and 0xFFFFFFFFL
            if (cdOffset < SIGNING_BLOCK_FOOTER_SIZE || cdOffset > fileSize) return emptySet()
            // Footer immediately before the central directory: size(8) + magic(16).
            val footer = ByteArray(SIGNING_BLOCK_FOOTER_SIZE)
            raf.seek(cdOffset - SIGNING_BLOCK_FOOTER_SIZE)
            raf.readFully(footer)
            if (!footer.copyOfRange(8, 24).contentEquals(SIGNING_BLOCK_MAGIC)) return emptySet()
            val blockSize = readLongLE(footer, 0)
            // Block = size1(8) + pairs + size2(8) + magic(16); stored size
            // covers pairs + size2 + magic.
            val blockStart = cdOffset - 8 - blockSize
            if (blockStart < 0) return emptySet()
            val pairsSize = (blockSize - 24).toInt()
            if (pairsSize < 0) return emptySet()
            val pairs = ByteArray(pairsSize)
            raf.seek(blockStart + 8)
            raf.readFully(pairs)
            val found = mutableSetOf<ApkScheme>()
            var pos = 0
            while (pos + 12 <= pairsSize) {
                val len = readLongLE(pairs, pos)
                if (len < 4 || pos + 8 + len > pairsSize) break
                when (readIntLE(pairs, pos + 8)) {
                    ID_V2 -> found += ApkScheme.V2
                    ID_V3 -> found += ApkScheme.V3
                    ID_V3_1 -> found += ApkScheme.V3_1
                    ID_V4 -> found += ApkScheme.V4
                }
                pos += 8 + len.toInt()
            }
            return found
        }
    }

    private fun readIntLE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun readLongLE(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = value or ((bytes[offset + i].toLong() and 0xFF) shl (i * 8))
        }
        return value
    }
}
