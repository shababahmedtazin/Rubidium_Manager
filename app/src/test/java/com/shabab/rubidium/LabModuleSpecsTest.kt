package com.shabab.rubidium

import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.model.AudioOutputDeviceSpec
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraLensSpec
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuClusterTelemetry
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.GnssConstellationKind
import com.shabab.rubidium.data.model.GnssConstellationStat
import com.shabab.rubidium.data.model.GnssSatelliteReading
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.GpuTelemetry
import com.shabab.rubidium.data.model.HardwareComponentEntry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.InputDeviceEntry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.model.LabSensorVisualKind
import com.shabab.rubidium.data.model.MediaCodecSpec
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.SimSlotEntry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.SocTopologyCluster
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.ThermalZoneReading
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.data.real.BatteryReading
import com.shabab.rubidium.data.real.battery.history.ChargingSessionRecords
import com.shabab.rubidium.data.real.lab.DeviceInfoSpecs
import com.shabab.rubidium.data.real.lab.LabModuleSpecs
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W10.1b — real Lab module specs + Device info + charging sessions.
 *
 * Pure mappers only (no Android, no repository): every assertion is
 * about a value the mapper derived from a typed telemetry fixture —
 * a hero, a row, a sensitive flag, a "—" fallback. Nothing here
 * touches a reader, a flow or the container.
 */
class LabModuleSpecsTest {

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private fun core(index: Int, kind: CpuClusterKind, mhz: Int) =
        CpuCoreTelemetry(
            index = index, label = "cpu$index", cluster = kind, isOnline = true,
            currentMhz = mhz, minMhz = 500, maxMhz = mhz, loadPercent = 12f,
            activeGovernor = "schedutil", availableFrequenciesMhz = listOf(500, mhz),
            history60s = listOf(1.2f)
        )

    private fun socFixture() = SocTelemetry(
        availability = LabAvailability.Available,
        chipsetName = "Snapdragon 7 Gen 4",
        socCode = "SM7675 · Snapdragon 7 Gen 4",
        architecturePill = "ARMv9-A · 64-bit",
        totalCores = 8,
        maxFrequencyLabel = "2.63 GHz",
        processNode = "4 nm",
        abiSummary = "arm64-v8a",
        clusters = listOf(
            CpuClusterTelemetry(
                kind = CpuClusterKind.PRIME, title = "Prime", cacheLabel = "1 MB L2",
                availableGovernors = listOf("schedutil"), activeGovernor = "schedutil",
                cores = listOf(core(7, CpuClusterKind.PRIME, 2630))
            ),
            CpuClusterTelemetry(
                kind = CpuClusterKind.PERFORMANCE, title = "Performance", cacheLabel = "1 MB L2",
                availableGovernors = listOf("schedutil"), activeGovernor = "schedutil",
                cores = listOf(4, 5, 6).map { core(it, CpuClusterKind.PERFORMANCE, 2400) }
            ),
            CpuClusterTelemetry(
                kind = CpuClusterKind.EFFICIENCY, title = "Efficiency", cacheLabel = "512 KB L2",
                availableGovernors = listOf("schedutil"), activeGovernor = "schedutil",
                cores = listOf(0, 1, 2, 3).map { core(it, CpuClusterKind.EFFICIENCY, 1800) }
            )
        ),
        instructionSets = listOf("NEON", "AES", "SHA1", "SHA2"),
        bogomips = "52.00",
        cpuFamily = "ARMv9",
        hardwareString = "Qualcomm SM7675",
        gpu = GpuTelemetry(
            renderer = "Adreno 722", vendor = "Qualcomm", openGlEsVersion = "3.2",
            vulkanVersion = "1.3", vulkanFeatureFlags = listOf("robustBufferAccess"),
            currentFreqMhz = 600, maxFreqMhz = 900, loadPercent = 12f,
            freqAndLoadLimited = false, extensions = listOf("GL_EXT_1", "GL_EXT_2")
        ),
        cpuFlags = listOf("fp", "asimd", "aes"),
        abiList = listOf("arm64-v8a", "armeabi-v7a", "armeabi"),
        topologyClusters = listOf(
            SocTopologyCluster(CpuClusterKind.PRIME, "Prime", 1, "2.63 GHz", "1 MB"),
            SocTopologyCluster(CpuClusterKind.PERFORMANCE, "Performance", 3, "2.40 GHz", "1 MB"),
            SocTopologyCluster(CpuClusterKind.EFFICIENCY, "Efficiency", 4, "1.80 GHz", "512 KB")
        ),
        sharedL3Label = "4 MB",
        vendorName = "Qualcomm",
        modelCodename = "SM7675",
        clusterCount = 3,
        clusterSummaries = listOf("1 × 2.63 GHz", "3 × 2.40 GHz", "4 × 1.80 GHz"),
        microarchitecturePerCluster = "Cortex-A720 / Cortex-A520",
        cpuMode = "64-bit",
        machineArchitecture = "aarch64",
        foundryAndNode = "TSMC 4 nm",
        revisionPerCluster = "r1p0",
        clockSpeedRange = "0.50 – 2.63 GHz"
    )

    private fun systemFixture() = SystemModuleTelemetry(
        availability = LabAvailability.Available,
        heroTitle = "Android 16",
        oemSkin = "Stock Android",
        androidVersion = "16",
        apiLevel = "36",
        codename = "Baklava",
        securityPatch = "2026-02-05",
        playSystemUpdate = "2026-01-01",
        googlePlayServicesVersion = "25.09.32",
        javaVm = "ART 2.1.0",
        language = "en-US",
        kernelVersion = "6.6.0-android16",
        uptimeLabel = "14h 28m 42s (awake 13h 59m 11s · deep sleep 3%)",
        fingerprint = "rubidium/parrot/parrot:16/BP2A.260305.012/2603051942:user/release-keys",
        buildId = "BP2A.260305.012",
        incremental = "2603051942",
        buildTypeAndTags = "user · release-keys",
        buildDate = "2026-03-05",
        rootStatusLabel = "Not rooted",
        rootConfidenceLabel = "High confidence",
        bootloaderState = "Locked",
        selinuxMode = "Enforcing",
        trebleStatus = "Enabled",
        abUpdatesStatus = "A/B seamless updates",
        encryptionType = "File-based (FBE)",
        hardwareBoard = "parrot",
        hardwareString = "Qualcomm SM7675",
        productName = "parrot",
        deviceName = "Rubidium R4",
        detectionDetailsProps = emptyList()
    )

