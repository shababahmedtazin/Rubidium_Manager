package com.shabab.rubidium.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.PowerModePrefs
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onOpenDesignLab: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenBatteryMonitorSettings: () -> Unit = {},
    onRequestPermissionRationale: ((String) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val powerModePrefs = remember(context) { PowerModePrefs.get(context.applicationContext) }
    val powerUserModeEnabled by powerModePrefs.powerUserModeEnabled.collectAsStateWithLifecycle(
        initialValue = false,
        minActiveState = Lifecycle.State.STARTED
    )
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes

    var searchQuery by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = uiState.showResetDialog || uiState.showResetTestsDialog) {
        if (uiState.showResetTestsDialog) {
            viewModel.requestResetTests(false)
        } else {
            viewModel.requestReset(false)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    InkLazyScaffold(
        title = stringResource(R.string.screen_settings),
        overline = "Palette, appearance, monitoring & permissions",
        plateHue = null,
        titleTestTag = "settings_title",
        includeDockClearance = false,
        verticalSpacing = spacing.sectionGap,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.signal,
                size = sizes.shapeTileSmall,
                contentDescription = "Navigate back",
                testTag = "settings_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        when (val state = uiState.preferencesState) {
            is ResourceState.Success -> {
                val prefs = state.data
                val trimmedQuery = searchQuery.trim()

                val showProfile = settingsMatches(
                    trimmedQuery,
                    "Profile",
                    "Your name",
                    "Device name",
                    "IMEI",
                    "System UI detection"
                )
                val showAppearance = settingsMatches(
                    trimmedQuery,
                    "Appearance",
                    "Palette",
                    "Theme pack",
                    "Specials by Developer",
                    "Theme Mode",
                    "Dark",
                    "Light",
                    "Plate style",
                    "Corner Roundness",
                    "Radius",
                    "Tactile Depth",
                    "Depth",
                    "Haptics",
                    "Tactile feedback",
                    "Reduce Motion",
                    "Reduced motion",
                    "120 Hz",
                    "120Hz",
                    "High Refresh Rate",
                    "Refresh rate",
                    "Smooth display",
                    "Density",
                    "Spacing"
                )
                val showLivingBackground = settingsMatches(
                    trimmedQuery,
                    "Living background",
                    "Ambient",
                    "Effect strength",
                    "Strength"
                )
                val showMonitoring = settingsMatches(
                    trimmedQuery,
                    "Monitoring",
                    "Sampling Interval",
                    "Rate",
                    "Temperature Unit",
                    "Celsius",
                    "Fahrenheit",
                    "Network Speed Unit",
                    "Speed"
                )
                val showBatteryMonitor = settingsMatches(
                    trimmedQuery,
                    "Battery monitor",
                    "Battery monitor notification",
                    "Status bar icon",
                    "Drain metrics"
                )
                val showPermissions = settingsMatches(
                    trimmedQuery,
                    "Permissions",
                    "Permissions Center",
                    *AppPermissionKind.entries.map { it.title }.toTypedArray(),
                    *AppPermissionKind.entries.map { it.description }.toTypedArray()
                )
                val showPowerUser = settingsMatches(
                    trimmedQuery,
                    "Power user mode",
                    "Power section",
                    "Developer options"
                )
                val showAbout = settingsMatches(
                    trimmedQuery,
                    "About",
                    "Build",
                    "Version",
                    "Rubidium",
                    "Developer options",
                    "Simulate availability",
                    "Onboarding",
                    "Design Lab",
                    "Reset test results",
                    "Restore Factory Defaults",
                    "Reset Preferences"
                )

                val anySectionVisible = showProfile || showAppearance || showLivingBackground ||
                    showMonitoring || showBatteryMonitor || showPermissions || showPowerUser || showAbout

                item(key = "settings_search") {
                    RubidiumSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search settings…",
                        inputTestTag = "settings_search_input",
                        clearTestTag = "settings_search_clear",
                        accentColor = colors.signal
                    )
                }

                if (showProfile) {
                    item(key = "settings_profile_section") {
                        ProfileSettingsSection(
                            prefs = prefs,
                            identity = uiState.deviceIdentity,
                            imeiData = uiState.imeiData,
                            onSaveUserName = viewModel::setUserName,
                            onSaveDeviceNameOverride = viewModel::setDeviceNameOverride,
                            onSaveSystemUiOverride = viewModel::setSystemUiOverride,
                            onSaveImeis = viewModel::saveImeis,
                            onClearImeis = viewModel::clearImeis
                        )
                    }
                }

                if (showAppearance) {
                    item(key = "settings_appearance_section") {
                        AppearanceSettingsSection(
                            prefs = prefs,
                            searchQuery = trimmedQuery,
                            onSelectPack = viewModel::setPack,
                            onSelectAppearanceMode = viewModel::setAppearanceMode,
                            onSelectPlateStyle = viewModel::setPlateStyle,
                            onRadiusScaleChange = viewModel::setRadiusScale,
                            onDepthScaleChange = viewModel::setDepthScale,
                            onHapticsChange = viewModel::setHapticsEnabled,
                            onReducedMotionChange = viewModel::setReducedMotion,
                            onHighRefreshRateChange = viewModel::setHighRefreshRate,
                            onSelectDensityMode = viewModel::setDensityMode
                        )
                    }
                }

                if (showLivingBackground) {
                    item(key = "settings_living_background_section") {
                        LivingBackgroundSettingsSection(
                            prefs = prefs,
                            searchQuery = trimmedQuery,
                            onSelectLivingBackground = viewModel::setLivingBackground,
                            onSelectLivingStrength = viewModel::setLivingStrength
                        )
                    }
                }

                if (showMonitoring) {
                    item(key = "settings_monitoring_section") {
                        MonitoringPreferencesCard(
                            prefs = prefs,
                            searchQuery = trimmedQuery,
                            onSelectRate = viewModel::setMonitoringRate,
                            onSelectTemperatureUnit = viewModel::setTemperatureUnit,
                            onSelectNetworkSpeedUnit = viewModel::setNetworkSpeedUnit
                        )
                    }
                }

                if (showBatteryMonitor) {
                    item(key = "settings_battery_monitor_section") {
                        BatteryMonitorSettingsSection(
                            searchQuery = trimmedQuery,
                            onOpenBatteryMonitorSettings = onOpenBatteryMonitorSettings
                        )
                    }
                }

                if (showPermissions) {
                    item(key = "settings_permissions_section") {
                        PermissionsCenterCard(
                            prefs = prefs,
                            searchQuery = trimmedQuery,
                            onTogglePermission = { kind, currentlyGranted ->
                                if (!currentlyGranted && onRequestPermissionRationale != null) {
                                    onRequestPermissionRationale(kind.name)
                                } else {
                                    viewModel.togglePermission(kind, currentlyGranted)
                                }
                            },
                            onGrantAll = {
                                if (onRequestPermissionRationale != null) {
                                    onRequestPermissionRationale("ALL")
                                } else {
                                    viewModel.grantAllPermissions()
                                }
                            }
                        )
                    }
                }

                if (showPowerUser) {
                    item(key = "settings_power_user_section") {
                        PowerUserModeSection(
                            enabled = powerUserModeEnabled,
                            searchQuery = trimmedQuery,
                            onToggle = { enabled ->
                                scope.launch {
                                    powerModePrefs.setPowerUserModeEnabled(enabled)
                                }
                            }
                        )
                    }
                }

                if (showAbout) {
                    item(key = "settings_about_section") {
                        AboutInstrumentCard(
                            onReplayOnboarding = onReplayOnboarding,
                            onOpenDesignLab = onOpenDesignLab,
                            searchQuery = trimmedQuery,
                            onRequestReset = { viewModel.requestReset(true) },
                            onRequestResetTests = { viewModel.requestResetTests(true) },
                            simulatedAvailability = prefs.simulatedAvailability,
                            onSelectSimulatedAvailability = viewModel::setSimulatedAvailability,
                            onShowToast = onShowSnackbar
                        )
                    }
                }

                if (!anySectionVisible) {
                    item(key = "settings_search_empty") {
                        EmptyState(
                            kind = EmptyStateKind.NO_RESULTS,
                            title = "No matching settings",
                            guidance = "No settings match \"$trimmedQuery\". Clear search to view all sections.",
                            buttonLabel = "Clear search",
                            buttonTestTag = "settings_search_empty_clear",
                            onButtonClick = { searchQuery = "" }
                        )
                    }
                }
            }
            else -> {
                item(key = "settings_state") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry
                    ) {}
                }
            }
        }
    }

    if (uiState.showResetDialog) {
        Dialog(
            title = "Reset Preferences?",
            message = "Restore Paper pack, Pack default plate style, System theme, 1.00x depth & corners, default density, and metric units.",
            confirmLabel = stringResource(R.string.action_reset),
            accentColor = colors.danger,
            onConfirm = viewModel::confirmReset,
            onDismiss = { viewModel.requestReset(false) }
        )
    }

    if (uiState.showResetTestsDialog) {
        Dialog(
            title = "Reset test results?",
            message = "Clear all saved pass, fail, and skip outcomes across every hardware test.",
            confirmLabel = stringResource(R.string.action_reset),
            accentColor = colors.danger,
            confirmTestTag = "settings_reset_tests_confirm_btn",
            dismissTestTag = "settings_reset_tests_dismiss_btn",
            onConfirm = viewModel::confirmResetTests,
            onDismiss = { viewModel.requestResetTests(false) }
        )
    }
}
