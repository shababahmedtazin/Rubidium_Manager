package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.BluetoothDeviceEntry
import com.shabab.rubidium.data.model.BluetoothDeviceIconKind
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CellTowerEntry
import com.shabab.rubidium.data.model.GnssConstellationKind
import com.shabab.rubidium.data.model.GnssConstellationStat
import com.shabab.rubidium.data.model.GnssSatelliteReading
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.SimSlotEntry
import com.shabab.rubidium.data.model.UsbPeripheralEntry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiNetworkEntry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.data.real.connectivity.GnssMath
import kotlin.math.roundToInt
import kotlin.math.sin

internal object FakeLabConnectivityTelemetryCatalog {

    fun buildWifi(
        tick: Long,
        availability: LabAvailability,
        hasNearbyPermission: Boolean,
        scanNonce: Int
    ): WifiTelemetry {
        val wave = sin((tick + scanNonce) * 0.5f).toFloat()
        val rssi = (-54 + (wave * 4f).roundToInt()).coerceIn(-78, -42)
        val txMbps = (1201 + (wave * 60f).roundToInt()).coerceIn(860, 1440)
        val rxMbps = (960 + (wave * 45f).roundToInt()).coerceIn(720, 1201)
        val quality = ((rssi + 100f) / 60f).coerceIn(0.15f, 1f)

        val nearby = listOf(
            WifiNetworkEntry("wifi_n1", "StudioLab-6E", "D8:47:32:91:C4:02", rssi, 37, 6135, "6 GHz", "WPA3-Personal", isConnected = true),
            WifiNetworkEntry("wifi_n2", "StudioLab-5G", "D8:47:32:91:C4:01", -61 + scanNonce % 3, 149, 5745, "5 GHz", "WPA3-Personal"),
            WifiNetworkEntry("wifi_n3", "BenchMesh_Backhaul", "A4:2B:8C:11:4E:90", -68 - (scanNonce % 2), 36, 5180, "5 GHz", "WPA2/WPA3"),
            WifiNetworkEntry("wifi_n4", "Lab_IoT_Sensors", "60:38:E0:74:12:AA", -64 + (scanNonce % 4), 6, 2437, "2.4 GHz", "WPA2-Personal"),
            WifiNetworkEntry("wifi_n5", "Guest-Open-OWE", "B2:9F:44:08:77:1E", -73, 11, 2462, "2.4 GHz", "OWE"),
            WifiNetworkEntry("wifi_n6", "FiberGateway_52", "1C:3B:F3:8A:D0:55", -79, 44, 5220, "5 GHz", "WPA2-Personal"),
            WifiNetworkEntry("wifi_n7", "AcousticLab-6GHz", "E4:5F:01:2C:98:3D", -71, 69, 6295, "6 GHz", "WPA3-Personal"),
            WifiNetworkEntry("wifi_n8", "OfficeNet-2G", "74:DA:38:51:F0:19", -82, 1, 2412, "2.4 GHz", "WPA2-Enterprise")
        )

        return WifiTelemetry(
            availability = availability,
            hasNearbyPermission = hasNearbyPermission && availability !is LabAvailability.NeedsPermission,
            connectedSsid = "StudioLab-6E",
            bssid = "D8:47:32:91:C4:02",
            ipAddress = "192.168.50.142",
            ipv6Address = "fe80::d847:32ff:fe91:c402",
            gateway = "192.168.50.1",
            dnsServers = "192.168.50.1 · 1.1.1.1",
            subnetMask = "255.255.255.0 (/24)",
            txLinkMbps = txMbps,
            rxLinkMbps = rxMbps,
            maxLinkMbps = 2402,
            frequencyMhz = 6135,
            activeBand = "6 GHz",
            channel = 37,
            channelWidth = "160 MHz",
            wifiStandard = "Wi-Fi 6E (802.11ax)",
            wifiGeneration = "Wi-Fi 6E",
            securityType = "WPA3-Personal (SAE)",
            rssiDbm = rssi,
            qualityFraction = quality,
            signalLevelPercent = (quality * 100f).roundToInt().coerceIn(5, 100),
            supports5GhzBand = true,
            supports6GhzBand = true,
            supportsWifiDirect = true,
            supportsWpa3 = true,
            deviceMacNote = "Private address; Android hides the device MAC",
            deviceMacExplanation = "Since Android 10, unprivileged apps cannot read the factory Wi-Fi hardware MAC address. Per-network randomized MAC privacy rotates addresses by default.",
            capabilities = listOf("5 GHz", "6 GHz", "WPA3", "P2P", "Aware", "Passpoint", "Concurrent modes", "802.11mc RTT"),
            nearbyNetworks = nearby
        )
    }

