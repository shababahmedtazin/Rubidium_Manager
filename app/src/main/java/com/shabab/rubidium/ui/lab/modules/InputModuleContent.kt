package com.shabab.rubidium.ui.lab.modules

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.ui.platform.LocalContext
import com.shabab.rubidium.data.model.InputDeviceEntry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.KeyEventRecord
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@Composable
internal fun ColumnScope.InputPlateHero(
    telemetry: InputModuleTelemetry,
    activeTab: String,
    maxPointersReached: Int,
    capturedKeyCount: Int,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val plateHue = colors.hardwareHue

    val (heroVal, heroUnit, subtitle) = when (activeTab) {
        "Keys" -> Triple(
            if (availability is LabAvailability.Unsupported) "—" else "$capturedKeyCount",
            if (availability is LabAvailability.Unsupported) null else "events",
            "Volume & media key listener · Power key excluded"
        )
        "Devices" -> Triple(
            if (availability is LabAvailability.Unsupported) "—" else "${telemetry.devices.size}",
            if (availability is LabAvailability.Unsupported) null else "devices",
            "${telemetry.externalPeripheralCount} external · ${telemetry.devices.size} total"
        )
        else -> Triple(
            // W4.4 — no API exposes the hardware max; the hero shows the
            // max reached in this session, not an invented "10-pt".
            if (availability is LabAvailability.Unsupported) "—" else {
                telemetry.maxSupportedPointers?.let { "$it-pt" } ?: "$maxPointersReached-pt"
            },
            if (availability is LabAvailability.Unsupported) null else {
                if (telemetry.maxSupportedPointers != null) "touch" else "reached"
            },
            "Max pointers reached: $maxPointersReached"
        )
    }

    Numeral(
        text = heroVal,
        unit = heroUnit,
        size = NumeralSize.TITLE_32,
        color = fg,
        modifier = Modifier.testTag("input_hero_value")
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (availability is LabAvailability.Unsupported) "Not on this device" else subtitle,
        style = typography.label,
        color = colors.mutedOn(plateHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

internal fun LazyListScope.inputModuleItems(
    telemetry: InputModuleTelemetry,
    activeTab: String,
    activePointers: List<TouchPointerSnapshot>,
    maxPointersReached: Int,
    gestureLog: List<TouchGestureEvent>,
    keyEvents: List<KeyEventRecord>,
    onPointersUpdated: (List<TouchPointerSnapshot>) -> Unit,
    onGestureDetected: (String, String) -> Unit,
    onOpenFullscreenTouchLab: () -> Unit,
    onResetTouchLab: () -> Unit,
    onRecordKeyEvent: (String, Int, String) -> Unit,
    onClearKeyEvents: () -> Unit,
    onSelectDevice: (InputDeviceEntry) -> Unit = {},
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit,
    /** W4.4 — measured input-to-app delay label from the Touch tab
     *  (null until the first touch); overrides the repository value. */
    measuredLatencyLabel: String? = null,
    onLatencySample: (Float) -> Unit = {}
) {
    if (telemetry.availability is LabAvailability.Unsupported) return

    when (activeTab) {
        "Keys" -> inputKeysTabItems(
            keyEvents = keyEvents,
            onRecordKeyEvent = onRecordKeyEvent,
            onClearKeyEvents = onClearKeyEvents
        )
        "Devices" -> inputDevicesTabItems(
            telemetry = telemetry,
            onSelectDevice = onSelectDevice,
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast
        )
        else -> inputTouchTabItems(
            telemetry = telemetry,
            activePointers = activePointers,
            maxPointersReached = maxPointersReached,
            gestureLog = gestureLog,
            onPointersUpdated = onPointersUpdated,
            onGestureDetected = onGestureDetected,
            onOpenFullscreenTouchLab = onOpenFullscreenTouchLab,
            onResetTouchLab = onResetTouchLab,
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast,
            measuredLatencyLabel = measuredLatencyLabel,
            onLatencySample = onLatencySample
        )
    }
}

private fun LazyListScope.inputTouchTabItems(
    telemetry: InputModuleTelemetry,
    activePointers: List<TouchPointerSnapshot>,
    maxPointersReached: Int,
    gestureLog: List<TouchGestureEvent>,
    onPointersUpdated: (List<TouchPointerSnapshot>) -> Unit,
    onGestureDetected: (String, String) -> Unit,
    onOpenFullscreenTouchLab: () -> Unit,
    onResetTouchLab: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit,
    measuredLatencyLabel: String? = null,
    onLatencySample: (Float) -> Unit = {}
) {
    item(key = "input_touch_lab_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography

        Panel(modifier = Modifier.testTag("input_touch_lab_panel")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Touch lab",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "Active: ${activePointers.size} · Max reached: $maxPointersReached",
                        style = typography.label,
                        color = colors.muted,
                        modifier = Modifier.testTag("input_max_pointers_text")
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = telemetry.maxSupportedPointers?.let { "Max $maxPointersReached / $it" }
                        ?: "Max reached $maxPointersReached",
                    hue = colors.well
                )
            }

            Spacer(Modifier.height(spacing.md))

            MultiTouchTrackerSurface(
                activePointers = activePointers,
                maxPointersReached = maxPointersReached,
                onPointersUpdated = onPointersUpdated,
                onGestureDetected = onGestureDetected,
                surfaceHeight = sizes.treemapHeight,
                onLatencySample = onLatencySample
            )

            if (activePointers.isNotEmpty()) {
                Spacer(Modifier.height(spacing.md))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    activePointers.forEach { ptr ->
                        Text(
                            text = String.format(
                                Locale.US,
                                "Pointer #%d · Pressure %.2f · Size %.2f · (%.0f, %.0f)",
                                ptr.displayNumber,
                                ptr.pressure,
                                ptr.sizeNorm,
                                ptr.x,
                                ptr.y
                            ),
                            style = typography.label,
                            color = colors.ink
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Full-screen",
                    testTag = "input_touch_fullscreen_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Fullscreen,
                    onClick = onOpenFullscreenTouchLab,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Reset",
                    testTag = "input_touch_reset_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    onClick = onResetTouchLab,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    item(key = "input_gesture_log_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val gestureKinds = listOf("Tap", "Double-tap", "Long-press", "Fling", "Scroll", "Pinch", "Rotate")

        Panel(modifier = Modifier.testTag("input_gesture_log_panel")) {
            Text(
                text = "Gesture log",
                style = typography.panelTitle,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Tracks tap, double-tap, long-press, fling, scroll, pinch, and rotate gestures on the Touch lab surface.",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.md))
            ChipFlow(
                labels = gestureKinds,
                selectedLabel = gestureLog.firstOrNull()?.kind,
                accentColor = colors.hardwareHue,
                testTagPrefix = "input_gesture_chip",
                onChipClick = { kind ->
                    onGestureDetected(kind, "Verified on touch lab")
                }
            )
            Spacer(Modifier.height(spacing.md))
            if (gestureLog.isEmpty()) {
                Text(
                    text = "No gestures recorded yet. Interact with Touch lab or tap a gesture above.",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("input_gesture_empty")
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    gestureLog.take(6).forEach { ev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ev.kind,
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.45f)
                            )
                            Spacer(Modifier.width(spacing.sm))
                            Text(
                                text = ev.detail,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.55f)
                            )
                        }
                    }
                }
            }
        }
    }

    item(key = "input_touch_latency_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "Digitizer & latency",
            infoTitle = telemetry.touchLatencyInfoTitle,
            infoBody = telemetry.touchLatencyInfoBody,
            onOpenInfo = onOpenInfo,
            testTag = "input_latency_group"
        ) {
            SpecRow(
                // W4.4 — measured live in the Touch lab (average dispatch
                // delay); the repository value is only the simulated
                // fallback. Never a touch-to-photon claim.
                label = "Input-to-app delay (estimate)",
                value = measuredLatencyLabel
                    ?: telemetry.touchLatencyValue.takeIf { it.isNotBlank() && it != "—" }
                    ?: "Touch the lab to measure",
                testTag = "input_touch_latency_row",
                availability = telemetry.availability,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = telemetry.touchLatencyInfoBody,
                onInfoClick = { onOpenInfo(telemetry.touchLatencyInfoTitle, telemetry.touchLatencyInfoBody) },
                onCopyFeedback = onShowToast
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.segBarGap)
                    .background(colors.well)
            )
            SpecRow(
                label = "Max hardware pointers",
                value = telemetry.maxSupportedPointers?.let { "$it simultaneous touches" }
                    ?: "Not exposed by Android — max seen so far: $maxPointersReached",
                testTag = "input_max_hw_pointers_row",
                availability = telemetry.availability,
                onCopyFeedback = onShowToast
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.inputKeysTabItems(
    keyEvents: List<KeyEventRecord>,
    onRecordKeyEvent: (String, Int, String) -> Unit,
    onClearKeyEvents: () -> Unit
) {
    item(key = "input_keys_capture_panel") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val focusRequester = remember { FocusRequester() }
        val triggerHaptic = rememberInstrumentHaptic()

        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }

        Panel(
            modifier = Modifier
                .testTag("input_keys_capture_panel")
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    val code = keyEvent.nativeKeyEvent.keyCode
                    val mapped = mapCapturableHardwareKey(code)
                    if (mapped != null) {
                        val action = if (keyEvent.type == KeyEventType.KeyDown) "Down" else "Up"
                        onRecordKeyEvent(mapped, code, action)
                        true
                    } else {
                        false
                    }
                }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Hardware key capture",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = "Listening",
                    hue = colors.hardwareHue
                )
            }
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Press Volume Up, Volume Down, or headset media keys to inspect raw Android key codes.",
                style = typography.body,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Note: The Power key cannot be captured by Android apps — the system intercepts it at the kernel layer.",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.testTag("input_power_key_note")
            )
            Spacer(Modifier.height(spacing.md))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Chip(
                    label = "Volume Up",
                    selected = false,
                    testTag = "input_key_sim_vol_up",
                    onClick = {
                        triggerHaptic(false)
                        onRecordKeyEvent("Volume Up", KeyEvent.KEYCODE_VOLUME_UP, "Down")
                    }
                )
                Chip(
                    label = "Volume Down",
                    selected = false,
                    testTag = "input_key_sim_vol_down",
                    onClick = {
                        triggerHaptic(false)
                        onRecordKeyEvent("Volume Down", KeyEvent.KEYCODE_VOLUME_DOWN, "Down")
                    }
                )
                Chip(
                    label = "Media Play",
                    selected = false,
                    testTag = "input_key_sim_media",
                    onClick = {
                        triggerHaptic(false)
                        onRecordKeyEvent("Media Play/Pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Down")
                    }
                )
            }
        }
    }

    item(key = "input_keys_log_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                title = "Last key events",
                actionLabel = "${keyEvents.size}",
                modifier = Modifier.weight(1f)
            )
            if (keyEvents.isNotEmpty()) {
                InkButton(
                    text = "Clear",
                    testTag = "input_keys_clear_btn",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    onClick = onClearKeyEvents
                )
            }
        }
    }

    if (keyEvents.isEmpty()) {
        item(key = "input_keys_empty") {
            Panel {
                Text(
                    text = "No key presses captured yet. Press Volume Up / Volume Down or a media key.",
                    style = RubidiumTheme.typography.label,
                    color = RubidiumTheme.colors.muted,
                    modifier = Modifier.testTag("input_keys_empty_state")
                )
            }
        }
    } else {
        items(items = keyEvents, key = { "key_ev_${it.id}" }) { record ->
            Panel(modifier = Modifier.testTag("input_key_event_${record.id}")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = record.keyName,
                            style = RubidiumTheme.typography.panelTitle,
                            color = RubidiumTheme.colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "KeyCode ${record.keyCode} · ${record.timestampLabel}",
                            style = RubidiumTheme.typography.label,
                            color = RubidiumTheme.colors.muted
                        )
                    }
                    Spacer(Modifier.width(RubidiumTheme.spacing.sm))
                    LabPill(
                        text = record.actionLabel,
                        hue = RubidiumTheme.colors.well
                    )
                }
            }
        }
    }
}

