package com.shabab.rubidium.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.PermissionGrantAction
import com.shabab.rubidium.data.PermissionRowState
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.work.WorkDebug
import com.shabab.rubidium.data.real.work.WorkScheduler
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
    val permissionRows by viewModel.permissionRows.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // W10.6 — refresh the live permission rows every time the user
    // returns to Settings (e.g. from the system Settings screen):
    // a revoke/grant made outside the app must show at once.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshPermissions()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // W10.6 — runtime permissions are requested in-app; the result
    // re-reads the live status (the dialog may have been denied).
    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshPermissions() }

    // W10.6 — one Grant tap, routed by the row's action: runtime →
    // the system dialog, special access / install-apps → the exact
    // system screen (via the rationale explainer when one is wired).
    val handleGrantRow: (PermissionRowState) -> Unit = { row ->
        when (val action = row.grantAction) {
            is PermissionGrantAction.RuntimeRequest ->
                runtimeLauncher.launch(action.permissions.toTypedArray())
            is PermissionGrantAction.SpecialSettings -> {
                if (onRequestPermissionRationale != null) {
                    onRequestPermissionRationale(action.kind.name)
                } else {
                    viewModel.grantIntent(action)?.let { context.startActivity(it) }
                }
            }
            else -> viewModel.grantIntent(action)?.let { context.startActivity(it) }
        }
    }
    val handleGrantAll: () -> Unit = {
        val runtime = permissionRows
            .filter { !it.granted }
            .mapNotNull { (it.grantAction as? PermissionGrantAction.RuntimeRequest)?.permissions }
            .flatten()
        if (runtime.isNotEmpty()) runtimeLauncher.launch(runtime.toTypedArray())
        if (permissionRows.any { !it.granted && it.grantAction !is PermissionGrantAction.RuntimeRequest }) {
            onShowSnackbar("Special access still needs the system Settings screen — tap each row")
        }
        viewModel.refreshPermissions()
    }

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
                val showSpeedTestProvider = settingsMatches(
                    trimmedQuery,
                    "Speed test provider",
                    "NDT7",
                    "M-Lab",
                    "Cloudflare"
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
                            onClearImeis = viewModel::clearImeis,
                            lookupKeys = uiState.lookupKeys,
                            onSaveLookupKeys = viewModel::saveLookupKeys,
                            onClearLookupKeys = viewModel::clearLookupKeys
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

                if (showSpeedTestProvider) {
                    item(key = "settings_speed_test_provider_section") {
                        SpeedTestProviderSettingsSection(
                            prefs = prefs,
                            searchQuery = trimmedQuery,
                            onSelectProvider = viewModel::setSpeedTestProviderId,
                            onShowSnackbar = onShowSnackbar
                        )
                    }
                }

                if (showPermissions) {
                    item(key = "settings_permissions_section") {
                        PermissionsCenterCard(
                            prefs = prefs,
                            rows = permissionRows,
                            searchQuery = trimmedQuery,
                            onGrantRow = handleGrantRow,
                            onGrantAll = handleGrantAll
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
                            onDumpIdentity = viewModel::dumpIdentity,
                            // W11.1 — debug-only "Run `id`" in the Shizuku
                            // user service (Developer options, debug
                            // builds only); result shows under the button.
                            onRunShizukuId = viewModel::runShizukuId,
                            shizukuIdResult = viewModel.shizukuIdResult.collectAsStateWithLifecycle().value,
                            // W9.6 — "Run job now" enqueues a one-time run
                            // of the same worker (gates still apply); the
                            // result lands in logcat tag RubidiumWork.
                            onRunScheduledJob = { job ->
                                WorkScheduler.runNow(context.applicationContext, job)
                                onShowSnackbar("${job.label} queued — watch logcat tag RubidiumWork")
                            },
                            onSeedExpiredTrash = {
                                scope.launch {
                                    val seeded = WorkDebug.seedExpiredTrashItem(
                                        context.applicationContext
                                    )
                                    onShowSnackbar(
                                        if (seeded) {
                                            "Seeded an expired trash item (31 days old)"
                                        } else {
                                            "Could not seed an expired trash item"
                                        }
                                    )
                                }
                            },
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
