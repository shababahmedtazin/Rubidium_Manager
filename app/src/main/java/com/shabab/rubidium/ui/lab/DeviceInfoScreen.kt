package com.shabab.rubidium.ui.lab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.now.DeviceArt
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.NowAddImeiSheet

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceInfoScreen(
    viewModel: DeviceInfoViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReportBuilder: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val plateHue = colors.hardwareHue
    val identity = uiState.realIdentity
    val listState = rememberLazyListState()

    var showSystemUiDebugSheet by remember { mutableStateOf(false) }
    var showEditMarketingNameDialog by remember { mutableStateOf(false) }
    var showAddImeiSheet by remember { mutableStateOf(false) }
    var pendingReportAction by remember { mutableStateOf<ReportExportAction?>(null) }
    var fingerprintExpanded by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        onDispose { viewModel.maskSensitiveIdentifiers() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.maskSensitiveIdentifiers()
    }

    val copyPlainRow: (String, String) -> Unit = { label, value ->
        val clean = value.ifBlank { "—" }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, clean))
        onShowSnackbar("Copied $label")
    }

    val copySensitiveImei: (String) -> Unit = { rawImei ->
        viewModel.copySensitiveClipboard(context, "IMEI", rawImei)
        onShowSnackbar("IMEI copied")
    }

    val executeReportExport: (ReportExportAction, Boolean) -> Unit = { action, includeImei ->
        val report = viewModel.buildAboutReport(includeImei = includeImei)
        if (includeImei && uiState.imeiData.hasAny) {
            viewModel.copySensitiveClipboard(context, "Rubidium Device Report", report)
        } else {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Rubidium Device Report", report))
        }
        val imeiNote = if (includeImei && uiState.imeiData.hasAny) "IMEI included" else "IMEI excluded"
        if (action == ReportExportAction.SHARE) {
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "${uiState.effectiveDeviceTitle} — About Device")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                context.startActivity(Intent.createChooser(intent, "Share device report"))
                true
            }.getOrDefault(false)
            onShowSnackbar(
                if (launched) "Sharing report ($imeiNote)" else "Report copied ($imeiNote)"
            )
        } else {
            onShowSnackbar("Report copied ($imeiNote)")
        }
    }

    val triggerTopExport: (ReportExportAction) -> Unit = { action ->
        if (uiState.imeiData.hasAny) {
            pendingReportAction = action
        } else {
            executeReportExport(action, false)
        }
    }

    val androidLabel = if (identity != null && identity.androidRelease.isNotBlank() && identity.androidSdkInt > 0) {
        "Android ${identity.androidRelease} · API ${identity.androidSdkInt}"
    } else "—"
    val typeTagsLabel = if (identity != null && (identity.buildType.isNotBlank() || identity.buildTags.isNotBlank())) {
        "${identity.buildType} · ${identity.buildTags}"
    } else "—"
    val ramLabel = if (identity != null && identity.ramTotalBytes > 0L) {
        "${Formatters.formatBytes(identity.ramTotalBytes)} usable · ${identity.ramVariantGb} GB variant (Estimated)"
    } else "—"
    val storageLabel = if (identity != null && identity.storageTotalBytes > 0L) {
        "${Formatters.formatBytes(identity.storageTotalBytes)} usable · ${identity.romVariantGb} GB variant (Estimated)"
    } else "—"
    val uptimeLabel = if (identity != null && identity.uptimeMillis > 0L) {
        RealDeviceIdentityRepository.formatUptime(identity.uptimeMillis)
    } else "—"

    BackHandler(
        enabled = showSystemUiDebugSheet ||
            showEditMarketingNameDialog ||
            showAddImeiSheet ||
            pendingReportAction != null
    ) {
        when {
            pendingReportAction != null -> pendingReportAction = null
            showAddImeiSheet -> showAddImeiSheet = false
            showEditMarketingNameDialog -> showEditMarketingNameDialog = false
            showSystemUiDebugSheet -> showSystemUiDebugSheet = false
        }
    }

    InkLazyScaffold(
        title = uiState.effectiveDeviceTitle,
        overline = "About device",
        plateHue = plateHue,
        collapseOnScroll = false,
        expandedTitleMaxLines = 2,
        titleTestTag = "device_info_title",
        includeDockClearance = false,
        listState = listState,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "device_info_back_btn",
                onClick = onBack
            )
        },
        plateContent = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy all",
                    testTag = "devinfo_copy_all_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = { triggerTopExport(ReportExportAction.COPY) },
                    modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                )
                InkButton(
                    text = "Share report",
                    testTag = "devinfo_share_report_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Share,
                    onClick = { triggerTopExport(ReportExportAction.SHARE) },
                    modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                )
                if (onOpenReportBuilder != null) {
                    InkButton(
                        text = "Report Builder",
                        testTag = "devinfo_report_builder_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Description,
                        onClick = onOpenReportBuilder,
                        modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                    )
                }
            }
        },
        modifier = modifier.toolSharedBounds("tool_device_info")
    ) {
        if (identity == null && uiState.infoState !is ResourceState.Success) {
            item(key = "about_state") {
                StateContainer(
                    state = uiState.infoState,
                    onRetry = viewModel::retry,
                    accentColor = plateHue
                ) {}
            }
        } else {
        stickyHeader(key = "about_hdr_identity") {
            AboutStickyGroupHeader(
                title = "Identity",
                subtitle = "1 / 5",
                testTag = "about_group_identity"
            )
        }
        item(key = "about_panel_identity") {
            Panel(testTag = "about_panel_identity") {
                // W10.5 — device art (bundled asset / own photo /
                // procedural fallback), same resolver as Home.
                DeviceArt(
                    modelName = identity?.modelCode.orEmpty(),
                    marketingName = uiState.effectiveDeviceTitle,
                    brandHint = identity?.brandName.orEmpty(),
                    testTag = "about_device_art",
                    modifier = Modifier.fillMaxWidth()
                )
                AboutMarketingNameRow(
                    value = uiState.effectiveDeviceTitle,
                    testTag = "about_row_marketing_name",
                    onCopy = { copyPlainRow("Marketing name", uiState.effectiveDeviceTitle) },
                    onEdit = { showEditMarketingNameDialog = true }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Model code",
                    value = identity?.modelCode.orEmpty(),
                    testTag = "about_row_model_code",
                    onCopy = { copyPlainRow("Model code", identity?.modelCode.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Codename",
                    value = identity?.codename.orEmpty(),
                    testTag = "about_row_codename",
                    onCopy = { copyPlainRow("Codename", identity?.codename.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Brand",
                    value = identity?.brandName.orEmpty(),
                    testTag = "about_row_brand",
                    onCopy = { copyPlainRow("Brand", identity?.brandName.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Manufacturer",
                    value = identity?.manufacturerName.orEmpty(),
                    testTag = "about_row_manufacturer",
                    onCopy = { copyPlainRow("Manufacturer", identity?.manufacturerName.orEmpty()) }
                )
            }
        }

        stickyHeader(key = "about_hdr_software") {
            AboutStickyGroupHeader(
                title = "Software",
                subtitle = "2 / 5",
                testTag = "about_group_software"
            )
        }
        item(key = "about_panel_software") {
            Panel(testTag = "about_panel_software") {
                AboutDetailRow(
                    label = "Android & API",
                    value = androidLabel,
                    testTag = "about_row_android",
                    onCopy = { copyPlainRow("Android version", androidLabel) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "System UI",
                    value = identity?.systemUi.orEmpty(),
                    testTag = "about_row_system_ui",
                    onCopy = { copyPlainRow("System UI", identity?.systemUi.orEmpty()) },
                    onLongClick = { showSystemUiDebugSheet = true }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Security patch",
                    value = identity?.securityPatch.orEmpty(),
                    testTag = "about_row_security_patch",
                    onCopy = { copyPlainRow("Security patch", identity?.securityPatch.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Kernel",
                    value = identity?.kernelVersion.orEmpty(),
                    testTag = "about_row_kernel",
                    onCopy = { copyPlainRow("Kernel", identity?.kernelVersion.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Google Play services",
                    value = identity?.googlePlayServicesVersion.orEmpty(),
                    testTag = "about_row_gms",
                    onCopy = { copyPlainRow("Google Play services", identity?.googlePlayServicesVersion.orEmpty()) }
                )
            }
        }

        stickyHeader(key = "about_hdr_build") {
            AboutStickyGroupHeader(
                title = "Build",
                subtitle = "3 / 5",
                testTag = "about_group_build"
            )
        }
        item(key = "about_panel_build") {
            Panel(testTag = "about_panel_build") {
                AboutDetailRow(
                    label = "Build number",
                    value = identity?.buildNumber.orEmpty(),
                    testTag = "about_row_build_number",
                    onCopy = { copyPlainRow("Build number", identity?.buildNumber.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Build ID",
                    value = identity?.buildId.orEmpty(),
                    testTag = "about_row_build_id",
                    onCopy = { copyPlainRow("Build ID", identity?.buildId.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Incremental",
                    value = identity?.incremental.orEmpty(),
                    testTag = "about_row_incremental",
                    onCopy = { copyPlainRow("Incremental", identity?.incremental.orEmpty()) }
                )
                AboutRowDivider()
                AboutFingerprintRow(
                    fingerprint = identity?.fingerprint.orEmpty(),
                    expanded = fingerprintExpanded,
                    onToggleExpand = { fingerprintExpanded = !fingerprintExpanded },
                    onCopy = { copyPlainRow("Build fingerprint", identity?.fingerprint.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Type / Tags",
                    value = typeTagsLabel,
                    testTag = "about_row_type_tags",
                    onCopy = { copyPlainRow("Type / Tags", typeTagsLabel) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Build date",
                    value = identity?.buildDateFormatted.orEmpty(),
                    testTag = "about_row_build_date",
                    onCopy = { copyPlainRow("Build date", identity?.buildDateFormatted.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Bootloader",
                    value = identity?.bootloader.orEmpty(),
                    testTag = "about_row_bootloader",
                    onCopy = { copyPlainRow("Bootloader", identity?.bootloader.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Baseband",
                    value = identity?.basebandVersion.orEmpty(),
                    testTag = "about_row_baseband",
                    onCopy = { copyPlainRow("Baseband", identity?.basebandVersion.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Treble",
                    value = identity?.trebleStatus.orEmpty(),
                    testTag = "about_row_treble",
                    onCopy = { copyPlainRow("Treble", identity?.trebleStatus.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "A/B partitions",
                    value = identity?.abPartitions.orEmpty(),
                    testTag = "about_row_ab",
                    onCopy = { copyPlainRow("A/B partitions", identity?.abPartitions.orEmpty()) }
                )
            }
        }

        stickyHeader(key = "about_hdr_hardware") {
            AboutStickyGroupHeader(
                title = "Hardware",
                subtitle = "4 / 5",
                testTag = "about_group_hardware"
            )
        }
        item(key = "about_panel_hardware") {
            Panel(testTag = "about_panel_hardware") {
                AboutDetailRow(
                    label = "Chipset",
                    value = identity?.chipset.orEmpty(),
                    testTag = "about_row_chipset",
                    onCopy = { copyPlainRow("Chipset", identity?.chipset.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "ABIs",
                    value = identity?.supportedAbis.orEmpty(),
                    testTag = "about_row_abis",
                    onCopy = { copyPlainRow("ABIs", identity?.supportedAbis.orEmpty()) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "RAM",
                    value = ramLabel,
                    testTag = "about_row_ram",
                    onCopy = { copyPlainRow("RAM", ramLabel) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Storage",
                    value = storageLabel,
                    testTag = "about_row_storage",
                    onCopy = { copyPlainRow("Storage", storageLabel) }
                )
                AboutRowDivider()
                AboutDetailRow(
                    label = "Uptime",
                    value = uptimeLabel,
                    testTag = "about_row_uptime",
                    onCopy = { copyPlainRow("Uptime", uptimeLabel) }
                )
            }
        }

        stickyHeader(key = "about_hdr_security") {
            AboutStickyGroupHeader(
                title = "Security",
                subtitle = "5 / 5",
                testTag = "about_group_security"
            )
        }
        item(key = "about_panel_security") {
            Panel(testTag = "about_panel_security") {
                if (!uiState.imeiData.hasAny) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = sizes.minTouchTarget)
                            .padding(horizontal = spacing.sm, vertical = spacing.xs)
                            .testTag("about_add_imei_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "IMEI",
                            style = typography.label,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Add IMEI",
                            testTag = "about_add_imei_btn",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            onClick = { showAddImeiSheet = true },
                            modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                        )
                    }
                } else {
                    if (uiState.imeiData.imei1.isNotEmpty()) {
                        AboutImeiSecurityRow(
                            label = "IMEI 1",
                            rawImei = uiState.imeiData.imei1,
                            revealed = uiState.revealSensitiveIdentifiers,
                            rowTestTag = "about_imei_1_row",
                            toggleTestTag = "about_imei_1_toggle",
                            onCopy = { copySensitiveImei(uiState.imeiData.imei1) },
                            onToggleReveal = viewModel::toggleSensitiveIdentifiers
                        )
                        AboutRowDivider()
                    }
                    if (uiState.imeiData.imei2.isNotEmpty()) {
                        AboutImeiSecurityRow(
                            label = "IMEI 2",
                            rawImei = uiState.imeiData.imei2,
                            revealed = uiState.revealSensitiveIdentifiers,
                            rowTestTag = "about_imei_2_row",
                            toggleTestTag = "about_imei_2_toggle",
                            onCopy = { copySensitiveImei(uiState.imeiData.imei2) },
                            onToggleReveal = viewModel::toggleSensitiveIdentifiers
                        )
                        AboutRowDivider()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.sm, vertical = spacing.xs),
                        horizontalArrangement = Arrangement.End
                    ) {
                        InkButton(
                            text = "Edit IMEI",
                            testTag = "about_edit_imei_btn",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            onClick = { showAddImeiSheet = true },
                            modifier = Modifier.heightIn(min = sizes.minTouchTarget)
                        )
                    }
                }

                AboutRowDivider()

                val serialText = "Not available to apps on Android 10+"
                AboutDetailRow(
                    label = "Serial",
                    value = serialText,
                    supportingText = "Android 10+ restricts hardware serial numbers to privileged system apps for user privacy.",
                    testTag = "about_row_serial",
                    onCopy = { copyPlainRow("Serial", serialText) }
                )
            }
        }
        }
    }

    if (showSystemUiDebugSheet && identity != null) {
        SystemUiDebugSheet(
            identity = identity,
            onCopyAll = { text ->
                triggerHaptic(false)
                copyPlainRow("System UI getprop debug", text)
            },
            onDismiss = { showSystemUiDebugSheet = false }
        )
    }

    if (showEditMarketingNameDialog) {
        EditAboutDeviceNameDialog(
            detectedName = uiState.detectedMarketingName.ifBlank { uiState.effectiveDeviceTitle },
            initialOverride = uiState.deviceNameOverride,
            onSave = { overrideValue ->
                viewModel.setDeviceNameOverride(overrideValue)
                showEditMarketingNameDialog = false
                onShowSnackbar(
                    if (overrideValue.isBlank()) "Marketing name set to Auto" else "Marketing name updated"
                )
            },
            onDismiss = { showEditMarketingNameDialog = false }
        )
    }

    if (showAddImeiSheet) {
        NowAddImeiSheet(
            initialImei1 = uiState.imeiData.imei1,
            initialImei2 = uiState.imeiData.imei2,
            onSave = { imei1, imei2 ->
                viewModel.saveImeis(imei1, imei2) { ok, msg ->
                    if (ok) showAddImeiSheet = false
                    onShowSnackbar(msg)
                }
            },
            onOpenDialerFeedback = onShowSnackbar,
            onDismiss = { showAddImeiSheet = false }
        )
    }

    pendingReportAction?.let { action ->
        ReportExportConfirmSheet(
            action = action,
            hasSavedImei = uiState.imeiData.hasAny,
            onConfirm = { includeImei ->
                pendingReportAction = null
                executeReportExport(action, includeImei)
            },
            onDismiss = { pendingReportAction = null }
        )
    }
}
