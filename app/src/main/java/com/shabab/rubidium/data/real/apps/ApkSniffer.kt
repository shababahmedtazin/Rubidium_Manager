package com.shabab.rubidium.data.real.apps

import java.io.File
import java.util.zip.ZipFile

/**
 * W7.7 — APK sniffing + split-package (APKS/XAPK/APKM) detection.
 *
 * Pure: unit-tested in ApkInspectorTest.
 *
 * An APK is a ZIP. The sniff reads only the first 4 bytes
 * (`PK\x03\x04`) — a random zip renamed .apk fails this and is
 * reported "Not an APK" without any parsing. A split package is
 * detected by extension (.apks/.xapk/.apkm) or by a ZIP that contains
 * `*.apk` entries plus `manifest.json` or `info.json`.
 */
object ApkSniffer {

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** True when the file starts with the ZIP local-file-header magic. */
    fun isZipFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        return runCatching {
            file.inputStream().use { stream ->
                val head = ByteArray(4)
                val read = stream.read(head)
                read == 4 && head.contentEquals(ZIP_MAGIC)
            }
        }.getOrDefault(false)
    }

    /** True for the split-package extensions, case-insensitive. */
    fun isSplitPackageExtension(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm")
    }

    /**
     * True when the ZIP is a split package: it contains at least one
     * `*.apk` entry AND `manifest.json` or `info.json`. A plain APK
     * never contains those (its manifest is binary AndroidManifest.xml).
     */
    fun isSplitPackageZip(file: File): Boolean {
        if (!isZipFile(file)) return false
        return runCatching {
            ZipFile(file).use { zip ->
                var hasApk = false
                var hasManifest = false
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.endsWith(".apk", ignoreCase = true)) hasApk = true
                    if (name == "manifest.json" || name == "info.json") hasManifest = true
                    if (hasApk && hasManifest) return@use true
                }
                false
            }
        }.getOrDefault(false)
    }

    fun isSplitPackage(file: File): Boolean =
        isSplitPackageExtension(file.name) || isSplitPackageZip(file)
}

enum class ApkVersionTag(val label: String) {
    NEW_INSTALL("New install"),
    UPDATE("Update"),
    DOWNGRADE("Downgrade"),
    SAME_VERSION("Same version")
}

/**
 * Compare the picked APK's versionCode against the installed app's
 * (null when the app is not installed). Pure.
 */
fun compareApkVersion(pickedVersionCode: Long, installedVersionCode: Long?): ApkVersionTag {
    if (installedVersionCode == null) return ApkVersionTag.NEW_INSTALL
    return when {
        pickedVersionCode > installedVersionCode -> ApkVersionTag.UPDATE
        pickedVersionCode < installedVersionCode -> ApkVersionTag.DOWNGRADE
        else -> ApkVersionTag.SAME_VERSION
    }
}
