package com.shabab.rubidium.ui.utility

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import com.shabab.rubidium.data.SignatureDiffResult
import com.shabab.rubidium.data.SignatureSnapshotStore
import com.shabab.rubidium.data.model.ResourceState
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
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class InstallOriginCategory(val label: String) {
    PLAY_STORE("Play Store"),
    OTHER_STORE("Other store"),
    ADB_OR_UNKNOWN("ADB / Unknown")
}

enum class SideloadSegment(val label: String) {
    ALL("All"),
    PLAY_STORE("Play"),
    OTHER_STORE("Other store"),
    ADB_OR_UNKNOWN("ADB / Unknown")
}

data class AuditedInstalledApp(
    val packageName: String,
    val appName: String,
    val origin: InstallOriginCategory,
    val installerPackage: String?,
    val installerLabel: String,
    val isDebuggable: Boolean,
    val signatureSha256: String,
    val signatureChangedSinceLastScan: Boolean,
    val appIcon: ImageBitmap?
) {
    val hasModHint: Boolean
        get() = origin == InstallOriginCategory.ADB_OR_UNKNOWN ||
            isDebuggable ||
            signatureChangedSinceLastScan
}

data class SideloadAuditResult(
    val apps: List<AuditedInstalledApp>,
    val diffResult: SignatureDiffResult,
    val scanTimestampMs: Long
) {
    val moddedHintApps: List<AuditedInstalledApp>
        get() = apps.filter { it.hasModHint }
}

