package com.shabab.rubidium.data.power

/**
 * W11.3 — pure planning for the secure-settings toggles and the
 * "Reset all changes made by Rubidium" button. No Settings writes
 * here — the plans are data; the (future) UI writes them through
 * `Settings.Global/System` directly in-app (once
 * WRITE_SECURE_SETTINGS is granted via [AllowedCommand.GrantSelfWriteSecure])
 * and runs the `wm` resets through [AllowedCommand].
 *
 * Keys, verified against the platform (not from memory):
 * - `Settings.Global`: `window_animation_scale`,
 *   `transition_animation_scale`, `animator_duration_scale`,
 *   `stay_on_while_plugged_in` — javap against android-36.
 * - `Settings.System`: `show_touches`, `pointer_location` — AOSP
 *   `Settings.java` source (both are absent from the android-36
 *   public stubs, so the literal strings are used here).
 *
 * Values (prompt, W11.3 item 3):
 * - animation scales: 0 / 0.5 / 1 / 1.5 / 2, default 1.
 * - `show_touches`: 0 off / 1 on; `pointer_location`: 0 off / 1 on.
 * - `stay_on_while_plugged_in`: 0 off, 7 = AC (1) + USB (2) +
 *   Wireless (4).
 *
 * Reset-all judgment call, recorded for Shabab: the prompt's item 4
 * lists "animation scales to 1, show touches off, stay-awake off,
 * density/size reset" but the button is named "Reset all changes
 * made by Rubidium" — and pointer location IS a change Rubidium
 * makes. So reset-all also turns pointer location off; leaving the
 * touch dots on after "reset all" would be the visible bug. If
 * Shabab wants it excluded, the UI slice drops one line.
 */
object SecureSettingsPlanner {

    const val KEY_WINDOW_ANIMATION_SCALE = "window_animation_scale"
    const val KEY_TRANSITION_ANIMATION_SCALE = "transition_animation_scale"
    const val KEY_ANIMATOR_DURATION_SCALE = "animator_duration_scale"
    const val KEY_SHOW_TOUCHES = "show_touches"
    const val KEY_POINTER_LOCATION = "pointer_location"
    const val KEY_STAY_ON_WHILE_PLUGGED_IN = "stay_on_while_plugged_in"

    /** The prompt's animation-scale steps; 1 is the default. */
    val ALLOWED_ANIMATION_SCALES: Set<Float> = setOf(0f, 0.5f, 1f, 1.5f, 2f)
    const val DEFAULT_ANIMATION_SCALE = 1f

    /** Stay-awake bitmask values (BatteryManager plug types). */
    const val STAY_AWAKE_OFF = 0
    const val STAY_AWAKE_AC = 1
    const val STAY_AWAKE_USB = 2
    const val STAY_AWAKE_WIRELESS = 4
    const val STAY_AWAKE_ALL = 7

    fun isValidAnimationScale(value: Float): Boolean = value in ALLOWED_ANIMATION_SCALES

    fun isValidStayAwake(value: Int): Boolean = value in STAY_AWAKE_OFF..STAY_AWAKE_ALL

    /**
     * The default reset for one setting, for the per-toggle
     * "Reset to default" buttons. Returns null for an unknown key.
     * Density/size reset through the `wm` commands; everything else
     * is a Settings write. The animation-scale value is "1.0" — what
     * `Settings.Global.putFloat(..., 1f)` stores.
     */
    fun defaultResetActionFor(key: String): ResetAction? = when (key) {
        KEY_WINDOW_ANIMATION_SCALE,
        KEY_TRANSITION_ANIMATION_SCALE,
        KEY_ANIMATOR_DURATION_SCALE ->
            ResetAction.WriteSetting(
                SecureSettingWrite(SettingsTable.GLOBAL, key, "1.0")
            )
        KEY_SHOW_TOUCHES, KEY_POINTER_LOCATION ->
            ResetAction.WriteSetting(
                SecureSettingWrite(SettingsTable.SYSTEM, key, "0")
            )
        KEY_STAY_ON_WHILE_PLUGGED_IN ->
            ResetAction.WriteSetting(
                SecureSettingWrite(SettingsTable.GLOBAL, key, "0")
            )
        "density" -> ResetAction.RunCommand(AllowedCommand.WmDensity(null))
        "size" -> ResetAction.RunCommand(AllowedCommand.WmSize(null))
        else -> null
    }

