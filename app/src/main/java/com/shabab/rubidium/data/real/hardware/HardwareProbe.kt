package com.shabab.rubidium.data.real.hardware

import java.io.File

/**
 * W2.5 — pure helpers for the Overview / Components hardware probe.
 * Every function here is pure Kotlin on text input (or a plain File),
 * so it is unit-tested with fixture strings — no device needed.
 *
 * File-read rule (W2.5 step 5): File(path).takeIf { it.canRead() }
 * ?.readText(), wrapped in runCatching, size-capped at 64 KB.
 */
object HardwareProbe {

    const val MAX_READ_BYTES = 64 * 1024

    /** Size-capped read, or null when the file is unreadable. */
    fun readTextCapped(path: String, maxBytes: Int = MAX_READ_BYTES): String? {
        val file = File(path)
        if (!file.canRead()) return null
        return runCatching {
            file.inputStream().use { stream ->
                stream.readNBytes(maxBytes).toString(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    /** Directory names, or null when the directory is not listable. */
    fun listDirNames(path: String): List<String>? {
        val dir = File(path)
        if (!dir.canRead()) return null
        return runCatching { dir.listFiles()?.map { it.name } }.getOrNull()
    }

    /**
     * First non-blank getprop value whose key contains any needle
     * (case-insensitive), skipping values that are interface names
     * (wlan0, p2p0) or bare flags (true/false/0/1/on/off) — those are
     * not chip names. Pure — unit-tested.
     */
    fun firstPropValue(props: Map<String, String>, vararg needles: String): String? {
        for ((key, value) in props) {
            val clean = value.trim()
            if (clean.isEmpty()) continue
            if (key.lowercase().endsWith(".interface")) continue
            if (clean.matches(Regex("^(wlan|p2p|eth)\\d+$"))) continue
            if (clean.matches(Regex("^(true|false|0|1|on|off)$", RegexOption.IGNORE_CASE))) continue
            if (needles.any { key.contains(it, ignoreCase = true) }) return clean
        }
        return null
    }

    /**
     * "/proc/asound/cards" → card short names.
     * Format: ` 0 [WCD9385        ]: WCD9385 - ...`. Pure — unit-tested.
     */
    fun parseAsoundCards(text: String): List<String> {
        val cardLine = Regex("""^\s*\d+\s+\[\s*([^\]]+?)\s*\]""")
        return text.lineSequence().mapNotNull { line ->
            cardLine.find(line)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }.toList()
    }

    /**
     * "/proc/modules" → loaded module names (first column).
     * Pure — unit-tested.
     */
    fun parseProcModules(text: String): List<String> {
        return text.lineSequence().mapNotNull { line ->
            line.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() }
        }.toList()
    }

    /**
     * "/sys/bus/i2c/devices" entry "2-0049" → ("2", "0049").
     * Returns null for entries that are not bus-address pairs
     * (e.g. "i2c-1", "delete_device"). Pure — unit-tested.
     */
    fun parseI2cEntry(entry: String): Pair<String, String>? {
        val match = Regex("""^(\d+)-([0-9a-fA-F]+)$""").matchEntire(entry.trim())
            ?: return null
        return match.groupValues[1] to match.groupValues[2]
    }

    /** "Detected X of N" summary — count of DETECTED rows over total rows. */
    fun countDetected(isDetected: List<Boolean>): Int = isDetected.count { it }
}
