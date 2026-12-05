package com.shabab.rubidium.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private data class PermissionRationaleSpec(
    val headline: String,
    val summary: String,
    val worksWithoutIt: String,
    val dataRead: List<String>,
    val neverAccessed: List<String>,
    val grantLabel: String
)

private fun rationaleFor(targetKind: String): PermissionRationaleSpec {
    if (targetKind == "ALL") {
        return PermissionRationaleSpec(
            headline = "Allow instrument permissions",
            summary = "Rubidium requests access only for on-device diagnostics, local file cleanup, battery charge limits, and display calibration.",
            worksWithoutIt = "Device info telemetry, estimated storage stats, display test patterns, APK inspector, and theme customization all work locally without granting optional permissions.",
            dataRead = listOf(
                "App foreground intervals, battery drain, and Wi-Fi / mobile traffic summaries.",
                "Local storage directories, downloads, screenshots, and duplicate file hashes.",
                "Optional notification slot for charge ceilings and scheduled cleanup completion.",
                "System display brightness and warmth profile settings."
            ),
            neverAccessed = listOf(
                "Personal messages, contacts, call logs, or browser history.",
                "Off-device analytics servers: nothing is uploaded or shared externally.",
                "Automatic deletion: every clean or delete previews first and moves to trash with Undo."
            ),
            grantLabel = "Allow all permissions"
        )
    }

    val kind = AppPermissionKind.entries.firstOrNull { it.name == targetKind }
        ?: AppPermissionKind.USAGE_ACCESS

    return when (kind) {
        AppPermissionKind.USAGE_ACCESS -> PermissionRationaleSpec(
            headline = kind.title,
            summary = kind.whyNeeded,
            worksWithoutIt = "Installed app inventory, APK inspection, APK backups, and estimated package storage rankings still work locally.",
            dataRead = listOf(
                "Per-app foreground duration and wakeups over the last 1d, 7d, and 30d.",
                "Per-app Wi-Fi and mobile byte counters for leaderboard ranking."
            ),
            neverAccessed = listOf(
                "Inside-app content, keystrokes, or screen captures.",
                "Cloud sync or third-party telemetry."
            ),
            grantLabel = "Allow ${kind.title}"
        )
        AppPermissionKind.ALL_FILES -> PermissionRationaleSpec(
            headline = kind.title,
            summary = kind.whyNeeded,
            worksWithoutIt = "App-accessible file previews, recent files index, and cache estimates remain viewable without full storage access.",
            dataRead = listOf(
                "Folder structure, file sizes, timestamps, and duplicate checksums inside shared storage.",
                "Temporary cache and residual APK installers marked for review."
            ),
            neverAccessed = listOf(
                "No silent deletion: files always require confirmation and move to recoverable trash.",
                "Encrypted Rubidium vault secrets remain isolated in app-private storage."
            ),
            grantLabel = "Allow ${kind.title}"
        )
        AppPermissionKind.NOTIFICATIONS -> PermissionRationaleSpec(
            headline = kind.title,
            summary = kind.whyNeeded,
            worksWithoutIt = "In-app battery telemetry, temperature alerts, and manual clean tools remain fully usable while open.",
            dataRead = listOf(
                "Post status alerts when battery reaches your charge ceiling or thermal alert limit.",
                "Notify when a scheduled duplicate or cache review finishes."
            ),
            neverAccessed = listOf(
                "Zero promotional alerts, ads, or marketing notifications.",
                "Cannot read notifications from other apps."
            ),
            grantLabel = "Allow ${kind.title}"
        )
        AppPermissionKind.WRITE_SETTINGS -> PermissionRationaleSpec(
            headline = kind.title,
            summary = kind.whyNeeded,
            worksWithoutIt = "In-app display test patterns, dead-pixel checks, and interactive color balance previews work without system write access.",
            dataRead = listOf(
                "Adjust display brightness, warmth, and color balance inside Display Lab."
            ),
            neverAccessed = listOf(
                "Never alters network credentials, accounts, or lock-screen security."
            ),
            grantLabel = "Allow ${kind.title}"
        )
    }
}

@Composable
fun PermissionExplanationScreen(
    targetKind: String,
    onGrant: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    val kindEnum = AppPermissionKind.entries.firstOrNull { it.name == targetKind }
    val accent = kindEnum?.let { permissionHue(it) } ?: colors.appsHue
    val spec = rationaleFor(targetKind)

    BackHandler { onDeny() }

    InkLazyScaffold(
        title = spec.headline,
        overline = "Permission rationale · Before system prompt",
        plateHue = accent,
        titleTestTag = "perm_explain_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "perm_explain_back_btn",
                onClick = onDeny
            )
        },
        modifier = modifier.testTag("perm_explain_screen")
    ) {
        item(key = "perm_why_panel") {
            Panel(
                hue = colors.surfaceTonal,
                testTag = "perm_explain_why_panel"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = kindEnum?.let { permissionIcon(it) } ?: Icons.Rounded.Shield,
                        shape = kindEnum?.let { permissionShape(it) } ?: RubidiumShape.COOKIE_9,
                        hue = accent,
                        size = sizes.shapeTileLarge,
                        contentDescription = spec.headline
                    )
                    Spacer(Modifier.width(spacing.gap))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Why Rubidium needs this",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = spec.summary,
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        item(key = "perm_reads_panel") {
            Panel(testTag = "perm_explain_reads_panel") {
                SectionHeader(
                    title = "What is inspected",
                    actionLabel = "Local only",
                    actionColor = colors.signalText
                )
                Spacer(Modifier.height(spacing.md))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    spec.dataRead.forEach { bullet ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(sizes.signalDot),
                                contentAlignment = Alignment.Center
                            ) {
                                SignalDot(color = accent)
                            }
                            Spacer(Modifier.width(spacing.sm))
                            Text(
                                text = bullet,
                                style = typography.body,
                                color = colors.ink,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item(key = "perm_never_panel") {
            Panel(testTag = "perm_explain_never_panel") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colors.cleanHue,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "What stays private",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.md))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    spec.neverAccessed.forEach { bullet ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(sizes.signalDot),
                                contentAlignment = Alignment.Center
                            ) {
                                SignalDot(color = colors.cleanHue)
                            }
                            Spacer(Modifier.width(spacing.sm))
                            Text(
                                text = bullet,
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.md))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radii.inner))
                        .background(colors.well)
                        .padding(spacing.md)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = colors.signalText,
                            modifier = Modifier.size(sizes.iconSm)
                        )
                        Spacer(Modifier.width(spacing.sm))
                        Text(
                            text = "You can revoke any permission at any time from Settings > Permissions Center.",
                            style = typography.label,
                            color = colors.muted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item(key = "perm_without_panel") {
            Panel(
                hue = colors.surfaceTonal,
                testTag = "perm_explain_without_panel"
            ) {
                SectionHeader(
                    title = "What works without it",
                    actionLabel = "Always available",
                    actionColor = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = spec.worksWithoutIt,
                    style = typography.body,
                    color = colors.ink
                )
            }
        }

        item(key = "perm_actions") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = spec.grantLabel,
                    testTag = "perm_explain_grant_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    icon = Icons.Rounded.Check,
                    onClick = onGrant,
                    modifier = Modifier.fillMaxWidth()
                )
                InkButton(
                    text = "Not now",
                    testTag = "perm_explain_deny_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onDeny,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
