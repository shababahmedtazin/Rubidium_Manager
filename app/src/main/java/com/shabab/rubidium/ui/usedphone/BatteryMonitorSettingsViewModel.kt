package com.shabab.rubidium.ui.usedphone

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.model.BatteryStatsRepository
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.data.real.battery.monitor.MonitorIconMode
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefs
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefsStore
import com.shabab.rubidium.data.real.readBatteryReading
import com.shabab.rubidium.data.real.readChargeTimeRemainingMs
import com.shabab.rubidium.data.service.BatteryMonitorController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * W9.2 — ViewModel for Battery monitor settings.
 *
 * Owns the persisted [MonitorPrefs] (content, order, interval, icon,
 * lock-screen, boot) and the live notification preview: the preview is
 * built by the SAME [MonitorFormatter] the foreground service posts,
 * from the same repository snapshot + live reading, so it can never
 * drift from the real notification. The preview re-reads the live
 * values every 30 s (the snapshot flow itself ticks every minute).
 *
 * The master switch goes through here so the POST_NOTIFICATIONS gate
 * lives in one place: on → permission check first; if denied the
 * switch stays off and [needsPermission] shows the banner (the
 * monitor is never started without the permission). Off → stop the
 * service and cancel the notification via [BatteryMonitorController].
 */
class BatteryMonitorSettingsViewModel(
    context: Context,
    private val prefsStore: MonitorPrefsStore = MonitorPrefsStore(context),
    private val batteryStatsRepository: BatteryStatsRepository,
    private val permissionManager: PermissionManager = PermissionManager(context)
) : ViewModel() {

    private val appContext = context.applicationContext

    val monitorPrefs: StateFlow<MonitorPrefs> = prefsStore.observe()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = MonitorPrefs()
        )

    /** The exact model the service would post right now (null until the first read). */
    val previewModel: StateFlow<MonitorFormatter.NotificationModel?> =
        combine(
            monitorPrefs,
            batteryStatsRepository.observeBatteryStats(),
            liveTickerFlow()
        ) { prefs, state, _ ->
            val snapshot = (state as? ResourceState.Success)?.data
            val reading = appContext.readBatteryReading()
            if (reading.levelPercent < 0) {
                null
            } else {
                MonitorFormatter.format(
                    snapshot = snapshot,
                    reading = reading,
                    chargeTimeRemainingMs = appContext.readChargeTimeRemainingMs(),
                    prefs = prefs
                )
            }
        }
            .flowOn(Dispatchers.IO)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = null
            )

    private val _needsPermission = MutableStateFlow(false)
    /** True after the user tried to enable the monitor without the notification permission. */
    val needsPermission: StateFlow<Boolean> = _needsPermission.asStateFlow()

    private val _notificationGranted = MutableStateFlow(isNotificationPermissionGranted())
    /** Live POST_NOTIFICATIONS state (refreshed on resume). */
    val notificationGranted: StateFlow<Boolean> = _notificationGranted.asStateFlow()

    private val _batteryOptimizationIgnored = MutableStateFlow<Boolean?>(null)
    /** True when the system ignores battery optimizations for this app; null until read. */
    val batteryOptimizationIgnored: StateFlow<Boolean?> = _batteryOptimizationIgnored.asStateFlow()

    init {
        refreshBatteryOptimizationStatus()
    }

    /** Master switch. Never starts the service without the notification permission. */
    fun onMasterToggle(enabled: Boolean) {
        if (!enabled) {
            _needsPermission.value = false
            BatteryMonitorController.setEnabled(appContext, false)
            return
        }
        if (isNotificationPermissionGranted()) {
            _needsPermission.value = false
            BatteryMonitorController.setEnabled(appContext, true)
        } else {
            _needsPermission.value = true
        }
    }

    /** Re-reads the permission (call on resume — the user may have granted it in Settings). */
    fun refreshPermissionStatus() {
        val granted = isNotificationPermissionGranted()
        _notificationGranted.value = granted
        if (granted) _needsPermission.value = false
    }

    /** Re-reads the battery-optimization status (call on resume). */
    fun refreshBatteryOptimizationStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            _batteryOptimizationIgnored.value = runCatching {
                val powerManager =
                    appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
                powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
            }.getOrNull()
        }
    }

    fun dismissNeedsPermission() {
        _needsPermission.value = false
    }

    // ------------------------------------------------------------ prefs writes

    fun setEnabledMetrics(metrics: Set<BatteryMonitorMetric>) {
        val keys = metrics.map { it.key }.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setEnabledLines(keys) }
        }
    }

    fun setCompactOrder(metrics: List<BatteryMonitorMetric>) {
        val keys = metrics.map { it.key }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setLineOrder(keys) }
        }
    }

    fun setInterval(interval: BatteryMonitorInterval) {
        val seconds = when (interval) {
            BatteryMonitorInterval.SEC_30 -> 30
            BatteryMonitorInterval.MIN_1 -> 60
            BatteryMonitorInterval.MIN_5 -> 300
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setIntervalSec(seconds) }
        }
    }

    fun setStatusBarIcon(choice: StatusBarIconChoice) {
        val mode = runCatching { MonitorIconMode.valueOf(choice.name) }
            .getOrDefault(MonitorIconMode.LEVEL)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setIconMode(mode) }
        }
    }

    fun setShowOnLock(show: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setShowOnLock(show) }
        }
    }

    fun setStartOnBoot(start: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setStartOnBoot(start) }
        }
    }

    /**
     * POST_NOTIFICATIONS is a runtime permission only on Android 13+;
     * below that the app can always post. Mirrors the screen's old
     * local check (now owned here so the switch and the explainer agree).
     */
    private fun isNotificationPermissionGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionManager.isRuntimeGranted(
                PermissionManager.RuntimePermission.POST_NOTIFICATIONS
            )
        } else {
            true
        }

    /** 30 s ticks so the preview's live values (current, temperature) stay fresh. */
    private fun liveTickerFlow(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(PREVIEW_TICK_MS)
        }
    }

    class Factory(
        private val context: Context,
        private val batteryStatsRepository: BatteryStatsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BatteryMonitorSettingsViewModel::class.java)) {
                return BatteryMonitorSettingsViewModel(
                    context = context,
                    batteryStatsRepository = batteryStatsRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
        }
    }

    companion object {
        private const val PREVIEW_TICK_MS = 30_000L
    }
}