    private fun memoryFixture() = MemoryTelemetry(
        availability = LabAvailability.Available,
        totalGb = 8f, usedGb = 6f, cachedGb = 1f, freeGb = 1f, availableGb = 2f,
        buffersGb = 0.1f, sharedGb = 0.2f, usedHistory60s = listOf(6f),
        zramEnabled = false, zramSizeGb = 0f, zramUsedGb = 0f,
        zramAlgorithm = "—", zramRatio = "—",
        swapTotalGb = 0f, swapUsedGb = 0f,
        memoryClassMb = 256, largeMemoryClassMb = 512, isLowRamDevice = false,
        ramTypeAndSpeed = "—"
    )

    private fun thermalFixture() = ThermalTelemetry(
        availability = LabAvailability.Available,
        highestTempC = 41.2f, batteryTempC = 38f,
        severity = ThermalSeverityLevel.NONE,
        headroomFraction = 0.35f, headroomForecast = "No throttling expected",
        zonesUnreadable = false,
        zones = listOf(
            ThermalZoneReading(
                id = "cpu0", name = "CPU0", group = ThermalZoneGroup.CPU_SUBSYSTEM,
                tempC = 41.2f, limitC = 95f, history60s = listOf(41.2f), rawName = "cpu0-0"
            ),
            ThermalZoneReading(
                id = "batt", name = "Battery", group = ThermalZoneGroup.BATTERY,
                tempC = 38f, limitC = 45f, history60s = listOf(38f), rawName = "battery"
            )
        ),
        throttlingEvents = emptyList(),
        hottestZoneName = "CPU0", hottestZoneRawName = "cpu0-0"
    )

    private fun wifiFixture(connected: Boolean) = WifiTelemetry(
        availability = LabAvailability.Available,
        hasNearbyPermission = true,
        connectedSsid = if (connected) "HomeWiFi" else "—",
        bssid = if (connected) "AA:BB:CC:DD:EE:FF" else "—",
        ipAddress = if (connected) "192.168.1.5" else "—",
        ipv6Address = if (connected) "2001:db8::1" else "—",
        gateway = if (connected) "192.168.1.1" else "—",
        dnsServers = if (connected) "8.8.8.8" else "—",
        subnetMask = if (connected) "255.255.255.0" else "—",
        txLinkMbps = 0, rxLinkMbps = 0, maxLinkMbps = if (connected) 1200 else 0,
        frequencyMhz = if (connected) 5180 else 0, activeBand = "5 GHz",
        channel = if (connected) 36 else 0, channelWidth = "80 MHz",
        wifiStandard = "802.11ax",
        securityType = "WPA3", rssiDbm = if (connected) -55 else 0,
        qualityFraction = 0.8f,
        deviceMacNote = "Private address; Android hides the device MAC",
        deviceMacExplanation = "Android 10+ randomises the MAC per network.",
        capabilities = listOf("WPA3", "Wi-Fi Direct"),
        nearbyNetworks = emptyList()
    )

    private fun cellularFixture() = NetworkSimTelemetry(
        availability = LabAvailability.Available,
        networkType = "5G", supportedNetworkTypes = listOf("5G", "4G"),
        operatorName = "Grameenphone", isRoaming = false,
        signalDbm = -85, signalAsu = 20, bandAndArfcn = "n78 · 630000",
        cellId = "12345678", tacLac = "9012", pci = "123",
        dataState = "Connected", cellTowers = emptyList(),
        simSlots = listOf(
            SimSlotEntry(
                id = "sim0", slotLabel = "SIM 1", state = "Ready",
                carrier = "Grameenphone", mccMnc = "47001",
                iccid = "8994701000000000000", phoneNumber = "+8801712345678",
                isEsim = false
            )
        ),
        esimSupported = true, esimDetails = "eSIM supported · 1 slot",
        fallbackImei1 = "", fallbackImei2 = "",
        nfcSupported = true, nfcEnabled = true, nfcController = "NXP PN557",
        hceSupported = true, hceDetails = "HCE supported",
        secureElementLimited = "Limited to system apps",
        uwbSupported = false, uwbReason = "Not supported on this device",
        satelliteSupported = false, satelliteSupportedLabel = "Not supported",
        satelliteDetails = "No satellite modem on this device"
    )

    private fun gnssFixture(withFix: Boolean) = GnssTelemetry(
        availability = LabAvailability.Available,
        hasLocationPermission = true,
        fixState = if (withFix) "3D fix" else "No fix",
        satsInUse = if (withFix) 12 else 0, satsInView = 24,
        providerStatus = "GPS + Galileo",
        coordinatesMaskedPreview = "23.81° N, 90.41° E (±10 m)",
        accuracyMeters = 8f, altitudeMeters = 12f, speedMetersPerSec = 0f,
        mockLocationDetected = false,
        capabilities = listOf("GPS: L1, L5", "Galileo: E1, E5a"),
        constellations = listOf(
            GnssConstellationStat(GnssConstellationKind.GPS, 12, 24),
            GnssConstellationStat(GnssConstellationKind.GALILEO, 0, 8)
        ),
        satellites = listOf(
            GnssSatelliteReading(
                prn = "G05", constellation = GnssConstellationKind.GPS,
                azimuthDeg = 120f, elevationDeg = 45f, cn0DbHz = 38f,
                usedInFix = withFix, bandLabel = "L1"
            )
        ),
        hasFix = withFix
    )

    private fun sensorEntry(id: String, name: String, group: LabSensorGroup) =
        LabSensorEntry(
            id = id, name = name, group = group, shape = RubidiumShape.CLOVER_4,
            visualKind = LabSensorVisualKind.SCALAR_WAVE, unit = "m/s²",
            hasThreeAxes = true, x = 0f, y = 0f, z = 9.8f,
            liveSummary = "X 0.00 · Y 0.00 · Z 9.80 m/s²", history = emptyList(),
            vendor = "Qualcomm", sensorTypeString = "Accelerometer",
            powerMa = "0.5 mA", resolution = "0.01", maxRange = "39.2",
            minDelayUs = "5000", fifoSize = "3000 events (max) · 500 reserved",
            isWakeUp = false, isDynamic = false
        )

    private fun sensorsFixture(active: Int, total: Int) = SensorsModuleTelemetry(
        availability = LabAvailability.Available,
        hasActivityPermission = true, activeCount = active, totalCount = total,
        sensors = (1..total).map { sensorEntry("accel_$it", "Accelerometer $it", LabSensorGroup.MOTION) }
    )

