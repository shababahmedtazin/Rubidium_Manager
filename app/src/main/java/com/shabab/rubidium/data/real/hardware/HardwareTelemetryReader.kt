package com.shabab.rubidium.data.real.hardware

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.media.AudioManager
import android.media.MediaCodecList
import android.nfc.NfcManager
import android.os.BatteryManager
import android.os.Build
import android.os.storage.StorageManager
import android.view.InputDevice
import android.view.WindowManager
import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.BusDeviceEntry
import com.shabab.rubidium.data.model.HardwareComponentEntry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.real.system.SystemSnapshotReader
import java.io.File
import java.util.Locale

/**
 * W2.5 — real Overview ("Detected hardware") and Components data.
 *
 * Goal: show everything Android genuinely reveals, mark the rest
 * Limited / Needs root / Not detected, never invent. The 14-row
 * contract from the fake catalog is kept (same ids, labels, order),
 * so "Detected X of 14" still holds for Overview; Components adds
 * five extra rows (camera, NFC, battery gauge, media codecs, audio
 * output) from the W2.5 prompt.
 *
 * Row rules:
 * - Sensors / touchscreen: SensorManager / InputManager vendor+name.
 *   A sensor that is absent is NOT_DETECTED.
 * - Fingerprint: PackageManager feature → "Present" (vendor is not
 *   exposed → Limited).
 * - Wi-Fi / charger / PMIC / audio amp: getprop keys containing the
 *   chip needle; a value only if a prop actually returned text.
 *   The chip exists but its name is unreadable → NEEDS_ROOT.
 * - Sound card: /proc/asound/cards (readable) → first card name.
 * - RAM: capacity from ActivityManager (type is not exposed).
 * - Flash: ROM variant from StorageStatsManager + UFS/eMMC from
 *   ro.boot props (same rule as W2.3).
 * - IR transceiver: ConsumerIrManager — the 4a has none.
 * - Barometer and Bluetooth chipset have no Overview row: the
 *   Sensors module already lists every sensor (barometer included
 *   when present) and the Bluetooth module covers BT. Duplicating
 *   them here would break the 14-row contract.
 *
 * Unknown nodes: /sys/bus/i2c/devices entries + /sys/class/input
 * names, ONLY when those dirs are readable; when neither is,
 * the list is empty and the NEEDS_ROOT pills on the power rows
 * carry the root boundary (the overall availability stays
 * Available so real row values are not masked by the Limited
 * treatment in DetectedHardwareRow).
 *
 * Static data, cached 15 s; the ViewModel re-collects on resume.
 * No su is ever spawned; root mode is W11's job.
 */
class HardwareTelemetryReader(context: Context) {

    private val appContext = context.applicationContext
    private val sensorManager =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val inputManager =
        appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager

    private var cachedOverview: HardwareOverviewTelemetry? = null
    private var cachedComponents: ComponentsTelemetry? = null
    private var cachedAtMs: Long = 0L

    fun readOverview(): HardwareOverviewTelemetry {
        refreshIfStale()
        return cachedOverview!!
    }

    fun readComponents(): ComponentsTelemetry {
        refreshIfStale()
        return cachedComponents!!
    }

