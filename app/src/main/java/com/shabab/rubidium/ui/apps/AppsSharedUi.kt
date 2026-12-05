package com.shabab.rubidium.ui.apps

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.modifiers.LocalToolAnimatedVisibilityScope
import com.shabab.rubidium.ui.design.modifiers.LocalToolSharedTransitionScope
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.modifiers.toolSharedElement
import kotlin.math.abs

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope get() = LocalToolSharedTransitionScope
val LocalAnimatedVisibilityScope get() = LocalToolAnimatedVisibilityScope

fun Modifier.appSharedContainer(key: String): Modifier = toolSharedBounds(key)

fun Modifier.appSharedElement(key: String): Modifier = toolSharedElement(key)

@Composable
fun appHueFor(hueIndex: Int): Color {
    val colors = RubidiumTheme.colors
    val palette = listOf(
        colors.appsHue,
        colors.signal,
        colors.cleanHue,
        colors.filesHue,
        colors.hardwareHue,
        colors.ink
    )
    return palette[abs(hueIndex) % palette.size]
}

@Composable
fun AppSquircleIcon(
    name: String,
    hueIndex: Int,
    modifier: Modifier = Modifier,
    size: Dp = RubidiumTheme.sizes.fileThumbnailSize,
    radius: Dp = RubidiumTheme.radii.inner,
    strong: Boolean = true
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    val hue = appHueFor(hueIndex)
    val bg = if (strong) hue else colors.well
    val fg = if (strong) {
        if (hue == colors.ink) colors.onInk else colors.onHue(hue)
    } else {
        colors.ink
    }
    val glyph = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            style = if (size >= RubidiumTheme.sizes.shapeTileLarge) typography.title else typography.panelTitle,
            color = fg,
            maxLines = 1
        )
    }
}

fun formatRelativeLastUsed(lastUsedMillis: Long, referenceNowMillis: Long = 1742000000000L): String {
    val diff = (referenceNowMillis - lastUsedMillis).coerceAtLeast(0L)
    val day = 86_400_000L
    return when {
        diff < day -> "used today"
        else -> "${(diff / day).coerceAtLeast(1)}d ago"
    }
}

@Composable
fun AppUninstallConfirmDialog(
    appNames: List<String>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    totalBytes: Long = 0L
) {
    val colors = RubidiumTheme.colors
    val sizeSuffix = if (totalBytes > 0L) " (Estimated ${Formatters.formatBytes(totalBytes)})" else ""
    val title = if (appNames.size == 1) {
        "Uninstall ${appNames.first()}?"
    } else {
        "Uninstall ${appNames.size} apps?"
    }
    val message = if (appNames.size == 1) {
        "${appNames.first()}$sizeSuffix and its cached sandbox data will be removed. System packages remain protected."
    } else {
        "Selected user apps (${appNames.take(3).joinToString(", ")}${if (appNames.size > 3) "…" else ""})$sizeSuffix will be removed. System packages remain protected."
    }

    Dialog(
        title = title,
        message = message,
        confirmLabel = stringResource(R.string.apps_uninstall),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        accentColor = colors.danger,
        confirmTestTag = "app_uninstall_confirm_btn",
        dismissTestTag = "app_uninstall_cancel_btn"
    )
}
