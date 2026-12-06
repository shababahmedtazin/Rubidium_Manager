package com.shabab.rubidium.data.service

import android.content.Context
import com.shabab.rubidium.data.DataStorePreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * W9.1 — single entry point for starting/stopping the battery monitor.
 *
 * Owns the persisted `batteryMonitorEnabled` flag (the existing
 * [DataStorePreferencesRepository] key — no second flag) and the
 * foreground-service start/stop calls. The Battery Monitor Settings
 * switch and the app-restart path both go through here; the service
 * itself never touches DataStore.
 *
 * [setEnabled] is fire-and-forget by design: the Settings switch calls
 * it from a composable and must not suspend the UI. The flag is written
 * before the service is started/stopped, so a crash between the two
 * still leaves the persisted intent correct for the next app launch.
 */
object BatteryMonitorController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts the service; false when Android refuses a background start. */
    fun start(context: Context): Boolean =
        BatteryMonitorService.start(context.applicationContext)

    fun stop(context: Context) {
        BatteryMonitorService.stop(context.applicationContext)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                DataStorePreferencesRepository(appContext).setBatteryMonitorEnabled(enabled)
            }
            if (enabled) {
                start(appContext)
            } else {
                stop(appContext)
            }
        }
    }

    suspend fun isEnabled(context: Context): Boolean {
        val prefs = DataStorePreferencesRepository(context.applicationContext)
        return prefs.preferences.firstOrNull()?.batteryMonitorEnabled == true
    }
}
