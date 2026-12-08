package com.shabab.rubidium.data

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.shabab.rubidium.data.model.DeviceSpecItem
import com.shabab.rubidium.data.real.IdentityDumpWriter
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class RealDeviceIdentityRepository(
    context: Context,
    private val imeiStore: ImeiStore = ImeiStore(context.applicationContext)
) : DeviceIdentityRepository {

    private val appContext = context.applicationContext
    private val vault = DeviceIdentityVault(appContext)

    override fun observeIdentity(): Flow<DeviceIdentitySnapshot> =
        imeiStore.imeiFlow
            .map { imeis -> readIdentityInternal(imeis) }
            .flowOn(Dispatchers.IO)

    override suspend fun refreshSnapshot(): DeviceIdentitySnapshot = withContext(Dispatchers.IO) {
        val imeis = imeiStore.readImeis()
        readIdentityInternal(imeis)
    }

    override fun isEncryptedAtRest(): Boolean =
        vault.hasEncryptedPayload() || imeiStore.hasEncryptedPayload()

    /**
     * W2.4 — "Dump identity" debug action. Writes identity-dump.json
     * (every identity field + the filtered getprop map, no IMEI/serial)
     * to the app files dir and returns its absolute path, so it can be
     * pulled with:
     *   adb shell run-as com.shabab.rubidium cat files/identity-dump.json > docs/identity-dump.json
     */
    override suspend fun writeIdentityDump(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = refreshSnapshot()
            val props = OemSkinDetector.readGetpropDumpCached()
            val json = IdentityDumpWriter.buildDumpJson(snapshot, props)
            val file = File(appContext.filesDir, "identity-dump.json")
            file.writeText(json)
            file.absolutePath
        }
    }

    private fun readIdentityInternal(imeis: ImeiData): DeviceIdentitySnapshot {
        val props = OemSkinDetector.readGetpropDumpCached()
        val deviceNames = OemSkinDetector.loadDeviceNames(appContext)
        val oemRules = OemSkinDetector.loadOemSkinRules(appContext)

        val manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" }
        val brand = Build.BRAND.orEmpty().ifBlank { manufacturer }
        val model = Build.MODEL.orEmpty().ifBlank { "Device" }
        val device = Build.DEVICE.orEmpty().ifBlank { "generic" }
        val board = Build.BOARD.orEmpty().ifBlank { "unknown" }
        val hardware = Build.HARDWARE.orEmpty().ifBlank { "unknown" }
        val product = Build.PRODUCT.orEmpty().ifBlank { model }
        val bootloader = Build.BOOTLOADER.orEmpty().ifBlank { "unknown" }
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "15" }
        val sdkInt = Build.VERSION.SDK_INT
        val securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "Unavailable" }
        val codename = Build.VERSION.CODENAME.orEmpty().ifBlank { "REL" }
        val incremental = Build.VERSION.INCREMENTAL.orEmpty().ifBlank { "unknown" }
        val display = Build.DISPLAY.orEmpty().ifBlank { Build.ID.orEmpty().ifBlank { "unknown" } }
        val buildId = Build.ID.orEmpty().ifBlank { "unknown" }
        val buildType = Build.TYPE.orEmpty().ifBlank { "user" }
        val buildTags = Build.TAGS.orEmpty().ifBlank { "release-keys" }
        val buildTime = Build.TIME
        val radioVersion = runCatching { Build.getRadioVersion() }.getOrNull().orEmpty().ifBlank { "Unavailable" }
        val kernelVersion = System.getProperty("os.version").orEmpty().ifBlank { "Unavailable" }
        val fingerprint = Build.FINGERPRINT.orEmpty().ifBlank { "$brand/$product/$device:$release" }
        val abis = Build.SUPPORTED_ABIS?.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "arm64-v8a"

        val socManufacturer = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER.orEmpty() else ""
        val socModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.orEmpty() else ""
        val chipset = listOf(socManufacturer, socModel)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { props["ro.hardware.chipname"].orEmpty() }
            .ifBlank { props["ro.board.platform"].orEmpty() }
            .ifBlank { hardware }
            .ifBlank { board }

        val marketingName = OemSkinDetector.resolveMarketingName(
            model = model,
            manufacturer = manufacturer,
            props = props,
            deviceNames = deviceNames
        )

        val facts = DeviceBuildFacts(
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            device = device,
            fingerprint = fingerprint,
            display = display,
            release = release
        )
        val systemUi = OemSkinDetector.detectSystemUi(facts, props, oemRules)
        val brandProps = OemSkinDetector.filterBrandProps(props, brand, manufacturer)

        val trebleRaw = props["ro.treble.enabled"]?.ifBlank { null }
        val trebleStatus = when {
            trebleRaw.equals("true", ignoreCase = true) -> "Supported"
            trebleRaw.equals("false", ignoreCase = true) -> "Not supported"
            trebleRaw != null -> trebleRaw
            else -> "Unavailable"
        }
        val abRaw = props["ro.build.ab_update"]?.ifBlank { null }
        val slotSuffix = props["ro.boot.slot_suffix"].orEmpty()
        val abPartitions = when {
            abRaw.equals("true", ignoreCase = true) ->
                if (slotSuffix.isNotEmpty()) "Supported (slot $slotSuffix)" else "Supported"
            abRaw.equals("false", ignoreCase = true) -> "Legacy (non-A/B)"
            abRaw != null -> abRaw
            else -> "Unavailable"
        }
        val trebleAbSummary = "Treble: $trebleStatus · A/B: $abPartitions"

        val uptimeMillis = SystemClock.elapsedRealtime().coerceAtLeast(0L)
        val buildDateFormatted = if (buildTime > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(buildTime))
        } else {
            "Unavailable"
        }
        val gmsVersion = readGooglePlayServicesVersion()

        val socSpecs = listOfNotNull(
            DeviceSpecItem("real_soc_chip", "Chipset", chipset),
            socManufacturer.takeIf { it.isNotBlank() }?.let {
                DeviceSpecItem("real_soc_mfg", "SoC Vendor", it)
            },
            DeviceSpecItem("real_soc_hardware", "Hardware", hardware),
            DeviceSpecItem("real_soc_board", "Board", board),
            props["ro.board.platform"]?.takeIf { it.isNotBlank() }?.let {
                DeviceSpecItem("real_soc_platform", "Board Platform", it)
            },
            DeviceSpecItem("real_soc_abis", "Supported ABIs", abis)
        )

        val memResult = readMemoryAndStorageSpecs()
        val (batterySpecs, batLive) = readBatterySpecsAndLive()

        val systemSpecs = listOf(
            DeviceSpecItem("real_sys_marketing", "Marketing Name", marketingName),
            DeviceSpecItem("real_sys_model", "Model Code", model),
            DeviceSpecItem("real_sys_brand", "Brand / Manufacturer", "$brand · $manufacturer"),
            DeviceSpecItem("real_sys_device", "Codename", device),
            DeviceSpecItem("real_sys_ui", "System UI", systemUi),
            DeviceSpecItem("real_sys_os", "Android Release", "Android $release (API $sdkInt · $codename)"),
            DeviceSpecItem("real_sys_patch", "Security Patch", securityPatch),
            DeviceSpecItem("real_sys_gms", "Google Play services", gmsVersion),
            DeviceSpecItem("real_sys_incremental", "Incremental", incremental),
            DeviceSpecItem("real_sys_build_num", "Build Number", display),
            DeviceSpecItem("real_sys_build", "Build ID", buildId),
            DeviceSpecItem("real_sys_type_tags", "Build Type / Tags", "$buildType · $buildTags"),
            DeviceSpecItem("real_sys_build_time", "Build Date", buildDateFormatted),
            DeviceSpecItem("real_sys_bootloader", "Bootloader", bootloader),
            DeviceSpecItem("real_sys_radio", "Radio / Baseband", radioVersion),
            DeviceSpecItem("real_sys_kernel", "Kernel", kernelVersion),
            DeviceSpecItem("real_sys_treble", "Treble / A-B", trebleAbSummary),
            DeviceSpecItem("real_sys_uptime", "Uptime", formatUptime(uptimeMillis)),
            DeviceSpecItem("real_sys_fingerprint", "Build Fingerprint", fingerprint)
        )

        val protectedIds = loadOrPersistProtectedIdentifiers(fingerprint, model, imeis)

        return DeviceIdentitySnapshot(
            modelHeadline = marketingName,
            socSummary = listOf(chipset, abis.substringBefore(",")).filter { it.isNotBlank() }.joinToString(" · "),
            osSummary = "$systemUi · Android $release",
            socSpecs = socSpecs,
            memorySpecs = memResult.specs,
            batterySpecs = batterySpecs,
            systemSpecs = systemSpecs,
            protectedIdentifiers = protectedIds,
            marketingName = marketingName,
            systemUi = systemUi,
            brandName = brand,
            manufacturerName = manufacturer,
            ramVariantGb = memResult.ramVariantGb,
            romVariantGb = memResult.romVariantGb,
            uptimeMillis = uptimeMillis,
            brandProps = brandProps,
            modelCode = model,
            androidRelease = release,
            androidSdkInt = sdkInt,
            securityPatch = securityPatch,
            buildNumber = display,
            ramTotalBytes = memResult.ramTotalBytes,
            ramAvailBytes = memResult.ramAvailBytes,
            storageTotalBytes = memResult.storageTotalBytes,
            storageFreeBytes = memResult.storageFreeBytes,
            batteryPercent = batLive.percent,
            isBatteryCharging = batLive.charging,
            batteryTempC = batLive.tempC,
            codename = device,
            kernelVersion = kernelVersion,
            googlePlayServicesVersion = gmsVersion,
            buildId = buildId,
            incremental = incremental,
            buildType = buildType,
            buildTags = buildTags,
            buildDateFormatted = buildDateFormatted,
            bootloader = bootloader,
            basebandVersion = radioVersion,
            trebleStatus = trebleStatus,
            abPartitions = abPartitions,
            chipset = chipset,
            supportedAbis = abis,
            fingerprint = fingerprint
        )
    }

    private fun readGooglePlayServicesVersion(): String {
        val version = runCatching {
            val pm = appContext.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo("com.google.android.gms", android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo("com.google.android.gms", 0)
            }
            info.versionName.orEmpty()
        }.getOrNull().orEmpty().trim()
        return version.ifBlank { "Not installed" }
    }

    private data class MemStorageResult(
        val specs: List<DeviceSpecItem>,
        val ramVariantGb: Int,
        val romVariantGb: Int,
        val ramTotalBytes: Long,
        val ramAvailBytes: Long,
        val storageTotalBytes: Long,
        val storageFreeBytes: Long
    )

    private data class BatteryLiveResult(
        val percent: Int? = null,
        val charging: Boolean = false,
        val tempC: Float? = null
    )

    private fun readMemoryAndStorageSpecs(): MemStorageResult {
        val list = mutableListOf<DeviceSpecItem>()
        var ramVariant = 8
        var romVariant = 128
        var ramTotal = 0L
        var ramAvail = 0L
        var storageTotal = 0L
        var storageFree = 0L

        val am = runCatching {
            appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        if (am != null) {
            val info = ActivityManager.MemoryInfo()
            runCatching { am.getMemoryInfo(info) }
            if (info.totalMem > 0L) {
                ramTotal = info.totalMem
                ramAvail = info.availMem.coerceAtLeast(0L)
                ramVariant = estimateStandardRamGb(info.totalMem)
                list += DeviceSpecItem("real_mem_variant", "RAM Variant (Estimated)", "$ramVariant GB")
                list += DeviceSpecItem("real_mem_total", "Total RAM", Formatters.formatBytes(info.totalMem))
                list += DeviceSpecItem("real_mem_avail", "Available RAM", Formatters.formatBytes(info.availMem))
                list += DeviceSpecItem(
                    "real_mem_pressure",
                    "Low Memory State",
                    if (info.lowMemory) "Active (low)" else "Nominal"
                )
            }
        }
        // W2.4 — ROM variant is estimated from the StorageStatsManager
        // total ("as Android reports", whole internal storage), not from
        // StatFs of /data (the userdata partition alone is smaller than
        // the flash and would underestimate the variant). StatFs stays
        // as the fallback when the stats service throws.
        var storageLabel = "Internal Storage (Total)"
        val statsTotals = runCatching {
            val statsManager = appContext.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            val total = statsManager?.getTotalBytes(StorageManager.UUID_DEFAULT) ?: 0L
            val free = statsManager?.getFreeBytes(StorageManager.UUID_DEFAULT) ?: 0L
            if (total > 0L) total to free.coerceAtLeast(0L) else null
        }.getOrNull()
        if (statsTotals != null) {
            storageTotal = statsTotals.first
            storageFree = statsTotals.second
        } else {
            runCatching {
                val stat = StatFs(Environment.getDataDirectory().path)
                val total = stat.totalBytes
                val avail = stat.availableBytes
                if (total > 0L) {
                    storageTotal = total
                    storageFree = avail.coerceAtLeast(0L)
                    storageLabel = "Internal Data Partition"
                }
            }
        }
        if (storageTotal > 0L) {
            romVariant = estimateStandardRomGb(storageTotal)
            list += DeviceSpecItem("real_storage_variant", "ROM Variant (Estimated)", "$romVariant GB")
            list += DeviceSpecItem("real_storage_total", storageLabel, Formatters.formatBytes(storageTotal))
            list += DeviceSpecItem("real_storage_free", "Free Space", Formatters.formatBytes(storageFree))
        }
        return MemStorageResult(
            specs = list,
            ramVariantGb = ramVariant,
            romVariantGb = romVariant,
            ramTotalBytes = ramTotal,
            ramAvailBytes = ramAvail,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree
        )
    }

    private fun readBatterySpecsAndLive(): Pair<List<DeviceSpecItem>, BatteryLiveResult> {
        val intent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return emptyList<DeviceSpecItem>() to BatteryLiveResult()

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val tech = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-Ion" }

        val list = mutableListOf<DeviceSpecItem>()
        val percent = if (level >= 0) (level * 100f / scale).toInt().coerceIn(0, 100) else null
        if (percent != null) {
            list += DeviceSpecItem("real_bat_level", "Charge Level", "$percent%")
        }
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }
        val sourceText = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }
        list += DeviceSpecItem("real_bat_status", "Power Status", "$statusText · $sourceText")
        val tempC = if (tempTenths >= 0) tempTenths / 10f else null
        if (tempC != null) {
            list += DeviceSpecItem("real_bat_temp", "Cell Temperature", Formatters.formatCelsius(tempC))
        }
        if (voltageMv > 0) {
            list += DeviceSpecItem("real_bat_volt", "Terminal Voltage", "%,d mV".format(Locale.US, voltageMv))
        }
        val healthText = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            else -> "Nominal"
        }
        list += DeviceSpecItem("real_bat_health", "Health Status", healthText)
        list += DeviceSpecItem("real_bat_tech", "Chemistry", tech)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            plugged == BatteryManager.BATTERY_PLUGGED_AC ||
            plugged == BatteryManager.BATTERY_PLUGGED_USB ||
            plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS
        return list to BatteryLiveResult(
            percent = percent,
            charging = isCharging,
            tempC = tempC
        )
    }

    private fun loadOrPersistProtectedIdentifiers(
        fingerprint: String,
        model: String,
        imeis: ImeiData
    ): List<ProtectedIdentifier> {
        val existing = vault.readMap()
        val serialSlot = existing["serial"] ?: deriveAlnumToken("serial:$model:$fingerprint")
        val updated = mapOf("serial" to serialSlot)
        if (existing != updated) {
            vault.writeMap(updated)
        }

        val items = mutableListOf<ProtectedIdentifier>()
        if (imeis.imei1.isNotEmpty()) {
            items += ProtectedIdentifier(
                id = "id_imei_1",
                label = "IMEI 1 (User Vaulted)",
                maskedValue = imeis.maskedImei1,
                unmaskedValue = imeis.imei1
            )
        }
        if (imeis.imei2.isNotEmpty()) {
            items += ProtectedIdentifier(
                id = "id_imei_2",
                label = "IMEI 2 (User Vaulted)",
                maskedValue = imeis.maskedImei2,
                unmaskedValue = imeis.imei2
            )
        }
        items += ProtectedIdentifier(
            id = "id_device_serial",
            label = "Device Vault ID",
            maskedValue = maskIdentifier(serialSlot),
            unmaskedValue = serialSlot
        )
        return items
    }

    private fun maskIdentifier(raw: String): String {
        val tail = raw.takeLast(4).padStart(4, '*')
        return "••••••••••$tail"
    }

    private fun deriveAlnumToken(seed: String): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return buildString {
            append("RB")
            for (i in 0 until 10) {
                append(alphabet[(bytes[i].toInt() and 0xFF) % alphabet.length])
            }
        }
    }

    companion object {
        private val STANDARD_RAM_GB = listOf(2, 3, 4, 6, 8, 10, 12, 16, 18, 24)
        private val STANDARD_ROM_GB = listOf(32, 64, 128, 256, 512, 1024, 2048)

        fun estimateStandardRamGb(totalBytes: Long): Int {
            val totalGiB = totalBytes / (1024.0 * 1024.0 * 1024.0)
            return STANDARD_RAM_GB.firstOrNull { it.toDouble() >= totalGiB } ?: STANDARD_RAM_GB.last()
        }

        fun estimateStandardRomGb(totalBytes: Long): Int {
            val totalDecimalGb = totalBytes / 1_000_000_000.0
            return STANDARD_ROM_GB.firstOrNull { it.toDouble() >= totalDecimalGb } ?: STANDARD_ROM_GB.last()
        }

        fun formatUptime(uptimeMillis: Long): String {
            val totalSeconds = (uptimeMillis / 1000L).coerceAtLeast(0L)
            val days = totalSeconds / 86_400L
            val hours = (totalSeconds % 86_400L) / 3_600L
            val minutes = (totalSeconds % 3_600L) / 60L
            val seconds = totalSeconds % 60L
            return when {
                days > 0L -> "${days}d ${hours}h ${minutes}m"
                hours > 0L -> "${hours}h ${minutes}m"
                minutes > 0L -> "${minutes}m ${seconds}s"
                else -> "${seconds}s"
            }
        }
    }
}

