package com.shabab.rubidium.data.model

data class WifiNetworkEntry(
    val id: String,
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val channel: Int,
    val frequencyMhz: Int,
    val band: String,
    val security: String,
    val isConnected: Boolean = false
)

data class WifiTelemetry(
    val availability: LabAvailability,
    val hasNearbyPermission: Boolean,
    val connectedSsid: String,
    val bssid: String,
    val ipAddress: String,
    val ipv6Address: String = "fe80::d847:32ff:fe91:c402",
    val gateway: String,
    val dnsServers: String,
    val subnetMask: String,
    val txLinkMbps: Int,
    val rxLinkMbps: Int,
    val maxLinkMbps: Int,
    val frequencyMhz: Int,
    val activeBand: String,
    val channel: Int,
    val channelWidth: String,
    val wifiStandard: String,
    val wifiGeneration: String = "Wi-Fi 6E",
    val securityType: String,
    val rssiDbm: Int,
    val qualityFraction: Float,
    val signalLevelPercent: Int = 78,
    val supports5GhzBand: Boolean = true,
    val supports6GhzBand: Boolean = true,
    val supportsWifiDirect: Boolean = true,
    val supportsWpa3: Boolean = true,
    val deviceMacNote: String,
    val deviceMacExplanation: String,
    val capabilities: List<String>,
    val nearbyNetworks: List<WifiNetworkEntry>
)

enum class BluetoothDeviceIconKind {
    HEADPHONES,
    WATCH,
    SPEAKER,
    CONTROLLER,
    CAR
}

data class BluetoothDeviceEntry(
    val id: String,
    val name: String,
    val iconKind: BluetoothDeviceIconKind,
    val profiles: List<String>,
    val batteryPercent: Int?,
    val rssiDbm: Int?,
    val activeCodec: String?,
    val isConnected: Boolean
)

data class BluetoothTelemetry(
    val availability: LabAvailability,
    val hasScanPermission: Boolean,
    val adapterState: String,
    val btVersion: String,
    val adapterName: String,
    val adapterAddressNote: String,
    val adapterAddressExplanation: String,
    val leSupport: String,
    val le2mPhy: String,
    val codedPhy: String,
    val extendedAdvertising: String,
    val leAudioSupport: String,
    val supportedProfiles: List<String>,
    val connectedDevices: List<BluetoothDeviceEntry>,
    val pairedDevices: List<BluetoothDeviceEntry>
)

data class CellTowerEntry(
    val id: String,
    val isServing: Boolean,
    val ratLabel: String,
    val bandLabel: String,
    val arfcn: Int,
    val pci: Int,
    val rsrpDbm: Int,
    val rsrqDb: Int
)

data class SimSlotEntry(
    val id: String,
    val slotLabel: String,
    val state: String,
    val carrier: String,
    val mccMnc: String,
    val iccid: String,
    val phoneNumber: String,
    val isEsim: Boolean
)

data class NetworkSimTelemetry(
    val availability: LabAvailability,
    val networkType: String,
    val supportedNetworkTypes: List<String>,
    val operatorName: String,
    val isRoaming: Boolean,
    val signalDbm: Int,
    val signalAsu: Int,
    val bandAndArfcn: String,
    val cellId: String,
    val tacLac: String,
    val pci: String,
    val dataState: String,
    val cellTowers: List<CellTowerEntry>,
    val simSlots: List<SimSlotEntry>,
    val esimSupported: Boolean,
    val esimDetails: String,
    val fallbackImei1: String,
    val fallbackImei2: String,
    val nfcSupported: Boolean,
    val nfcEnabled: Boolean,
    val nfcController: String,
    val hceSupported: Boolean,
    val hceDetails: String,
    val secureElementLimited: String,
    val uwbSupported: Boolean,
    val uwbReason: String,
    val satelliteSupportedLabel: String,
    val satelliteDetails: String
)

enum class GnssConstellationKind(val label: String, val code: String) {
    GPS("GPS", "G"),
    GLONASS("GLONASS", "R"),
    GALILEO("Galileo", "E"),
    BEIDOU("BeiDou", "C"),
    QZSS("QZSS", "J"),
    NAVIC("NavIC", "I"),
    SBAS("SBAS", "S")
}

data class GnssConstellationStat(
    val kind: GnssConstellationKind,
    val inUse: Int,
    val inView: Int
)

data class GnssSatelliteReading(
    val prn: String,
    val constellation: GnssConstellationKind,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val cn0DbHz: Float,
    val usedInFix: Boolean,
    val bandLabel: String
)

data class GnssTelemetry(
    val availability: LabAvailability,
    val hasLocationPermission: Boolean,
    val fixState: String,
    val satsInUse: Int,
    val satsInView: Int,
    val providerStatus: String,
    val coordinatesMaskedPreview: String,
    val accuracyMeters: Float,
    val altitudeMeters: Float,
    val speedMetersPerSec: Float,
    val mockLocationDetected: Boolean,
    val capabilities: List<String>,
    val constellations: List<GnssConstellationStat>,
    val satellites: List<GnssSatelliteReading>
)

enum class UsbPortMode(val label: String) {
    CHARGING("Charging"),
    MTP("MTP"),
    PTP("PTP"),
    MIDI("MIDI"),
    TETHERING("Tethering")
}

data class UsbPeripheralEntry(
    val id: String,
    val name: String,
    val vidPidHex: String,
    val deviceClass: String,
    val manufacturer: String,
    val serialNumber: String,
    val accessGranted: Boolean
)

data class UsbTelemetry(
    val availability: LabAvailability,
    val activeMode: UsbPortMode,
    val connectedState: String,
    val role: String,
    val usbVersionLimited: String,
    val otgHostSupported: Boolean,
    val chargingVolts: Float,
    val chargingAmps: Float,
    val chargingProtocol: String,
    val peripherals: List<UsbPeripheralEntry>,
    val hapticsSummary: String
)
