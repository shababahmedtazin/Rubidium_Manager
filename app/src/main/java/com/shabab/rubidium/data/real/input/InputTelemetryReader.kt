package com.shabab.rubidium.data.real.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import android.view.MotionEvent
import com.shabab.rubidium.data.model.InputDeviceEntry
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/**
 * W4.4 — real Input module data from [InputManager] and [VibratorManager].
 *
 * Devices are live: [observeDevices] registers an
 * [InputManager.InputDeviceListener] while collected, so plugging an OTG
 * keyboard (or unplugging it) updates the list without leaving the tab.
 *
 * Honesty rules (spec W4.4):
 * - Names, vendor/product IDs, sources, descriptor, motion ranges and
 *   isVirtual come from the [InputDevice] itself — nothing invented.
 * - External is an *estimate* ([InputDeviceSources.isExternal]).
 * - Max hardware pointers: no public API exposes it, so the repository
 *   reports null and the UI shows the max seen in the session.
 * - Haptics actuator model: no public API exposes it — reported as
 *   "Not exposed by Android". Amplitude control and per-primitive
 *   support ARE real ([Vibrator.hasAmplitudeControl],
 *   [Vibrator.arePrimitivesSupported]); only supported primitives are
 *   listed. PWLE envelope support has no public query either.
 * - Touch latency is NOT measured here: it is the input-to-app dispatch
 *   delay sampled live in the Touch tab (see InputTouchLab) and shown
 *   there; the repository leaves the value as "—".
 */
data class InputHapticsInfo(
    val actuator: String,
    val amplitudeControl: String,
    val primitives: List<String>,
    val envelopeSupport: String
)

class InputTelemetryReader(private val appContext: Context) {

    private val inputManager: InputManager =
        appContext.getSystemService(Context.INPUT_SERVICE) as InputManager

    fun observeDevices(): Flow<List<InputDeviceEntry>> = callbackFlow {
        fun snapshot(): List<InputDeviceEntry> =
            inputManager.inputDeviceIds.map { id ->
                inputManager.getInputDevice(id)?.let { toEntry(it) }
            }.filterNotNull().sortedWith(compareBy({ it.isExternal }, { it.inputId }))

        trySend(snapshot())
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                trySend(snapshot())
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                trySend(snapshot())
            }

            override fun onInputDeviceChanged(deviceId: Int) {
                trySend(snapshot())
            }
        }
        inputManager.registerInputDeviceListener(listener, null)
        awaitClose { inputManager.unregisterInputDeviceListener(listener) }
    }.flowOn(Dispatchers.IO)

    fun readHaptics(): InputHapticsInfo {
        val manager =
            appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        val vibrator = manager?.defaultVibrator
        if (vibrator == null || !vibrator.hasVibrator()) {
            return InputHapticsInfo(
                actuator = "No vibrator reported",
                amplitudeControl = "No vibrator reported",
                primitives = emptyList(),
                envelopeSupport = "No vibrator reported"
            )
        }
        val supported = PRIMITIVES.filter { (code, _) ->
            runCatching { vibrator.arePrimitivesSupported(code).firstOrNull() == true }.getOrDefault(false)
        }.map { (_, label) -> label }
        return InputHapticsInfo(
            actuator = "Not exposed by Android",
            amplitudeControl = if (vibrator.hasAmplitudeControl()) {
                "Supported"
            } else {
                "Not supported"
            },
            primitives = supported,
            envelopeSupport = "Not exposed by Android"
        )
    }

    fun toEntry(device: InputDevice): InputDeviceEntry {
        val sources = InputDeviceSources.decode(device.sources)
        val external = InputDeviceSources.isExternal(device.vendorId, device.isVirtual, device.sources)
        val touchDimensions = if (
            device.sources and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN
        ) {
            val xRange = device.getMotionRange(MotionEvent.AXIS_X)
            val yRange = device.getMotionRange(MotionEvent.AXIS_Y)
            if (xRange != null && yRange != null) {
                val w = (xRange.max - xRange.min).toInt()
                val h = (yRange.max - yRange.min).toInt()
                "$w × $h px (motion range)"
            } else {
                null
            }
        } else {
            null
        }
        val statusLabel = buildString {
            append(if (external) "External (estimated)" else "Built-in")
            append(" · ")
            append(sources.joinToString(", "))
        }
        return InputDeviceEntry(
            id = "dev_${device.id}",
            inputId = device.id,
            name = device.name.ifBlank { "Unknown input device" },
            vendorIdHex = "0x%04X".format(Locale.US, device.vendorId),
            productIdHex = "0x%04X".format(Locale.US, device.productId),
            sources = sources,
            isExternal = external,
            statusLabel = statusLabel,
            touchDimensions = touchDimensions,
            descriptorHash = sha1First8(device.descriptor),
            isVirtual = device.isVirtual,
            controllerNumber = device.controllerNumber,
            hasVibrator = runCatching { device.vibrator.hasVibrator() }.getOrDefault(false)
        )
    }

    private fun sha1First8(descriptor: String): String {
        val digest = runCatching {
            MessageDigest.getInstance("SHA-1")
                .digest(descriptor.toByteArray(Charsets.UTF_8))
        }.getOrNull() ?: return ""
        return digest.joinToString("") { "%02x".format(Locale.US, it) }.take(8)
    }

    companion object {
        private val PRIMITIVES = listOf(
            VibrationEffect.Composition.PRIMITIVE_CLICK to "Click",
            VibrationEffect.Composition.PRIMITIVE_TICK to "Tick",
            VibrationEffect.Composition.PRIMITIVE_LOW_TICK to "Low tick",
            VibrationEffect.Composition.PRIMITIVE_THUD to "Thud",
            VibrationEffect.Composition.PRIMITIVE_SPIN to "Spin",
            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE to "Quick rise",
            VibrationEffect.Composition.PRIMITIVE_SLOW_RISE to "Slow rise"
        )
    }
}
