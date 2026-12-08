package com.shabab.rubidium.data.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * W9.2 — swipe-away detector for the monitor notification.
 *
 * Manifest-registered (non-exported); the notification's deleteIntent
 * targets it. Records the dismissal in [MonitorNotificationState];
 * the still-running [BatteryMonitorService] re-posts silently on its
 * next scheduled update. Never starts anything itself.
 */
class MonitorDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != MonitorNotification.ACTION_NOTIFICATION_DISMISSED) return
        MonitorNotificationState.markDismissed()
    }
}
