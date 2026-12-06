package com.shabab.rubidium.data.real.apps

import android.content.pm.PackageInstaller

/**
 * W7.7 — PackageInstaller status mapping.
 *
 * Pure: unit-tested in ApkInspectorTest. Maps the
 * [PackageInstaller.EXTRA_STATUS] values the install receiver gets
 * into a plain-language result for the UI. The "pending user action"
 * case is NOT a failure — the system install UI still has to run.
 */
sealed class InstallResult {
    data object Success : InstallResult()
    /** The system install UI is showing; the user must confirm there. */
    data object PendingUserAction : InstallResult()
    data class Failure(val message: String) : InstallResult()
}

object InstallerStatus {

    fun mapStatus(status: Int, statusMessage: String?): InstallResult {
        return when (status) {
            PackageInstaller.STATUS_SUCCESS -> InstallResult.Success
            PackageInstaller.STATUS_PENDING_USER_ACTION -> InstallResult.PendingUserAction
            PackageInstaller.STATUS_FAILURE,
            PackageInstaller.STATUS_FAILURE_ABORTED,
            PackageInstaller.STATUS_FAILURE_BLOCKED,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_STORAGE -> InstallResult.Failure(
                plainMessage(status, statusMessage)
            )
            else -> InstallResult.Failure(
                statusMessage?.takeIf { it.isNotBlank() }
                    ?: "Install failed (status $status)."
            )
        }
    }

    private fun plainMessage(status: Int, statusMessage: String?): String {
        val detail = statusMessage?.takeIf { it.isNotBlank() }
        val base = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "The install was cancelled."
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "The install was blocked (a policy or the unknown-sources setting)."
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflicts with an installed app — different signature or a system app with the same package."
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Not compatible with this phone (wrong Android version or architecture)."
            PackageInstaller.STATUS_FAILURE_INVALID -> "The APK file is invalid or damaged."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage for the install."
            else -> "The install failed."
        }
        return if (detail != null) "$base ($detail)" else base
    }
}
