package com.shabab.rubidium.data.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.shabab.rubidium.MainActivity
import com.shabab.rubidium.R
import com.shabab.rubidium.RubidiumApplication
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefs

/**
 * W9.2 — the real battery-monitor notification (Franco-style).
 *
 * One builder, used by [BatteryMonitorService] for the foreground
 * notification: ongoing, silent, low-priority, service category, the
 * collapsed line from [MonitorFormatter] and the enabled rows as a
 * [NotificationCompat.BigTextStyle] expanded view. No action buttons.
 * Visibility follows the user's "Show on lock screen" setting.
 *
 * The small icon is a dynamic 96×96 alpha bitmap rendering the chosen
 * metric text ("82", "−640", "38°", "18W"), re-rendered only when the
 * text changes (the service caches by text). If rendering fails the
 * static battery vector is used instead — the notification never fails
 * to post over an icon.
 */
object MonitorNotification {

    /** Extra MainActivity reads to deep-link into Battery statistics. */
    const val EXTRA_OPEN_ROUTE = "com.shabab.rubidium.extra.OPEN_ROUTE"

    /** Route value for [EXTRA_OPEN_ROUTE]: open Battery statistics. */
    const val ROUTE_BATTERY_STATS = "battery-stats"

    /** W9.4 — route value for [EXTRA_OPEN_ROUTE]: open the Data usage screen. */
    const val ROUTE_DATA_USAGE = "data-usage"

    /** Action the dismiss receiver listens for (the swipe-away detector). */
    const val ACTION_NOTIFICATION_DISMISSED =
        "com.shabab.rubidium.action.MONITOR_NOTIFICATION_DISMISSED"

    const val ICON_BITMAP_SIZE_PX = 96

    fun build(
        context: Context,
        model: MonitorFormatter.NotificationModel,
        prefs: MonitorPrefs,
        smallIcon: IconCompat
    ): Notification {
        val expandedText = model.expandedLines.joinToString("\n") { line ->
            "${line.label}  ${line.expandedValue}"
        }
        return NotificationCompat.Builder(
            context,
            RubidiumApplication.BATTERY_MONITOR_CHANNEL_ID
        )
            .setSmallIcon(smallIcon)
            .setContentTitle("Rubidium · Battery ${model.levelPercent}%")
            .setContentText(model.collapsedLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setContentIntent(contentIntent(context))
            .setDeleteIntent(deleteIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(
                if (prefs.showOnLock) {
                    NotificationCompat.VISIBILITY_PUBLIC
                } else {
                    NotificationCompat.VISIBILITY_SECRET
                }
            )
            .build()
    }

    /** Opens Battery statistics (MainActivity deep-links on [EXTRA_OPEN_ROUTE]). */
    fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_ROUTE, ROUTE_BATTERY_STATS)
            // The app is single-activity: CLEAR_TOP recreates MainActivity
            // on top of the existing task, so onCreate sees the extra.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_BATTERY_STATS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Fires when the user swipes the notification away (Android 14+). */
    fun deleteIntent(context: Context): PendingIntent {
        val intent = Intent(context, MonitorDismissReceiver::class.java).apply {
            action = ACTION_NOTIFICATION_DISMISSED
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_NOTIFICATION_DISMISSED,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** The dynamic icon for [text], or the static battery vector on failure. */
    fun smallIconFor(context: Context, text: String): IconCompat {
        val bitmap = renderIconBitmap(text)
        return if (bitmap != null) {
            IconCompat.createWithBitmap(bitmap)
        } else {
            IconCompat.createWithResource(context, R.drawable.ic_battery_monitor)
        }
    }

    /**
     * Renders [text] into a 96×96 alpha-only bitmap (white, bold, shrunk
     * until it fits). Returns null on any failure — the caller falls back
     * to the static icon. Pure drawing; no I/O.
     */
    fun renderIconBitmap(text: String, sizePx: Int = ICON_BITMAP_SIZE_PX): Bitmap? =
        runCatching {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ALPHA_8)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply {
                color = Color.WHITE
                isAntiAlias = true
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            var textSize = sizePx * 0.52f
            paint.textSize = textSize
            val maxWidth = sizePx * 0.86f
            while (paint.measureText(text) > maxWidth && textSize > sizePx * 0.18f) {
                textSize *= 0.9f
                paint.textSize = textSize
            }
            val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(text, sizePx / 2f, y, paint)
            bitmap
        }.getOrNull()

    private const val REQUEST_OPEN_BATTERY_STATS = 2001
    private const val REQUEST_NOTIFICATION_DISMISSED = 2002
}

/**
 * W9.2 — records that the user swiped the monitor notification away.
 *
 * Android 14+ lets the user dismiss an ongoing foreground-service
 * notification; the service keeps running. The service re-posts the
 * notification silently on its next scheduled update (it never
 * re-posts immediately, per the note in Battery monitor settings).
 * In-memory only: if the process dies the service is gone too, so
 * there is nothing to re-post.
 */
object MonitorNotificationState {
    @Volatile
    var dismissedAtMs: Long = 0L
        private set

    fun markDismissed() {
        dismissedAtMs = System.currentTimeMillis()
    }

    /** True when a dismissal was recorded since the last check; clears it. */
    fun consumeDismissed(): Boolean {
        val was = dismissedAtMs > 0L
        dismissedAtMs = 0L
        return was
    }
}
