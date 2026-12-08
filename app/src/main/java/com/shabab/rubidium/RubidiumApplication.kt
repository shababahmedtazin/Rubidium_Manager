package com.shabab.rubidium

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.StrictMode
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.DataStorePreferencesRepository
import com.shabab.rubidium.data.capability.CapabilityProbe
import com.shabab.rubidium.data.capability.CapabilityStore
import com.shabab.rubidium.data.real.battery.alarms.AlarmNotifications
import com.shabab.rubidium.data.real.usage.DataUsageNotifications
import com.shabab.rubidium.data.real.work.AutoCleanNotifications
import com.shabab.rubidium.data.real.work.WorkScheduler
import com.shabab.rubidium.data.service.BatteryMonitorController
import com.shabab.rubidium.ui.lab.tests.cleanupStaleStorageBenchFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * Slice 0 — Application class.
 *
 * Owns what needs to exist before any screen:
 * - notification channels (battery monitor),
 * - the first capability-probe run (once; result persisted by [CapabilityStore]).
 *
 * The battery monitor service restart (if the user left it on) is wired in
 * Slice 0 step 4, when the service exists.
 * * The service locator ([com.shabab.rubidium.data.di.RubidiumContainer]) stays
 * owned by the [RubidiumApp] composable — the Application does not hold it.
 */
class RubidiumApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // W10.6 — debug-only StrictMode (penaltyLog, never a crash):
        // main-thread disk/network IO and leaked closables surface in
        // logcat under tag StrictMode so the perf sweep can find them.
        // Release builds never enable it.
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
        createNotificationChannels()
        runCapabilityProbeOnce()
        restartBatteryMonitorIfEnabled()
        // W9.6: re-assert every scheduled job on launch (unique periodic
        // work with UPDATE is idempotent; workers survive a reboot by
        // themselves, this only re-reads the settings that decide
        // whether each job should exist at all).
        applicationScope.launch(Dispatchers.IO) {
            WorkScheduler.ensureAll(applicationContext)
        }
        // W3.5 crash cleanup: a storage benchmark killed mid-run (crash or
        // force-stop) leaves temp files in cacheDir/rubidium_bench/; delete
        // them on the next launch so they never accumulate.
        applicationScope.launch(Dispatchers.IO) {
            runCatching { cleanupStaleStorageBenchFiles(cacheDir) }
        }
        // W7.7: the APK inspector stages picks in cacheDir/inspect/;
        // delete them on the next launch (the screen also deletes them
        // when it is left).
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                com.shabab.rubidium.data.real.apps.cleanupInspectCache(cacheDir)
            }
        }
        // W10.2: restore stages APKs in cacheDir/restore/ before
        // handing them to the PackageInstaller; delete leftovers (e.g.
        // a restore interrupted by a process kill) on the next launch.
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                com.shabab.rubidium.data.real.apps.backup.RealBackupRepository
                    .cleanupRestoreStaging(cacheDir)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val batteryChannel = NotificationChannel(
            BATTERY_MONITOR_CHANNEL_ID,
            "Battery monitor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing battery level and charging state."
            setShowBadge(false)
        }
        manager.createNotificationChannel(batteryChannel)
        // W9.2: posted only when Android refuses the monitor's background
        // start after a reboot — "Tap to start battery monitor".
        val bootChannel = NotificationChannel(
            BATTERY_MONITOR_BOOT_CHANNEL_ID,
            "Monitor start reminder",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Posted when the battery monitor could not restart after a reboot."
            setShowBadge(false)
        }
        manager.createNotificationChannel(bootChannel)
        // W9.3: one channel per alarm delivery mode — channel settings
        // cannot change after creation, so sound/vibrate/both are
        // separate channels and the builder picks by the user's setting.
        val alarmsSoundChannel = NotificationChannel(
            AlarmNotifications.CHANNEL_SOUND_ID,
            "Battery alarms (sound)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Charge limit, low battery and temperature alarms with sound."
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(alarmsSoundChannel)
        val alarmsVibrateChannel = NotificationChannel(
            AlarmNotifications.CHANNEL_VIBRATE_ID,
            "Battery alarms (vibrate)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Charge limit, low battery and temperature alarms with vibration only."
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 300L, 200L, 300L)
            setShowBadge(false)
        }
        manager.createNotificationChannel(alarmsVibrateChannel)
        val alarmsBothChannel = NotificationChannel(
            AlarmNotifications.CHANNEL_BOTH_ID,
            "Battery alarms (sound and vibrate)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Charge limit, low battery and temperature alarms with sound and vibration."
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 300L, 200L, 300L)
            setShowBadge(false)
        }
        manager.createNotificationChannel(alarmsBothChannel)
        // W9.3: the daily overnight summary.
        val reportChannel = NotificationChannel(
            AlarmNotifications.REPORT_CHANNEL_ID,
            "Morning report",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily overnight battery summary."
            setShowBadge(false)
        }
        manager.createNotificationChannel(reportChannel)
        // W9.4: mobile-plan 80% / 100% alerts. Created here (not W9.6)
        // because the screen-open alert check can fire before W9.6's
        // WorkScheduler registers the worker — posting to a missing
        // channel would silently drop the notification.
        val dataAlertsChannel = NotificationChannel(
            DataUsageNotifications.CHANNEL_ID,
            "Data plan alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when mobile data reaches 80% or 100% of the monthly plan."
            setShowBadge(false)
        }
        manager.createNotificationChannel(dataAlertsChannel)
        // W9.6: the scheduled auto-clean summary.
        val autoCleanChannel = NotificationChannel(
            AutoCleanNotifications.CHANNEL_ID,
            "Auto-clean",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Summary after a scheduled auto-clean run."
            setShowBadge(false)
        }
        manager.createNotificationChannel(autoCleanChannel)
        // W9.6: reserved channels (prompt item 8) — created now so the
        // ids exist in Settings → Notifications; no notification posts
        // to them yet. file_ops is for file-operation progress, power
        // for future power notifications.
        val fileOpsChannel = NotificationChannel(
            FILE_OPS_CHANNEL_ID,
            "File operations",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Progress for file operations (reserved)."
            setShowBadge(false)
        }
        manager.createNotificationChannel(fileOpsChannel)
        val powerChannel = NotificationChannel(
            POWER_CHANNEL_ID,
            "Power",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Power notifications (reserved)."
            setShowBadge(false)
        }
        manager.createNotificationChannel(powerChannel)
    }

    /**
     * Runs the capability probe once per install. If the probe already ran,
     * its stored report is kept (re-probing is a later slice's job, e.g.
     * after a permission grant).
     */
    private fun runCapabilityProbeOnce() {
        applicationScope.launch(Dispatchers.IO) {
            val store = CapabilityStore(applicationContext)
            val alreadyProbed = store.reportJson.firstOrNull()
            if (alreadyProbed.isNullOrBlank()) {
                runCatching {
                    val probe = CapabilityProbe(applicationContext)
                    val report = probe.probeReport()
                    store.saveReport(CapabilityProbe.reportToJson(report))
                }
            }
        }
    }

    /**
     * Slice 0 step 4 — if the user left the battery monitor on, restart the
     * foreground service after a process restart so samples keep flowing.
     */
    private fun restartBatteryMonitorIfEnabled() {
        applicationScope.launch(Dispatchers.IO) {
            val prefs = DataStorePreferencesRepository(applicationContext)
            val enabled = prefs.preferences.firstOrNull()?.batteryMonitorEnabled == true
            if (enabled) {
                runCatching { BatteryMonitorController.start(applicationContext) }
            }
        }
    }

    companion object {
        const val BATTERY_MONITOR_CHANNEL_ID = "rubidium_battery_monitor"

        /** W9.2 — "Tap to start battery monitor" fallback after a reboot. */
        const val BATTERY_MONITOR_BOOT_CHANNEL_ID = "rubidium_battery_monitor_boot"

        /** W9.6 — file-operation progress channel (reserved, nothing posts yet). */
        const val FILE_OPS_CHANNEL_ID = "rubidium_file_ops"

        /** W9.6 — power channel (reserved, nothing posts yet). */
        const val POWER_CHANNEL_ID = "rubidium_power"
    }
}