    fun buildBluetooth(
        availability: LabAvailability,
        hasScanPermission: Boolean,
        scanNonce: Int
    ): BluetoothTelemetry {
        val rssiOffset = scanNonce % 4
        val connected = listOf(
            BluetoothDeviceEntry(
                id = "bt_buds",
                name = "Technics EAH-AZ80",
                iconKind = BluetoothDeviceIconKind.HEADPHONES,
                profiles = listOf("A2DP", "HFP", "AVRCP", "LE Audio"),
                batteryPercent = 82,
                rssiDbm = -52 - rssiOffset,
                activeCodec = "LDAC 990 kbps",
                isConnected = true
            ),
            BluetoothDeviceEntry(
                id = "bt_watch",
                name = "Pixel Watch 3",
                iconKind = BluetoothDeviceIconKind.WATCH,
                profiles = listOf("GATT", "HFP", "PAN"),
                batteryPercent = 67,
                rssiDbm = -61,
                activeCodec = "BLE 2M PHY",
                isConnected = true
            )
        )
        val paired = listOf(
            BluetoothDeviceEntry(
                id = "bt_spk",
                name = "Sonos Roam 2",
                iconKind = BluetoothDeviceIconKind.SPEAKER,
                profiles = listOf("A2DP", "AVRCP"),
                batteryPercent = null,
                rssiDbm = null,
                activeCodec = "AAC",
                isConnected = false
            ),
            BluetoothDeviceEntry(
                id = "bt_pad",
                name = "DualSense Controller",
                iconKind = BluetoothDeviceIconKind.CONTROLLER,
                profiles = listOf("HID", "GATT"),
                batteryPercent = 54,
                rssiDbm = null,
                activeCodec = null,
                isConnected = false
            ),
            BluetoothDeviceEntry(
                id = "bt_car",
                name = "CarPlay / Android Auto Audio",
                iconKind = BluetoothDeviceIconKind.CAR,
                profiles = listOf("A2DP", "HFP", "AVRCP", "PBAP"),
                batteryPercent = null,
                rssiDbm = null,
                activeCodec = "AAC / mSBC",
                isConnected = false
            )
        )
        return BluetoothTelemetry(
            availability = availability,
            hasScanPermission = hasScanPermission && availability !is LabAvailability.NeedsPermission,
            adapterState = "On · FastConnect 7800",
            btVersion = "Bluetooth 5.4 Dual-Mode",
            adapterName = "Studio Phone 7G4",
            adapterAddressNote = "Hidden by Android",
            adapterAddressExplanation = "Android returns a placeholder address (02:00:00:00:00:00) to apps without privileged hardware identifiers to prevent cross-app tracking.",
            leSupport = "Supported (BLE + Mesh)",
            le2mPhy = "Supported",
            codedPhy = "Supported (S=2, S=8 Long Range)",
            extendedAdvertising = "Supported (1650 bytes max)",
            leAudioSupport = "Supported (LC3 · Auracast broadcast)",
            supportedProfiles = listOf("A2DP", "HFP", "HID", "AVRCP", "GATT", "PAN", "LE Audio"),
            connectedDevices = connected,
            pairedDevices = paired
        )
    }

