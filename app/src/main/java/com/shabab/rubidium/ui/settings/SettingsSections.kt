package com.shabab.rubidium.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import com.shabab.rubidium.data.PermissionRowState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.data.real.deviceart.DeviceArtCatalog
import com.shabab.rubidium.data.real.work.WorkScheduler
import com.shabab.rubidium.ui.design.RefreshRateController
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumCoinTile
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.previewThemePack
import java.util.Locale

internal fun settingsMatches(query: String, vararg terms: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return terms.any { it.contains(q, ignoreCase = true) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsSection(
    prefs: InstrumentPreferences,
    searchQuery: String,
    onSelectPack: (String) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectPlateStyle: (PlateStyle) -> Unit,
    onRadiusScaleChange: (Float) -> Unit,
    onDepthScaleChange: (Float) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
    onHighRefreshRateChange: (Boolean) -> Unit = {},
    onSelectDensityMode: (DensityMode) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val context = LocalContext.current

    val sectionAll = settingsMatches(searchQuery, "Appearance")
    val showPalette = sectionAll || settingsMatches(searchQuery, "Palette", "Theme pack", "Specials by Developer")
    val showThemeMode = sectionAll || settingsMatches(searchQuery, "Theme Mode", "Dark", "Light")
    val showPlateStyle = sectionAll || settingsMatches(searchQuery, "Plate style")
    val showRadius = sectionAll || settingsMatches(searchQuery, "Corner Roundness", "Radius")
    val showDepth = sectionAll || settingsMatches(searchQuery, "Tactile Depth", "Depth")
    val showHaptics = sectionAll || settingsMatches(searchQuery, "Haptics", "Tactile feedback")
    val showReducedMotion = sectionAll || settingsMatches(searchQuery, "Reduce Motion", "Reduced motion")
    val showHighRefreshRate = sectionAll || settingsMatches(
        searchQuery,
        "120 Hz",
        "120Hz",
        "High Refresh Rate",
        "Refresh rate",
        "Smooth display"
    )
    val showDensity = sectionAll || settingsMatches(searchQuery, "Density", "Spacing")

    val hasCardControls = showThemeMode || showPlateStyle || showRadius || showDepth ||
        showHaptics || showReducedMotion || showHighRefreshRate || showDensity
    if (!showPalette && !hasCardControls) return

    val specialActive = ThemePackIds.normalize(prefs.packId) in ThemePackIds.SPECIALS
    var showSpecials by rememberSaveable { mutableStateOf(specialActive) }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Appearance",
            actionLabel = "${ThemePackIds.displayName(prefs.packId)} · ${prefs.appearanceMode.label}",
            actionColor = colors.ink
        )

        if (showPalette) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
                PalettePickerGrid(
                    selectedPackId = prefs.packId,
                    appearanceMode = prefs.appearanceMode,
                    onSelectPack = onSelectPack,
                    testTagPrefix = "settings_palette"
                )
                InkButton(
                    text = if (showSpecials) "Hide Specials by Developer" else "More: Specials by Developer",
                    testTag = "settings_specials_toggle_btn",
                    variant = InkButtonVariant.TEXT,
                    onClick = { showSpecials = !showSpecials },
                    modifier = Modifier.fillMaxWidth()
                )
                AnimatedVisibility(visible = showSpecials) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Text(
                            text = "Handcrafted extras",
                            style = typography.label,
                            color = colors.muted
                        )
                        SpecialsByDeveloperRow(
                            selectedPackId = prefs.packId,
                            appearanceMode = prefs.appearanceMode,
                            plateStyle = prefs.plateStyle,
                            onSelectPack = onSelectPack,
                            testTagPrefix = "settings_special"
                        )
                    }
                }
            }
        }

        if (hasCardControls) {
            Panel(testTag = "settings_appearance_card") {
                val activePack = remember(prefs.packId, context) {
                    previewThemePack(packId = prefs.packId, context = context)
                }
                val activeVariant = remember(activePack, prefs.appearanceMode, colors.isDark) {
                    activePack.selectVariant(prefs.appearanceMode, colors.isDark)
                }

                var needsSpacer = false

                if (showThemeMode) {
                    Text(
                        text = "Theme Mode",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = AppearanceMode.entries.map { it to it.label },
                        selected = prefs.appearanceMode,
                        onSelect = onSelectAppearanceMode,
                        enabled = activePack.supportsAppearanceToggle,
                        testTagPrefix = "settings_mode"
                    )
                    if (!activePack.supportsAppearanceToggle) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "${activePack.name} uses a fixed ${if (activeVariant.isDark) "dark" else "light"} finish",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    needsSpacer = true
                }

                if (showPlateStyle) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    Text(
                        text = "Plate style",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = PlateStyle.entries.map { it to it.label },
                        selected = prefs.plateStyle,
                        onSelect = onSelectPlateStyle,
                        testTagPrefix = "settings_plate_style"
                    )
                    needsSpacer = true
                }

                if (showRadius) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Corner Roundness",
                            style = typography.body,
                            color = colors.ink
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", prefs.radiusScale),
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                    }
                    InkSlider(
                        value = prefs.radiusScale,
                        onValueChange = onRadiusScaleChange,
                        valueRange = 0.8f..1.2f,
                        steps = 8,
                        testTag = "settings_radius_slider"
                    )
                    needsSpacer = true
                }

                if (showDepth) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.md))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Tactile Depth",
                            style = typography.body,
                            color = colors.ink
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", prefs.depthScale),
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                    }
                    InkSlider(
                        value = prefs.depthScale,
                        onValueChange = onDepthScaleChange,
                        valueRange = 0.4f..1.6f,
                        steps = 12,
                        testTag = "settings_depth_slider"
                    )
                    needsSpacer = true
                }

                if (showHaptics) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Haptics",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Tactile feedback on buttons, sliders, and dock",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = prefs.hapticsEnabled,
                            testTag = "settings_haptics_toggle",
                            onColor = colors.signal,
                            contentDescription = "Toggle haptics",
                            onCheckedChange = onHapticsChange
                        )
                    }
                    needsSpacer = true
                }

                if (showReducedMotion) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reduce Motion",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Replace springs and morphs with instant transitions",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = prefs.reducedMotion,
                            testTag = "settings_reduced_motion_toggle",
                            onColor = colors.warn,
                            contentDescription = "Toggle reduce motion",
                            onCheckedChange = onReducedMotionChange
                        )
                    }
                    needsSpacer = true
                }

                if (showHighRefreshRate) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    val displayRefreshInfo = remember(context) {
                        RefreshRateController.queryDisplayRefreshInfo(context)
                    }
                    val maxHz = displayRefreshInfo.maxSupportedHz
                    val title = if (displayRefreshInfo.supportsHighRefresh) {
                        "High Refresh Rate ($maxHz Hz)"
                    } else {
                        "High Refresh Rate (120 Hz)"
                    }
                    val subtitle = if (displayRefreshInfo.supportsHighRefresh) {
                        "Force the display's peak $maxHz Hz refresh rate for smoother scrolling and motion"
                    } else {
                        "Request the display's highest supported refresh rate (display reports $maxHz Hz)"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = subtitle,
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = prefs.highRefreshRate,
                            testTag = "settings_high_refresh_toggle",
                            onColor = colors.signal,
                            contentDescription = "Toggle high refresh rate",
                            onCheckedChange = onHighRefreshRateChange
                        )
                    }
                    needsSpacer = true
                }

                if (showDensity) {
                    if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                    Text(
                        text = "Density",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = DensityMode.entries.map { it to it.label },
                        selected = prefs.densityMode,
                        onSelect = onSelectDensityMode,
                        testTagPrefix = "settings_density"
                    )
                }
            }
        }
    }
}

