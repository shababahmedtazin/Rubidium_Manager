package com.shabab.rubidium.ui.usedphone

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefs
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.battery.alarms.MorningReportDataBuilder
import com.shabab.rubidium.data.real.battery.alarms.MorningReportFormatter
import com.shabab.rubidium.data.real.battery.alarms.MorningReportScheduler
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
 * W9.3 — Battery alarms ViewModel.
 *
 * Owns the persisted [AlarmPrefs] (thresholds, alert mode, report time),
 * the POST_NOTIFICATIONS gate (alarms cannot alert without it), the
 * battery-monitor running state (alarms only evaluate while the monitor
 * service runs — the banner offers to start it), and the morning-report
 * preview, which is built from Room with the SAME formatter the worker
 * posts, so the preview can never drift from the notification.
 *
 * Enabling an alarm never starts the monitor by itself: the banner's
 * Start button is the only start path, gated on the notification
 * permission like the monitor settings switch (W9.2 pattern).
 */
class BatteryAlarmsViewModel(
    context: Context,
    private val prefsStore: AlarmPrefsStore = AlarmPrefsStore(context),
    private val permissionManager: PermissionManager = PermissionManager(context),
    private val database: RubidiumDatabase = RubidiumDatabase.get(context)
) : ViewModel() {

    private val appContext = context.applicationContext

    val alarmPrefs: StateFlow<AlarmPrefs> = prefsStore.observe()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AlarmPrefs()
        )

    /** The morning-report preview text (real overnight data, or the waiting note). */
    val reportPreview: StateFlow<String> =
        combine(alarmPrefs, previewTickerFlow()) { prefs, _ ->
            if (!prefs.morningReportEnabled) {
                "Morning report disabled"
            } else {
                runCatching {
                    val data = MorningReportDataBuilder.build(
                        database,
                        System.currentTimeMillis(),
                        prefs.reportHour,
                        prefs.reportMinute
                    )
                    MorningReportFormatter.format(data)
                }.getOrElse {
                    MorningReportFormatter.format(
                        com.shabab.rubidium.data.real.battery.alarms.OvernightReportData(
                            dropPercent = 0f,
                            durationMs = 0L,
                            idleDrainPerHour = 0f,
                            screenOnCount = 0,
                            hasEnoughData = false
                        )
                    )
                }
            }
        }
            .flowOn(Dispatchers.IO)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = "Loading preview…"
            )

    private val _notificationGranted = MutableStateFlow(isNotificationPermissionGranted())
    /** Live POST_NOTIFICATIONS state (refreshed on resume). */
    val notificationGranted: StateFlow<Boolean> = _notificationGranted.asStateFlow()

    private val _needsPermission = MutableStateFlow(false)
    /** True after the user tried to start the monitor without the permission. */
    val needsPermission: StateFlow<Boolean> = _needsPermission.asStateFlow()

    private val _monitorEnabled = MutableStateFlow(false)
    /** Whether the battery monitor is switched on (alarms need it running). */
    val monitorEnabled: StateFlow<Boolean> = _monitorEnabled.asStateFlow()

    init {
        refreshMonitorState()
    }

    /** Re-reads permission + monitor state (call on resume). */
    fun refreshOnResume() {
        refreshPermissionStatus()
        refreshMonitorState()
    }

    fun refreshPermissionStatus() {
        val granted = isNotificationPermissionGranted()
        _notificationGranted.value = granted
        if (granted) _needsPermission.value = false
    }

    fun refreshMonitorState() {
        viewModelScope.launch(Dispatchers.IO) {
            _monitorEnabled.value = runCatching {
                BatteryMonitorController.isEnabled(appContext)
            }.getOrDefault(false)
        }
    }

    /** Banner's Start button: permission first, then the monitor. */
    fun startMonitor() {
        if (!isNotificationPermissionGranted()) {
            _needsPermission.value = true
            return
        }
        _needsPermission.value = false
        BatteryMonitorController.setEnabled(appContext, true)
        refreshMonitorState()
    }

    fun dismissNeedsPermission() {
        _needsPermission.value = false
    }

    // ------------------------------------------------------------ prefs writes

    fun setChargeLimitEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setChargeLimitEnabled(enabled) }
        }
    }

    fun setChargeLimitPercent(percent: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setChargeLimitPercent(percent) }
        }
    }

    fun setLowBatteryEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setLowBatteryEnabled(enabled) }
        }
    }

    fun setLowBatteryPercent(percent: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setLowBatteryPercent(percent) }
        }
    }

    fun setTempAlarmEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setTempAlarmEnabled(enabled) }
        }
    }

    fun setTempAlarmCelsius(celsius: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setTempAlarmCelsius(celsius) }
        }
    }

    fun setAlertMode(mode: AlarmAlertMode) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setAlertMode(mode) }
        }
    }

    fun setMorningReportEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setMorningReportEnabled(enabled) }
            // W9.6: the report time/enabled change re-asserts the
            // scheduled work (off cancels it). The scheduler reads the
            // fresh prefs, so the toggle and the work can never drift.
            runCatching {
                prefsStore.readOnce()?.let { MorningReportScheduler.schedule(appContext, it) }
            }
        }
    }

    fun setReportTime(hour: Int, minute: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsStore.setReportTime(hour, minute) }
            runCatching {
                prefsStore.readOnce()?.let { MorningReportScheduler.schedule(appContext, it) }
            }
        }
    }

    /**
     * POST_NOTIFICATIONS is a runtime permission only on Android 13+;
     * below that the app can always post (W9.2 pattern).
     */
    private fun isNotificationPermissionGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionManager.isRuntimeGranted(
                PermissionManager.RuntimePermission.POST_NOTIFICATIONS
            )
        } else {
            true
        }

    /** 60 s ticks so the preview's overnight numbers stay fresh. */
    private fun previewTickerFlow(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(PREVIEW_TICK_MS)
        }
    }

    class Factory(
        private val context: Context,
        private val prefsStore: AlarmPrefsStore = AlarmPrefsStore(context)
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BatteryAlarmsViewModel::class.java)) {
                return BatteryAlarmsViewModel(context = context, prefsStore = prefsStore) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
        }
    }

    companion object {
        private const val PREVIEW_TICK_MS = 60_000L
    }
}
