package com.shabab.rubidium.data.real.system

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

/**
 * W9.5 — the single shared root heuristic, used by both the System
 * module ([SystemSnapshotReader]) and the Home Power section LEDs.
 *
 * Honesty rule, carried over from W2.1: the strongest claim is
 * "Possible", never "Rooted". A su binary, a root-manager app or a
 * test-keys build each only *suggest* root; none of them proves it,
 * and their absence does not prove the phone is clean either.
 *
 * Checks:
 * - a `su` binary on any PATH directory, or at a well-known absolute
 *   path ([SU_ABSOLUTE_PATHS]),
 * - a known root-manager package installed ([ROOT_MANAGER_PACKAGES]),
 * - a test-keys build ([Build.TAGS] contains "test-keys").
 *
 * Every Android call is wrapped in runCatching: on a locked-down
 * device a probe failure reads as "not found", never as a crash.
 */
object RootHeuristic {

    data class Result(
        /** True when any signal fired — label is "Possible". */
        val possible: Boolean,
        /** "Possible" or "Not detected". */
        val statusLabel: String,
        /** "Possible (heuristic)" or "Not detected (heuristic)". */
        val confidenceLabel: String
    )

    val ROOT_MANAGER_PACKAGES = listOf(
        "com.topjohnwu.magisk",
        "io.github.huskydg.magisk",
        "me.weishu.kernelsu",
        "com.noshufou.android.su"
    )

    val SU_ABSOLUTE_PATHS = listOf(
        "/system/xbin/su",
        "/sbin/su",
        "/system/bin/su"
    )

    /** Full probe against the device. Safe to call on any thread. */
    fun probe(context: Context): Result {
        val appContext = context.applicationContext
        val suFound = suFoundOnPath()
        val managerFound = ROOT_MANAGER_PACKAGES.any { pkg ->
            isPackageInstalled(appContext.packageManager, pkg)
        }
        val testKeys = Build.TAGS.orEmpty().contains("test-keys")
        return label(suFound = suFound, managerFound = managerFound, testKeys = testKeys)
    }

    /** Pure — unit-tested. Returns (status label, confidence label). */
    fun label(suFound: Boolean, managerFound: Boolean, testKeys: Boolean): Result {
        return if (suFound || managerFound || testKeys) {
            Result(
                possible = true,
                statusLabel = "Possible",
                confidenceLabel = "Possible (heuristic)"
            )
        } else {
            Result(
                possible = false,
                statusLabel = "Not detected",
                confidenceLabel = "Not detected (heuristic)"
            )
        }
    }

    /**
     * Pure except for the filesystem check: true when a `su` file
     * exists in any of [pathDirs] or at a well-known absolute path.
     * `pathDirs` is a parameter (instead of reading PATH inline) so
     * tests can point it at a temp dir.
     */
    fun suFoundOnPath(pathDirs: List<String>): Boolean {
        val candidates = pathDirs.filter { it.isNotBlank() }.map { File(it, "su") } +
            SU_ABSOLUTE_PATHS.map { File(it) }
        return candidates.any { runCatching { it.exists() }.getOrDefault(false) }
    }

    /** Reads the process PATH. Kept separate from [suFoundOnPath] so the
     *  probe stays testable without the environment. */
    fun suFoundOnPath(): Boolean {
        val pathDirs = System.getenv("PATH").orEmpty().split(":")
        return suFoundOnPath(pathDirs)
    }

    private fun isPackageInstalled(
        packageManager: PackageManager,
        packageName: String
    ): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
