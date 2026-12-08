package com.shabab.rubidium.data.real

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.SecurityStatus
import com.shabab.rubidium.data.SecurityStatusMath
import com.shabab.rubidium.data.SecurityStatusRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * W2.4 — real Security status for the Home Security glance tile.
 *
 * - Patch age from Build.VERSION.SECURITY_PATCH (yyyy-MM-dd) vs today.
 * - Bootloader from ro.boot.flash.locked / ro.boot.verifiedbootstate
 *   (same mapping as the W2.1 System module).
 * - Developer options + USB debugging from Settings.Global, re-read
 *   every second while the tile is visible, so the tile flips within
 *   seconds of returning from Developer options.
 */
class RealSecurityStatusRepository(context: Context) : SecurityStatusRepository {

    private val appContext = context.applicationContext

    override fun observeSecurityStatus(): Flow<SecurityStatus> = flow {
        while (true) {
            emit(readStatus())
            delay(POLL_MS)
        }
    }.flowOn(Dispatchers.IO)

    private fun readStatus(): SecurityStatus {
        val patch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "—" }
        val props = OemSkinDetector.readGetpropDumpCached()
        val devOn = runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0
            ) != 0
        }.getOrDefault(false)
        val adbOn = runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.ADB_ENABLED, 0
            ) != 0
        }.getOrDefault(false)
        return SecurityStatus(
            patchAgeDays = SecurityStatusMath.computePatchAgeDays(patch),
            patchDate = patch,
            bootloaderLocked = SecurityStatusMath.isBootloaderLocked(
                flashLocked = props["ro.boot.flash.locked"],
                verifiedBootState = props["ro.boot.verifiedbootstate"]
            ),
            developerOptionsOn = devOn,
            usbDebuggingOn = adbOn
        )
    }

    companion object {
        private const val POLL_MS = 1_000L
    }
}