    fun buildNetworkSim(
        tick: Long,
        availability: LabAvailability,
        refreshNonce: Int
    ): NetworkSimTelemetry {
        val wave = sin((tick + refreshNonce) * 0.45f).toFloat()
        val rsrp = (-89 + (wave * 4f).roundToInt()).coerceIn(-110, -72)
        val asu = ((rsrp + 140) / 2).coerceIn(12, 72)

        val towers = listOf(
            CellTowerEntry("cell_srv", isServing = true, ratLabel = "5G NR", bandLabel = "n78 (3500 MHz)", arfcn = 633332, pci = 214, rsrpDbm = rsrp, rsrqDb = -9),
            CellTowerEntry("cell_nb1", isServing = false, ratLabel = "LTE", bandLabel = "B66 (AWS-3)", arfcn = 66486, pci = 108, rsrpDbm = rsrp - 5, rsrqDb = -11),
            CellTowerEntry("cell_nb2", isServing = false, ratLabel = "5G NR", bandLabel = "n41 (2500 MHz)", arfcn = 504990, pci = 319, rsrpDbm = rsrp - 11, rsrqDb = -13),
            CellTowerEntry("cell_nb3", isServing = false, ratLabel = "LTE", bandLabel = "B2 (1900 MHz)", arfcn = 1100, pci = 47, rsrpDbm = rsrp - 16, rsrqDb = -14)
        )

        val sims = listOf(
            SimSlotEntry(
                id = "sim1",
                slotLabel = "SIM 1 · Physical Nano",
                state = "Ready · Preferred Data & Voice",
                carrier = "T-Mobile US",
                mccMnc = "310 / 260",
                iccid = "8901260420269184721",
                phoneNumber = "+1 (415) 555-0148",
                isEsim = false
            ),
            SimSlotEntry(
                id = "sim2",
                slotLabel = "SIM 2 · eSIM MEP Slot",
                state = "Ready · Roaming Data Standby",
                carrier = "Orange Travel EU",
                mccMnc = "208 / 01",
                iccid = "8933010099124405812",
                phoneNumber = "+33 6 00 55 01 92",
                isEsim = true
            )
        )

        return NetworkSimTelemetry(
            availability = availability,
            networkType = "5G NSA",
            supportedNetworkTypes = listOf("5G SA", "5G NSA", "LTE"),
            operatorName = "T-Mobile US (310260)",
            isRoaming = false,
            signalDbm = rsrp,
            signalAsu = asu,
            bandAndArfcn = "n78 · NR-ARFCN 633332 + B66",
            cellId = "NCI 4198204182",
            tacLac = "TAC 30418",
            pci = "PCI 214",
            dataState = "Connected · IPv4v6 (5G UC)",
            cellTowers = towers,
            simSlots = sims,
            esimSupported = true,
            esimDetails = "Multiple Enabled Profiles (MEP) · Android LPA v3",
            fallbackImei1 = "358912094418271",
            fallbackImei2 = "358912094418289",
            nfcSupported = true,
            nfcEnabled = true,
            nfcController = "NXP SN220 · Type A / B / F",
            hceSupported = true,
            hceDetails = "Supported · 65,535 B extended APDU",
            secureElementLimited = "eSE + SIM-SE (Restricted HAL detail)",
            uwbSupported = false,
            uwbReason = "Not on this device",
            satelliteSupportedLabel = "Ready (Android 16+ NTN · Limited)",
            satelliteDetails = "3GPP Rel-17 NTN emergency messaging capability reported by framework; live satellite attach depends on carrier provisioning."
        )
    }

