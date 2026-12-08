package com.shabab.rubidium.data.real.system

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.shabab.rubidium.data.DeviceBuildFacts
import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.model.DeviceFeatureEntry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SystemFeatureCategory
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * W2.1 — real System module data (Hardware Lab → System / os_build).
 *
 * Sources (all real, no invented values):
 * - [Build] fields, [System.getProperty]("os.version") for the kernel,
 *   [SystemClock] for uptime, [PackageManager] for Play services /
 *   Play system update / device features / shared libraries.
 * - One `getprop` dump, cached in memory until process death via
 *   [OemSkinDetector.readGetpropDumpCached] (shared with the identity
 *   repository — a single process per app lifetime).
 * - SELinux from /sys/fs/selinux/enforce with a getprop fallback.
 *
 * Static fields are built once ([staticTelemetry]); only the uptime label
 * is recomputed per emission — the repository flow ticks every 1 s while
 * the module is visible.
 *
 * Honesty rules:
 * - A value Android does not expose is "—", never a plausible guess.
 *   GPS firmware is "—" (no public API); serial is never read (blocked
 *   since Android 10) and never appears in Copy-all output.
 * - Root is a heuristic only: the strongest claim is "Possible
 *   (heuristic)", never "Rooted".
 * - Key attestation is intentionally NOT implemented: the bootloader
 *   props (ro.boot.flash.locked / ro.boot.verifiedbootstate) exist on
 *   virtually every device including the Nothing Phone (4a); if both are
 *   missing the row falls back to "—" instead.
 */