    private fun screenFixture() = ScreenTelemetry(
        availability = LabAvailability.Available,
        currentRefreshHz = 120, resolutionPx = "1080 × 2400",
        densityLabel = "420 dpi", physicalSizeEstimated = "6.5 in",
        adaptiveVrrLabel = "LTPO 1–120 Hz",
        supportedModes = listOf("120 Hz", "60 Hz"),
        panelTypeEstimated = "AMOLED (estimated)",
        panelTypeExplanation = "Estimated from the panel-type lab check.",
        colorGamuts = listOf("DCI-P3"), activeGamut = "DCI-P3",
        hdrFormats = listOf("HDR10+"), hdrMaxLuminance = "1800 nits peak",
        hdrAverageLuminance = "—", hdrMinLuminance = "—",
        brightnessRange = "2–1800 nits", cutoutAndInsets = "Punch-hole",
        fontScaleLabel = "1.0×", advancedSpecs = emptyList()
    )

    private fun codecsFixture() = CodecsDrmTelemetry(
        availability = LabAvailability.Available,
        codecs = listOf(
            MediaCodecSpec(
                id = "c2.qti.avc.decoder", name = "OMX.qcom.video.decoder.avc",
                mimeType = "video/avc", isVideo = true, isEncoder = false,
                isHardware = true, isSecureSupported = true,
                maxResolutionOrRate = "3840 × 2160", bitrateRange = "—",
                frameRatesOrChannels = "60 fps", profilesAndLevels = listOf("High"),
                colorFormatsOrPcm = listOf("YUV420")
            )
        ),
        widevineVendor = "Google", widevineVersion = "16.0",
        widevineSecurityLevel = "L1", widevineSystemId = "12345678",
        widevineMaxHdcp = "HDCP 2.3", clearKeyVersion = "1.2",
        clearKeyStatus = "Supported", playReadyStatus = null,
        audioDevices = listOf(
            AudioOutputDeviceSpec(
                id = "spk", name = "Speaker", kindLabel = "Speaker",
                sampleRates = listOf("48000"), channels = "Stereo",
                lowLatency = true, proAudio = false, encodingSummary = "PCM 16-bit"
            )
        ),
        spatializerSupported = false, spatializerDetails = "Not supported",
        audioCapabilitiesSummary = "48 kHz output · 192 frames/buffer"
    )

    private fun batteryReadingFixture() = BatteryReading(
        levelPercent = 82, isCharging = true, status = 2, plugged = 1,
        tempC = 31.5f, voltageMv = 5000, technology = "Li-ion", health = 2,
        currentNowUa = 3_600_000, chargeCounterUah = 4_100_000,
        designCapacityMah = 5000, fullCapacityMah = 4800, cycleCount = 214
    )

    private fun bundle(
        system: SystemModuleTelemetry? = null,
        soc: SocTelemetry? = null,
        memory: MemoryTelemetry? = null,
        storage: StorageMountsTelemetry? = null,
        overview: HardwareOverviewTelemetry? = null,
        components: ComponentsTelemetry? = null,
        thermal: ThermalTelemetry? = null,
        screen: ScreenTelemetry? = null,
        camera: CameraTelemetry? = null,
        codecs: CodecsDrmTelemetry? = null,
        wifi: WifiTelemetry? = null,
        bluetooth: BluetoothTelemetry? = null,
        networkSim: NetworkSimTelemetry? = null,
        gnss: GnssTelemetry? = null,
        usb: UsbTelemetry? = null,
        sensors: SensorsModuleTelemetry? = null,
        input: InputModuleTelemetry? = null,
        imei: ImeiData = ImeiData(),
        serial: String = "—",
        security: LabModuleSpecs.SecurityModuleInputs? = null,
        sim: SimulatedAvailability = SimulatedAvailability.AVAILABLE,
        pinned: Set<String> = emptySet()
    ) = LabModuleSpecs.LabBundle(
        system = system, soc = soc, memory = memory, storage = storage,
        overview = overview, components = components, thermal = thermal,
        screen = screen, camera = camera, codecs = codecs, wifi = wifi,
        bluetooth = bluetooth, networkSim = networkSim, gnss = gnss,
        usb = usb, sensors = sensors, input = input, imei = imei,
        serial = serial, security = security, sim = sim, pinned = pinned
    )

    private fun allRows(spec: com.shabab.rubidium.data.model.LabModuleSpec) =
        spec.specGroups.flatMap { it.rows }

    private fun rowValue(spec: com.shabab.rubidium.data.model.LabModuleSpec, id: String) =
        allRows(spec).firstOrNull { it.id == id }?.value

    private fun metricValue(spec: com.shabab.rubidium.data.model.LabModuleSpec, id: String) =
        spec.summaryStats.firstOrNull { it.id == id }

    // ------------------------------------------------------------------
    // SoC / GPU
    // ------------------------------------------------------------------

    @Test
    fun socHeroIsCoreCountAndClockStatIsRealFrequency() {
        val spec = LabModuleSpecs.socSpec(bundle(soc = socFixture()))
        assertEquals("8 cores", spec.heroValue)
        assertEquals("Snapdragon 7 Gen 4 · ARMv9-A · 64-bit", spec.heroSubtitle)
        val clock = metricValue(spec, "soc_clock")
        assertNotNull(clock)
        assertEquals("2.63", clock!!.valueText)
        assertEquals("GHz", clock.unit)
        assertTrue(spec.capabilityChips.contains("NEON"))
        assertTrue(spec.capabilityChips.contains("AES"))
        assertEquals("1 × 2.63 GHz · 3 × 2.40 GHz · 4 × 1.80 GHz", rowValue(spec, "soc_clusters"))
    }

    @Test
    fun socMissingIsNotCollectedNeverInvented() {
        val spec = LabModuleSpecs.socSpec(bundle())
        assertEquals("—", spec.heroValue)
        assertEquals("Not collected", spec.heroSubtitle)
        assertTrue(spec.availability is LabAvailability.Limited)
        assertTrue(spec.specGroups.isEmpty())
    }

    @Test
    fun gpuHeroIsLiveLoadAndRendererRowIsReal() {
        val spec = LabModuleSpecs.gpuSpec(bundle(soc = socFixture()))
        assertEquals("12", spec.heroValue)
        assertEquals("%", spec.heroUnit)
        assertEquals("Adreno 722", rowValue(spec, "gpu_vendor"))
        assertEquals("1.3", rowValue(spec, "gpu_vulkan")?.substringBefore(" · "))
        assertEquals("900 MHz", spec.advancedSpecs.firstOrNull { it.id == "gpu_max" }?.value)
    }

