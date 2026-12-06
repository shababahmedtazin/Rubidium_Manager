package com.shabab.rubidium.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SimCard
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.real.imei.ImeiLookupKeys
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import com.shabab.rubidium.domain.normalizeUserName
import com.shabab.rubidium.domain.possessiveOwner
import com.shabab.rubidium.domain.sanitizeUserNameInput
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private enum class DeviceNameMode(val label: String) {
    AUTO("Auto"),
    CUSTOM("Custom")
}

@Composable
fun ProfileSettingsSection(
    prefs: InstrumentPreferences,
    identity: DeviceIdentitySnapshot?,
    imeiData: ImeiData,
    onSaveUserName: (String) -> Unit,
    onSaveDeviceNameOverride: (String) -> Unit,
    onSaveSystemUiOverride: (String) -> Unit,
    onSaveImeis: (String, String) -> Unit,
    onClearImeis: () -> Unit,
    // W10.3 — the user's own lookup-provider keys (IMEI.org).
    lookupKeys: ImeiLookupKeys = ImeiLookupKeys(),
    onSaveLookupKeys: (String, String) -> Unit = { _, _ -> },
    onClearLookupKeys: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    var showNameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeviceDialog by rememberSaveable { mutableStateOf(false) }
    var showImeiSheet by rememberSaveable { mutableStateOf(false) }
    var showSystemUiDialog by rememberSaveable { mutableStateOf(false) }

    val detectedDeviceName = identity?.marketingName?.takeIf { it.isNotBlank() }
        ?: "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
    val effectiveDeviceLabel = if (prefs.deviceNameOverride.isBlank()) {
        "Auto · $detectedDeviceName"
    } else {
        "Custom · ${prefs.deviceNameOverride}"
    }

    val detectedSystemUi = identity?.systemUi?.takeIf { it.isNotBlank() } ?: "Android"
    val effectiveSystemUiSubtitle = if (prefs.systemUiOverride.isBlank()) {
        "Detected: $detectedSystemUi"
    } else {
        "${prefs.systemUiOverride} (Detected: $detectedSystemUi)"
    }

    val nameSubtitle = if (prefs.userName.isBlank()) {
        "Not set (using \"My\")"
    } else {
        "${prefs.userName} · ${possessiveOwner(prefs.userName)}"
    }

    val imeiSubtitle = when {
        imeiData.imei1.isNotEmpty() && imeiData.imei2.isNotEmpty() ->
            "IMEI 1 ${imeiData.maskedImei1} · IMEI 2 ${imeiData.maskedImei2}"
        imeiData.imei1.isNotEmpty() ->
            "IMEI 1 ${imeiData.maskedImei1}"
        imeiData.imei2.isNotEmpty() ->
            "IMEI 2 ${imeiData.maskedImei2}"
        else -> "Not saved · Encrypted AES-GCM on device"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_profile_card"),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        SectionHeader(
            title = "Profile",
            actionLabel = possessiveOwner(prefs.userName),
            actionColor = colors.signalText
        )
        Spacer(Modifier.height(spacing.xs))

        ListRow(
            title = "Your name",
            subtitle = nameSubtitle,
            icon = Icons.Rounded.Person,
            shape = RubidiumShape.FLOWER,
            hue = colors.signal,
            testTag = "settings_profile_name_row",
            onClick = { showNameDialog = true },
            trailingContent = {
                Chip(
                    label = "Edit",
                    selected = prefs.userName.isNotBlank(),
                    testTag = "settings_profile_name_edit",
                    onClick = { showNameDialog = true }
                )
            }
        )

        ListRow(
            title = "Device name",
            subtitle = effectiveDeviceLabel,
            icon = Icons.Rounded.PhoneAndroid,
            shape = RubidiumShape.PILL,
            hue = colors.hardwareHue,
            testTag = "settings_profile_device_row",
            onClick = { showDeviceDialog = true },
            trailingContent = {
                Chip(
                    label = if (prefs.deviceNameOverride.isBlank()) "Auto" else "Custom",
                    selected = prefs.deviceNameOverride.isNotBlank(),
                    testTag = "settings_profile_device_edit",
                    onClick = { showDeviceDialog = true }
                )
            }
        )

        ListRow(
            title = "IMEI",
            subtitle = imeiSubtitle,
            icon = Icons.Rounded.SimCard,
            shape = RubidiumShape.GEM,
            hue = colors.filesHue,
            testTag = "settings_profile_imei_row",
            onClick = { showImeiSheet = true },
            trailingContent = {
                Chip(
                    label = if (imeiData.hasAny) "Manage" else "Add",
                    selected = imeiData.hasAny,
                    testTag = "settings_profile_imei_manage",
                    onClick = { showImeiSheet = true }
                )
            }
        )

        ListRow(
            title = "System UI detection",
            subtitle = effectiveSystemUiSubtitle,
            icon = Icons.Rounded.Memory,
            shape = RubidiumShape.PENTAGON,
            hue = colors.appsHue,
            testTag = "settings_profile_system_ui_row",
            onClick = { showSystemUiDialog = true },
            trailingContent = {
                Chip(
                    label = "Edit",
                    selected = prefs.systemUiOverride.isNotBlank(),
                    testTag = "settings_profile_system_ui_edit",
                    onClick = { showSystemUiDialog = true }
                )
            }
        )
    }

    if (showNameDialog) {
        EditUserNameDialog(
            initialName = prefs.userName,
            onSave = {
                onSaveUserName(it)
                showNameDialog = false
            },
            onDismiss = { showNameDialog = false }
        )
    }

    if (showDeviceDialog) {
        EditDeviceNameDialog(
            detectedName = detectedDeviceName,
            initialOverride = prefs.deviceNameOverride,
            onSave = {
                onSaveDeviceNameOverride(it)
                showDeviceDialog = false
            },
            onDismiss = { showDeviceDialog = false }
        )
    }

    if (showSystemUiDialog) {
        EditSystemUiDialog(
            detectedValue = detectedSystemUi,
            initialOverride = prefs.systemUiOverride,
            onSave = {
                onSaveSystemUiOverride(it)
                showSystemUiDialog = false
            },
            onDismiss = { showSystemUiDialog = false }
        )
    }

    if (showImeiSheet) {
        ManageImeiSheet(
            initialData = imeiData,
            lookupKeys = lookupKeys,
            onSave = { imei1, imei2 ->
                onSaveImeis(imei1, imei2)
                showImeiSheet = false
            },
            onClearAll = {
                onClearImeis()
                showImeiSheet = false
            },
            onSaveLookupKeys = onSaveLookupKeys,
            onClearLookupKeys = onClearLookupKeys,
            onDismiss = { showImeiSheet = false }
        )
    }
}

