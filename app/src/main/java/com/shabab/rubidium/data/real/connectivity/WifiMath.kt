package com.shabab.rubidium.data.real.connectivity

import com.shabab.rubidium.data.model.WifiNetworkEntry
import kotlin.math.pow

/**
 * W6.1 — pure Wi-Fi math. No Android imports: every function is unit-tested
 * on the JVM and the values it returns are the values the UI shows.
 *
 * Verified against android-36 with javap (2026-12-05):
 * - ScanResult.WIFI_STANDARD_* values: UNKNOWN=0, LEGACY=1, 11N=4, 11AC=5,
 *   11AX=6, 11AD=7, 11BE=8.
 * - ScanResult.CHANNEL_WIDTH_*: 20MHz=0, 40MHz=1, 80MHz=2, 160MHz=3,
 *   80+80MHz=4, 320MHz=5.
 * - WifiInfo.SECURITY_TYPE_*: UNKNOWN=-1, OPEN=0, WEP=1, PSK=2, EAP=3,
 *   SAE=4, EAP_WPA3_ENTERPRISE_192_BIT=5, OWE=6, WAPI_PSK=7, WAPI_CERT=8,
 *   EAP_WPA3_ENTERPRISE=9, OSEN=10, PASSPOINT_R1_R2=11, PASSPOINT_R3=12,
 *   DPP=13.
 * - AOSP WifiManager.calculateSignalLevel(rssi, 5): rssi <= -100 -> 0,
 *   rssi >= -55 -> 4, else (rssi + 100) * 5 / 45.
 */
object WifiMath {

    /** Prompt rule: <3000 MHz is 2.4 GHz, 3000–5924 MHz is 5 GHz, >=5925 MHz is 6 GHz. */
    fun bandForFrequencyMhz(freqMhz: Int): String = when {
        freqMhz < 3000 -> "2.4 GHz"
        freqMhz < 5925 -> "5 GHz"
        else -> "6 GHz"
    }

    /**
     * Prompt rule: channel = (f-2407)/5 for 2.4 GHz (ch 14 = 2484),
     * (f-5000)/5 for 5 GHz, (f-5950)/5 for 6 GHz.
     */
    fun channelForFrequencyMhz(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz < 3000 -> (freqMhz - 2407) / 5
        freqMhz < 5925 -> (freqMhz - 5000) / 5
        else -> (freqMhz - 5950) / 5
    }

    /** Prompt rule: signal % = clamp(2 * (rssi + 100)). -50 dBm -> 100%, -100 dBm -> 0%. */
    fun signalPercent(rssiDbm: Int): Int = (2 * (rssiDbm + 100)).coerceIn(0, 100)

    /** AOSP calculateSignalLevel(rssi, 5): 0..4, -100 -> 0, -55 -> 4. */
    fun signalLevel5(rssiDbm: Int): Int = when {
        rssiDbm <= -100 -> 0
        rssiDbm >= -55 -> 4
        else -> (rssiDbm + 100) * 5 / 45
    }

    data class ParsedSecurity(val label: String, val isWps: Boolean)

    /**
     * Parses a ScanResult.capabilities string such as
     * "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS][WPS]".
     * SAE/WPA3 wins over WPA2 (a WPA3-transition AP advertises both),
     * RSN alone means WPA2.
     */
    fun parseSecurity(capabilities: String): ParsedSecurity {
        val caps = capabilities.uppercase()
        val label = when {
            caps.contains("WPA3") || caps.contains("SAE") -> "WPA3"
            caps.contains("WPA2") || caps.contains("RSN") -> "WPA2"
            caps.contains("WPA") -> "WPA"
            caps.contains("WEP") -> "WEP"
            caps.contains("OWE") -> "OWE"
            else -> "Open"
        }
        return ParsedSecurity(label, caps.contains("WPS"))
    }

    /** Human label for a ScanResult.WIFI_STANDARD_* value. */
    fun standardLabel(standard: Int): String = when (standard) {
        1 -> "802.11a/b/g"
        4 -> "Wi-Fi 4 (802.11n)"
        5 -> "Wi-Fi 5 (802.11ac)"
        6 -> "Wi-Fi 6 (802.11ax)"
        7 -> "Wi-Fi (802.11ad)"
        8 -> "Wi-Fi 7 (802.11be)"
        else -> "Unknown"
    }

    /** Short generation badge for a ScanResult.WIFI_STANDARD_* value. */
    fun generationLabel(standard: Int): String = when (standard) {
        1 -> "Wi-Fi (legacy)"
        4 -> "Wi-Fi 4"
        5 -> "Wi-Fi 5"
        6 -> "Wi-Fi 6"
        7 -> "WiGig"
        8 -> "Wi-Fi 7"
        else -> "—"
    }

    /** Human label for a ScanResult.CHANNEL_WIDTH_* value. */
    fun channelWidthLabel(width: Int): String = when (width) {
        0 -> "20 MHz"
        1 -> "40 MHz"
        2 -> "80 MHz"
        3 -> "160 MHz"
        4 -> "80+80 MHz"
        5 -> "320 MHz"
        else -> "—"
    }

    /** Width in MHz for a ScanResult.CHANNEL_WIDTH_* value (80+80 counts as 160). */
    fun channelWidthMhz(width: Int): Int = when (width) {
        0 -> 20
        1 -> 40
        2 -> 80
        3 -> 160
        4 -> 160
        5 -> 320
        else -> 20
    }

