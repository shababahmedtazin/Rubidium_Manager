package com.shabab.rubidium.ui.utility

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.ResourceState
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

enum class AuditRiskLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

data class SpecialAccessAppItem(
    val id: String,
    val appName: String,
    val packageName: String,
    val detail: String,
    val risk: AuditRiskLevel,
    val appIcon: ImageBitmap?,
    val settingsIntent: Intent,
    val fallbackIntent: Intent
)

data class SpecialAccessGateItem(
    val id: String,
    val title: String,
    val explanation: String,
    val risk: AuditRiskLevel,
    val icon: ImageVector,
    val shape: RubidiumShape,
    val settingsIntent: Intent,
    val fallbackIntent: Intent
)

data class SpecialAccessAuditSnapshot(
    val accessibilityServices: List<SpecialAccessAppItem>,
    val notificationListeners: List<SpecialAccessAppItem>,
    val deviceAdmins: List<SpecialAccessAppItem>,
    val defaultApps: List<SpecialAccessAppItem>,
    val gates: List<SpecialAccessGateItem>
) {
    val elevatedGrantCount: Int
        get() = accessibilityServices.size + notificationListeners.size + deviceAdmins.size

    val totalAuditedCount: Int
        get() = elevatedGrantCount + defaultApps.size
}

@Composable
fun SpecialAccessAuditScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var refreshTick by remember { mutableIntStateOf(0) }
    var auditState by remember { mutableStateOf<ResourceState<SpecialAccessAuditSnapshot>>(ResourceState.Loading) }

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
        auditState = withContext(Dispatchers.IO) {
            runCatching { loadSpecialAccessAudit(appContext) }
                .fold(
                    onSuccess = { ResourceState.Success(it) },
                    onFailure = { err ->
                        ResourceState.Error(err.message ?: "Unable to read system access settings")
                    }
                )
        }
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
                        label = "Auditing special access…",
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
                                        icon = gate.icon,
                                        shape = gate.shape,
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
                        text = "${snapshot.defaultApps.size} default apps · tap any row to review",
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
                        if (item.appIcon != null) {
                            Image(
                                bitmap = item.appIcon,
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

private fun loadSpecialAccessAudit(context: Context): SpecialAccessAuditSnapshot {
    val pm = context.packageManager

    // 1. Enabled accessibility services (High risk)
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val a11yItems = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .orEmpty()
        .mapNotNull { info ->
            val svcInfo = info.resolveInfo?.serviceInfo
            val pkg = svcInfo?.packageName ?: info.id?.substringBefore('/')?.takeIf { it.isNotBlank() }
            if (pkg.isNullOrBlank()) return@mapNotNull null
            val resolved = resolveAppLabelAndIcon(pm, pkg)
            val svcLabel = runCatching { info.resolveInfo?.loadLabel(pm)?.toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            SpecialAccessAppItem(
                id = "a11y_${pkg}_${svcInfo?.name ?: "svc"}",
                appName = resolved.first,
                packageName = pkg,
                detail = svcLabel?.let { "$it · $pkg" } ?: pkg,
                risk = AuditRiskLevel.HIGH,
                appIcon = resolved.second,
                settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                fallbackIntent = Intent(Settings.ACTION_SETTINGS)
            )
        }
        .distinctBy { it.id }

    // 2. Enabled notification listeners (High risk)
    val rawListeners = runCatching {
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    }.getOrNull().orEmpty()
    val listenerItems = rawListeners.split(':')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { flattened ->
            val comp = ComponentName.unflattenFromString(flattened)
            val pkg = comp?.packageName ?: flattened.substringBefore('/').takeIf { it.isNotBlank() }
            if (pkg.isNullOrBlank()) return@mapNotNull null
            val resolved = resolveAppLabelAndIcon(pm, pkg)
            SpecialAccessAppItem(
                id = "notif_$pkg",
                appName = resolved.first,
                packageName = pkg,
                detail = comp?.shortClassName?.let { "$pkg ($it)" } ?: pkg,
                risk = AuditRiskLevel.HIGH,
                appIcon = resolved.second,
                settingsIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                fallbackIntent = Intent(Settings.ACTION_SETTINGS)
            )
        }
        .distinctBy { it.packageName }

    // 3. Active device admins (Medium risk)
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    val adminIntent = Intent().setComponent(
        ComponentName(
            "com.android.settings",
            "com.android.settings.Settings\$DeviceAdminSettingsActivity"
        )
    )
    val adminItems = dpm?.activeAdmins.orEmpty()
        .map { comp ->
            val pkg = comp.packageName
            val resolved = resolveAppLabelAndIcon(pm, pkg)
            SpecialAccessAppItem(
                id = "admin_${pkg}_${comp.shortClassName}",
                appName = resolved.first,
                packageName = pkg,
                detail = "Device admin · ${comp.shortClassName}",
                risk = AuditRiskLevel.MEDIUM,
                appIcon = resolved.second,
                settingsIntent = adminIntent,
                fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
            )
        }
        .distinctBy { it.id }

    // 4. Default apps: home, browser, SMS, dialer (Low / Medium risk)
    val defaultApps = buildDefaultAppItems(context, pm)

    // 5. Special permission gates: Overlay, Unknown-source installs, Usage access
    val gates = listOf(
        SpecialAccessGateItem(
            id = "overlay",
            title = "Display over other apps",
            explanation = "Lets apps draw floating windows over other apps. Malicious overlays can mimic login prompts or intercept taps.",
            risk = AuditRiskLevel.MEDIUM,
            icon = Icons.Rounded.Layers,
            shape = RubidiumShape.COOKIE_9,
            settingsIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            fallbackIntent = Intent(Settings.ACTION_APPLICATION_SETTINGS)
        ),
        SpecialAccessGateItem(
            id = "unknown_sources",
            title = "Install unknown apps",
            explanation = "Lets an app download and install APKs outside Google Play. Allow only temporarily for trusted browsers or file managers.",
            risk = AuditRiskLevel.HIGH,
            icon = Icons.Rounded.InstallMobile,
            shape = RubidiumShape.BURST,
            settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
            fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
        ),
        SpecialAccessGateItem(
            id = "usage_access",
            title = "Usage access",
            explanation = "Lets apps inspect which apps you open, screen time patterns, and background usage metrics.",
            risk = AuditRiskLevel.MEDIUM,
            icon = Icons.Rounded.DataUsage,
            shape = RubidiumShape.CLOVER_4,
            settingsIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
        )
    )

    return SpecialAccessAuditSnapshot(
        accessibilityServices = a11yItems,
        notificationListeners = listenerItems,
        deviceAdmins = adminItems,
        defaultApps = defaultApps,
        gates = gates
    )
}

private fun buildDefaultAppItems(
    context: Context,
    pm: PackageManager
): List<SpecialAccessAppItem> {
    val defaultSettingsIntent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
    val fallback = Intent(Settings.ACTION_SETTINGS)

    val homePkg = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        resolveDefaultPackage(pm, intent)
    }.getOrNull()

    val browserPkg = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        resolveDefaultPackage(pm, intent)
    }.getOrNull()

    val smsPkg = runCatching {
        Telephony.Sms.getDefaultSmsPackage(context)
    }.getOrNull()

    val dialerPkg = runCatching {
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        tm?.defaultDialerPackage ?: resolveDefaultPackage(
            pm,
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:0"))
        )
    }.getOrNull()

    val roles = listOf(
        Triple("home", "Home app", homePkg to AuditRiskLevel.LOW),
        Triple("browser", "Browser app", browserPkg to AuditRiskLevel.MEDIUM),
        Triple("sms", "SMS app", smsPkg to AuditRiskLevel.MEDIUM),
        Triple("dialer", "Phone / dialer app", dialerPkg to AuditRiskLevel.LOW)
    )

    return roles.mapNotNull { (roleKey, roleTitle, pkgAndRisk) ->
        val (pkg, risk) = pkgAndRisk
        val cleanPkg = pkg?.takeIf { it.isNotBlank() && it != "android" }
        val resolved = if (cleanPkg != null) {
            resolveAppLabelAndIcon(pm, cleanPkg)
        } else {
            "Not set (system chooser)" to null
        }
        SpecialAccessAppItem(
            id = "default_$roleKey",
            appName = "$roleTitle: ${resolved.first}",
            packageName = cleanPkg ?: "none",
            detail = cleanPkg ?: "No single default selected",
            risk = risk,
            appIcon = resolved.second,
            settingsIntent = defaultSettingsIntent,
            fallbackIntent = fallback
        )
    }
}

private fun resolveDefaultPackage(pm: PackageManager, intent: Intent): String? {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }
    return info?.activityInfo?.packageName
}

private fun resolveAppLabelAndIcon(pm: PackageManager, packageName: String): Pair<String, ImageBitmap?> {
    val appInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
    }.getOrNull()

    val label = appInfo?.let {
        runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
    }?.takeIf { it.isNotBlank() } ?: packageName

    val iconBitmap = runCatching {
        val drawable = if (appInfo != null) {
            pm.getApplicationIcon(appInfo)
        } else {
            pm.getApplicationIcon(packageName)
        }
        drawable.toBitmap(width = 72, height = 72).asImageBitmap()
    }.getOrNull()

    return label to iconBitmap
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
