package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.AppPermissionKind

/**
 * W10.6 — one row of the Permissions center / onboarding primer.
 *
 * Pure data: the status is computed from the live [PermissionManager]
 * (AppOps / checkSelfPermission / PackageManager), never from the
 * stored DataStore booleans in [com.shabab.rubidium.data.model.InstrumentPreferences]
 * — those flags only ever recorded that a rationale screen was tapped,
 * so the old center could show "Granted" for a permission Android had
 * revoked. [granted] here is the real, current answer.
 *
 * [grantAction] is what the Grant button does: runtime permissions are
 * requested in-app, everything else opens the exact system screen
 * (special access can only be granted there). A revoked row's button
 * therefore reads "Open settings", a runtime row's reads "Grant".
 */
sealed interface PermissionGrantAction {
    /** Open the system screen that grants this special access. */
    data class SpecialSettings(val kind: AppPermissionKind) : PermissionGrantAction

    /** Request these runtime permissions in-app. */
    data class RuntimeRequest(val permissions: List<String>) : PermissionGrantAction

    /** Open the app's page in system Settings (permanently denied runtime). */
    data object AppSettings : PermissionGrantAction

    /** Open the "Install unknown apps" screen for this app. */
    data object ManageUnknownAppSources : PermissionGrantAction
}

data class PermissionRowState(
    val id: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val grantAction: PermissionGrantAction,
    /** Button label when not granted: "Grant" (in-app request) or "Open settings". */
    val grantLabel: String
)

/**
 * Builds the full Permissions-center row list in display order:
 * the four special-access kinds first, then the runtime permissions
 * (Location, Nearby devices, Bluetooth, Phone state, Camera,
 * Microphone, Activity recognition) and Install unknown apps.
 *
 * Pure — the three lambdas are the only Android touchpoints, so this
 * is unit-testable without Robolectric. [specialGranted] and
 * [runtimeGranted] come from [PermissionManager]; the Bluetooth row
 * is granted only when both SCAN and CONNECT are granted, and the
 * Location row is granted when either fine or coarse location is.
 */
fun buildPermissionRows(
    specialGranted: (AppPermissionKind) -> Boolean,
    runtimeGranted: (String) -> Boolean,
    canInstallUnknownApps: Boolean
): List<PermissionRowState> {
    val rows = mutableListOf<PermissionRowState>()
    AppPermissionKind.entries.forEach { kind ->
        val granted = specialGranted(kind)
        rows += PermissionRowState(
            id = "special_${kind.name.lowercase()}",
            title = kind.title,
            description = kind.description,
            granted = granted,
            grantAction = PermissionGrantAction.SpecialSettings(kind),
            grantLabel = "Open settings"
        )
    }
    val fine = runtimeGranted(android.Manifest.permission.ACCESS_FINE_LOCATION)
    val coarse = runtimeGranted(android.Manifest.permission.ACCESS_COARSE_LOCATION)
    rows += PermissionRowState(
        id = "runtime_location",
        title = "Location",
        description = "Precise location for Wi-Fi scans, GNSS and the location Lab module.",
        granted = fine || coarse,
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            )
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "runtime_nearby_wifi",
        title = "Nearby devices",
        description = "Nearby Wi-Fi devices access, so Wi-Fi scans can show network names.",
        granted = runtimeGranted(android.Manifest.permission.NEARBY_WIFI_DEVICES),
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(android.Manifest.permission.NEARBY_WIFI_DEVICES)
        ),
        grantLabel = "Grant"
    )
    val btScan = runtimeGranted(android.Manifest.permission.BLUETOOTH_SCAN)
    val btConnect = runtimeGranted(android.Manifest.permission.BLUETOOTH_CONNECT)
    rows += PermissionRowState(
        id = "runtime_bluetooth",
        title = "Bluetooth",
        description = "Bluetooth scans and device details for the Bluetooth Lab module.",
        granted = btScan && btConnect,
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT
            )
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "runtime_phone_state",
        title = "Phone state",
        description = "Phone state for SIM, network and call-related diagnostics.",
        granted = runtimeGranted(android.Manifest.permission.READ_PHONE_STATE),
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(android.Manifest.permission.READ_PHONE_STATE)
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "runtime_camera",
        title = "Camera",
        description = "Camera tests and the camera Lab module.",
        granted = runtimeGranted(android.Manifest.permission.CAMERA),
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(android.Manifest.permission.CAMERA)
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "runtime_microphone",
        title = "Microphone",
        description = "Microphone tests, the sound meter and the acoustic loopback.",
        granted = runtimeGranted(android.Manifest.permission.RECORD_AUDIO),
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(android.Manifest.permission.RECORD_AUDIO)
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "runtime_activity_recognition",
        title = "Activity recognition",
        description = "Step-counter test and activity-based diagnostics.",
        granted = runtimeGranted(android.Manifest.permission.ACTIVITY_RECOGNITION),
        grantAction = PermissionGrantAction.RuntimeRequest(
            listOf(android.Manifest.permission.ACTIVITY_RECOGNITION)
        ),
        grantLabel = "Grant"
    )
    rows += PermissionRowState(
        id = "install_unknown_apps",
        title = "Install unknown apps",
        description = "Lets the APK inspector install backed-up APKs through the system installer.",
        granted = canInstallUnknownApps,
        grantAction = PermissionGrantAction.ManageUnknownAppSources,
        grantLabel = "Open settings"
    )
    return rows
}
