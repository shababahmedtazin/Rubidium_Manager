package com.shabab.rubidium.data.real.battery.alarms

/**
 * W9.3 — pure battery-alarm state machine.
 *
 * Evaluated inside [com.shabab.rubidium.data.service.BatteryMonitorService]
 * on each battery event (level/plug/status change, screen event,
 * heartbeat). No Android dependency: the clock is injectable so the
 * hysteresis rules are unit-testable on the JVM.
 *
 * Rules (W9.3 prompt):
 * - Charge limit (default 80%): plugged AND charging AND level >= limit
 *   fires once per charge session. Unplugging re-arms it, so the next
 *   plug-in can fire again.
 * - Low battery (default 15%): unplugged AND level <= threshold fires
 *   once, and stays fired until the level rises above threshold + 5
 *   (hysteresis — a level hovering at the threshold must not spam).
 * - Temperature (default 42 °C): temp >= threshold fires once. It
 *   re-arms only after the temperature has dropped to threshold − 2 °C
 *   AND at least 10 minutes have passed since it fired.
 *
 * A null temperature means the broadcast carried none: the temperature
 * alarm neither fires nor re-arms on that evaluation (never invent a
 * temperature). A disabled alarm never fires and never changes state.
 *
 * State survives a service restart: the service persists [AlarmState]
 * in the alarm prefs DataStore after every evaluation that changes it,
 * and restores it on create. The worst case after a crash is one
 * duplicate notification if the condition still holds and the last
 * persist raced the kill — never a lost alarm.
 */
enum class AlarmKind {
    CHARGE_LIMIT,
    LOW_BATTERY,
    TEMPERATURE
}

/** Sound / vibrate delivery, matching the alarms screen's Segmented. */
enum class AlarmAlertMode {
    SOUND,
    VIBRATE,
    BOTH
}

/**
 * One evaluation's inputs. [levelPercent] is 0..100, [tempC] is null
 * when the battery broadcast carried no temperature.
 */
data class AlarmSettings(
    val chargeLimitEnabled: Boolean = true,
    val chargeLimitPercent: Int = 80,
    val lowBatteryEnabled: Boolean = true,
    val lowBatteryPercent: Int = 15,
    val tempAlarmEnabled: Boolean = true,
    val tempAlarmCelsius: Int = 42,
    val alertMode: AlarmAlertMode = AlarmAlertMode.BOTH
)

/**
 * Durable alarm state (persisted by the service in DataStore).
 * [tempFiredAtMs] is the wall-clock time the temperature alarm last
 * fired, or null when it is armed.
 */
data class AlarmState(
    val chargeLimitFired: Boolean = false,
    val lowBatteryFired: Boolean = false,
    val tempFiredAtMs: Long? = null
)

class AlarmEvaluator(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    /** Current state; the service persists it after every change. */
    var state: AlarmState = AlarmState()
        private set

    /** Restores persisted state (service start). */
    fun restore(restored: AlarmState) {
        state = restored
    }

    /**
     * Evaluates all enabled alarms against the live reading and returns
     * the kinds that fired on this evaluation (usually empty, at most one
     * per kind). Updates [state]; true when the state changed (the service
     * persists it only then).
     */
    fun evaluate(
        settings: AlarmSettings,
        levelPercent: Int,
        plugged: Boolean,
        charging: Boolean,
        tempC: Float?
    ): List<AlarmKind> {
        val nowMs = clock()
        val fired = mutableListOf<AlarmKind>()
        var newState = state

        // Charge limit: unplugging re-arms; firing needs plugged +
        // charging + level at/above the limit, once per charge session.
        if (!plugged) {
            if (newState.chargeLimitFired) newState = newState.copy(chargeLimitFired = false)
        } else if (settings.chargeLimitEnabled && charging &&
            levelPercent >= settings.chargeLimitPercent && !newState.chargeLimitFired
        ) {
            fired.add(AlarmKind.CHARGE_LIMIT)
            newState = newState.copy(chargeLimitFired = true)
        }

        // Low battery: re-arms only above threshold + 5 (hysteresis).
        if (levelPercent > settings.lowBatteryPercent + LOW_BATTERY_REARM_OFFSET) {
            if (newState.lowBatteryFired) newState = newState.copy(lowBatteryFired = false)
        } else if (settings.lowBatteryEnabled && !plugged &&
            levelPercent <= settings.lowBatteryPercent && !newState.lowBatteryFired
        ) {
            fired.add(AlarmKind.LOW_BATTERY)
            newState = newState.copy(lowBatteryFired = true)
        }

        // Temperature: re-arms only after dropping to threshold − 2 °C
        // AND at least 10 minutes since the last fire.
        val firedAt = newState.tempFiredAtMs
        if (firedAt != null && tempC != null) {
            val cooled = tempC <= settings.tempAlarmCelsius - TEMP_REARM_OFFSET_C
            val cooledLongEnough = nowMs - firedAt >= TEMP_REARM_MIN_MS
            if (cooled && cooledLongEnough) {
                newState = newState.copy(tempFiredAtMs = null)
            }
        }
        if (newState.tempFiredAtMs == null && settings.tempAlarmEnabled &&
            tempC != null && tempC >= settings.tempAlarmCelsius
        ) {
            fired.add(AlarmKind.TEMPERATURE)
            newState = newState.copy(tempFiredAtMs = nowMs)
        }

        val changed = newState != state
        state = newState
        return fired
    }

    companion object {
        /** Low-battery re-arm level: threshold + this many percent. */
        const val LOW_BATTERY_REARM_OFFSET = 5

        /** Temperature re-arm level: threshold − this many °C. */
        const val TEMP_REARM_OFFSET_C = 2

        /** Temperature re-arm delay after the last fire. */
        const val TEMP_REARM_MIN_MS = 10 * 60 * 1000L
    }
}
