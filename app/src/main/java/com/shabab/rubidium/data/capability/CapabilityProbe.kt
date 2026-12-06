package com.shabab.rubidium.data.capability

import android.app.ActivityManager
import android.app.AppOpsManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.LabAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Slice 0 — capability probe.
 *
 * Probes, on the real phone, which Android APIs / permissions / special access
 * actually work, and records the result as [LabAvailability]. Every probe is
 * wrapped in try/catch: a probe never throws and never crashes the app — a
 * failed probe reports [LabAvailability.Limited] with the reason.
 *
 * The result is written as JSON (see [CapabilitiesReport]) and stored by
 * [CapabilityStore]. The checked-in `docs/capabilities.json` is the unprobed
 * template; the on-device probe fills it in on first launch.
 */
enum class CapabilityId(val label: String) {
    BATTERY("Battery"),
    STORAGE("Storage"),
    MEMORY("Memory"),
    THERMAL("Thermal"),
    CPU_FREQ("CPU frequency files"),
    CPU_STAT("CPU stat"),
    SENSORS("Sensors"),
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
    GNSS("Location / GNSS"),
    TELEPHONY("Telephony"),
    CAMERA("Camera"),
    USAGE_STATS("Usage access"),
    ALL_FILES("All-files access"),
    NOTIFICATIONS("Notifications"),
    WRITE_SETTINGS("Write settings"),
    SHIZUKU("Shizuku"),
    ROOT("Root (su binary)")
}

@Serializable
data class CapabilityResult(
    val id: String,
    val label: String,
    /** "Available" | "NeedsPermission" | "Limited" | "Unsupported" | "Unknown" */
    val status: String,
    val detail: String,
    val checkedAtEpochMs: Long
)

@Serializable
data class CapabilitiesReport(
    val generatedBy: String,
    val generatedAtEpochMs: Long?,
    val deviceModel: String?,
    val androidRelease: String?,
    val sdkInt: Int?,
    val capabilities: List<CapabilityResult>,
    val note: String
)

class CapabilityProbe(private val context: Context) {

    private val appContext = context.applicationContext

    suspend fun probeAll(): List<CapabilityResult> = withContext(Dispatchers.IO) {
        CapabilityId.entries.map { id -> probeOne(id) }
    }

    suspend fun probeReport(): CapabilitiesReport = withContext(Dispatchers.IO) {
        val results = probeAll()
        CapabilitiesReport(
            generatedBy = "Rubidium CapabilityProbe (Slice 0)",
            generatedAtEpochMs = System.currentTimeMillis(),
            deviceModel = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            capabilities = results,
            note = "Probed on device. Unknown = not probed yet. " +
                "W2-W11 slices must respect this file: never fake a value " +
                "for a capability reported Limited or Unsupported."
        )
    }

    fun probeOne(id: CapabilityId): CapabilityResult {
        val now = System.currentTimeMillis()
        val (status, detail) = try {
            runProbe(id)
        } catch (e: Exception) {
            LabAvailability.Limited("Probe failed: ${e.message ?: e.javaClass.simpleName}") to
                "Probe threw ${e.javaClass.simpleName}; treated as Limited, never fatal."
        }
        return CapabilityResult(
            id = id.name,
            label = id.label,
            status = statusName(status),
            detail = detail,
            checkedAtEpochMs = now
        )
    }

