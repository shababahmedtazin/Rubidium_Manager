package com.shabab.rubidium.data.real.gpu

/**
 * W3.3 — pure GPU string/version parsing. No Android imports, so these
 * run in plain JVM unit tests.
 */
object GpuInfo {

    data class ParsedGlVersion(
        /** e.g. "OpenGL ES 3.2" — or "—" when the string is unparseable. */
        val esVersion: String,
        /**
         * Driver build string (e.g. "V@0615.0 (GIT@...)") — the build
         * date is part of it when the GL_VERSION string carries one.
         * "—" when the string has no driver part.
         */
        val driverBuildAndDate: String
    )

    private val GL_VERSION_REGEX = Regex("^OpenGL ES\\s+(\\d+\\.\\d+)\\s*(.*)$")

    /**
     * Parse a GL_VERSION string such as
     * "OpenGL ES 3.2 V@0615.0 (GIT@4c8a91e, 2026-01-18)".
     * Anything that does not start with "OpenGL ES <major>.<minor>"
     * yields ("—", "—") — never a guessed version.
     */
    fun parseGlVersion(versionString: String): ParsedGlVersion {
        val match = GL_VERSION_REGEX.find(versionString.trim()) ?: return ParsedGlVersion("—", "—")
        val esVersion = "OpenGL ES ${match.groupValues[1]}"
        val driver = match.groupValues[2].trim()
        return ParsedGlVersion(esVersion, driver.ifEmpty { "—" })
    }

    /**
     * Decode a Vulkan feature version int: version =
     * (major<<22) | (minor<<12) | patch.
     */
    fun decodeVulkanVersion(version: Int): String {
        val major = (version shr 22) and 0x3FF
        val minor = (version shr 12) and 0x3FF
        val patch = version and 0xFFF
        return "$major.$minor.$patch"
    }

    /**
     * Decode ActivityManager.deviceConfigurationInfo.reqGlEsVersion,
     * a hex int such as 0x30002 → "3.2".
     */
    fun decodeReqGlEsVersion(hexVersion: Int): String {
        val major = (hexVersion shr 16) and 0xFFFF
        val minor = hexVersion and 0xFFFF
        return "$major.$minor"
    }

    /** Split a space-separated GL_EXTENSIONS string: sorted, de-duplicated. */
    fun parseExtensions(extensionsString: String?): List<String> {
        if (extensionsString.isNullOrBlank()) return emptyList()
        return extensionsString.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
}
