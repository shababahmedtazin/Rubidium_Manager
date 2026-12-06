package com.shabab.rubidium.ui.lab.tests

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveTargetWindows(view: View): List<Window> {
    val windows = mutableListOf<Window>()
    var parent: Any? = view.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) {
            windows.add(parent.window)
            break
        }
        parent = (parent as? View)?.parent
    }
    view.context.findActivity()?.window?.let { activityWindow ->
        if (activityWindow !in windows) {
            windows.add(activityWindow)
        }
    }
    return windows
}

@Composable
fun ImmersiveTestEffect(
    enabled: Boolean,
    keepScreenOn: Boolean = true
) {
    val view = LocalView.current

    DisposableEffect(view, enabled, keepScreenOn) {
        val windows = resolveTargetWindows(view)
        if (keepScreenOn) {
            view.keepScreenOn = true
            windows.forEach { win ->
                runCatching { win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
        }
        val controllers = windows.mapNotNull { win ->
            runCatching { WindowCompat.getInsetsController(win, view) }.getOrNull()
        }
        if (enabled) {
            controllers.forEach { controller ->
                runCatching {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        onDispose {
            view.keepScreenOn = false
            windows.forEach { win ->
                runCatching { win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            if (enabled) {
                controllers.forEach { controller ->
                    runCatching {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        }
    }
}

/**
 * W4.4 — per-window maximum brightness for colour-critical tests (LCD
 * colour / dead pixel, burn-in). Sets the window's screenBrightness to
 * 1f while enabled and restores the previous value on dispose; no
 * permission needed (window attribute, not the system setting). Applied
 * to the same windows [ImmersiveTestEffect] targets (dialog + activity),
 * so it reaches the test surface in both hosts.
 */
@Composable
fun MaxBrightnessEffect(enabled: Boolean) {
    val view = LocalView.current

    DisposableEffect(view, enabled) {
        if (!enabled) {
            onDispose {}
        } else {
            val windows = resolveTargetWindows(view)
            val previous = windows.map { it.attributes.screenBrightness }
            windows.forEach { win ->
                val attrs = win.attributes
                attrs.screenBrightness = 1f
                win.attributes = attrs
            }
            onDispose {
                windows.forEachIndexed { index, win ->
                    val attrs = win.attributes
                    attrs.screenBrightness = previous[index]
                    win.attributes = attrs
                }
            }
        }
    }
}