@Composable
private fun EditUserNameDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var draft by rememberSaveable(initialName) { mutableStateOf(initialName) }
    val normalized = normalizeUserName(draft)

    Dialog(
        title = "Your name",
        subtitle = "Shown cleanly on this device only",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Save",
                testTag = "profile_name_save_btn",
                variant = InkButtonVariant.SIGNAL,
                onClick = { onSave(normalized) }
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                if (draft.isNotEmpty()) {
                    InkButton(
                        text = "Clear",
                        testTag = "profile_name_clear_btn",
                        variant = InkButtonVariant.TEXT,
                        onClick = { onSave("") }
                    )
                }
                InkButton(
                    text = "Cancel",
                    testTag = "profile_name_cancel_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onDismiss
                )
            }
        }
    ) {
        ProfileInputField(
            value = draft,
            onValueChange = { draft = sanitizeUserNameInput(it) },
            placeholder = "Enter name (1–24 chars)",
            testTag = "profile_name_input",
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done
            ),
            onDone = { onSave(normalized) }
        )
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Label: ${possessiveOwner(normalized)}",
                style = typography.label,
                color = colors.muted
            )
            Text(
                text = "${normalized.length}/24",
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
private fun EditDeviceNameDialog(
    detectedName: String,
    initialOverride: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var mode by rememberSaveable(initialOverride) {
        mutableStateOf(if (initialOverride.isBlank()) DeviceNameMode.AUTO else DeviceNameMode.CUSTOM)
    }
    var customDraft by rememberSaveable(initialOverride) {
        mutableStateOf(initialOverride.ifBlank { detectedName })
    }

    val valid = mode == DeviceNameMode.AUTO || customDraft.trim().isNotEmpty()

    Dialog(
        title = "Device name",
        subtitle = "Auto detects from device registry or override manually",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Save",
                testTag = "profile_device_save_btn",
                variant = InkButtonVariant.SIGNAL,
                enabled = valid,
                onClick = {
                    val result = if (mode == DeviceNameMode.AUTO) "" else customDraft.trim().take(40)
                    onSave(result)
                }
            )
        },
        dismissButton = {
            InkButton(
                text = "Cancel",
                testTag = "profile_device_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        Segmented(
            options = DeviceNameMode.entries.map { it to it.label },
            selected = mode,
            onSelect = { mode = it },
            testTagPrefix = "profile_device_mode"
        )
        Spacer(Modifier.height(spacing.gap))
        if (mode == DeviceNameMode.AUTO) {
            Text(
                text = "Auto-detected: $detectedName",
                style = typography.body,
                color = colors.ink
            )
        } else {
            ProfileInputField(
                value = customDraft,
                onValueChange = { customDraft = it.take(40) },
                placeholder = "Custom device name",
                testTag = "profile_device_input",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                onDone = {
                    if (valid) onSave(customDraft.trim().take(40))
                }
            )
        }
    }
}

