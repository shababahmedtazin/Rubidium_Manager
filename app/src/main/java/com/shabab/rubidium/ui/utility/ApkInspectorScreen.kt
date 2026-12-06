package com.shabab.rubidium.ui.utility

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.real.apps.ApkInstallResults
import com.shabab.rubidium.data.real.apps.ApkInspectorRepository
import com.shabab.rubidium.data.real.apps.ApkVersionTag
import com.shabab.rubidium.data.real.apps.InstallResult
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W7.7 — APK inspector.
 *
 * Pick an APK, read it (never execute or load code from it), show
 * Overview / Permissions / Signatures, compare with the installed
 * app, and install it through the system PackageInstaller. Split
 * packages (.apks/.xapk/.apkm) show "Support coming". The staging
 * area (cacheDir/inspect) is deleted when the screen is left and at
 * app start.
 */
private enum class InspectorTab(val label: String) {
    OVERVIEW("Overview"),
    PERMISSIONS("Permissions"),
    SIGNATURES("Signatures")
}

@Composable
fun ApkInspectorScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** W8.2 — when a file browser .apk tap opens this screen, inspect that file directly. */
    initialApkPath: String? = null
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { ApkInspectorRepository(appContext) }
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var pickedName by remember { mutableStateOf<String?>(null) }
    var pickedSize by remember { mutableStateOf<Long?>(null) }
    var copyProgress by remember { mutableFloatStateOf(0f) }
    var copying by remember { mutableStateOf(false) }
    var copyJob by remember { mutableStateOf<Job?>(null) }
    var prepareError by remember { mutableStateOf<String?>(null) }
    var inspection by remember { mutableStateOf<ApkInspectorRepository.ApkInspection?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(InspectorTab.OVERVIEW) }
    var installProgress by remember { mutableFloatStateOf(0f) }
    var installing by remember { mutableStateOf(false) }
    var installMessage by remember { mutableStateOf<String?>(null) }
    var unknownSourcesDialog by remember { mutableStateOf(false) }

    // The staging area is deleted when the screen is left.
    DisposableEffect(appContext) {
        onDispose {
            runCatching { repository.cleanup() }
        }
    }

    // Install outcome arrives asynchronously from the receiver.
    LaunchedEffect(appContext) {
        ApkInstallResults.result.collect { result ->
            when (result) {
                null -> Unit
                InstallResult.Success -> {
                    installing = false
                    installMessage = "Installed successfully."
                }
                InstallResult.PendingUserAction -> {
                    installMessage = "Confirm the install in the system dialog…"
                }
                is InstallResult.Failure -> {
                    installing = false
                    installMessage = result.message
                }
            }
        }
    }

    // Shared prepare + inspect flow: the document picker and the
    // W8.2 deep link (an .apk tapped in the file browser) both run it.
    // The Uri is staged into cacheDir/inspect/current.apk first, so
    // install always works on the staged copy.
    val inspectUri: (Uri) -> Unit = { uri ->
        pickedName = null
        pickedSize = null
        prepareError = null
        inspection = null
        installMessage = null
        copying = true
        copyProgress = 0f
        copyJob = scope.launch {
            val displayName = runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
            }.getOrNull()
            val prepared = withContext(Dispatchers.IO) {
                repository.preparePickedFile(uri, displayName) { fraction ->
                    copyProgress = fraction
                }
            }
            copying = false
            when (prepared) {
                is ApkInspectorRepository.PrepareResult.Ready -> {
                    pickedName = prepared.displayName
                    pickedSize = prepared.sizeBytes
                    inspecting = true
                    inspection = withContext(Dispatchers.IO) {
                        repository.inspectApk(prepared.file)
                    }
                    inspecting = false
                    if (inspection == null) {
                        prepareError = "Could not read this APK's package info."
                    }
                }
                ApkInspectorRepository.PrepareResult.NotAnApk -> {
                    prepareError = "Not an APK — the file is not a valid APK package."
                }
                ApkInspectorRepository.PrepareResult.SplitPackage -> {
                    prepareError = "Support coming — split packages (.apks / .xapk / .apkm) " +
                        "cannot be inspected yet."
                }
                is ApkInspectorRepository.PrepareResult.TooLarge -> {
                    prepareError = "Too large — APKs over 1 GB are not supported " +
                        "(${Formatter.formatFileSize(context, prepared.sizeBytes)})."
                }
                is ApkInspectorRepository.PrepareResult.NotEnoughSpace -> {
                    prepareError = "Not enough free space — need " +
                        "${Formatter.formatFileSize(context, prepared.sizeBytes * 2)} free, " +
                        "${Formatter.formatFileSize(context, prepared.freeBytes)} available."
                }
                is ApkInspectorRepository.PrepareResult.Error -> {
                    prepareError = prepared.message
                }
            }
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        inspectUri(uri)
    }

    // W8.2 — deep link: inspect the .apk the file browser handed over.
    // Runs once per path; a missing file reports through prepareError
    // (FileProvider throws, caught below) instead of crashing.
    LaunchedEffect(initialApkPath) {
        val path = initialApkPath ?: return@LaunchedEffect
        val file = java.io.File(path)
        if (!file.isFile) {
            prepareError = "APK not found: ${file.name}"
            return@LaunchedEffect
        }
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull()
        if (uri == null) {
            prepareError = "Could not open ${file.name}"
            return@LaunchedEffect
        }
        inspectUri(uri)
    }

    UtilityToolScaffold(
        title = "APK inspector",
        overline = "Pick an APK — read it, compare it, install it",
        plateHue = colors.filesHue,
        onBack = onBack,
        titleTestTag = "apk_inspector_title",
        backTestTag = "apk_inspector_back",
        modifier = modifier
    ) {
        item(key = "inspector_pick") {
            Panel(testTag = "apk_inspector_pick") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    InkButton(
                        text = if (pickedName == null) "Pick an APK" else "Pick a different APK",
                        testTag = "apk_inspector_pick_btn",
                        icon = Icons.Rounded.FileOpen,
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.filesHue,
                        enabled = !copying && !installing,
                        onClick = {
                            pickLauncher.launch(
                                arrayOf(
                                    "application/vnd.android.package-archive",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        }
                    )
                    if (copying) {
                        LinearProgressIndicator(
                            progress = { copyProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Copying… ${(copyProgress * 100).toInt()}%",
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Cancel",
                                testTag = "apk_inspector_cancel_copy",
                                variant = InkButtonVariant.QUIET,
                                compact = true,
                                onClick = {
                                    copyJob?.cancel()
                                    copying = false
                                    prepareError = "Copy cancelled."
                                }
                            )
                        }
                    }
                    pickedName?.let { name ->
                        Text(
                            text = "$name" +
                                (pickedSize?.let { " · ${Formatter.formatFileSize(context, it)}" } ?: ""),
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    prepareError?.let { error ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.WarningAmber,
                                shape = RubidiumShape.BURST,
                                hue = colors.danger,
                                contentDescription = "Error",
                                size = sizes.shapeTileSmall
                            )
                            Text(
                                text = error,
                                style = typography.body,
                                color = colors.ink
                            )
                        }
                    }
                }
            }
        }

        if (inspecting) {
            item(key = "inspector_loading") {
                UtilityLoadingPanel(
                    label = "Reading the APK…",
                    accentColor = colors.filesHue,
                    testTag = "apk_inspector_loading"
                )
            }
            return@UtilityToolScaffold
        }

        val data = inspection
        if (data != null) {
            item(key = "inspector_header") {
                Panel(testTag = "apk_inspector_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        if (data.icon != null) {
                            Image(
                                bitmap = data.icon.asImageBitmap(),
                                contentDescription = "${data.label} icon",
                                modifier = Modifier.size(sizes.shapeTileSmall)
                            )
                        } else {
                            ShapeTile(
                                icon = Icons.Rounded.Android,
                                shape = RubidiumShape.GEM,
                                hue = colors.filesHue,
                                contentDescription = "App icon",
                                size = sizes.shapeTileSmall
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = data.label,
                                style = typography.title,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = data.packageName,
                                style = typography.body,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LabPill(
                            text = data.versionTag.label,
                            hue = when (data.versionTag) {
                                ApkVersionTag.NEW_INSTALL -> colors.appsHue
                                ApkVersionTag.UPDATE -> colors.signal
                                ApkVersionTag.DOWNGRADE -> colors.warn
                                ApkVersionTag.SAME_VERSION -> colors.muted
                            },
                            testTag = "apk_inspector_version_tag"
                        )
                    }
                }
            }

            item(key = "inspector_tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    InspectorTab.entries.forEach { entry ->
                        InkButton(
                            text = entry.label,
                            testTag = "apk_inspector_tab_${entry.name.lowercase()}",
                            variant = if (tab == entry) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                            hue = colors.filesHue,
                            compact = true,
                            onClick = { tab = entry }
                        )
                    }
                }
            }

            when (tab) {
                InspectorTab.OVERVIEW -> {
                    item(key = "inspector_overview") {
                        Panel(testTag = "apk_inspector_overview") {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                DefinitionRow("Version", "${data.versionName ?: "—"} (${data.versionCode})")
                                DefinitionRow("Size", Formatter.formatFileSize(context, data.sizeBytes))
                                DefinitionRow("Min SDK", "Android ${data.minSdk}")
                                DefinitionRow("Target SDK", "Android ${data.targetSdk}")
                                DefinitionRow(
                                    "Components",
                                    "${data.activityCount} activities · ${data.serviceCount} services · " +
                                        "${data.receiverCount} receivers · ${data.providerCount} providers"
                                )
                                DefinitionRow(
                                    "Native ABIs",
                                    data.nativeAbis.ifEmpty { listOf("None") }.joinToString(", ")
                                )
                                if (data.nativeLibraries.isNotEmpty()) {
                                    DefinitionRow(
                                        "Native libraries",
                                        data.nativeLibraries.joinToString(", ")
                                    )
                                }
                                if (data.installedVersionCode != null) {
                                    DefinitionRow(
                                        "Installed",
                                        "version ${data.installedVersionName ?: "—"} " +
                                            "(${data.installedVersionCode})"
                                    )
                                    DefinitionRow(
                                        "Signed by same certificate",
                                        when (data.sameCertificate) {
                                            true -> "Yes"
                                            false -> "No"
                                            null -> "Unknown"
                                        }
                                    )
                                } else {
                                    DefinitionRow("Installed", "Not installed")
                                }
                            }
                        }
                    }
                }
                InspectorTab.PERMISSIONS -> {
                    item(key = "inspector_permissions") {
                        Panel(testTag = "apk_inspector_permissions") {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                if (data.permissions.isEmpty()) {
                                    Text(
                                        text = "This APK requests no permissions.",
                                        style = typography.body,
                                        color = colors.muted
                                    )
                                } else {
                                    Text(
                                        text = "${data.permissions.size} permission(s) requested",
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                    data.permissions.forEach { perm ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = perm.name,
                                                    style = typography.label,
                                                    color = colors.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = perm.group,
                                                    style = typography.caption,
                                                    color = colors.muted
                                                )
                                            }
                                            LabPill(
                                                text = perm.risk.label,
                                                hue = when (perm.risk) {
                                                    AppPermissionRisk.LOW -> colors.appsHue
                                                    AppPermissionRisk.MEDIUM -> colors.warn
                                                    AppPermissionRisk.HIGH -> colors.danger
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                InspectorTab.SIGNATURES -> {
                    item(key = "inspector_signatures") {
                        Panel(testTag = "apk_inspector_signatures") {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                DefinitionRow(
                                    "Signing schemes",
                                    data.schemes.ifEmpty { listOf("None detected") }.joinToString(", ")
                                )
                                DefinitionRow("Subject", data.certSubject ?: "Unknown")
                                DefinitionRow("SHA-256", data.certSha256 ?: "Unknown")
                                DefinitionRow("SHA-1", data.certSha1 ?: "Unknown")
                                DefinitionRow("Valid until", data.certValidTo ?: "Unknown")
                            }
                        }
                    }
                }
            }

            item(key = "inspector_install") {
                Panel(testTag = "apk_inspector_install") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Text(
                            text = "Only install APKs from sources you trust.",
                            style = typography.body,
                            color = colors.warn
                        )
                        if (installing) {
                            LinearProgressIndicator(
                                progress = { installProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        installMessage?.let { message ->
                            Text(
                                text = message,
                                style = typography.body,
                                color = colors.ink
                            )
                        }
                        InkButton(
                            text = "Install",
                            testTag = "apk_inspector_install_btn",
                            icon = Icons.Rounded.InstallMobile,
                            variant = InkButtonVariant.SIGNAL,
                            hue = colors.filesHue,
                            enabled = !installing && !copying,
                            onClick = {
                                if (!repository.installer.canRequestInstalls()) {
                                    unknownSourcesDialog = true
                                    return@InkButton
                                }
                                installing = true
                                installProgress = 0f
                                installMessage = null
                                scope.launch {
                                    val staged = File(appContext.cacheDir, "inspect/current.apk")
                                    val committed = withContext(Dispatchers.IO) {
                                        repository.installer.installApk(staged) { fraction ->
                                            installProgress = fraction
                                        }
                                    }
                                    if (!committed) {
                                        installing = false
                                        installMessage = "Could not start the install session."
                                    }
                                    // The outcome arrives via ApkInstallResults.
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (unknownSourcesDialog) {
        Dialog(
            title = "Allow installs from Rubidium?",
            message = "Android blocks installs from apps until you allow it. " +
                "This only lets Rubidium hand APKs to the system installer — " +
                "the system still shows its own confirm screen for every install.",
            confirmLabel = "Open settings",
            onConfirm = {
                unknownSourcesDialog = false
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                )
                runCatching { context.startActivity(intent) }
            },
            onDismiss = { unknownSourcesDialog = false },
            accentColor = colors.filesHue,
            confirmTestTag = "apk_inspector_unknown_sources_open",
            dismissTestTag = "apk_inspector_unknown_sources_cancel"
        )
    }
}

@Composable
private fun DefinitionRow(label: String, value: String) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Column {
        Text(
            text = label,
            style = typography.caption,
            color = colors.muted
        )
        Text(
            text = value,
            style = typography.body,
            color = colors.ink
        )
    }
}
