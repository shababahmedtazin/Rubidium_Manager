package com.shabab.rubidium.data.real.connectivity

import kotlin.math.abs

/**
 * W6.6 — pure state machine for the charger test (prompt §7).
 *
 * Pass needs all three: a plug type observed (AC/USB/Wireless), live
 * current above 0 mA in magnitude while plugged in, and then an
 * unplug observed. The unplug must arrive within [UNPLUG_WINDOW_MS]
 * of the plug; if the window expires the machine resets (with
 * [ChargerTestState.windowExpired] set so the UI can explain why) and
 * the user plugs in again.
 *
 * Times are monotonic ([android.os.SystemClock.uptimeMillis]); the
 * machine itself takes plain Longs so unit tests can drive it.
 */
data class ChargerTestState(
    val connectDetected: Boolean = false,
    val disconnectDetected: Boolean = false,
    /** Largest |current| seen while plugged in, mA. Pass needs > 0. */
    val peakCurrentMa: Int = 0,
    val connectObservedAtMs: Long? = null,
    val windowExpired: Boolean = false
) {
    val passes: Boolean get() = connectDetected && disconnectDetected && peakCurrentMa > 0
}

sealed interface ChargerTestEvent {
    data class Plugged(val currentMa: Int, val nowMs: Long) : ChargerTestEvent
    data class Unplugged(val nowMs: Long) : ChargerTestEvent
    data class Tick(val nowMs: Long) : ChargerTestEvent
}

object ChargerTestStateMachine {

    /** Prompt: unplug must be observed within 60 s of the plug. */
    const val UNPLUG_WINDOW_MS: Long = 60_000L

    fun reduce(state: ChargerTestState, event: ChargerTestEvent): ChargerTestState = when (event) {
        is ChargerTestEvent.Plugged -> {
            val base = if (state.connectObservedAtMs == null || state.windowExpired) {
                // Fresh plug — first, or after an expired window: restart.
                ChargerTestState(connectDetected = true, connectObservedAtMs = event.nowMs)
            } else {
                state.copy(connectDetected = true)
            }
            base.copy(peakCurrentMa = maxOf(base.peakCurrentMa, abs(event.currentMa)))
        }
        is ChargerTestEvent.Unplugged ->
            if (state.connectDetected) state.copy(disconnectDetected = true) else state
        is ChargerTestEvent.Tick -> {
            val started = state.connectObservedAtMs
            if (state.connectDetected && !state.disconnectDetected && started != null &&
                event.nowMs - started >= UNPLUG_WINDOW_MS
            ) {
                ChargerTestState(windowExpired = true)
            } else {
                state
            }
        }
    }
}