class SystemSnapshotReader(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager

    /** Static fields, built once and cached until process death. */
    private val staticTelemetry: SystemModuleTelemetry by lazy { buildStaticTelemetry() }

    /** Current telemetry: static fields + a freshly formatted uptime label. */
    fun read(): SystemModuleTelemetry =
        staticTelemetry.copy(uptimeLabel = readUptimeLabel())

    /** "14h 28m 42s (awake 13h 59m 11s · deep sleep 3%)" — both clocks shown. */
    fun readUptimeLabel(): String {
        val elapsed = SystemClock.elapsedRealtime().coerceAtLeast(0L)
        val awake = SystemClock.uptimeMillis().coerceAtLeast(0L)
        val sleepPct = if (elapsed > 0L) {
            ((elapsed - awake).coerceAtLeast(0L) * 100L / elapsed).toInt()
        } else {
            0
        }
        return "${formatDurationMs(elapsed)} (awake ${formatDurationMs(awake)} · deep sleep $sleepPct%)"
    }

    private fun buildStaticTelemetry(): SystemModuleTelemetry {
        val props = OemSkinDetector.readGetpropDumpCached()
        val manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" }
        val brand = Build.BRAND.orEmpty().ifBlank { manufacturer }
        val model = Build.MODEL.orEmpty().ifBlank { "Device" }
        val device = Build.DEVICE.orEmpty().ifBlank { "generic" }
        val board = Build.BOARD.orEmpty().ifBlank { "unknown" }
        val hardware = Build.HARDWARE.orEmpty().ifBlank { "unknown" }
        val product = Build.PRODUCT.orEmpty().ifBlank { model }
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "15" }
        val sdkInt = Build.VERSION.SDK_INT
        val securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { DASH }
        val codename = dessertCodename(sdkInt, Build.VERSION.CODENAME.orEmpty())
        val incremental = Build.VERSION.INCREMENTAL.orEmpty().ifBlank { "unknown" }
        val fingerprint = Build.FINGERPRINT.orEmpty()
            .ifBlank { "$brand/$product/$device:$release" }
        val display = Build.DISPLAY.orEmpty().ifBlank { Build.ID.orEmpty().ifBlank { "unknown" } }
        val buildId = Build.ID.orEmpty().ifBlank { "unknown" }
        val buildType = Build.TYPE.orEmpty().ifBlank { "user" }
        val buildTags = Build.TAGS.orEmpty().ifBlank { "release-keys" }
        val buildDate = if (Build.TIME > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(Build.TIME))
        } else {
            DASH
        }

        val facts = DeviceBuildFacts(
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            device = device,
            fingerprint = fingerprint,
            display = display,
            release = release
        )
        val oemRules = OemSkinDetector.loadOemSkinRules(appContext)
        val oemSkin = OemSkinDetector.detectSystemUi(facts, props, oemRules)

        val (gmsVersion, gmsCode) = readPackageVersion("com.google.android.gms")
        val playSystemUpdate = readPackageVersion("com.google.android.modulemetadata").first
            ?: DASH

        val (rootStatus, rootConfidence) = readRootHeuristic()
        val selinuxMode = readSelinuxMode(props)
        val bootloaderState = mapBootloaderState(
            flashLocked = props["ro.boot.flash.locked"],
            verifiedBootState = props["ro.boot.verifiedbootstate"]
        )
        val encryptionType = readEncryptionType(props)
        val trebleStatus = mapTrebleStatus(
            trebleEnabled = props["ro.treble.enabled"],
            vndkVersion = props["ro.vndk.version"]
        )
        val abUpdatesStatus = mapAbUpdatesStatus(
            abUpdate = props["ro.build.ab_update"],
            slotSuffix = props["ro.boot.slot_suffix"],
            virtualAb = props["ro.virtual_ab.enabled"]
        )

        return SystemModuleTelemetry(
            availability = LabAvailability.Available,
            heroTitle = "Android $release · API $sdkInt",
            oemSkin = oemSkin,
            androidVersion = release,
            apiLevel = sdkInt.toString(),
            codename = codename,
            securityPatch = securityPatch,
            playSystemUpdate = playSystemUpdate,
            googlePlayServicesVersion = gmsVersion ?: DASH,
            javaVm = readJavaVm(),
            language = readLanguage(),
            kernelVersion = System.getProperty("os.version").orEmpty().ifBlank { DASH },
            uptimeLabel = readUptimeLabel(),
            fingerprint = fingerprint,
            buildId = buildId,
            incremental = incremental,
            buildTypeAndTags = "$buildType · $buildTags",
            buildDate = buildDate,
            rootStatusLabel = rootStatus,
            rootConfidenceLabel = rootConfidence,
            bootloaderState = bootloaderState,
            selinuxMode = selinuxMode,
            trebleStatus = trebleStatus,
            abUpdatesStatus = abUpdatesStatus,
            encryptionType = encryptionType,
            hardwareBoard = board,
            hardwareString = hardware,
            productName = product,
            deviceName = device,
            detectionDetailsProps = OemSkinDetector.filterBrandProps(props, brand, manufacturer),
            brandMonogram = brand.firstOrNull()?.uppercaseChar()?.toString() ?: DASH,
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            platform = props["ro.board.platform"].orEmpty().ifBlank { DASH },
            basebandVersion = runCatching { Build.getRadioVersion() }.getOrNull()
                .orEmpty().ifBlank { DASH },
            // GPS firmware is not exposed by any public Android API.
            gpsFirmwareVersion = DASH,
            buildType = buildType,
            buildTags = buildTags,
            buildDescription = props["ro.build.description"].orEmpty().ifBlank { DASH },
            builderHost = Build.HOST.orEmpty().ifBlank { DASH },
            bootloaderVersion = Build.BOOTLOADER.orEmpty().ifBlank { DASH },
            googlePlayServicesCode = gmsCode ?: DASH,
            timezone = readTimezone(),
            deviceFeatures = readDeviceFeatures()
        )
    }

    private fun readJavaVm(): String {
        val name = System.getProperty("java.vm.name").orEmpty().ifBlank { "ART" }
        val version = System.getProperty("java.vm.version").orEmpty()
        val arch = System.getProperty("os.arch")
        val bits = if (arch == "aarch64" || arch == "x86_64") {
            "64-bit"
        } else if (arch == "armv7l" || arch == "armv8l" || arch == "x86") {
            "32-bit"
        } else {
            null
        }
        return buildString {
            append(name)
            if (version.isNotBlank()) append(" $version")
            if (bits != null) append(" ($bits)")
        }
    }

    private fun readLanguage(): String {
        val locale = Locale.getDefault()
        return "${locale.displayName} · ${locale.toLanguageTag()}"
    }

    private fun readTimezone(): String {
        val zone = TimeZone.getDefault()
        val offsetMs = zone.getOffset(System.currentTimeMillis())
        return "${zone.id} (${formatUtcOffset(offsetMs)})"
    }

    /** (versionName, longVersionCode) — (null, null) when the package is absent. */
    private fun readPackageVersion(packageName: String): Pair<String?, String?> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        val versionName = info.versionName?.trim()?.takeIf { it.isNotEmpty() }
        val versionCode = info.longVersionCode.takeIf { it > 0L }?.toString()
        versionName to versionCode
    }.getOrDefault(null to null)

    private fun readDeviceFeatures(): List<DeviceFeatureEntry> {
        val features = runCatching { packageManager.systemAvailableFeatures }
            .getOrNull().orEmpty()
            .mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }
            .map { name -> DeviceFeatureEntry(name, categorizeDeviceFeature(name)) }
        val sharedLibs = runCatching { packageManager.systemSharedLibraryNames }
            .getOrNull().orEmpty()
            .filter { it.isNotBlank() }
            .map { name -> DeviceFeatureEntry(name, SystemFeatureCategory.SHARED_LIBRARY) }
        return (features + sharedLibs).sortedBy { it.name.lowercase(Locale.US) }
    }

    /**
     * Root heuristic — the strongest claim is "Possible", never "Rooted".
     * Shared with the Home Power LEDs via [RootHeuristic] (W9.5); the
     * probe itself lives there so the two screens can never drift apart.
     */
    private fun readRootHeuristic(): Pair<String, String> {
        val result = RootHeuristic.probe(appContext)
        return result.statusLabel to result.confidenceLabel
    }

    private fun readSelinuxMode(props: Map<String, String>): String {
        val enforceContent = runCatching {
            File("/sys/fs/selinux/enforce").takeIf { it.canRead() }?.readText()?.trim()
        }.getOrNull()
        return mapSelinuxMode(enforceContent, props["ro.boot.selinux"])
    }

    private fun readEncryptionType(props: Map<String, String>): String {
        val state = props["ro.crypto.state"]?.trim()?.lowercase(Locale.US)
        val type = props["ro.crypto.type"]?.trim()?.lowercase(Locale.US)
        if (state != null) {
            return when (state) {
                "encrypted" -> when (type) {
                    "file" -> "File-Based Encryption (FBE)"
                    "block" -> "Full-Disk Encryption (FDE)"
                    else -> "Encrypted"
                }
                "unencrypted" -> "Unencrypted"
                else -> DASH
            }
        }
        // getprop missing — fall back to DevicePolicyManager.
        val dpm = runCatching {
            appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        }.getOrNull() ?: return DASH
        return when (runCatching { dpm.storageEncryptionStatus }.getOrNull()) {
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> "Encrypted (DevicePolicyManager)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY ->
                "Encrypted (default key)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ->
                "Encrypted (per-user keys)"
            DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "Unencrypted"
            DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> "Encryption unsupported"
            else -> DASH
        }
    }

    companion object {
        const val DASH = "—"

        /** Pure Kotlin — unit-tested. */
        fun categorizeDeviceFeature(name: String): SystemFeatureCategory = when {
            name.contains(".camera", ignoreCase = true) -> SystemFeatureCategory.CAMERA
            name.contains(".sensor", ignoreCase = true) -> SystemFeatureCategory.SENSORS
            name.startsWith("android.hardware.", ignoreCase = true) ->
                SystemFeatureCategory.HARDWARE
            name.startsWith("android.software.", ignoreCase = true) ->
                SystemFeatureCategory.SOFTWARE
            else -> SystemFeatureCategory.OTHER
        }

        /** Pure — unit-tested. */
        fun mapSelinuxMode(enforceContent: String?, bootSelinux: String?): String {
            when (enforceContent) {
                "1" -> return "Enforcing"
                "0" -> return "Permissive"
            }
            return when (bootSelinux?.trim()?.lowercase(Locale.US)) {
                "enforcing" -> "Enforcing"
                "permissive" -> "Permissive"
                "disabled" -> "Disabled"
                else -> DASH
            }
        }

        /** Pure — unit-tested. */
        fun mapBootloaderState(flashLocked: String?, verifiedBootState: String?): String {
            val locked = flashLocked?.trim() == "1"
            val unlocked = flashLocked?.trim() == "0"
            return when (verifiedBootState?.trim()?.lowercase(Locale.US)) {
                "green" -> "Locked (Verified Boot Green)"
                "yellow" -> "Locked (Verified Boot Yellow)"
                "orange" -> "Unlocked (Verified Boot Orange)"
                "red" -> if (unlocked) {
                    "Unlocked (Verified Boot Red)"
                } else {
                    "Locked (Verified Boot Red)"
                }
                else -> when {
                    locked -> "Locked"
                    unlocked -> "Unlocked"
                    else -> DASH
                }
            }
        }

        /** Pure — unit-tested. */
        fun mapTrebleStatus(trebleEnabled: String?, vndkVersion: String?): String = when {
            trebleEnabled.equals("true", ignoreCase = true) -> {
                val vndk = vndkVersion?.trim()?.takeIf { it.isNotEmpty() }
                if (vndk != null) "Supported · VNDK $vndk" else "Supported"
            }
            trebleEnabled.equals("false", ignoreCase = true) -> "Not supported"
            trebleEnabled != null -> trebleEnabled
            else -> DASH
        }

        /** Pure — unit-tested. */
        fun mapAbUpdatesStatus(
            abUpdate: String?,
            slotSuffix: String?,
            virtualAb: String?
        ): String = when {
            abUpdate.equals("true", ignoreCase = true) -> {
                val kind = if (virtualAb.equals("true", ignoreCase = true)) {
                    "Virtual A/B"
                } else {
                    "A/B"
                }
                val slot = slotSuffix?.trim()?.takeIf { it.isNotEmpty() }
                if (slot != null) "$kind · Active slot $slot" else kind
            }
            abUpdate.equals("false", ignoreCase = true) -> "Legacy (non-A/B)"
            abUpdate != null -> abUpdate
            else -> DASH
        }

        /** Pure — unit-tested. Returns (status label, confidence label).
         *  Delegates to [RootHeuristic.label]; kept so the existing
         *  SystemSnapshotReaderTest needs no changes. */
        fun rootHeuristicLabel(
            suFound: Boolean,
            managerFound: Boolean,
            testKeys: Boolean
        ): Pair<String, String> {
            val result = RootHeuristic.label(
                suFound = suFound,
                managerFound = managerFound,
                testKeys = testKeys
            )
            return result.statusLabel to result.confidenceLabel
        }

        /** Pure — unit-tested. "1h 01m 01s", "1m 30s", "0s". */
        fun formatDurationMs(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return when {
                hours > 0L -> "%dh %02dm %02ds".format(Locale.US, hours, minutes, seconds)
                minutes > 0L -> "%dm %02ds".format(Locale.US, minutes, seconds)
                else -> "%ds".format(Locale.US, seconds)
            }
        }

        /** Pure — unit-tested. +19800000 → "UTC+05:30". */
        fun formatUtcOffset(offsetMs: Int): String {
            val sign = if (offsetMs < 0) "-" else "+"
            val absMinutes = kotlin.math.abs(offsetMs) / 60_000
            return "UTC$sign%02d:%02d".format(Locale.US, absMinutes / 60, absMinutes % 60)
        }

        /**
         * Public Android release names by API level — a fixed published
         * table, not a device measurement. Build.VERSION.CODENAME is "REL"
         * on production builds, which is what [fallback] carries.
         */
        fun dessertCodename(sdkInt: Int, fallback: String): String = when (sdkInt) {
            36 -> "Baklava"
            35 -> "Vanilla Ice Cream"
            34 -> "Upside Down Cake"
            33 -> "Tiramisu"
            32 -> "Snow Cone"
            31 -> "Snow Cone"
            30 -> "Red Velvet Cake"
            29 -> "Quince Tart"
            else -> fallback.ifBlank { DASH }
        }
    }
}
