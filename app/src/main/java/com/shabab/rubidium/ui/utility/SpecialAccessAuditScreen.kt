package com.shabab.rubidium.ui.utility

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.security.AuditRiskLevel
import com.shabab.rubidium.data.real.security.SecurityAuditRepository
import com.shabab.rubidium.data.real.security.SpecialAccessAppItem
import com.shabab.rubidium.data.real.security.SpecialAccessAuditSnapshot
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// W7.5 — gate icons/shapes live here (presentation); the repository owns the data.
private data class GatePresentation(
    val icon: ImageVector,
    val shape: RubidiumShape
)

@Composable
fun SpecialAccessAuditScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember(appContext) { SecurityAuditRepository(appContext) }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var refreshTick by remember { mutableIntStateOf(0) }
    var auditState by remember { mutableStateOf<ResourceState<SpecialAccessAuditSnapshot>>(ResourceState.Loading) }
    // W7.5 — scan progress ("Scanning 42 of 86") while the AppOps gates run.
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshTick, appContext) {
        auditState = ResourceState.Loading
        scanProgress = null
        auditState = withContext(Dispatchers.IO) {
            runCatching {
                repository.runSpecialAccessAudit { scanned, total ->
                    scanProgress = scanned to total
                }
            }.fold(
                onSuccess = { ResourceState.Success(it) },
                onFailure = { err ->
                    ResourceState.Error(err.message ?: "Unable to read system access settings")
                }
            )
        }
        scanProgress = null
    }

    UtilityToolScaffold(
        title = "Special access audit",
        overline = "Elevated grants, default apps & permission gates",
        plateHue = colors.appsHue,
        onBack = onBack,
        titleTestTag = "special_access_audit_title",
        backTestTag = "special_access_audit_back",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Refresh audit",
                testTag = "special_access_refresh_btn",
                onClick = { refreshTick++ }
            )
        },
        modifier = modifier
    ) {
        when (val state = auditState) {
            is ResourceState.Loading -> {
                item(key = "audit_loading") {
                    UtilityLoadingPanel(
                        label = scanProgress?.let { (scanned, total) ->
                            "Scanning $scanned of $total…"
                        } ?: "Auditing special access…",
                        accentColor = colors.appsHue,
                        testTag = "special_access_loading"
                    )
                }
            }

            is ResourceState.Error -> {
                item(key = "audit_error") {
                    Panel(testTag = "special_access_error") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                ShapeTile(
                                    icon = Icons.Rounded.WarningAmber,
                                    shape = RubidiumShape.BURST,
                                    hue = colors.danger,
                                    contentDescription = "Audit error",
                                    size = sizes.shapeTileSmall
                                )
                                Text(
                                    text = "Audit failed",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                            }
                            Text(
                                text = state.message,
                                style = typography.body,
                                color = colors.muted
                            )
                            InkButton(
                                text = "Retry",
                                testTag = "special_access_retry_btn",
                                variant = InkButtonVariant.INK,
                                onClick = { refreshTick++ }
                            )
                        }
                    }
                }
            }

            is ResourceState.Success -> {
                val data = state.data

                item(key = "audit_summary") {
                    AuditSummaryCard(
                        snapshot = data,
                        onRefresh = { refreshTick++ }
                    )
                }

                if (data.elevatedGrantCount == 0) {
                    item(key = "audit_elevated_empty") {
                        EmptyState(
                            title = "No elevated services active",
                            subtitle = "Zero accessibility services, notification listeners, or active device admins were detected.",
                            accentColor = colors.cleanHue,
                            modifier = Modifier.testTag("special_access_empty_elevated")
                        )
                    }
                }

                item(key = "audit_group_accessibility") {
                    AuditGroupSection(
                        title = "Accessibility services",
                        items = data.accessibilityServices,
                        emptyHint = "No accessibility services enabled.",
                        fallbackIcon = Icons.Rounded.AccessibilityNew,
                        groupShape = RubidiumShape.BURST,
                        groupHue = colors.danger,
                        testTagPrefix = "audit_accessibility",
                        onOpenSettings = { intent, fallback ->
                            launchSettingsIntent(context, intent, fallback, onShowSnackbar)
                        }
                    )
                }

                item(key = "audit_group_notifications") {
                    AuditGroupSection(
                        title = "Notification listeners",
                        items = data.notificationListeners,
                        emptyHint = "No notification listeners enabled.",
                        fallbackIcon = Icons.Rounded.NotificationsActive,
                        groupShape = RubidiumShape.COOKIE_9,
                        groupHue = colors.danger,
                        testTagPrefix = "audit_notif_listener",
                        onOpenSettings = { intent, fallback ->
                            launchSettingsIntent(context, intent, fallback, onShowSnackbar)
                        }
                    )
                }

                item(key = "audit_group_admins") {
                    AuditGroupSection(
                        title = "Active device admins",
                        items = data.deviceAdmins,
                        emptyHint = "No active device admin apps.",
                        fallbackIcon = Icons.Rounded.Security,
                        groupShape = RubidiumShape.GEM,
                        groupHue = colors.warn,
                        testTagPrefix = "audit_device_admin",
                        onOpenSettings = { intent, fallback ->
                            launchSettingsIntent(context, intent, fallback, onShowSnackbar)
                        }
                    )
                }

                item(key = "audit_group_defaults") {
                    AuditGroupSection(
                        title = "Default apps",
                        items = data.defaultApps,
                        emptyHint = "No default app bindings resolved.",
                        fallbackIcon = Icons.Rounded.Apps,
                        groupShape = RubidiumShape.FLOWER,
                        groupHue = colors.appsHue,
                        testTagPrefix = "audit_default_app",
                        onOpenSettings = { intent, fallback ->
                            launchSettingsIntent(context, intent, fallback, onShowSnackbar)
                        }
                    )
                }

                item(key = "audit_group_gates") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audit_gates_section"),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SectionHeader(
                            title = "Special permission gates",
                            actionLabel = "System Settings",
                            actionColor = colors.appsHue
                        )
                        data.gates.forEach { gate ->
                            val presentation = gatePresentation(gate.id)
                            Panel(
                                contentPadding = spacing.md,
                                onClick = {
                                    launchSettingsIntent(
                                        context,
                                        gate.settingsIntent,
                                        gate.fallbackIntent,
                                        onShowSnackbar
                                    )
                                },
                                testTag = "audit_gate_${gate.id}"
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ShapeTile(
                                        icon = presentation.icon,
                                        shape = presentation.shape,
                                        hue = riskColor(gate.risk),
                                        contentDescription = gate.title,
                                        size = sizes.shapeTileSmall
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = gate.title,
                                                style = typography.panelTitle,
                                                color = colors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            LabPill(
                                                text = gate.risk.label,
                                                hue = riskColor(gate.risk),
                                                testTag = "audit_gate_risk_${gate.id}"
                                            )
                                        }
                                        Spacer(Modifier.height(spacing.xs))
                                        Text(
                                            text = gate.explanation,
                                            style = typography.label,
                                            color = colors.muted
                                        )
                                        // W7.5 — which user apps hold this permission (AppOps).
                                        if (gate.limited) {
                                            Spacer(Modifier.height(spacing.xs))
                                            Text(
                                                text = "Android wouldn't let Rubidium check other apps for this permission — open the system page to review it.",
                                                style = typography.label,
                                                color = colors.warn
                                            )
                                        } else if (gate.grantedPackages.isNotEmpty()) {
                                            Spacer(Modifier.height(spacing.xs))
                                            Text(
                                                text = "Held by ${gate.grantedPackages.size}: " +
                                                    gate.grantedPackages.take(3).joinToString(", ") +
                                                    if (gate.grantedPackages.size > 3) "…" else "",
                                                style = typography.label,
                                                color = colors.muted
                                            )
                                        } else {
                                            Spacer(Modifier.height(spacing.xs))
                                            Text(
                                                text = "No user app holds this permission.",
                                                style = typography.label,
                                                color = colors.muted
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open ${gate.title} settings",
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditSummaryCard(
    snapshot: SpecialAccessAuditSnapshot,
    onRefresh: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = if (snapshot.elevatedGrantCount > 0) colors.warn else colors.cleanHue

    Panel(
        contentPadding = spacing.cardPadding,
        testTag = "special_access_summary_card"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                modifier = Modifier.weight(1f)
            ) {
                ShapeTile(
                    icon = Icons.Rounded.AdminPanelSettings,
                    shape = RubidiumShape.GEM,
                    hue = accent,
                    contentDescription = "Special access audit",
                    size = sizes.shapeTileSmall
                )
                Column {
                    Numeral(
                        text = "${snapshot.elevatedGrantCount}",
                        unit = "elevated",
                        size = NumeralSize.VITAL_22,
                        color = colors.ink
                    )
                    Text(
                        text = buildString {
                            append("${snapshot.defaultApps.size} default apps · tap any row to review")
                            if (snapshot.isFirstScan) append(" · baseline saved")
                            if (snapshot.newGrantCount > 0) {
                                append(" · ${snapshot.newGrantCount} new since last scan")
                            }
                            if (snapshot.adminsLimited) append(" · device admins unreadable")
                        },
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            InkButton(
                text = "Rescan",
                testTag = "special_access_rescan_btn",
                variant = InkButtonVariant.QUIET,
                compact = true,
                onClick = onRefresh
            )
        }
    }
}

@Composable
private fun AuditGroupSection(
    title: String,
    items: List<SpecialAccessAppItem>,
    emptyHint: String,
    fallbackIcon: ImageVector,
    groupShape: RubidiumShape,
    groupHue: Color,
    testTagPrefix: String,
    onOpenSettings: (Intent, Intent) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        SectionHeader(
            title = title,
            actionLabel = "${items.size}",
            actionColor = if (items.isEmpty()) colors.muted else groupHue
        )

        if (items.isEmpty()) {
            Panel(
                contentPadding = spacing.md,
                testTag = "${testTagPrefix}_empty"
            ) {
                Text(
                    text = emptyHint,
                    style = typography.label,
                    color = colors.muted
                )
            }
        } else {
            items.forEach { item ->
                val pillHue = riskColor(item.risk)
                ListRow(
                    title = item.appName,
                    subtitle = item.detail,
                    testTag = "${testTagPrefix}_row_${item.id}",
                    onClick = { onOpenSettings(item.settingsIntent, item.fallbackIntent) },
                    leadingContent = {
                        val iconBitmap = item.appIcon?.asImageBitmap()
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = item.appName,
                                modifier = Modifier
                                    .size(sizes.shapeTileSmall)
                                    .clip(RoundedCornerShape(radii.chip))
                            )
                        } else {
                            ShapeTile(
                                icon = fallbackIcon,
                                shape = groupShape,
                                hue = pillHue,
                                contentDescription = item.appName,
                                size = sizes.shapeTileSmall
                            )
                        }
                    },
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            // W7.5 — enabled since the last audit.
                            if (item.isNew) {
                                LabPill(
                                    text = "New",
                                    hue = colors.signal,
                                    testTag = "${testTagPrefix}_new_${item.id}"
                                )
                            }
                            LabPill(
                                text = item.risk.label,
                                hue = pillHue,
                                testTag = "${testTagPrefix}_risk_${item.id}"
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open settings for ${item.appName}",
                                tint = colors.muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun riskColor(risk: AuditRiskLevel): Color {
    val colors = RubidiumTheme.colors
    return when (risk) {
        AuditRiskLevel.LOW -> colors.cleanHue
        AuditRiskLevel.MEDIUM -> colors.warn
        AuditRiskLevel.HIGH -> colors.danger
    }
}

/** W7.5 — gate icons/shapes (presentation only; the repository owns the data). */
private fun gatePresentation(gateId: String): GatePresentation = when (gateId) {
    "overlay" -> GatePresentation(Icons.Rounded.Layers, RubidiumShape.COOKIE_9)
    "unknown_sources" -> GatePresentation(Icons.Rounded.InstallMobile, RubidiumShape.BURST)
    "usage_access" -> GatePresentation(Icons.Rounded.DataUsage, RubidiumShape.CLOVER_4)
    else -> GatePresentation(Icons.Rounded.Security, RubidiumShape.GEM)
}

private fun launchSettingsIntent(
    context: Context,
    primary: Intent,
    fallback: Intent,
    onFeedback: (String) -> Unit
) {
    val launched = tryStartIntent(context, primary) || tryStartIntent(context, fallback)
    if (!launched) {
        onFeedback("Unable to open Android Settings screen on this device")
    }
}

private fun tryStartIntent(context: Context, intent: Intent): Boolean {
    return runCatching {
        val copy = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (copy.resolveActivity(context.packageManager) != null) {
            context.startActivity(copy)
            true
        } else {
            false
        }
    }.getOrDefault(false)
}
