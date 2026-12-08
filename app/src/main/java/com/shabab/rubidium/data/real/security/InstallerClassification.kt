package com.shabab.rubidium.data.real.security

/**
 * W7.5 — installer classification for the sideload audit.
 *
 * Pure: unit-tested in InstallerClassificationTest.
 *
 * Categories (from the W7.5 prompt): Play / Other store / Installed from
 * file (packageinstaller) / ADB-unknown (installer null) / System.
 * The known-store set comes from the installer table
 * (`assets/installers.json` via InstallerMapper, builtin fallback) so a
 * store added to the asset is classified without a code change.
 */
enum class InstallOriginCategory(val label: String) {
    PLAY_STORE("Play Store"),
    OTHER_STORE("Other store"),
    INSTALLED_FROM_FILE("Installed from file"),
    ADB_OR_UNKNOWN("ADB / Unknown"),
    SYSTEM("System")
}

object InstallerClassification {

    const val PLAY_STORE_PACKAGE = "com.android.vending"
    const val ADB_SHELL_PACKAGE = "com.android.shell"

    val PACKAGE_INSTALLER_PACKAGES: Set<String> = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller"
    )

    /**
     * [isSystemApp] means a pure system app (FLAG_SYSTEM without
     * FLAG_UPDATED_SYSTEM_APP). Updated system apps are classified by
     * their installer instead — they were (re)installed like user apps.
     */
    fun classifyInstaller(
        installerPackage: String?,
        isSystemApp: Boolean,
        knownAltStores: Set<String> = emptySet()
    ): InstallOriginCategory {
        if (isSystemApp) return InstallOriginCategory.SYSTEM
        return when {
            installerPackage == PLAY_STORE_PACKAGE -> InstallOriginCategory.PLAY_STORE
            installerPackage != null && installerPackage in PACKAGE_INSTALLER_PACKAGES ->
                InstallOriginCategory.INSTALLED_FROM_FILE
            installerPackage == ADB_SHELL_PACKAGE -> InstallOriginCategory.ADB_OR_UNKNOWN
            installerPackage.isNullOrBlank() -> InstallOriginCategory.ADB_OR_UNKNOWN
            installerPackage in knownAltStores -> InstallOriginCategory.OTHER_STORE
            else -> InstallOriginCategory.OTHER_STORE
        }
    }

    /** A well-known app (see assets/known_apps.json) installed outside any store. */
    fun isKnownAppOutsideStore(
        packageName: String,
        origin: InstallOriginCategory,
        knownApps: Set<String>
    ): Boolean {
        if (packageName !in knownApps) return false
        return origin != InstallOriginCategory.PLAY_STORE &&
            origin != InstallOriginCategory.OTHER_STORE &&
            origin != InstallOriginCategory.SYSTEM
    }
}