private fun LazyListScope.inputDevicesTabItems(
    telemetry: InputModuleTelemetry,
    onSelectDevice: (InputDeviceEntry) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    item(key = "input_devices_section_hdr") {
        SectionHeader(
            title = "Input devices",
            actionLabel = "${telemetry.devices.size}",
            modifier = Modifier.testTag("input_devices_header")
        )
    }

    items(items = telemetry.devices, key = { "input_dev_${it.id}" }) { device ->
        InputDeviceRow(
            device = device,
            onClick = { onSelectDevice(device) }
        )
    }

    item(key = "input_external_status") {
        SpecGroup(
            title = "External peripherals",
            testTag = "input_external_group"
        ) {
            SpecRow(
                label = "External peripheral status",
                value = telemetry.externalPeripheralSummary,
                testTag = "input_external_status_row",
                availability = telemetry.availability,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "input_haptics_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val spacing = RubidiumTheme.spacing
        val triggerHaptic = rememberInstrumentHaptic()

        SpecGroup(
            title = "Haptics capability",
            infoTitle = "Linear actuator & primitives",
            infoBody = "Modern Android devices expose VibratorManager primitives (Click, Tick, Thud, Spin) and PWLE frequency envelopes.",
            onOpenInfo = onOpenInfo,
            testTag = "input_haptics_group"
        ) {
            SpecRow(
                label = "Actuator",
                value = telemetry.hapticsActuator,
                testTag = "input_haptics_actuator_row",
                availability = telemetry.availability,
                onCopyFeedback = onShowToast
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.segBarGap)
                    .background(colors.well)
            )
            SpecRow(
                label = "Amplitude control",
                value = telemetry.hapticsAmplitudeControl,
                testTag = "input_haptics_amp_row",
                availability = telemetry.availability,
                onCopyFeedback = onShowToast
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.segBarGap)
                    .background(colors.well)
            )
            SpecRow(
                label = "Envelope engine",
                value = telemetry.hapticsEnvelopeSupport,
                testTag = "input_haptics_env_row",
                availability = telemetry.availability,
                onCopyFeedback = onShowToast
            )
            Spacer(Modifier.height(spacing.md))
            ChipFlow(
                labels = telemetry.hapticsPrimitives,
                accentColor = colors.hardwareHue,
                testTagPrefix = "input_haptic_prim",
                onChipClick = { prim ->
                    triggerHaptic(prim == "Thud")
                    onShowToast("Triggered $prim haptic primitive")
                }
            )
        }
    }
}

