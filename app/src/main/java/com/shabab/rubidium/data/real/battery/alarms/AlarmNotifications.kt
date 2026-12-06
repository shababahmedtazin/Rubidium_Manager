package com.shabab.rubidium.data.real.battery.alarms

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.shabab.rubidium.MainActivity
import com.shabab.rubidium.R
import com.shabab.rubidium.data.service.MonitorNotification
import com.shabab.rubidium.domain.Formatters
import java.util.Locale

/**
 * W9.3 — battery alarm + morning-report notifications.
 *
 * Channel settings cannot change after creation, so the three alert
 * modes live on three separate channels (created once in
 * [com.shabab.rubidium.RubidiumApplication]): sound-only, vibrate-only,
 * and both. The builder only picks the channel for the user's mode —
 * the channel itself carries the sound/vibration behaviour.
 *
 * Tapping any alarm or report notification opens the Battery module
 * (`EXTRA_OPEN_ROUTE = "battery"`, already mapped in `RubidiumApp`).
 * Each alarm kind has its own notification id, so a temperature alarm
 * never replaces a charge-limit alarm.
 */
object AlarmNotifications {

    /** Channel ids (created in Application.onCreate). */
    const val CHANNEL_SOUND_ID = "rubidium_alarms_sound"
    const val CHANNEL_VIBRATE_ID = "rubidium_alarms_vibrate"
    const val CHANNEL_BOTH_ID = "rubidium_alarms_both"
    const val REPORT_CHANNEL_ID = "rubidium_battery_report"

    const val NOTIFICATION_ID_CHARGE_LIMIT = 2101
    const val NOTIFICATION_ID_LOW_BATTERY = 2102
    const val NOTIFICATION_ID_TEMPERATURE = 2103
    const val NOTIFICATION_ID_MORNING_REPORT = 2104

    /** Vibration pattern for the vibrate / both channels. */
    val VIBRATE_PATTERN: LongArray = longArrayOf(0L, 300L, 200L, 300L)

    fun channelIdFor(mode: AlarmAlertMode): String = when (mode) {
        AlarmAlertMode.SOUND -> CHANNEL_SOUND_ID
        AlarmAlertMode.VIBRATE -> CHANNEL_VIBRATE_ID
        AlarmAlertMode.BOTH -> CHANNEL_BOTH_ID
    }

    fun notificationIdFor(kind: AlarmKind): Int = when (kind) {
        AlarmKind.CHARGE_LIMIT -> NOTIFICATION_ID_CHARGE_LIMIT
        AlarmKind.LOW_BATTERY -> NOTIFICATION_ID_LOW_BATTERY
        AlarmKind.TEMPERATURE -> NOTIFICATION_ID_TEMPERATURE
    }

    /** Title + body for one fired alarm (level/temp from the live reading). */
    fun contentFor(kind: AlarmKind, levelPercent: Int, tempC: Float?): Pair<String, String> =
        when (kind) {
            AlarmKind.CHARGE_LIMIT -> Pair(
                "Battery at $levelPercent% — time to unplug",
                "Charging past the limit wears the cell. Unplug to protect long-term battery health."
            )
            AlarmKind.LOW_BATTERY -> Pair(
                "Battery low: $levelPercent%",
                "Plug in soon — deep discharge wears the cell."
            )
            AlarmKind.TEMPERATURE -> Pair(
                "Battery hot: ${tempC?.let { Formatters.formatCelsius(it) } ?: "—"}",
                "Unplug and let the phone cool down before charging again."
            )
        }

    fun buildAlarmNotification(
        context: Context,
        kind: AlarmKind,
        mode: AlarmAlertMode,
        levelPercent: Int,
        tempC: Float?
    ): Notification {
        val (title, body) = contentFor(kind, levelPercent, tempC)
        return NotificationCompat.Builder(context, channelIdFor(mode))
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
    }

    /** Posts one fired alarm (no-op when the notification permission is off). */
    fun postAlarm(
        context: Context,
        kind: AlarmKind,
        mode: AlarmAlertMode,
        levelPercent: Int,
        tempC: Float?
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.notify(
                notificationIdFor(kind),
                buildAlarmNotification(context, kind, mode, levelPercent, tempC)
            )
        }
    }

    fun buildMorningReportNotification(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, REPORT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_battery_monitor)
            .setContentTitle("Morning report")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

    /** Posts the morning report (no-op when the notification permission is off). */
    fun postMorningReport(context: Context, text: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.notify(
                NOTIFICATION_ID_MORNING_REPORT,
                buildMorningReportNotification(context, text)
            )
        }
    }

    /** Opens the Battery module (MainActivity deep-links on the extra). */
    fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MonitorNotification.EXTRA_OPEN_ROUTE, ROUTE_BATTERY_MODULE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_BATTERY_MODULE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Route value for [MonitorNotification.EXTRA_OPEN_ROUTE]: the Battery module. */
    const val ROUTE_BATTERY_MODULE = "battery"

    private const val REQUEST_OPEN_BATTERY_MODULE = 2105
}