@Composable
fun LivingBackgroundSettingsSection(
    prefs: InstrumentPreferences,
    searchQuery: String,
    onSelectLivingBackground: (LivingBackgroundMode) -> Unit,
    onSelectLivingStrength: (LivingStrength) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val context = LocalContext.current

    val activePack = remember(prefs.packId, context) {
        previewThemePack(packId = prefs.packId, context = context)
    }
    val activeVariant = remember(activePack, prefs.appearanceMode, colors.isDark) {
        activePack.selectVariant(prefs.appearanceMode, colors.isDark)
    }
    val hasLivingLayer = activeVariant.ambient !is AmbientSpec.None

    val sectionAll = settingsMatches(searchQuery, "Living background")
    val showMode = sectionAll || settingsMatches(searchQuery, "Living background", "Ambient")
    val showStrength = sectionAll || settingsMatches(searchQuery, "Effect strength", "Strength")
    if (!showMode && !showStrength) return

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Living background",
            actionLabel = if (hasLivingLayer) prefs.livingBackground.label else "Static pack",
            actionColor = colors.ink
        )
        Panel(testTag = "settings_living_background_card") {
            if (!hasLivingLayer) {
                Text(
                    text = "${activePack.name} uses a static paper canvas. Switch to a living pack to activate ambient motion.",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.gap))
            }

            if (showMode) {
                Text(
                    text = "Living background",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = LivingBackgroundMode.entries.map { it to it.label },
                    selected = prefs.livingBackground,
                    onSelect = onSelectLivingBackground,
                    enabled = hasLivingLayer,
                    testTagPrefix = "settings_living_bg"
                )
            }

            if (showStrength) {
                if (showMode) Spacer(Modifier.height(spacing.gap))
                Text(
                    text = "Effect strength",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = LivingStrength.entries.map { it to it.label },
                    selected = prefs.livingStrength,
                    onSelect = onSelectLivingStrength,
                    enabled = hasLivingLayer && prefs.livingBackground != LivingBackgroundMode.OFF,
                    testTagPrefix = "settings_living_strength"
                )
            }
        }
    }
}

