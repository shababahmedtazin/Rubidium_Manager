package com.shabab.rubidium.data.real.connectivity

import com.shabab.rubidium.data.model.GnssConstellationKind

/**
 * W6.4 — pure GNSS math. No Android imports.
 *
 * Verified against android-36 with javap (2026-12-05):
 * - GnssStatus.CONSTELLATION_*: GPS=1, SBAS=2, GLONASS=3, QZSS=4,
 *   BEIDOU=5, GALILEO=6, IRNSS=7, UNKNOWN=0.
 * - GnssCapabilities: hasSingleShotFix() (not hasSingleShot),
 *   hasAccumulatedDeltaRange() returns an int (CAPABILITY_*), not a
 *   boolean; hasAntennaInfo() is the API 30 name.
 * - Carrier frequencies (MHz): GPS L1 1575.42, L2 1227.60, L5 1176.45;
 *   Galileo E1 1575.42, E5a 1176.45, E5b 1207.14; GLONASS G1 1598–1606
 *   (channel-dependent), G2 1242–1250; BeiDou B1I 1561.098, B2a 1176.45;
 *   QZSS L1 1575.42, L5 1176.45; NavIC L5 1176.45; SBAS L1 1575.42.
 */
object GnssMath {

    fun constellationKind(type: Int): GnssConstellationKind = when (type) {
        1 -> GnssConstellationKind.GPS
        2 -> GnssConstellationKind.SBAS
        3 -> GnssConstellationKind.GLONASS
        4 -> GnssConstellationKind.QZSS
        5 -> GnssConstellationKind.BEIDOU
        6 -> GnssConstellationKind.GALILEO
        7 -> GnssConstellationKind.NAVIC
        else -> GnssConstellationKind.GPS
    }

    /** "G04", "E11", "R02", "C21", "J02", "I06", "S131". */
    fun prnLabel(kind: GnssConstellationKind, svid: Int): String {
        val prefix = when (kind) {
            GnssConstellationKind.GPS -> "G"
            GnssConstellationKind.SBAS -> "S"
            GnssConstellationKind.GLONASS -> "R"
            GnssConstellationKind.QZSS -> "J"
            GnssConstellationKind.BEIDOU -> "C"
            GnssConstellationKind.GALILEO -> "E"
            GnssConstellationKind.NAVIC -> "I"
        }
        return if (kind == GnssConstellationKind.SBAS) {
            "$prefix$svid"
        } else {
            "$prefix${svid.toString().padStart(2, '0')}"
        }
    }

    private fun near(freqMhz: Float, target: Float, toleranceMhz: Float = 2f): Boolean =
        kotlin.math.abs(freqMhz - target) <= toleranceMhz

    /**
     * Band label for one carrier frequency, per constellation.
     * Unknown / out-of-range frequencies return "—" — never guessed.
     */
    fun carrierBandLabel(kind: GnssConstellationKind, freqHz: Float): String {
        val freqMhz = freqHz / 1_000_000f
        return when (kind) {
            GnssConstellationKind.GPS -> when {
                near(freqMhz, 1575.42f) -> "L1"
                near(freqMhz, 1176.45f) -> "L5"
                near(freqMhz, 1227.60f) -> "L2"
                else -> "—"
            }
            GnssConstellationKind.GALILEO -> when {
                near(freqMhz, 1575.42f) -> "E1"
                near(freqMhz, 1176.45f) -> "E5a"
                near(freqMhz, 1207.14f) -> "E5b"
                else -> "—"
            }
            GnssConstellationKind.GLONASS -> when {
                freqMhz in 1598f..1606f -> "G1"
                freqMhz in 1242f..1250f -> "G2"
                else -> "—"
            }
            GnssConstellationKind.BEIDOU -> when {
                near(freqMhz, 1561.098f) -> "B1I"
                near(freqMhz, 1176.45f) -> "B2a"
                near(freqMhz, 1268.52f) -> "B3I"
                else -> "—"
            }
            GnssConstellationKind.QZSS -> when {
                near(freqMhz, 1575.42f) -> "L1"
                near(freqMhz, 1176.45f) -> "L5"
                near(freqMhz, 1227.60f) -> "L2"
                else -> "—"
            }
            GnssConstellationKind.NAVIC -> when {
                near(freqMhz, 1176.45f) -> "L5"
                else -> "—"
            }
            GnssConstellationKind.SBAS -> when {
                near(freqMhz, 1575.42f) -> "L1"
                else -> "—"
            }
        }
    }

    /** Dual-frequency (L5 / E5a / B2a) carrier — the prompt's dual-frequency Pill. */
    fun isDualFrequencyBand(bandLabel: String): Boolean =
        bandLabel == "L5" || bandLabel == "E5a" || bandLabel == "B2a"

    fun msToKmh(metersPerSec: Float): Float = metersPerSec * 3.6f

    /** Fix state machine. Ages are in milliseconds since the last fix. */
    enum class FixState { OFF, SEARCHING, FIX, LOST }

    /**
     * OFF when not listening. SEARCHING while listening with no fix yet.
     * FIX while the last fix is < 5 s old. LOST once it is > 10 s old.
     * Between 5 and 10 s the previous state holds (hysteresis — no
     * flicker on a single slow update).
     */
    fun nextFixState(
        current: FixState,
        listening: Boolean,
        hasFix: Boolean,
        lastFixAgeMs: Long
    ): FixState {
        if (!listening) return FixState.OFF
        if (!hasFix) return FixState.SEARCHING
        return when {
            lastFixAgeMs < 5_000L -> FixState.FIX
            lastFixAgeMs > 10_000L -> FixState.LOST
            else -> current
        }
    }
}
