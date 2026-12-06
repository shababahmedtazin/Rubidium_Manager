package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.DeviceSpecItem
import kotlinx.coroutines.flow.Flow

data class ProtectedIdentifier(
    val id: String,
    val label: String,
    val maskedValue: String,
    val unmaskedValue: String
)

data class DeviceIdentitySnapshot(
    val modelHeadline: String,
    val socSummary: String,
    val osSummary: String,
    val socSpecs: List<DeviceSpecItem>,
    val memorySpecs: List<DeviceSpecItem>,
    val batterySpecs: List<DeviceSpecItem>,
    val systemSpecs: List<DeviceSpecItem>,
    val protectedIdentifiers: List<ProtectedIdentifier>,
    val marketingName: String = modelHeadline,
    val systemUi: String = osSummary,
    val brandName: String = "",
    val manufacturerName: String = "",
    val ramVariantGb: Int = 8,
    val romVariantGb: Int = 128,
    val uptimeMillis: Long = 0L,
    val brandProps: List<Pair<String, String>> = emptyList(),
    val modelCode: String = "",
    val androidRelease: String = "",
    val androidSdkInt: Int = 0,
    val securityPatch: String = "",
    val buildNumber: String = "",
    val ramTotalBytes: Long = 0L,
    val ramAvailBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    val storageFreeBytes: Long = 0L,
    val batteryPercent: Int? = null,
    val isBatteryCharging: Boolean = false,
    val batteryTempC: Float? = null,
    val codename: String = "",
    val kernelVersion: String = "",
    val googlePlayServicesVersion: String = "",
    val buildId: String = "",
    val incremental: String = "",
    val buildType: String = "",
    val buildTags: String = "",
    val buildDateFormatted: String = "",
    val bootloader: String = "",
    val basebandVersion: String = "",
    val trebleStatus: String = "",
    val abPartitions: String = "",
    val chipset: String = "",
    val supportedAbis: String = "",
    val fingerprint: String = ""
)

interface DeviceIdentityRepository {
    fun observeIdentity(): Flow<DeviceIdentitySnapshot>
    suspend fun refreshSnapshot(): DeviceIdentitySnapshot
    fun isEncryptedAtRest(): Boolean

    /**
     * W2.4 — writes identity-dump.json to the app files dir and returns
     * its absolute path. Default: unsupported (Fake / preview repos).
     * The dump never contains IMEI/serial.
     */
    suspend fun writeIdentityDump(): Result<String> =
        Result.failure(UnsupportedOperationException("Identity dump is not supported by this repository"))
}
