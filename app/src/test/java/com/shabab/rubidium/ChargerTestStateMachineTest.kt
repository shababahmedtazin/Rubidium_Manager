package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.ChargerTestEvent
import com.shabab.rubidium.data.real.connectivity.ChargerTestState
import com.shabab.rubidium.data.real.connectivity.ChargerTestStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.6 — charger test state machine: plug, current > 0, unplug within 60 s. */
class ChargerTestStateMachineTest {

    @Test
    fun `full pass sequence`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 850, nowMs = 1_000L))
        assertTrue(state.connectDetected)
        assertFalse(state.passes)
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Unplugged(nowMs = 5_000L))
        assertTrue(state.passes)
        assertEquals(850, state.peakCurrentMa)
    }

    @Test
    fun `zero current never passes`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 0, nowMs = 1_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Unplugged(nowMs = 2_000L))
        assertFalse(state.passes)
    }

    @Test
    fun `negative current counts by magnitude`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = -1200, nowMs = 1_000L))
        assertEquals(1200, state.peakCurrentMa)
    }

    @Test
    fun `peak tracks the largest magnitude while plugged in`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 100, nowMs = 1_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 900, nowMs = 2_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 300, nowMs = 3_000L))
        assertEquals(900, state.peakCurrentMa)
    }

    @Test
    fun `unplug before any plug is ignored`() {
        val state = ChargerTestStateMachine.reduce(
            ChargerTestState(), ChargerTestEvent.Unplugged(nowMs = 1_000L)
        )
        assertFalse(state.disconnectDetected)
    }

    @Test
    fun `window expires at exactly 60s and resets`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 500, nowMs = 1_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Tick(nowMs = 1_000L + 59_999L))
        assertFalse(state.windowExpired)
        assertTrue(state.connectDetected)
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Tick(nowMs = 1_000L + 60_000L))
        assertTrue(state.windowExpired)
        assertFalse(state.connectDetected)
        assertFalse(state.disconnectDetected)
        assertEquals(0, state.peakCurrentMa)
        // Plugging in again restarts the window.
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 700, nowMs = 70_000L))
        assertFalse(state.windowExpired)
        assertTrue(state.connectDetected)
        assertEquals(700, state.peakCurrentMa)
    }

    @Test
    fun `unplug inside the window keeps the state`() {
        var state = ChargerTestState()
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Plugged(currentMa = 500, nowMs = 1_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Unplugged(nowMs = 1_000L + 30_000L))
        state = ChargerTestStateMachine.reduce(state, ChargerTestEvent.Tick(nowMs = 1_000L + 120_000L))
        assertFalse(state.windowExpired)
        assertTrue(state.passes)
    }
}
