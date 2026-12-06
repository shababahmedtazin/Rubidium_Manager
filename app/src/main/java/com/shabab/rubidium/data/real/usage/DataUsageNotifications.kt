package com.shabab.rubidium.data.real.usage

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.shabab.rubidium.MainActivity
import com.shabab.rubidium.R
import com.shabab.rubidium.data.service.MonitorNotification
import java.util.Locale

/**
 * W9.4 — mobile-plan alert notifications.
 *
 * One channel (`rubidium_data_alerts`, IMPORTANCE_DEFAULT, created in
 * [com.shabab.rubidium.RubidiumApplication] alongside the W9.3
 * channels) and one notification id per threshold, so the 80% alert
 * never replaces the 100% alert. Tapping opens the Data usage screen
 * (`EXTRA_OPEN_ROUTE = "data-usage"`, handled in `RubidiumApp`).
 * Posting is best-effort: without POST_NOTIFICATIONS the notify call
 * throws and is swallowed. (The checker guards this first and does
 * not record the cycle as notified when notifications are off, so
 * enabling them later in the same cycle still delivers the alert;
 * the screen's 80%/100% banner is the fallback until then.)
 */
object DataUsageNotifications {

    /** Channel id (created in Application.onCreate). */
    const val CHANNEL_ID = "rubidium_data_alerts"

    const val NOTIFICATION_ID_80 = 2201
    const val NOTIFICATION_ID_100 = 2202

    /** PendingIntent request code for the content intent (unique per notification kind). */
    const val REQUEST_OPEN_DATA_USAGE = 2200

    fun notificationIdFor(thresholdPercent: Int): Int = when (thresholdPercent) {
        80 -> NOTIFICATION_ID_80
        else -> NOTIFICATION_ID_100
    }

    /** Title + body for a fired plan alert. */
    fun contentFor(
        thresholdPercent: Int,
        usedPercent: Int,
        limitGb: Float,
        usedMb: Float
    ): Pair<String, String> {
        val limitText = formatGb(limitGb)
        val usedText = if (usedMb >= 1024f) {
            String.format(Locale.US, "%.2f GB", usedMb / 1024f)
        } else {
            String.format(Locale.US, "%.0f MB", usedMb)
        }
        return if (thresholdPercent >= 100) {
            "Mobile data limit reached" to
                "You've used $usedText of your $limitText plan this cycle ($usedPercent%)."
        } else {
            "Mobile data at $usedPercent% of your plan" to
                "You've used $usedText of your $limitText plan this cycle."
        }
    }

    /** Posts one fired plan alert (no-op when the notification permission is off). */
    fun postPlanAlert(
        context: Context,
        thresholdPercent: Int,
        usedPercent: Int,
        limitGb: Float,
        usedMb: Float
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val (title, body) = contentFor(thresholdPercent, usedPercent, limitGb, usedMb)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching {
            manager.notify(notificationIdFor(thresholdPercent), notification)
        }
    }

    /** Opens the Data usage screen (MainActivity deep-links on [EXTRA_OPEN_ROUTE]). */
    fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MonitorNotification.EXTRA_OPEN_ROUTE, MonitorNotification.ROUTE_DATA_USAGE)
            // The app is single-activity: CLEAR_TOP recreates MainActivity
            // on top of the existing task, so onCreate sees the extra.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_DATA_USAGE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun formatGb(limitGb: Float): String =
        if (limitGb % 1f == 0f) "${limitGb.toInt()} GB"
        else String.format(Locale.US, "%.1f GB", limitGb)
}
