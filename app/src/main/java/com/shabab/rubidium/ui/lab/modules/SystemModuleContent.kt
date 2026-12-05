package com.shabab.rubidium.ui.lab.modules

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SystemFeatureCategory
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.MonogramShapeTile
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun SystemPlateHero(
    system: SystemModuleTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sys_hero_brand_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        MonogramShapeTile(
            monogram = if (isUnsupported) "—" else system.brandMonogram,
            shape = RubidiumShape.SUNNY,
            hue = colors.paper,
            size = sizes.shapeTileSmall,
            contentDescription = system.brand,
            testTag = "sys_brand_monogram"
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Numeral(
                text = if (isUnsupported) "—" else system.model,
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Text(
                text = if (isUnsupported) {
                    "Not on this device"
                } else {
                    "${system.heroTitle} · ${system.oemSkin} · ${system.codename}"
                },
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.systemModuleItems(
    system: SystemModuleTelemetry,
    onCopyAll: () -> Unit,
    onOpenDetectionDetails: () -> Unit,
    onOpenDeviceFeatures: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (system.availability is LabAvailability.Unsupported) return

    item(key = "sys_actions") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        Panel {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy all",
                    testTag = "sys_copy_all_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = onCopyAll
                )
                InkButton(
                    text = "Detection details",
                    testTag = "sys_detection_details_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.ManageSearch,
                    onClick = onOpenDetectionDetails
                )
            }
        }
    }

    item(key = "sys_device_identity_group") {
        SpecGroup(
            title = "Device & Platform",
            testTag = "sys_group_hw"
        ) {
            SpecRow("Manufacturer", system.manufacturer, testTag = "sys_manufacturer", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Brand", system.brand, testTag = "sys_brand", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Model", system.model, testTag = "sys_model", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Device codename", system.deviceName, testTag = "sys_hw_device", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Product codename", system.productName, testTag = "sys_hw_product", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Board", system.hardwareBoard, testTag = "sys_hw_board", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Platform", system.platform, testTag = "sys_platform", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Hardware", system.hardwareString, testTag = "sys_hw_string", availability = system.availability, onCopyFeedback = onShowToast)
        }
    }

    item(key = "sys_software_group") {
        val colors = RubidiumTheme.colors
        val radii = RubidiumTheme.radii
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography
        val context = LocalContext.current
        val triggerHaptic = rememberInstrumentHaptic()

        SpecGroup(
            title = "Software",
            infoTitle = "System UI detection",
            infoBody = "Tap any row to copy. Long-press the System UI row to inspect matching build properties.",
            onOpenInfo = onOpenInfo,
            testTag = "sys_group_software"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
                    .clip(RoundedCornerShape(radii.chip))
                    .inkPressable(
                        testTag = "sys_system_ui_row",
                        onClick = {
                            triggerHaptic(false)
                            copyLabTextToClipboard(context, "System UI", system.oemSkin)
                            onShowToast("Copied System UI (long-press for detection details)")
                        },
                        onLongClick = {
                            triggerHaptic(true)
                            onOpenDetectionDetails()
                        }
                    )
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "System UI",
                        style = typography.label,
                        color = colors.muted
                    )
                    Text(
                        text = system.oemSkin,
                        style = typography.body,
                        color = colors.ink
                    )
                    Text(
                        text = "Long-press for detection details",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
            SysDivider()
            SpecRow("OS release", "Android ${system.androidVersion} (${system.codename})", testTag = "sys_android_ver", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("API level", system.apiLevel, testTag = "sys_api_level", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Java VM version", system.javaVm, testTag = "sys_java_vm", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Security patch", system.securityPatch, testTag = "sys_security_patch", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Play system update", system.playSystemUpdate, testTag = "sys_play_system", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow(
                label = "Google Play services version and code",
                value = "${system.googlePlayServicesVersion} · Code ${system.googlePlayServicesCode}",
                testTag = "sys_gms_ver",
                availability = system.availability,
                onCopyFeedback = onShowToast
            )
            SysDivider()
            SpecRow("Language", system.language, testTag = "sys_language", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Timezone", system.timezone, testTag = "sys_timezone", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget)
                    .clip(RoundedCornerShape(radii.chip))
                    .inkPressable(
                        testTag = "sys_device_features_row",
                        role = Role.Button,
                        onClick = {
                            triggerHaptic(false)
                            onOpenDeviceFeatures()
                        }
                    )
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Device features (${system.deviceFeatures.size})",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Search and filter Hardware, Software, Camera, and Sensor flags",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open device features list",
                    tint = colors.muted
                )
            }
        }
    }

    item(key = "sys_kernel_group") {
        SpecGroup(
            title = "Kernel & Runtime",
            testTag = "sys_group_kernel"
        ) {
            SpecRow("Kernel version", system.kernelVersion, testTag = "sys_kernel_version", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Uptime", system.uptimeLabel, testTag = "sys_uptime", availability = system.availability, onCopyFeedback = onShowToast)
        }
    }

    item(key = "sys_build_group") {
        val colors = RubidiumTheme.colors
        val radii = RubidiumTheme.radii
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography
        val context = LocalContext.current
        val triggerHaptic = rememberInstrumentHaptic()
        var fpExpanded by rememberSaveable { mutableStateOf(false) }

        SpecGroup(
            title = "Build & Firmware",
            testTag = "sys_group_build"
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.chip))
                    .inkPressable(
                        testTag = "sys_fingerprint_row",
                        onClick = {
                            triggerHaptic(false)
                            copyLabTextToClipboard(context, "Build fingerprint", system.fingerprint)
                            onShowToast("Copied Build fingerprint")
                        }
                    )
                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fingerprint", style = typography.label, color = colors.muted)
                        if (!fpExpanded) {
                            Text(
                                text = system.fingerprint,
                                style = typography.body,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            triggerHaptic(false)
                            fpExpanded = !fpExpanded
                        },
                        modifier = Modifier
                            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                            .testTag("sys_fingerprint_expand_btn")
                    ) {
                        Icon(
                            imageVector = if (fpExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (fpExpanded) "Collapse fingerprint" else "Expand fingerprint",
                            tint = colors.muted
                        )
                    }
                }
                AnimatedVisibility(visible = fpExpanded) {
                    Text(
                        text = system.fingerprint,
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = spacing.xs)
                            .testTag("sys_fingerprint_full_text")
                    )
                }
            }
            SysDivider()
            SpecRow("Build ID", system.buildId, testTag = "sys_build_id", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Baseband version", system.basebandVersion, testTag = "sys_baseband_version", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow(
                label = "GPS firmware version",
                value = system.gpsFirmwareVersion,
                testTag = "sys_gps_firmware",
                availability = system.availability,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = "GNSS receiver firmware revision is restricted by vendor SELinux policy on non-privileged Android builds.",
                onInfoClick = {
                    onOpenInfo(
                        "Limited: GPS firmware version",
                        "GNSS receiver firmware revision is restricted by vendor SELinux policy on non-privileged Android builds."
                    )
                },
                onCopyFeedback = onShowToast
            )
            SysDivider()
            SpecRow("Build type", system.buildType, testTag = "sys_build_type", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Tags", system.buildTags, testTag = "sys_build_tags", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Incremental", system.incremental, testTag = "sys_incremental", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Build description", system.buildDescription, testTag = "sys_build_description", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Build date", system.buildDate, testTag = "sys_build_date", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Builder host", system.builderHost, testTag = "sys_builder_host", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Bootloader version", system.bootloaderVersion, testTag = "sys_bootloader_version", availability = system.availability, onCopyFeedback = onShowToast)
        }
    }

    item(key = "sys_security_group") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "Security",
            infoTitle = "Root heuristic check",
            infoBody = "Checks su binaries, test-keys build tags, mount namespaces, and Verified Boot state. Reported as a heuristic estimate rather than a kernel guarantee.",
            onOpenInfo = onOpenInfo,
            testTag = "sys_group_security"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text("Root status", style = typography.label, color = colors.muted)
                    Text(
                        text = system.rootConfidenceLabel,
                        style = typography.body,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = system.rootConfidenceLabel,
                    hue = colors.cleanHue,
                    testTag = "sys_root_status_pill"
                )
            }
            SysDivider()
            SpecRow("Bootloader state", system.bootloaderState, testTag = "sys_bootloader", availability = system.availability, isLimitedAffected = true, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("SELinux mode", system.selinuxMode, testTag = "sys_selinux", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Project Treble", system.trebleStatus, testTag = "sys_treble", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("A/B seamless updates", system.abUpdatesStatus, testTag = "sys_ab_updates", availability = system.availability, onCopyFeedback = onShowToast)
            SysDivider()
            SpecRow("Encryption type", system.encryptionType, testTag = "sys_encryption", availability = system.availability, onCopyFeedback = onShowToast)
        }
    }
}