@Composable
fun MonitoringPreferencesCard(
    prefs: InstrumentPreferences,
    searchQuery: String = "",
    onSelectRate: (SamplingRate) -> Unit,
    onSelectTemperatureUnit: (TemperatureUnit) -> Unit,
    onSelectNetworkSpeedUnit: (NetworkSpeedUnit) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val sectionAll = settingsMatches(searchQuery, "Monitoring")
    val showRate = sectionAll || settingsMatches(searchQuery, "Sampling Interval", "Rate")
    val showTemp = sectionAll || settingsMatches(searchQuery, "Temperature Unit", "Celsius", "Fahrenheit")
    val showNet = sectionAll || settingsMatches(searchQuery, "Network Speed Unit", "Speed")
    if (!showRate && !showTemp && !showNet) return

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Monitoring",
            actionLabel = prefs.monitoringRate.label,
            actionColor = colors.ink
        )
        Panel(testTag = "settings_monitoring_card") {
            var needsSpacer = false
            if (showRate) {
                Text(
                    text = "Sampling Interval",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = SamplingRate.entries.map { it to it.label },
                    selected = prefs.monitoringRate,
                    onSelect = onSelectRate,
                    testTagPrefix = "settings_rate"
                )
                needsSpacer = true
            }

            if (showTemp) {
                if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                Text(
                    text = "Temperature Unit",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = TemperatureUnit.entries.map { it to it.label },
                    selected = prefs.temperatureUnit,
                    onSelect = onSelectTemperatureUnit,
                    testTagPrefix = "settings_temp_unit"
                )
                needsSpacer = true
            }

            if (showNet) {
                if (needsSpacer) Spacer(Modifier.height(spacing.gap))
                Text(
                    text = "Network Speed Unit",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = NetworkSpeedUnit.entries.map { it to it.label },
                    selected = prefs.networkSpeedUnit,
                    onSelect = onSelectNetworkSpeedUnit,
                    testTagPrefix = "settings_net_unit"
                )
            }
        }
    }
}

@Composable
fun BatteryMonitorSettingsSection(
    searchQuery: String,
    onOpenBatteryMonitorSettings: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    if (!settingsMatches(
            searchQuery,
            "Battery monitor",
            "Battery monitor notification",
            "Status bar icon",
            "Drain metrics"
        )
    ) {
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Battery monitor",
            actionLabel = "Configure",
            onActionClick = onOpenBatteryMonitorSettings,
            actionColor = colors.hardwareHue
        )
        Panel(
            contentPadding = spacing.xs,
            testTag = "settings_battery_monitor_card"
        ) {
            ListRow(
                title = "Battery monitor notification",
                subtitle = "Persistent status bar icon, drain metrics & update interval",
                icon = Icons.Rounded.BatteryChargingFull,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.hardwareHue,
                testTag = "settings_battery_monitor_row",
                onClick = onOpenBatteryMonitorSettings,
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open battery monitor settings",
                        tint = colors.muted
                    )
                }
            )
        }
    }
}

