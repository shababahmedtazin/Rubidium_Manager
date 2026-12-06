package com.shabab.rubidium.data.real.connectivity

/**
 * W6.6 — pure pass criteria for the connection tests. The composables
 * call these; the unit tests assert them. Keeping the thresholds here
 * (one place, no UI) means a threshold change cannot silently drift
 * between the checklist, the suggestPass call and the tests.
 */
object ConnectivityTestCriteria {

    /** W6.6 — Wi-Fi test: on, ≥1 network, connected, RSSI ≥ −85, 204 OK. */
    const val MIN_WIFI_RSSI_DBM: Int = -85

    fun wifiTestPasses(
        wifiEnabled: Boolean,
        networksFound: Int,
        connected: Boolean,
        rssiDbm: Int?,
        internetReachable: Boolean
    ): Boolean = wifiEnabled &&
        networksFound > 0 &&
        connected &&
        (rssiDbm ?: Int.MIN_VALUE) >= MIN_WIFI_RSSI_DBM &&
        internetReachable

    /** W6.6 — Cellular test: SIM ready, signal ≥ −110 dBm, data works. */
    const val MIN_CELLULAR_SIGNAL_DBM: Int = -110

    fun cellularTestPasses(
        simReady: Boolean,
        signalDbm: Int?,
        dataReachable: Boolean
    ): Boolean = simReady &&
        (signalDbm ?: Int.MIN_VALUE) >= MIN_CELLULAR_SIGNAL_DBM &&
        dataReachable

    /** W6.6 — GPS test: a fix at ≤25 m accuracy within the 90 s window. */
    const val GPS_TARGET_ACCURACY_METERS: Float = 25f
    const val GPS_MAX_WAIT_SECONDS: Int = 90

    fun gpsTestPasses(accuracyMeters: Float?, elapsedSeconds: Int): Boolean =
        accuracyMeters != null &&
            accuracyMeters <= GPS_TARGET_ACCURACY_METERS &&
            elapsedSeconds <= GPS_MAX_WAIT_SECONDS
}
