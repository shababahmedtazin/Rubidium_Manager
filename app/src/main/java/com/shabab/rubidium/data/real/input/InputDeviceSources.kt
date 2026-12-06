package com.shabab.rubidium.data.real.input

import android.view.InputDevice

/**
 * W4.4 — pure decoding of [InputDevice] source bitmasks and the
 * "external peripheral" estimate, kept pure so it is unit-testable
 * without an [InputDevice] instance.
 *
 * External is an estimate, not a fact: Android reports no
 * built-in/external flag. Rule (spec W4.4): vendorId != 0 AND not
 * virtual AND no touchscreen source. A built-in touchscreen always
 * carries SOURCE_TOUCHSCREEN, so it never counts as external; a
 * Bluetooth keyboard (vendorId != 0, keyboard source) does.
 */
object InputDeviceSources {

    fun decode(sources: Int): List<String> {
        val out = ArrayList<String>()
        if (sources and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN) {
            out += "touchscreen"
        }
        if (sources and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD) {
            out += "keyboard"
        }
        if (sources and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE) {
            out += "mouse"
        }
        if (sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD) {
            out += "gamepad"
        }
        if (sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            out += "joystick"
        }
        if (sources and InputDevice.SOURCE_STYLUS == InputDevice.SOURCE_STYLUS) {
            out += "stylus"
        }
        if (sources and InputDevice.SOURCE_TRACKBALL == InputDevice.SOURCE_TRACKBALL) {
            out += "trackball"
        }
        if (sources and InputDevice.SOURCE_TOUCHPAD == InputDevice.SOURCE_TOUCHPAD) {
            out += "touchpad"
        }
        if (sources and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD) {
            out += "dpad"
        }
        if (sources and InputDevice.SOURCE_TOUCH_NAVIGATION == InputDevice.SOURCE_TOUCH_NAVIGATION) {
            out += "touch navigation"
        }
        if (out.isEmpty()) out += "unknown"
        return out
    }

    fun isExternal(vendorId: Int, isVirtual: Boolean, sources: Int): Boolean =
        vendorId != 0 && !isVirtual &&
            sources and InputDevice.SOURCE_TOUCHSCREEN != InputDevice.SOURCE_TOUCHSCREEN
}