    // ------------------------------------------------------------------
    // Memory / Storage / Thermal
    // ------------------------------------------------------------------

    @Test
    fun memoryHeroAndZramOff() {
        val spec = LabModuleSpecs.memorySpec(bundle(memory = memoryFixture()))
        assertEquals("6.0 / 8.0", spec.heroValue)
        assertEquals("GB used", spec.heroUnit)
        assertEquals("Off", rowValue(spec, "mem_zram_row"))
        assertEquals("8.00 GB", rowValue(spec, "mem_total"))
        assertEquals("6.00 GB (75%)", rowValue(spec, "mem_used_row"))
    }

    @Test
    fun storageFreeIsTotalMinusUsedAndSdAbsentIsUnsupported() {
        val storage = StorageMountsTelemetry(
            availability = LabAvailability.Available,
            internalUsedGb = 114f, internalTotalGb = 256f,
            internalAppsGb = 40f, internalMediaGb = 50f, internalSystemGb = 24f,
            sdCardPresent = false, sdCardLabel = "—", sdUsedGb = 0f, sdTotalGb = 0f,
            storageTypeLimitedLabel = "UFS", storageTypeExplanation = "From ro.boot props",
            activeSlot = "A", mounts = emptyList(), partitions = emptyList()
        )
        val spec = LabModuleSpecs.storageSpec(bundle(storage = storage))
        assertEquals("142", spec.heroValue)
        assertEquals("GB", spec.heroUnit)
        val sdRow = allRows(spec).first { it.id == "sto_sd" }
        assertEquals("No SD card", sdRow.value)
        assertTrue(sdRow.isUnsupportedRow)
        assertFalse(sdRow.isSensitive)
    }

    @Test
    fun thermalHeroHottestAndHeadroom() {
        val spec = LabModuleSpecs.thermalSpec(bundle(thermal = thermalFixture()))
        assertEquals("41.2", spec.heroValue)
        assertEquals("°C", spec.heroUnit)
        assertEquals("CPU0 · None", spec.heroSubtitle)
        assertEquals("41.2", metricValue(spec, "thm_skin")!!.valueText)
        assertEquals("0.35", metricValue(spec, "thm_head")!!.valueText)
        assertEquals("2 of 2 readable", rowValue(spec, "thm_zones"))
        assertTrue(spec.capabilityChips.contains("No throttling"))
    }

    // ------------------------------------------------------------------
    // Device identity / OS / DRM / Components / Security
    // ------------------------------------------------------------------

    @Test
    fun deviceIdImeiAndSerialAreSensitiveAndDashWhenEmpty() {
        val spec = LabModuleSpecs.deviceIdSpec(bundle(system = systemFixture(), soc = socFixture()))
        assertEquals("SM7675", spec.heroValue)
        val serial = allRows(spec).first { it.id == "dev_serial" }
        assertEquals("—", serial.value)
        assertTrue(serial.isSensitive)
        assertTrue(serial.isLimitedAffected)
        val imei1 = allRows(spec).first { it.id == "dev_imei1" }
        assertEquals("—", imei1.value)
        assertTrue(imei1.isSensitive)

        val withImei = LabModuleSpecs.deviceIdSpec(
            bundle(system = systemFixture(), imei = ImeiData("490154203237518", ""), serial = "R5CX1234ABC")
        )
        assertEquals("490154203237518", rowValue(withImei, "dev_imei1"))
        assertEquals("R5CX1234ABC", rowValue(withImei, "dev_serial"))
        assertFalse(allRows(withImei).first { it.id == "dev_serial" }.isLimitedAffected)
    }

    @Test
    fun osBuildHeroIsAndroidVersionAndPatchRowIsReal() {
        val spec = LabModuleSpecs.osBuildSpec(bundle(system = systemFixture()))
        assertEquals("Android 16", spec.heroValue)
        assertEquals("2026-02-05", rowValue(spec, "os_patch"))
        assertEquals("6.6.0-android16", rowValue(spec, "os_kver"))
        assertEquals("36", metricValue(spec, "os_api")!!.valueText)
    }

    @Test
    fun drmWidevineSystemIdIsSensitiveAdvancedRow() {
        val spec = LabModuleSpecs.drmSpec(bundle(codecs = codecsFixture()))
        assertEquals("L1", spec.heroValue)
        assertEquals("Widevine", spec.heroUnit)
        val sysId = spec.advancedSpecs.firstOrNull { it.id == "drm_sysid" }
        assertNotNull(sysId)
        assertEquals("12345678", sysId!!.value)
        assertTrue(sysId.isSensitive)
        assertEquals("L1 (Hardware TEE)", rowValue(spec, "drm_wv_sec"))
        val codecRow = allRows(spec).first { it.id == "cod_c2.qti.avc.decoder" }
        assertEquals("H.264 AVC decoder", codecRow.label)
        assertEquals("OMX.qcom.video.decoder.avc · 3840 × 2160", codecRow.value)
    }

    @Test
    fun componentsNeedsRootRowIsLimitedNotDetected() {
        val comp = ComponentsTelemetry(
            availability = LabAvailability.Available,
            detectedCount = 10, totalCount = 14, rootExplanation = "Needs root for /sys",
            components = listOf(
                HardwareComponentEntry(
                    id = "comp_accel", category = "Sensors", label = "Accelerometer",
                    detectedValue = "Detected", isDetected = true,
                    state = HardwareDetectionState.DETECTED
                ),
                HardwareComponentEntry(
                    id = "comp_i2c", category = "Bus", label = "I2C bus",
                    detectedValue = "", isDetected = false,
                    state = HardwareDetectionState.NEEDS_ROOT
                ),
                HardwareComponentEntry(
                    id = "comp_nfc", category = "Radio", label = "NFC chip",
                    detectedValue = "", isDetected = false,
                    state = HardwareDetectionState.NOT_DETECTED
                )
            ),
            drivers = listOf("qcom,pmic"), busDevices = emptyList()
        )
        val spec = LabModuleSpecs.componentsSpec(bundle(components = comp))
        assertEquals("Detected 10 of 14", spec.heroValue)
        val root = allRows(spec).first { it.id == "comp_i2c" }
        assertEquals("Needs root", root.value)
        assertTrue(root.isLimitedAffected)
        val missing = allRows(spec).first { it.id == "comp_nfc" }
        assertEquals("Not detected", missing.value)
        assertTrue(missing.isUnsupportedRow)
    }

