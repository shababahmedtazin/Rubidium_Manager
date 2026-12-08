package com.shabab.rubidium

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.shabab.rubidium.data.di.RubidiumContainer
import com.shabab.rubidium.data.real.work.WorkScheduler
import com.shabab.rubidium.data.service.MonitorNotification
import com.shabab.rubidium.data.model.AppDetailTab
import com.shabab.rubidium.data.model.BrowserFilterMode
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.samplingRateToLab
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.nav.AltimeterRoute
import com.shabab.rubidium.nav.AppAnalyzerRoute
import com.shabab.rubidium.nav.AppDetailRoute
import com.shabab.rubidium.nav.AppsRoute
import com.shabab.rubidium.nav.BackupRoute
import com.shabab.rubidium.nav.BatteryAlarmsRoute
import com.shabab.rubidium.nav.BatteryHealthRoute
import com.shabab.rubidium.nav.BatteryHistoryRoute
import com.shabab.rubidium.nav.BatteryLogRoute
import com.shabab.rubidium.nav.BatteryMonitorSettingsRoute
import com.shabab.rubidium.nav.BatteryRoute
import com.shabab.rubidium.nav.BatteryStatsRoute
import com.shabab.rubidium.nav.BubbleLevelRoute
import com.shabab.rubidium.nav.ChargerTesterRoute
import com.shabab.rubidium.nav.CleanRoute
import com.shabab.rubidium.nav.CompassRoute
import com.shabab.rubidium.nav.ConditionReportRoute
import com.shabab.rubidium.nav.CpuMonitorRoute
import com.shabab.rubidium.nav.CpuTimeInStateRoute
import com.shabab.rubidium.nav.DataUsageRoute
import com.shabab.rubidium.nav.DebloaterRoute
import com.shabab.rubidium.nav.DesignLabRoute
import com.shabab.rubidium.nav.DeviceInfoRoute
import com.shabab.rubidium.nav.DisplayRoute
import com.shabab.rubidium.nav.DisplayToolsRoute
import com.shabab.rubidium.nav.DumpsysRoute
import com.shabab.rubidium.nav.DuplicatesRoute
import com.shabab.rubidium.nav.TrashRoute
import com.shabab.rubidium.nav.FileBrowserRoute
import com.shabab.rubidium.nav.FilesRoute
import com.shabab.rubidium.nav.FreezerRoute
import com.shabab.rubidium.nav.LabModuleRoute
import com.shabab.rubidium.nav.LabRoute
import com.shabab.rubidium.nav.LogcatRoute
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.nav.LuxMeterRoute
import com.shabab.rubidium.nav.MagnetDetectorRoute
import com.shabab.rubidium.nav.NowRoute
import com.shabab.rubidium.nav.OnboardingRoute
import com.shabab.rubidium.nav.PerfRoute
import com.shabab.rubidium.nav.PermissionManagerRoute
import com.shabab.rubidium.nav.PermissionRationaleRoute
import com.shabab.rubidium.nav.PingSpeedTestRoute
import com.shabab.rubidium.nav.ReportRoute
import com.shabab.rubidium.nav.ScreenshotsRoute
import com.shabab.rubidium.nav.SensorDetailRoute
import com.shabab.rubidium.nav.SensorsRoute
import com.shabab.rubidium.nav.SettingsRoute
import com.shabab.rubidium.nav.SideloadAuditRoute
import com.shabab.rubidium.nav.SoundMeterRoute
import com.shabab.rubidium.nav.SpecCheckRoute
import com.shabab.rubidium.nav.SpecialAccessAuditRoute
import com.shabab.rubidium.nav.SystemPropsRoute
import com.shabab.rubidium.nav.HiddenCodesRoute
import com.shabab.rubidium.nav.CertificatesNetworkRoute
import com.shabab.rubidium.nav.ApkInspectorRoute
import com.shabab.rubidium.nav.TestsRoute
import com.shabab.rubidium.nav.ToolPlaceholderRoute
import com.shabab.rubidium.nav.ToolsRoute
import com.shabab.rubidium.nav.UsageRoute
import com.shabab.rubidium.nav.UsedCheckRoute
import com.shabab.rubidium.nav.WaterEjectRoute
import com.shabab.rubidium.nav.WaterTestRoute
import com.shabab.rubidium.nav.WifiAnalyzerRoute
import com.shabab.rubidium.ui.apps.AppAnalyzerScreen
import com.shabab.rubidium.ui.apps.AppDetailScreen
import com.shabab.rubidium.ui.apps.AppsScreen
import com.shabab.rubidium.ui.apps.AppsViewModel
import com.shabab.rubidium.ui.apps.BackupRestoreScreen
import com.shabab.rubidium.ui.apps.BackupViewModel
import com.shabab.rubidium.ui.apps.LocalAnimatedVisibilityScope
import com.shabab.rubidium.ui.apps.LocalSharedTransitionScope
import com.shabab.rubidium.ui.apps.UsageInsightsScreen
import com.shabab.rubidium.ui.apps.UsageViewModel
import com.shabab.rubidium.ui.clean.CleanScreen
import com.shabab.rubidium.ui.clean.CleanViewModel
import com.shabab.rubidium.ui.design.ApplyHighRefreshRateEffect
import com.shabab.rubidium.ui.design.DesignLabScreen
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientHost
import com.shabab.rubidium.ui.design.ambient.LocalAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.ambient.rememberAtomicMetalEnvironment
import com.shabab.rubidium.ui.design.components.FloatingDockBar
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.components.LocalOverlayCapsuleState
import com.shabab.rubidium.ui.design.components.LocalRubidiumBottomClearance
import com.shabab.rubidium.ui.design.components.OverlayCapsuleState
import com.shabab.rubidium.ui.design.components.SearchOrbPaletteSheet
import com.shabab.rubidium.ui.design.components.SectionActionsSheet
import com.shabab.rubidium.ui.design.components.Toast
import com.shabab.rubidium.ui.design.modifiers.LocalToolAnimatedVisibilityScope
import com.shabab.rubidium.ui.design.modifiers.LocalToolSharedTransitionScope
import com.shabab.rubidium.ui.files.DuplicateFinderScreen
import com.shabab.rubidium.ui.files.DuplicatesViewModel
import com.shabab.rubidium.ui.files.TrashScreen
import com.shabab.rubidium.ui.files.TrashViewModel
import com.shabab.rubidium.ui.files.FileBrowserScreen
import com.shabab.rubidium.ui.files.FilesScreen
import com.shabab.rubidium.ui.files.FilesViewModel
import com.shabab.rubidium.ui.lab.BatteryScreen
import com.shabab.rubidium.ui.lab.BatteryViewModel
import com.shabab.rubidium.ui.lab.tests.HardwareTestsScreen
import com.shabab.rubidium.ui.lab.tests.HardwareTestsViewModel
import com.shabab.rubidium.ui.lab.CpuMonitorScreen
import com.shabab.rubidium.ui.lab.CpuMonitorViewModel
import com.shabab.rubidium.ui.lab.CpuTimeInStateScreen
import com.shabab.rubidium.ui.lab.CpuTimeInStateViewModel
import com.shabab.rubidium.ui.lab.DeviceInfoScreen
import com.shabab.rubidium.ui.lab.DeviceInfoViewModel
import com.shabab.rubidium.ui.lab.DisplayScreen
import com.shabab.rubidium.ui.lab.DisplayViewModel
import com.shabab.rubidium.ui.lab.LabHubScreen
import com.shabab.rubidium.ui.lab.LabHubViewModel
import com.shabab.rubidium.ui.lab.LabModuleScreen
import com.shabab.rubidium.ui.lab.LabModuleViewModel
import com.shabab.rubidium.ui.lab.ReportBuilderScreen
import com.shabab.rubidium.ui.lab.ReportBuilderViewModel
import com.shabab.rubidium.data.power.LogcatRepository
import com.shabab.rubidium.ui.now.NowScreen
import com.shabab.rubidium.ui.now.NowViewModel
import com.shabab.rubidium.ui.onboarding.OnboardingScreen
import com.shabab.rubidium.ui.perf.PerfScreen
import com.shabab.rubidium.ui.perf.PerfTab
import com.shabab.rubidium.ui.perf.PerfViewModel
import com.shabab.rubidium.ui.power.DebloaterScreen
import com.shabab.rubidium.ui.power.DebloaterViewModel
import com.shabab.rubidium.ui.power.DumpsysScreen
import com.shabab.rubidium.ui.power.DumpsysViewModel
import com.shabab.rubidium.ui.power.FreezerScreen
import com.shabab.rubidium.ui.power.FreezerViewModel
import com.shabab.rubidium.ui.power.LogcatScreen
import com.shabab.rubidium.ui.power.LogcatViewModel
import com.shabab.rubidium.ui.power.PermissionManagerScreen
import com.shabab.rubidium.ui.power.PermissionManagerViewModel
import com.shabab.rubidium.ui.screenshots.ScreenshotsScreen
import com.shabab.rubidium.ui.screenshots.ScreenshotsViewModel
import com.shabab.rubidium.ui.settings.PermissionExplanationScreen
import com.shabab.rubidium.ui.settings.SettingsScreen
import com.shabab.rubidium.ui.settings.SettingsViewModel
import com.shabab.rubidium.ui.tools.ToolPlaceholderScreen
import com.shabab.rubidium.ui.tools.ToolsScreen
import com.shabab.rubidium.ui.tools.ToolsViewModel
import com.shabab.rubidium.ui.usedcheck.UsedCheckScreen
import com.shabab.rubidium.ui.usedcheck.UsedCheckViewModel
import com.shabab.rubidium.ui.usedphone.BatteryAlarmsScreen
import com.shabab.rubidium.ui.usedphone.BatteryAlarmsViewModel
import com.shabab.rubidium.ui.usedphone.BatteryHealthScreen
import com.shabab.rubidium.ui.usedphone.BatteryHealthViewModel
import com.shabab.rubidium.ui.usedphone.BatteryHistoryScreen
import com.shabab.rubidium.ui.usedphone.BatteryHistoryViewModel
import com.shabab.rubidium.ui.usedphone.BatteryLogScreen
import com.shabab.rubidium.ui.usedphone.BatteryLogViewModel
import com.shabab.rubidium.ui.usedphone.BatteryMonitorSettingsScreen
import com.shabab.rubidium.ui.usedphone.BatteryMonitorSettingsViewModel
import com.shabab.rubidium.ui.usedphone.BatteryStatsScreen
import com.shabab.rubidium.ui.usedphone.ConditionReportScreen
import com.shabab.rubidium.ui.usedphone.ConditionReportViewModel
import com.shabab.rubidium.ui.usedphone.DataUsageScreen
import com.shabab.rubidium.ui.usedphone.DataUsageViewModel
import com.shabab.rubidium.ui.usedphone.SpecCheckScreen
import com.shabab.rubidium.ui.usedphone.SpecCheckViewModel
import com.shabab.rubidium.ui.utility.AltimeterScreen
import com.shabab.rubidium.ui.utility.BubbleLevelScreen
import com.shabab.rubidium.ui.utility.ChargerTesterScreen
import com.shabab.rubidium.ui.utility.ChargerTesterViewModel
import com.shabab.rubidium.ui.utility.CompassScreen
import com.shabab.rubidium.ui.utility.LuxMeterScreen
import com.shabab.rubidium.ui.utility.MagnetDetectorScreen
import com.shabab.rubidium.ui.utility.PingSpeedTestScreen
import com.shabab.rubidium.ui.utility.PingSpeedTestViewModel
import com.shabab.rubidium.ui.utility.SideloadAuditScreen
import com.shabab.rubidium.ui.utility.SoundMeterScreen
import com.shabab.rubidium.ui.utility.SpecialAccessAuditScreen
import com.shabab.rubidium.ui.utility.SystemPropsScreen
import com.shabab.rubidium.ui.utility.HiddenCodesScreen
import com.shabab.rubidium.ui.utility.CertificatesNetworkScreen
import com.shabab.rubidium.ui.utility.ApkInspectorScreen
import com.shabab.rubidium.ui.utility.WaterEjectScreen
import com.shabab.rubidium.ui.utility.WaterTestScreen
import com.shabab.rubidium.ui.utility.WifiAnalyzerScreen
import com.shabab.rubidium.ui.utility.WifiAnalyzerViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

