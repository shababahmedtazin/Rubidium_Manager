package com.shabab.rubidium.data.real.apps

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.graphics.drawable.toBitmap
import com.shabab.rubidium.data.model.AppPermissionRisk
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * W7.7 — APK inspector repository.
 *
 * Picks are copied to cacheDir/inspect/current.apk (never executed or
 * loaded — only read as a ZIP / parsed by PackageManager), then
 * inspected with getPackageArchiveInfo. The staging area is deleted
 * when the screen is left and at app start.
 */
class ApkInspectorRepository(private val context: Context) {

    val installer = ApkInstaller(context)

    companion object {
        const val MAX_PICK_SIZE_BYTES = 1L * 1024 * 1024 * 1024 // 1 GB
        const val PROGRESS_THRESHOLD_BYTES = 50L * 1024 * 1024 // 50 MB
        private const val COPY_BUFFER_BYTES = 256 * 1024
    }

    sealed class PrepareResult {
        data class Ready(val file: File, val sizeBytes: Long, val displayName: String) : PrepareResult()
        data object NotAnApk : PrepareResult()
        data object SplitPackage : PrepareResult()
        data class TooLarge(val sizeBytes: Long) : PrepareResult()
        data class NotEnoughSpace(val sizeBytes: Long, val freeBytes: Long) : PrepareResult()
        data class Error(val message: String) : PrepareResult()
    }

    data class InspectedPermission(
        val name: String,
        val risk: AppPermissionRisk,
        val group: String
    )

    data class ApkInspection(
        val packageName: String,
        val label: String,
        val icon: Bitmap?,
        val versionName: String?,
        val versionCode: Long,
        val minSdk: Int,
        val targetSdk: Int,
        val sizeBytes: Long,
        val permissions: List<InspectedPermission>,
        val certSha256: String?,
        val certSha1: String?,
        val certSubject: String?,
        val certValidTo: String?,
        val schemes: List<String>,
        val nativeAbis: List<String>,
        val nativeLibraries: List<String>,
        val activityCount: Int,
        val serviceCount: Int,
        val receiverCount: Int,
        val providerCount: Int,
        val installedVersionName: String?,
        val installedVersionCode: Long?,
        val sameCertificate: Boolean?,
        val versionTag: ApkVersionTag
    )