    private fun runProbe(id: CapabilityId): Pair<LabAvailability, String> {
        return when (id) {
            CapabilityId.BATTERY -> {
                val intent = appContext.registerReceiver(
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                )
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                if (level >= 0) {
                    LabAvailability.Available to "Sticky battery intent readable (level $level%)."
                } else {
                    LabAvailability.Limited("Battery intent unreadable.") to
                        "ACTION_BATTERY_CHANGED returned no level."
                }
            }

            CapabilityId.STORAGE -> {
                val stat = StatFs(Environment.getDataDirectory().path)
                val total = stat.totalBytes
                if (total > 0) {
                    LabAvailability.Available to "Internal storage readable (${total / 1_000_000_000} GB total)."
                } else {
                    LabAvailability.Limited("StatFs returned no size.") to "StatFs totalBytes is 0."
                }
            }

            CapabilityId.MEMORY -> {
                val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val info = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(info)
                if (info.totalMem > 0) {
                    LabAvailability.Available to "ActivityManager MemoryInfo readable (${info.totalMem / 1_000_000} MB total)."
                } else {
                    LabAvailability.Limited("MemoryInfo returned no total.") to "totalMem is 0."
                }
            }

            CapabilityId.THERMAL -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
                    val status = powerManager.currentThermalStatus
                    LabAvailability.Available to "PowerManager thermal status readable (status=$status)."
                } else {
                    LabAvailability.Limited("Thermal status needs API 29+.") to
                        "SDK ${Build.VERSION.SDK_INT} < 29; battery temperature is the fallback."
                }
            }

            CapabilityId.CPU_FREQ -> {
                val cur = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
                val max = File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")
                when {
                    cur.canRead() -> LabAvailability.Available to "cpufreq scaling_cur_freq readable."
                    max.canRead() -> LabAvailability.Limited("Only cpuinfo_max_freq readable.") to
                        "Current frequency not readable; max frequency is."
                    else -> LabAvailability.Limited("cpufreq files not readable.") to
                        "No cpufreq file readable under /sys/devices/system/cpu/cpu0/cpufreq/."
                }
            }

            CapabilityId.CPU_STAT -> {
                val stat = File("/proc/stat")
                if (stat.canRead()) {
                    val first = runCatching { stat.bufferedReader().useLines { it.firstOrNull() } }.getOrNull()
                    if (first != null && first.startsWith("cpu ")) {
                        LabAvailability.Available to "/proc/stat readable."
                    } else {
                        LabAvailability.Limited("/proc/stat unreadable content.") to
                            "/proc/stat readable but has no cpu line."
                    }
                } else {
                    LabAvailability.Limited("/proc/stat blocked.") to
                        "SELinux blocks /proc/stat on this device; CPU load cannot be read."
                }
            }

            CapabilityId.SENSORS -> {
                val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
                val count = sensorManager.getSensorList(Sensor.TYPE_ALL).size
                if (count > 0) {
                    LabAvailability.Available to "$count sensors listed."
                } else {
                    LabAvailability.Unsupported to "SensorManager lists no sensors."
                }
            }

