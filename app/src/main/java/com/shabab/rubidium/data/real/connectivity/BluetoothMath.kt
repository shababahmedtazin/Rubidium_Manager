package com.shabab.rubidium.data.real.connectivity

import com.shabab.rubidium.data.model.BluetoothDeviceIconKind

/**
 * W6.2 — pure Bluetooth math. No Android imports.
 *
 * Verified against android-36 with javap (2026-12-05):
 * - BluetoothClass.Device.Major values: AUDIO_VIDEO=1024, COMPUTER=256,
 *   PHONE=512, HEALTH=2304, WEARABLE=1792, PERIPHERAL=1280, TOY=2048,
 *   IMAGING=1536, UNCATEGORIZED=7936, MISC=0. The full class value is
 *   major | minor (minor occupies bits 2–7).
 * - Minor values used below: HEADPHONES=1048, WEARABLE_HEADSET=1028,
 *   HANDSFREE=1032, MICROPHONE=1040, LOUDSPEAKER=1044, PORTABLE_AUDIO=1052,
 *   CAR_AUDIO=1056, HIFI_AUDIO=1064.
 * - BluetoothProfile values (javap): HEADSET=1, A2DP=2, HEALTH=3, GATT=7,
 *   GATT_SERVER=8, SAP=10, HID_DEVICE=19, HEARING_AID=21, LE_AUDIO=22,
 *   CSIP_SET_COORDINATOR=25, HAP_CLIENT=28. PAN/PBAP/MAP/AVRCP/OPP are
 *   NOT BluetoothProfile constants — those hints come from UUIDs instead.
 */
object BluetoothMath {

    /**
     * Icon kind from the full Bluetooth class value (major | minor).
     * Audio minor classes split headphones / speaker / car; anything
     * else under AUDIO_VIDEO falls back to headphones and says so in
     * the label — the major class alone cannot tell a speaker from
     * earphones.
     */
    fun iconKindForDeviceClass(deviceClass: Int): BluetoothDeviceIconKind {
        val major = deviceClass and 0x1F00
        return when (deviceClass) {
            1028, 1032, 1040, 1048 -> BluetoothDeviceIconKind.HEADPHONES
            1044, 1052, 1064 -> BluetoothDeviceIconKind.SPEAKER
            1056 -> BluetoothDeviceIconKind.CAR
            else -> when (major) {
                1024 -> BluetoothDeviceIconKind.HEADPHONES
                1792 -> BluetoothDeviceIconKind.WATCH
                1280 -> BluetoothDeviceIconKind.CONTROLLER
                512 -> BluetoothDeviceIconKind.PHONE
                256 -> BluetoothDeviceIconKind.COMPUTER
                2304 -> BluetoothDeviceIconKind.HEALTH
                else -> BluetoothDeviceIconKind.OTHER
            }
        }
    }

    /** "AA:BB:CC:DD:EE:FF" -> "••:••:••:••:EE:FF" (last 2 octets only). */
    fun maskBluetoothAddress(address: String): String {
        val parts = address.split(":")
        if (parts.size != 6) return "••:••"
        return "••:••:••:••:${parts[4]}:${parts[5]}"
    }

    /** Label for a BluetoothProfile.* value; unknown ids are never invented. */
    fun profileLabel(profile: Int): String = when (profile) {
        1 -> "HFP"
        2 -> "A2DP"
        3 -> "Health"
        7 -> "GATT"
        8 -> "GATT Server"
        10 -> "SAP"
        19 -> "HID Device"
        21 -> "Hearing Aid"
        22 -> "LE Audio"
        25 -> "CSIP"
        28 -> "HAP"
        else -> "Profile $profile"
    }

    /** Bond-state label for BluetoothDevice.getBondState(). */
    fun bondStateLabel(bondState: Int): String = when (bondState) {
        12 -> "Bonded"
        11 -> "Bonding"
        10 -> "Not bonded"
        else -> "Unknown"
    }

    /**
     * Device-type label for a BluetoothDevice.getType() value.
     * Verified values: UNKNOWN=0, CLASSIC=1, LE=2, DUAL=3.
     */
    fun deviceTypeLabel(type: Int): String = when (type) {
        1 -> "Classic"
        2 -> "LE"
        3 -> "Dual"
        else -> "Unknown"
    }

    /**
     * Adapter-state label for a BluetoothAdapter.getState() value.
     * Verified values: OFF=10, TURNING_ON=11, ON=12, TURNING_OFF=13.
     * There is no BLE-only state constant on this API level.
     */
    fun adapterStateLabel(state: Int): String = when (state) {
        10 -> "Off"
        11 -> "Turning on…"
        12 -> "On"
        13 -> "Turning off…"
        else -> "Unknown"
    }

    /**
     * LE Audio label for a BluetoothAdapter.isLeAudioSupported() /
     * isLeAudioBroadcastSourceSupported() result. The methods return an
     * int, not a boolean; BluetoothStatusCodes.FEATURE_SUPPORTED is 10
     * (verified against android-36), FEATURE_NOT_SUPPORTED is 11.
     */
    fun leAudioSupportedLabel(code: Int): String =
        if (code == 10) "Supported" else "Not supported"

    /** One BLE/classic scan hit, for merge/dedupe. */
    data class ScannedBtDevice(
        val address: String,
        val name: String?,
        val type: Int,
        val rssiDbm: Int,
        val lastSeenMillis: Long
    )

    /**
     * Merges a fresh scan batch into the running list: same address keeps
     * the newest RSSI and last-seen time, the display name is kept when
     * the new hit has none. Result sorted by RSSI, strongest first.
     */
    fun mergeScanResults(
        existing: List<ScannedBtDevice>,
        incoming: List<ScannedBtDevice>
    ): List<ScannedBtDevice> {
        val byAddress = existing.associateBy { it.address }.toMutableMap()
        for (hit in incoming) {
            val old = byAddress[hit.address]
            byAddress[hit.address] = if (old == null) {
                hit
            } else {
                old.copy(
                    name = hit.name ?: old.name,
                    type = hit.type,
                    rssiDbm = hit.rssiDbm,
                    lastSeenMillis = maxOf(old.lastSeenMillis, hit.lastSeenMillis)
                )
            }
        }
        return byAddress.values.sortedByDescending { it.rssiDbm }
    }

    /**
     * Profile hint from a service UUID's 16-bit short form (Bluetooth SIG
     * assigned numbers). Used for paired devices: the UUID list is the
     * only public hint at which profiles a device offers.
     */
    fun profileHintForUuidShortForm(uuidShort: Int): String? = when (uuidShort) {
        0x110B -> "A2DP"
        0x110E -> "AVRCP"
        0x111E -> "HFP"
        0x1112 -> "HSP"
        0x1124 -> "HID"
        0x1101 -> "SPP"
        0x1108 -> "Headset"
        0x110A -> "A2DP Source"
        0x110D -> "A2DP Sink"
        0x111F -> "HFP AG"
        0x1125 -> "PAN"
        0x1126 -> "PBAP"
        0x1132 -> "MAP"
        0x1200 -> "PnP"
        else -> null
    }
}