    @Test
    fun securityStrongBoxHeroAndPatchAge() {
        val inputs = LabModuleSpecs.SecurityModuleInputs(
            strongBoxSupported = true, fingerprintSupported = true,
            biometricClass = "Class 3 (Strong)", patchAgeDays = 12
        )
        val spec = LabModuleSpecs.securitySpec(bundle(system = systemFixture(), security = inputs))
        assertEquals("StrongBox", spec.heroValue)
        assertEquals("2026-02-05 · 12 days ago", rowValue(spec, "sec_patch"))
        assertEquals("StrongBox secure element", rowValue(spec, "sec_tee"))
        assertEquals("Class 3 (Strong)", rowValue(spec, "sec_bio"))
        assertEquals("12", metricValue(spec, "sec_patch_age")!!.valueText)
    }

    @Test
    fun securityWithoutInputsShowsDashLimited() {
        val spec = LabModuleSpecs.securitySpec(bundle(system = systemFixture()))
        assertEquals("Locked", spec.heroValue)
        assertEquals("—", rowValue(spec, "sec_sb"))
        assertTrue(allRows(spec).first { it.id == "sec_sb" }.isLimitedAffected)
    }

    // ------------------------------------------------------------------
    // Camera / Wi-Fi / Cellular / Bluetooth / GNSS / Display
    // ------------------------------------------------------------------

    @Test
    fun cameraHeroIsLogicalCountAndLensGroupsAreReal() {
        val lens = CameraLensSpec(
            id = "0", chipLabel = "ID 0 · Back main", camera2Id = "0",
            summaryResolutionMp = "50.3 MP", summaryAperture = "f/1.8",
            summaryFocalLength = "24 mm", sensorResolution = "8192 × 6144",
            pixelSize = "1.0 µm", sensorSize = "1/1.56 in", cropFactor = "2.9×",
            focalLengthsWith35mmEq = "24 mm (35 mm eq.)", apertures = "f/1.8",
            minFocusDistance = "10 cm", stabilizationOisEis = "OIS + EIS",
            afModes = "Continuous", flashModes = "Single",
            hasTorchHardware = true, isoRange = "50–6400",
            exposureTimeRange = "1/8000–30 s", rawSupport = "RAW",
            faceDetectionModes = "Simple", supportedImageFormatsAndSizes = "JPEG 8192 × 6144",
            videoResolutionsAndFps = "4K @ 30 fps", hdrModes = "HDR10",
            supportLevel = com.shabab.rubidium.data.model.Camera2SupportLevel.FULL,
            multiCameraInfo = "Logical multi-camera"
        )
        val cam = CameraTelemetry(
            availability = LabAvailability.Available,
            logicalCameraCount = 3,
            headlineSummary = "3 physical cameras · 3 logical Camera2 IDs (0, 1, 2)",
            lenses = listOf(lens),
            supportedSensors = listOf("IMX882", "IMX355")
        )
        val spec = LabModuleSpecs.cameraSpec(bundle(camera = cam))
        assertEquals("3", spec.heroValue)
        assertEquals("cameras", spec.heroUnit)
        assertEquals("50.3", metricValue(spec, "cam_res_mp")!!.valueText)
        assertTrue(spec.capabilityChips.contains("RAW DNG"))
        assertTrue(spec.capabilityChips.contains("OIS"))
        assertEquals("8192 × 6144", rowValue(spec, "cam_res"))
    }

    @Test
    fun wifiConnectedHeroIsMaxLinkAndSensitiveRowsFlagged() {
        val spec = LabModuleSpecs.wifiSpec(bundle(wifi = wifiFixture(true)))
        assertEquals("1200", spec.heroValue)
        assertEquals("Mbps", spec.heroUnit)
        assertEquals("Wi-Fi 6E · 5 GHz · RSSI -55 dBm", spec.heroSubtitle)
        for (id in listOf("wifi_ssid", "wifi_bssid", "wifi_ip", "wifi_ip6", "wifi_gw", "wifi_dns", "wifi_mac")) {
            assertTrue(allRows(spec).first { it.id == id }.isSensitive)
        }
        assertEquals("HomeWiFi", rowValue(spec, "wifi_ssid"))
        assertEquals("192.168.1.5", rowValue(spec, "wifi_ip"))
    }

    @Test
    fun wifiDisconnectedHeroIsDashNotZeroSpeed() {
        // txLinkMbps is 0 in the fixture on purpose: a live connection
        // can also report 0, so the mapper must not use it as the test.
        val spec = LabModuleSpecs.wifiSpec(bundle(wifi = wifiFixture(false)))
        assertEquals("—", spec.heroValue)
        assertNull(spec.heroUnit)
        assertEquals("Not connected", spec.heroSubtitle)
    }

    @Test
    fun cellularSensitiveRowsAndImeiFromStore() {
        val spec = LabModuleSpecs.cellularSpec(
            bundle(networkSim = cellularFixture(), imei = ImeiData("490154203237518", "490154203237526"))
        )
        assertEquals("-85", spec.heroValue)
        assertEquals("dBm", spec.heroUnit)
        for (id in listOf("cell_id", "cell_tac", "cell_pci")) {
            assertTrue(allRows(spec).first { it.id == id }.isSensitive)
        }
        assertEquals("12345678", rowValue(spec, "cell_id"))
        assertEquals("8994701000000000000", rowValue(spec, "cell_iccid_sim0"))
        assertEquals("+8801712345678", rowValue(spec, "cell_phone_sim0"))
        assertEquals("490154203237518", rowValue(spec, "cell_imei1"))
        assertEquals("490154203237526", rowValue(spec, "cell_imei2"))
        // UWB row is honest about absence.
        assertTrue(allRows(spec).first { it.id == "cell_uwb" }.isUnsupportedRow)
    }

