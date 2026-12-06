package com.shabab.rubidium.ui.utility

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.security.AuditedInstalledApp
import com.shabab.rubidium.data.real.security.InstallOriginCategory
import com.shabab.rubidium.data.real.security.SecurityAuditRepository
import com.shabab.rubidium.data.real.security.SideloadAuditResult
import com.shabab.rubidium.data.real.security.SideloadCsv
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

// W7.5 — installer categories moved to data.real.security (InstallOriginCategory).
enum class SideloadSegment(val label: String) {
    ALL("All"),
    PLAY_STORE("Play"),
    OTHER_STORE("Other store"),
    INSTALLED_FROM_FILE("From file"),
    ADB_OR_UNKNOWN("ADB / Unknown"),
    SYSTEM("System")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SideloadAuditScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { SecurityAuditRepository(appContext) }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var scanTrigger by remember { mutableIntStateOf(0) }
    var selectedSegment by rememberSaveable { mutableStateOf(SideloadSegment.ALL) }
    var inspectedApp by remember { mutableStateOf<AuditedInstalledApp?>(null) }
    var auditState by remember { mutableStateOf<ResourceState<SideloadAuditResult>>(ResourceState.Loading) }
    // W7.5 — scan progress ("Scanning 42 of 86") while packages are read.
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // W7.5 — CSV export now saves via the system file picker (CreateDocument),
    // not a share sheet. The CSV text is built by the repository.
    val scope = rememberCoroutineScope()
    val csvSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = auditState as? ResourceState.Success<SideloadAuditResult>
            ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(repository.buildSideloadCsv(result.data.apps).toByteArray())
                } ?: throw IOException("Could not open the picked file")
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Exported ${result.data.apps.size} app records to CSV")
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Could not save the CSV")
                }
            }
        }
    }

    LaunchedEffect(scanTrigger, appContext) {
        auditState = ResourceState.Loading
        scanProgress = null
        auditState = withContext(Dispatchers.IO) {
            runCatching {
                repository.runSideloadAudit { scanned, total ->
                    scanProgress = scanned to total
                }
            }.fold(
                onSuccess = { ResourceState.Success(it) },
                onFailure = { err ->
                    ResourceState.Error(err.message ?: "Unable to audit installed packages")
                }
            )
        }
        scanProgress = null
    }

    UtilityToolScaffold(
        title = "Sideload audit",
        overline = "Installers, debuggable builds & SHA-256 cert drift",
        plateHue = colors.filesHue,
        onBack = onBack,
        titleTestTag = "sideload_audit_title",
        backTestTag = "sideload_audit_back",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Rescan installed apps",
                testTag = "sideload_header_rescan",
                onClick = { scanTrigger++ }
            )
        },
        modifier = modifier
    ) {
        when (val state = auditState) {
            is ResourceState.Loading -> {
                item(key = "sideload_loading") {
                    UtilityLoadingPanel(
                        label = scanProgress?.let { (scanned, total) ->
                            "Scanning $scanned of $total…"
                        } ?: "Reading package certificates…",
                        accentColor = colors.filesHue,
                        testTag = "sideload_loading_panel"
                    )
                }
            }

            is ResourceState.Error -> {
                item(key = "sideload_error") {
                    Panel(testTag = "sideload_error_panel") {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                ShapeTile(
                                    icon = Icons.Rounded.WarningAmber,
                                    shape = RubidiumShape.BURST,
                                    hue = colors.danger,
                                    contentDescription = "Scan error",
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
                                text = "Rescan",
                                testTag = "sideload_error_retry",
                                variant = InkButtonVariant.INK,
                                onClick = { scanTrigger++ }
                            )
                        }
                    }
                }
            }

            is ResourceState.Success -> {
                val result = state.data
                val filteredApps = when (selectedSegment) {
                    SideloadSegment.ALL -> result.apps
                    SideloadSegment.PLAY_STORE -> result.apps.filter { it.origin == InstallOriginCategory.PLAY_STORE }
                    SideloadSegment.OTHER_STORE -> result.apps.filter { it.origin == InstallOriginCategory.OTHER_STORE }
                    SideloadSegment.INSTALLED_FROM_FILE -> result.apps.filter { it.origin == InstallOriginCategory.INSTALLED_FROM_FILE }
                    SideloadSegment.ADB_OR_UNKNOWN -> result.apps.filter { it.origin == InstallOriginCategory.ADB_OR_UNKNOWN }
                    SideloadSegment.SYSTEM -> result.apps.filter { it.origin == InstallOriginCategory.SYSTEM }
                }

                item(key = "sideload_summary_actions") {
                    Panel(
                        contentPadding = spacing.cardPadding,
                        testTag = "sideload_summary_card"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Numeral(
                                    text = "${result.apps.size}",
                                    unit = "apps audited",
                                    size = NumeralSize.VITAL_22,
                                    color = colors.ink
                                )
                                Text(
                                    text = if (result.hadPreviousSnapshot) {
                                        "${result.changedPackages.size} signature change(s) since last scan"
                                    } else {
                                        "Baseline certificate snapshot saved for next scan"
                                    },
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }

                        Spacer(Modifier.height(spacing.gap))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Rescan",
                                icon = Icons.Rounded.Refresh,
                                testTag = "sideload_rescan_button",
                                variant = InkButtonVariant.INK,
                                compact = true,
                                onClick = { scanTrigger++ },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Export CSV",
                                icon = Icons.Rounded.FileDownload,
                                testTag = "sideload_export_csv_button",
                                variant = InkButtonVariant.QUIET,
                                compact = true,
                                onClick = {
                                    csvSaver.launch("rubidium_sideload_audit.csv")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "sideload_modded_hints") {
                    ModdedHintsSection(
                        hintApps = result.moddedHintApps,
                        onSelectApp = { inspectedApp = it }
                    )
                }

                item(key = "sideload_installer_filter") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        SectionHeader(
                            title = "By installer",
                            actionLabel = "${filteredApps.size} shown",
                            actionColor = colors.appsHue
                        )
                        Segmented(
                            options = SideloadSegment.entries.map { it to it.label },
                            selected = selectedSegment,
                            onSelect = { selectedSegment = it },
                            testTagPrefix = "sideload_segment"
                        )
                    }
                }

                if (filteredApps.isEmpty()) {
                    item(key = "sideload_empty") {
                        EmptyState(
                            title = "No apps in ${selectedSegment.label}",
                            subtitle = "Android package visibility limits or installer filters returned zero matching apps.",
                            accentColor = colors.cleanHue,
                            modifier = Modifier.testTag("sideload_empty_state")
                        )
                    }
                } else {
                    filteredApps.forEach { app ->
                        item(key = "sideload_app_${app.packageName}") {
                            AuditedAppCard(
                                app = app,
                                onClick = { inspectedApp = app }
                            )
                        }
                    }
                }
            }
        }
    }

    val activeDetail = inspectedApp
    if (activeDetail != null) {
        SideloadAppDetailSheet(
            app = activeDetail,
            onCopyHash = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("SHA-256 certificate", activeDetail.signatureSha256))
                onShowSnackbar("SHA-256 copied")
            },
            onOpenAppInfo = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", activeDetail.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
                    .onFailure { onShowSnackbar("Unable to open App info") }
            },
            onDismiss = { inspectedApp = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModdedHintsSection(
    hintApps: List<AuditedInstalledApp>,
    onSelectApp: (AuditedInstalledApp) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sideload_modded_hints_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        SectionHeader(
            title = "Modded app hints",
            actionLabel = if (hintApps.isEmpty()) "Clean" else "${hintApps.size} flagged",
            actionColor = if (hintApps.isEmpty()) colors.cleanHue else colors.warn
        )

        if (hintApps.isEmpty()) {
            Panel(
                contentPadding = spacing.md,
                testTag = "sideload_modded_hints_clean"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.VerifiedUser,
                        shape = RubidiumShape.COOKIE_9,
                        hue = colors.cleanHue,
                        contentDescription = "No modded hints",
                        size = sizes.shapeTileSmall
                    )
                    Text(
                        text = "No unknown-source installs, debuggable builds, or signature changes detected.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        } else {
            hintApps.forEach { app ->
                // W7.5 — a rotated certificate (still in the signing history)
                // is not a mod hint, so it gets the calm border.
                val borderHue = if (app.hasModHint) colors.danger else colors.warn
                Panel(
                    contentPadding = spacing.md,
                    onClick = { onSelectApp(app) },
                    testTag = "sideload_hint_${app.packageName}"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppBadgeIcon(app = app, fallbackHue = borderHue)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.xs))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        // W7.5 — the reason pills come from the shared hint list
                        // (same reasons the CSV export writes).
                        SideloadCsv.modHintReasons(app).forEach { reason ->
                            val hue = if (reason.startsWith("Certificate rotated")) {
                                colors.appsHue
                            } else if (reason.startsWith("Signature changed")) {
                                colors.danger
                            } else if (reason == "Debuggable") {
                                colors.danger
                            } else {
                                colors.warn
                            }
                            LabPill(text = reason, hue = hue)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditedAppCard(
    app: AuditedInstalledApp,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val originHue = when (app.origin) {
        InstallOriginCategory.PLAY_STORE -> colors.cleanHue
        InstallOriginCategory.OTHER_STORE -> colors.appsHue
        InstallOriginCategory.INSTALLED_FROM_FILE -> colors.warn
        InstallOriginCategory.ADB_OR_UNKNOWN -> colors.warn
        InstallOriginCategory.SYSTEM -> colors.muted
    }

    Panel(
        contentPadding = spacing.md,
        onClick = onClick,
        testTag = "sideload_app_card_${app.packageName}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBadgeIcon(app = app, fallbackHue = originHue)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(spacing.xs))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            LabPill(text = app.installerLabel, hue = originHue)
            if (app.isDebuggable) {
                LabPill(text = "Debuggable", hue = colors.danger)
            }
            if (app.signatureChangedSinceLastScan && !app.signatureChangedIsRotation) {
                LabPill(text = "Signature changed", hue = colors.danger)
            }
            if (app.signatureChangedSinceLastScan && app.signatureChangedIsRotation) {
                LabPill(text = "Certificate rotated", hue = colors.appsHue)
            }
            if (app.knownAppOutsideStore) {
                LabPill(text = "Well-known app, outside a store", hue = colors.warn)
            }
        }

        Spacer(Modifier.height(spacing.xs))

        Text(
            text = "Version ${app.versionName} · SHA-256: ${app.signatureSha256}",
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppBadgeIcon(
    app: AuditedInstalledApp,
    fallbackHue: Color
) {
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val iconBitmap = app.appIcon?.asImageBitmap()
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = app.appName,
            modifier = Modifier
                .size(sizes.shapeTileSmall)
                .clip(RoundedCornerShape(radii.chip))
        )
    } else {
        ShapeTile(
            icon = if (app.isDebuggable) Icons.Rounded.BugReport else Icons.Rounded.Store,
            shape = RubidiumShape.GEM,
            hue = fallbackHue,
            contentDescription = app.appName,
            size = sizes.shapeTileSmall
        )
    }
}

@Composable
private fun SideloadAppDetailSheet(
    app: AuditedInstalledApp,
    onCopyHash: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = app.appName,
        subtitle = app.packageName,
        accentColor = if (app.hasModHint) colors.warn else colors.cleanHue
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Panel(contentPadding = spacing.md) {
                Text(text = "Version", style = typography.label, color = colors.muted)
                Text(
                    text = app.versionName,
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(text = "Installer source", style = typography.label, color = colors.muted)
                Text(
                    text = "${app.installerLabel}${app.installerPackage?.let { " ($it)" } ?: ""}",
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(text = "Debuggable flag", style = typography.label, color = colors.muted)
                Text(
                    text = if (app.isDebuggable) "True (debuggable build)" else "False",
                    style = typography.body,
                    color = if (app.isDebuggable) colors.danger else colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Text(text = "Signing certificate SHA-256", style = typography.label, color = colors.muted)
                Text(
                    text = app.signatureSha256,
                    style = typography.label,
                    color = colors.ink
                )
                // W7.5 — the mod-hint reasons (same list the CSV writes).
                val reasons = SideloadCsv.modHintReasons(app)
                if (reasons.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(text = "Why this app is flagged", style = typography.label, color = colors.muted)
                    reasons.forEach { reason ->
                        Text(
                            text = "• $reason",
                            style = typography.body,
                            color = if (reason.startsWith("Certificate rotated")) colors.ink else colors.warn
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy SHA-256",
                    icon = Icons.Rounded.ContentCopy,
                    testTag = "sideload_detail_copy_sha",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    onClick = onCopyHash,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "App info",
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    testTag = "sideload_detail_app_info",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    onClick = onOpenAppInfo,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