    fun buildGnss(
        tick: Long,
        availability: LabAvailability,
        hasLocationPermission: Boolean
    ): GnssTelemetry {
        val drift = sin(tick * 0.4f).toFloat()
        val constellations = listOf(
            GnssConstellationStat(GnssConstellationKind.GPS, inUse = 6, inView = 10),
            GnssConstellationStat(GnssConstellationKind.GALILEO, inUse = 5, inView = 8),
            GnssConstellationStat(GnssConstellationKind.GLONASS, inUse = 3, inView = 6),
            GnssConstellationStat(GnssConstellationKind.BEIDOU, inUse = 3, inView = 6),
            GnssConstellationStat(GnssConstellationKind.QZSS, inUse = 1, inView = 2),
            GnssConstellationStat(GnssConstellationKind.NAVIC, inUse = 0, inView = 1),
            GnssConstellationStat(GnssConstellationKind.SBAS, inUse = 0, inView = 1)
        )

        val sats = listOf(
            GnssSatelliteReading("G04", GnssConstellationKind.GPS, 28f, 64f, (44f + drift * 1.4f), true, "L1+L5"),
            GnssSatelliteReading("G09", GnssConstellationKind.GPS, 118f, 48f, (41f + drift * 1.1f), true, "L1+L5"),
            GnssSatelliteReading("G17", GnssConstellationKind.GPS, 212f, 52f, 39f, true, "L1"),
            GnssSatelliteReading("G24", GnssConstellationKind.GPS, 305f, 34f, 37f, true, "L1+L5"),
            GnssSatelliteReading("G28", GnssConstellationKind.GPS, 76f, 22f, 33f, true, "L1"),
            GnssSatelliteReading("G31", GnssConstellationKind.GPS, 165f, 71f, 43f, true, "L1+L5"),
            GnssSatelliteReading("E05", GnssConstellationKind.GALILEO, 52f, 58f, (42f + drift), true, "E1+E5a"),
            GnssSatelliteReading("E11", GnssConstellationKind.GALILEO, 144f, 44f, 40f, true, "E1+E5a"),
            GnssSatelliteReading("E19", GnssConstellationKind.GALILEO, 246f, 67f, 43f, true, "E1+E5a"),
            GnssSatelliteReading("E25", GnssConstellationKind.GALILEO, 332f, 29f, 36f, true, "E1"),
            GnssSatelliteReading("E33", GnssConstellationKind.GALILEO, 88f, 41f, 38f, true, "E1+E5a"),
            GnssSatelliteReading("R02", GnssConstellationKind.GLONASS, 192f, 38f, 35f, true, "L1OF"),
            GnssSatelliteReading("R09", GnssConstellationKind.GLONASS, 275f, 55f, 38f, true, "L1OF"),
            GnssSatelliteReading("R15", GnssConstellationKind.GLONASS, 15f, 32f, 34f, true, "L1OF"),
            GnssSatelliteReading("C21", GnssConstellationKind.BEIDOU, 102f, 62f, 41f, true, "B1C+B2a"),
            GnssSatelliteReading("C27", GnssConstellationKind.BEIDOU, 228f, 46f, 39f, true, "B1C"),
            GnssSatelliteReading("C38", GnssConstellationKind.BEIDOU, 342f, 50f, 37f, true, "B1C+B2a"),
            GnssSatelliteReading("J02", GnssConstellationKind.QZSS, 134f, 25f, 33f, true, "L1+L5"),
            GnssSatelliteReading("I06", GnssConstellationKind.NAVIC, 158f, 14f, 24f, false, "L5"),
            GnssSatelliteReading("S131", GnssConstellationKind.SBAS, 200f, 36f, 28f, false, "L1")
        )

        val caps = listOf(
            "Multi-constellation",
            "Dual-freq L1/L5",
            "Carrier phase",
            "Measurements",
            "Navigation msgs",
            "Antenna info",
            "Geofencing",
            "HW batching",
            "ADR",
            "SBAS",
            "AGNSS",
            "MSB",
            "MSA",
            "Low-power mode",
            "Correlation vector",
            "Accumulated delta",
            "Signal types",
            "Power stats",
            "Satellite blocklist",
            "Baseband version",
            "Single-shot fix",
            "Scheduled tracking",
            "RTT fusion",
            "Sensor aiding",
            "Heading"
        )

        return GnssTelemetry(
            availability = availability,
            hasLocationPermission = hasLocationPermission && availability !is LabAvailability.NeedsPermission,
            fixState = "3D Multi-band Fix",
            satsInUse = 18,
            satsInView = 34,
            providerStatus = "GPS + Network + Fused active",
            coordinatesMaskedPreview = "37.7749° N, 122.4194° W",
            accuracyMeters = (1.4f + drift * 0.1f).coerceIn(1.1f, 2.2f),
            altitudeMeters = 38.2f,
            speedMetersPerSec = 0.0f,
            mockLocationDetected = false,
            capabilities = caps,
            constellations = constellations,
            satellites = sats,
            // W6.4 — the fake shows a full fix; the dual-frequency flag
            // is derived from its own satellite band labels, the same
            // way the real reader derives it from live carriers.
            hasFix = true,
            verticalAccuracyMeters = 2.8f,
            speedAccuracyMetersPerSec = 0.1f,
            locationAgeMs = 800L,
            ttffMs = 4200L,
            isDualFrequency = sats.any { sat ->
                sat.bandLabel.split("+").any { GnssMath.isDualFrequencyBand(it) }
            },
            isLocationEnabled = true
        )
    }

