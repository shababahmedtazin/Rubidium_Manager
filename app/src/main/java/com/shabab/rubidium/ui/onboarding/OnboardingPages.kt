package com.shabab.rubidium.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.shabab.rubidium.data.PermissionRowState
import com.shabab.rubidium.data.buildPermissionRows
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.domain.normalizeUserName
import com.shabab.rubidium.domain.sanitizeUserNameInput
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.settings.PalettePickerGrid
import com.shabab.rubidium.ui.settings.permissionRowHue
import com.shabab.rubidium.ui.settings.permissionRowIcon
import com.shabab.rubidium.ui.settings.permissionRowShape

@Composable
fun WelcomeOnboardingPage(modifier: Modifier = Modifier) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = spacing.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "welcome_art") {
            Canvas(
                modifier = Modifier
                    .size(sizes.onboardingArtSize * 0.85f)
                    .testTag("onboarding_welcome_art")
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = size.minDimension * 0.44f

                drawRoundRect(
                    color = colors.filesHue,
                    topLeft = Offset(cx - r * 0.86f, cy - r * 0.56f),
                    size = Size(r * 1.04f, r * 0.72f),
                    cornerRadius = CornerRadius(r * 0.24f, r * 0.24f)
                )
                drawRoundRect(
                    color = colors.cleanHue,
                    topLeft = Offset(cx - r * 0.14f, cy - r * 0.78f),
                    size = Size(r * 0.98f, r * 0.80f),
                    cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
                )
                drawRoundRect(
                    color = colors.ink,
                    topLeft = Offset(cx - r * 0.64f, cy - r * 0.28f),
                    size = Size(r * 1.28f, r * 0.94f),
                    cornerRadius = CornerRadius(r * 0.28f, r * 0.28f)
                )
                drawRoundRect(
                    color = colors.surface,
                    topLeft = Offset(cx - r * 0.44f, cy + r * 0.04f),
                    size = Size(r * 0.64f, r * 0.12f),
                    cornerRadius = CornerRadius(r * 0.06f, r * 0.06f)
                )
                drawRoundRect(
                    color = colors.signal,
                    topLeft = Offset(cx - r * 0.44f, cy + r * 0.26f),
                    size = Size(r * 0.88f, r * 0.16f),
                    cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
                )
                drawCircle(
                    color = colors.signal,
                    radius = r * 0.13f,
                    center = Offset(cx + r * 0.40f, cy - r * 0.06f)
                )
            }
        }

        item(key = "welcome_subtitle") {
            Text(
                text = "See what your phone is doing, clear clutter cleanly, and inspect every sensor in plain sight.",
                style = typography.body,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
        }

        item(key = "welcome_feature_telemetry") {
            ListRow(
                title = "Live Telemetry & Clocks",
                subtitle = "Real-time CPU, RAM, thermals, and network",
                icon = Icons.Rounded.Speed,
                shape = RubidiumShape.SUNNY,
                hue = colors.hardwareHue,
                testTag = "onboarding_feature_telemetry",
                onClick = {}
            )
        }
        item(key = "welcome_feature_clean") {
            ListRow(
                title = "Files & Smart Clean",
                subtitle = "Browse folders, clear cache, and prune duplicates",
                icon = Icons.Rounded.CleaningServices,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.cleanHue,
                testTag = "onboarding_feature_clean",
                onClick = {}
            )
        }
        item(key = "welcome_feature_lab") {
            ListRow(
                title = "Hardware Lab",
                subtitle = "Battery health, live sensors, and display tests",
                icon = Icons.Rounded.Science,
                shape = RubidiumShape.PENTAGON,
                hue = colors.hardwareHue,
                testTag = "onboarding_feature_lab",
                onClick = {}
            )
        }
    }
}

