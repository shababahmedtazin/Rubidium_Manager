package com.shabab.rubidium.data.real

import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.model.DeviceSpecItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * W2.4 — the "Dump identity" debug action (Settings → About →
 * Developer options) writes identity-dump.json to the app files dir,
 * adb-pullable via:
 *   adb shell run-as com.shabab.rubidium cat files/identity-dump.json > docs/identity-dump.json
 *
 * Privacy: the dump contains NO IMEI/serial — protectedIdentifiers are
 * never included, and the getprop filter drops any key containing
 * "serial" or "imei". The filtered getprop map keeps only keys
 * containing nothing / cmf / oem / ro.build / ro.product /
 * ro.vendor.build, which is what the Nothing OS key discovery (step 3)
 * needs.
 */
@Serializable
data class IdentityDump(
    val generatedAtEpochMs: Long,
    val marketingName: String,
    val modelCode: String,
    val codename: String,
    val brand: String,
    val manufacturer: String,
    val chipset: String,
    val androidRelease: String,
    val androidSdkInt: Int,
    val securityPatch: String,
    val buildNumber: String,
    val buildId: String,
    val incremental: String,
    val buildType: String,
    val buildTags: String,
    val buildDateFormatted: String,
    val bootloader: String,
    val basebandVersion: String,
    val kernelVersion: String,
    val googlePlayServicesVersion: String,
    val systemUi: String,
    val trebleStatus: String,
    val abPartitions: String,
    val ramVariantGb: Int,
    val romVariantGb: Int,
    val ramTotalBytes: Long,
    val ramAvailBytes: Long,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val batteryPercent: Int?,
    val isBatteryCharging: Boolean,
    val batteryTempC: Float?,
    val uptimeMillis: Long,
    val uptimeFormatted: String,
    val fingerprint: String,
    val socSpecs: List<SpecEntry>,
    val memorySpecs: List<SpecEntry>,
    val batterySpecs: List<SpecEntry>,
    val systemSpecs: List<SpecEntry>,
    val brandProps: List<PropEntry>,
    val getpropFiltered: Map<String, String>
)

@Serializable
data class SpecEntry(val id: String, val label: String, val value: String)

@Serializable
data class PropEntry(val key: String, val value: String)

object IdentityDumpWriter {

    /** Keys kept from the getprop map — the Nothing / OEM discovery set. */
    private val KEEP_NEEDLES = listOf(
        "nothing", "cmf", "oem", "ro.build", "ro.product", "ro.vendor.build"
    )

    /** Keys dropped even if they match a keep-needle — never leak identifiers. */
    private val DROP_NEEDLES = listOf("serial", "imei")

    /** Pure — unit-tested. */
    fun filterGetprop(props: Map<String, String>): Map<String, String> =
        props.entries
            .filter { (key, _) ->
                val lower = key.lowercase()
                KEEP_NEEDLES.any { lower.contains(it) } &&
                    DROP_NEEDLES.none { lower.contains(it) }
            }
            .associate { it.key to it.value }

    /** Pure — unit-tested. Protected identifiers are never included. */
    fun buildDumpJson(snapshot: DeviceIdentitySnapshot, props: Map<String, String>): String {
        val dump = IdentityDump(
            generatedAtEpochMs = System.currentTimeMillis(),
            marketingName = snapshot.marketingName,
            modelCode = snapshot.modelCode,
            codename = snapshot.codename,
            brand = snapshot.brandName,
            manufacturer = snapshot.manufacturerName,
            chipset = snapshot.chipset,
            androidRelease = snapshot.androidRelease,
            androidSdkInt = snapshot.androidSdkInt,
            securityPatch = snapshot.securityPatch,
            buildNumber = snapshot.buildNumber,
            buildId = snapshot.buildId,
            incremental = snapshot.incremental,
            buildType = snapshot.buildType,
            buildTags = snapshot.buildTags,
            buildDateFormatted = snapshot.buildDateFormatted,
            bootloader = snapshot.bootloader,
            basebandVersion = snapshot.basebandVersion,
            kernelVersion = snapshot.kernelVersion,
            googlePlayServicesVersion = snapshot.googlePlayServicesVersion,
            systemUi = snapshot.systemUi,
            trebleStatus = snapshot.trebleStatus,
            abPartitions = snapshot.abPartitions,
            ramVariantGb = snapshot.ramVariantGb,
            romVariantGb = snapshot.romVariantGb,
            ramTotalBytes = snapshot.ramTotalBytes,
            ramAvailBytes = snapshot.ramAvailBytes,
            storageTotalBytes = snapshot.storageTotalBytes,
            storageFreeBytes = snapshot.storageFreeBytes,
            batteryPercent = snapshot.batteryPercent,
            isBatteryCharging = snapshot.isBatteryCharging,
            batteryTempC = snapshot.batteryTempC,
            uptimeMillis = snapshot.uptimeMillis,
            uptimeFormatted = com.shabab.rubidium.data.RealDeviceIdentityRepository.formatUptime(snapshot.uptimeMillis),
            fingerprint = snapshot.fingerprint,
            socSpecs = snapshot.socSpecs.map { it.toEntry() },
            memorySpecs = snapshot.memorySpecs.map { it.toEntry() },
            batterySpecs = snapshot.batterySpecs.map { it.toEntry() },
            systemSpecs = snapshot.systemSpecs.map { it.toEntry() },
            brandProps = snapshot.brandProps
                .filter { (key, _) ->
                    DROP_NEEDLES.none { key.lowercase().contains(it) }
                }
                .map { PropEntry(it.first, it.second) },
            getpropFiltered = filterGetprop(props)
        )
        return Json { prettyPrint = true }.encodeToString(dump)
    }

    private fun DeviceSpecItem.toEntry() = SpecEntry(id = id, label = label, value = value)
}
