package com.shabab.rubidium.data.power

/**
 * W11.1 — Shizuku status, mapped from the raw Shizuku probes.
 *
 * The mapper is pure (no Shizuku classes) so it is unit-testable on the
 * JVM; [ShizukuDetector] feeds it the live values.
 *
 * States (W11.1 prompt):
 * - [NotInstalled]: the Shizuku app (`moe.shizuku.privileged.api`) is absent.
 * - [InstalledNotRunning]: installed, but no binder is alive (not started).
 * - [RunningNoPermission]: binder alive, but Rubidium is not granted yet.
 * - [Ready]: binder alive + granted; [uid] is 2000 (shell/ADB) or 0 (root).
 * - [Unsupported]: binder alive, but the Shizuku server is pre-v11
 *   (`Shizuku.isPreV11()`); the API cannot be used.
 */
sealed class ShizukuStatus(val label: String) {
    data object NotInstalled : ShizukuStatus("Not installed")
    data object InstalledNotRunning : ShizukuStatus("Not running")
    data object RunningNoPermission : ShizukuStatus("Running")
    data class Ready(val uid: Int) : ShizukuStatus(
        when (uid) {
            0 -> "Ready (root)"
            2000 -> "Ready (shell)"
            else -> "Ready (uid $uid)"
        }
    )

    data object Unsupported : ShizukuStatus("Unsupported")

    /** True only when privileged commands may run. */
    val isReady: Boolean get() = this is Ready
}

/**
 * Pure status mapper. [uid] is only meaningful when [permissionGranted]
 * is true; a negative uid (Shizuku returns -1 when the uid is unknown,
 * e.g. pre-v11 without permission) is treated as "not granted" so the
 * status can never claim Ready without a real uid.
 */
fun mapShizukuStatus(
    installed: Boolean,
    binderAlive: Boolean,
    isPreV11: Boolean,
    permissionGranted: Boolean,
    uid: Int
): ShizukuStatus {
    if (!installed) return ShizukuStatus.NotInstalled
    if (!binderAlive) return ShizukuStatus.InstalledNotRunning
    if (isPreV11) return ShizukuStatus.Unsupported
    if (!permissionGranted) return ShizukuStatus.RunningNoPermission
    if (uid < 0) return ShizukuStatus.RunningNoPermission
    return ShizukuStatus.Ready(uid)
}
