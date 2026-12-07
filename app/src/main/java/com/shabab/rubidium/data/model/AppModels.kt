package com.shabab.rubidium.data.model

import androidx.compose.runtime.Immutable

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
    ALL("All"),
    // W7.1 — installed or updated in the last 14 days.
    RECENT("Recent")
}

enum class AppChipFilter(val label: String) {
    LARGEST("Largest"),
    NEWEST("Newest"),
    TARGET_SDK("Target SDK"),
    DEBUGGABLE("Debuggable"),
    // W7.1 — gated on usage access + real usage data (W7.3); until then the
    // tap opens an explainer instead of sorting by invented numbers.
    BATTERY_HUNGRY("Battery-hungry"),
    DATA_HUNGRY("Data-hungry"),
    UNUSED_30D("Unused 30d")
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
    // W7.3 — battery estimate + data usage tabs (need usage access).
    BATTERY("Battery"),
    DATA("Data"),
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

// Fluidity (2026-12-07): @Immutable promises Compose the lists
// (battery7d, wifi30dMb, mobile30dMb, permissions, ...) are never
// mutated in place — the repository rebuilds records with copy().
// Without it the plain List<> fields made AppRecord unstable, so
// every Apps row recomposed on any parent recomposition.
@Immutable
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
    val nativeLibraries: List<String>,
    // W7.3 — 30-day battery share series + today's foreground/service ms
    // (UsageStats estimate). Defaulted so existing constructors keep working.
    val battery30d: List<Float> = emptyList(),
    val foregroundMsToday: Long = 0L,
    val foregroundServiceMsToday: Long = 0L,
    // W7.4 — number of split APKs (ApplicationInfo.splitSourceDirs); 0 = base only.
    val splitCount: Int = 0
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

/**
 * W7.4 — prepared APK files ready to share: FileProvider URIs plus the
 * file names shown in the share sheet.
 */
data class ApkSharePreparation(
    val uris: List<android.net.Uri>,
    val fileNames: List<String>
)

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
    val hueIndex: Int,
    /** W10.2 — versionCode of the backed-up APK (restore pre-checks). */
    val versionCode: Int = 0,
    /** W10.2 — backup folder: SAF tree-document Uri or plain path. */
    val folderUri: String = "",
    /** W10.2 — backup folder name shown on the restore card. */
    val folderName: String = ""
)

data class BackupProgressState(
    val currentAppName: String,
    val completed: Int,
    val total: Int,
    val isDone: Boolean = false,
    /**
     * W10.2 — apps whose copy AND hash verification passed. The
     * "N apps safe" copy uses this, never [completed]/[total].
     */
    val succeeded: Int = 0,
    /** W10.2 — package names that failed (with the reason appended). */
    val failed: List<String> = emptyList()
)

data class AutoBackupSchedule(
    val enabled: Boolean = true,
    val frequency: BackupFrequency = BackupFrequency.WEEKLY,
    val destination: BackupDestination = BackupDestination.INTERNAL,
    /** W10.2 — keep the newest N versions per app (prune the rest). */
    val keepLastVersions: Int = 3,
    /** W10.2 — true = all user apps; false = [selectedPackages] only. */
    val scopeAll: Boolean = true,
    val selectedPackages: Set<String> = emptySet(),
    /** W10.2 — periodic-work constraints (WorkManager). */
    val requireWifi: Boolean = false,
    val requireCharging: Boolean = false
)

/**
 * W10.2 — the backup destination the user picked: either a SAF tree
 * Uri (persisted with takePersistableUriPermission by the UI before
 * it is stored) or a plain path (only with all-files access). No
 * destination ([hasDestination] false) means the Backup screen shows
 * "Choose a backup folder" and Start is refused.
 */
data class BackupDestinationState(
    val folderUri: String? = null,
    val folderName: String? = null,
    val plainPath: String? = null,
    val includeSplits: Boolean = true
) {
    val hasDestination: Boolean get() = folderUri != null || plainPath != null
    val displayName: String get() = folderName ?: plainPath?.substringAfterLast('/') ?: ""
}

data class AppUndoToken(
    val id: String,
    val removedApps: List<AppRecord>
)

data class BackupUndoToken(
    val id: String,
    val removedBackups: List<AppBackupRecord>
)