    /**
     * Subnet mask for an IPv4 prefix length, e.g. /24 -> 255.255.255.0.
     * "—" outside 0..32.
     */
    fun subnetMaskForPrefix(prefixLength: Int): String {
        if (prefixLength !in 0..32) return "—"
        val mask = if (prefixLength == 0) 0 else -1 shl (32 - prefixLength)
        return "${(mask ushr 24) and 0xFF}.${(mask ushr 16) and 0xFF}" +
            ".${(mask ushr 8) and 0xFF}.${mask and 0xFF}"
    }

    /**
     * Dotted-quad for the little-endian IPv4 int from
     * WifiInfo.getIpAddress(): the first octet is the low byte.
     */
    fun ipv4FromWifiInfoInt(ip: Int): String =
        "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"

    /** Human label for a WifiInfo.SECURITY_TYPE_* value. */
    fun securityTypeLabel(securityType: Int): String = when (securityType) {
        0 -> "Open"
        1 -> "WEP"
        2 -> "WPA2-Personal (PSK)"
        3 -> "WPA2-Enterprise (EAP)"
        4 -> "WPA3-Personal (SAE)"
        5 -> "WPA3-Enterprise 192-bit"
        6 -> "OWE (Enhanced Open)"
        7 -> "WAPI-PSK"
        8 -> "WAPI-Cert"
        9 -> "WPA3-Enterprise"
        10 -> "OSEN"
        11, 12 -> "Passpoint"
        13 -> "DPP (Easy Connect)"
        else -> "Unknown"
    }

    fun isPasspointSecurityType(securityType: Int): Boolean =
        securityType == 11 || securityType == 12

    /** One nearby AP as seen by the best-channel scorer. */
    data class ApForBestChannel(
        /** Centre frequency in MHz (ScanResult.centerFreq0 when known, else the primary frequency). */
        val centerFreqMhz: Int,
        val widthMhz: Int,
        val levelDbm: Int
    )

    data class BestChannelResult(
        val band: String,
        val channel: Int,
        val centerFreqMhz: Int,
        val interferenceMw: Double,
        val overlappingApCount: Int
    )

    /**
     * Overlap test in frequency space: two blocks overlap when the
     * distance between their centres is at most the sum of their
     * half-widths. For two 20 MHz blocks that is |Δf| <= 20 MHz, which
     * is exactly the prompt's |Δch| <= 4. Frequency space is required
     * (not channel numbers) because a wide AP's primary channel is at
     * the edge of its block, not its centre — an 80 MHz AP on primary
     * 36 is centred on 5210 MHz and really does overlap channel 48.
     */
    fun overlaps(
        candidateCenterMhz: Int,
        ap: ApForBestChannel,
        candidateWidthMhz: Int = 20
    ): Boolean {
        if (ap.centerFreqMhz <= 0) return false
        val halfWidths = (ap.widthMhz + candidateWidthMhz) / 2
        return kotlin.math.abs(ap.centerFreqMhz - candidateCenterMhz) <= halfWidths
    }

    private fun scoreChannel(
        candidateCenterMhz: Int,
        aps: List<ApForBestChannel>
    ): Pair<Double, Int> {
        var interference = 0.0
        var count = 0
        for (ap in aps) {
            if (overlaps(candidateCenterMhz, ap)) {
                interference += 10.0.pow(ap.levelDbm / 10.0)
                count++
            }
        }
        return interference to count
    }

    /**
     * Best channel for a band: the candidate with the lowest summed
     * interference power. Ties go to the lowest channel number.
     * 2.4 GHz candidates are 1/6/11 (12/13 need a country check the app
     * does not perform — documented, not guessed). 5 GHz candidates are
     * the non-DFS 20 MHz channels. 6 GHz candidates are every 20 MHz
     * channel 1..233.
     */
    fun bestChannel2g(aps: List<ApForBestChannel>): BestChannelResult =
        bestChannel("2.4 GHz", listOf(1 to 2412, 6 to 2437, 11 to 2462), aps)

    fun bestChannel5g(aps: List<ApForBestChannel>): BestChannelResult =
        bestChannel(
            "5 GHz",
            listOf(
                36 to 5180, 40 to 5200, 44 to 5220, 48 to 5240,
                149 to 5745, 153 to 5765, 157 to 5785, 161 to 5805, 165 to 5825
            ),
            aps
        )

    fun bestChannel6g(aps: List<ApForBestChannel>): BestChannelResult =
        bestChannel("6 GHz", (1..233 step 4).map { it to 5950 + 5 * it }, aps)

    private fun bestChannel(
        band: String,
        candidates: List<Pair<Int, Int>>,
        aps: List<ApForBestChannel>
    ): BestChannelResult {
        var best: BestChannelResult? = null
        for ((channel, centerFreqMhz) in candidates) {
            val (interference, count) = scoreChannel(centerFreqMhz, aps)
            val result = BestChannelResult(band, channel, centerFreqMhz, interference, count)
            if (best == null ||
                result.interferenceMw < best.interferenceMw ||
                (result.interferenceMw == best.interferenceMw && result.channel < best.channel)
            ) {
                best = result
            }
        }
        return best ?: BestChannelResult(
            band, candidates.first().first, candidates.first().second, 0.0, 0
        )
    }

    /**
     * Sorts nearby networks for display: same SSID (multiple BSSIDs)
     * stays together, groups ordered by their strongest member, entries
     * inside a group by RSSI. Hidden networks (empty SSID) each form
     * their own group keyed by BSSID.
     */
    fun sortNearbyNetworks(entries: List<WifiNetworkEntry>): List<WifiNetworkEntry> {
        val groups = entries.groupBy { if (it.ssid.isBlank()) "\u0000${it.bssid}" else it.ssid }
        return groups.values
            .sortedByDescending { group -> group.maxOf { it.rssiDbm } }
            .flatMap { group -> group.sortedByDescending { it.rssiDbm } }
    }
}