@Composable
private fun InputDeviceRow(
    device: InputDeviceEntry,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val primarySource = device.sources.firstOrNull().orEmpty()
    val icon = when (primarySource) {
        "keyboard" -> Icons.Rounded.Keyboard
        "mouse" -> Icons.Rounded.Mouse
        "gamepad" -> Icons.Rounded.Gamepad
        "stylus" -> Icons.Rounded.Edit
        else -> Icons.Rounded.TouchApp
    }
    val shape = when (primarySource) {
        "keyboard" -> RubidiumShape.PENTAGON
        "mouse" -> RubidiumShape.CLOVER_4
        "gamepad" -> RubidiumShape.BURST
        "stylus" -> RubidiumShape.GEM
        else -> RubidiumShape.COOKIE_9
    }

    val typography = RubidiumTheme.typography

    ListRow(
        title = device.name,
        subtitle = "Input ID ${device.inputId} · VID ${device.vendorIdHex} · PID ${device.productIdHex}",
        testTag = "input_device_row_${device.id}",
        leadingContent = {
            ShapeTile(
                icon = icon,
                shape = shape,
                hue = if (device.isExternal) colors.appsHue else colors.hardwareHue,
                size = sizes.shapeTileSmall,
                contentDescription = primarySource
            )
        },
        trailingContent = {
            LabPill(
                text = if (device.isExternal) "External" else "Built-in",
                hue = colors.well
            )
        },
        bottomContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = RubidiumTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.xs)
            ) {
                if (!device.touchDimensions.isNullOrBlank()) {
                    Text(
                        text = "Touch: ${device.touchDimensions}",
                        style = typography.label,
                        color = colors.ink
                    )
                }
                if (device.descriptorHash.isNotBlank()) {
                    Text(
                        text = "Descriptor: ${device.descriptorHash}",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        },
        onClick = onClick
    )
}