@Composable
fun SpeedTestProviderSettingsSection(
    prefs: InstrumentPreferences,
    searchQuery: String,
    onSelectProvider: (String) -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    if (!settingsMatches(
            searchQuery,
            "Speed test provider",
            "NDT7",
            "M-Lab",
            "Cloudflare"
        )
    ) {
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Speed test provider",
            actionLabel = if (prefs.speedTestProviderId == "cloudflare") "Cloudflare" else "M-Lab NDT7",
            actionColor = colors.ink
        )
        Panel(
            contentPadding = spacing.xs,
            testTag = "settings_speed_test_provider_card"
        ) {
            ListRow(
                title = "M-Lab NDT7",
                subtitle = "Default · Measurement Lab",
                icon = Icons.Rounded.QueryStats,
                shape = RubidiumShape.GEM,
                hue = colors.signal,
                selected = prefs.speedTestProviderId == "ndt7",
                testTag = "settings_speed_provider_ndt7",
                onClick = { onSelectProvider("ndt7") }
            )
            ListRow(
                title = "Cloudflare",
                subtitle = "Unavailable — needs a Cloudflare account token",
                icon = Icons.Rounded.QueryStats,
                shape = RubidiumShape.GEM,
                hue = colors.signal,
                selected = false,
                testTag = "settings_speed_provider_cloudflare",
                onClick = {
                    onShowSnackbar(
                        "Cloudflare needs a Cloudflare account token — see docs/speedtest-providers.md"
                    )
                }
            )
        }
    }
}

@Composable
fun PermissionsCenterCard(
    prefs: InstrumentPreferences,
    rows: List<PermissionRowState>,
    searchQuery: String = "",
    onGrantRow: (PermissionRowState) -> Unit,
    onGrantAll: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sectionAll = settingsMatches(searchQuery, "Permissions", "Permissions Center")
    val matchingRows = if (sectionAll) {
        rows
    } else {
        rows.filter { settingsMatches(searchQuery, it.title, it.description) }
    }
    if (matchingRows.isEmpty()) return

    // W10.6 — status comes from the live rows (PermissionManager),
    // never from the stored preference flags.
    val grantedCount = rows.count { it.granted }
    val allGranted = rows.isNotEmpty() && grantedCount == rows.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_permissions_card"),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        SectionHeader(
            title = "Permissions",
            actionLabel = if (allGranted) "All active" else "Grant all ($grantedCount/${rows.size})",
            onActionClick = if (!allGranted) onGrantAll else null,
            actionColor = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))

        matchingRows.forEach { row ->
            val granted = row.granted
            val hue = permissionRowHue(row)
            val icon = permissionRowIcon(row)

            ListRow(
                title = row.title,
                subtitle = row.description,
                icon = icon,
                shape = permissionRowShape(row),
                hue = hue,
                testTag = "settings_perm_${row.id}",
                onClick = { if (!granted) onGrantRow(row) },
                trailingContent = {
                    SignalDot(color = if (granted) colors.cleanHue else colors.warn)
                    Spacer(Modifier.width(spacing.sm))
                    Chip(
                        label = if (granted) "Granted" else row.grantLabel,
                        selected = granted,
                        testTag = "settings_perm_chip_${row.id}",
                        onClick = { if (!granted) onGrantRow(row) }
                    )
                }
            )
        }
    }
}

/** W10.6 — row visuals by id; the four special rows reuse the old kind mapping. */
// Called only from @Composable contexts (Settings rows, onboarding
// permission rows), so reading the composable RubidiumTheme getters
// here is legal.
@Composable
fun permissionRowHue(row: PermissionRowState): Color = when (row.id) {
    "special_usage_access" -> RubidiumTheme.colors.appsHue
    "special_all_files" -> RubidiumTheme.colors.filesHue
    "special_notifications" -> RubidiumTheme.colors.cleanHue
    "special_write_settings" -> RubidiumTheme.colors.hardwareHue
    "runtime_location" -> RubidiumTheme.colors.appsHue
    "runtime_nearby_wifi" -> RubidiumTheme.colors.filesHue
    "runtime_bluetooth" -> RubidiumTheme.colors.appsHue
    "runtime_phone_state" -> RubidiumTheme.colors.hardwareHue
    "runtime_camera" -> RubidiumTheme.colors.hardwareHue
    "runtime_microphone" -> RubidiumTheme.colors.hardwareHue
    "runtime_activity_recognition" -> RubidiumTheme.colors.cleanHue
    else -> RubidiumTheme.colors.appsHue
}