@Composable
private fun SysDivider() {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(sizes.segBarGap)
            .background(colors.well)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemDeviceFeaturesDialog(
    system: SystemModuleTelemetry,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()

    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable { mutableStateOf("ALL") }

    val selectedCategory = remember(selectedCategoryName) {
        SystemFeatureCategory.entries.firstOrNull { it.name == selectedCategoryName }
    }

    val filtered = remember(system.deviceFeatures, query, selectedCategory) {
        val trimmed = query.trim()
        system.deviceFeatures.filter { entry ->
            val catOk = selectedCategory == null || entry.category == selectedCategory
            val qOk = trimmed.isEmpty() ||
                entry.name.contains(trimmed, ignoreCase = true) ||
                entry.category.label.contains(trimmed, ignoreCase = true)
            catOk && qOk
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("sys_features_dialog"),
            color = colors.paper
        ) {
            InkLazyScaffold(
                title = "Device features (${system.deviceFeatures.size})",
                overline = system.model,
                plateHue = colors.hardwareHue,
                includeDockClearance = false,
                titleTestTag = "sys_features_dialog_title",
                leadingAction = {
                    val fg = LocalContentColor.current
                    IconButton(
                        onClick = {
                            triggerHaptic(false)
                            onDismiss()
                        },
                        modifier = Modifier
                            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                            .testTag("sys_features_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close device features",
                            tint = fg
                        )
                    }
                },
                headerAction = {
                    val fg = LocalContentColor.current
                    IconButton(
                        onClick = {
                            triggerHaptic(false)
                            val payload = filtered.joinToString("\n") { it.name }
                            copyLabTextToClipboard(context, "Device features", payload)
                            onShowToast("Copied ${filtered.size} device features")
                        },
                        modifier = Modifier
                            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                            .testTag("sys_features_copy_header_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy visible device features",
                            tint = fg
                        )
                    }
                }
            ) {
                item(key = "sys_features_controls") {
                    Panel(testTag = "sys_features_controls_panel") {
                        RubidiumSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "Search android.hardware or software flags",
                            inputTestTag = "sys_features_search_input",
                            accentColor = colors.hardwareHue
                        )
                        Spacer(Modifier.height(spacing.sm))
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sys_features_filter_row"),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Chip(
                                label = "All (${system.deviceFeatures.size})",
                                selected = selectedCategory == null,
                                selectedColor = colors.hardwareHue,
                                testTag = "sys_features_chip_all",
                                onClick = { selectedCategoryName = "ALL" }
                            )
                            SystemFeatureCategory.entries.forEach { cat ->
                                val count = system.deviceFeatures.count { it.category == cat }
                                Chip(
                                    label = "${cat.label} ($count)",
                                    selected = selectedCategory == cat,
                                    selectedColor = colors.hardwareHue,
                                    testTag = "sys_features_chip_${cat.name.lowercase()}",
                                    onClick = { selectedCategoryName = cat.name }
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Showing ${filtered.size} of ${system.deviceFeatures.size} features",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(spacing.sm))
                            InkButton(
                                text = "Copy",
                                testTag = "sys_features_copy_btn",
                                variant = InkButtonVariant.INK,
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    triggerHaptic(false)
                                    val payload = filtered.joinToString("\n") { it.name }
                                    copyLabTextToClipboard(context, "Device features", payload)
                                    onShowToast("Copied ${filtered.size} device features")
                                }
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "sys_features_empty") {
                        EmptyState(
                            title = "No matching device features",
                            subtitle = "Try clearing the filter or searching another feature flag.",
                            accentColor = colors.hardwareHue,
                            actionLabel = "Reset filters",
                            onAction = {
                                query = ""
                                selectedCategoryName = "ALL"
                            }
                        )
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, item -> item.name }
                    ) { idx, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = sizes.minTouchTarget)
                                .clip(RoundedCornerShape(radii.inner))
                                .background(colors.well, RoundedCornerShape(radii.inner))
                                .inkPressable(
                                    testTag = "sys_feature_item_$idx",
                                    onClick = {
                                        triggerHaptic(false)
                                        copyLabTextToClipboard(context, "Device feature", entry.name)
                                        onShowToast("Copied ${entry.name}")
                                    }
                                )
                                .padding(horizontal = spacing.gap, vertical = spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Supported feature",
                                tint = colors.signalText,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = entry.name,
                                    style = typography.body,
                                    color = colors.ink
                                )
                                Text(
                                    text = entry.category.label,
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SystemDetectionDetailsSheet(
    system: SystemModuleTelemetry,
    onCopyProperties: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    BackHandler(onBack = onDismiss)

    val payload = buildString {
        appendLine("System UI: ${system.oemSkin}")
        appendLine("Android: ${system.androidVersion} (API ${system.apiLevel})")
        system.detectionDetailsProps.forEach { (k, v) -> appendLine("[$k]: [$v]") }
    }.trim()

    Sheet(
        onDismiss = onDismiss,
        title = "Detection details",
        subtitle = "${system.oemSkin} · ${system.detectionDetailsProps.size} read-only properties",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("sys_detection_sheet")) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                items(system.detectionDetailsProps, key = { it.first }) { (propKey, propVal) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(radii.inner))
                            .background(colors.well, RoundedCornerShape(radii.inner))
                            .padding(horizontal = spacing.sm, vertical = spacing.sm)
                    ) {
                        Text(propKey, style = typography.label, color = colors.muted)
                        Text(propVal, style = typography.panelTitle, color = colors.ink)
                    }
                }
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Copy properties",
                testTag = "sys_detection_copy_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.ContentCopy,
                onClick = { onCopyProperties(payload) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

fun buildSystemReportText(system: SystemModuleTelemetry): String = buildString {
    appendLine("Rubidium System Report")
    appendLine("${system.brand} ${system.model} (${system.manufacturer})")
    appendLine("${system.heroTitle} · ${system.oemSkin} (${system.codename})")
    appendLine("Device: ${system.deviceName} · Product: ${system.productName} · Board: ${system.hardwareBoard} · Platform: ${system.platform}")
    appendLine("Security patch: ${system.securityPatch} · Play system: ${system.playSystemUpdate}")
    appendLine("Google Play services: ${system.googlePlayServicesVersion} (Code ${system.googlePlayServicesCode})")
    appendLine("Java VM: ${system.javaVm} · Language: ${system.language} · Timezone: ${system.timezone}")
    appendLine("Kernel: ${system.kernelVersion} · Uptime: ${system.uptimeLabel}")
    appendLine("Build: ${system.buildId} (${system.buildType} / ${system.buildTags}) · Incremental ${system.incremental}")
    appendLine("Build description: ${system.buildDescription}")
    appendLine("Build date: ${system.buildDate} · Builder host: ${system.builderHost}")
    appendLine("Baseband: ${system.basebandVersion} · Bootloader: ${system.bootloaderVersion}")
    appendLine("Fingerprint: ${system.fingerprint}")
    appendLine("Device features: ${system.deviceFeatures.size}")
    appendLine("Root: ${system.rootConfidenceLabel} · Bootloader state: ${system.bootloaderState}")
    appendLine("SELinux: ${system.selinuxMode} · ${system.abUpdatesStatus}")
}.trim()