internal class DeviceIdentityVault(context: Context) {
    private val vaultDir = File(context.applicationContext.filesDir, "rubidium_vault")
    private val payloadFile = File(vaultDir, "identity.enc")
    private val fallbackKeyFile = File(vaultDir, "vault.key")

    fun hasEncryptedPayload(): Boolean = payloadFile.exists() && payloadFile.length() > GCM_IV_BYTES

    fun writeMap(values: Map<String, String>) {
        runCatching {
            if (!vaultDir.exists()) vaultDir.mkdirs()
            val serialized = values.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val plain = serialized.toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, resolveSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain)
            val blob = ByteArray(1 + iv.size + encrypted.size)
            blob[0] = VAULT_VERSION
            System.arraycopy(iv, 0, blob, 1, iv.size)
            System.arraycopy(encrypted, 0, blob, 1 + iv.size, encrypted.size)
            payloadFile.writeBytes(blob)
        }
    }

    fun readMap(): Map<String, String> = runCatching {
        if (!payloadFile.exists()) return emptyMap()
        val blob = payloadFile.readBytes()
        if (blob.size <= 1 + GCM_IV_BYTES || blob[0] != VAULT_VERSION) return emptyMap()
        val iv = blob.copyOfRange(1, 1 + GCM_IV_BYTES)
        val encrypted = blob.copyOfRange(1 + GCM_IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, resolveSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        plain.lineSequence()
            .filter { it.contains("=") }
            .associate {
                val idx = it.indexOf('=')
                it.substring(0, idx) to it.substring(idx + 1)
            }
    }.getOrDefault(emptyMap())

    private fun resolveSecretKey(): SecretKey {
        val keystoreKey = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                gen.init(spec)
                gen.generateKey()
            }
        }.getOrNull()
        if (keystoreKey != null) return keystoreKey

        if (!vaultDir.exists()) vaultDir.mkdirs()
        val keyBytes = if (fallbackKeyFile.exists() && fallbackKeyFile.length() == 32L) {
            fallbackKeyFile.readBytes()
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                fallbackKeyFile.writeBytes(it)
            }
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "rubidium_identity_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VAULT_VERSION: Byte = 1
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}