fun permissionRowShape(row: PermissionRowState): RubidiumShape = when (row.id) {
    "special_usage_access" -> RubidiumShape.FLOWER
    "special_all_files" -> RubidiumShape.CLOVER_4
    "special_notifications" -> RubidiumShape.COOKIE_9
    "special_write_settings" -> RubidiumShape.SUNNY
    "runtime_location" -> RubidiumShape.FLOWER
    "runtime_nearby_wifi" -> RubidiumShape.CLOVER_4
    "runtime_bluetooth" -> RubidiumShape.COOKIE_9
    "runtime_phone_state" -> RubidiumShape.SUNNY
    "runtime_camera" -> RubidiumShape.BURST
    "runtime_microphone" -> RubidiumShape.GEM
    "runtime_activity_recognition" -> RubidiumShape.PENTAGON
    else -> RubidiumShape.PILL
}

fun permissionRowIcon(row: PermissionRowState): ImageVector = when (row.id) {
    "special_usage_access" -> Icons.Rounded.QueryStats
    "special_all_files" -> Icons.Rounded.FolderOpen
    "special_notifications" -> Icons.Rounded.NotificationsActive
    "special_write_settings" -> Icons.Rounded.Tune
    "runtime_location" -> Icons.Rounded.LocationOn
    "runtime_nearby_wifi" -> Icons.Rounded.Wifi
    "runtime_bluetooth" -> Icons.Rounded.Bluetooth
    "runtime_phone_state" -> Icons.Rounded.PhoneAndroid
    "runtime_camera" -> Icons.Rounded.CameraAlt
    "runtime_microphone" -> Icons.Rounded.Mic
    "runtime_activity_recognition" -> Icons.Rounded.DirectionsWalk
    else -> Icons.Rounded.GetApp
}