    @Test
    fun bluetoothVersionNotReportedHeroIsJustOn() {
        val bt = BluetoothTelemetry(
            availability = LabAvailability.Available,
            hasScanPermission = true, adapterState = "On",
            btVersion = "Not reported", adapterName = "Rubidium R4",
            adapterAddressNote = "Private address; Android hides the BT MAC",
            adapterAddressExplanation = "Android 6+ hides the adapter address.",
            leSupport = "Supported", le2mPhy = "Supported", codedPhy = "Supported",
            extendedAdvertising = "Supported", leAudioSupport = "Not supported",
            supportedProfiles = listOf("A2DP", "HFP"),
            connectedDevices = emptyList(), pairedDevices = emptyList()
        )
        val spec = LabModuleSpecs.bluetoothSpec(bundle(bluetooth = bt))
        assertEquals("On", spec.heroValue)
        assertEquals("—", metricValue(spec, "bt_ver")!!.valueText)
    }

    @Test
    fun gnssNoFixHeroAndCoordinatesAreSensitive() {
        val spec = LabModuleSpecs.gnssSpec(bundle(gnss = gnssFixture(false)))
        assertEquals("0 / 24", spec.heroValue)
        assertEquals("sats", spec.heroUnit)
        assertEquals("No fix · 24 in view", spec.heroSubtitle)
        val coords = allRows(spec).first { it.id == "gnss_coords" }
        assertEquals("23.81° N, 90.41° E (±10 m)", coords.value)
        assertTrue(coords.isSensitive)
        assertEquals("L1, L5", rowValue(spec, "gnss_cap_0"))
    }

    @Test
    fun gnssWithFixShowsBandsAndAccuracy() {
        val spec = LabModuleSpecs.gnssSpec(bundle(gnss = gnssFixture(true)))
        assertEquals("12 / 24", spec.heroValue)
        assertEquals("L1", rowValue(spec, "gnss_dual"))
        assertEquals("8.0 m", rowValue(spec, "gnss_acc"))
    }

    @Test
    fun displayHeroIsRefreshAndEstimatedPanelIsLimited() {
        val spec = LabModuleSpecs.displaySpec(bundle(screen = screenFixture()))
        assertEquals("120", spec.heroValue)
        assertEquals("Hz", spec.heroUnit)
        val panel = allRows(spec).first { it.id == "disp_panel_type" }
        assertEquals("AMOLED (estimated)", panel.value)
        assertTrue(panel.isLimitedAffected)
        assertEquals("1800", metricValue(spec, "disp_nit")!!.valueText)
    }

    // ------------------------------------------------------------------
    // Sensors / Input / Tests / Audio / USB
    // ------------------------------------------------------------------

    @Test
    fun sensorsHeroFallsBackToTotalBeforeAnyListen() {
        val spec = LabModuleSpecs.sensorsSpec(bundle(sensors = sensorsFixture(0, 12)))
        assertEquals("12", spec.heroValue)
        assertEquals("sensors", spec.heroUnit)
        assertTrue(spec.heroSubtitle.contains("Open for live values"))
        assertEquals("0", metricValue(spec, "sen_cnt")!!.valueText)
    }

    @Test
    fun sensorsHeroIsLiveActiveCountOnceListening() {
        val spec = LabModuleSpecs.sensorsSpec(bundle(sensors = sensorsFixture(5, 12)))
        assertEquals("5", spec.heroValue)
        assertEquals("active", spec.heroUnit)
        assertFalse(spec.heroSubtitle.contains("Open for live values"))
    }

    @Test
    fun inputHeroIsDeviceCountAndLatencyIsLimited() {
        val input = InputModuleTelemetry(
            availability = LabAvailability.Available,
            maxSupportedPointers = null,
            touchLatencyValue = "—",
            touchLatencyInfoTitle = "Input-to-app delay (estimate)",
            touchLatencyInfoBody = "Measures dispatch delay inside the app.",
            devices = listOf(
                InputDeviceEntry(
                    id = "touch0", name = "Touchscreen", vendorIdHex = "0x0000",
                    productIdHex = "0x0000", sources = listOf("touchscreen"),
                    isExternal = false, statusLabel = "Active", touchDimensions = "1080 × 2400"
                ),
                InputDeviceEntry(
                    id = "kbd0", name = "USB Keyboard", vendorIdHex = "0x046D",
                    productIdHex = "0xC31C", sources = listOf("keyboard"),
                    isExternal = true, statusLabel = "Active"
                )
            ),
            externalPeripheralSummary = "1 external connected (estimated)",
            externalPeripheralCount = 1,
            hapticsActuator = "LRA", hapticsAmplitudeControl = "Supported",
            hapticsPrimitives = listOf("Click"), hapticsEnvelopeSupport = "Supported"
        )
        val spec = LabModuleSpecs.inputSpec(bundle(input = input))
        assertEquals("2", spec.heroValue)
        assertEquals("devices", spec.heroUnit)
        assertEquals("Touchscreen · 1080 × 2400", rowValue(spec, "inp_scan"))
        assertTrue(allRows(spec).first { it.id == "inp_latency" }.isLimitedAffected)
    }

    @Test
    fun testsStaticRowsComeFromRealCatalogWithoutSnapshot() {
        val spec = LabModuleSpecs.testsSpec(bundle())
        val defined = HardwareTestCatalog.definitions.size
        assertTrue(defined > 0)
        assertEquals("$defined", spec.heroValue)
        assertEquals("checks", spec.heroUnit)
        // Every group with definitions renders its items as "Not run".
        val screenGroup = spec.specGroups.firstOrNull { it.title == "Screen" }
        assertNotNull(screenGroup)
        assertTrue(screenGroup!!.rows.isNotEmpty())
        assertTrue(screenGroup.rows.all { it.value == "Not run" })
    }

    @Test
    fun audioSampleRateAndFramesParsedFromCapabilitiesSummary() {
        val spec = LabModuleSpecs.audioSpec(bundle(codecs = codecsFixture()))
        assertEquals("48", spec.heroValue)
        assertEquals("kHz", spec.heroUnit)
        assertEquals("48", metricValue(spec, "aud_rate")!!.valueText)
        val frames = spec.advancedSpecs.firstOrNull { it.id == "aud_frames" }
        assertNotNull(frames)
        assertEquals("192 frames @ 48 kHz", frames!!.value)
        assertTrue(spec.capabilityChips.contains("Low Latency"))
    }

