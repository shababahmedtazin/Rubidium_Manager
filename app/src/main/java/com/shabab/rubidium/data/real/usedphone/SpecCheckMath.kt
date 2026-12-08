package com.shabab.rubidium.data.real.usedphone

import com.shabab.rubidium.data.model.ReferencePhoneSpec
import com.shabab.rubidium.data.model.SpecCheckField
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.SpecCheckRow
import java.util.Locale
import kotlin.math.abs

/**
 * W10.4 — pure detected-vs-official spec comparison. The tolerance
 * rules are the fake's (usable-RAM 0.78–1.06×, usable-storage
 * 0.72–1.05×, chipset token-substring, battery ±5%), moved here so
 * the real repository and the tests share them — but every detected
 * value is now nullable: a value the phone cannot report produces
 * an UNKNOWN LED, never an invented number. The fake hardcoded
 * display "2400 × 1080", 120 Hz, 5000 mAh, 4 cameras, NFC true,
 * 5G true and fell back to 11.3 GB / 232 GB / "RB-8400G" when the
 * identity was null; none of that survives here.
 *
 * Resolution is compared as an unordered dimension pair, so the
 * asset's "1080 × 2400" and a reader's (width, height) can never
 * mismatch on ordering alone.
 */
data class DetectedSpecValues(
    val usableRamGb: Float? = null,
    val variantRamGb: Int? = null,
    val usableStorageGb: Float? = null,
    val variantStorageGb: Int? = null,
    val chipset: String? = null,
    val displayWidthPx: Int? = null,
    val displayHeightPx: Int? = null,
    val maxRefreshHz: Int? = null,
    val batteryCapacityMah: Int? = null,
    val cameraCount: Int? = null,
    val hasNfc: Boolean? = null,
    val has5g: Boolean? = null
)

object SpecCheckMath {

    /** Usable RAM must sit in 0.78–1.06× of an official option. */
    fun matchesUsableRam(detectedGb: Float, officialOptionsGb: List<Int>): Boolean =
        officialOptionsGb.any { opt ->
            detectedGb in (opt * 0.78f)..(opt * 1.06f)
        }

    /** Usable storage must sit in 0.72–1.05× of an official option. */
    fun matchesUsableStorage(detectedGb: Float, officialOptionsGb: List<Int>): Boolean =
        officialOptionsGb.any { opt ->
            detectedGb in (opt * 0.72f)..(opt * 1.05f)
        }

    /** Chipset matches on token equality or substring either way. */
    fun chipsetMatches(detected: String, official: String): Boolean {
        val det = normalizeToken(detected)
        val off = normalizeToken(official)
        if (det.isEmpty() || off.isEmpty()) return false
        return det == off || det.contains(off) || off.contains(det)
    }

    /** Resolution as an unordered (width, height) pair. */
    fun resolutionPair(raw: String): Pair<Int, Int>? {
        val numbers = Regex("\\d+").findAll(raw).map { it.value.toInt() }.toList()
        if (numbers.size < 2) return null
        val (a, b) = numbers[0] to numbers[1]
        return minOf(a, b) to maxOf(a, b)
    }

    /** Battery capacity matches within ±5% of the official value. */
    fun batteryMatches(detectedMah: Int, officialMah: Int): Boolean =
        abs(detectedMah - officialMah) <= (officialMah * 0.05f)

