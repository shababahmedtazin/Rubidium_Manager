package com.shabab.rubidium.ui.design.lab

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.PermDeviceInformation
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import com.shabab.rubidium.data.model.LabModuleIcon

fun labModuleVector(icon: LabModuleIcon): ImageVector = when (icon) {
    LabModuleIcon.OVERVIEW -> Icons.Rounded.Dashboard
    LabModuleIcon.SOC -> Icons.Rounded.DeveloperBoard
    LabModuleIcon.GPU -> Icons.Rounded.VideogameAsset
    LabModuleIcon.MEMORY -> Icons.Rounded.Memory
    LabModuleIcon.STORAGE -> Icons.Rounded.SdStorage
    LabModuleIcon.THERMAL -> Icons.Rounded.Thermostat
    LabModuleIcon.DEVICE_ID -> Icons.Rounded.PermDeviceInformation
    LabModuleIcon.OS_BUILD -> Icons.Rounded.SystemUpdate
    LabModuleIcon.DRM -> Icons.Rounded.VerifiedUser
    LabModuleIcon.SECURITY -> Icons.Rounded.Security
    LabModuleIcon.CAMERA -> Icons.Rounded.CameraAlt
    LabModuleIcon.WIFI -> Icons.Rounded.Wifi
    LabModuleIcon.CELLULAR -> Icons.Rounded.CellTower
    LabModuleIcon.BLUETOOTH -> Icons.Rounded.Bluetooth
    LabModuleIcon.NFC_UWB -> Icons.Rounded.Nfc
    LabModuleIcon.GNSS -> Icons.Rounded.SatelliteAlt
    LabModuleIcon.DISPLAY -> Icons.Rounded.DisplaySettings
    LabModuleIcon.SENSORS -> Icons.Rounded.Sensors
    LabModuleIcon.AUDIO -> Icons.Rounded.GraphicEq
    LabModuleIcon.HAPTICS_USB -> Icons.Rounded.Vibration
    LabModuleIcon.COMPONENTS -> Icons.Rounded.ViewModule
    LabModuleIcon.INPUT -> Icons.Rounded.TouchApp
    LabModuleIcon.TESTS -> Icons.Rounded.FactCheck
}

fun maskLabSensitiveValue(raw: String): String {
    val len = raw.trim().length
    return if (len <= 4) "••••" else "•••• •••• •••• •••"
}

fun copyLabTextToClipboard(
    context: Context,
    label: String,
    value: String,
    isSensitive: Boolean = false
) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(label, value)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
}
