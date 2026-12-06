package com.shabab.rubidium.ui.usedcheck

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shabab.rubidium.data.DataStorePreferencesRepository
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.fake.FakeUtilityRepository
import com.shabab.rubidium.data.model.BatteryVerdictTier
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.UsedCheckBatteryVerdict
import com.shabab.rubidium.data.model.UsedCheckItemDef
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.ChargerTesterScreen
import com.shabab.rubidium.ui.utility.ChargerTesterViewModel
import com.shabab.rubidium.ui.utility.WaterTestScreen

/**
 * Step 2: Body and water manual checklist with one-line inspection tips and optional photo notes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BodyAndWaterStepContent(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    onAttachPhotoUri: (String) -> Unit,
    onRemovePhotoUri: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()
    var showWaterTest by rememberSaveable { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachPhotoUri(uri.toString())
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        step.items.forEach { item ->
            val status = uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED
            UsedCheckManualRowCard(
                item = item,
                status = status,
                note = uiState.persisted.checkNotes[item.id],
                onSetStatus = { next -> onSetStatus(item.id, next) }
            )
        }

        Panel(
            hue = null,
            testTag = "used_check_water_test_panel"
        ) {
            ListRow(
                title = "Water resistance test",
                subtitle = "Barometric seal check for IP-rated phones (estimate)",
                icon = Icons.Rounded.WaterDrop,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.appsHue,
                testTag = "used_check_water_test_link",
                onClick = {
                    triggerHaptic(false)
                    showWaterTest = true
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open water resistance test",
                        tint = colors.muted,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                }
            )
        }

        Panel(
            hue = null,
            testTag = "used_check_photos_panel"
        ) {
            Text(
                text = "Inspection photos (optional)",
                style = typography.panelTitle,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Attach photos of frame edges, ports, or LDI strips for the report.",
                style = typography.body,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = "Attach photo (${uiState.persisted.attachedPhotoUris.size}/8)",
                testTag = "used_check_add_photo_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.PhotoCamera,
                enabled = uiState.persisted.attachedPhotoUris.size < 8,
                onClick = {
                    triggerHaptic(false)
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (uiState.persisted.attachedPhotoUris.isNotEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    uiState.persisted.attachedPhotoUris.forEachIndexed { idx, uri ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(radii.chip))
                                .background(colors.well)
                                .padding(start = spacing.sm, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Photo ${idx + 1}",
                                style = typography.label,
                                color = colors.ink
                            )
                            IconButton(
                                onClick = {
                                    triggerHaptic(false)
                                    onRemovePhotoUri(uri)
                                },
                                modifier = Modifier
                                    .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                                    .testTag("used_check_remove_photo_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove photo ${idx + 1}",
                                    tint = colors.muted,
                                    modifier = Modifier.size(sizes.iconSm)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showWaterTest) {
        Dialog(
            onDismissRequest = { showWaterTest = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            BackHandler { showWaterTest = false }
            WaterTestScreen(
                onBack = { showWaterTest = false },
                onShowSnackbar = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Step 3: Screen — lists the 4 existing screen tests with Pass/Fail LEDs that launch them directly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreenTestsStepContent(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onRunTestItem: (UsedCheckItemDef) -> Unit,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        step.items.forEach { item ->
            val suiteStatus = item.linkedTestId?.let { testId ->
                uiState.suiteState.items.firstOrNull { it.def.id == testId }?.effectiveStatus
            }
            val effectiveCheckStatus = when (uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED) {
                UsedCheckStatus.UNTESTED -> when (suiteStatus) {
                    TestStatus.PASS -> UsedCheckStatus.PASS
                    TestStatus.FAIL -> UsedCheckStatus.FAIL
                    TestStatus.SKIPPED, TestStatus.NOT_SUPPORTED -> UsedCheckStatus.SKIPPED
                    else -> UsedCheckStatus.UNTESTED
                }
                else -> uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED
            }
            val ledColor = statusLedColor(effectiveCheckStatus)
            val pillHue = statusPillHue(effectiveCheckStatus)
            val testDef = remember(item.linkedTestId) {
                item.linkedTestId?.let { HardwareTestCatalog.findById(it) }
            }

            Panel(
                hue = null,
                onClick = {
                    triggerHaptic(false)
                    onRunTestItem(item)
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
                                text = testDef?.shortDescription ?: item.tip,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(spacing.sm))
                    LabPill(
                        text = effectiveCheckStatus.label,
                        hue = pillHue,
                        testTag = "check_status_pill_${item.id}"
                    )
                }

                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Open ${item.title}",
                    testTag = "check_run_${item.id}",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        triggerHaptic(false)
                        onRunTestItem(item)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    StatusButtonsRow(
                        itemId = item.id,
                        status = effectiveCheckStatus,
                        onSetStatus = { next -> onSetStatus(item.id, next) }
                    )
                }
            }
        }
    }
}

/**
 * Step 4: Battery — health estimate & cycles from existing battery data, verdict Pill,
 * 100% replaced-battery note, button opening Charger tester, and step checks.
 */
