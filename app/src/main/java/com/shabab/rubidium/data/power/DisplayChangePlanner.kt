package com.shabab.rubidium.data.power

/**
 * W11.3 — pure planning for the display changes: DPI (`wm density`)
 * and size (`wm size`) with the prompt's guards, plus the 15 s
 * auto-revert timer. No shell, no Settings writes here — the plans
 * are data; the (future) UI executes them through [AllowedCommand]
 * and the `power_log`.
 *
 * Guards (prompt, W11.3 item 3):
 * - density: within ±20% of the current density, and never below
 *   320 dpi. The W11.1 absolute validator (120..1000 dpi) still
 *   applies on top.
 * - size: each dimension within ±20% of the current dimension
 *   (absolute 100..10000 px from the W11.1 validator).
 * - every accepted change carries its revert command
 *   (`wm density reset` / `wm size reset`) and the 15 s auto-revert
 *   deadline, because a bad value can make the phone hard to use —
 *   the UI shows "Keep this setting?" and reverts on timeout.
 */

/** The prompt's auto-revert window: 15 s. */
const val AUTO_REVERT_AFTER_MS = 15_000L

/** Minimum density the planner will ever set (prompt). */
const val MIN_PLANNED_DENSITY_DPI = 320

sealed class DensityChangePlan {
    /** Safe to apply; [revert] undoes it, [autoRevertAfterMs] is the UI deadline. */
    data class Allowed(
        val apply: AllowedCommand.WmDensity,
        val revert: AllowedCommand.WmDensity,
        val autoRevertAfterMs: Long
    ) : DensityChangePlan()

    /** Refused; [reason] is shown in the UI, nothing is executed. */
    data class Rejected(val reason: String) : DensityChangePlan()
}

sealed class SizeChangePlan {
    data class Allowed(
        val apply: AllowedCommand.WmSize,
        val revert: AllowedCommand.WmSize,
        val autoRevertAfterMs: Long
    ) : SizeChangePlan()

    data class Rejected(val reason: String) : SizeChangePlan()
}

/** What `wm density` reports: the physical density and the override, if any. */
data class WmDensityState(val physicalDpi: Int?, val overrideDpi: Int?)

object DisplayChangePlanner {

    /**
     * Plans a density change. [currentDpi] is the density in effect
     * now (the override when one exists, else the physical density —
     * see [parseWmDensity]).
     */
    fun planDensityChange(currentDpi: Int, requestedDpi: Int): DensityChangePlan {
        if (currentDpi < 120 || currentDpi > 1000) {
            return DensityChangePlan.Rejected(
                "current density $currentDpi dpi is outside the valid 120..1000 range — " +
                    "cannot compute safe bounds"
            )
        }
        // Integer math, no floats: lower = ceil(0.8 * current),
        // upper = floor(1.2 * current).
        val lower = maxOf(MIN_PLANNED_DENSITY_DPI, (currentDpi * 80 + 99) / 100)
        val upper = minOf(1000, (currentDpi * 120) / 100)
        if (lower > upper) {
            return DensityChangePlan.Rejected(
                "no density within ±20% of $currentDpi dpi is >= " +
                    "$MIN_PLANNED_DENSITY_DPI dpi"
            )
        }
        if (requestedDpi < lower || requestedDpi > upper) {
            return DensityChangePlan.Rejected(
                "density $requestedDpi dpi is outside the safe range " +
                    "$lower..$upper dpi (±20% of $currentDpi, >= $MIN_PLANNED_DENSITY_DPI)"
            )
        }
        return DensityChangePlan.Allowed(
            apply = AllowedCommand.WmDensity(requestedDpi),
            revert = AllowedCommand.WmDensity(null),
            autoRevertAfterMs = AUTO_REVERT_AFTER_MS
        )
    }

    /**
     * Plans a size change. Each dimension is guarded independently
     * at ±20% of the current dimension.
     */
    fun planSizeChange(
        currentWidth: Int,
        currentHeight: Int,
        requestedWidth: Int,
        requestedHeight: Int
    ): SizeChangePlan {
        val widthLower = maxOf(100, (currentWidth * 80 + 99) / 100)
        val widthUpper = minOf(10000, (currentWidth * 120) / 100)
        val heightLower = maxOf(100, (currentHeight * 80 + 99) / 100)
        val heightUpper = minOf(10000, (currentHeight * 120) / 100)
        if (requestedWidth < widthLower || requestedWidth > widthUpper) {
            return SizeChangePlan.Rejected(
                "width $requestedWidth px is outside the safe range " +
                    "$widthLower..$widthUpper px (±20% of $currentWidth)"
            )
        }
        if (requestedHeight < heightLower || requestedHeight > heightUpper) {
            return SizeChangePlan.Rejected(
                "height $requestedHeight px is outside the safe range " +
                    "$heightLower..$heightUpper px (±20% of $currentHeight)"
            )
        }
        return SizeChangePlan.Allowed(
            apply = AllowedCommand.WmSize("${requestedWidth}x$requestedHeight"),
            revert = AllowedCommand.WmSize(null),
            autoRevertAfterMs = AUTO_REVERT_AFTER_MS
        )
    }

    /**
     * Parses `wm density` stdout:
     * ```
     * Physical density: 420
     * Override density: 480
     * ```
     * The override line is absent when no override is set — then
     * [WmDensityState.overrideDpi] is null, which means "already at
     * the default", not "unknown". Lines that do not match are
     * skipped; unparseable output yields nulls, never a crash.
     */
    fun parseWmDensity(output: String): WmDensityState {
        var physical: Int? = null
        var override: Int? = null
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("Physical density:") ->
                    physical = line.removePrefix("Physical density:").trim().toIntOrNull()
                line.startsWith("Override density:") ->
                    override = line.removePrefix("Override density:").trim().toIntOrNull()
            }
        }
        return WmDensityState(physicalDpi = physical, overrideDpi = override)
    }
}

/**
 * The auto-revert countdown, with the clock injected so it is
 * unit-testable without coroutines or delays. The UI starts it when
 * it applies a density/size change, shows the remaining time in the
 * "Keep this setting?" dialog, and runs the plan's revert command
 * when [isExpired] first becomes true. `start` after `start`
 * restarts the countdown.
 */
class AutoRevertTimer(private val nowMs: () -> Long) {
    private var deadlineMs: Long? = null

    fun start(timeoutMs: Long) {
        require(timeoutMs > 0) { "auto-revert timeout must be positive, got $timeoutMs ms" }
        deadlineMs = nowMs() + timeoutMs
    }

    fun cancel() {
        deadlineMs = null
    }

    fun isRunning(): Boolean = deadlineMs != null

    fun isExpired(): Boolean {
        val deadline = deadlineMs ?: return false
        return nowMs() >= deadline
    }

    /** Milliseconds left, or null when the timer is not running. Never negative. */
    fun remainingMs(): Long? {
        val deadline = deadlineMs ?: return null
        return maxOf(0L, deadline - nowMs())
    }
}