@Composable
fun RubidiumApp(initialRoute: String? = null) {
    val context = LocalContext.current
    val container = remember(context) { RubidiumContainer(context.applicationContext) }
    val loadedPreferences by container.preferencesRepository.preferences.collectAsStateWithLifecycle(
        initialValue = null
    )
    val preferences = loadedPreferences ?: return

    ApplyHighRefreshRateEffect(enabled = preferences.highRefreshRate)

    Formatters.useFahrenheit = (preferences.temperatureUnit == TemperatureUnit.FAHRENHEIT)
    Formatters.useMbps = (preferences.networkSpeedUnit == NetworkSpeedUnit.MBPS)
    SideEffect {
        Formatters.useFahrenheit = (preferences.temperatureUnit == TemperatureUnit.FAHRENHEIT)
        Formatters.useMbps = (preferences.networkSpeedUnit == NetworkSpeedUnit.MBPS)
    }

    RubidiumTheme(
        packId = preferences.packId,
        appearanceMode = preferences.appearanceMode,
        plateStyle = preferences.plateStyle,
        densityMode = preferences.densityMode,
        depthScale = preferences.depthScale,
        radiusScale = preferences.radiusScale,
        userReducedMotion = preferences.reducedMotion,
        hapticsEnabled = preferences.hapticsEnabled
    ) {
        RubidiumShell(
            container = container,
            preferences = preferences,
            initialRoute = initialRoute
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun RubidiumShell(
    container: RubidiumContainer,
    preferences: InstrumentPreferences,
    initialRoute: String? = null
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // The view-model factories and permission flows below use this
    // Activity context (RubidiumApp's own `context` val is out of
    // scope here — this is a separate composable).
    val context = LocalContext.current

    // W9.2 — notification deep-link: navigate once, on top of the normal
    // start destination, so Back returns to the app's home instead of
    // exiting. Unknown routes are ignored.
    LaunchedEffect(initialRoute) {
        if (initialRoute == MonitorNotification.ROUTE_BATTERY_STATS &&
            navController.currentDestination?.hasRoute<BatteryStatsRoute>() != true
        ) {
            navController.navigate(BatteryStatsRoute)
        }
        // W9.4 — data-plan alert notification opens the Data usage screen.
        if (initialRoute == MonitorNotification.ROUTE_DATA_USAGE &&
            navController.currentDestination?.hasRoute<DataUsageRoute>() != true
        ) {
            navController.navigate(DataUsageRoute)
        }
    }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects

    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        SideEffect {
            window?.let {
                val controller = WindowCompat.getInsetsController(it, view)
                controller.isAppearanceLightStatusBars = colors.statusBarIconsDark
                controller.isAppearanceLightNavigationBars = !colors.isDark
            }
        }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var longPressedSection by remember { mutableStateOf<RubidiumSection?>(null) }
    var showSearchOrbSheet by remember { mutableStateOf(false) }
    var recentPaletteSearches by remember { mutableStateOf(listOf("Clean", "Duplicates", "Thermal")) }
    var hideDockForSelection by remember { mutableStateOf(false) }
    val capsuleState = remember { OverlayCapsuleState() }
    val dockScrollToTopEvents = remember { MutableSharedFlow<RubidiumSection>(extraBufferCapacity = 4) }
    var dockMeasuredHeightDp by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val sizes = RubidiumTheme.sizes

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -12f) {
                    chromeVisible = false
                } else if (available.y > 12f) {
                    chromeVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val isTopLevelTab = when {
        backStackEntry?.destination?.hasRoute<NowRoute>() == true -> true
        backStackEntry?.destination?.hasRoute<ToolsRoute>() == true -> true
        backStackEntry?.destination?.hasRoute<FilesRoute>() == true -> true
        backStackEntry?.destination?.hasRoute<AppsRoute>() == true -> true
        else -> false
    }

    val activeSection = when {
        backStackEntry?.destination?.hasRoute<ToolsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<CleanRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DuplicatesRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<ScreenshotsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<PerfRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DeviceInfoRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SensorsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SensorDetailRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DisplayRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DisplayToolsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<LabRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<LabModuleRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<CpuMonitorRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<CpuTimeInStateRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<ReportRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SpecCheckRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryLogRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryStatsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryMonitorSettingsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryAlarmsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryHistoryRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BatteryHealthRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DataUsageRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<ConditionReportRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<UsedCheckRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<TestsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<ChargerTesterRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SoundMeterRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<CompassRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<BubbleLevelRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<LuxMeterRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<MagnetDetectorRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<AltimeterRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<WifiAnalyzerRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<PingSpeedTestRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SpecialAccessAuditRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SideloadAuditRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<SystemPropsRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<HiddenCodesRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<CertificatesNetworkRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<ApkInspectorRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<WaterTestRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<WaterEjectRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<FreezerRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DebloaterRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<PermissionManagerRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<LogcatRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<DumpsysRoute>() == true -> RubidiumSection.TOOLS
        backStackEntry?.destination?.hasRoute<FilesRoute>() == true -> RubidiumSection.FILES
        backStackEntry?.destination?.hasRoute<FileBrowserRoute>() == true -> RubidiumSection.FILES
        backStackEntry?.destination?.hasRoute<TrashRoute>() == true -> RubidiumSection.FILES
        backStackEntry?.destination?.hasRoute<AppsRoute>() == true -> RubidiumSection.APPS
        backStackEntry?.destination?.hasRoute<AppDetailRoute>() == true -> RubidiumSection.APPS
        backStackEntry?.destination?.hasRoute<AppAnalyzerRoute>() == true -> RubidiumSection.APPS
        backStackEntry?.destination?.hasRoute<UsageRoute>() == true -> RubidiumSection.APPS
        backStackEntry?.destination?.hasRoute<BackupRoute>() == true -> RubidiumSection.APPS
        else -> RubidiumSection.NOW
    }

    fun routeFor(section: RubidiumSection): Any = when (section) {
        RubidiumSection.NOW -> NowRoute
        RubidiumSection.TOOLS -> ToolsRoute
        RubidiumSection.FILES -> FilesRoute
        RubidiumSection.APPS -> AppsRoute
    }

    val navigateToSection: (RubidiumSection) -> Unit = remember(navController) {
        { target ->
            chromeVisible = true
            navController.navigate(routeFor(target)) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val settingsVm: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            preferencesRepository = container.preferencesRepository,
            deviceIdentityRepository = container.deviceIdentityRepository,
            imeiStore = container.imeiStore,
            imeiLookupKeysStore = container.imeiLookupKeysStore,
            testRepository = container.testRepository,
            permissionManager = container.permissionManager,
            usedCheckRepository = container.usedCheckRepository,
            // W11.1 — debug-only "Run `id`" (Shizuku user service).
            privilegedShell = container.privilegedShell
        )
    )
    val permissionRows by settingsVm.permissionRows.collectAsStateWithLifecycle()

    // W10.6 — the rationale screen's "Allow all" requests every runtime
    // permission in one dialog; the result re-reads the live status.
    val rationaleRuntimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { settingsVm.refreshPermissions() }
    val filesVm: FilesViewModel = viewModel(
        factory = FilesViewModel.Factory(container.fileRepository)
    )
    val cleanVm: CleanViewModel = viewModel(
        factory = CleanViewModel.Factory(
            container.cleanRepository,
            // W9.6: toggling auto-clean or changing its frequency
            // re-asserts the scheduled work (off cancels it).
            onAutoCleanChanged = {
                scope.launch {
                    WorkScheduler.ensureAutoClean(context.applicationContext)
                }
            }
        )
    )
    val appsVm: AppsViewModel = viewModel(
        factory = AppsViewModel.Factory(container.appRepository)
    )

    val navigateToSmartScan: () -> Unit = {
        chromeVisible = true
        navController.navigate(
            CleanRoute(autoStartScan = true, scanNonce = System.currentTimeMillis())
        ) {
            launchSingleTop = true
        }
    }

    val appContext = LocalContext.current.applicationContext
    remember(appContext) { ToolRegistry.attachContext(appContext) }

    val navigateTool: (String) -> Unit = { toolId ->
        chromeVisible = true
        val normalizedToolId = ToolRegistry.normalizeId(toolId)
        if (ToolRegistry.byId(normalizedToolId) != null) {
            ToolRegistry.recordOpen(normalizedToolId)
            scope.launch {
                container.preferencesRepository.recordRecentTool(normalizedToolId)
            }
        }
        when (toolId) {
            "now" -> navigateToSection(RubidiumSection.NOW)
            "tools" -> navigateToSection(RubidiumSection.TOOLS)
            "files" -> navigateToSection(RubidiumSection.FILES)
            "file_browser_downloads" -> {
                filesVm.prepareBrowser(BrowserFilterMode.DOWNLOADS, "dir_dl")
                navController.navigate(FileBrowserRoute)
            }
            "apps" -> navigateToSection(RubidiumSection.APPS)
            "clean" -> navController.navigate(CleanRoute())
            "clean_scan" -> navigateToSmartScan()
            "perf" -> navController.navigate(PerfRoute(PerfTab.CPU.name))
            "ram" -> navController.navigate(PerfRoute(PerfTab.RAM.name))
            "processes" -> navController.navigate(PerfRoute(PerfTab.PROCESSES.name))
            "lab" -> navController.navigate(LabRoute)
            "tests" -> navController.navigate(TestsRoute)
            "report" -> navController.navigate(ReportRoute())
            "thermal" -> navController.navigate(LabModuleRoute("thermal"))
            "duplicates" -> navController.navigate(DuplicatesRoute)
            "screenshots" -> navController.navigate(ScreenshotsRoute)
            "usage" -> navController.navigate(UsageRoute)
            "backup" -> navController.navigate(BackupRoute())
            "device_info" -> navController.navigate(DeviceInfoRoute)
            "battery" -> navController.navigate(BatteryRoute)
            "sensors" -> navController.navigate(SensorsRoute)
            "display" -> navController.navigate(DisplayRoute)
            "spec_check" -> navController.navigate(SpecCheckRoute)
            "battery_log" -> navController.navigate(BatteryLogRoute)
            "battery-stats", "battery_stats" -> navController.navigate(BatteryStatsRoute)
            "battery-monitor-settings", "battery_monitor_settings" -> navController.navigate(BatteryMonitorSettingsRoute)
            "battery-alarms", "battery_alarms" -> navController.navigate(BatteryAlarmsRoute)
            "battery-history", "battery_history" -> navController.navigate(BatteryHistoryRoute)
            "battery-health", "battery_health" -> navController.navigate(BatteryHealthRoute)
            "data-usage", "data_usage" -> navController.navigate(DataUsageRoute)
            "condition_report" -> navController.navigate(ConditionReportRoute)
            "used-check", "used_check" -> navController.navigate(UsedCheckRoute(autoResume = false))
            "used-check-resume" -> navController.navigate(UsedCheckRoute(autoResume = true))
            "charger_tester" -> navController.navigate(ChargerTesterRoute)
            "sound_meter" -> navController.navigate(SoundMeterRoute)
            "compass" -> navController.navigate(CompassRoute)
            "bubble_level" -> navController.navigate(BubbleLevelRoute)
            "lux_meter" -> navController.navigate(LuxMeterRoute)
            "magnet_detector" -> navController.navigate(MagnetDetectorRoute)
            "altimeter" -> navController.navigate(AltimeterRoute)
            "wifi_analyzer" -> navController.navigate(WifiAnalyzerRoute)
            "ping_speed_test" -> navController.navigate(PingSpeedTestRoute)
            "special_access_audit" -> navController.navigate(SpecialAccessAuditRoute)
            "sideload_audit" -> navController.navigate(SideloadAuditRoute)
            "system_props" -> navController.navigate(SystemPropsRoute)
            "hidden_codes" -> navController.navigate(HiddenCodesRoute)
            "certs_network" -> navController.navigate(CertificatesNetworkRoute)
            "apk_inspector" -> navController.navigate(ApkInspectorRoute())
            "water-test", "water_test" -> navController.navigate(WaterTestRoute)
            "water-eject", "water_eject" -> navController.navigate(WaterEjectRoute)
            "freezer" -> navController.navigate(FreezerRoute)
            "debloater" -> navController.navigate(DebloaterRoute)
            "permission_manager" -> navController.navigate(PermissionManagerRoute)
            "logcat" -> navController.navigate(LogcatRoute)
            "dumpsys" -> navController.navigate(DumpsysRoute)
            // Diagnose "Test one part" tiles: open the tests screen with
            // the group's queue already running (see TestsRoute deep links).
            "tests_group_screen" -> navController.navigate(TestsRoute(initialGroup = TestGroup.SCREEN.name))
            "tests_group_sound" -> navController.navigate(TestsRoute(initialGroup = TestGroup.SOUND_AND_FEEL.name))
            "tests_group_connections" -> navController.navigate(TestsRoute(initialGroup = TestGroup.CONNECTIONS.name))
            "tests_group_controls" -> navController.navigate(TestsRoute(initialGroup = TestGroup.CONTROLS.name))
            "tests_camera" -> navController.navigate(
                TestsRoute(initialTestIds = HardwareTestCatalog.CAMERA_TEST_IDS.joinToString(","))
            )
            // Used-check tiles: land directly on the wizard step / verdict.
            "used_check_imei" -> navController.navigate(UsedCheckRoute(startStepId = "imei_locks"))
            "used_check_battery" -> navController.navigate(UsedCheckRoute(startStepId = "battery"))
            "used_check_verdict" -> navController.navigate(UsedCheckRoute(startAtVerdict = true))
            "settings" -> navController.navigate(SettingsRoute)
            "design_lab" -> navController.navigate(DesignLabRoute)
            else -> navController.navigate(ToolPlaceholderRoute(toolId))
        }
    }

    var activeMessageJob by remember { mutableStateOf<Job?>(null) }
    val showMessage: (String) -> Unit = remember(scope, snackbarHostState) {
        { message ->
            activeMessageJob?.cancel()
            activeMessageJob = scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = message,
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    val showUndoSnackbar: (String, String, () -> Unit) -> Unit = { message, actionLabel, onAction ->
        activeMessageJob?.cancel()
        activeMessageJob = scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            showTimedUndoSnackbar(
                hostState = snackbarHostState,
                message = message,
                actionLabel = actionLabel,
                timeoutMs = UNDO_TIMEOUT_MS,
                onAction = onAction
            )
        }
    }

    // ViewModels hoisted above NavHost for shared access across routes

    val reducedMotion = motion.isReducedMotion

    val metalEnvironment = rememberAtomicMetalEnvironment()
    val dockBottomClearance = if (isTopLevelTab) {
        maxOf(dockMeasuredHeightDp, spacing.dockHeight + spacing.dockMargin)
    } else {
        0.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
    ) {
        AmbientHost(
            spec = RubidiumTheme.ambient,
            livingBackgroundMode = preferences.livingBackground,
            livingStrength = preferences.livingStrength,
            reducedMotion = motion.isReducedMotion,
            metalEnvironment = metalEnvironment,
            modifier = Modifier.fillMaxSize()
        )

        CompositionLocalProvider(
            LocalAtomicMetalEnvironment provides metalEnvironment,
            LocalOverlayCapsuleState provides capsuleState,
            LocalRubidiumBottomClearance provides dockBottomClearance,
            LocalDockScrollToTopEvents provides dockScrollToTopEvents
        ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                val targetToastBottomOffset = (
                    if (isTopLevelTab && chromeVisible && !hideDockForSelection) {
                        maxOf(dockMeasuredHeightDp, spacing.dockHeight + spacing.dockMargin)
                    } else {
                        0.dp
                    }
                ) + (
                    if (capsuleState.activeContent != null) {
                        maxOf(capsuleState.heightDp, spacing.dockHeight) + spacing.gap
                    } else {
                        0.dp
                    }
                ) + spacing.gap
                val toastBottomOffset by animateDpAsState(
                    targetValue = targetToastBottomOffset,
                    animationSpec = if (motion.isReducedMotion) snap() else motion.expressiveSpring(),
                    label = "toast_bottom_offset"
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .zIndex(4f)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = toastBottomOffset)
                ) { data ->
                    Toast(
                        data = data,
                        accentColor = colors.hueFor(activeSection)
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .nestedScroll(nestedScrollConnection)
            ) {
            val initialRoute: Any = remember {
                if (preferences.onboardingCompleted) NowRoute else OnboardingRoute
            }
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = initialRoute,
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        val fromIdx = sectionIndex(initialState.destination)
                        val toIdx = sectionIndex(targetState.destination)
                        if (fromIdx >= 0 && toIdx >= 0) {
                            val dir = if (toIdx >= fromIdx) 1 else -1
                            slideInHorizontally(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion)) { (it * 0.28f * dir).toInt() } +
                                fadeIn(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                        } else {
                            scaleIn(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion), initialScale = 0.92f) +
                                fadeIn(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                        }
                    },
                    exitTransition = {
                        val fromIdx = sectionIndex(initialState.destination)
                        val toIdx = sectionIndex(targetState.destination)
                        if (fromIdx >= 0 && toIdx >= 0) {
                            val dir = if (toIdx >= fromIdx) -1 else 1
                            slideOutHorizontally(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion)) { (it * 0.18f * dir).toInt() } +
                                fadeOut(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                        } else {
                            scaleOut(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion), targetScale = 1.04f) +
                                fadeOut(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                        }
                    },
                    popEnterTransition = {
                        scaleIn(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion), initialScale = 1.04f) +
                            fadeIn(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                    },
                    popExitTransition = {
                        scaleOut(com.shabab.rubidium.ui.design.Motion.defaultTween(reducedMotion), targetScale = 0.92f) +
                            fadeOut(com.shabab.rubidium.ui.design.Motion.fastTween(reducedMotion))
                    }
                ) {
                    composable<OnboardingRoute> {
                        OnboardingScreen(
                            preferences = preferences,
                            onSelectPack = settingsVm::setPack,
                            onSelectAppearanceMode = settingsVm::setAppearanceMode,
                            onSaveUserName = settingsVm::setUserName,
                            onRequestPermissionRationale = { targetKind ->
                                navController.navigate(PermissionRationaleRoute(targetKind = targetKind, returnTo = "onboarding"))
                            },
                            // W10.6 — the primer shows the live rows and
                            // never requests anything on its own.
                            permissionRows = permissionRows,
                            onRefreshPermissions = settingsVm::refreshPermissions,
                            grantIntent = settingsVm::grantIntent,
                            onFinish = {
                                settingsVm.setOnboardingCompleted(true)
                                if (!navController.popBackStack()) {
                                    navController.navigate(NowRoute) {
                                        popUpTo(OnboardingRoute) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            }
                        )
                    }
                    composable<NowRoute> {
                        val nowVm: NowViewModel = viewModel(
                            factory = NowViewModel.Factory(
                                systemRepository = container.systemRepository,
                                cleanRepository = container.cleanRepository,
                                fileRepository = container.fileRepository,
                                screenshotRepository = container.screenshotRepository,
                                preferencesRepository = container.preferencesRepository,
                                deviceIdentityRepository = container.deviceIdentityRepository,
                                imeiStore = container.imeiStore,
                                usedCheckRepository = container.usedCheckRepository,
                                utilityRepository = container.utilityRepository,
                                suggestionInputsProvider = container.suggestionInputsProvider
                            )
                        )
                        LaunchedEffect(preferences.monitoringRate) {
                            nowVm.setSamplingRate(preferences.monitoringRate)
                        }
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            NowScreen(
                                viewModel = nowVm,
                                topBarCollapsed = !chromeVisible,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenDesignLab = { navController.navigate(DesignLabRoute) },
                                onOpenAllTools = { navigateToSection(RubidiumSection.TOOLS) },
                                onNavigateTool = navigateTool,
                                onShowSnackbar = showMessage,
                                hardwareRepository = container.hardwareRepository,
                                fileRepository = container.fileRepository,
                                systemRepository = container.systemRepository,
                                resumeRepository = container.resumeRepository
                            )
                        }
                    }
                    composable<ToolsRoute> {
                        val toolsVm: ToolsViewModel = viewModel(
                            factory = ToolsViewModel.Factory(
                                systemRepository = container.systemRepository,
                                cleanRepository = container.cleanRepository,
                                fileRepository = container.fileRepository,
                                screenshotRepository = container.screenshotRepository,
                                appRepository = container.appRepository,
                                hardwareRepository = container.hardwareRepository,
                                labRepository = container.labRepository,
                                usedCheckRepository = container.usedCheckRepository,
                                preferencesRepository = container.preferencesRepository,
                                utilityRepository = container.utilityRepository
                            )
                        )
                        LaunchedEffect(preferences.monitoringRate) {
                            toolsVm.setSamplingRate(preferences.monitoringRate)
                        }
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ToolsScreen(
                                viewModel = toolsVm,
                                topBarCollapsed = !chromeVisible,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onNavigateTool = navigateTool,
                                resumeRepository = container.resumeRepository
                            )
                        }
                    }
                    composable<FilesRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            FilesScreen(
                                viewModel = filesVm,
                                topBarCollapsed = !chromeVisible,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenBrowser = { mode, folderId ->
                                    filesVm.prepareBrowser(mode, folderId)
                                    navController.navigate(FileBrowserRoute)
                                },
                                onOpenDuplicates = { navController.navigate(DuplicatesRoute) },
                                onOpenTrash = { navController.navigate(TrashRoute) }
                            )
                        }
                    }
                    composable<FileBrowserRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            FileBrowserScreen(
                                viewModel = filesVm,
                                onBack = { navController.popBackStack() },
                                onSelectionModeChanged = { selecting ->
                                    hideDockForSelection = selecting
                                },
                                // W8.1 — real all-files state
                                // (Environment.isExternalStorageManager()),
                                // not the DataStore simulation toggle.
                                hasAllFilesAccess = container.permissionManager.isSpecialAccessGranted(
                                    AppPermissionKind.ALL_FILES
                                ),
                                onRequestAllFilesPermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.ALL_FILES.name,
                                            returnTo = "browser"
                                        )
                                    )
                                },
                                // W8.2 — an APK tapped in the browser opens
                                // the W7.7 inspector with that file.
                                onOpenApkInspector = { apkPath ->
                                    navController.navigate(ApkInspectorRoute(apkPath = apkPath))
                                },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<DuplicatesRoute> {
                        val dupVm: DuplicatesViewModel = viewModel(
                            factory = DuplicatesViewModel.Factory(
                                container.fileRepository,
                                container.duplicateRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            DuplicateFinderScreen(
                                viewModel = dupVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<TrashRoute> {
                        val trashVm: TrashViewModel = viewModel(
                            factory = TrashViewModel.Factory(container.fileRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            TrashScreen(
                                viewModel = trashVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<CleanRoute> { entry ->
                        val route = entry.toRoute<CleanRoute>()
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            CleanScreen(
                                viewModel = cleanVm,
                                autoStartScan = route.autoStartScan,
                                scanNonce = route.scanNonce,
                                topBarCollapsed = !chromeVisible,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenDuplicates = { navController.navigate(DuplicatesRoute) },
                                onNavigateTool = navigateTool,
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar,
                                onBack = { navController.popBackStack() },
                                hasNotificationsPermission = preferences.permNotifications,
                                onRequestNotificationsPermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.NOTIFICATIONS.name,
                                            returnTo = "clean"
                                        )
                                    )
                                }
                            )
                        }
                    }
                    composable<ScreenshotsRoute> {
                        val ssVm: ScreenshotsViewModel = viewModel(
                            factory = ScreenshotsViewModel.Factory(container.screenshotRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ScreenshotsScreen(
                                viewModel = ssVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<AppsRoute> {
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalAnimatedVisibilityScope provides this,
                            LocalToolSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalToolAnimatedVisibilityScope provides this
                        ) {
                            AppsScreen(
                                viewModel = appsVm,
                                topBarCollapsed = !chromeVisible,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenAppDetail = { pkg ->
                                    appsVm.openDetailFor(AppDetailTab.OVERVIEW)
                                    navController.navigate(AppDetailRoute(pkg))
                                },
                                onOpenAppAnalyzer = { navController.navigate(AppAnalyzerRoute) },
                                onOpenUsageInsights = { navController.navigate(UsageRoute) },
                                onOpenBackupRestore = { preselected ->
                                    navController.navigate(BackupRoute(preselected))
                                },
                                onSelectionModeChanged = { selecting ->
                                    hideDockForSelection = selecting
                                },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar,
                                // W7.1 — usage-access banner grant flow.
                                onRequestUsagePermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.USAGE_ACCESS.name,
                                            returnTo = "apps"
                                        )
                                    )
                                }
                            )
                        }
                    }
                    composable<AppDetailRoute> { entry ->
                        val route = entry.toRoute<AppDetailRoute>()
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalAnimatedVisibilityScope provides this,
                            LocalToolSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalToolAnimatedVisibilityScope provides this
                        ) {
                            AppDetailScreen(
                                packageName = route.packageName,
                                viewModel = appsVm,
                                onBack = { navController.popBackStack() },
                                onOpenBackupWithPackage = { pkg ->
                                    navController.navigate(BackupRoute(listOf(pkg)))
                                },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar,
                                // W7.3 — usage-access grant flow for the Battery/Data tabs.
                                onRequestUsagePermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.USAGE_ACCESS.name,
                                            returnTo = "apps"
                                        )
                                    )
                                }
                            )
                        }
                    }
                    composable<UsageRoute> {
                        val usageVm: UsageViewModel = viewModel(
                            factory = UsageViewModel.Factory(container.appRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            UsageInsightsScreen(
                                viewModel = usageVm,
                                onBack = { navController.popBackStack() },
                                onOpenAppDetail = { pkg, tab ->
                                    appsVm.openDetailFor(tab)
                                    navController.navigate(AppDetailRoute(pkg))
                                },
                                onRequestUsagePermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.USAGE_ACCESS.name,
                                            returnTo = "usage"
                                        )
                                    )
                                },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<BackupRoute> { entry ->
                        val route = entry.toRoute<BackupRoute>()
                        val backupVm: BackupViewModel = viewModel(
                            key = "backup_${route.preselectedPackages.joinToString(",")}",
                            factory = BackupViewModel.Factory(container.appRepository, route.preselectedPackages)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BackupRestoreScreen(
                                viewModel = backupVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<AppAnalyzerRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            AppAnalyzerScreen(
                                viewModel = appsVm,
                                onBack = { navController.popBackStack() },
                                onOpenAppDetail = { pkg ->
                                    appsVm.openDetailFor(AppDetailTab.OVERVIEW)
                                    navController.navigate(AppDetailRoute(pkg))
                                }
                            )
                        }
                    }
                    composable<DeviceInfoRoute> {
                        val moduleVm: LabModuleViewModel = viewModel(
                            key = "lab_mod_os_build",
                            factory = LabModuleViewModel.Factory("os_build", container.labRepository, initialRate = samplingRateToLab(preferences.monitoringRate))
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LabModuleScreen(
                                viewModel = moduleVm,
                                fallbackTitle = "System",
                                onBack = { navController.popBackStack() },
                                onOpenReportBuilder = {
                                    navController.navigate(
                                        ReportRoute(
                                            preselectedModules = listOf(
                                                "device_id",
                                                "os_build",
                                                "soc",
                                                "memory",
                                                "storage"
                                            )
                                        )
                                    )
                                },
                                onShowSnackbar = showMessage,
                                onOpenModule = { id -> navController.navigate(LabModuleRoute(id)) }
                            )
                        }
                    }
                    composable<BatteryRoute> {
                        val batteryVm: BatteryViewModel = viewModel(
                            factory = BatteryViewModel.Factory(
                                repo = container.hardwareRepository,
                                preferencesRepository = container.preferencesRepository,
                                healthRepository = container.batteryHealthRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryScreen(
                                viewModel = batteryVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                hasNotificationsPermission = preferences.permNotifications,
                                onRequestNotificationsPermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.NOTIFICATIONS.name,
                                            returnTo = "battery"
                                        )
                                    )
                                },
                                onOpenReportBuilder = {
                                    navController.navigate(ReportRoute(listOf("soc", "thermal")))
                                },
                                onOpenBatteryLog = {
                                    navController.navigate(BatteryLogRoute)
                                }
                            )
                        }
                    }
                    composable<SensorsRoute> {
                        val moduleVm: LabModuleViewModel = viewModel(
                            key = "lab_mod_sensors",
                            factory = LabModuleViewModel.Factory("sensors", container.labRepository, initialRate = samplingRateToLab(preferences.monitoringRate))
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LabModuleScreen(
                                viewModel = moduleVm,
                                fallbackTitle = "Sensors",
                                onBack = { navController.popBackStack() },
                                onOpenReportBuilder = { id ->
                                    navController.navigate(ReportRoute(listOf(id)))
                                },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<SensorDetailRoute> { entry ->
                        val route = entry.toRoute<SensorDetailRoute>()
                        val moduleVm: LabModuleViewModel = viewModel(
                            key = "lab_mod_sensors_detail_${route.sensorId}",
                            factory = LabModuleViewModel.Factory("sensors", container.labRepository, initialRate = samplingRateToLab(preferences.monitoringRate))
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LabModuleScreen(
                                viewModel = moduleVm,
                                fallbackTitle = "Sensors",
                                onBack = { navController.popBackStack() },
                                onOpenReportBuilder = { id ->
                                    navController.navigate(ReportRoute(listOf(id)))
                                },
                                onShowSnackbar = showMessage,
                                initialSensorId = route.sensorId
                            )
                        }
                    }
                    composable<DisplayRoute> {
                        val moduleVm: LabModuleViewModel = viewModel(
                            key = "lab_mod_display",
                            factory = LabModuleViewModel.Factory("display", container.labRepository, initialRate = samplingRateToLab(preferences.monitoringRate))
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LabModuleScreen(
                                viewModel = moduleVm,
                                fallbackTitle = "Display",
                                onBack = { navController.popBackStack() },
                                onOpenReportBuilder = { id ->
                                    navController.navigate(ReportRoute(listOf(id)))
                                },
                                onShowSnackbar = showMessage,
                                onOpenDisplayTests = {
                                    navController.navigate(DisplayToolsRoute("TESTS"))
                                },
                                onOpenCalibration = {
                                    navController.navigate(DisplayToolsRoute("CALIBRATION"))
                                }
                            )
                        }
                    }
                    composable<DisplayToolsRoute> { entry ->
                        val route = entry.toRoute<DisplayToolsRoute>()
                        val displayVm: DisplayViewModel = viewModel(
                            factory = DisplayViewModel.Factory(container.hardwareRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            DisplayScreen(
                                viewModel = displayVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                hasWriteSettingsPermission = preferences.permWriteSettings,
                                onRequestWriteSettingsPermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.WRITE_SETTINGS.name,
                                            returnTo = "display"
                                        )
                                    )
                                },
                                initialSection = route.section
                            )
                        }
                    }
                    composable<PerfRoute> { entry ->
                        val route = entry.toRoute<PerfRoute>()
                        val initialTab = PerfTab.entries.firstOrNull { it.name == route.initialTab } ?: PerfTab.CPU
                        if (initialTab == PerfTab.THERMAL) {
                            val moduleVm: LabModuleViewModel = viewModel(
                                key = "lab_mod_thermal",
                                factory = LabModuleViewModel.Factory("thermal", container.labRepository, initialRate = samplingRateToLab(preferences.monitoringRate))
                            )
                            ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                                LabModuleScreen(
                                    viewModel = moduleVm,
                                    fallbackTitle = "Thermal",
                                    onBack = { navController.popBackStack() },
                                    onOpenReportBuilder = { id ->
                                        navController.navigate(ReportRoute(listOf(id)))
                                    },
                                    onShowSnackbar = showMessage,
                                    onOpenModule = { id -> navController.navigate(LabModuleRoute(id)) },
                                    onOpenCpuMonitor = { navController.navigate(CpuMonitorRoute) },
                                    onOpenCpuTimeInState = { navController.navigate(CpuTimeInStateRoute) }
                                )
                            }
                        } else {
                            val perfVm: PerfViewModel = viewModel(
                                key = "perf_${initialTab.name}",
                                factory = PerfViewModel.Factory(container.systemRepository, initialTab)
                            )
                            LaunchedEffect(preferences.monitoringRate) {
                                perfVm.setSamplingRate(preferences.monitoringRate)
                            }
                            ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                                PerfScreen(
                                    viewModel = perfVm,
                                    onBack = { navController.popBackStack() },
                                    onShowSnackbar = showMessage
                                )
                            }
                        }
                    }
                    composable<LabRoute> {
                        val hubVm: LabHubViewModel = viewModel(
                            factory = LabHubViewModel.Factory(container.labRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LabHubScreen(
                                viewModel = hubVm,
                                onBack = { navController.popBackStack() },
                                onOpenModule = { moduleId ->
                                    if (moduleId == "tests") {
                                        navController.navigate(TestsRoute)
                                    } else {
                                        navController.navigate(LabModuleRoute(moduleId))
                                    }
                                },
                                onOpenReportBuilder = { preselected ->
                                    navController.navigate(ReportRoute(preselected))
                                },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<TestsRoute> { entry ->
                        val route = entry.toRoute<TestsRoute>()
                        val testsVm: HardwareTestsViewModel = viewModel(
                            factory = HardwareTestsViewModel.Factory(
                                labRepository = container.labRepository,
                                testRepository = container.testRepository
                            )
                        )
                        // Deep links from the Diagnose "Test one part" tiles:
                        // start the group's queue (or the explicit test list)
                        // as soon as the screen opens.
                        LaunchedEffect(route.initialGroup, route.initialTestIds) {
                            if (route.initialTestIds.isNotBlank()) {
                                testsVm.startTestQueue(
                                    route.initialTestIds.split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                )
                            } else if (route.initialGroup.isNotBlank()) {
                                runCatching { TestGroup.valueOf(route.initialGroup) }
                                    .getOrNull()?.let { testsVm.startGroupQueue(it) }
                            }
                        }
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            HardwareTestsScreen(
                                viewModel = testsVm,
                                onBack = { navController.popBackStack() },
                                onOpenReportBuilder = { id ->
                                    navController.navigate(ReportRoute(listOf(id)))
                                },
                                onShowSnackbar = showMessage,
                                onOpenUsedPhoneTool = { toolId ->
                                    when (toolId) {
                                        "used-check" -> navController.navigate(UsedCheckRoute(autoResume = false))
                                        "spec_check" -> navController.navigate(SpecCheckRoute)
                                        "battery_log" -> navController.navigate(BatteryLogRoute)
                                        "data-usage" -> navController.navigate(DataUsageRoute)
                                        "condition_report" -> navController.navigate(ConditionReportRoute)
                                    }
                                },
                                onOpenConditionReport = {
                                    navController.navigate(ConditionReportRoute)
                                }
                            )
                        }
                    }
                    composable<LabModuleRoute> { entry ->
                        val route = entry.toRoute<LabModuleRoute>()
                        if (route.moduleId == "tests") {
                            val testsVm: HardwareTestsViewModel = viewModel(
                                factory = HardwareTestsViewModel.Factory(
                                    labRepository = container.labRepository,
                                    testRepository = container.testRepository
                                )
                            )
                            ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                                HardwareTestsScreen(
                                    viewModel = testsVm,
                                    onBack = { navController.popBackStack() },
                                    onOpenReportBuilder = { id ->
                                        navController.navigate(ReportRoute(listOf(id)))
                                    },
                                    onShowSnackbar = showMessage,
                                    onOpenUsedPhoneTool = { toolId ->
                                        when (toolId) {
                                            "used-check" -> navController.navigate(UsedCheckRoute(autoResume = false))
                                            "spec_check" -> navController.navigate(SpecCheckRoute)
                                            "battery_log" -> navController.navigate(BatteryLogRoute)
                                            "data-usage" -> navController.navigate(DataUsageRoute)
                                            "condition_report" -> navController.navigate(ConditionReportRoute)
                                        }
                                    },
                                    onOpenConditionReport = {
                                        navController.navigate(ConditionReportRoute)
                                    }
                                )
                            }
                        } else {
                            val moduleVm: LabModuleViewModel = viewModel(
                                key = "lab_mod_${route.moduleId}",
                                factory = LabModuleViewModel.Factory(
                                    moduleId = route.moduleId,
                                    labRepository = container.labRepository,
                                    imeiStore = container.imeiStore,
                                    initialRate = samplingRateToLab(preferences.monitoringRate)
                                )
                            )
                            ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                                LabModuleScreen(
                                    viewModel = moduleVm,
                                    fallbackTitle = "Hardware Module",
                                    onBack = { navController.popBackStack() },
                                    onOpenReportBuilder = { id ->
                                        navController.navigate(ReportRoute(listOf(id)))
                                    },
                                    onShowSnackbar = showMessage,
                                    onOpenModule = { id ->
                                        if (id == "tests") {
                                            navController.navigate(TestsRoute)
                                        } else {
                                            navController.navigate(LabModuleRoute(id))
                                        }
                                    },
                                    onOpenCpuMonitor = { navController.navigate(CpuMonitorRoute) },
                                    onOpenCpuTimeInState = { navController.navigate(CpuTimeInStateRoute) },
                                    onOpenDisplayTests = {
                                        navController.navigate(DisplayToolsRoute("TESTS"))
                                    },
                                    onOpenCalibration = {
                                        navController.navigate(DisplayToolsRoute("CALIBRATION"))
                                    }
                                )
                            }
                        }
                    }
                    composable<CpuMonitorRoute> {
                        val cpuMonVm: CpuMonitorViewModel = viewModel(
                            factory = CpuMonitorViewModel.Factory(container.labRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            CpuMonitorScreen(
                                viewModel = cpuMonVm,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable<CpuTimeInStateRoute> {
                        val tisVm: CpuTimeInStateViewModel = viewModel(
                            factory = CpuTimeInStateViewModel.Factory(container.labRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            CpuTimeInStateScreen(
                                viewModel = tisVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<ReportRoute> { entry ->
                        val route = entry.toRoute<ReportRoute>()
                        val reportVm: ReportBuilderViewModel = viewModel(
                            key = "report_${route.preselectedModules.joinToString(",")}",
                            factory = ReportBuilderViewModel.Factory(
                                preselectedIds = route.preselectedModules,
                                labRepository = container.labRepository,
                                reportRepository = container.reportRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ReportBuilderScreen(
                                viewModel = reportVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onOpenConditionReport = {
                                    navController.navigate(ConditionReportRoute)
                                }
                            )
                        }
                    }
                    composable<ToolPlaceholderRoute> { entry ->
                        val route = entry.toRoute<ToolPlaceholderRoute>()
                        ToolPlaceholderScreen(
                            toolId = route.toolId,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<SpecCheckRoute> {
                        val specVm: SpecCheckViewModel = viewModel(
                            factory = SpecCheckViewModel.Factory(container.usedPhoneRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            SpecCheckScreen(
                                viewModel = specVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<BatteryLogRoute> {
                        val batteryLogVm: BatteryLogViewModel = viewModel(
                            factory = BatteryLogViewModel.Factory(container.usedPhoneRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryLogScreen(
                                viewModel = batteryLogVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<BatteryStatsRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryStatsScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                repository = container.batteryStatsRepository,
                                onOpenAlarms = { navController.navigate(BatteryAlarmsRoute) },
                                onOpenHistory = { navController.navigate(BatteryHistoryRoute) }
                            )
                        }
                    }
                    composable<BatteryMonitorSettingsRoute> {
                        val monitorVm: BatteryMonitorSettingsViewModel = viewModel(
                            factory = BatteryMonitorSettingsViewModel.Factory(
                                context,
                                container.batteryStatsRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryMonitorSettingsScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                batteryMonitorEnabled = preferences.batteryMonitorEnabled,
                                viewModel = monitorVm
                            )
                        }
                    }
                    composable<BatteryAlarmsRoute> {
                        val alarmsVm: BatteryAlarmsViewModel = viewModel(
                            factory = BatteryAlarmsViewModel.Factory(
                                context,
                                container.alarmPrefsStore
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryAlarmsScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                viewModel = alarmsVm,
                                onRequestNotificationsPermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.NOTIFICATIONS.name,
                                            returnTo = "battery-alarms"
                                        )
                                    )
                                }
                            )
                        }
                    }
                    composable<BatteryHistoryRoute> {
                        val historyVm: BatteryHistoryViewModel = viewModel(
                            factory = BatteryHistoryViewModel.Factory(
                                context,
                                container.batteryHistoryRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryHistoryScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                viewModel = historyVm,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<BatteryHealthRoute> {
                        val healthVm: BatteryHealthViewModel = viewModel(
                            factory = BatteryHealthViewModel.Factory(
                                context,
                                container.batteryHealthRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BatteryHealthScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                viewModel = healthVm,
                                onOpenBatteryStats = { navController.navigate(BatteryStatsRoute) },
                                onRunChargerTester = { navController.navigate(ChargerTesterRoute) }
                            )
                        }
                    }
                    composable<DataUsageRoute> {
                        val dataUsageVm: DataUsageViewModel = viewModel(
                            factory = DataUsageViewModel.Factory(
                                usedPhoneRepository = container.usedPhoneRepository,
                                appRepository = container.appRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            DataUsageScreen(
                                viewModel = dataUsageVm,
                                onBack = { navController.popBackStack() },
                                onOpenAppDetail = { pkg ->
                                    appsVm.openDetailFor(AppDetailTab.OVERVIEW)
                                    navController.navigate(AppDetailRoute(pkg))
                                },
                                onShowSnackbar = showMessage,
                                onRequestUsagePermission = {
                                    navController.navigate(
                                        PermissionRationaleRoute(
                                            targetKind = AppPermissionKind.USAGE_ACCESS.name,
                                            returnTo = "data-usage"
                                        )
                                    )
                                }
                            )
                        }
                    }
                    composable<ConditionReportRoute> {
                        val conditionVm: ConditionReportViewModel = viewModel(
                            factory = ConditionReportViewModel.Factory(container.usedPhoneRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ConditionReportScreen(
                                viewModel = conditionVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<UsedCheckRoute> { entry ->
                        val route = entry.toRoute<UsedCheckRoute>()
                        val usedCheckVm: UsedCheckViewModel = viewModel(
                            key = "used_check_${route.autoResume}_${route.startStepId}_${route.startAtVerdict}",
                            factory = UsedCheckViewModel.Factory(
                                usedCheckRepository = container.usedCheckRepository,
                                testRepository = container.testRepository,
                                usedPhoneRepository = container.usedPhoneRepository,
                                hardwareRepository = container.hardwareRepository,
                                batteryHealthRepository = container.batteryHealthRepository,
                                deviceIdentityRepository = container.deviceIdentityRepository,
                                imeiStore = container.imeiStore,
                                tacLookupService = container.tacLookupService,
                                imeiLookupKeysStore = container.imeiLookupKeysStore,
                                officialCheckerResultsStore = container.officialCheckerResultsStore,
                                blacklistProvider = container.blacklistProvider,
                                startInActiveStep = route.autoResume
                            )
                        )
                        // Deep links from the used-check tiles: land
                        // directly on the IMEI / battery step or the
                        // buyer verdict instead of the start screen.
                        LaunchedEffect(route.startStepId, route.startAtVerdict) {
                            if (route.startAtVerdict) {
                                usedCheckVm.openVerdict()
                            } else if (route.startStepId.isNotBlank()) {
                                usedCheckVm.openStepById(route.startStepId)
                            }
                        }
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            UsedCheckScreen(
                                viewModel = usedCheckVm,
                                onBack = { navController.popBackStack() },
                                onOpenSpecCheck = { navController.navigate(SpecCheckRoute) },
                                onOpenConditionReport = { navController.navigate(ConditionReportRoute) },
                                onShowSnackbar = showMessage,
                                utilityRepository = container.utilityRepository
                            )
                        }
                    }
                    composable<ChargerTesterRoute> {
                        val chargerVm: ChargerTesterViewModel = viewModel(
                            factory = ChargerTesterViewModel.Factory(
                                utilityRepository = container.utilityRepository,
                                preferencesRepository = container.preferencesRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ChargerTesterScreen(
                                viewModel = chargerVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<SoundMeterRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            SoundMeterScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<CompassRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            CompassScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<BubbleLevelRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            BubbleLevelScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<LuxMeterRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LuxMeterScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<MagnetDetectorRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            MagnetDetectorScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<AltimeterRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            AltimeterScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                preferencesRepository = container.preferencesRepository
                            )
                        }
                    }
                    composable<WifiAnalyzerRoute> {
                        val wifiVm: WifiAnalyzerViewModel = viewModel(
                            factory = WifiAnalyzerViewModel.Factory(container.utilityRepository)
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            WifiAnalyzerScreen(
                                viewModel = wifiVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<PingSpeedTestRoute> {
                        val pingVm: PingSpeedTestViewModel = viewModel(
                            factory = PingSpeedTestViewModel.Factory(
                                utilityRepository = container.utilityRepository,
                                preferencesRepository = container.preferencesRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            PingSpeedTestScreen(
                                viewModel = pingVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<SpecialAccessAuditRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            SpecialAccessAuditScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<SideloadAuditRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            SideloadAuditScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<SystemPropsRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            SystemPropsScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<HiddenCodesRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            HiddenCodesScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<CertificatesNetworkRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            CertificatesNetworkScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    composable<ApkInspectorRoute> { entry ->
                        val route = entry.toRoute<ApkInspectorRoute>()
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            ApkInspectorScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                // W8.2 — an APK tapped in the file browser
                                // opens the inspector with that file.
                                initialApkPath = route.apkPath
                            )
                        }
                    }
                    composable<WaterTestRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            WaterTestScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                testRepository = container.testRepository
                            )
                        }
                    }
                    composable<WaterEjectRoute> {
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            WaterEjectScreen(
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage
                            )
                        }
                    }
                    // Power UI slice (W11 follow-up): the 4 Power screens,
                    // gated on ShizukuStatus.Ready inside each screen; the
                    // Home/Tools Power tiles navigate here when Ready.
                    composable<FreezerRoute> {
                        val freezerVm: FreezerViewModel = viewModel(
                            factory = FreezerViewModel.Factory(
                                context,
                                container.appRepository,
                                container.privilegedShell,
                                container.powerLogRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            FreezerScreen(
                                viewModel = freezerVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<DebloaterRoute> {
                        val debloaterVm: DebloaterViewModel = viewModel(
                            factory = DebloaterViewModel.Factory(
                                container.appRepository,
                                container.privilegedShell,
                                container.powerLogRepository,
                                context
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            DebloaterScreen(
                                viewModel = debloaterVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<PermissionManagerRoute> {
                        val permManVm: PermissionManagerViewModel = viewModel(
                            factory = PermissionManagerViewModel.Factory(
                                context,
                                container.appRepository,
                                container.privilegedShell,
                                container.powerLogRepository
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            PermissionManagerScreen(
                                viewModel = permManVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<LogcatRoute> {
                        val logcatVm: LogcatViewModel = viewModel(
                            factory = LogcatViewModel.Factory(
                                LogcatRepository(container.privilegedShell),
                                container.appRepository,
                                context
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            LogcatScreen(
                                viewModel = logcatVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar,
                                onOpenDumpsys = { navController.navigate(DumpsysRoute) }
                            )
                        }
                    }
                    composable<DumpsysRoute> {
                        val dumpsysVm: DumpsysViewModel = viewModel(
                            factory = DumpsysViewModel.Factory(
                                container.privilegedShell,
                                container.appRepository,
                                context
                            )
                        )
                        ProvideToolSharedScopes(this@SharedTransitionLayout, this) {
                            DumpsysScreen(
                                viewModel = dumpsysVm,
                                onBack = { navController.popBackStack() },
                                onShowSnackbar = showMessage,
                                onShowUndoSnackbar = showUndoSnackbar
                            )
                        }
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            viewModel = settingsVm,
                            onBack = { navController.popBackStack() },
                            onReplayOnboarding = { navController.navigate(OnboardingRoute) },
                            onOpenDesignLab = { navController.navigate(DesignLabRoute) },
                            onOpenBatteryMonitorSettings = { navController.navigate(BatteryMonitorSettingsRoute) },
                            onRequestPermissionRationale = { targetKind ->
                                navController.navigate(PermissionRationaleRoute(targetKind = targetKind, returnTo = "settings"))
                            },
                            onShowSnackbar = showMessage
                        )
                    }
                    composable<PermissionRationaleRoute> { entry ->
                        val route = entry.toRoute<PermissionRationaleRoute>()
                        PermissionExplanationScreen(
                            targetKind = route.targetKind,
                            onGrant = {
                                // W10.6 — granting opens the REAL grant
                                // flow, never just flips a stored flag:
                                // usage access is re-checked against
                                // AppOps by the app repo, special access
                                // opens its system screen, and "Allow
                                // all" requests every runtime permission
                                // in one dialog (special access still
                                // needs its own system screen per row).
                                when {
                                    route.returnTo == "usage" || route.returnTo == "data-usage" -> {
                                        scope.launch {
                                            container.appRepository.setUsageAccessGranted(true)
                                        }
                                        container.permissionManager.settingsIntent(
                                            AppPermissionKind.USAGE_ACCESS
                                        )?.let { context.startActivity(it) }
                                    }
                                    route.targetKind == "ALL" -> {
                                        rationaleRuntimeLauncher.launch(
                                            PermissionManager.RuntimePermission.entries
                                                .map { it.permission }.toTypedArray()
                                        )
                                        showMessage("Special access (Usage, All-files…) still needs its system screen — tap each row in Settings")
                                    }
                                    route.targetKind == AppPermissionKind.ALL_FILES.name -> {
                                        // W8.1 — all-files access is a
                                        // special-access permission: it can
                                        // only be granted in the system
                                        // Settings screen, never by flipping
                                        // a toggle. Open the real screen.
                                        container.permissionManager.settingsIntent(
                                            AppPermissionKind.ALL_FILES
                                        )?.let { context.startActivity(it) }
                                    }
                                    else -> {
                                        AppPermissionKind.entries.firstOrNull { it.name == route.targetKind }?.let { kind ->
                                            container.permissionManager.settingsIntent(kind)
                                                ?.let { context.startActivity(it) }
                                        }
                                    }
                                }
                                settingsVm.refreshPermissions()
                                navController.popBackStack()
                            },
                            onDeny = { navController.popBackStack() }
                        )
                    }
                    composable<DesignLabRoute> {
                        DesignLabScreen(
                            currentPackId = preferences.packId,
                            onSelectPack = settingsVm::setPack,
                            onShowSnackbar = showMessage,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }

            if (isTopLevelTab) {
                FloatingDockBar(
                    selectedSection = activeSection,
                    visible = chromeVisible && !hideDockForSelection,
                    selectionCount = 0,
                    onSelectSection = { target ->
                        if (target != activeSection) {
                            navigateToSection(target)
                        }
                    },
                    onDoubleTapSection = { section ->
                        dockScrollToTopEvents.tryEmit(section)
                    },
                    onLongPressSection = { section ->
                        longPressedSection = section
                    },
                    onSearchOrbClick = { showSearchOrbSheet = true },
                    onClearSelection = {},
                    onSelectionAction = showMessage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(2f)
                        .onSizeChanged { intSize ->
                            val dpVal = with(density) { intSize.height.toDp() }
                            if (dpVal > 0.dp) dockMeasuredHeightDp = dpVal
                        }
                )
            }

            capsuleState.activeContent?.let { capsuleContent ->
                val dockClearance = if (isTopLevelTab && chromeVisible && !hideDockForSelection) {
                    maxOf(dockMeasuredHeightDp, spacing.dockHeight + spacing.dockMargin) + spacing.sm
                } else {
                    spacing.gap
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(3f)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(
                            start = spacing.pagePadding,
                            end = spacing.pagePadding,
                            bottom = dockClearance
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = sizes.maxContentWidth)
                            .onSizeChanged { intSize ->
                                capsuleState.heightDp = with(density) { intSize.height.toDp() }
                            }
                    ) {
                        capsuleContent()
                    }
                }
            }
        }
        }
        }
    }

    longPressedSection?.let { section ->
        SectionActionsSheet(
            section = section,
            onActionSelected = { msg ->
                when {
                    msg.contains("Run Smart Scan") -> navigateToSmartScan()
                    msg.contains("Free Up Space") -> navigateTool("clean")
                    msg.contains("Check Thermal") -> navigateTool("thermal")
                    msg.contains("Switch Palette") -> navController.navigate(SettingsRoute)
                    msg.contains("Open Design Lab") -> navController.navigate(DesignLabRoute)
                    msg.contains("Jump to Downloads") -> navigateTool("file_browser_downloads")
                    msg.contains("Find Duplicates") -> navigateTool("duplicates")
                    msg.contains("Back Up Apps") -> navigateTool("backup")
                    msg.contains("Usage Insights") -> navigateTool("usage")
                    else -> showMessage(msg)
                }
            },
            onDismiss = { longPressedSection = null }
        )
    }

    if (showSearchOrbSheet) {
        SearchOrbPaletteSheet(
            recentSearches = recentPaletteSearches,
            recentToolIds = preferences.recentToolIds,
            onRecordRecent = { term ->
                val clean = term.trim()
                if (clean.isNotEmpty()) {
                    recentPaletteSearches = (listOf(clean) + recentPaletteSearches.filterNot {
                        it.equals(clean, ignoreCase = true)
                    }).take(5)
                }
            },
            onNavigateRoute = navigateTool,
            onDismiss = { showSearchOrbSheet = false }
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ProvideToolSharedScopes(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalToolSharedTransitionScope provides sharedTransitionScope,
        LocalToolAnimatedVisibilityScope provides animatedVisibilityScope,
        content = content
    )
}

private fun sectionIndex(destination: androidx.navigation.NavDestination): Int = when {
    destination.hasRoute<NowRoute>() -> 0
    destination.hasRoute<ToolsRoute>() -> 1
    destination.hasRoute<FilesRoute>() || destination.hasRoute<FileBrowserRoute>() -> 2
    destination.hasRoute<AppsRoute>() -> 3
    else -> -1
}

internal const val UNDO_TIMEOUT_MS = 8_000L

internal suspend fun showTimedUndoSnackbar(
    hostState: SnackbarHostState,
    message: String,
    actionLabel: String,
    timeoutMs: Long = UNDO_TIMEOUT_MS,
    onAction: () -> Unit
) {
    kotlinx.coroutines.coroutineScope {
        val timerJob = launch {
            delay(timeoutMs)
            hostState.currentSnackbarData?.dismiss()
        }
        try {
            val result = hostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = SnackbarDuration.Indefinite
            )
            if (result == SnackbarResult.ActionPerformed) {
                onAction()
            }
        } finally {
            timerJob.cancel()
        }
    }
}

