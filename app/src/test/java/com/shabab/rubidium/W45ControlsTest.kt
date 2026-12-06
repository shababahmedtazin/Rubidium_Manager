package com.shabab.rubidium

import android.hardware.biometrics.BiometricManager
import android.media.AudioManager
import android.view.KeyEvent
import com.shabab.rubidium.ui.lab.tests.BiometricReadiness
import com.shabab.rubidium.ui.lab.tests.biometricReadiness
import com.shabab.rubidium.ui.lab.tests.buttonsSuggestPass
import com.shabab.rubidium.ui.lab.tests.isStandardHandledKey
import com.shabab.rubidium.ui.lab.tests.ringerTransitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class W45ControlsTest {

    // biometricReadiness: BiometricManager code -> readiness

    @Test
    fun biometric_success_isReady() {
        assertEquals(
            BiometricReadiness.READY,
            biometricReadiness(BiometricManager.BIOMETRIC_SUCCESS)
        )
    }

    @Test
    fun biometric_noneEnrolled() {
        assertEquals(
            BiometricReadiness.NONE_ENROLLED,
            biometricReadiness(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
        )
    }

    @Test
    fun biometric_noHardware_isNoSensor() {
        assertEquals(
            BiometricReadiness.NO_SENSOR,
            biometricReadiness(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        )
    }

    @Test
    fun biometric_hwUnavailable_isNoSensor() {
        assertEquals(
            BiometricReadiness.NO_SENSOR,
            biometricReadiness(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE)
        )
    }

    @Test
    fun biometric_securityUpdateRequired_isNoSensor() {
        assertEquals(
            BiometricReadiness.NO_SENSOR,
            biometricReadiness(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED)
        )
    }

    // ringerTransitions: adjacent changes in a mode log

    @Test
    fun ringer_noChanges() {
        assertEquals(
            0,
            ringerTransitions(
                listOf(
                    AudioManager.RINGER_MODE_NORMAL,
                    AudioManager.RINGER_MODE_NORMAL,
                    AudioManager.RINGER_MODE_NORMAL
                )
            )
        )
    }

    @Test
    fun ringer_twoChanges_passesThreshold() {
        assertEquals(
            2,
            ringerTransitions(
                listOf(
                    AudioManager.RINGER_MODE_NORMAL,
                    AudioManager.RINGER_MODE_VIBRATE,
                    AudioManager.RINGER_MODE_SILENT
                )
            )
        )
    }

    @Test
    fun ringer_backAndForth_countsEach() {
        assertEquals(
            3,
            ringerTransitions(
                listOf(
                    AudioManager.RINGER_MODE_NORMAL,
                    AudioManager.RINGER_MODE_VIBRATE,
                    AudioManager.RINGER_MODE_NORMAL,
                    AudioManager.RINGER_MODE_VIBRATE
                )
            )
        )
    }

    @Test
    fun ringer_singleEntry_noTransitions() {
        assertEquals(0, ringerTransitions(listOf(AudioManager.RINGER_MODE_NORMAL)))
        assertEquals(0, ringerTransitions(emptyList()))
    }

    // buttonsSuggestPass: both volume keys

    @Test
    fun buttons_bothVolumeKeys_pass() {
        assertTrue(buttonsSuggestPass(volumeUpDetected = true, volumeDownDetected = true))
    }

    @Test
    fun buttons_onlyOneVolumeKey_noPass() {
        assertFalse(buttonsSuggestPass(volumeUpDetected = true, volumeDownDetected = false))
        assertFalse(buttonsSuggestPass(volumeUpDetected = false, volumeDownDetected = true))
        assertFalse(buttonsSuggestPass(volumeUpDetected = false, volumeDownDetected = false))
    }

    // isStandardHandledKey

    @Test
    fun standardKeys_areHandled() {
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_POWER))
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_BACK))
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_HOME))
        assertTrue(isStandardHandledKey(KeyEvent.KEYCODE_APP_SWITCH))
    }

    @Test
    fun programmableKeys_areNotStandard() {
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_ASSIST))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_STEM_1))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_STEM_2))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_STEM_3))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_UNKNOWN))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertFalse(isStandardHandledKey(KeyEvent.KEYCODE_CAMERA))
    }
}
