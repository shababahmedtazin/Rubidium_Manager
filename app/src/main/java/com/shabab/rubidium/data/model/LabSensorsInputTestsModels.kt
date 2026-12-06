package com.shabab.rubidium.data.model

import com.shabab.rubidium.ui.design.shapes.RubidiumShape

enum class LabSensorGroup(val title: String, val sortOrder: Int) {
    MOTION("Motion", 0),
    POSITION("Position", 1),
    ENVIRONMENT("Environment", 2),
    OTHER("Other", 3)
}

enum class LabSensorVisualKind {
    BUBBLE_LEVEL,
    COMPASS,
    LUX_METER,
    PROXIMITY_DOT,
    BAROMETER_DIAL,
    SCALAR_WAVE
}

enum class LabTestOutcome(val label: String) {
    PENDING("Not run"),
    PASS("Pass"),
    FAIL("Fail"),
    SKIPPED("Skipped")
}

data class LabSensorEntry(
    val id: String,
    val name: String,
    val group: LabSensorGroup,
    val shape: RubidiumShape,
    val visualKind: LabSensorVisualKind,
    val unit: String,
    val hasThreeAxes: Boolean,
    val x: Float,
    val y: Float,
    val z: Float,
    val liveSummary: String,
    val history: List<Float>,
    val vendor: String,
    val sensorTypeString: String,
    val powerMa: String,
    val resolution: String,
    val maxRange: String,
    val minDelayUs: String,
    val fifoSize: String,
    val isWakeUp: Boolean,
    val isDynamic: Boolean,
    val availability: LabAvailability = LabAvailability.Available,
    val requiresActivityPermission: Boolean = false,
    val testOutcome: LabTestOutcome = LabTestOutcome.PENDING,
    val testSummaryNote: String = ""
)

data class SensorsModuleTelemetry(
    val availability: LabAvailability,
    val hasActivityPermission: Boolean,
    val activeCount: Int,
    val totalCount: Int,
    val sensors: List<LabSensorEntry>
)

data class InputDeviceEntry(
    val id: String,
    val inputId: Int = 1,
    val name: String,
    val vendorIdHex: String,
    val productIdHex: String,
    val sources: List<String>,
    val isExternal: Boolean,
    val statusLabel: String,
    val touchDimensions: String? = null,
    val descriptorHash: String = "",
    /** True for software/virtual devices (API 31+); shown in the detail sheet. */
    val isVirtual: Boolean = false,
    /** Gamepad/joystick controller number, 0 when not a controller. */
    val controllerNumber: Int = 0,
    /** Whether the device's own vibrator reports a vibrator. */
    val hasVibrator: Boolean = false
)

data class KeyEventRecord(
    val id: Long,
    val keyName: String,
    val keyCode: Int,
    val actionLabel: String,
    val timestampLabel: String
)

data class InputModuleTelemetry(
    val availability: LabAvailability,
    /** Hardware max simultaneous pointers. Null = no public Android API
     *  exposes it; the UI shows the max seen in the session instead. */
    val maxSupportedPointers: Int?,
    val touchLatencyValue: String,
    val touchLatencyInfoTitle: String,
    val touchLatencyInfoBody: String,
    val devices: List<InputDeviceEntry>,
    val externalPeripheralSummary: String,
    val externalPeripheralCount: Int,
    val hapticsActuator: String,
    val hapticsAmplitudeControl: String,
    val hapticsPrimitives: List<String>,
    val hapticsEnvelopeSupport: String
)