@Composable
internal fun BatteryVerdictStepContent(
    step: UsedCheckStepDef,
    uiState: UsedCheckUiState,
    onSetStatus: (itemId: String, status: UsedCheckStatus) -> Unit,
    onRunChargeCheckItem: (UsedCheckItemDef) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** W10.4 — the real utility repository (charger readings are DataStore-persisted). Null = preview fallback. */
    utilityRepository: UtilityRepository? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var showChargerTester by rememberSaveable { mutableStateOf(false) }

    val verdict: UsedCheckBatteryVerdict = uiState.batteryVerdict
    val tierHue = when (verdict.tier) {
        BatteryVerdictTier.GOOD -> colors.cleanHue
        BatteryVerdictTier.FAIR -> colors.filesHue
        BatteryVerdictTier.REPLACE_SOON -> colors.danger
        BatteryVerdictTier.NEEDS_TEST -> colors.warn
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        Panel(
            hue = null,
            testTag = "used_check_battery_verdict_panel"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Battery health estimate (Estimated)",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Numeral(
                        text = verdict.healthPercent?.toString() ?: "—",
                        unit = when {
                            verdict.healthPercent == null -> "No estimate yet"
                            verdict.cycles == null -> "% · cycles unknown"
                            else -> "% · ${verdict.cycles} cycles"
                        },
                        size = NumeralSize.TITLE_32,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = verdict.tier.pillLabel,
                    hue = tierHue,
                    testTag = "used_check_battery_verdict_pill"
                )
            }

            Spacer(Modifier.height(spacing.sm))
            Text(
                text = verdict.tier.guidance,
                style = typography.body,
                color = colors.ink
            )
            // W10.4 — the replaced-battery note is conditional (only
            // when the evidence supports it); an empty note renders
            // nothing instead of a blank line.
            if (verdict.ageReplacementNote.isNotBlank()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = verdict.ageReplacementNote,
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("used_check_battery_100_note")
                )
            }

            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = "Open Charger tester",
                testTag = "used_check_charge_test_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.ElectricalServices,
                onClick = {
                    triggerHaptic(false)
                    showChargerTester = true
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        step.items.forEach { item ->
            val status = uiState.activeCheckStatuses[item.id] ?: UsedCheckStatus.UNTESTED
            UsedCheckManualRowCard(
                item = item,
                status = status,
                note = uiState.persisted.checkNotes[item.id],
                runButtonLabel = if (item.linkedTestId == "charger") "Run quick charger check" else null,
                onRunLinkedTest = item.linkedTestId?.let { { onRunChargeCheckItem(item) } },
                onSetStatus = { next -> onSetStatus(item.id, next) }
            )
        }
    }

    if (showChargerTester) {
        val chargerVm: ChargerTesterViewModel = viewModel(
            key = "used_check_charger_tester",
            factory = remember(context) {
                val prefsRepo = DataStorePreferencesRepository(context.applicationContext)
                ChargerTesterViewModel.Factory(
                    // W10.4 — the real repository (DataStore-persisted
                    // readings); the bare fake is only the preview fallback.
                    utilityRepository = utilityRepository ?: FakeUtilityRepository(prefsRepo),
                    preferencesRepository = prefsRepo
                )
            }
        )
        Dialog(
            onDismissRequest = { showChargerTester = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            BackHandler { showChargerTester = false }
            ChargerTesterScreen(
                viewModel = chargerVm,
                onBack = { showChargerTester = false },
                onShowSnackbar = onShowMessage,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsedCheckManualRowCard(
    item: UsedCheckItemDef,
    status: UsedCheckStatus,
    note: String?,
    onSetStatus: (UsedCheckStatus) -> Unit,
    runButtonLabel: String? = null,
    onRunLinkedTest: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val ledColor = statusLedColor(status)
    val pillHue = statusPillHue(status)

    Panel(
        hue = null,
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
                Text(
                    text = item.title,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = status.label,
                hue = pillHue,
                testTag = "check_status_pill_${item.id}"
            )
        }

        Spacer(Modifier.height(spacing.xs))
        Text(
            text = item.tip,
            style = typography.body,
            color = colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = note,
                style = typography.label,
                color = colors.ink,
                modifier = Modifier.testTag("check_note_${item.id}")
            )
        }

        if (onRunLinkedTest != null && runButtonLabel != null) {
            Spacer(Modifier.height(spacing.md))
            InkButton(
                text = runButtonLabel,
                testTag = "check_run_${item.id}",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.BatteryChargingFull,
                onClick = {
                    triggerHaptic(false)
                    onRunLinkedTest()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(spacing.md))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            StatusButtonsRow(
                itemId = item.id,
                status = status,
                onSetStatus = onSetStatus
            )
        }
    }
}

@Composable
private fun StatusButtonsRow(
    itemId: String,
    status: UsedCheckStatus,
    onSetStatus: (UsedCheckStatus) -> Unit
) {
    val colors = RubidiumTheme.colors
    val triggerHaptic = rememberInstrumentHaptic()

    InkButton(
        text = "Pass",
        testTag = "check_pass_$itemId",
        variant = if (status == UsedCheckStatus.PASS) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
        hue = if (status == UsedCheckStatus.PASS) colors.cleanHue else null,
        compact = true,
        onClick = {
            triggerHaptic(false)
            onSetStatus(UsedCheckStatus.PASS)
        }
    )
    InkButton(
        text = "Fail",
        testTag = "check_fail_$itemId",
        variant = if (status == UsedCheckStatus.FAIL) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
        hue = if (status == UsedCheckStatus.FAIL) colors.danger else null,
        compact = true,
        onClick = {
            triggerHaptic(false)
            onSetStatus(UsedCheckStatus.FAIL)
        }
    )
    InkButton(
        text = "Skip",
        testTag = "check_skip_$itemId",
        variant = if (status == UsedCheckStatus.SKIPPED) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
        hue = if (status == UsedCheckStatus.SKIPPED) colors.warn else null,
        compact = true,
        onClick = {
            triggerHaptic(false)
            onSetStatus(UsedCheckStatus.SKIPPED)
        }
    )
}

@Composable
private fun statusLedColor(status: UsedCheckStatus) = when (status) {
    UsedCheckStatus.PASS -> RubidiumTheme.colors.cleanHue
    UsedCheckStatus.FAIL -> RubidiumTheme.colors.danger
    UsedCheckStatus.SKIPPED -> RubidiumTheme.colors.warn
    UsedCheckStatus.UNTESTED -> RubidiumTheme.colors.muted
}

@Composable
private fun statusPillHue(status: UsedCheckStatus) = when (status) {
    UsedCheckStatus.PASS -> RubidiumTheme.colors.cleanHue
    UsedCheckStatus.FAIL -> RubidiumTheme.colors.danger
    UsedCheckStatus.SKIPPED -> RubidiumTheme.colors.warn
    UsedCheckStatus.UNTESTED -> RubidiumTheme.colors.well
}
