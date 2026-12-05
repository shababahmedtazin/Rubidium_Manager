package com.shabab.rubidium.ui.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt

data class DisplayRefreshInfo(
    val activeHz: Int,
    val maxSupportedHz: Int,
    val supportsHighRefresh: Boolean
)

object RefreshRateController {

    fun queryDisplayRefreshInfo(context: Context): DisplayRefreshInfo {
        val display = resolveDisplay(context) ?: return DisplayRefreshInfo(
            activeHz = 60,
            maxSupportedHz = 60,
            supportsHighRefresh = false
        )
        val currentMode = display.mode
        val matchingResolutionModes = display.supportedModes.filter { mode ->
            currentMode == null ||
                (mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight)
        }
        val pool = if (matchingResolutionModes.isNotEmpty()) {
            matchingResolutionModes
        } else {
            display.supportedModes.toList()
        }
        val activeHz = (currentMode?.refreshRate ?: display.refreshRate).roundToInt().coerceAtLeast(60)
        val maxHz = (pool.maxOfOrNull { it.refreshRate } ?: display.refreshRate)
            .roundToInt()
            .coerceAtLeast(activeHz)
        return DisplayRefreshInfo(
            activeHz = activeHz,
            maxSupportedHz = maxHz,
            supportsHighRefresh = maxHz > 60
        )
    }

    fun applyToActivity(activity: Activity, highRefreshEnabled: Boolean) {
        val window = activity.window ?: return
        val display = resolveDisplay(activity)
        val bestMode = display?.let { findHighestRefreshMode(it) }

        applyWindowAttributes(
            window = window,
            preferredModeId = if (highRefreshEnabled && bestMode != null) bestMode.modeId else 0,
            preferredRefreshRate = if (highRefreshEnabled) (bestMode?.refreshRate ?: 120f) else 0f
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                val targetBalanced = !highRefreshEnabled
                if (window.isFrameRatePowerSavingsBalanced != targetBalanced) {
                    window.isFrameRatePowerSavingsBalanced = targetBalanced
                }
                if (highRefreshEnabled) {
                    window.setFrameRateBoostOnTouchEnabled(true)
                }
            }
        }
    }

    private fun applyWindowAttributes(
        window: Window,
        preferredModeId: Int,
        preferredRefreshRate: Float
    ) {
        val attrs = window.attributes ?: return
        val modeChanged = attrs.preferredDisplayModeId != preferredModeId
        val rateChanged = kotlin.math.abs(attrs.preferredRefreshRate - preferredRefreshRate) > 0.1f
        if (!modeChanged && !rateChanged) return
        attrs.preferredDisplayModeId = preferredModeId
        attrs.preferredRefreshRate = preferredRefreshRate
        window.attributes = attrs
    }

    private fun findHighestRefreshMode(display: Display): Display.Mode? {
        val currentMode = display.mode
        val modes = display.supportedModes
        val sameResolution = modes.filter { mode ->
            currentMode == null ||
                (mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight)
        }
        return sameResolution.maxByOrNull { it.refreshRate }
            ?: modes.maxByOrNull { it.refreshRate }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplay(context: Context): Display? {
        val activity = context.findActivity()
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.let { return it }
        }
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ApplyHighRefreshRateEffect(enabled: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentEnabled by rememberUpdatedState(enabled)

    if (view.isInEditMode) return
    val activity = context.findActivity() ?: return

    LaunchedEffect(activity, enabled) {
        RefreshRateController.applyToActivity(activity, enabled)
    }

    DisposableEffect(activity, lifecycleOwner) {
        val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                RefreshRateController.applyToActivity(activity, currentEnabled)
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                RefreshRateController.applyToActivity(activity, currentEnabled)
            }
        }
        displayManager?.registerDisplayListener(displayListener, null)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }
}
