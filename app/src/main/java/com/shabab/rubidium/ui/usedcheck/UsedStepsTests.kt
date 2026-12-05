package com.shabab.rubidium.ui.usedcheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestItemUiState
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.UsedCheckItemDef
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

internal val STEP_5_CAMERA_TEST_IDS = listOf("camera_preview", "flashlight")
internal val STEP_6_AUDIO_BUTTONS_TEST_IDS = listOf(
    "speaker",
    "microphone",
    "vibration",
    "buttons",
    "headset_jack"
)
internal val STEP_7_BIOMETRICS_SENSORS_TEST_IDS = listOf(
    "fingerprint",
    "face_unlock",
    "proximity",
    "light",
    "gyroscope",
    "accelerometer",
    "magnetometer"
)
internal val STEP_8_CONNECTIVITY_TEST_IDS = listOf(
    "wifi_module",
    "bluetooth_module",
    "gps",
    "nfc",
    "call_function"
)

/**
 * Generic step body that takes a list of existing hardware test IDs and renders each
 * as an interactive row with a status LED that opens the test and returns, plus any
 * step-specific manual/guided sub-checks. Skipped or unsupported tests never count as failures.
 */
@Composable
internal fun GenericTestIdsStepBody(
    testIds: List<String>,
    uiState: UsedCheckUiState,
    stepItems: List<UsedCheckItemDef> = emptyList(),
    extraItemIds: List<String> = emptyList(),
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val suiteById = remember(uiState.suiteState.items) {
        uiState.suiteState.items.associateBy { it.def.id }
    }
    val stepItemById = remember(stepItems) {
        stepItems.associateBy { it.id }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("used_check_generic_tests_body"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        testIds.forEach { testId ->
            val testDef = remember(testId) { HardwareTestCatalog.findById(testId) }
            val suiteItem = suiteById[testId]
            val matchingItem = stepItemById[testId] ?: testDef?.let { def ->
                UsedCheckItemDef(
                    id = def.id,
                    title = def.title,
                    tip = def.shortDescription,
                    linkedTestId = def.id
                )
            }
            if (matchingItem != null) {
                UsedTestStatusRow(
                    item = matchingItem,
                    suiteItem = suiteItem,
                    persistedStatus = uiState.activeCheckStatuses[matchingItem.id]
                        ?: UsedCheckStatus.UNTESTED,
                    note = uiState.persisted.checkNotes[matchingItem.id],
                    onOpenTest = { onRunTestItem(matchingItem) },
                    onSetStatus = { next -> onSetStatus(matchingItem.id, next) }
                )
            }
        }

        extraItemIds.forEach { itemId ->
            val item = stepItemById[itemId] ?: return@forEach
            val linkedSuiteItem = item.linkedTestId?.let { suiteById[it] }
            UsedTestStatusRow(
                item = item,
                suiteItem = linkedSuiteItem,
                persistedStatus = uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED,
                note = uiState.persisted.checkNotes[item.id],
                openButtonLabel = when {
                    item.isWhiteWallHint -> "Open camera preview"
                    item.isEarpieceHint -> "Open earpiece route"
                    item.id == "buy_power_button" -> "Open button test"
                    else -> "Open test"
                },
                onOpenTest = item.linkedTestId?.let { { onRunTestItem(item) } },
                onSetStatus = { next -> onSetStatus(item.id, next) }
            )
        }

        Text(
            text = "Skipped or unsupported hardware tests never count as failures.",
            style = typography.label,
            color = colors.muted,
            modifier = Modifier.testTag("used_check_skip_unsupported_note")
        )
    }
}

/**
 * Step 5: Cameras & Flash — camera preview (per lens), flash, and manual White wall spot test.
 */
@Composable
internal fun CamerasAndFlashStepBody(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    GenericTestIdsStepBody(
        testIds = STEP_5_CAMERA_TEST_IDS,
        uiState = uiState,
        stepItems = step.items,
        extraItemIds = listOf("buy_white_wall_spots"),
        onRunTestItem = onRunTestItem,
        onSetStatus = onSetStatus,
        modifier = modifier
    )
}

/**
 * Step 6: Audio & Buttons — speaker, earpiece, microphone, vibration, volume/power buttons, headphone jack.
 */
@Composable
internal fun AudioAndButtonsStepBody(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    GenericTestIdsStepBody(
        testIds = STEP_6_AUDIO_BUTTONS_TEST_IDS,
        uiState = uiState,
        stepItems = step.items,
        extraItemIds = listOf("buy_earpiece", "buy_power_button"),
        onRunTestItem = onRunTestItem,
        onSetStatus = onSetStatus,
        modifier = modifier
    )
}

/**
 * Step 7: Biometrics & Sensors — fingerprint/face, proximity, light, gyroscope, accelerometer, compass.
 */
@Composable
internal fun BiometricsAndSensorsStepBody(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    GenericTestIdsStepBody(
        testIds = STEP_7_BIOMETRICS_SENSORS_TEST_IDS,
        uiState = uiState,
        stepItems = step.items,
        onRunTestItem = onRunTestItem,
        onSetStatus = onSetStatus,
        modifier = modifier
    )
}

/**
 * Step 8: Connectivity & SIM — Wi-Fi, Bluetooth, GPS, NFC, and guided call test.
 */
@Composable
internal fun ConnectivityAndSimStepBody(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    GenericTestIdsStepBody(
        testIds = STEP_8_CONNECTIVITY_TEST_IDS,
        uiState = uiState,
        stepItems = step.items,
        onRunTestItem = onRunTestItem,
        onSetStatus = onSetStatus,
        modifier = modifier
    )
}

/**
 * Step 9: Spec check result row with live match status, differences summary, and full Spec Check launch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpecCheckResultStepBody(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onOpenSpecCheck: () -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val snap = uiState.specSnapshot
    val matched = snap?.matchedSpec
    val diffs = snap?.differenceCount ?: 0

    val resultLabel = when {
        snap == null -> "Checking"
        matched == null -> "No catalog match"
        diffs == 0 -> "All match"
        else -> "$diffs difference${if (diffs == 1) "" else "s"}"
    }
    val resultLedColor = when {
        snap == null -> colors.muted
        matched == null -> colors.warn
        diffs == 0 -> colors.cleanHue
        else -> colors.danger
    }
    val resultPillHue = when {
        snap == null -> colors.well
        matched == null -> colors.warn
        diffs == 0 -> colors.cleanHue
        else -> colors.danger
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        Panel(
            hue = null,
            onClick = {
                triggerHaptic(false)
                onOpenSpecCheck()
            },
            testTag = "used_check_spec_result_row"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(
                        color = resultLedColor,
                        modifier = Modifier.testTag("used_check_spec_led")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = matched?.marketingName ?: (snap?.detectedMarketingName ?: "Spec check"),
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                snap == null -> "Comparing detected hardware against catalog..."
                                matched == null -> "Detected ${snap.detectedModelCode} — tap to pick reference model"
                                diffs == 0 -> "${snap.rows.size} specs verified · no mismatches"
                                else -> "$diffs of ${snap.rows.size} specs differ from official spec"
                            },
                            style = typography.label,
                            color = if (matched != null && diffs > 0) colors.danger else colors.muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = resultLabel,
                    hue = resultPillHue,
                    testTag = "used_check_spec_result_pill"
                )
            }

            if (snap != null && snap.rows.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    snap.rows.take(4).forEach { row ->
                        val rowHue = when (row.led) {
                            SpecCheckLed.MATCH -> colors.cleanHue
                            SpecCheckLed.DIFFERENT -> colors.danger
                            SpecCheckLed.UNKNOWN -> colors.well
                        }
                        LabPill(
                            text = "${row.label}: ${row.led.label}",
                            hue = rowHue
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = "Open Spec Check",
                testTag = "used_check_open_spec_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Verified,
                onClick = {
                    triggerHaptic(false)
                    onOpenSpecCheck()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        step.items.forEach { item ->
            val status = uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED
            UsedTestStatusRow(
                item = item,
                suiteItem = null,
                persistedStatus = status,
                note = uiState.persisted.checkNotes[item.id],
                onOpenTest = null,
                onSetStatus = { next -> onSetStatus(item.id, next) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsedTestStatusRow(
    item: UsedCheckItemDef,
    suiteItem: HardwareTestItemUiState?,
    persistedStatus: UsedCheckStatus,
    note: String?,
    onOpenTest: (() -> Unit)?,
    onSetStatus: (UsedCheckStatus) -> Unit,
    openButtonLabel: String = "Open test"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val isUnsupported = suiteItem?.isSupported == false ||
        suiteItem?.effectiveStatus == TestStatus.NOT_SUPPORTED

    // Skipped or unsupported tests never resolve to failure colors or FAIL status.
    val effectiveStatus = when {
        isUnsupported && persistedStatus != UsedCheckStatus.PASS -> UsedCheckStatus.SKIPPED
        persistedStatus == UsedCheckStatus.UNTESTED -> when (suiteItem?.effectiveStatus) {
            TestStatus.PASS -> UsedCheckStatus.PASS
            TestStatus.FAIL -> UsedCheckStatus.FAIL
            TestStatus.SKIPPED, TestStatus.NOT_SUPPORTED -> UsedCheckStatus.SKIPPED
            else -> UsedCheckStatus.UNTESTED
        }
        else -> persistedStatus
    }

    val statusText = when {
        isUnsupported -> "Unsupported"
        else -> effectiveStatus.label
    }
    val ledColor: Color = when {
        isUnsupported -> colors.muted
        effectiveStatus == UsedCheckStatus.PASS -> colors.cleanHue
        effectiveStatus == UsedCheckStatus.FAIL -> colors.danger
        effectiveStatus == UsedCheckStatus.SKIPPED -> colors.warn
        else -> colors.muted
    }
    val pillHue: Color = when {
        isUnsupported -> colors.well
        effectiveStatus == UsedCheckStatus.PASS -> colors.cleanHue
        effectiveStatus == UsedCheckStatus.FAIL -> colors.danger
        effectiveStatus == UsedCheckStatus.SKIPPED -> colors.warn
        else -> colors.well
    }

    Panel(
        hue = null,
        onClick = onOpenTest?.let { run ->
            {
                triggerHaptic(false)
                run()
            }
        },
        testTag = "used_check_item_${item.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(
                    color = ledColor,
                    modifier = Modifier.testTag("check_led_${item.id}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.tip,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = statusText,
                hue = pillHue,
                testTag = "check_status_pill_${item.id}"
            )
        }

        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = note,
                style = typography.label,
                color = colors.ink,
                modifier = Modifier.testTag("check_note_${item.id}")
            )
        }

        if (onOpenTest != null) {
            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = if (isUnsupported) "View availability" else openButtonLabel,
                testTag = "check_run_${item.id}",
                variant = if (isUnsupported) InkButtonVariant.QUIET else InkButtonVariant.INK,
                icon = Icons.Rounded.PlayArrow,
                onClick = {
                    triggerHaptic(false)
                    onOpenTest()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Pass",
                testTag = "check_pass_${item.id}",
                variant = if (!isUnsupported && effectiveStatus == UsedCheckStatus.PASS) {
                    InkButtonVariant.SIGNAL
                } else {
                    InkButtonVariant.QUIET
                },
                hue = if (!isUnsupported && effectiveStatus == UsedCheckStatus.PASS) colors.cleanHue else null,
                compact = true,
                enabled = !isUnsupported,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.PASS)
                }
            )
            InkButton(
                text = "Fail",
                testTag = "check_fail_${item.id}",
                variant = if (!isUnsupported && effectiveStatus == UsedCheckStatus.FAIL) {
                    InkButtonVariant.SIGNAL
                } else {
                    InkButtonVariant.QUIET
                },
                hue = if (!isUnsupported && effectiveStatus == UsedCheckStatus.FAIL) colors.danger else null,
                compact = true,
                enabled = !isUnsupported,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.FAIL)
                }
            )
            InkButton(
                text = if (isUnsupported) "Unsupported" else "Skip",
                testTag = "check_skip_${item.id}",
                variant = if (isUnsupported || effectiveStatus == UsedCheckStatus.SKIPPED) {
                    InkButtonVariant.SIGNAL
                } else {
                    InkButtonVariant.QUIET
                },
                hue = if (isUnsupported || effectiveStatus == UsedCheckStatus.SKIPPED) colors.warn else null,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    onSetStatus(UsedCheckStatus.SKIPPED)
                }
            )
        }
    }
}
