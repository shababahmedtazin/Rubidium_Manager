package com.shabab.rubidium.data.real.work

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
 * W9.6 — auto-clean notifications.
 *
 * One channel (`rubidium_auto_clean`, IMPORTANCE_LOW, created once in
 * [com.shabab.rubidium.RubidiumApplication] alongside the W9.1–W9.4
 * channels) and one notification id, so each run replaces the previous
 * summary instead of stacking. Tapping opens the Clean screen
 * (`EXTRA_OPEN_ROUTE = "clean"`, handled in `RubidiumApp`). Posting is
 * best-effort: without POST_NOTIFICATIONS the notify call throws and
 * is swallowed — the clean itself already happened.
 *
 * The "freed" figure is the MEASURED moved bytes (the trash rows'
 * sizes at move time, never the scan's estimates). The body says so
 * plainly: the space itself is freed only when the 24 h grace trash
 * is purged (see [AutoCleanWorker]).
 */
object AutoCleanNotifications {

    /** Channel id (created in Application.onCreate). */
    const val CHANNEL_ID = "rubidium_auto_clean"

    const val NOTIFICATION_ID_AUTO_CLEAN = 2301

    /** PendingIntent request code for the content intent. */
    const val REQUEST_OPEN_CLEAN = 2300

    /** Title + body for one auto-clean run. */
    fun contentFor(freedBytes: Long, movedCount: Int): Pair<String, String> {
        val freed = formatBytes(freedBytes)
        return "Auto-clean freed $freed" to
            "$movedCount low-risk items moved to trash " +
                "(measured $freed) — space is freed when the 24 h grace expires."
    }

    fun postAutoClean(context: Context, freedBytes: Long, movedCount: Int) {
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val (title, body) = contentFor(freedBytes, movedCount)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID_AUTO_CLEAN, notification) }
    }

    fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MonitorNotification.EXTRA_OPEN_ROUTE, "clean")
            // The app is single-activity: CLEAR_TOP recreates MainActivity
            // on top of the existing task, so onCreate sees the extra.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_CLEAN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return if (unit == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", value, units[unit])
    }
}