    /**
     * Copy the picked document to the staging area. Reports progress
     * only for files over 50 MB. Cancelable — leaving the screen
     * cancels the copy.
     */
    suspend fun preparePickedFile(
        uri: Uri,
        displayName: String?,
        onProgress: ((Float) -> Unit)? = null
    ): PrepareResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "inspect").apply { mkdirs() }
        val target = File(dir, "current.apk")
        val size = querySize(uri)
        if (size != null && size > MAX_PICK_SIZE_BYTES) {
            return@withContext PrepareResult.TooLarge(size)
        }
        if (size != null) {
            val free = dir.usableSpace
            if (free < size * 2) {
                return@withContext PrepareResult.NotEnoughSpace(size, free)
            }
        }
        val copied = runCatching {
            var written = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        ensureActive()
                        out.write(buffer, 0, read)
                        written += read
                        if (size != null && size > PROGRESS_THRESHOLD_BYTES) {
                            onProgress?.invoke(
                                (written.toFloat() / size.toFloat()).coerceIn(0f, 1f)
                            )
                        }
                        if (written > MAX_PICK_SIZE_BYTES) {
                            throw IllegalStateException("File exceeds the 1 GB cap")
                        }
                    }
                    out.flush()
                }
            } ?: throw IllegalStateException("Could not open the picked file")
            written
        }.getOrElse { err ->
            target.delete()
            return@withContext PrepareResult.Error(err.message ?: "Could not copy the file")
        }
        // Free-space re-check for files whose size was unknown upfront.
        if (size == null && copied > MAX_PICK_SIZE_BYTES) {
            target.delete()
            return@withContext PrepareResult.TooLarge(copied)
        }
        if (ApkSniffer.isSplitPackage(target)) {
            return@withContext PrepareResult.SplitPackage
        }
        if (!ApkSniffer.isZipFile(target)) {
            target.delete()
            return@withContext PrepareResult.NotAnApk
        }
        PrepareResult.Ready(
            file = target,
            sizeBytes = copied,
            displayName = displayName ?: target.name
        )
    }

    private fun querySize(uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) cursor.getLong(idx).takeIf { it > 0 } else null
                } else null
            }
    }.getOrNull()

    /** Parse the staged APK and compare it with the installed app, if any. */
    suspend fun inspectApk(file: File): ApkInspection? = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SIGNING_CERTIFICATES or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, flags)
            }
        }.getOrNull() ?: return@withContext null
        val appInfo = info.applicationInfo ?: return@withContext null
        // Point the archive's ApplicationInfo at the file so loadLabel /
        // loadIcon work on it.
        appInfo.sourceDir = file.absolutePath
        appInfo.publicSourceDir = file.absolutePath

        val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(info.packageName)
        val icon = runCatching {
            appInfo.loadIcon(pm).toBitmap()
        }.getOrNull()
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        val permissions = mutableListOf<InspectedPermission>()
        val requested = info.requestedPermissions
        if (requested != null) {
            for (name in requested) {
                val permInfo = runCatching { pm.getPermissionInfo(name, 0) }.getOrNull()
                // An archive's permissions are not granted yet (the app
                // may not even be installed), so granted = false and no
                // granted state is shown — only the W7.2 risk logic.
                val entry = PermissionClassifier.classify(
                    name = name,
                    protectionLevel = permInfo?.protectionLevel ?: 0,
                    group = permInfo?.group,
                    granted = false
                )
                permissions += InspectedPermission(
                    name = name,
                    risk = entry.risk,
                    group = entry.group
                )
            }
        }

        val certs = signingCerts(info)
        val schemes = ApkSignatureSchemes.detectSchemes(file.absolutePath)
        val natives = ApkSignatureSchemes.scanNativeLibraries(listOf(file.absolutePath))

        // Compare with the installed app, if any.
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    info.packageName,
                    PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(info.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull()
        val installedVersionCode = installed?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
            else @Suppress("DEPRECATION") it.versionCode.toLong()
        }
        val sameCert = if (installed != null && certs != null) {
            val installedCerts = signingCerts(installed)
            installedCerts != null && installedCerts.sha256 == certs.sha256
        } else {
            null
        }

        ApkInspection(
            packageName = info.packageName,
            label = label,
            icon = icon,
            versionName = info.versionName,
            versionCode = versionCode,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            sizeBytes = file.length(),
            permissions = permissions.sortedBy { it.name },
            certSha256 = certs?.sha256,
            certSha1 = certs?.sha1,
            certSubject = certs?.subject,
            certValidTo = certs?.validTo,
            schemes = ApkSignatureSchemes.schemeFlags(schemes),
            nativeAbis = natives.abis,
            nativeLibraries = natives.libraries,
            activityCount = info.activities?.size ?: 0,
            serviceCount = info.services?.size ?: 0,
            receiverCount = info.receivers?.size ?: 0,
            providerCount = info.providers?.size ?: 0,
            installedVersionName = installed?.versionName,
            installedVersionCode = installedVersionCode,
            sameCertificate = sameCert,
            versionTag = compareApkVersion(versionCode, installedVersionCode)
        )
    }

    private data class CertFingerprints(
        val sha256: String,
        val sha1: String,
        val subject: String,
        val validTo: String
    )

    private fun signingCerts(info: PackageInfo): CertFingerprints? {
        val signingInfo = info.signingInfo ?: return null
        val certs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        val first = certs?.firstOrNull() ?: return null
        val x509 = CertificateInfo.parseX509Certificate(first.toByteArray()) ?: return null
        val details = CertificateInfo.details(x509)
        return CertFingerprints(
            sha256 = details.sha256Fingerprint,
            sha1 = details.sha1Fingerprint,
            subject = details.subject,
            validTo = details.validTo
        )
    }

    fun cleanup() {
        cleanupInspectCache(context.cacheDir)
    }
}
