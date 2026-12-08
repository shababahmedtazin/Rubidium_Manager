package com.shabab.rubidium.ui.lab.tests

/**
 * Shared pre-start guard for the W3.5 performance tests (CPU benchmark,
 * RAM test, Storage speed, Stress test). Pure Kotlin: no Android imports,
 * so the decision table is unit-testable on the JVM.
 *
 * The screens feed it from [PerformanceSafetySnapshot]; the guard itself only
 * sees plain values, which keeps the "battery <20% and not charging" rule in
 * exactly one place.
 */
internal data class PerformanceGuardInputs(
    val batteryPct: Int,
    val isCharging: Boolean,
    val isThermalSevereOrHigher: Boolean
)

internal sealed interface PerformanceGuardDecision {
    data object Allow : PerformanceGuardDecision
    data class Refuse(val note: String) : PerformanceGuardDecision
}

internal fun decidePerformanceGuard(inputs: PerformanceGuardInputs): PerformanceGuardDecision {
    if (inputs.batteryPct in 0..19 && !inputs.isCharging) {
        return PerformanceGuardDecision.Refuse("Battery too low")
    }
    if (inputs.isThermalSevereOrHigher) {
        return PerformanceGuardDecision.Refuse("Too hot to start — wait for the phone to cool down")
    }
    return PerformanceGuardDecision.Allow
}
