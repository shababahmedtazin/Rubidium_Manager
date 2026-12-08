package com.shabab.rubidium.data.power

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * W11.1 — live Shizuku detection.
 *
 * Wraps the `rikka.shizuku.Shizuku` static API (docs/shizuku-notes.md):
 * install check via PackageManager, binder liveness via
 * `Shizuku.pingBinder()`, pre-v11 via `Shizuku.isPreV11()`, grant via
 * `Shizuku.checkSelfPermission()`, identity via `Shizuku.getUid()`.
 *
 * The status is a [StateFlow] fed by the Shizuku listeners (binder
 * received/dead + permission result) while [start]ed; call [stop]
 * when the observing screen goes away so no listener leaks. The
 * initial value is computed synchronously so the Home Power section
 * never flashes a wrong state.
 *
 * All `Shizuku` calls are guarded: [Shizuku.pingBinder] is null-safe,
 * but `checkSelfPermission` / `getUid` / `requestPermission` throw
 * `IllegalStateException` when no binder is alive, so they are only
 * called after a true `pingBinder()` — and still wrapped in
 * `runCatching`, falling back to InstalledNotRunning.
 */
class ShizukuDetector private constructor(context: Context) {

    private val appContext = context.applicationContext

    @Suppress("unused")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _status = MutableStateFlow(computeStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener =
        Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDeadListener =
        Shizuku.OnBinderDeadListener { refresh() }
    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    @Volatile
    private var listenersRegistered = false

    /**
     * Start live updates. Idempotent. Uses the sticky binder listener
     * so an already-alive binder reports immediately.
     */
    fun start() {
        synchronized(this) {
            if (listenersRegistered) return
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = true
        }
        refresh()
    }

    /** Stop live updates and remove every listener. Idempotent. */
    fun stop() {
        synchronized(this) {
            if (!listenersRegistered) return
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = false
        }
    }

    /** Recompute the status from the live probes. */
    fun refresh() {
        _status.value = computeStatus()
    }

    /**
     * Ask Shizuku for authorization (shows the Shizuku dialog). Only
     * meaningful while the binder is alive and not yet granted; the
     * result arrives through the permission-result listener and flips
     * the status to Ready. Returns false when there is nothing to
     * request (not installed / not running / already granted /
     * unsupported).
     */
    fun requestPermission(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refresh()
                return false
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                // User chose "Deny and don't ask again": requesting
                // again shows nothing; the sheet explains the fix
                // (revoke in the Shizuku app, then Grant again).
                return false
            }
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    private fun computeStatus(): ShizukuStatus {
        val installed = isShizukuAppInstalled(appContext)
        if (!installed) return ShizukuStatus.NotInstalled
        return runCatching {
            val binderAlive = Shizuku.pingBinder()
            val preV11 = if (binderAlive) Shizuku.isPreV11() else false
            val granted = if (binderAlive) {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
            val uid = if (binderAlive && granted) Shizuku.getUid() else -1
            mapShizukuStatus(installed, binderAlive, preV11, granted, uid)
        }.getOrDefault(ShizukuStatus.InstalledNotRunning)
    }

    companion object {
        const val SHIZUKU_PACKAGE: String = "moe.shizuku.privileged.api"

        /** Request code for [Shizuku.requestPermission]. */
        const val PERMISSION_REQUEST_CODE: Int = 1001

        @Volatile
        private var instance: ShizukuDetector? = null

        fun get(context: Context): ShizukuDetector =
            instance ?: synchronized(this) {
                instance ?: ShizukuDetector(context.applicationContext).also { instance = it }
            }
    }
}

/** PackageManager install check (works thanks to the `<queries>` entry). */
fun isShizukuAppInstalled(context: Context): Boolean {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                ShizukuDetector.SHIZUKU_PACKAGE,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(ShizukuDetector.SHIZUKU_PACKAGE, 0)
        }
        true
    }.getOrDefault(false)
}
