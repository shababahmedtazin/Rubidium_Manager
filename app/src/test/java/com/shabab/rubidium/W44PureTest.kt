package com.shabab.rubidium

import android.view.InputDevice
import com.shabab.rubidium.data.real.display.PanelTypeEstimate
import com.shabab.rubidium.data.real.display.estimatePanelType
import com.shabab.rubidium.data.real.input.InputDeviceSources
import com.shabab.rubidium.data.real.input.TouchTestMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class W44PureTest {

    // PanelTypeEstimator truth table (spec W4.4)

    @Test
    fun panel_glowYes_pulseNo_isLcd() {
        assertEquals(
            PanelTypeEstimate.LIKELY_LCD,
            estimatePanelType(edgeGlow = true, brightnessPulse = false)
        )
    }

    @Test
    fun panel_glowNo_pulseYes_isOled() {
        assertEquals(
            PanelTypeEstimate.LIKELY_OLED,
            estimatePanelType(edgeGlow = false, brightnessPulse = true)
        )
    }

    @Test
    fun panel_bothYes_isInconclusive() {
        assertEquals(
            PanelTypeEstimate.INCONCLUSIVE,
            estimatePanelType(edgeGlow = true, brightnessPulse = true)
        )
    }

    @Test
    fun panel_bothNo_isInconclusive() {
        assertEquals(
            PanelTypeEstimate.INCONCLUSIVE,
            estimatePanelType(edgeGlow = false, brightnessPulse = false)
        )
    }

    @Test
    fun panel_missingAnswer_isInconclusive() {
        assertEquals(
            PanelTypeEstimate.INCONCLUSIVE,
            estimatePanelType(edgeGlow = null, brightnessPulse = true)
        )
        assertEquals(
            PanelTypeEstimate.INCONCLUSIVE,
            estimatePanelType(edgeGlow = true, brightnessPulse = null)
        )
        assertEquals(
            PanelTypeEstimate.INCONCLUSIVE,
            estimatePanelType(edgeGlow = null, brightnessPulse = null)
        )
    }

    @Test
    fun panel_labels_areEstimated() {
        assertEquals("Likely LCD", PanelTypeEstimate.LIKELY_LCD.label)
        assertEquals("Likely OLED", PanelTypeEstimate.LIKELY_OLED.label)
        assertEquals("Inconclusive", PanelTypeEstimate.INCONCLUSIVE.label)
    }

    // InputDeviceSources decode

    @Test
    fun sources_touchscreenAndKeyboard() {
        val decoded = InputDeviceSources.decode(
            InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_KEYBOARD
        )
        assertEquals(listOf("touchscreen", "keyboard"), decoded)
    }

    @Test
    fun sources_mouseOnly() {
        assertEquals(
            listOf("mouse"),
            InputDeviceSources.decode(InputDevice.SOURCE_MOUSE)
        )
    }

    @Test
    fun sources_gamepadAndJoystick() {
        assertEquals(
            listOf("gamepad", "joystick"),
            InputDeviceSources.decode(
                InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK
            )
        )
    }

    @Test
    fun sources_stylusWithTouchscreen() {
        assertEquals(
            listOf("touchscreen", "stylus"),
            InputDeviceSources.decode(
                InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS
            )
        )
    }

    @Test
    fun sources_empty_isUnknown() {
        assertEquals(listOf("unknown"), InputDeviceSources.decode(0))
    }

    // InputDeviceSources external estimate

    @Test
    fun external_bluetoothKeyboard_isExternal() {
        assertTrue(
            InputDeviceSources.isExternal(
                vendorId = 0x3434,
                isVirtual = false,
                sources = InputDevice.SOURCE_KEYBOARD
            )
        )
    }

    @Test
    fun external_builtinTouchscreen_isNotExternal() {
        assertFalse(
            InputDeviceSources.isExternal(
                vendorId = 0x27C6,
                isVirtual = false,
                sources = InputDevice.SOURCE_TOUCHSCREEN
            )
        )
    }

    @Test
    fun external_vendorZero_isNotExternal() {
        assertFalse(
            InputDeviceSources.isExternal(
                vendorId = 0,
                isVirtual = false,
                sources = InputDevice.SOURCE_KEYBOARD
            )
        )
    }

    @Test
    fun external_virtual_isNotExternal() {
        assertFalse(
            InputDeviceSources.isExternal(
                vendorId = 0x1234,
                isVirtual = true,
                sources = InputDevice.SOURCE_KEYBOARD
            )
        )
    }

    // TouchTestMath

    @Test
    fun gridDims_48dpCells() {
        // 1080x2400 px canvas, 48dp at ~2.6 density ~= 125 px cells
        val (cols, rows) = TouchTestMath.gridDims(1080, 2400, 125f)
        assertEquals(9, cols)
        assertEquals(19, rows)
    }

    @Test
    fun gridDims_minimumsApply() {
        val (cols, rows) = TouchTestMath.gridDims(10, 10, 125f)
        assertEquals(6, cols)
        assertEquals(10, rows)
    }

    @Test
    fun coveragePct_roundsAndClamps() {
        assertEquals(99, TouchTestMath.coveragePct(99, 100))
        assertEquals(0, TouchTestMath.coveragePct(0, 100))
        assertEquals(100, TouchTestMath.coveragePct(60, 60))
        assertEquals(0, TouchTestMath.coveragePct(5, 0))
        assertEquals(100, TouchTestMath.coveragePct(70, 60))
    }

    @Test
    fun unmarkedCells_listsMissed() {
        assertEquals(listOf(1, 3), TouchTestMath.unmarkedCells(4, setOf(0, 2)))
        assertEquals(emptyList<Int>(), TouchTestMath.unmarkedCells(3, setOf(0, 1, 2)))
    }

    @Test
    fun cellLabel_rowCol() {
        assertEquals("R0·C0", TouchTestMath.cellLabel(0, 6))
        assertEquals("R1·C2", TouchTestMath.cellLabel(8, 6))
        assertEquals("R9·C5", TouchTestMath.cellLabel(59, 6))
    }

    @Test
    fun quantizePressure_005Buckets() {
        assertEquals(0.05f, TouchTestMath.quantizePressure(0.06f), 0.001f)
        assertEquals(0.10f, TouchTestMath.quantizePressure(0.08f), 0.001f)
        assertEquals(0.0f, TouchTestMath.quantizePressure(0.02f), 0.001f)
        assertEquals(0.5f, TouchTestMath.quantizePressure(0.5f), 0.001f)
        // 0.04-apart readings that used to count as distinct now share a bucket
        assertEquals(
            TouchTestMath.quantizePressure(0.31f),
            TouchTestMath.quantizePressure(0.33f),
            0.001f
        )
    }
}
