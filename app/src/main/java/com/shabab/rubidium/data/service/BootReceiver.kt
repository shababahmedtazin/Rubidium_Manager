package com.shabab.rubidium.data.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.shabab.rubidium.RubidiumApplication
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefsStore
import com.shabab.rubidium.data.real.work.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W9.2 — restarts the battery monitor after a reboot, when the user
 * asked for it.
 *
 * Only when the monitor was left on (`batteryMonitorEnabled`) AND
 * "Start on boot" is on. Starting a foreground service from boot is
 * restricted on Android 12+ (and Android 15 tightened it further), so
 * a refused start is NOT a crash: a normal "Tap to start battery
 * monitor" notification is posted instead, opening the app. Whether
 * the foreground start actually works from boot on Android 15 is
 * still an open on-device probe for Shabab's phone — nothing here
 * claims it works.
 *
 * W9.6 — also re-asserts the WorkManager jobs
 * (`WorkScheduler.ensureAll()`) after boot, before the monitor start.
 */
class BootReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        scope.launch {
            try {
                // W9.6: re-assert the unique periodic work after boot
                // (workers survive a reboot by themselves; this only
                // re-reads the settings that decide whether each job
                // should exist). A failure here must never block the
                // monitor restart below.
                runCatching {
                    WorkScheduler.ensureAll(context.applicationContext)
                }
                withTimeoutOrNull(BOOT_READ_TIMEOUT_MS) {
                    val enabled = BatteryMonitorController.isEnabled(context)
                    val startOnBoot = MonitorPrefsStore(context).readOnce()?.startOnBoot == true
                    if (MonitorFormatter.shouldStartOnBoot(enabled, startOnBoot)) {
                        val started = BatteryMonitorService.start(context.applicationContext)
                        if (!started) postTapToStartNotification(context.applicationContext)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * Fallback when Android refuses the background foreground-service
     * start after boot. A normal (non-ongoing) notification on the boot
     * channel; tapping opens the app, from where the user can flip the
     * monitor switch to start it.
     */
    fun postTapToStartNotification(context: Context) {
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName) ?: return
        val openApp = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(
            context,
            RubidiumApplication.BATTERY_MONITOR_BOOT_CHANNEL_ID
        )
            .setSmallIcon(com.shabab.rubidium.R.drawable.ic_battery_monitor)
            .setContentTitle("Tap to start battery monitor")
            .setContentText(
                "Battery monitor is on, but Android blocked the background start after reboot."
            )
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(TAP_TO_START_NOTIFICATION_ID, notification) }
    }

    companion object {
        const val TAP_TO_START_NOTIFICATION_ID = 1002
        private const val BOOT_READ_TIMEOUT_MS = 8_000L
        private const val REQUEST_OPEN_APP = 2003
    }
}
