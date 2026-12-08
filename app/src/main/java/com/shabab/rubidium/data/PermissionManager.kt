package com.shabab.rubidium.data

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.LabAvailability

/**
 * Slice 0 — central permission explainer/binder.
 *
 * One place that knows, for every permission the app uses:
 * - whether it is granted right now ([specialAccessStatus] / [isRuntimeGranted]),
 * - what still works without it (the [LabAvailability.NeedsPermission.worksWithoutIt] text),
 * - which system screen grants it ([settingsIntent]).
 *
 * This replaces ad-hoc permission checks scattered across screens. Screens keep
 * owning their explainer UI (PermissionExplanationScreen); they ask this class
 * for status and for the Intent to open.
 *
 * Never throws for an unknown kind: unknown input reports Limited.
 */
class PermissionManager(private val context: Context) {

    private val appContext = context.applicationContext

    /** Runtime (install-time / dangerous) permissions the app requests. */
    enum class RuntimePermission(val permission: String, val whyNeeded: String) {
        CAMERA(
            android.Manifest.permission.CAMERA,
            "Camera tests and the camera Lab module need camera access."
        ),
        RECORD_AUDIO(
            android.Manifest.permission.RECORD_AUDIO,
            "Microphone tests, the sound meter and the acoustic loopback need microphone access."
        ),
        FINE_LOCATION(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            "Wi-Fi scans, GNSS and the location Lab module need precise location."
        ),
        COARSE_LOCATION(
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            "Wi-Fi scans and nearby-device features need approximate location."
        ),
        NEARBY_WIFI_DEVICES(
            android.Manifest.permission.NEARBY_WIFI_DEVICES,
            "Android needs this to show Wi-Fi names — the Wi-Fi Lab module and analyzer need nearby-Wi-Fi-devices access to list surrounding networks."
        ),
        BLUETOOTH_SCAN(
            android.Manifest.permission.BLUETOOTH_SCAN,
            "Bluetooth scans need Bluetooth-scan access."
        ),
        BLUETOOTH_CONNECT(
            android.Manifest.permission.BLUETOOTH_CONNECT,
            "Bluetooth device details need Bluetooth-connect access."
        ),
        PHONE_STATE(
            android.Manifest.permission.READ_PHONE_STATE,
            "SIM, network and call-related diagnostics need phone-state access."
        ),
        ACTIVITY_RECOGNITION(
            android.Manifest.permission.ACTIVITY_RECOGNITION,
            "The step-counter test needs activity-recognition access."
        ),
        POST_NOTIFICATIONS(
            android.Manifest.permission.POST_NOTIFICATIONS,
            "The battery monitor and alarms post notifications."
        ),
        READ_MEDIA_IMAGES(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            "The Limited file index reads your photos through MediaStore when all-files access is off."
        ),
        READ_MEDIA_VIDEO(
            android.Manifest.permission.READ_MEDIA_VIDEO,
            "The Limited file index reads your videos through MediaStore when all-files access is off."
        ),
        READ_MEDIA_AUDIO(
            android.Manifest.permission.READ_MEDIA_AUDIO,
            "The Limited file index reads your audio through MediaStore when all-files access is off."
        )
    }

    fun isRuntimeGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun isRuntimeGranted(kind: RuntimePermission): Boolean =
        isRuntimeGranted(kind.permission)

    fun runtimeStatus(kind: RuntimePermission): LabAvailability =
        if (isRuntimeGranted(kind)) {
            LabAvailability.Available
        } else {
            LabAvailability.NeedsPermission(
                permissionType = kind.permission,
                reason = kind.whyNeeded,
                worksWithoutIt = "This feature stays locked; the rest of the app still works."
            )
        }

    /** Status of a special-access kind (usage access, all-files, notifications, write settings). */
    fun specialAccessStatus(kind: AppPermissionKind): LabAvailability = when (kind) {
        AppPermissionKind.USAGE_ACCESS -> {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                appContext.packageName
            )
            if (mode == AppOpsManager.MODE_ALLOWED) {
                LabAvailability.Available
            } else {
                LabAvailability.NeedsPermission(
                    permissionType = "PACKAGE_USAGE_STATS",
                    reason = kind.whyNeeded,
                    worksWithoutIt = "Device-level totals still work."
                )
            }
        }

        AppPermissionKind.ALL_FILES -> {
            if (Environment.isExternalStorageManager()) {
                LabAvailability.Available
            } else {
                LabAvailability.NeedsPermission(
                    permissionType = "MANAGE_EXTERNAL_STORAGE",
                    reason = kind.whyNeeded,
                    worksWithoutIt = "MediaStore-scoped files still work."
                )
            }
        }

        AppPermissionKind.NOTIFICATIONS -> {
            if (NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
                LabAvailability.Available
            } else {
                LabAvailability.NeedsPermission(
                    permissionType = "POST_NOTIFICATIONS",
                    reason = kind.whyNeeded,
                    worksWithoutIt = "In-app battery screens still work."
                )
            }
        }

        AppPermissionKind.WRITE_SETTINGS -> {
            if (Settings.System.canWrite(appContext)) {
                LabAvailability.Available
            } else {
                LabAvailability.NeedsPermission(
                    permissionType = "WRITE_SETTINGS",
                    reason = kind.whyNeeded,
                    worksWithoutIt = "Display read-only info still works."
                )
            }
        }
    }

    fun isSpecialAccessGranted(kind: AppPermissionKind): Boolean =
        specialAccessStatus(kind) is LabAvailability.Available

    /**
     * W10.6 — "Install unknown apps" (REQUEST_INSTALL_PACKAGES): the
     * APK inspector / backup restore installs through the system
     * PackageInstaller, which only proceeds when the user allowed
     * installs from this app.
     */
    fun canInstallUnknownApps(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    /** The app's page in system Settings (for permanently denied runtime permissions). */
    fun appSettingsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${appContext.packageName}")
    )

    /** The "Install unknown apps" screen for this app. */
    fun installUnknownAppsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${appContext.packageName}")
    )

    /**
     * W10.6 — the full Permissions-center row list with REAL, current
     * status (AppOps / checkSelfPermission / PackageManager). This is
     * what the Settings center and the onboarding primer display; the
     * stored DataStore booleans are no longer a source of truth.
     */
    fun permissionRows(): List<PermissionRowState> =
        buildPermissionRows(
            specialGranted = ::isSpecialAccessGranted,
            runtimeGranted = ::isRuntimeGranted,
            canInstallUnknownApps = canInstallUnknownApps()
        )

    /**
     * The system screen that grants this special-access kind, or null if the
     * device has no such screen. Callers should resolve the Intent before
     * starting it.
     */
    fun settingsIntent(kind: AppPermissionKind): Intent? = when (kind) {
        AppPermissionKind.USAGE_ACCESS ->
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

        AppPermissionKind.ALL_FILES ->
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${appContext.packageName}")
            )

        AppPermissionKind.NOTIFICATIONS ->
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            }

        AppPermissionKind.WRITE_SETTINGS ->
            Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${appContext.packageName}")
            )
    }
}