private val KNOWN_ALT_STORES = setOf(
    "com.sec.android.app.samsungapps",
    "com.amazon.venezia",
    "com.huawei.appmarket",
    "com.xiaomi.market",
    "com.oppo.market",
    "com.heytap.market",
    "com.oneplus.market",
    "com.vivo.appstore",
    "com.bbk.appstore",
    "org.fdroid.fdroid",
    "org.fdroid.basic",
    "com.aurora.store",
    "com.aurora.store.nightly",
    "com.aptoide.partners",
    "com.apkpure.aegon"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SideloadAuditScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val snapshotStore = remember(appContext) { SignatureSnapshotStore.get(appContext) }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var scanTrigger by remember { mutableIntStateOf(0) }
    var selectedSegment by rememberSaveable { mutableStateOf(SideloadSegment.ALL) }
    var inspectedApp by remember { mutableStateOf<AuditedInstalledApp?>(null) }
    var auditState by remember { mutableStateOf<ResourceState<SideloadAuditResult>>(ResourceState.Loading) }

    LaunchedEffect(scanTrigger, appContext) {
        auditState = ResourceState.Loading
        auditState = withContext(Dispatchers.IO) {
            runCatching { scanInstalledApps(appContext, snapshotStore) }
                .fold(
                    onSuccess = { ResourceState.Success(it) },
                    onFailure = { err ->
                        ResourceState.Error(err.message ?: "Unable to audit installed packages")
                    }
                )
        }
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
                        label = "Reading package certificates…",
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
                    SideloadSegment.ADB_OR_UNKNOWN -> result.apps.filter { it.origin == InstallOriginCategory.ADB_OR_UNKNOWN }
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
                                    text = if (result.diffResult.hadPreviousSnapshot) {
                                        "${result.diffResult.changedPackages.size} signature change(s) since last scan"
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
                                    val msg = exportSideloadAuditCsv(context, result.apps)
                                    onShowSnackbar(msg)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "sideload_modded_hints") {
                    ModdedHintsSection(
                        hintApps = result.moddedHintApps,
                        changedPackages = result.diffResult.changedPackages,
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
    changedPackages: Set<String>,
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
                val changed = app.packageName in changedPackages || app.signatureChangedSinceLastScan
                val borderHue = if (changed || app.isDebuggable) colors.danger else colors.warn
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
                        if (changed) {
                            LabPill(
                                text = "Signature changed since last scan",
                                hue = colors.danger
                            )
                        }
                        if (app.isDebuggable) {
                            LabPill(
                                text = "Debuggable",
                                hue = colors.danger
                            )
                        }
                        if (app.origin == InstallOriginCategory.ADB_OR_UNKNOWN) {
                            LabPill(
                                text = app.installerLabel,
                                hue = colors.warn
                            )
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
        InstallOriginCategory.ADB_OR_UNKNOWN -> colors.warn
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
            if (app.signatureChangedSinceLastScan) {
                LabPill(text = "Signature changed", hue = colors.danger)
            }
        }

        Spacer(Modifier.height(spacing.xs))

        Text(
            text = "SHA-256: ${app.signatureSha256}",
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
    if (app.appIcon != null) {
        Image(
            bitmap = app.appIcon,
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

private suspend fun scanInstalledApps(
    context: Context,
    snapshotStore: SignatureSnapshotStore
): SideloadAuditResult {
    val pm = context.packageManager
    val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
    val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
    } else {
        @Suppress("DEPRECATION")
        pm.getInstalledPackages(PackageManager.GET_SIGNING_CERTIFICATES)
    }

    val previousRecord = snapshotStore.readSnapshot()
    val rawEntries = mutableListOf<AuditedInstalledApp>()
    val hashesByPackage = LinkedHashMap<String, String>()

    for (pkgInfo in packages) {
        val appInfo = pkgInfo.applicationInfo ?: continue
        val isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

        val sha256 = extractPrimaryCertSha256(pkgInfo)
        hashesByPackage[pkgInfo.packageName] = sha256
        val previousHash = previousRecord.hashesByPackage[pkgInfo.packageName]
        val changedSinceLast = previousHash != null && !previousHash.equals(sha256, ignoreCase = true)

        if (isSystem && !isUpdatedSystem && !isDebuggable && !changedSinceLast) {
            continue
        }

        val (origin, installerPkg, installerLabel) = resolveInstallOrigin(pm, pkgInfo.packageName)
        val appLabel = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: pkgInfo.packageName
        val appIcon = runCatching {
            pm.getApplicationIcon(appInfo).toBitmap(width = 72, height = 72).asImageBitmap()
        }.getOrNull()

        rawEntries += AuditedInstalledApp(
            packageName = pkgInfo.packageName,
            appName = appLabel,
            origin = origin,
            installerPackage = installerPkg,
            installerLabel = installerLabel,
            isDebuggable = isDebuggable,
            signatureSha256 = sha256,
            signatureChangedSinceLastScan = changedSinceLast,
            appIcon = appIcon
        )
    }

    val diffResult = snapshotStore.compareAndSave(hashesByPackage)
    val sorted = rawEntries.sortedWith(
        compareByDescending<AuditedInstalledApp> { it.hasModHint }
            .thenByDescending { it.signatureChangedSinceLastScan }
            .thenByDescending { it.isDebuggable }
            .thenBy { it.appName.lowercase(Locale.US) }
    )

    return SideloadAuditResult(
        apps = sorted,
        diffResult = diffResult,
        scanTimestampMs = System.currentTimeMillis()
    )
}

private fun resolveInstallOrigin(
    pm: PackageManager,
    packageName: String
): Triple<InstallOriginCategory, String?, String> {
    val installerPkg = runCatching {
        val info = pm.getInstallSourceInfo(packageName)
        info.installingPackageName ?: info.initiatingPackageName
    }.getOrNull()

    return when {
        installerPkg == "com.android.vending" ->
            Triple(InstallOriginCategory.PLAY_STORE, installerPkg, "Play Store")
        installerPkg != null && installerPkg in KNOWN_ALT_STORES ->
            Triple(InstallOriginCategory.OTHER_STORE, installerPkg, "Other store")
        installerPkg == "com.android.shell" ->
            Triple(InstallOriginCategory.ADB_OR_UNKNOWN, installerPkg, "ADB (shell)")
        installerPkg == "com.google.android.packageinstaller" ||
            installerPkg == "com.android.packageinstaller" ->
            Triple(InstallOriginCategory.ADB_OR_UNKNOWN, installerPkg, "Package installer")
        installerPkg.isNullOrBlank() ->
            Triple(InstallOriginCategory.ADB_OR_UNKNOWN, null, "Unknown source")
        else ->
            Triple(InstallOriginCategory.OTHER_STORE, installerPkg, "Store ($installerPkg)")
    }
}

private fun extractPrimaryCertSha256(pkgInfo: PackageInfo): String {
    val signingInfo = pkgInfo.signingInfo ?: return "Unavailable"
    val signatures = if (signingInfo.hasMultipleSigners()) {
        signingInfo.apkContentsSigners
    } else {
        signingInfo.signingCertificateHistory
    }
    val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "Unavailable"
    return runCatching {
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        digest.joinToString(":") { byte ->
            String.format(Locale.US, "%02X", byte)
        }
    }.getOrDefault("Unavailable")
}

private fun exportSideloadAuditCsv(
    context: Context,
    apps: List<AuditedInstalledApp>
): String {
    val csv = buildString {
        appendLine("package_name,app_name,installer_category,installer_package,debuggable,signature_changed,sha256")
        apps.forEach { app ->
            appendLine(
                listOf(
                    csvEscape(app.packageName),
                    csvEscape(app.appName),
                    csvEscape(app.origin.label),
                    csvEscape(app.installerPackage ?: ""),
                    app.isDebuggable.toString(),
                    app.signatureChangedSinceLastScan.toString(),
                    csvEscape(app.signatureSha256)
                ).joinToString(",")
            )
        }
    }

    return runCatching {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "rubidium_sideload_audit.csv")
        file.writeText(csv)

        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rubidium Sideload Audit CSV")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Sideload Audit CSV").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        "Exported ${apps.size} app records to CSV"
    }.getOrElse {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Sideload Audit CSV", csv))
        "Copied CSV (${apps.size} rows) to clipboard"
    }
}

private fun csvEscape(raw: String): String {
    val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n')
    val escaped = raw.replace("\"", "\"\"")
    return if (needsQuotes) "\"$escaped\"" else escaped
}
