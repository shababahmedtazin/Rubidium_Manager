package com.shabab.rubidium.data.real.connectivity

/**
 * W6.3 — pure telephony math. No Android imports.
 *
 * Verified against android-36 with javap (2026-12-05):
 * - TelephonyManager.NETWORK_TYPE_*: GPRS=1, EDGE=2, UMTS=3, CDMA=4,
 *   HSPA=10, LTE=13, HSPAP=15, GSM=16, NR=20.
 * - TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_*: NONE=0, LTE_CA=1,
 *   LTE_ADVANCED_PRO=2, NR_NSA=3, NR_NSA_MMWAVE=4, NR_ADVANCED=5.
 * - TelephonyManager.DATA_*: DISCONNECTED=0, CONNECTING=1, CONNECTED=2,
 *   SUSPENDED=3.
 * - TelephonyManager.SIM_STATE_*: UNKNOWN=0, ABSENT=1, PIN_REQUIRED=2,
 *   PUK_REQUIRED=3, NETWORK_LOCKED=4, READY=5, NOT_READY=6,
 *   PERM_DISABLED=7, CARD_IO_ERROR=8, CARD_RESTRICTED=9.
 * - Multi-SIM support is TelephonyManager.isMultiSimSupported()
 *   (MULTISIM_ALLOWED etc.), not a supportsMultiSim() method.
 */
object TelephonyMath {

    /**
     * Network-type chip. Override wins for 5G/LTE-CA (the override is
     * what the status bar shows); the raw type is the fallback.
     * Prompt rule: NR_NSA / NR_ADVANCED -> "5G NSA", NETWORK_TYPE_NR ->
     * "5G SA", LTE_CA -> "LTE+ (CA)".
     */
    fun networkTypeLabel(networkType: Int, overrideNetworkType: Int): String =
        when (overrideNetworkType) {
            3, 4, 5 -> "5G NSA"
            1, 2 -> "LTE+ (CA)"
            else -> when (networkType) {
                20 -> "5G SA"
                13 -> "LTE"
                3, 10, 15 -> "3G"
                1, 2, 4, 16 -> "2G"
                else -> "Unknown"
            }
        }

    fun simStateLabel(simState: Int): String = when (simState) {
        0 -> "Unknown"
        1 -> "No SIM"
        2 -> "PIN required"
        3 -> "PUK required"
        4 -> "Network locked"
        5 -> "Ready"
        6 -> "Not ready"
        7 -> "Permanently disabled"
        8 -> "Card I/O error"
        9 -> "Card restricted"
        else -> "Unknown"
    }

    fun dataStateLabel(dataState: Int): String = when (dataState) {
        0 -> "Disconnected"
        1 -> "Connecting"
        2 -> "Connected"
        3 -> "Suspended"
        else -> "Unknown"
    }

    /** Cell level 0–4, clamped. */
    fun signalBars(level: Int): Int = level.coerceIn(0, 4)

    /** One cell row for the tower list sorter. */
    data class CellRow(val isRegistered: Boolean, val rsrpDbm: Int)

    /** Registered cell first, then strongest RSRP. */
    fun sortCells(cells: List<CellRow>): List<CellRow> =
        cells.sortedWith(
            compareByDescending<CellRow> { it.isRegistered }
                .thenByDescending { it.rsrpDbm }
        )

    /** NR bands: "n78" / "n78 + n41" (first three). Empty -> "—". */
    fun formatNrBands(bands: IntArray): String {
        if (bands.isEmpty()) return "—"
        return bands.take(3).joinToString(" + ") { "n$it" }
    }

    /** LTE bands: "B66" / "B66 + B2" (first three). Empty -> "—". */
    fun formatLteBands(bands: IntArray): String {
        if (bands.isEmpty()) return "—"
        return bands.take(3).joinToString(" + ") { "B$it" }
    }
}
