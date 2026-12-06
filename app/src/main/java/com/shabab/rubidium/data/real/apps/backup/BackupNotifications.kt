package com.shabab.rubidium.data.real.apps.backup

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.shabab.rubidium.MainActivity
import com.shabab.rubidium.R
import com.shabab.rubidium.RubidiumApplication
import com.shabab.rubidium.data.service.MonitorNotification

/**
 * W10.2 — backup notifications, on the `file_ops` channel.
 *
 * The channel already exists (created in
 * [RubidiumApplication.onCreate], reserved by W9.6 for file-operation
 * progress) — this file only posts to it, it creates nothing. One
 * notification id per purpose, so each run replaces the previous
 * summary instead of stacking. Tapping opens the Backup screen
 * (`EXTRA_OPEN_ROUTE = "backup"`, handled in `RubidiumApp`). Posting
 * is best-effort: without POST_NOTIFICATIONS the notify call throws
 * and is swallowed — the backup itself already happened.
 *
 * The auto-backup summary counts VERIFIED apps only
 * ([BackupMath.autoBackupSummaryText] takes the backed-up count from
 * [RealBackupRepository.runAutoBackup], never the attempted count).
 */
object BackupNotifications {

    const val NOTIFICATION_ID_AUTO_BACKUP = 2401
    const val NOTIFICATION_ID_BACKUP_FOREGROUND = 2402

    /** PendingIntent request code for the content intent. */
    const val REQUEST_OPEN_BACKUP = 2400

    /** Title + body for one auto-backup run. */
    fun contentFor(backedUp: Int): Pair<String, String> =
        "Auto-backup complete" to
            "${BackupMath.autoBackupSummaryText(backedUp)} — stored in your backup folder."

    fun postAutoBackup(context: Context, backedUp: Int) {
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val (title, body) = contentFor(backedUp)
        val notification = NotificationCompat.Builder(
            context,
            RubidiumApplication.FILE_OPS_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID_AUTO_BACKUP, notification) }
    }

    /** Foreground info for [BackupWorker] (dataSync type, spec §3). */
    fun foregroundInfo(
        context: Context,
        currentApp: String,
        completed: Int,
        total: Int
    ): ForegroundInfo {
        val text = if (total > 0) {
            "Backing up $currentApp ($completed of $total)"
        } else {
            "Backing up $currentApp"
        }
        val notification = NotificationCompat.Builder(
            context,
            RubidiumApplication.FILE_OPS_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle("Backing up apps")
            .setContentText(text)
            .setContentIntent(contentIntent(context))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply {
                if (total > 0) setProgress(total, completed, false)
            }
            .build()
        return ForegroundInfo(
            NOTIFICATION_ID_BACKUP_FOREGROUND,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MonitorNotification.EXTRA_OPEN_ROUTE, "backup")
            // The app is single-activity: CLEAR_TOP recreates MainActivity
            // on top of the existing task, so onCreate sees the extra.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_BACKUP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