    @Test
    fun usbDisconnectedHeroAndNoSpeedClaim() {
        val usb = UsbTelemetry(
            availability = LabAvailability.Available,
            activeMode = UsbPortMode.CHARGING, connectedState = "Disconnected",
            role = "Device", usbVersionLimited = "Not available to apps",
            otgHostSupported = true, chargingVolts = 0f, chargingAmps = 0f,
            chargingProtocol = "—", peripherals = emptyList()
        )
        val spec = LabModuleSpecs.hapticsUsbSpec(bundle(usb = usb))
        assertEquals("Not connected", spec.heroValue)
        assertEquals("Not available to apps", rowValue(spec, "usb_spec"))
        assertTrue(allRows(spec).first { it.id == "usb_spec" }.isLimitedAffected)
        assertFalse(allRows(spec).any { it.value.contains("Gbps") })
    }

    // ------------------------------------------------------------------
    // Availability simulation / buildAll / buildOne
    // ------------------------------------------------------------------

    @Test
    fun simulateLimitedPatchesShortSummary() {
        val spec = LabModuleSpecs.wifiSpec(bundle(wifi = wifiFixture(true), sim = SimulatedAvailability.LIMITED))
        assertTrue(spec.availability is LabAvailability.Limited)
        assertTrue(spec.shortSummary.startsWith("Limited · "))
    }

    @Test
    fun simulateUnsupportedPatchesShortSummary() {
        val spec = LabModuleSpecs.wifiSpec(bundle(wifi = wifiFixture(true), sim = SimulatedAvailability.UNSUPPORTED))
        assertTrue(spec.availability is LabAvailability.Unsupported)
        assertEquals("Not on this device", spec.shortSummary)
    }

    @Test
    fun buildAllReturns23InCatalogOrderUniqueIds() {
        val all = LabModuleSpecs.buildAll(bundle())
        assertEquals(23, all.size)
        assertEquals(LabModuleSpecs.MODULE_IDS, all.map { it.id })
        assertEquals(23, all.map { it.id }.toSet().size)
        assertEquals("overview", all.first().id)
        assertEquals("haptics_usb", all.last().id)
        // With no telemetry every module except the static tests
        // catalog is a "Not collected" placeholder.
        assertTrue(all.filter { it.id != "tests" }.all { it.heroValue == "—" })
        assertEquals("${HardwareTestCatalog.definitions.size}", all.first { it.id == "tests" }.heroValue)
    }

    @Test
    fun buildOneUnknownReturnsNullAndUsbAliasIsNotAnId() {
        assertNull(LabModuleSpecs.buildOne("not_a_module", bundle()))
        assertNull(LabModuleSpecs.buildOne("usb", bundle()))
        assertNotNull(LabModuleSpecs.buildOne("haptics_usb", bundle()))
    }

    @Test
    fun pinnedModuleKeepsPinnedFlag() {
        val spec = LabModuleSpecs.buildOne("soc", bundle(soc = socFixture(), pinned = setOf("soc")))
        assertNotNull(spec)
        assertTrue(spec!!.isPinned)
        val other = LabModuleSpecs.buildOne("gpu", bundle(soc = socFixture(), pinned = setOf("soc")))
        assertFalse(other!!.isPinned)
    }

    @Test
    fun formatHelpers() {
        assertEquals("2.63" to "GHz", LabModuleSpecs.splitValueUnit("2.63 GHz"))
        assertEquals("—" to "", LabModuleSpecs.splitValueUnit("—"))
        assertEquals(48, LabModuleSpecs.parseOutputSampleRateKhz("48 kHz output · 192 frames/buffer"))
        assertEquals(192, LabModuleSpecs.parseFramesPerBuffer("48 kHz output · 192 frames/buffer"))
        assertNull(LabModuleSpecs.parseOutputSampleRateKhz("—"))
        assertEquals("14h 28m 42s", LabModuleSpecs.shortUptime("14h 28m 42s (awake 13h 59m 11s · deep sleep 3%)"))
    }

    @Test
    fun governorMappingFallsBackToSchedutil() {
        assertEquals(CpuGovernor.SCHEDUTIL, LabModuleSpecs.mapGovernorName("schedutil"))
        assertEquals(CpuGovernor.SCHEDUTIL, LabModuleSpecs.mapGovernorName("walt"))
        assertEquals(CpuGovernor.SCHEDUTIL, LabModuleSpecs.mapGovernorName("sched_pixel"))
        assertEquals(CpuGovernor.PERFORMANCE, LabModuleSpecs.mapGovernorName("performance"))
        assertEquals(CpuGovernor.POWERSAVE, LabModuleSpecs.mapGovernorName("powersave"))
        assertEquals("PRIME", LabModuleSpecs.clusterShortLabel(CpuClusterKind.PRIME))
        assertEquals("PERF", LabModuleSpecs.clusterShortLabel(CpuClusterKind.PERFORMANCE))
        assertEquals("EFF", LabModuleSpecs.clusterShortLabel(CpuClusterKind.EFFICIENCY))
    }

    // ------------------------------------------------------------------
    // Charging sessions (W9.1 Room engine -> Battery module)
    // ------------------------------------------------------------------

    private fun session(id: Long, startTs: Long, endTs: Long?, startFrac: Float, endFrac: Float?, avgW: Float?) =
        BatterySessionEntity(
            id = id, kind = "CHARGE", startTs = startTs, endTs = endTs,
            startLevelFrac = startFrac, endLevelFrac = endFrac,
            avgPowerWatts = avgW, chartPointsJson = "[]"
        )

    private fun sample(ts: Long, voltageMv: Int, currentMa: Int?) =
        BatterySampleEntity(
            timestampEpochMs = ts, levelPercent = 60, isCharging = true,
            tempC = 31f, voltageMv = voltageMv, currentMa = currentMa,
            screenOn = false
        )

    @Test
    fun chargingSessionTodayPeakFromSamples() {
        // 2026-12-06 08:10–08:42 local wall clock in the test's own zone.
        val start = 1_795_000_000_000L // a fixed instant; labels use the same clock
        val end = start + 32 * 60_000L
        val samples = listOf(
            sample(start + 60_000L, 5000, 2000), // 10 W
            sample(start + 120_000L, 5000, 3000), // 15 W — the peak
            sample(end + 60_000L, 5000, 9000) // outside the window: must not count
        )
        val record = ChargingSessionRecords.toRecord(
            session(7, start, end, 0.54f, 0.82f, 18.4f), samples, end
        )
        assertEquals("chg_7", record.id)
        assertEquals("Today", record.dateLabel)
        assertEquals("54% -> 82%", record.rangeLabel)
        assertEquals(15f, record.peakWatts, 0.01f)
        assertEquals("32m", record.durationLabel)
        assertTrue(record.windowLabel.contains("–"))
    }