            CapabilityId.WIFI -> {
                val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wifiManager != null) {
                    LabAvailability.Available to "WifiManager present."
                } else {
                    LabAvailability.Unsupported to "No WifiManager on this device."
                }
            }

            CapabilityId.BLUETOOTH -> {
                val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = bluetoothManager?.adapter
                if (adapter != null) {
                    LabAvailability.Available to "Bluetooth adapter present."
                } else {
                    LabAvailability.Unsupported to "No Bluetooth adapter on this device."
                }
            }

            CapabilityId.GNSS -> {
                val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val providers = locationManager.allProviders
                if (providers.contains(LocationManager.GPS_PROVIDER)) {
                    LabAvailability.Available to "GPS provider present."
                } else {
                    LabAvailability.Unsupported to "No GPS provider (providers=$providers)."
                }
            }

            CapabilityId.TELEPHONY -> {
                val telephonyManager = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                if (telephonyManager == null) {
                    return LabAvailability.Unsupported to "No TelephonyManager on this device."
                }
                if (ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.READ_PHONE_STATE) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    LabAvailability.Available to "READ_PHONE_STATE granted."
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "READ_PHONE_STATE",
                        reason = "Telephony details need the phone-state permission.",
                        worksWithoutIt = "Device identity from Build fields still works."
                    ) to "READ_PHONE_STATE not granted."
                }
            }

            CapabilityId.CAMERA -> {
                val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
                if (manager == null) {
                    LabAvailability.Unsupported to "No CameraManager on this device."
                } else {
                    val count = runCatching { manager.cameraIdList.size }.getOrDefault(0)
                    if (count > 0) {
                        LabAvailability.Available to "$count camera(s) listed."
                    } else {
                        LabAvailability.Unsupported to "CameraManager lists no cameras."
                    }
                }
            }

            CapabilityId.USAGE_STATS -> {
                val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val mode = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    appContext.packageName
                )
                if (mode == AppOpsManager.MODE_ALLOWED) {
                    LabAvailability.Available to "Usage access granted."
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "PACKAGE_USAGE_STATS",
                        reason = "Per-app battery/data estimates need usage access.",
                        worksWithoutIt = "Device-level totals still work."
                    ) to "Usage access not granted (mode=$mode)."
                }
            }

            CapabilityId.ALL_FILES -> {
                if (Environment.isExternalStorageManager()) {
                    LabAvailability.Available to "All-files access granted."
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "MANAGE_EXTERNAL_STORAGE",
                        reason = "Full file browser, clean and duplicates need all-files access.",
                        worksWithoutIt = "MediaStore-scoped files still work."
                    ) to "All-files access not granted."
                }
            }

            CapabilityId.NOTIFICATIONS -> {
                if (NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
                    LabAvailability.Available to "Notifications enabled."
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "POST_NOTIFICATIONS",
                        reason = "Battery monitor and alarms post notifications.",
                        worksWithoutIt = "In-app battery screens still work."
                    ) to "Notifications not enabled."
                }
            }

            CapabilityId.WRITE_SETTINGS -> {
                if (Settings.System.canWrite(appContext)) {
                    LabAvailability.Available to "Write-settings granted."
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "WRITE_SETTINGS",
                        reason = "Display calibration and brightness presets need write-settings.",
                        worksWithoutIt = "Display read-only info still works."
                    ) to "Write-settings not granted."
                }
            }

            CapabilityId.SHIZUKU -> {
                val installed = runCatching {
                    @Suppress("DEPRECATION")
                    appContext.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
                    true
                }.getOrDefault(false)
                if (installed) {
                    LabAvailability.Available to "Shizuku app installed (binder state checked by W11.1)."
                } else {
                    LabAvailability.Limited("Shizuku app not installed.") to
                        "Shizuku-gated tiles stay locked until the Shizuku app is installed."
                }
            }

            CapabilityId.ROOT -> {
                val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")
                val found = suPaths.firstOrNull { File(it).exists() }
                if (found != null) {
                    LabAvailability.Available to "su binary present at $found (root features are NOT built)."
                } else {
                    LabAvailability.Unsupported to "No su binary found; root features stay locked by design."
                }
            }
        }
    }

    companion object {
        fun statusName(status: LabAvailability): String = when (status) {
            LabAvailability.Available -> "Available"
            is LabAvailability.NeedsPermission -> "NeedsPermission"
            is LabAvailability.Limited -> "Limited"
            LabAvailability.Unsupported -> "Unsupported"
        }

        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
        }

        fun reportToJson(report: CapabilitiesReport): String = json.encodeToString(report)

        fun jsonToReport(raw: String): CapabilitiesReport = json.decodeFromString(raw)

        /** The checked-in template: every capability "Unknown" until the on-device probe runs. */
        fun unprobedReport(): CapabilitiesReport {
            val now = System.currentTimeMillis()
            return CapabilitiesReport(
                generatedBy = "Rubidium CapabilityProbe (Slice 0) — template, not yet probed",
                generatedAtEpochMs = null,
                deviceModel = null,
                androidRelease = null,
                sdkInt = null,
                capabilities = CapabilityId.entries.map { id ->
                    CapabilityResult(
                        id = id.name,
                        label = id.label,
                        status = "Unknown",
                        detail = "Not probed yet. Run the app on the Nothing Phone (4a); " +
                            "the probe fills this in on first launch.",
                        checkedAtEpochMs = now
                    )
                },
                note = "Template only. Statuses become Available / NeedsPermission / " +
                    "Limited / Unsupported after the first on-device probe run. " +
                    "W2-W11 slices must respect this file: never fake a value " +
                    "for a capability reported Limited or Unsupported."
            )
        }
    }
}
