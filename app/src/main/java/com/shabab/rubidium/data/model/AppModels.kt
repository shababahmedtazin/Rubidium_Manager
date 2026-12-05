package com.shabab.rubidium.data.model

enum class AppFilter(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    RECENT("Recent"),
    LARGEST("Largest"),
    BATTERY_HUNGRY("Battery-hungry"),
    DATA_HUNGRY("Data-hungry"),
    UNUSED_30D("Unused 30d")
}

enum class AppScopeTab(val label: String) {
    USER("User"),
    SYSTEM("System"),
    ALL("All")
}

enum class AppChipFilter(val label: String) {
    LARGEST("Largest"),
    NEWEST("Newest"),
    TARGET_SDK("Target SDK"),
    DEBUGGABLE("Debuggable")
}

enum class AppSortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    UPDATED("Updated"),
    TARGET_SDK("Target SDK"),
    LAST_USED("Last used")
}

enum class AppDetailTab(val label: String) {
    OVERVIEW("Overview"),
    SIGNING("Signing"),
    PERMISSIONS("Permissions"),
    COMPONENTS("Components"),
    STORAGE("Storage"),
    LIBRARIES("Libraries")
}

enum class AppPermissionRisk(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

data class AppPermissionEntry(
    val id: String,
    val group: String,
    val name: String,
    val risk: AppPermissionRisk,
    val granted: Boolean
)

data class AppSigningInfo(
    val schemeFlags: List<String>,
    val algorithm: String,
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validTo: String,
    val sha256Fingerprint: String,
    val sha1Fingerprint: String
)

data class AppComponentEntry(
    val name: String,
    val exported: Boolean
)

data class AppComponentsInfo(
    val activities: List<AppComponentEntry>,
    val services: List<AppComponentEntry>,
    val receivers: List<AppComponentEntry>,
    val providers: List<AppComponentEntry>
) {
    val totalCount: Int
        get() = activities.size + services.size + receivers.size + providers.size
}

data class AppRecord(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Int,
    val isSystem: Boolean,
    val isRecentlyUpdated: Boolean,
    val installedMillis: Long,
    val updatedMillis: Long,
    val lastUsedMillis: Long,
    val apkSizeBytes: Long,
    val dataSizeBytes: Long,
    val cacheSizeBytes: Long,
    val batteryPercentToday: Float,
    val battery7d: List<Float>,
    val batteryForegroundFraction: Float,
    val wifiMbToday: Float,
    val mobileMbToday: Float,
    val wifi30dMb: List<Float>,
    val mobile30dMb: List<Float>,
    val dailyDataRank: Int,
    val permissions: List<AppPermissionEntry>,
    val hueIndex: Int,
    val minSdk: Int,
    val targetSdk: Int,
    val installerSource: String,
    val apkPath: String,
    val isDebuggable: Boolean,
    val signing: AppSigningInfo,
    val components: AppComponentsInfo,
    val nativeAbis: List<String>,
    val nativeLibraries: List<String>
) {
    val totalSizeBytes: Long
        get() = apkSizeBytes + dataSizeBytes + cacheSizeBytes

    val totalDataTodayMb: Float
        get() = wifiMbToday + mobileMbToday
}

enum class UsagePeriod(val label: String, val scale: Float) {
    TODAY("Today", 1f),
    WEEK("7d", 6.2f),
    MONTH("30d", 24.5f)
}

enum class UsageNetworkFilter(val label: String) {
    WIFI("Wi-Fi"),
    MOBILE("Mobile")
}

enum class BackupDestination(val label: String) {
    INTERNAL("Internal Vault"),
    SD_CARD("SD Card"),
    CLOUD("Cloud Drive")
}

enum class BackupFrequency(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

data class AppBackupRecord(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val sizeBytes: Long,
    val backedUpMillis: Long,
    val includesSplits: Boolean,
    val destination: BackupDestination,
    val hueIndex: Int
)

data class BackupProgressState(
    val currentAppName: String,
    val completed: Int,
    val total: Int,
    val isDone: Boolean = false
)

data class AutoBackupSchedule(
    val enabled: Boolean = true,
    val frequency: BackupFrequency = BackupFrequency.WEEKLY,
    val destination: BackupDestination = BackupDestination.INTERNAL
)

data class AppUndoToken(
    val id: String,
    val removedApps: List<AppRecord>
)

data class BackupUndoToken(
    val id: String,
    val removedBackups: List<AppBackupRecord>
)
