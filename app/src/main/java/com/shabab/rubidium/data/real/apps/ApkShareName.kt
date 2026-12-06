package com.shabab.rubidium.data.real.apps

/**
 * W7.4 — safe file names for shared APKs
 * (cacheDir/share/<label>_<version>.apk).
 *
 * Pure: unit-tested in ApkShareNameTest.
 */
object ApkShareName {

    private const val MAX_SEGMENT_LENGTH = 64

    /**
     * Keep letters, digits, dot, dash and underscore; every other character
     * becomes "_". Collapses runs of "_", trims leading/trailing "_" and
     * ".", caps the length, and falls back to "app" for an empty result.
     */
    fun sanitize(segment: String): String {
        val cleaned = segment
            .map { ch ->
                if (ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_') ch else '_'
            }
            .joinToString("")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
        return cleaned.take(MAX_SEGMENT_LENGTH).trimEnd('_', '.').ifEmpty { "app" }
    }

    fun shareFileName(label: String, version: String): String =
        "${sanitize(label)}_${sanitize(version)}.apk"
}
