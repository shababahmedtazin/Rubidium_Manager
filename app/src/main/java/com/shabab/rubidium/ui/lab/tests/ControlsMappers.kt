package com.shabab.rubidium.ui.lab.tests

import android.hardware.biometrics.BiometricManager
import android.view.KeyEvent

/**
 * W4.5 — pure mappers for the Controls tests, kept out of the composables
 * so they are unit-testable.
 */

/** Readiness of a biometric sensor from a [BiometricManager.canAuthenticate] code. */
enum class BiometricReadiness {
    READY,
    NONE_ENROLLED,
    NO_SENSOR
}

fun biometricReadiness(canAuthenticateCode: Int): BiometricReadiness =
    when (canAuthenticateCode) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricReadiness.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricReadiness.NONE_ENROLLED
        else -> BiometricReadiness.NO_SENSOR
    }

/**
 * Number of ringer-mode transitions in a mode log (adjacent changes).
 * The Ringer test suggests Pass at >= 2.
 */
fun ringerTransitions(modes: List<Int>): Int {
    var changes = 0
    for (i in 1 until modes.size) {
        if (modes[i] != modes[i - 1]) changes += 1
    }
    return changes
}

/** Buttons test: auto-suggest Pass when both volume keys were seen. */
fun buttonsSuggestPass(volumeUpDetected: Boolean, volumeDownDetected: Boolean): Boolean =
    volumeUpDetected && volumeDownDetected

/**
 * Keys the system (or another test) already handles: volume, power,
 * back/home/app-switch, wake/sleep. The Programmable-keys test ignores
 * these and captures everything else.
 */
fun isStandardHandledKey(keyCode: Int): Boolean =
    keyCode in setOf(
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_APP_SWITCH,
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_SOFT_SLEEP
    )