@Composable
fun NameOnboardingPage(
    nameDraft: String,
    isActivePage: Boolean,
    onNameDraftChange: (String) -> Unit,
    onSubmitDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val focusRequester = remember { FocusRequester() }
    val trimmedCount = normalizeUserName(nameDraft).length

    LaunchedEffect(isActivePage) {
        if (isActivePage) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = spacing.pagePadding),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "name_title") {
            Text(
                text = "Hi, what should I call you?",
                style = typography.title,
                color = colors.ink,
                modifier = Modifier.testTag("onboarding_name_title")
            )
        }

        item(key = "name_input_box") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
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
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = colors.signalText,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (nameDraft.isEmpty()) {
                            Text(
                                text = "Your first name",
                                style = typography.body,
                                color = colors.muted
                            )
                        }
                        BasicTextField(
                            value = nameDraft,
                            onValueChange = { next ->
                                onNameDraftChange(sanitizeUserNameInput(next))
                            },
                            singleLine = true,
                            textStyle = typography.body.copy(color = colors.ink),
                            cursorBrush = SolidColor(colors.signal),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (trimmedCount > 0) {
                                        onSubmitDone()
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("onboarding_name_input")
                        )
                    }
                    if (nameDraft.isNotEmpty()) {
                        Spacer(Modifier.width(spacing.xs))
                        InkButton(
                            text = "Clear",
                            testTag = "onboarding_name_clear",
                            variant = InkButtonVariant.ICON,
                            icon = Icons.Rounded.Close,
                            contentDescription = "Clear name",
                            hue = colors.surface,
                            onClick = { onNameDraftChange("") },
                            modifier = Modifier.size(sizes.shapeTileSmall)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Stays on this device",
                        style = typography.label,
                        color = colors.muted,
                        modifier = Modifier.testTag("onboarding_name_helper")
                    )
                    Text(
                        text = "$trimmedCount/24",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionsOnboardingPage(
    preferences: InstrumentPreferences,
    rows: List<PermissionRowState> = emptyList(),
    onGrantRow: (PermissionRowState) -> Unit = {},
    onGrantAll: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    // W10.6 — the primer shows the same live rows as the Settings
    // center. Empty (previews) falls back to the stored flags.
    val liveRows = rows.ifEmpty {
        buildPermissionRows(
            specialGranted = { kind -> preferences.isPermissionGranted(kind) },
            runtimeGranted = { false },
            canInstallUnknownApps = false
        )
    }
    val grantedCount = liveRows.count { it.granted }
    val allGranted = liveRows.isNotEmpty() && grantedCount == liveRows.size

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = spacing.gap),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        item(key = "perm_intro") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Text(
                    text = "Turn on only what you need. Everything stays on your phone.",
                    style = typography.body,
                    color = colors.muted,
                    modifier = Modifier.weight(1f)
                )
                Chip(
                    label = if (allGranted) "All set" else "Grant all",
                    selected = allGranted,
                    testTag = "onboarding_grant_all_pill",
                    onClick = onGrantAll
                )
            }
        }

        items(liveRows, key = { it.id }) { row ->
            val granted = row.granted
            val hue = permissionRowHue(row)
            val icon = permissionRowIcon(row)

            ListRow(
                title = row.title,
                subtitle = row.description,
                icon = icon,
                shape = permissionRowShape(row),
                hue = hue,
                testTag = "onboarding_perm_card_${row.id}",
                onClick = { if (!granted) onGrantRow(row) },
                trailingContent = {
                    SignalDot(color = if (granted) colors.cleanHue else colors.warn)
                    Spacer(Modifier.width(spacing.sm))
                    Chip(
                        label = if (granted) "Granted" else row.grantLabel,
                        selected = granted,
                        testTag = "onboarding_perm_btn_${row.id}",
                        onClick = { if (!granted) onGrantRow(row) }
                    )
                }
            )
        }
    }
}

@Composable
fun PaletteOnboardingPage(
    preferences: InstrumentPreferences,
    onSelectPack: (String) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = spacing.gap),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "palette_intro") {
            Text(
                text = "Tap any finish to preview live contrast before you begin.",
                style = typography.body,
                color = colors.muted
            )
        }

        item(key = "palette_mode") {
            Segmented(
                options = AppearanceMode.entries.map { it to it.label },
                selected = preferences.appearanceMode,
                onSelect = onSelectAppearanceMode,
                testTagPrefix = "onboarding_mode"
            )
        }

        item(key = "palette_grid") {
            PalettePickerGrid(
                selectedPackId = preferences.packId,
                appearanceMode = preferences.appearanceMode,
                onSelectPack = onSelectPack,
                testTagPrefix = "onboarding_palette"
            )
        }
    }
}