    /** The 8 check rows for one matched reference spec. */
    fun evaluateSpecRows(
        detected: DetectedSpecValues,
        official: ReferencePhoneSpec
    ): List<SpecCheckRow> {
        val ramRow = when {
            detected.usableRamGb != null -> {
                val matches = matchesUsableRam(detected.usableRamGb, official.officialRamOptionsGb)
                SpecCheckRow(
                    field = SpecCheckField.RAM,
                    label = SpecCheckField.RAM.label,
                    detectedValue = "${String.format(Locale.US, "%.1f", detected.usableRamGb)} GB usable (Estimated)",
                    officialValue = "${official.officialRamOptionsGb.joinToString(" / ")} GB (Estimated tolerance)",
                    led = if (matches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                    isEstimated = true,
                    note = "System kernel & GPU carveouts reduce reported usable RAM from physical DRAM."
                )
            }
            detected.variantRamGb != null -> {
                val matches = detected.variantRamGb in official.officialRamOptionsGb
                SpecCheckRow(
                    field = SpecCheckField.RAM,
                    label = SpecCheckField.RAM.label,
                    detectedValue = "${detected.variantRamGb} GB (variant)",
                    officialValue = "${official.officialRamOptionsGb.joinToString(" / ")} GB",
                    led = if (matches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                    note = "Usable RAM unreadable — compared the marketed variant instead."
                )
            }
            else -> SpecCheckRow(
                field = SpecCheckField.RAM,
                label = SpecCheckField.RAM.label,
                detectedValue = "Unknown",
                officialValue = "${official.officialRamOptionsGb.joinToString(" / ")} GB",
                led = SpecCheckLed.UNKNOWN
            )
        }
        val storageRow = when {
            detected.usableStorageGb != null -> {
                val matches = matchesUsableStorage(
                    detected.usableStorageGb, official.officialStorageOptionsGb
                )
                SpecCheckRow(
                    field = SpecCheckField.STORAGE,
                    label = SpecCheckField.STORAGE.label,
                    detectedValue = "${String.format(Locale.US, "%.0f", detected.usableStorageGb)} GB usable (Estimated)",
                    officialValue = "${official.officialStorageOptionsGb.joinToString(" / ")} GB (Estimated tolerance)",
                    led = if (matches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                    isEstimated = true,
                    note = "System A/B partitions and formatting reserve ~8–15% of raw NAND."
                )
            }
            detected.variantStorageGb != null -> {
                val matches = detected.variantStorageGb in official.officialStorageOptionsGb
                SpecCheckRow(
                    field = SpecCheckField.STORAGE,
                    label = SpecCheckField.STORAGE.label,
                    detectedValue = "${detected.variantStorageGb} GB (variant)",
                    officialValue = "${official.officialStorageOptionsGb.joinToString(" / ")} GB",
                    led = if (matches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                    note = "Usable storage unreadable — compared the marketed variant instead."
                )
            }
            else -> SpecCheckRow(
                field = SpecCheckField.STORAGE,
                label = SpecCheckField.STORAGE.label,
                detectedValue = "Unknown",
                officialValue = "${official.officialStorageOptionsGb.joinToString(" / ")} GB",
                led = SpecCheckLed.UNKNOWN
            )
        }
        val chipsetRow = if (detected.chipset.isNullOrBlank()) {
            SpecCheckRow(
                field = SpecCheckField.CHIPSET,
                label = SpecCheckField.CHIPSET.label,
                detectedValue = "Unknown",
                officialValue = official.chipset,
                led = SpecCheckLed.UNKNOWN
            )
        } else {
            SpecCheckRow(
                field = SpecCheckField.CHIPSET,
                label = SpecCheckField.CHIPSET.label,
                detectedValue = detected.chipset,
                officialValue = official.chipset,
                led = if (chipsetMatches(detected.chipset, official.chipset)) {
                    SpecCheckLed.MATCH
                } else {
                    SpecCheckLed.DIFFERENT
                }
            )
        }
        val displayRow = run {
            val detectedPair = if (detected.displayWidthPx != null && detected.displayHeightPx != null) {
                minOf(detected.displayWidthPx, detected.displayHeightPx) to
                    maxOf(detected.displayWidthPx, detected.displayHeightPx)
            } else {
                null
            }
            val officialPair = resolutionPair(official.displayResolution)
            val detectedText = if (detectedPair != null) {
                val refreshText = detected.maxRefreshHz?.let { " · $it Hz max" } ?: ""
                "${detected.displayWidthPx} × ${detected.displayHeightPx}$refreshText"
            } else {
                "Unknown"
            }
            val officialText =
                "${official.displayResolution} · ${official.refreshRatesHz.joinToString("/")} Hz"
            when {
                detectedPair == null || officialPair == null -> SpecCheckRow(
                    field = SpecCheckField.DISPLAY,
                    label = SpecCheckField.DISPLAY.label,
                    detectedValue = detectedText,
                    officialValue = officialText,
                    led = SpecCheckLed.UNKNOWN
                )
                detectedPair != officialPair -> SpecCheckRow(
                    field = SpecCheckField.DISPLAY,
                    label = SpecCheckField.DISPLAY.label,
                    detectedValue = detectedText,
                    officialValue = officialText,
                    led = SpecCheckLed.DIFFERENT
                )
                detected.maxRefreshHz != null &&
                    detected.maxRefreshHz !in official.refreshRatesHz -> SpecCheckRow(
                    field = SpecCheckField.DISPLAY,
                    label = SpecCheckField.DISPLAY.label,
                    detectedValue = detectedText,
                    officialValue = officialText,
                    led = SpecCheckLed.DIFFERENT,
                    note = "Resolution matches, but the highest refresh rate " +
                        "(${detected.maxRefreshHz} Hz) is not an official rate."
                )
                else -> SpecCheckRow(
                    field = SpecCheckField.DISPLAY,
                    label = SpecCheckField.DISPLAY.label,
                    detectedValue = detectedText,
                    officialValue = officialText,
                    led = SpecCheckLed.MATCH,
                    note = if (detected.maxRefreshHz == null) "Refresh rate unknown." else null
                )
            }
        }
        val batteryRow = when (val detBat = detected.batteryCapacityMah) {
            null -> SpecCheckRow(
                field = SpecCheckField.BATTERY_CAPACITY,
                label = SpecCheckField.BATTERY_CAPACITY.label,
                detectedValue = "Unknown",
                officialValue = "%,d mAh".format(Locale.US, official.batteryCapacityMah),
                led = SpecCheckLed.UNKNOWN,
                note = "Battery gauge does not report a design capacity on this phone."
            )
            else -> SpecCheckRow(
                field = SpecCheckField.BATTERY_CAPACITY,
                label = SpecCheckField.BATTERY_CAPACITY.label,
                detectedValue = "%,d mAh".format(Locale.US, detBat),
                officialValue = "%,d mAh".format(Locale.US, official.batteryCapacityMah),
                led = if (batteryMatches(detBat, official.batteryCapacityMah)) {
                    SpecCheckLed.MATCH
                } else {
                    SpecCheckLed.DIFFERENT
                },
                note = "Detected value is the gauge's design capacity (sysfs), not the spec sheet."
            )
        }
        val camerasRow = when (val detCam = detected.cameraCount) {
            null -> SpecCheckRow(
                field = SpecCheckField.CAMERAS,
                label = SpecCheckField.CAMERAS.label,
                detectedValue = "Unknown",
                officialValue = "${official.cameraCount} sensors",
                led = SpecCheckLed.UNKNOWN
            )
            else -> SpecCheckRow(
                field = SpecCheckField.CAMERAS,
                label = SpecCheckField.CAMERAS.label,
                detectedValue = "$detCam sensors",
                officialValue = "${official.cameraCount} sensors",
                led = if (detCam == official.cameraCount) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT
            )
        }
        val nfcRow = when (val detNfc = detected.hasNfc) {
            null -> SpecCheckRow(
                field = SpecCheckField.NFC,
                label = SpecCheckField.NFC.label,
                detectedValue = "Unknown",
                officialValue = if (official.hasNfc) "Supported" else "Absent",
                led = SpecCheckLed.UNKNOWN
            )
            else -> SpecCheckRow(
                field = SpecCheckField.NFC,
                label = SpecCheckField.NFC.label,
                detectedValue = if (detNfc) "Supported" else "Absent",
                officialValue = if (official.hasNfc) "Supported" else "Absent",
                led = if (detNfc == official.hasNfc) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT
            )
        }
        val fiveGRow = when (val det5g = detected.has5g) {
            null -> SpecCheckRow(
                field = SpecCheckField.FIVE_G,
                label = SpecCheckField.FIVE_G.label,
                detectedValue = "Unknown",
                officialValue = if (official.has5g) "NR 5G Capable" else "4G LTE only",
                led = SpecCheckLed.UNKNOWN
            )
            else -> SpecCheckRow(
                field = SpecCheckField.FIVE_G,
                label = SpecCheckField.FIVE_G.label,
                detectedValue = if (det5g) "NR 5G Capable" else "4G LTE only",
                officialValue = if (official.has5g) "NR 5G Capable" else "4G LTE only",
                led = if (det5g == official.has5g) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT
            )
        }
        return listOf(ramRow, storageRow, chipsetRow, displayRow, batteryRow, camerasRow, nfcRow, fiveGRow)
    }

    private fun normalizeToken(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
}
