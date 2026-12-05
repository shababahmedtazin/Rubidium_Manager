package com.shabab.rubidium.ui.now

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private data class PowerGuideSpec(
    val id: String,
    val title: String,
    val plainSummary: String,
    val unlocksLine: String,
    val steps: List<String>,
    val icon: ImageVector,
    val shape: RubidiumShape
)

private val POWER_GUIDES = listOf(
    PowerGuideSpec(
        id = "shizuku",
        title = "Shizuku",
        plainSummary = "A safe helper app that lets tools pause unused apps and adjust extra permissions without modifying system files or erasing your phone.",
        unlocksLine = "Unlocks: Freezer, Debloater, Permission manager, and live Logcat.",
        steps = listOf(
            "Install the Shizuku app on your phone.",
            "Open Android Settings > Developer options and turn on Wireless debugging.",
            "Open Shizuku, tap Pairing, and enter the 6-digit code shown by Wireless debugging.",
            "Return to Shizuku and tap Start so Rubidium can detect it."
        ),
        icon = Icons.Rounded.Bolt,
        shape = RubidiumShape.BURST
    ),
    PowerGuideSpec(
        id = "adb",
        title = "ADB (Debugging bridge)",
        plainSummary = "A built-in Android connection between your phone and a computer (or Shizuku on-device) for clean diagnostics and safe app management.",
        unlocksLine = "Unlocks: Detailed app logs, battery history, and wireless setup without a cable.",
        steps = listOf(
            "Open Android Settings > About phone and tap Build number 7 times.",
            "Go back to System > Developer options.",
            "Turn on Wireless debugging (or USB debugging if using a computer).",
            "Tap Allow when your phone asks to trust this connection."
        ),
        icon = Icons.Rounded.Usb,
        shape = RubidiumShape.PILL
    ),
    PowerGuideSpec(
        id = "root",
        title = "Root access",
        plainSummary = "Full system-folder control for phones that already have an unlocked bootloader. Optional and not required for any Shizuku tool here.",
        unlocksLine = "Note: Rooting can trip banking apps and void warranty; skip unless your phone is already rooted.",
        steps = listOf(
            "Check first whether Shizuku already covers what you need—most users do not need root.",
            "If your device is already rooted, grant superuser access only to tools you trust.",
            "Rubidium keeps root status read-only here until explicitly enabled."
        ),
        icon = Icons.Rounded.Shield,
        shape = RubidiumShape.GEM
    )
)

@Composable
fun PowerModeSheet(
    status: PowerEnvironmentStatus,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii

    Sheet(
        onDismiss = onDismiss,
        title = "Set up power mode",
        subtitle = "Plain-language guide to what Shizuku, ADB, and root unlock.",
        accentColor = colors.appsHue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .testTag("power_mode_sheet")
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                item(key = "power_sheet_status") {
                    Panel(
                        contentPadding = spacing.md,
                        testTag = "power_sheet_status_summary"
                    ) {
                        Text(
                            text = "Current device status",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.sm))
                        PowerSheetLedLine(
                            label = "Shizuku",
                            value = status.shizuku.label,
                            dotColor = when (status.shizuku) {
                                ShizukuStatus.RUNNING -> colors.cleanHue
                                ShizukuStatus.NOT_RUNNING -> colors.warn
                                ShizukuStatus.NOT_INSTALLED -> colors.muted
                            }
                        )
                        Spacer(Modifier.height(spacing.xs))
                        PowerSheetLedLine(
                            label = "Wireless debugging",
                            value = if (status.wirelessDebuggingOn) "On" else "Off",
                            dotColor = if (status.wirelessDebuggingOn) colors.cleanHue else colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        PowerSheetLedLine(
                            label = "Developer options",
                            value = if (status.developerOptionsOn) "On" else "Off",
                            dotColor = if (status.developerOptionsOn) colors.cleanHue else colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        PowerSheetLedLine(
                            label = "Root",
                            value = status.rootLabel,
                            dotColor = if (status.rootGranted) colors.cleanHue else colors.muted
                        )
                    }
                }

                POWER_GUIDES.forEach { guide ->
                    item(key = "power_guide_${guide.id}") {
                        val accentHue = when (guide.id) {
                            "shizuku" -> colors.appsHue
                            "adb" -> colors.cleanHue
                            else -> colors.warn
                        }
                        PowerGuideCard(
                            guide = guide,
                            accentHue = accentHue
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.sm))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.panel))
                    .background(colors.well, RoundedCornerShape(radii.panel))
                    .padding(spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InkButton(
                    text = "Developer settings",
                    icon = Icons.Rounded.Settings,
                    testTag = "power_sheet_open_dev_settings",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    onClick = {
                        val opened = openDeveloperSettingsSafe(context)
                        if (!opened) {
                            onFeedback("Open Android Settings > System > Developer options")
                        }
                    }
                )
                InkButton(
                    text = "Done",
                    icon = Icons.Rounded.LockOpen,
                    testTag = "power_sheet_done",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
private fun PowerSheetLedLine(
    label: String,
    value: String,
    dotColor: Color
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            SignalDot(color = dotColor)
            Text(
                text = label,
                style = typography.body,
                color = colors.ink
            )
        }
        Text(
            text = value,
            style = typography.label,
            color = colors.muted
        )
    }
}

@Composable
private fun PowerGuideCard(
    guide: PowerGuideSpec,
    accentHue: Color
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii

    Panel(
        contentPadding = spacing.cardPadding,
        testTag = "power_guide_card_${guide.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            ShapeTile(
                icon = guide.icon,
                shape = guide.shape,
                hue = accentHue,
                contentDescription = guide.title,
                size = sizes.shapeTileSmall
            )
            Text(
                text = guide.title,
                style = typography.panelTitle,
                color = colors.ink,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(spacing.sm))

        Text(
            text = guide.plainSummary,
            style = typography.body,
            color = colors.ink
        )

        Spacer(Modifier.height(spacing.xs))

        Text(
            text = guide.unlocksLine,
            style = typography.label,
            color = accentHue
        )

        Spacer(Modifier.height(spacing.sm))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            guide.steps.forEachIndexed { index, stepText ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(radii.badge))
                            .background(colors.well, RoundedCornerShape(radii.badge)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = typography.label,
                            color = colors.ink
                        )
                    }
                    Text(
                        text = stepText,
                        style = typography.label,
                        color = colors.muted,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun openDeveloperSettingsSafe(context: Context): Boolean {
    return runCatching {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(devIntent)
        true
    }.getOrElse {
        runCatching {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }
}
