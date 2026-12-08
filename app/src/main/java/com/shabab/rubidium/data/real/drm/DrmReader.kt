package com.shabab.rubidium.data.real.drm

import android.media.MediaDrm
import android.util.Log
import java.util.UUID

// W5.4 — real DRM (CDM) reads via MediaDrm. No keys, sessions, or media
// are touched: only the CDM's public properties are read, and every
// MediaDrm instance is released in a finally block. A scheme the device
// does not support reports "Not supported" instead of crashing.
data class DrmTelemetry(
    val widevineVendor: String,
    val widevineVersion: String,
    val widevineSecurityLevel: String,
    val widevineSystemId: String,
    val widevineMaxHdcp: String,
    val clearKeyVersion: String,
    val clearKeyStatus: String,
    /** Null when PlayReady is not on the device (the UI renders an unsupported row). */
    val playReadyStatus: String?
)

class DrmReader {

    fun readDrm(): DrmTelemetry {
        val widevine = readWidevine()
        val clearKey = readScheme(
            uuid = CLEARKEY_UUID,
            label = "ClearKey"
        )
        val playReady = readScheme(
            uuid = PLAYREADY_UUID,
            label = "PlayReady"
        )
        return DrmTelemetry(
            widevineVendor = widevine.vendor,
            widevineVersion = widevine.version,
            widevineSecurityLevel = widevine.securityLevel,
            widevineSystemId = widevine.systemId,
            widevineMaxHdcp = widevine.maxHdcp,
            clearKeyVersion = clearKey.version,
            clearKeyStatus = clearKey.status,
            playReadyStatus = playReady.status.takeIf { playReady.supported }
        )
    }

    private data class SchemeRead(
        val supported: Boolean,
        val vendor: String,
        val version: String,
        val securityLevel: String,
        val systemId: String,
        val maxHdcp: String,
        val status: String
    )

    private fun readWidevine(): SchemeRead {
        if (!runCatching { MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID) }.getOrDefault(false)) {
            return SchemeRead(
                supported = false, vendor = "—", version = "—",
                securityLevel = "—", systemId = "—", maxHdcp = "—",
                status = "Not supported"
            )
        }
        var drm: MediaDrm? = null
        return try {
            drm = MediaDrm(WIDEVINE_UUID)
            SchemeRead(
                supported = true,
                vendor = drm.property(MediaDrm.PROPERTY_VENDOR),
                version = drm.property(MediaDrm.PROPERTY_VERSION),
                securityLevel = securityLevelLabel(drm.property("securityLevel")),
                systemId = drm.property("systemId"),
                maxHdcp = hdcpLevelName(drm.property("maxHdcpLevel")),
                status = "Supported"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Widevine read failed", e)
            SchemeRead(
                supported = false, vendor = "—", version = "—",
                securityLevel = "—", systemId = "—", maxHdcp = "—",
                status = "Not supported"
            )
        } finally {
            runCatching { drm?.release() }
        }
    }

    private fun readScheme(uuid: UUID, label: String): SchemeRead {
        if (!runCatching { MediaDrm.isCryptoSchemeSupported(uuid) }.getOrDefault(false)) {
            return SchemeRead(
                supported = false, vendor = "—", version = "—",
                securityLevel = "—", systemId = "—", maxHdcp = "—",
                status = "Not supported"
            )
        }
        var drm: MediaDrm? = null
        return try {
            drm = MediaDrm(uuid)
            SchemeRead(
                supported = true,
                vendor = drm.property(MediaDrm.PROPERTY_VENDOR),
                version = drm.property(MediaDrm.PROPERTY_VERSION),
                securityLevel = "—",
                systemId = "—",
                maxHdcp = "—",
                status = "Supported"
            )
        } catch (e: Exception) {
            Log.w(TAG, "$label read failed", e)
            SchemeRead(
                supported = false, vendor = "—", version = "—",
                securityLevel = "—", systemId = "—", maxHdcp = "—",
                status = "Not supported"
            )
        } finally {
            runCatching { drm?.release() }
        }
    }

    /** A missing property is "—", never an exception. */
    private fun MediaDrm.property(key: String): String =
        runCatching { getPropertyString(key) }.getOrNull()?.trim().takeUnless { it.isNullOrEmpty() } ?: "—"

    companion object {
        private const val TAG = "DrmReader"
        val WIDEVINE_UUID: UUID = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")
        val CLEARKEY_UUID: UUID = UUID.fromString("e2719d58-a985-b3c9-781a-b030af78d30e")
        val PLAYREADY_UUID: UUID = UUID.fromString("9a04f079-9840-4286-ab92-e65be0885f95")
    }
}
