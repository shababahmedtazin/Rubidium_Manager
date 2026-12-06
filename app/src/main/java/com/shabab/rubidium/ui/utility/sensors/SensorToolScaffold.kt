package com.shabab.rubidium.ui.utility.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

internal const val SENSOR_UI_THROTTLE_MS = 50L // 20 Hz max UI update rate

/**
 * Simple 20 Hz gate so high-frequency hardware sensors never overwhelm Compose state updates.
 */
internal class SensorUiRateGate(
    private val minIntervalMs: Long = SENSOR_UI_THROTTLE_MS
) {
    private var lastAllowedElapsedMs = 0L

    fun shouldEmit(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        if (lastAllowedElapsedMs == 0L || nowElapsedMs - lastAllowedElapsedMs >= minIntervalMs) {
            lastAllowedElapsedMs = nowElapsedMs
            return true
        }
        return false
    }

    fun reset() {
        lastAllowedElapsedMs = 0L
    }
}

/**
 * Registers real [SensorManager] listeners only while the screen lifecycle is visible (>= STARTED),
 * explicitly unregisters in ON_STOP and disposal, and throttles UI emissions to 20 Hz (50 ms).
 */
@Composable
fun rememberThrottledSensor(
    sensorTypes: List<Int>,
    samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_UI,
    enabled: Boolean = true,
    throttleIntervalMs: Long = SENSOR_UI_THROTTLE_MS,
    onAccuracyChanged: (Sensor?, Int) -> Unit = { _, _ -> },
    onRawSensorEvent: ((SensorEvent) -> Unit)? = null,
    onThrottledUiTick: (SensorEvent) -> Unit
): Sensor? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestAccuracy by rememberUpdatedState(onAccuracyChanged)
    val latestRaw by rememberUpdatedState(onRawSensorEvent)
    val latestUiTick by rememberUpdatedState(onThrottledUiTick)

    val sensorManager = remember(context) {
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val resolvedSensors = remember(sensorManager, sensorTypes) {
        sensorTypes.mapNotNull { type -> sensorManager?.getDefaultSensor(type) }
    }
    val primarySensor = resolvedSensors.firstOrNull()
    val rateGate = remember(throttleIntervalMs) { SensorUiRateGate(throttleIntervalMs) }

    DisposableEffect(sensorManager, resolvedSensors, lifecycleOwner, samplingPeriodUs, enabled, rateGate) {
        if (sensorManager == null || resolvedSensors.isEmpty() || !enabled) {
            return@DisposableEffect onDispose {}
        }

        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val sample = event ?: return
                latestRaw?.invoke(sample)
                if (rateGate.shouldEmit()) {
                    latestUiTick(sample)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                latestAccuracy(sensor, accuracy)
            }
        }

        fun registerIfNeeded() {
            if (!registered) {
                rateGate.reset()
                resolvedSensors.forEach { sensor ->
                    sensorManager.registerListener(listener, sensor, samplingPeriodUs)
                }
                registered = true
            }
        }

        fun unregisterIfNeeded() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            registerIfNeeded()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> registerIfNeeded()
                Lifecycle.Event.ON_STOP -> unregisterIfNeeded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterIfNeeded()
        }
    }

    return primarySensor
}

/**
 * Shared scaffold for sensor utilities providing Plate, Back action, Loading state,
 * Unsupported hardware state, and single-LazyColumn body slot.
 */
@Composable
fun SensorToolScaffold(
    title: String,
    overline: String,
    plateHue: Color,
    isUnsupported: Boolean,
    isLoading: Boolean,
    unsupportedSensorName: String,
    unsupportedExplanation: String,
    loadingLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleTestTag: String = "sensor_tool_title",
    backTestTag: String = "sensor_tool_back_btn",
    unsupportedTestTag: String = "sensor_tool_unsupported_panel",
    loadingTestTag: String = "sensor_tool_loading_panel",
    plateContent: (@Composable ColumnScope.() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    InkLazyScaffold(
        title = title,
        overline = overline,
        plateHue = plateHue,
        collapseOnScroll = true,
        expandedTitleMaxLines = 2,
        titleTestTag = titleTestTag,
        includeDockClearance = false,
        listState = listState,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = stringResource(R.string.action_close),
                testTag = backTestTag,
                onClick = {
                    triggerHaptic(false)
                    onBack()
                }
            )
        },
        plateContent = plateContent,
        modifier = modifier
    ) {
        when {
            isUnsupported -> {
                item(key = "sensor_unsupported_state") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
                        AvailabilityBanner(
                            availability = LabAvailability.Unsupported,
                            testTag = "${unsupportedTestTag}_banner"
                        )
                        Panel(testTag = unsupportedTestTag) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.md)
                            ) {
                                ShapeTile(
                                    icon = Icons.Rounded.WarningAmber,
                                    shape = RubidiumShape.PENTAGON,
                                    hue = colors.ink,
                                    size = sizes.shapeTileSmall,
                                    contentDescription = unsupportedSensorName
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$unsupportedSensorName unavailable",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Spacer(Modifier.height(spacing.xs))
                                    Text(
                                        text = unsupportedExplanation,
                                        style = typography.body,
                                        color = colors.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
            isLoading -> {
                item(key = "sensor_loading_state") {
                    Panel(testTag = loadingTestTag) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            MorphLoader(hue = plateHue, label = loadingLabel)
                            Skeleton()
                            Skeleton()
                        }
                    }
                }
            }
            else -> content()
        }
    }
}
