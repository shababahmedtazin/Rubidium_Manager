package com.shabab.rubidium.data.real.apps

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W7.7 — shared APK installer (also used by Backup/Restore in W10.2).
 *
 * Installs via a PackageInstaller session (MODE_FULL_INSTALL): the
 * system — not Rubidium — performs the install and shows its own
 * confirm UI. One install at a time: the result flow is reset at the
 * start of each install.
 *
 * The result arrives asynchronously through [ApkInstallReceiver]
 * (manifest-registered, not exported). [PENDING_USER_ACTION] is not
 * a failure — the receiver launches the system's confirm intent and
 * the final result follows when the user answers it.
 */
object ApkInstallResults {
    private val _result = MutableStateFlow<InstallResult?>(null)
    val result: StateFlow<InstallResult?> = _result.asStateFlow()

    fun reset() { _result.value = null }
    fun post(result: InstallResult) { _result.value = result }
}

class ApkInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val result = InstallerStatus.mapStatus(status, message)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // The system install UI still has to run — launch it.
            // PackageInstaller.EXTRA_INTENT is a @hide constant (not in
            // the public SDK — verified with javap against android-36);
            // the literal below is its AOSP value.
            val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(ApkInstaller.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Intent>(ApkInstaller.EXTRA_INTENT)
            }
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
            }
        }
        ApkInstallResults.post(result)
    }
}

class ApkInstaller(private val context: Context) {

    companion object {
        const val INSTALL_STATUS_ACTION = "com.shabab.rubidium.APK_INSTALL_STATUS"
        /** Hidden AOSP extra carrying the confirm intent (see receiver). */
        const val EXTRA_INTENT = "android.content.pm.extra.INTENT"
        const val MAX_APK_SIZE_BYTES = 1L * 1024 * 1024 * 1024 // 1 GB
        private const val COPY_BUFFER_BYTES = 256 * 1024
    }

    /** True when the user has allowed installs from Rubidium (unknown sources). */
    fun canRequestInstalls(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /**
     * Install one APK file. Returns true when the session was created
     * and committed; the outcome arrives on [ApkInstallResults.result].
     * The [file] is never executed or loaded — only copied into the
     * session.
     */
    suspend fun installApk(
        file: File,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean = installFiles(listOf(file to "base.apk"), onProgress)

    /**
     * Install several APK files as one split install (used by restore
     * in W10.2). Each pair is (file, name-in-session) — e.g.
     * ("base.apk", "split_config.arm64_v8a.apk").
     */
    suspend fun installSplits(
        files: List<File>,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean {
        val named = files.mapIndexed { index, file ->
            file to if (index == 0) "base.apk" else file.name
        }
        return installFiles(named, onProgress)
    }

    private suspend fun installFiles(
        namedFiles: List<Pair<File, String>>,
        onProgress: ((Float) -> Unit)?
    ): Boolean = withContext(Dispatchers.IO) {
        ApkInstallResults.reset()
        val totalBytes = namedFiles.sumOf { (file, _) -> file.length() }
        if (totalBytes <= 0) return@withContext false
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        )
        val sessionId = runCatching { packageInstaller.createSession(params) }.getOrNull()
            ?: return@withContext false
        var written = 0L
        runCatching {
            packageInstaller.openSession(sessionId).use { session ->
                for ((file, name) in namedFiles) {
                    session.openWrite(name, 0, file.length()).use { out ->
                        FileInputStream(file).use { input ->
                            val buffer = ByteArray(COPY_BUFFER_BYTES)
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                out.write(buffer, 0, read)
                                written += read
                                onProgress?.invoke(
                                    (written.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                )
                            }
                            out.flush()
                            // fsync before commit, per the PackageInstaller contract.
                            session.fsync(out)
                        }
                    }
                }
                val statusIntent = Intent(INSTALL_STATUS_ACTION).apply {
                    setPackage(context.packageName)
                }
                val pending = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    statusIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(pending.intentSender)
            }
            true
        }.onFailure {
            // A failed commit leaves a dead session behind — abandon it.
            runCatching { packageInstaller.abandonSession(sessionId) }
        }.getOrDefault(false)
    }
}

/** Delete the inspector's staging area (cacheDir/inspect). */
fun cleanupInspectCache(cacheDir: File) {
    runCatching { File(cacheDir, "inspect").deleteRecursively() }
}