    /**
     * Plans "Reset all changes made by Rubidium" from a snapshot of
     * the live values. Only values that differ from their default
     * produce an action; values that could not be read (null /
     * [DensityState.Unknown] / [SizeState.Unknown]) are skipped and
     * listed in [ResetAllPlan.unknownKeys] — the planner never resets
     * what it could not read. Actions come back in a fixed order
     * (scales, show touches, pointer location, stay-awake, density,
     * size) so the UI applies them predictably.
     */
    fun planResetAll(snapshot: SecureSettingsSnapshot): ResetAllPlan {
        val actions = mutableListOf<ResetAction>()
        val unknown = mutableListOf<String>()

        fun resetScale(key: String, value: Float?) {
            when {
                value == null -> unknown += key
                value != DEFAULT_ANIMATION_SCALE ->
                    defaultResetActionFor(key)?.let { actions += it }
            }
        }
        resetScale(KEY_WINDOW_ANIMATION_SCALE, snapshot.windowAnimationScale)
        resetScale(KEY_TRANSITION_ANIMATION_SCALE, snapshot.transitionAnimationScale)
        resetScale(KEY_ANIMATOR_DURATION_SCALE, snapshot.animatorDurationScale)

        when (snapshot.showTouches) {
            null -> unknown += KEY_SHOW_TOUCHES
            true -> defaultResetActionFor(KEY_SHOW_TOUCHES)?.let { actions += it }
            false -> Unit
        }
        when (snapshot.pointerLocation) {
            null -> unknown += KEY_POINTER_LOCATION
            true -> defaultResetActionFor(KEY_POINTER_LOCATION)?.let { actions += it }
            false -> Unit
        }
        when (val stayAwake = snapshot.stayAwake) {
            null -> unknown += KEY_STAY_ON_WHILE_PLUGGED_IN
            STAY_AWAKE_OFF -> Unit
            else -> defaultResetActionFor(KEY_STAY_ON_WHILE_PLUGGED_IN)?.let { actions += it }
        }
        when (snapshot.density) {
            DensityState.Default -> Unit
            is DensityState.Overridden ->
                defaultResetActionFor("density")?.let { actions += it }
            DensityState.Unknown -> unknown += "density"
        }
        when (snapshot.size) {
            SizeState.Default -> Unit
            is SizeState.Overridden ->
                defaultResetActionFor("size")?.let { actions += it }
            SizeState.Unknown -> unknown += "size"
        }
        return ResetAllPlan(actions = actions, unknownKeys = unknown)
    }
}

enum class SettingsTable { GLOBAL, SYSTEM, SECURE }

/** One Settings write: table + key + the string value to store. */
data class SecureSettingWrite(
    val table: SettingsTable,
    val key: String,
    val value: String
)

/** One reset step: either a Settings write or a shell command. */
sealed class ResetAction {
    data class WriteSetting(val write: SecureSettingWrite) : ResetAction()
    data class RunCommand(val command: AllowedCommand) : ResetAction()
}

/** Density override state: null means "already at the default". */
sealed class DensityState {
    data object Default : DensityState()
    data class Overridden(val currentDpi: Int) : DensityState()
    data object Unknown : DensityState()
}

/** Size override state: null means "already at the default". */
sealed class SizeState {
    data object Default : SizeState()
    data class Overridden(val current: String) : SizeState()
    data object Unknown : SizeState()
}

/**
 * A snapshot of the live secure-settings values. Nullable fields
 * mean "could not be read" — the planner skips those instead of
 * guessing.
 */
data class SecureSettingsSnapshot(
    val windowAnimationScale: Float?,
    val transitionAnimationScale: Float?,
    val animatorDurationScale: Float?,
    val showTouches: Boolean?,
    val pointerLocation: Boolean?,
    val stayAwake: Int?,
    val density: DensityState,
    val size: SizeState
) {
    companion object {
        /** Everything already at its default: reset-all is a no-op. */
        fun allDefault() = SecureSettingsSnapshot(
            windowAnimationScale = 1f,
            transitionAnimationScale = 1f,
            animatorDurationScale = 1f,
            showTouches = false,
            pointerLocation = false,
            stayAwake = 0,
            density = DensityState.Default,
            size = SizeState.Default
        )
    }
}

/** The reset-all plan: actions to run, and keys that could not be read. */
data class ResetAllPlan(
    val actions: List<ResetAction>,
    val unknownKeys: List<String>
)