@Composable
fun PowerUserModeSection(
    enabled: Boolean,
    searchQuery: String,
    onToggle: (Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    if (!settingsMatches(searchQuery, "Power user mode", "Power section", "Developer options")) return

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Power user mode",
            actionLabel = if (enabled) "On" else "Off",
            actionColor = colors.appsHue
        )
        Panel(
            contentPadding = spacing.cardPadding,
            testTag = "settings_power_user_card"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Power user mode",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "Show the Power section on Home even when Developer options are off",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                InkSwitch(
                    checked = enabled,
                    testTag = "settings_power_user_toggle",
                    onColor = colors.appsHue,
                    contentDescription = "Toggle Power user mode",
                    onCheckedChange = onToggle
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutInstrumentCard(
    onReplayOnboarding: () -> Unit,
    onOpenDesignLab: () -> Unit,
    searchQuery: String = "",
    onRequestReset: (() -> Unit)? = null,
    onRequestResetTests: (() -> Unit)? = null,
    simulatedAvailability: SimulatedAvailability = SimulatedAvailability.AVAILABLE,
    onSelectSimulatedAvailability: ((SimulatedAvailability) -> Unit)? = null,
    onDumpIdentity: (() -> Unit)? = null,
    onRunScheduledJob: ((WorkScheduler.ScheduledJob) -> Unit)? = null,
    onSeedExpiredTrash: (() -> Unit)? = null,
    // W11.1 — debug-only "Run `id`" (Shizuku user service); the row is
    // only rendered when BuildConfig.DEBUG (see below).
    onRunShizukuId: (() -> Unit)? = null,
    shizukuIdResult: String? = null,
    onShowToast: ((String) -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val context = LocalContext.current

    // W10.5 — device-art catalog for the Licenses block below.
    // Loaded unconditionally (one small JSON read); remember() must
    // not sit inside the showBuildInfo branch.
    val deviceArtEntries = remember(context) { DeviceArtCatalog.load(context) }

    val sectionAll = settingsMatches(searchQuery, "About")
    val showBuildInfo = sectionAll || settingsMatches(searchQuery, "Build", "Version", "Rubidium")
    val showDevOptions = sectionAll || settingsMatches(searchQuery, "Developer options", "Simulate availability", "Dump identity")
    val showOnboarding = sectionAll || settingsMatches(searchQuery, "Onboarding")
    val showDesignLab = sectionAll || settingsMatches(searchQuery, "Design Lab")
    val showResetTests = sectionAll || settingsMatches(searchQuery, "Reset test results")
    val showResetDefaults = sectionAll || settingsMatches(searchQuery, "Restore Factory Defaults", "Reset Preferences")

    if (!showBuildInfo && !showDevOptions && !showOnboarding && !showDesignLab && !showResetTests && !showResetDefaults) {
        return
    }

    var versionTapCount by rememberSaveable { mutableIntStateOf(0) }
    var devOptionsUnlocked by rememberSaveable {
        mutableStateOf(simulatedAvailability != SimulatedAvailability.AVAILABLE)
    }

    val handleVersionTap: () -> Unit = {
        if (devOptionsUnlocked) {
            onShowToast?.invoke("Developer options active")
        } else {
            val next = versionTapCount + 1
            versionTapCount = next
            if (next >= 7) {
                devOptionsUnlocked = true
                onShowToast?.invoke("Developer options unlocked")
            } else if (next >= 3) {
                val left = 7 - next
                onShowToast?.invoke("$left more tap${if (left == 1) "" else "s"} to unlock developer options")
            }
        }
        Unit
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "About",
            actionLabel = "v${BuildConfig.VERSION_NAME}",
            onActionClick = handleVersionTap,
            actionColor = colors.ink
        )
        Panel(testTag = "settings_about_card") {
            if (showBuildInfo) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = sizes.minTouchTarget)
                        .clip(RoundedCornerShape(radii.chip))
                        .inkPressable(
                            testTag = "settings_about_build_row",
                            role = Role.Button,
                            onClick = handleVersionTap
                        )
                        .padding(vertical = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RubidiumCoinTile(testTag = "rubidium_coin_tile")
                    Spacer(Modifier.width(spacing.gap))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rubidium · Build ${BuildConfig.VERSION_CODE}",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "${BuildConfig.APPLICATION_ID} · Ink & Signal",
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // W10.3 — Licenses & data sources (Osmocom TAC
                // database attribution, CC-BY-SA 3.0).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.sm)
                        .testTag("settings_about_licenses"),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Licenses & data sources",
                        style = typography.label,
                        color = colors.muted
                    )
                    Text(
                        text = "TAC model data: Osmocom TAC Database, CC-BY-SA 3.0 (c) Harald Welte 2016 — tacdb.osmocom.org — 22,524 entries, downloaded 6 Dec 2026. Model lookups run on-device against this file; only the 8-digit TAC is ever used as a lookup key, and no online TAC provider is enabled.",
                        style = typography.label,
                        color = colors.muted
                    )
                    // W10.5 — device-art attributions from devices.json.
                    // Entries with no image yet say so plainly; nothing
                    // here claims a bundled image that does not exist.
                    for (entry in deviceArtEntries) {
                        Text(
                            text = buildString {
                                append("Device art: ${entry.marketingName.ifBlank { entry.models.joinToString(", ") }}")
                                if (entry.models.isNotEmpty()) append(" (${entry.models.joinToString(", ")})")
                                append(if (entry.hasAnyArt()) " — bundled image" else " — no image bundled yet")
                                if (entry.source.isNotBlank()) append("; source: ${entry.source}")
                                if (entry.license.isNotBlank()) append("; license: ${entry.license}")
                                if (entry.attribution.isNotBlank()) append("; ${entry.attribution}")
                                append(if (entry.verified) "; verified" else "; not verified")
                            },
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            AnimatedVisibility(visible = devOptionsUnlocked && onSelectSimulatedAvailability != null && showDevOptions) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.gap)
                        .testTag("settings_dev_options"),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SectionHeader(
                        title = "Developer options",
                        actionLabel = simulatedAvailability.label,
                        actionColor = colors.hardwareHue
                    )
                    Text(
                        text = "Simulate availability (Hardware Lab)",
                        style = typography.label,
                        color = colors.muted
                    )
                    if (onSelectSimulatedAvailability != null) {
                        Segmented(
                            options = SimulatedAvailability.entries.map { it to it.label },
                            selected = simulatedAvailability,
                            onSelect = onSelectSimulatedAvailability,
                            testTagPrefix = "settings_sim_avail"
                        )
                    }
                    // W2.4 — "Dump identity" debug action. Writes
                    // identity-dump.json (no IMEI/serial) to the app
                    // files dir; pull with adb run-as. Kept by default.
                    if (onDumpIdentity != null) {
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Dump identity",
                            testTag = "settings_dump_identity_btn",
                            variant = InkButtonVariant.QUIET,
                            hue = colors.hardwareHue,
                            onClick = onDumpIdentity,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Writes identity-dump.json (no IMEI/serial) to the app files dir — pull with adb run-as",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    // W11.1 — debug-only "Run `id`" in the Shizuku
                    // user service (W11.1 acceptance check 3). Debug
                    // builds only; release builds never see the row.
                    if (onRunShizukuId != null && BuildConfig.DEBUG) {
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Run `id` (Shizuku)",
                            testTag = "settings_run_shizuku_id_btn",
                            variant = InkButtonVariant.QUIET,
                            hue = colors.hardwareHue,
                            onClick = onRunShizukuId,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = shizukuIdResult
                                ?: "Runs `id` in the Shizuku user service — expect uid=2000(shell) or 0(root). Debug builds only.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    // W9.6 — "Run job now" for each scheduled job, plus
                    // the expired-trash seeder the purge check needs.
                    // Each run logs its last run + result to logcat tag
                    // RubidiumWork.
                    if (onRunScheduledJob != null) {
                        Spacer(Modifier.height(spacing.gap))
                        SectionHeader(
                            title = "Scheduled jobs",
                            actionLabel = "WorkManager",
                            actionColor = colors.hardwareHue
                        )
                        Text(
                            text = "Each run logs its result to logcat tag RubidiumWork.",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.sm))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            for (job in WorkScheduler.ScheduledJob.entries) {
                                InkButton(
                                    text = "Run ${job.label}",
                                    testTag = "settings_run_job_${job.uniqueName}_btn",
                                    variant = InkButtonVariant.QUIET,
                                    hue = colors.hardwareHue,
                                    onClick = { onRunScheduledJob(job) }
                                )
                            }
                            if (onSeedExpiredTrash != null) {
                                InkButton(
                                    text = "Seed expired trash item",
                                    testTag = "settings_seed_expired_trash_btn",
                                    variant = InkButtonVariant.QUIET,
                                    hue = colors.hardwareHue,
                                    onClick = onSeedExpiredTrash
                                )
                            }
                        }
                        Text(
                            text = "Seed writes a trash item deleted 31 days ago, so the next trash-purge run has something to remove.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            if (showOnboarding || showDesignLab) {
                if (showBuildInfo || (devOptionsUnlocked && showDevOptions)) {
                    Spacer(Modifier.height(spacing.gap))
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    if (showOnboarding) {
                        InkButton(
                            text = "Onboarding",
                            testTag = "settings_replay_onboarding_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.AutoAwesome,
                            onClick = onReplayOnboarding,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showDesignLab) {
                        InkButton(
                            text = "Design Lab",
                            testTag = "settings_design_lab_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.Palette,
                            onClick = onOpenDesignLab,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (onRequestResetTests != null && showResetTests) {
                Spacer(Modifier.height(spacing.sm))
                InkButton(
                    text = "Reset test results",
                    testTag = "settings_reset_tests_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.hardwareHue,
                    onClick = onRequestResetTests,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (onRequestReset != null && showResetDefaults) {
                Spacer(Modifier.height(spacing.sm))
                InkButton(
                    text = "Restore Factory Defaults",
                    testTag = "settings_reset_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.danger,
                    onClick = onRequestReset,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun permissionHue(kind: AppPermissionKind): Color {
    val colors = RubidiumTheme.colors
    return when (kind) {
        AppPermissionKind.USAGE_ACCESS -> colors.appsHue
        AppPermissionKind.ALL_FILES -> colors.filesHue
        AppPermissionKind.NOTIFICATIONS -> colors.cleanHue
        AppPermissionKind.WRITE_SETTINGS -> colors.hardwareHue
    }
}

fun permissionShape(kind: AppPermissionKind): RubidiumShape = when (kind) {
    AppPermissionKind.USAGE_ACCESS -> RubidiumShape.FLOWER
    AppPermissionKind.ALL_FILES -> RubidiumShape.CLOVER_4
    AppPermissionKind.NOTIFICATIONS -> RubidiumShape.COOKIE_9
    AppPermissionKind.WRITE_SETTINGS -> RubidiumShape.SUNNY
}

fun permissionIcon(kind: AppPermissionKind): ImageVector = when (kind) {
    AppPermissionKind.USAGE_ACCESS -> Icons.Rounded.QueryStats
    AppPermissionKind.ALL_FILES -> Icons.Rounded.FolderOpen
    AppPermissionKind.NOTIFICATIONS -> Icons.Rounded.NotificationsActive
    AppPermissionKind.WRITE_SETTINGS -> Icons.Rounded.Tune
}
