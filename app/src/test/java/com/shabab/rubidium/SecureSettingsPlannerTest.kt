package com.shabab.rubidium

import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.DensityState
import com.shabab.rubidium.data.power.ResetAction
import com.shabab.rubidium.data.power.SecureSettingWrite
import com.shabab.rubidium.data.power.SecureSettingsPlanner
import com.shabab.rubidium.data.power.SecureSettingsSnapshot
import com.shabab.rubidium.data.power.SettingsTable
import com.shabab.rubidium.data.power.SizeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.3 — secure-settings values and the reset-all planner. */
class SecureSettingsPlannerTest {

    private fun allChanged() = SecureSettingsSnapshot(
        windowAnimationScale = 0.5f,
        transitionAnimationScale = 0f,
        animatorDurationScale = 2f,
        showTouches = true,
        pointerLocation = true,
        stayAwake = 7,
        density = DensityState.Overridden(480),
        size = SizeState.Overridden("900x2000")
    )

    @Test
    fun keysAreTheVerifiedPlatformKeys() {
        assertEquals("window_animation_scale", SecureSettingsPlanner.KEY_WINDOW_ANIMATION_SCALE)
        assertEquals("transition_animation_scale", SecureSettingsPlanner.KEY_TRANSITION_ANIMATION_SCALE)
        assertEquals("animator_duration_scale", SecureSettingsPlanner.KEY_ANIMATOR_DURATION_SCALE)
        assertEquals("show_touches", SecureSettingsPlanner.KEY_SHOW_TOUCHES)
        assertEquals("pointer_location", SecureSettingsPlanner.KEY_POINTER_LOCATION)
        assertEquals("stay_on_while_plugged_in", SecureSettingsPlanner.KEY_STAY_ON_WHILE_PLUGGED_IN)
    }

    @Test
    fun allDefaultSnapshotResetsNothing() {
        val plan = SecureSettingsPlanner.planResetAll(SecureSettingsSnapshot.allDefault())
        assertTrue(plan.actions.isEmpty())
        assertTrue(plan.unknownKeys.isEmpty())
    }

    @Test
    fun allChangedSnapshotResetsEverythingInOrder() {
        val plan = SecureSettingsPlanner.planResetAll(allChanged())
        assertTrue(plan.unknownKeys.isEmpty())
        assertEquals(
            listOf(
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.GLOBAL, "window_animation_scale", "1.0")
                ),
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.GLOBAL, "transition_animation_scale", "1.0")
                ),
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.GLOBAL, "animator_duration_scale", "1.0")
                ),
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.SYSTEM, "show_touches", "0")
                ),
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.SYSTEM, "pointer_location", "0")
                ),
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.GLOBAL, "stay_on_while_plugged_in", "0")
                ),
                ResetAction.RunCommand(AllowedCommand.WmDensity(null)),
                ResetAction.RunCommand(AllowedCommand.WmSize(null))
            ),
            plan.actions
        )
    }

    @Test
    fun partialChangesResetOnlyWhatChanged() {
        val snapshot = SecureSettingsSnapshot.allDefault().copy(
            showTouches = true,
            density = DensityState.Overridden(480)
        )
        val plan = SecureSettingsPlanner.planResetAll(snapshot)
        assertEquals(
            listOf(
                ResetAction.WriteSetting(
                    SecureSettingWrite(SettingsTable.SYSTEM, "show_touches", "0")
                ),
                ResetAction.RunCommand(AllowedCommand.WmDensity(null))
            ),
            plan.actions
        )
        assertTrue(plan.unknownKeys.isEmpty())
    }

    @Test
    fun unreadableValuesAreSkippedAndListed() {
        val snapshot = SecureSettingsSnapshot(
            windowAnimationScale = null,
            transitionAnimationScale = 1f,
            animatorDurationScale = null,
            showTouches = null,
            pointerLocation = false,
            stayAwake = null,
            density = DensityState.Unknown,
            size = SizeState.Unknown
        )
        val plan = SecureSettingsPlanner.planResetAll(snapshot)
        assertTrue(plan.actions.isEmpty())
        assertEquals(
            listOf(
                "window_animation_scale",
                "animator_duration_scale",
                "show_touches",
                "stay_on_while_plugged_in",
                "density",
                "size"
            ),
            plan.unknownKeys
        )
    }

    @Test
    fun animationScaleStepsValidated() {
        assertTrue(SecureSettingsPlanner.isValidAnimationScale(0f))
        assertTrue(SecureSettingsPlanner.isValidAnimationScale(0.5f))
        assertTrue(SecureSettingsPlanner.isValidAnimationScale(1f))
        assertTrue(SecureSettingsPlanner.isValidAnimationScale(1.5f))
        assertTrue(SecureSettingsPlanner.isValidAnimationScale(2f))
        assertFalse(SecureSettingsPlanner.isValidAnimationScale(0.75f))
        assertFalse(SecureSettingsPlanner.isValidAnimationScale(0.25f))
        assertFalse(SecureSettingsPlanner.isValidAnimationScale(-1f))
        assertFalse(SecureSettingsPlanner.isValidAnimationScale(3f))
        assertFalse(SecureSettingsPlanner.isValidAnimationScale(Float.NaN))
    }

    @Test
    fun stayAwakeBitmaskValidated() {
        for (v in 0..7) assertTrue(SecureSettingsPlanner.isValidStayAwake(v))
        assertFalse(SecureSettingsPlanner.isValidStayAwake(8))
        assertFalse(SecureSettingsPlanner.isValidStayAwake(-1))
        assertEquals(7, SecureSettingsPlanner.STAY_AWAKE_AC or
            SecureSettingsPlanner.STAY_AWAKE_USB or
            SecureSettingsPlanner.STAY_AWAKE_WIRELESS)
    }

    @Test
    fun defaultResetActionForEachKey() {
        assertEquals(
            ResetAction.WriteSetting(
                SecureSettingWrite(SettingsTable.GLOBAL, "window_animation_scale", "1.0")
            ),
            SecureSettingsPlanner.defaultResetActionFor("window_animation_scale")
        )
        assertEquals(
            ResetAction.WriteSetting(
                SecureSettingWrite(SettingsTable.SYSTEM, "show_touches", "0")
            ),
            SecureSettingsPlanner.defaultResetActionFor("show_touches")
        )
        assertEquals(
            ResetAction.RunCommand(AllowedCommand.WmDensity(null)),
            SecureSettingsPlanner.defaultResetActionFor("density")
        )
        assertEquals(
            ResetAction.RunCommand(AllowedCommand.WmSize(null)),
            SecureSettingsPlanner.defaultResetActionFor("size")
        )
        assertEquals(null, SecureSettingsPlanner.defaultResetActionFor("no_such_key"))
    }
}
