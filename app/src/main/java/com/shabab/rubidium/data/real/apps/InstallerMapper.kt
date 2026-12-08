package com.shabab.rubidium.data.real.apps

import org.json.JSONObject

/**
 * W7.2 — installer-source mapper. The table ships in
 * `assets/installers.json` (loaded by RealAppRepository, overridable
 * without a code change); [BUILTIN_TABLE] is the fallback when the asset
 * cannot be read. Unknown installers pass through verbatim (never guessed);
 * a null installer means the package came from ADB/sideload with no
 * recorded source.
 */
object InstallerMapper {

    val BUILTIN_TABLE: Map<String, String> = mapOf(
        "com.android.vending" to "Google Play",
        "com.sec.android.app.samsungapps" to "Galaxy Store",
        "com.xiaomi.mipicks" to "GetApps",
        "com.amazon.venezia" to "Amazon Appstore",
        "com.huawei.appmarket" to "AppGallery",
        "com.android.packageinstaller" to "Installed from a file",
        "com.google.android.packageinstaller" to "Installed from a file"
    )

    const val UNKNOWN_INSTALLER_LABEL: String = "Unknown / ADB"

    /** Parse the installers.json asset (flat string→string object). */
    fun parseTable(jsonText: String): Map<String, String> {
        if (jsonText.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(jsonText)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "")
                if (value.isNotBlank()) out[key] = value
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun mapInstaller(installingPackageName: String?, table: Map<String, String> = BUILTIN_TABLE): String {
        if (installingPackageName == null) return UNKNOWN_INSTALLER_LABEL
        return table[installingPackageName] ?: installingPackageName
    }
}
