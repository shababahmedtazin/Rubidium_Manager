package com.shabab.rubidium

import android.content.pm.PackageInstaller
import com.shabab.rubidium.data.real.apps.ApkSniffer
import com.shabab.rubidium.data.real.apps.ApkVersionTag
import com.shabab.rubidium.data.real.apps.InstallResult
import com.shabab.rubidium.data.real.apps.InstallerStatus
import com.shabab.rubidium.data.real.apps.compareApkVersion
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkSnifferTest {

    private fun zipFile(build: ZipOutputStream.() -> Unit): File {
        val file = File.createTempFile("sniff", ".apk")
        ZipOutputStream(file.outputStream()).use { it.build() }
        return file
    }

    @Test fun zipMagicAccepted() {
        val file = zipFile { putNextEntry(ZipEntry("AndroidManifest.xml")); write(byteArrayOf(1, 2, 3)); closeEntry() }
        assertTrue(ApkSniffer.isZipFile(file))
        assertFalse(ApkSniffer.isSplitPackage(file))
        file.delete()
    }

    @Test fun randomBytesRejected() {
        val file = File.createTempFile("sniff", ".apk")
        file.writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D)) // "%PDF-"
        assertFalse(ApkSniffer.isZipFile(file))
        file.delete()
    }

    @Test fun plainTextRejected() {
        val file = File.createTempFile("sniff", ".apk")
        file.writeText("this is not an apk at all")
        assertFalse(ApkSniffer.isZipFile(file))
        file.delete()
    }

    @Test fun xapkDetectedByZipContents() {
        val file = zipFile {
            putNextEntry(ZipEntry("base.apk")); write(byteArrayOf(1)); closeEntry()
            putNextEntry(ZipEntry("manifest.json")); write("{}".toByteArray()); closeEntry()
        }
        assertTrue(ApkSniffer.isSplitPackageZip(file))
        assertTrue(ApkSniffer.isSplitPackage(file))
        file.delete()
    }

    @Test fun xapkDetectedByExtension() {
        assertTrue(ApkSniffer.isSplitPackageExtension("app.xapk"))
        assertTrue(ApkSniffer.isSplitPackageExtension("app.APKS"))
        assertTrue(ApkSniffer.isSplitPackageExtension("app.apkm"))
        assertFalse(ApkSniffer.isSplitPackageExtension("app.apk"))
        assertFalse(ApkSniffer.isSplitPackageExtension("app.zip"))
    }

    @Test fun zipWithApkButNoManifestIsNotSplit() {
        val file = zipFile {
            putNextEntry(ZipEntry("base.apk")); write(byteArrayOf(1)); closeEntry()
        }
        assertFalse(ApkSniffer.isSplitPackageZip(file))
        file.delete()
    }

    @Test fun versionCompareTags() {
        assertEquals(ApkVersionTag.NEW_INSTALL, compareApkVersion(10, null))
        assertEquals(ApkVersionTag.UPDATE, compareApkVersion(11, 10))
        assertEquals(ApkVersionTag.DOWNGRADE, compareApkVersion(9, 10))
        assertEquals(ApkVersionTag.SAME_VERSION, compareApkVersion(10, 10))
    }
}

class InstallerStatusTest {

    @Test fun successMapped() {
        assertEquals(InstallResult.Success, InstallerStatus.mapStatus(PackageInstaller.STATUS_SUCCESS, null))
    }

    @Test fun pendingUserActionMapped() {
        assertEquals(
            InstallResult.PendingUserAction,
            InstallerStatus.mapStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null)
        )
    }

    @Test fun failuresArePlainLanguage() {
        val blocked = InstallerStatus.mapStatus(PackageInstaller.STATUS_FAILURE_BLOCKED, null)
        assertTrue(blocked is InstallResult.Failure)
        assertTrue((blocked as InstallResult.Failure).message.contains("blocked"))
        val conflict = InstallerStatus.mapStatus(PackageInstaller.STATUS_FAILURE_CONFLICT, null)
        assertTrue((conflict as InstallResult.Failure).message.contains("Conflicts"))
        val storage = InstallerStatus.mapStatus(PackageInstaller.STATUS_FAILURE_STORAGE, null)
        assertTrue((storage as InstallResult.Failure).message.contains("storage"))
        val incompatible = InstallerStatus.mapStatus(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, null)
        assertTrue((incompatible as InstallResult.Failure).message.contains("compatible"))
    }

    @Test fun unknownStatusKeepsMessage() {
        val result = InstallerStatus.mapStatus(999, "weird status")
        assertTrue(result is InstallResult.Failure)
        assertEquals("weird status", (result as InstallResult.Failure).message)
    }
}