@Composable
private fun EditSystemUiDialog(
    detectedValue: String,
    initialOverride: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var draft by rememberSaveable(initialOverride) {
        mutableStateOf(initialOverride)
    }

    Dialog(
        title = "System UI detection",
        subtitle = "Detected: $detectedValue",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Save",
                testTag = "profile_system_ui_save_btn",
                variant = InkButtonVariant.SIGNAL,
                onClick = { onSave(draft.trim().take(40)) }
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                if (initialOverride.isNotBlank() || draft.isNotBlank()) {
                    InkButton(
                        text = "Use Auto",
                        testTag = "profile_system_ui_auto_btn",
                        variant = InkButtonVariant.TEXT,
                        onClick = { onSave("") }
                    )
                }
                InkButton(
                    text = "Cancel",
                    testTag = "profile_system_ui_cancel_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onDismiss
                )
            }
        }
    ) {
        ProfileInputField(
            value = draft,
            onValueChange = { draft = it.take(40) },
            placeholder = detectedValue,
            testTag = "profile_system_ui_input",
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done
            ),
            onDone = { onSave(draft.trim().take(40)) }
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Leave blank to use detected value ($detectedValue)",
            style = typography.label,
            color = colors.muted
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageImeiSheet(
    initialData: ImeiData,
    onSave: (String, String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
    lookupKeys: ImeiLookupKeys = ImeiLookupKeys(),
    onSaveLookupKeys: (String, String) -> Unit = { _, _ -> },
    onClearLookupKeys: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    var imei1Draft by rememberSaveable(initialData.imei1) { mutableStateOf(initialData.imei1) }
    var imei2Draft by rememberSaveable(initialData.imei2) { mutableStateOf(initialData.imei2) }
    var apiKeyDraft by rememberSaveable(lookupKeys.imeiOrgApiKey) { mutableStateOf(lookupKeys.imeiOrgApiKey) }
    var serviceIdDraft by rememberSaveable(lookupKeys.imeiOrgServiceId) { mutableStateOf(lookupKeys.imeiOrgServiceId) }

    val d1 = extractImeiDigits(imei1Draft)
    val d2 = extractImeiDigits(imei2Draft)
    val imei1Valid = d1.isEmpty() || isValidLuhnImei(imei1Draft)
    val imei2Valid = d2.isEmpty() || isValidLuhnImei(imei2Draft)
    val canSave = imei1Valid && imei2Valid

    Sheet(
        onDismiss = onDismiss,
        title = "Manage IMEI",
        subtitle = "Encrypted AES-GCM on-device only · Excluded from backups",
        accentColor = colors.filesHue
    ) {
        Column(modifier = Modifier.testTag("profile_imei_sheet")) {
            Text(
                text = "Android 10+ prevents apps from reading hardware IMEI automatically. Paste or enter your 15-digit IMEI(s) to keep them encrypted in local storage.",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))

            Text(
                text = "IMEI 1",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            ProfileInputField(
                value = imei1Draft,
                onValueChange = { imei1Draft = it.take(48) },
                placeholder = "15-digit IMEI (spaces or pasted text ok)",
                testTag = "profile_imei1_input",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next
                )
            )
            if (d1.isNotEmpty()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (imei1Valid) "Valid 15-digit Luhn IMEI ($d1)" else "Needs 15 valid Luhn digits (${d1.length}/15)",
                    style = typography.label,
                    color = if (imei1Valid) colors.cleanHue else colors.danger,
                    modifier = Modifier.testTag("profile_imei1_status")
                )
            }

            Spacer(Modifier.height(spacing.gap))

            Text(
                text = "IMEI 2 (optional)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            ProfileInputField(
                value = imei2Draft,
                onValueChange = { imei2Draft = it.take(48) },
                placeholder = "Optional second SIM IMEI",
                testTag = "profile_imei2_input",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                onDone = { if (canSave) onSave(imei1Draft, imei2Draft) }
            )
            if (d2.isNotEmpty()) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (imei2Valid) "Valid 15-digit Luhn IMEI ($d2)" else "Needs 15 valid Luhn digits (${d2.length}/15)",
                    style = typography.label,
                    color = if (imei2Valid) colors.cleanHue else colors.danger,
                    modifier = Modifier.testTag("profile_imei2_status")
                )
            }

            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                if (initialData.hasAny) {
                    InkButton(
                        text = "Clear",
                        testTag = "profile_imei_clear_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = onClearAll,
                        modifier = Modifier.weight(1f)
                    )
                }
                InkButton(
                    text = "Save Encrypted",
                    testTag = "profile_imei_save_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.Check,
                    enabled = canSave,
                    onClick = { onSave(imei1Draft, imei2Draft) },
                    modifier = Modifier.weight(1f)
                )
            }

            // W10.3 — Lookup providers: the user's OWN IMEI.org key
            // for the optional paid blacklist check. The online TAC
            // lookup stays disabled (see docs/imei-providers.md §2:
            // the only free TAC API needs the full IMEI and forbids
            // mobile-app calls); the offline database is the lookup.
            Spacer(Modifier.height(spacing.gap))
            Text(
                text = "Lookup providers",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Online TAC lookup — Disabled. No free TAC API allows in-app use, so model lookup uses the offline database (22,524 models, on-device).",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))
            Text(
                text = "IMEI.org API key (optional, paid blacklist checks only)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            ProfileInputField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it.take(128) },
                placeholder = if (lookupKeys.imeiOrgApiKey.isBlank()) "Paste your own IMEI.org API key" else "Key saved · tap to replace",
                testTag = "profile_imei_org_key_input",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                )
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Service ID (from the IMEI.org service list)",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.xs))
            ProfileInputField(
                value = serviceIdDraft,
                onValueChange = { serviceIdDraft = it.filter { ch -> ch.isDigit() }.take(12) },
                placeholder = "e.g. 30 (GSMA blacklist check)",
                testTag = "profile_imei_org_service_input",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                onDone = { onSaveLookupKeys(apiKeyDraft, serviceIdDraft) }
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Stored encrypted on-device. Each check costs ≈ \$0.01–0.06, billed by IMEI.org to your account — the app always asks before spending. Get a key at imei.org (account + funded balance).",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                if (lookupKeys.hasBlacklistKey) {
                    InkButton(
                        text = "Clear key",
                        testTag = "profile_imei_org_clear_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = {
                            apiKeyDraft = ""
                            serviceIdDraft = ""
                            onClearLookupKeys()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                InkButton(
                    text = "Save key",
                    testTag = "profile_imei_org_save_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = { onSaveLookupKeys(apiKeyDraft, serviceIdDraft) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ProfileInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onDone: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val shape = RoundedCornerShape(radii.inner)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.buttonHeight)
            .clip(shape)
            .background(colors.well, shape)
            .controlOutline(shape)
            .padding(horizontal = spacing.gap, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = typography.body,
                    color = colors.muted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.signal),
                keyboardOptions = keyboardOptions,
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(spacing.xs))
            InkButton(
                text = "Clear",
                testTag = "${testTag}_clear",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.Close,
                contentDescription = "Clear field",
                hue = colors.surface,
                onClick = { onValueChange("") },
                modifier = Modifier.size(sizes.shapeTileSmall)
            )
        }
    }
}