    private fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (cachedOverview != null && cachedComponents != null && now - cachedAtMs < CACHE_MS) return
        val built = buildAll()
        cachedOverview = built.first
        cachedComponents = built.second
        cachedAtMs = now
    }

    private fun buildAll(): Pair<HardwareOverviewTelemetry, ComponentsTelemetry> {
        val props = OemSkinDetector.readGetpropDumpCached()
        val entries = buildFourteenRows(props)
        val unknownNodes = readUnknownNodes()
        val detected = entries.count { it.state == HardwareDetectionState.DETECTED }

        val overview = HardwareOverviewTelemetry(
            availability = LabAvailability.Available,
            deviceModel = OemSkinDetector.resolveMarketingName(
                model = Build.MODEL.orEmpty(),
                manufacturer = Build.MANUFACTURER.orEmpty(),
                props = props,
                deviceNames = OemSkinDetector.loadDeviceNames(appContext)
            ),
            resolutionPx = readResolution(),
            platformName = readPlatformName(props),
            androidVersion = readAndroidVersion(),
            kernelVersionAndBuild = readKernelVersion(),
            detectedCount = detected,
            totalCount = entries.size,
            hardwareItems = entries,
            unknownNodes = unknownNodes
        )

        val componentEntries = entries + buildComponentExtras()
        val componentsDetected = componentEntries.count { it.state == HardwareDetectionState.DETECTED }
        val components = ComponentsTelemetry(
            availability = LabAvailability.Available,
            detectedCount = componentsDetected,
            totalCount = componentEntries.size,
            rootExplanation = "Root mode not available in this build",
            components = componentEntries,
            unknownNodes = unknownNodes,
            drivers = readDrivers(),
            busDevices = readBusDevices()
        )
        return overview to components
    }

    // ---- the 14 shared rows (same ids / labels / order as the fake) ----

    private fun buildFourteenRows(props: Map<String, String>): List<HardwareComponentEntry> =
        listOf(
            touchRow(),
            sensorRow("cmp_accel", "Sensors", "Accelerometer", Sensor.TYPE_ACCELEROMETER),
            sensorRow("cmp_als_prox", "Sensors", "Ambient light and proximity", null),
            sensorRow("cmp_mag", "Sensors", "Magnetometer", Sensor.TYPE_MAGNETIC_FIELD),
            sensorRow("cmp_gyro", "Sensors", "Gyroscope", Sensor.TYPE_GYROSCOPE),
            propRow("cmp_charger", "Power", "Charger IC", props, "charger"),
            propRow("cmp_pmic", "Power", "PMIC drivers", props, "pmic"),
            audioAmpRow(props),
            fingerprintRow(),
            wifiRow(props),
            soundCardRow(),
            ramRow(),
            flashRow(props),
            irRow()
        )

    private fun touchRow(): HardwareComponentEntry {
        var name: String? = null
        runCatching {
            val manager = inputManager ?: return@runCatching
            for (id in manager.inputDeviceIds) {
                val device = manager.getInputDevice(id) ?: continue
                if (device.sources and InputDevice.SOURCE_TOUCHSCREEN == 0) continue
                name = device.name?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                break
            }
        }
        return if (name != null) {
            HardwareComponentEntry(
                id = "cmp_touch", category = "Input", label = "Touchscreen driver",
                detectedValue = name, isDetected = true, isLimited = true,
                state = HardwareDetectionState.DETECTED
            )
        } else {
            notDetected("cmp_touch", "Input", "Touchscreen driver")
        }
    }

    /**
     * One sensor row. `type == null` is the combined light+proximity
     * row: both names when both exist, one name + Limited when only
     * one exists, NOT_DETECTED when neither does.
     */
    private fun sensorRow(
        id: String,
        category: String,
        label: String,
        type: Int?
    ): HardwareComponentEntry {
        val sensors = sensorManager ?: return notDetected(id, category, label)
        if (type != null) {
            val sensor = sensors.getSensorList(type).firstOrNull()
                ?: return notDetected(id, category, label)
            return detected(id, category, label, sensorDisplay(sensor), isLimited = false)
        }
        val light = sensors.getSensorList(Sensor.TYPE_LIGHT).firstOrNull()
        val prox = sensors.getSensorList(Sensor.TYPE_PROXIMITY).firstOrNull()
        return when {
            light != null && prox != null -> detected(
                id, category, label,
                "${sensorDisplay(light)} · ${sensorDisplay(prox)}", isLimited = false
            )
            light != null -> detected(id, category, label, sensorDisplay(light), isLimited = true)
            prox != null -> detected(id, category, label, sensorDisplay(prox), isLimited = true)
            else -> notDetected(id, category, label)
        }
    }

    private fun sensorDisplay(sensor: Sensor): String =
        listOf(sensor.vendor.orEmpty().trim(), sensor.name.orEmpty().trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifBlank { DASH }

    private fun fingerprintRow(): HardwareComponentEntry {
        val present = appContext.packageManager
            .hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        return if (present) {
            detected(
                "cmp_fingerprint", "Biometrics", "Fingerprint sensor",
                "Present", isLimited = true
            )
        } else {
            notDetected("cmp_fingerprint", "Biometrics", "Fingerprint sensor")
        }
    }

    private fun wifiRow(props: Map<String, String>): HardwareComponentEntry {
        val chip = HardwareProbe.firstPropValue(props, "wlan")
        return if (chip != null) {
            detected("cmp_wifi", "Wireless", "Wi-Fi chipset", chip, isLimited = true)
        } else {
            needsRoot("cmp_wifi", "Wireless", "Wi-Fi chipset")
        }
    }

    /** Generic getprop row: value when a prop returned text, NEEDS_ROOT otherwise. */
    private fun propRow(
        id: String,
        category: String,
        label: String,
        props: Map<String, String>,
        vararg needles: String
    ): HardwareComponentEntry {
        val value = HardwareProbe.firstPropValue(props, *needles)
        return if (value != null) {
            detected(id, category, label, value, isLimited = true)
        } else {
            needsRoot(id, category, label)
        }
    }

    private fun audioAmpRow(props: Map<String, String>): HardwareComponentEntry {
        val value = HardwareProbe.firstPropValue(props, "amp", "tfa", "smartpa")
        return if (value != null) {
            detected("cmp_audio_amp", "Audio", "Audio amplifier", value, isLimited = true)
        } else {
            needsRoot("cmp_audio_amp", "Audio", "Audio amplifier")
        }
    }

    private fun soundCardRow(): HardwareComponentEntry {
        val cards = HardwareProbe.readTextCapped("/proc/asound/cards")
            ?.let { HardwareProbe.parseAsoundCards(it) }.orEmpty()
        val first = cards.firstOrNull()
        return if (first != null) {
            detected("cmp_sound_card", "Audio", "Sound card", first, isLimited = true)
        } else {
            needsRoot("cmp_sound_card", "Audio", "Sound card")
        }
    }

    private fun ramRow(): HardwareComponentEntry {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val totalBytes = runCatching {
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            info.totalMem
        }.getOrDefault(0L)
        return if (totalBytes > 0L) {
            val variant = RealDeviceIdentityRepository.estimateStandardRamGb(totalBytes)
            detected(
                "cmp_ram", "Memory", "RAM capacity and type",
                "$variant GB · type not exposed", isLimited = true
            )
        } else {
            notDetected("cmp_ram", "Memory", "RAM capacity and type")
        }
    }

    private fun flashRow(props: Map<String, String>): HardwareComponentEntry {
        val totalBytes = runCatching {
            val stats = appContext.getSystemService(Context.STORAGE_STATS_SERVICE)
                as? StorageStatsManager
            stats?.getTotalBytes(StorageManager.UUID_DEFAULT) ?: 0L
        }.getOrDefault(0L)
        val type = storageType(props)
        return if (totalBytes > 0L) {
            val variant = RealDeviceIdentityRepository.estimateStandardRomGb(totalBytes)
            val value = if (type != null) "$variant GB $type" else "$variant GB · type not exposed"
            detected("cmp_flash", "Storage", "Flash storage type", value, isLimited = true)
        } else {
            notDetected("cmp_flash", "Storage", "Flash storage type")
        }
    }

    private fun storageType(props: Map<String, String>): String? {
        val combined = listOf(
            props["ro.boot.bootdevice"].orEmpty(),
            props["ro.boot.storage_type"].orEmpty()
        ).joinToString(" ").lowercase(Locale.US)
        return when {
            "ufs" in combined -> "UFS"
            "sdhci" in combined || "mmc" in combined -> "eMMC"
            else -> null
        }
    }

    private fun irRow(): HardwareComponentEntry {
        val hasIr = runCatching {
            val ir = appContext.getSystemService(Context.CONSUMER_IR_SERVICE)
                as? android.hardware.ConsumerIrManager
            ir?.hasIrEmitter() ?: false
        }.getOrDefault(false)
        return if (hasIr) {
            detected("cmp_ir_transceiver", "Auxiliary", "IR transceiver", "Present", isLimited = false)
        } else {
            notDetected("cmp_ir_transceiver", "Auxiliary", "IR transceiver")
        }
    }

    // ---- Components extras (W2.5 step 3) ----

    private fun buildComponentExtras(): List<HardwareComponentEntry> =
        listOf(cameraRow(), nfcRow(), batteryGaugeRow(), codecsRow(), audioOutputRow())

    private fun cameraRow(): HardwareComponentEntry {
        val count = runCatching {
            val cm = appContext.getSystemService(Context.CAMERA_SERVICE)
                as? android.hardware.camera2.CameraManager
            cm?.cameraIdList?.size ?: 0
        }.getOrDefault(0)
        return if (count > 0) {
            detected(
                "cmp_camera", "Camera", "Camera sensors",
                "$count cameras · sensor names not exposed", isLimited = true
            )
        } else {
            notDetected("cmp_camera", "Camera", "Camera sensors")
        }
    }

    private fun nfcRow(): HardwareComponentEntry {
        val pm = appContext.packageManager
        val hce = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        val nfc = pm.hasSystemFeature(PackageManager.FEATURE_NFC) ||
            runCatching {
                appContext.getSystemService(NfcManager::class.java)?.defaultAdapter != null
            }.getOrDefault(false)
        return if (nfc) {
            detected(
                "cmp_nfc", "Wireless", "NFC",
                if (hce) "Present · host card emulation" else "Present",
                isLimited = false
            )
        } else {
            notDetected("cmp_nfc", "Wireless", "NFC")
        }
    }

    private fun batteryGaugeRow(): HardwareComponentEntry {
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        // getLongProperty returns Long.MIN_VALUE when the property is
        // not supported / unknown — that is the "absent" signal.
        val chargeCounter = runCatching {
            bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                ?.takeIf { it != Long.MIN_VALUE }
        }.getOrNull()
        val currentNow = runCatching {
            bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                ?.takeIf { it != Long.MIN_VALUE }
        }.getOrNull()
        return when {
            chargeCounter != null -> detected(
                "cmp_battery_gauge", "Power", "Battery gauge",
                "Charge counter $chargeCounter µAh", isLimited = false
            )
            currentNow != null -> detected(
                "cmp_battery_gauge", "Power", "Battery gauge",
                "Current $currentNow µA", isLimited = false
            )
            else -> detected(
                "cmp_battery_gauge", "Power", "Battery gauge",
                "Present (properties not reported)", isLimited = true
            )
        }
    }

    private fun codecsRow(): HardwareComponentEntry {
        val (decoders, encoders) = runCatching {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            infos.count { !it.isEncoder } to infos.count { it.isEncoder }
        }.getOrDefault(0 to 0)
        return if (decoders + encoders > 0) {
            detected(
                "cmp_codecs", "Media", "Media codecs",
                "$decoders decoders · $encoders encoders", isLimited = false
            )
        } else {
            notDetected("cmp_codecs", "Media", "Media codecs")
        }
    }

    /**
     * AudioManager.getProperty reports the output pipeline config, not
     * the codec chip — the label says "Audio output", not "codec".
     */
    private fun audioOutputRow(): HardwareComponentEntry {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val rate = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.trim()
        val frames = am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.trim()
        return if (!rate.isNullOrEmpty()) {
            val value = if (!frames.isNullOrEmpty()) {
                "$rate Hz output · $frames-frame buffer"
            } else {
                "$rate Hz output"
            }
            detected("cmp_audio_output", "Audio", "Audio output", value, isLimited = true)
        } else {
            notDetected("cmp_audio_output", "Audio", "Audio output")
        }
    }

    // ---- hero fields ----

    private fun readResolution(): String {
        val bounds = runCatching {
            val wm = appContext.getSystemService(WindowManager::class.java)
            wm?.currentWindowMetrics?.bounds
        }.getOrNull()
        if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
            return "${bounds.width()} × ${bounds.height()}"
        }
        val metrics = appContext.resources.displayMetrics
        if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            return "${metrics.widthPixels} × ${metrics.heightPixels}"
        }
        return DASH
    }

    private fun readPlatformName(props: Map<String, String>): String {
        val socModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.orEmpty().trim() else ""
        val platform = props["ro.board.platform"].orEmpty().trim()
        return when {
            socModel.isNotEmpty() && platform.isNotEmpty() -> "$socModel ($platform)"
            socModel.isNotEmpty() -> socModel
            platform.isNotEmpty() -> platform
            else -> Build.HARDWARE.orEmpty().trim().ifBlank { DASH }
        }
    }

    private fun readAndroidVersion(): String {
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { DASH }
        val sdkInt = Build.VERSION.SDK_INT
        val codename = SystemSnapshotReader.dessertCodename(sdkInt, Build.VERSION.CODENAME.orEmpty())
        return "Android $release · API $sdkInt ($codename)"
    }

    private fun readKernelVersion(): String {
        val procVersion = HardwareProbe.readTextCapped("/proc/version")
            ?.removePrefix("Linux version ")
            ?.trim()
            ?: ""
        if (procVersion.isNotEmpty()) return procVersion
        return System.getProperty("os.version").orEmpty().trim().ifBlank { DASH }
    }

    // ---- unknown nodes, drivers, bus devices ----

    private fun readUnknownNodes(): List<String> {
        val nodes = mutableListOf<String>()
        HardwareProbe.listDirNames("/sys/bus/i2c/devices")?.forEach { name ->
            nodes += "/sys/bus/i2c/devices/$name"
        }
        HardwareProbe.listDirNames("/sys/class/input")?.forEach { input ->
            val name = HardwareProbe.readTextCapped("/sys/class/input/$input/name")
                ?.trim()?.takeIf { it.isNotEmpty() }
            if (name != null) nodes += name
        }
        return nodes
    }

    private fun readDrivers(): List<String> {
        val text = HardwareProbe.readTextCapped("/proc/modules") ?: return emptyList()
        return HardwareProbe.parseProcModules(text)
    }

    private fun readBusDevices(): List<BusDeviceEntry> {
        val devices = mutableListOf<BusDeviceEntry>()
        HardwareProbe.listDirNames("/sys/bus/i2c/devices")?.forEach { entry ->
            val parsed = HardwareProbe.parseI2cEntry(entry) ?: return@forEach
            val (bus, addr) = parsed
            val dir = "/sys/bus/i2c/devices/$entry"
            val name = HardwareProbe.readTextCapped("$dir/name")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: entry
            val driver = runCatching {
                File("$dir/driver").takeIf { it.exists() }?.canonicalFile?.name
            }.getOrNull().orEmpty().ifBlank { DASH }
            devices += BusDeviceEntry(
                id = "bus_i2c_$entry",
                busType = "I2C",
                name = name,
                driverName = driver,
                rawAddress = "i2c-$bus @ 0x$addr",
                maskedAddress = "i2c-$bus @ 0x••"
            )
        }
        HardwareProbe.listDirNames("/sys/bus/spi/devices")?.forEach { entry ->
            val dir = "/sys/bus/spi/devices/$entry"
            val name = HardwareProbe.readTextCapped("$dir/modalias")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: HardwareProbe.readTextCapped("$dir/name")?.trim()?.takeIf { it.isNotEmpty() }
                ?: entry
            val driver = runCatching {
                File("$dir/driver").takeIf { it.exists() }?.canonicalFile?.name
            }.getOrNull().orEmpty().ifBlank { DASH }
            devices += BusDeviceEntry(
                id = "bus_spi_$entry",
                busType = "SPI",
                name = name,
                driverName = driver,
                rawAddress = "$entry @ CS0",
                maskedAddress = "$entry @ ••••"
            )
        }
        return devices
    }

    // ---- row constructors ----

    private fun detected(
        id: String,
        category: String,
        label: String,
        value: String,
        isLimited: Boolean
    ) = HardwareComponentEntry(
        id = id, category = category, label = label,
        detectedValue = value, isDetected = true, isLimited = isLimited,
        state = HardwareDetectionState.DETECTED
    )

    private fun needsRoot(id: String, category: String, label: String) =
        HardwareComponentEntry(
            id = id, category = category, label = label,
            detectedValue = "", isDetected = false, isLimited = true,
            state = HardwareDetectionState.NEEDS_ROOT
        )

    private fun notDetected(id: String, category: String, label: String) =
        HardwareComponentEntry(
            id = id, category = category, label = label,
            detectedValue = "", isDetected = false, isLimited = false,
            state = HardwareDetectionState.NOT_DETECTED
        )

    companion object {
        const val DASH = "—"
        private const val CACHE_MS = 15_000L
    }
}