    fun buildUsb(
        availability: LabAvailability,
        mode: UsbPortMode,
        grantedPeripheralIds: Set<String>
    ): UsbTelemetry {
        val role = if (mode == UsbPortMode.CHARGING || mode == UsbPortMode.MTP || mode == UsbPortMode.PTP) {
            "Device (UFP) · USB-C"
        } else {
            "Dual-Role / Host ready (DRD)"
        }
        val (volts, amps, proto) = when (mode) {
            UsbPortMode.CHARGING -> Triple(9.0f, 3.0f, "USB PD 3.0 PPS (27.0 W)")
            UsbPortMode.MTP -> Triple(5.0f, 1.5f, "USB-C Data + Charging (7.5 W)")
            UsbPortMode.PTP -> Triple(5.0f, 1.2f, "PTP Camera Transfer (6.0 W)")
            UsbPortMode.MIDI -> Triple(5.0f, 0.9f, "USB Audio/MIDI 2.0 (4.5 W)")
            UsbPortMode.TETHERING -> Triple(5.0f, 1.8f, "NCM Network Tethering (9.0 W)")
        }

        val peripherals = listOf(
            UsbPeripheralEntry(
                id = "usb_logi",
                name = "Logitech Unifying Receiver",
                vidPidHex = "046D:C52B",
                deviceClass = "HID (0x03)",
                manufacturer = "Logitech",
                serialNumber = "LG-UNF-849201A",
                accessGranted = "usb_logi" in grantedPeripheralIds
            ),
            UsbPeripheralEntry(
                id = "usb_dac",
                name = "FiiO KA11 USB-C DAC",
                vidPidHex = "2972:0047",
                deviceClass = "Audio (0x01)",
                manufacturer = "Guangzhou FiiO Electronics",
                serialNumber = "FIIO-KA11-22049",
                accessGranted = "usb_dac" in grantedPeripheralIds
            ),
            UsbPeripheralEntry(
                id = "usb_ssd",
                name = "SanDisk Extreme USB-C",
                vidPidHex = "0781:55AE",
                deviceClass = "Mass Storage (0x08)",
                manufacturer = "Western Digital",
                serialNumber = "SD-EXT-993018F",
                accessGranted = "usb_ssd" in grantedPeripheralIds
            )
        )

        return UsbTelemetry(
            availability = availability,
            activeMode = mode,
            connectedState = "Connected · USB 3.2 Gen 1 (5 Gbps)",
            role = role,
            usbVersionLimited = "USB 3.2 Gen 1 · Type-C 1.4 DP Alt",
            otgHostSupported = true,
            chargingVolts = volts,
            chargingAmps = amps,
            chargingProtocol = proto,
            peripherals = peripherals
        )
    }
}
