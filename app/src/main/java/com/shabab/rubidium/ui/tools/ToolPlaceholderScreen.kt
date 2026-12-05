package com.shabab.rubidium.ui.tools

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader

@Composable
fun ToolPlaceholderScreen(
    toolId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val (title, hue, desc) = when (toolId) {
        "duplicates" -> Triple("Duplicates", colors.cleanHue, "SHA-256 media & file deduplication module.")
        "screenshots" -> Triple("Screenshots", colors.cleanHue, "Screenshot vault & batch manager.")
        "battery" -> Triple("Battery", colors.hardwareHue, "Charge curve, cell health, and wakelock analyzer.")
        "sensors" -> Triple("Sensors", colors.hardwareHue, "Accelerometer, gyroscope, magnetometer, and barometer probe.")
        "display" -> Triple("Display", colors.appsHue, "LTPO refresh rate, HDR gamut, and pixel diagnostics.")
        "device_info" -> Triple("Device Info", colors.hardwareHue, "SoC topology, bootloader, and kernel build registry.")
        "backup" -> Triple("Backup", colors.appsHue, "Encrypted local vault snapshot and restore.")
        else -> Triple(toolId.replaceFirstChar { it.uppercase() }, colors.signal, "System module ready.")
    }

    InkScaffold(
        title = title,
        overline = "Module ready",
        plateHue = hue,
        titleTestTag = "tool_placeholder_title_$toolId",
        includeDockClearance = false,
        leadingAction = {
            InkButton(
                text = "Back",
                testTag = "tool_placeholder_back",
                variant = InkButtonVariant.ICON,
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                hue = colors.surface,
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        Panel {
            SectionHeader(title = "$title Standby", actionColor = hue)
            Spacer(Modifier.height(spacing.gap))
            Text(
                text = desc,
                style = typography.body,
                color = colors.muted
            )
        }
    }
}