@Composable
internal fun InputDeviceDetailSheet(
    device: InputDeviceEntry,
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = device.name,
        subtitle = if (device.isExternal) "External input peripheral" else "Built-in input device",
        accentColor = if (device.isExternal) colors.appsHue else colors.hardwareHue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_device_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            SpecRow(
                label = "Input ID",
                value = "${device.inputId}",
                testTag = "input_sheet_id",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Vendor ID",
                value = device.vendorIdHex,
                testTag = "input_sheet_vid",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Product ID",
                value = device.productIdHex,
                testTag = "input_sheet_pid",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Sources",
                value = device.sources.joinToString(", "),
                testTag = "input_sheet_sources",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Virtual device",
                value = if (device.isVirtual) "Yes" else "No",
                testTag = "input_sheet_virtual",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Controller number",
                value = "${device.controllerNumber}",
                testTag = "input_sheet_controller",
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Vibrator",
                value = if (device.hasVibrator) "Yes" else "No",
                testTag = "input_sheet_vibrator",
                onCopyFeedback = onShowToast
            )
            if (!device.touchDimensions.isNullOrBlank()) {
                Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                SpecRow(
                    label = "Touch dimensions",
                    value = device.touchDimensions,
                    testTag = "input_sheet_touch_dims",
                    onCopyFeedback = onShowToast
                )
            }
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Descriptor hash",
                value = device.descriptorHash,
                testTag = "input_sheet_descriptor_hash",
                onCopyFeedback = onShowToast
            )
            if (device.isExternal) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "“External” is estimated — vendorId ≠ 0, not virtual, no touchscreen source. Android reports no built-in/external flag.",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("input_sheet_external_note")
                )
            }
        }

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Copy",
                testTag = "input_sheet_copy_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.hardwareHue,
                icon = Icons.Rounded.ContentCopy,
                onClick = {
                    triggerHaptic(false)
                    val summary = buildString {
                        appendLine("Name: ${device.name}")
                        appendLine("Input ID: ${device.inputId}")
                        appendLine("Vendor ID: ${device.vendorIdHex}")
                        appendLine("Product ID: ${device.productIdHex}")
                        appendLine("Sources: ${device.sources.joinToString(", ")}")
                        if (!device.touchDimensions.isNullOrBlank()) {
                            appendLine("Touch dimensions: ${device.touchDimensions}")
                        }
                        append("Descriptor hash: ${device.descriptorHash}")
                    }
                    copyLabTextToClipboard(
                        context = context,
                        label = device.name,
                        value = summary,
                        isSensitive = false
                    )
                    onShowToast("Copied ${device.name} specs")
                },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Done",
                testTag = "input_sheet_done_btn",
                variant = InkButtonVariant.INK,
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

internal fun mapCapturableHardwareKey(keyCode: Int): String? = when (keyCode) {
    KeyEvent.KEYCODE_VOLUME_UP -> "Volume Up"
    KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume Down"
    KeyEvent.KEYCODE_VOLUME_MUTE -> "Volume Mute"
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Media Play/Pause"
    KeyEvent.KEYCODE_MEDIA_NEXT -> "Media Next"
    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Media Previous"
    KeyEvent.KEYCODE_HEADSETHOOK -> "Headset Hook"
    else -> null
}