    @Test
    fun chargingSessionAvgFallbackWhenNoSamplesInWindow() {
        val start = 1_795_000_000_000L
        val end = start + 65 * 60_000L
        val record = ChargingSessionRecords.toRecord(
            session(8, start, end, 0.20f, 0.61f, 9.5f), emptyList(), end
        )
        assertEquals(9.5f, record.peakWatts, 0.01f)
        assertEquals("1h 5m", record.durationLabel)
        assertEquals("20% -> 61%", record.rangeLabel)
    }

    @Test
    fun chargingSessionDateLabelsYesterdayAndOlder() {
        val now = 1_795_000_000_000L
        val yesterday = now - 24 * 60 * 60_000L
        val older = now - 5 * 24 * 60 * 60_000L
        assertEquals("Yesterday", ChargingSessionRecords.dateLabel(yesterday, now))
        val label = ChargingSessionRecords.dateLabel(older, now)
        assertFalse(label == "Today" || label == "Yesterday")
        assertTrue(label.contains(" "))
    }

    @Test
    fun chargingSessionZeroPeakWhenNoCurrentAnywhere() {
        val start = 1_795_000_000_000L
        val record = ChargingSessionRecords.toRecord(
            session(9, start, start + 10 * 60_000L, 0.5f, 0.6f, null),
            listOf(sample(start + 60_000L, 5000, null)), start + 10 * 60_000L
        )
        assertEquals(0f, record.peakWatts, 0.01f)
    }

    // ------------------------------------------------------------------
    // Device info + hub summary
    // ------------------------------------------------------------------

    @Test
    fun deviceInfoCoresComeFromRealSocNotInventedClusters() {
        val inputs = DeviceInfoSpecs.DeviceInfoInputs(
            soc = socFixture(), system = systemFixture(), memory = memoryFixture(),
            storage = null, screen = screenFixture(), battery = batteryReadingFixture(),
            wifi = wifiFixture(true), telephony = cellularFixture(), bluetooth = null
        )
        val snapshot = DeviceInfoSpecs.buildDeviceInfo(inputs)
        assertEquals("Snapdragon 7 Gen 4", snapshot.socName)
        assertEquals("Snapdragon 7 Gen 4 · 8-core ARMv9-A · 64-bit · 4 nm", snapshot.socSubtitle)
        assertEquals(8, snapshot.cpuCores.size)
        assertEquals("PRIME", snapshot.cpuCores[7].cluster)
        assertEquals(2630, snapshot.cpuCores[7].maxMhz)
        assertEquals("PERF", snapshot.cpuCores[4].cluster)
        assertEquals("EFF", snapshot.cpuCores[0].cluster)
        assertEquals(CpuGovernor.SCHEDUTIL, snapshot.governor)
        val cpuTab = snapshot.specsByTab[com.shabab.rubidium.data.model.DeviceInfoTab.CPU]!!
        assertEquals(
            "1 × 2.63 GHz + 3 × 2.40 GHz + 4 × 1.80 GHz",
            cpuTab.first { it.id == "cpu_clusters" }.value
        )
        val memTab = snapshot.specsByTab[com.shabab.rubidium.data.model.DeviceInfoTab.MEMORY]!!
        assertEquals("8.00 GB (8192 MB)", memTab.first { it.id == "mem_ram" }.value)
        assertEquals("Off", memTab.first { it.id == "mem_zram" }.value)
        val batTab = snapshot.specsByTab[com.shabab.rubidium.data.model.DeviceInfoTab.BATTERY]!!
        assertEquals("5,000 mAh", batTab.first { it.id == "bat_cap" }.value)
        assertEquals("4,800 mAh (96% Health)", batTab.first { it.id == "bat_est" }.value)
        assertEquals("18.0 W", batTab.first { it.id == "bat_chg" }.value)
        val netTab = snapshot.specsByTab[com.shabab.rubidium.data.model.DeviceInfoTab.NETWORK]!!
        assertEquals("802.11ax · 5 GHz", netTab.first { it.id == "net_wifi" }.value)
        assertEquals("1200 Mbps (5 GHz)", netTab.first { it.id == "net_link" }.value)
        assertEquals("5G · Grameenphone", netTab.first { it.id == "net_cell" }.value)
        // Machine architecture lives on the SoC telemetry, not System.
        val kerTab = snapshot.specsByTab[com.shabab.rubidium.data.model.DeviceInfoTab.KERNEL]!!
        assertEquals("aarch64", kerTab.first { it.id == "ker_arch" }.value)
    }

    @Test
    fun hubSummaryHeadlinesAreRealValues() {
        val inputs = DeviceInfoSpecs.HubSummaryInputs(
            soc = socFixture(), battery = batteryReadingFixture(),
            sensorCount = 12, screen = screenFixture(),
            thermalHighestTempC = 41.2f, thermalSeverityLabel = "None"
        )
        val summary = DeviceInfoSpecs.buildLabHubSummary(inputs)
        assertEquals("Snapdragon 7 Gen 4 · 4 nm", summary.socHeadline)
        assertEquals("82% · 18.0 W", summary.batteryHeadline)
        assertEquals("12 sensors", summary.sensorsHeadline)
        assertEquals("120 Hz", summary.displayHeadline)
        assertEquals("41.2°C · None", summary.thermalHeadline)
    }

    @Test
    fun hubSummaryNullsAreDashNotSeeds() {
        val inputs = DeviceInfoSpecs.HubSummaryInputs(
            soc = null, battery = null, sensorCount = 0, screen = null,
            thermalHighestTempC = null, thermalSeverityLabel = null
        )
        val summary = DeviceInfoSpecs.buildLabHubSummary(inputs)
        assertEquals("—", summary.socHeadline)
        assertEquals("—", summary.batteryHeadline)
        assertEquals("0 sensors", summary.sensorsHeadline)
        assertEquals("—", summary.displayHeadline)
        assertEquals("—", summary.thermalHeadline)
    }

    @Test
    fun hubSummaryDischargingBatteryHasNoWatts() {
        val discharging = batteryReadingFixture().copy(isCharging = false, currentNowUa = -800_000)
        val inputs = DeviceInfoSpecs.HubSummaryInputs(
            soc = socFixture(), battery = discharging,
            sensorCount = 12, screen = screenFixture(),
            thermalHighestTempC = null, thermalSeverityLabel = null
        )
        assertEquals("82% · Discharging", DeviceInfoSpecs.buildLabHubSummary(inputs).batteryHeadline)
    }
}
