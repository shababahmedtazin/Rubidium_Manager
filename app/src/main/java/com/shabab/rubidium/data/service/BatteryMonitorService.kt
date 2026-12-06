package com.shabab.rubidium.data.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.LifecycleService
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.RealBatteryStatsRepository
import com.shabab.rubidium.data.real.battery.alarms.AlarmEvaluator
import com.shabab.rubidium.data.real.battery.alarms.AlarmNotifications
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefs
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.battery.engine.BatteryMath
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefs
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefsStore
import com.shabab.rubidium.data.real.readBatteryReading
import com.shabab.rubidium.data.real.readChargeTimeRemainingMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W9.1–W9.2 — battery monitor foreground service (extends the Slice 0 service).
 *
 * `LifecycleService`, `foregroundServiceType="specialUse"` (manifest).
 * Started only from a visible UI ([BatteryMonitorController]) or from the
 * app restart / boot path; [start] catches
 * [ForegroundServiceStartNotAllowedException] (Android 12+ background
 * start restriction) instead of crashing — W9.2 surfaces a tap-to-start
 * notification for that case (see [BootReceiver]).
 *
 * While running it:
 * - writes a Room sample on every battery level/plug/status change,
 *   screen on/off, and a 5-minute heartbeat while awake (coroutine
 *   `delay`; no AlarmManager, no wake lock — Doze simply pauses the
 *   heartbeat and the next battery broadcast resumes sampling),
 * - feeds [BatteryStatsEngine], which closes screen/plug intervals,
 *   maintains the since-unplugged / since-full baselines, and opens and
 *   closes charge/discharge sessions,
 * - posts the real monitor notification (W9.2): the
 *   [MonitorFormatter] model (collapsed line + expanded rows in the
 *   user's order) with a dynamic status-bar icon rendering the chosen
 *   metric. Updates run at the user's interval while the screen is on;
 *   with the screen off only on battery events and at most every 5
 *   minutes. The same notification id ([NOTIFICATION_ID]) is reused, so
 *   every update replaces the previous one. Interval/icon/visibility
 *   changes apply immediately (the service collects [MonitorPrefs]).
 *   Android 14+ lets the user swipe the notification away; the service
 *   keeps running and re-posts silently on the next scheduled update
 *   (see [MonitorDismissReceiver]).
 * - W9.3 evaluates the battery alarms here on every battery event:
 *   the pure [AlarmEvaluator] (charge limit / low battery /
 *   temperature, with hysteresis) runs against the live reading and
 *   posts through [AlarmNotifications] on the channel for the user's
 *   alert mode. Evaluator state is persisted in the alarm prefs
 *   DataStore after every change, so a restart never loses a latch.
 *
 * Kill-tolerance: all state is reconstructed from Room by
 * [BatteryStatsEngine.restore] in [onCreate]; nothing is kept only in
 * memory. `START_STICKY` asks the system to restart the service after
 * a kill; `startForeground` is called in [onStartCommand] before any
 * other work, well inside the 5-second window.
 */
class BatteryMonitorService : LifecycleService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: RubidiumDatabase
    private lateinit var engine: BatteryStatsEngine
    private lateinit var repository: RealBatteryStatsRepository
    private lateinit var prefsStore: MonitorPrefsStore
    private lateinit var alarmPrefsStore: AlarmPrefsStore
    private lateinit var powerManager: PowerManager

    /** Completes once Room state is restored (samples wait for it). */
    private lateinit var restoreJob: Job
    /** Completes once the persisted alarm state is restored. */
    private lateinit var alarmStateJob: Job
    private var heartbeatStarted = false
    private var updateLoopStarted = false

    /** W9.3 — pure alarm state machine (injectable clock in tests). */
    private val alarmEvaluator = AlarmEvaluator()

    /** Current alarm prefs (defaults until the store's first emission). */
    private var alarmPrefs: AlarmPrefs = AlarmPrefs()

    private var lastLevel = -1
    private var lastCharging: Boolean? = null

    /** Current monitor prefs (defaults until the store's first emission). */
    private var prefs: MonitorPrefs = MonitorPrefs()

    /** Screen state, kept current by the runtime receiver. */
    private var screenOn: Boolean = true

    /** When the notification was last posted (for the update policy). */
    private var lastNotificationUpdateMs: Long = 0L

    /** Dynamic-icon cache: re-render only when the text changes. */
    private var lastIconText: String? = null
    private var lastIcon: IconCompat? = null

    private val eventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                Intent.ACTION_SHUTDOWN -> {
                    // Close the open interval synchronously (bounded wait):
                    // onDestroy may never run after a shutdown broadcast.
                    runBlocking {
                        withTimeoutOrNull(SHUTDOWN_WRITE_TIMEOUT_MS) {
                            runCatching {
                                engine.onShutdown(
                                    nowMs = System.currentTimeMillis(),
                                    elapsedMs = SystemClock.elapsedRealtime(),
                                    uptimeMs = SystemClock.uptimeMillis()
                                )
                            }
                        }
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    takeSample()
                    // The screen just came on: refresh promptly (the
                    // policy still gates on the user's interval).
                    maybeUpdateNotification(isBatteryEvent = false)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    takeSample()
                }
                else -> takeSample()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        database = RubidiumDatabase.get(applicationContext)
        engine = BatteryStatsEngine(database)
        repository = RealBatteryStatsRepository(applicationContext, database, engine)
        prefsStore = MonitorPrefsStore(applicationContext)
        alarmPrefsStore = AlarmPrefsStore(applicationContext)
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        screenOn = powerManager.isInteractive
        serviceScope.launch {
            runCatching { engine.restore() }
            runCatching { engine.pruneRetention(System.currentTimeMillis()) }
        }.also { restoreJob = it }
        // W9.3 — restore the persisted alarm latches before the first
        // evaluation (samples wait for this job, bounded, below).
        alarmStateJob = serviceScope.launch {
            runCatching { alarmPrefsStore.readAlarmStateOnce() }
                .getOrNull()?.let { alarmEvaluator.restore(it) }
        }
        // Alarm setting changes apply on the next battery event (the
        // evaluator reads the latest prefs on every evaluation).
        serviceScope.launch {
            alarmPrefsStore.observe().collect { newPrefs ->
                alarmPrefs = newPrefs
            }
        }
        // Prefs changes (interval, icon, visibility, content) apply
        // immediately, without restarting the service.
        serviceScope.launch {
            prefsStore.observe().collect { newPrefs ->
                val changed = newPrefs != prefs
                prefs = newPrefs
                if (changed) {
                    maybeUpdateNotification(isBatteryEvent = false, force = true)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        runCatching { registerReceiver(eventReceiver, filter) }
        // ACTION_BATTERY_CHANGED is sticky: registerReceiver returns the
        // last intent, so the first sample is taken immediately.
        takeSample()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        // Synchronous first notification (live reading only — no Room wait,
        // so startForeground stays well inside the 5-second window); the
        // forced update below replaces it with the full model at once.
        val initialModel = MonitorFormatter.format(
            snapshot = null,
            reading = applicationContext.readBatteryReading(),
            chargeTimeRemainingMs = null,
            prefs = prefs
        )
        startForeground(
            NOTIFICATION_ID,
            MonitorNotification.build(
                this,
                initialModel,
                prefs,
                smallIconFor(initialModel.iconText)
            ),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        maybeUpdateNotification(isBatteryEvent = false, force = true)
        // onStartCommand runs on every start() call; the loops must be
        // launched exactly once per service lifetime.
        if (!heartbeatStarted) {
            heartbeatStarted = true
            serviceScope.launch {
                while (true) {
                    delay(BatteryMath.HEARTBEAT_MS)
                    takeSample()
                }
            }
        }
        if (!updateLoopStarted) {
            updateLoopStarted = true
            serviceScope.launch {
                while (true) {
                    // Screen on: the user's interval. Screen off: the
                    // loop only wakes every 5 min and the policy below
                    // lets battery events do the updating instead.
                    val intervalMs = if (screenOn) {
                        prefs.intervalSec.coerceAtLeast(1) * 1000L
                    } else {
                        MonitorFormatter.SCREEN_OFF_MIN_INTERVAL_MS
                    }
                    delay(intervalMs)
                    maybeUpdateNotification(isBatteryEvent = false)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(eventReceiver) }
        // The system removes the foreground notification when the service
        // stops; cancel explicitly too, so no stale notification survives
        // a stop that races the system cleanup.
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.cancel(NOTIFICATION_ID) }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Builds one sample from the live reading and hands it to the engine. */
    private fun takeSample() {
        val reading = applicationContext.readBatteryReading()
        if (reading.levelPercent < 0) return
        val sample = BatterySampleEntity(
            timestampEpochMs = System.currentTimeMillis(),
            levelPercent = reading.levelPercent,
            isCharging = reading.isCharging,
            tempC = reading.tempC,
            voltageMv = reading.voltageMv.coerceAtLeast(-1),
            currentMa = BatteryMathOps.normalizeCurrentUa(reading.currentNowUa)?.let { it / 1000 },
            screenOn = powerManager.isInteractive,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            uptimeMs = SystemClock.uptimeMillis(),
            chargeCounterUah = reading.chargeCounterUah,
            plugged = reading.plugged,
            status = reading.status
        )
        val levelChanged = lastLevel < 0 || reading.levelPercent != lastLevel
        val chargingChanged = lastCharging != null && lastCharging != reading.isCharging
        serviceScope.launch {
            runCatching { restoreJob.join() }
            runCatching {
                engine.onSample(sample)
                if (levelChanged || chargingChanged) {
                    lastLevel = reading.levelPercent
                    lastCharging = reading.isCharging
                    maybeUpdateNotification(isBatteryEvent = true)
                }
                // W9.3 — alarms evaluate on EVERY battery event, not only
                // level/plug changes: temperature can cross its threshold
                // with the level unchanged.
                evaluateAlarms(reading)
            }
        }
    }

    /**
     * W9.3 — runs the pure [AlarmEvaluator] against the live reading
     * and posts any fired alarm on the channel for the user's alert
     * mode. The evaluator state is persisted only when it changed
     * (fire or re-arm), and the restore above is awaited (bounded) so
     * a fast first sample cannot double-fire after a restart.
     */
    private suspend fun evaluateAlarms(reading: com.shabab.rubidium.data.real.BatteryReading) {
        val prefs = alarmPrefs
        if (!prefs.chargeLimitEnabled && !prefs.lowBatteryEnabled && !prefs.tempAlarmEnabled) {
            return
        }
        runCatching {
            withTimeoutOrNull(ALARM_STATE_RESTORE_TIMEOUT_MS) { alarmStateJob.join() }
        }
        val before = alarmEvaluator.state
        val fired = alarmEvaluator.evaluate(
            settings = prefs.toAlarmSettings(),
            levelPercent = reading.levelPercent,
            plugged = reading.plugged != 0,
            charging = reading.isCharging,
            tempC = reading.tempC
        )
        for (kind in fired) {
            AlarmNotifications.postAlarm(
                this,
                kind,
                prefs.alertMode,
                reading.levelPercent,
                reading.tempC
            )
        }
        if (alarmEvaluator.state != before) {
            runCatching { alarmPrefsStore.saveAlarmState(alarmEvaluator.state) }
        }
    }

    /**
     * Posts a notification update when the policy allows it:
     * every [MonitorPrefs.intervalSec] while the screen is on; with the
     * screen off only on battery events and at most every 5 minutes.
     * [force] (prefs change, service start) bypasses the policy.
     */
    private fun maybeUpdateNotification(isBatteryEvent: Boolean, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && !MonitorFormatter.shouldUpdateNow(
                screenOn = screenOn,
                nowMs = now,
                lastUpdateMs = lastNotificationUpdateMs,
                intervalSec = prefs.intervalSec,
                isBatteryEvent = isBatteryEvent
            )
        ) {
            return
        }
        serviceScope.launch {
            runCatching { restoreJob.join() }
            val model = runCatching { buildModel() }.getOrNull() ?: return@launch
            lastNotificationUpdateMs = System.currentTimeMillis()
            postNotification(model)
        }
    }

    /** Live reading + engine snapshot + charge-time estimate → the model. */
    private suspend fun buildModel(): MonitorFormatter.NotificationModel? {
        val reading = applicationContext.readBatteryReading()
        if (reading.levelPercent < 0) return null
        val snapshot = when (val state = repository.snapshotNow()) {
            is ResourceState.Success -> state.data
            else -> null
        }
        return MonitorFormatter.format(
            snapshot = snapshot,
            reading = reading,
            chargeTimeRemainingMs = readChargeTimeRemainingMs(),
            prefs = prefs
        )
    }

    /**
     * `BatteryManager.computeChargeTimeRemaining()` (API 28): milliseconds
     * until full, or null when unknown (the formatter renders "—").
     * Shared helper in [com.shabab.rubidium.data.real.readChargeTimeRemainingMs].
     */
    private fun readChargeTimeRemainingMs(): Long? =
        applicationContext.readChargeTimeRemainingMs()

    /** Cached dynamic icon (re-rendered only when the text changes). */
    private fun smallIconFor(iconText: String): IconCompat {
        val cached = lastIcon
        if (iconText == lastIconText && cached != null) return cached
        return MonitorNotification.smallIconFor(this, iconText).also {
            lastIconText = iconText
            lastIcon = it
        }
    }

    private fun postNotification(model: MonitorFormatter.NotificationModel) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.notify(
                NOTIFICATION_ID,
                MonitorNotification.build(this, model, prefs, smallIconFor(model.iconText))
            )
        }
        if (MonitorNotificationState.consumeDismissed()) {
            Log.d(TAG, "Monitor notification re-posted after the user dismissed it")
        }
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.shabab.rubidium.action.STOP_BATTERY_MONITOR"
        private const val SHUTDOWN_WRITE_TIMEOUT_MS = 2_000L
        /** Bounded wait for the alarm-state restore before evaluating. */
        private const val ALARM_STATE_RESTORE_TIMEOUT_MS = 2_000L
        private const val TAG = "BatteryMonitorService"

        /**
         * Starts the service from a visible UI. Returns false when Android
         * refuses a background start (Android 12+); the caller owns the
         * fallback UX (W9.2: [BootReceiver] posts a tap-to-start
         * notification). Never throws for that case.
         */
        fun start(context: Context): Boolean {
            val intent = Intent(context, BatteryMonitorService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: ForegroundServiceStartNotAllowedException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BatteryMonitorService::class.java))
        }
    }
}
