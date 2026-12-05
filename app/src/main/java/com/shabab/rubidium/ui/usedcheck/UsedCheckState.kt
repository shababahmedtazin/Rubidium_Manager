package com.shabab.rubidium.ui.usedcheck

import com.shabab.rubidium.data.model.StepLedStatus
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckStepDef

typealias UsedCheckState = UsedCheckUiState

data class UsedCheckStepProgress(
    val mode: UsedCheckMode,
    val activeStepIndex: Int,
    val totalSteps: Int,
    val completedStepsCount: Int,
    val stepLeds: Map<String, StepLedStatus>,
    val activeStep: UsedCheckStepDef
) {
    val progressFraction: Float
        get() = ((activeStepIndex + 1).toFloat() / totalSteps.coerceAtLeast(1).toFloat())
            .coerceIn(0f, 1f)
}

fun UsedCheckUiState.toStepProgress(): UsedCheckStepProgress = UsedCheckStepProgress(
    mode = persisted.mode,
    activeStepIndex = activeStepIndex,
    totalSteps = steps.size,
    completedStepsCount = completedStepsCount,
    stepLeds = stepStatuses,
    activeStep = activeStep
)
