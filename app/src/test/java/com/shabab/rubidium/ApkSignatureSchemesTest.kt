package com.shabab.rubidium

import com.shabab.rubidium.data.real.apps.ApkScheme
import com.shabab.rubidium.data.real.apps.ApkSignatureSchemes
import com.shabab.rubidium.data.real.apps.NativeLibraryScan
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W7.2 — fixture APKs are built in-test (ZipOutputStream + a signing-block
 * writer), so no binary fixtures live in the repo.
 */
object ApkFixture {

    fun build(
        entries: Map<String, ByteArray> = mapOf(
            "AndroidManifest.xml" to byteArrayOf(1, 2, 3)
        ),
        signingBlockIds: List<Int> = emptyList()
    ): File {
        val file = File.createTempFile("fixture-apk-", ".apk")
        file.deleteOnExit()
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        if (signingBlockIds.isNotEmpty()) insertSigningBlock(file, signingBlockIds)
        return file
    }

    /** Insert an APK Signing Block before the central directory; fix EOCD. */
    fun insertSigningBlock(file: File, ids: List<Int>) {
        val bytes = file.readBytes()
        val eocdPos = bytes.size - 22
        require(readIntLE(bytes, eocdPos) == 0x06054b50) { "no EOCD at end of fixture" }
        val cdOffset = readIntLE(bytes, eocdPos + 16)
        val pairs = ByteArrayOutputStream()
        for (id in ids) {
            val value = byteArrayOf(0x01, 0x02)
            writeLongLE(pairs, (4 + value.size).toLong())
            writeIntLE(pairs, id)
            pairs.write(value)
        }
        val pairsBytes = pairs.toByteArray()
        val blockSize = (pairsBytes.size + 8 + 16).toLong()
        val block = ByteArrayOutputStream()
        writeLongLE(block, blockSize)
        block.write(pairsBytes)
        writeLongLE(block, blockSize)
        block.write("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        val blockBytes = block.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(bytes, 0, cdOffset)
        out.write(blockBytes)
        // Central directory (unchanged), then the EOCD with its cdOffset
        // shifted past the block.
        out.write(bytes, cdOffset, bytes.size - 22 - cdOffset)
        val eocd = bytes.copyOfRange(bytes.size - 22, bytes.size)
        writeIntLE(eocd, 16, cdOffset + blockBytes.size)
        out.write(eocd)
        file.writeBytes(out.toByteArray())
    }

    fun readIntLE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    fun writeIntLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }

    fun writeIntLE(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    fun writeLongLE(out: ByteArrayOutputStream, value: Long) {
        for (i in 0 until 8) out.write(((value ushr (i * 8)) and 0xFF).toInt())
    }
}

class ApkSignatureSchemesTest {

    @Test
    fun unsignedApkHasNoSchemes() {
        val apk = ApkFixture.build()
        assertEquals(emptySet<ApkScheme>(), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v1DetectedFromRsaBlock() {
        val apk = ApkFixture.build(
            entries = mapOf(
                "AndroidManifest.xml" to byteArrayOf(1),
                "META-INF/CERT.RSA" to byteArrayOf(2),
                "META-INF/CERT.SF" to byteArrayOf(3)
            )
        )
        assertEquals(setOf(ApkScheme.V1), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun sfAloneIsNotV1() {
        val apk = ApkFixture.build(
            entries = mapOf(
                "AndroidManifest.xml" to byteArrayOf(1),
                "META-INF/CERT.SF" to byteArrayOf(3)
            )
        )
        assertEquals(emptySet<ApkScheme>(), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v2BlockDetected() {
        val apk = ApkFixture.build(signingBlockIds = listOf(ApkSignatureSchemes.ID_V2))
        assertEquals(setOf(ApkScheme.V2), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v3BlockDetected() {
        val apk = ApkFixture.build(signingBlockIds = listOf(ApkSignatureSchemes.ID_V3))
        assertEquals(setOf(ApkScheme.V3), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v31BlockDetected() {
        val apk = ApkFixture.build(signingBlockIds = listOf(ApkSignatureSchemes.ID_V3_1))
        assertEquals(setOf(ApkScheme.V3_1), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v4BlockDetected() {
        val apk = ApkFixture.build(signingBlockIds = listOf(ApkSignatureSchemes.ID_V4))
        assertEquals(setOf(ApkScheme.V4), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun v1PlusV2Detected() {
        val apk = ApkFixture.build(
            entries = mapOf(
                "AndroidManifest.xml" to byteArrayOf(1),
                "META-INF/CERT.RSA" to byteArrayOf(2)
            ),
            signingBlockIds = listOf(ApkSignatureSchemes.ID_V2)
        )
        assertEquals(
            setOf(ApkScheme.V1, ApkScheme.V2),
            ApkSignatureSchemes.detectSchemes(apk.absolutePath)
        )
    }

    @Test
    fun unknownBlockIdIgnored() {
        val apk = ApkFixture.build(signingBlockIds = listOf(0x12345678))
        assertEquals(emptySet<ApkScheme>(), ApkSignatureSchemes.detectSchemes(apk.absolutePath))
    }

    @Test
    fun corruptFileYieldsEmpty() {
        val file = File.createTempFile("corrupt-", ".apk")
        file.deleteOnExit()
        file.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4, 5))
        assertEquals(emptySet<ApkScheme>(), ApkSignatureSchemes.detectSchemes(file.absolutePath))
    }

    @Test
    fun missingPathYieldsEmpty() {
        assertEquals(
            emptySet<ApkScheme>(),
            ApkSignatureSchemes.detectSchemes("/nonexistent/nope.apk")
        )
        assertEquals(emptySet<ApkScheme>(), ApkSignatureSchemes.detectSchemes(""))
    }

    @Test
    fun schemeFlagsOrdered() {
        assertEquals(
            listOf("v1", "v3.1"),
            ApkSignatureSchemes.schemeFlags(setOf(ApkScheme.V3_1, ApkScheme.V1))
        )
        assertEquals(
            listOf("v1", "v2", "v3", "v3.1", "v4"),
            ApkSignatureSchemes.schemeFlags(
                setOf(ApkScheme.V4, ApkScheme.V2, ApkScheme.V3_1, ApkScheme.V1, ApkScheme.V3)
            )
        )
    }

    @Test
    fun nativeLibrariesScanned() {
        val apk = ApkFixture.build(
            entries = mapOf(
                "AndroidManifest.xml" to byteArrayOf(1),
                "lib/arm64-v8a/libfoo.so" to byteArrayOf(2),
                "lib/arm64-v8a/libbar.so" to byteArrayOf(3),
                "lib/armeabi-v7a/libfoo.so" to byteArrayOf(4),
                "assets/x.so" to byteArrayOf(5),
                "lib/loose.so" to byteArrayOf(6)
            )
        )
        val scan = ApkSignatureSchemes.scanNativeLibraries(listOf(apk.absolutePath))
        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), scan.abis)
        assertEquals(listOf("libbar.so", "libfoo.so"), scan.libraries)
    }

    @Test
    fun nativeLibrariesEmptyOnMissing() {
        val scan = ApkSignatureSchemes.scanNativeLibraries(listOf("/nonexistent/nope.apk"))
        assertTrue(scan.abis.isEmpty())
        assertTrue(scan.libraries.isEmpty())
        assertEquals(
            ApkSignatureSchemes.scanNativeLibraries(emptyList()),
            NativeLibraryScan(emptyList(), emptyList())
        )
    }
}
