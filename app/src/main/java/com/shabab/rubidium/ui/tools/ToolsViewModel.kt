package com.shabab.rubidium.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabHubSummary
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.files.FilesViewModel
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class ToolsWorkshopState(
    val cleanReclaimableBytes: Long = 2_480_000_000L,
    val cleanSegmentFractions: List<Float> = listOf(0.42f, 0.24f, 0.18f, 0.16f),
    val duplicatePairsCount: Int = 38,
    val duplicateBytes: Long = 640_000_000L,
    val screenshotsCount: Int = 18,
    val screenshotsBytes: Long = 1_200_000_000L,
    val storageUsedGb: Int = 128,
    val storageTotalGb: Int = 256,
    val storageSegmentFractions: List<Float> = listOf(0.18f, 0.22f, 0.12f, 0.08f),
    val installedAppsCount: Int = 86,
    val backupCount: Int = 6,
    val lastBackupLabel: String = "Synced 2d ago",
    val cpuLoadPercent: Float = 26f,
    val cpuHistory: List<Float> = listOf(22f, 28f, 25f, 30f, 27f, 26f),
    val cpuTempC: Float = 38.4f,
    val thermalStatusLabel: String = "None",
    val governorLabel: String = "schedutil",
    val batteryPercent: Int = 82,
    val batteryHeadline: String = "18 W · Good",
    val sensorsHeadline: String = "8 active",
    val displayHeadline: String = "120 Hz LTPO",
    val socHeadline: String = "Gen 3 · 12 GB",
    val labModuleCount: Int = 20,
    val labPreviewShapes: List<RubidiumShape> = listOf(
        RubidiumShape.COOKIE_9,
        RubidiumShape.BURST,
        RubidiumShape.CLOVER_4,
        RubidiumShape.FLOWER,
        RubidiumShape.SUNNY
    ),
    val usedCheckResume: UsedCheckResumeSummary? = null,
    val recentTools: List<ToolEntry> = emptyList(),
    val registryStatusContext: ToolRegistryStatusContext = ToolRegistryStatusContext(),
    val totalToolsCount: Int = ToolRegistry.entries.size
)

class ToolsViewModel(
    private val systemRepository: SystemRepository,
    private val cleanRepository: CleanRepository,
    private val fileRepository: FileRepository,
    private val screenshotRepository: ScreenshotRepository,
    private val appRepository: AppRepository,
    private val hardwareRepository: HardwareRepository,
    private val labRepository: LabRepository = FakeLabRepository(),
    usedCheckRepository: UsedCheckRepository? = null,
    preferencesRepository: PreferencesRepository? = null,
    utilityRepository: UtilityRepository? = null
) : ViewModel() {

    private val registryMetaFlow = combine(
        preferencesRepository?.preferences ?: flowOf(InstrumentPreferences()),
        utilityRepository?.observeChargerComparisons() ?: flowOf(emptyList()),
        utilityRepository?.observePingHosts() ?: flowOf(emptyList())
    ) { prefs, chargers, pings ->
        Triple(prefs.recentToolIds, chargers.firstOrNull(), pings.firstOrNull { it.latencyMs != null })
    }

    // W10.6 — the Settings monitoring interval drives the Tools system
    // stream too (was hardcoded 1 s). RubidiumApp pushes
    // preferences.monitoringRate in via setSamplingRate, like Now/Perf.
    private val samplingRateFlow = MutableStateFlow(SamplingRate.S_1)
    val samplingRate: StateFlow<SamplingRate> = samplingRateFlow.asStateFlow()

    fun setSamplingRate(rate: SamplingRate) {
        samplingRateFlow.value = rate
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val baseStateFlow = combine(
        samplingRateFlow.flatMapLatest { rate ->
            systemRepository.observeSystem(rate, isPaused = false)
        },
        cleanRepository.observeCategories(),
        fileRepository.observeNodes(),
        screenshotRepository.observeScreenshots(),
        appRepository.observeApps(),
        appRepository.observeBackups(),
        hardwareRepository.observeLabHubSummary(),
        labRepository.observeHubModules(),
        usedCheckRepository?.observeResumeSummary() ?: flowOf(null)
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sysState = values[0] as ResourceState<SystemSnapshot>
        @Suppress("UNCHECKED_CAST")
        val cleanState = values[1] as ResourceState<List<CleanCategory>>
        @Suppress("UNCHECKED_CAST")
        val filesState = values[2] as ResourceState<List<FileNode>>
        @Suppress("UNCHECKED_CAST")
        val shotsState = values[3] as ResourceState<List<ScreenshotItem>>
        @Suppress("UNCHECKED_CAST")
        val appsState = values[4] as ResourceState<List<AppRecord>>
        @Suppress("UNCHECKED_CAST")
        val backupsState = values[5] as ResourceState<List<AppBackupRecord>>
        val hubSummary = values[6] as LabHubSummary
        @Suppress("UNCHECKED_CAST")
        val labModulesState = values[7] as ResourceState<List<LabModuleSpec>>
        val usedCheckResume = values[8] as UsedCheckResumeSummary?

        if (sysState is ResourceState.Error) {
            return@combine ResourceState.Error(sysState.message)
        }
        val sys = (sysState as? ResourceState.Success)?.data
            ?: return@combine ResourceState.Loading

        val cleanCats = (cleanState as? ResourceState.Success)?.data.orEmpty()
        val reclaimable = cleanCats.filter { it.enabled && it.id != CleanCategoryId.DUPLICATE_FILES }
            .sumOf { it.sizeBytes }
            .takeIf { it > 0L } ?: 2_480_000_000L
        val cleanDenom = reclaimable.toFloat().coerceAtLeast(1f)
        val cleanSegs = cleanCats.filter { it.sizeBytes > 0L }.take(4).map {
            (it.sizeBytes / cleanDenom).coerceIn(0.05f, 0.7f)
        }.ifEmpty { listOf(0.42f, 0.24f, 0.18f, 0.16f) }

        val nodes = (filesState as? ResourceState.Success)?.data.orEmpty()
        val dupGroups = if (nodes.isNotEmpty()) FilesViewModel.computeDuplicateGroups(nodes) else emptyList()
        val dupCount = dupGroups.size.takeIf { it > 0 } ?: 12
        val dupBytes = dupGroups.sumOf { it.wastedBytes }.takeIf { it > 0L } ?: 640_000_000L

        val (usedBytes, breakdown) = if (nodes.isNotEmpty()) {
            FilesViewModel.storageBreakdown(nodes, StorageVolume.INTERNAL)
        } else {
            (128L * 1024L * 1024L * 1024L) to emptyMap()
        }
        val usedGb = (usedBytes / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(1)
        val totalGb = (StorageVolume.INTERNAL.capacityBytes / (1024L * 1024L * 1024L)).toInt()
        val totalCapF = StorageVolume.INTERNAL.capacityBytes.toFloat().coerceAtLeast(1f)
        val storageSegs = if (breakdown.isNotEmpty()) {
            breakdown.values.take(4).map { (it / totalCapF).coerceIn(0.04f, 0.45f) }
        } else {
            listOf(0.18f, 0.22f, 0.12f, 0.08f)
        }

        val shots = (shotsState as? ResourceState.Success)?.data.orEmpty()
        val shotsCount = shots.size.takeIf { it > 0 } ?: 18
        val shotsBytes = shots.sumOf { it.sizeBytes }.takeIf { it > 0L } ?: 1_200_000_000L

        val apps = (appsState as? ResourceState.Success)?.data.orEmpty()
        val backups = (backupsState as? ResourceState.Success)?.data.orEmpty()
        val installedCount = apps.size.takeIf { it > 0 } ?: 86

        val labModules = (labModulesState as? ResourceState.Success)?.data.orEmpty()
        val labCount = labModules.size.takeIf { it > 0 } ?: 20
        val labShapes = labModules.map { it.shape }.distinct().take(5).ifEmpty {
            listOf(
                RubidiumShape.COOKIE_9,
                RubidiumShape.BURST,
                RubidiumShape.CLOVER_4,
                RubidiumShape.FLOWER,
                RubidiumShape.SUNNY
            )
        }

        ResourceState.Success(
            ToolsWorkshopState(
                cleanReclaimableBytes = reclaimable,
                cleanSegmentFractions = cleanSegs,
                duplicatePairsCount = dupCount,
                duplicateBytes = dupBytes,
                screenshotsCount = shotsCount,
                screenshotsBytes = shotsBytes,
                storageUsedGb = usedGb,
                storageTotalGb = totalGb,
                storageSegmentFractions = storageSegs,
                installedAppsCount = installedCount,
                backupCount = backups.size.takeIf { it > 0 } ?: 6,
                lastBackupLabel = backups.maxByOrNull { it.backedUpMillis }
                    ?.let { "Synced ${Formatters.formatDateCompact(it.backedUpMillis)}" }
                    ?: "Synced 2d ago",
                cpuLoadPercent = sys.cpuLoadPercent,
                cpuHistory = sys.cpuHistory60s.takeLast(20),
                cpuTempC = sys.cpuTempC,
                thermalStatusLabel = sys.thermalStatus.label,
                governorLabel = sys.governor.label,
                batteryPercent = sys.batteryPercent.toInt(),
                batteryHeadline = hubSummary.batteryHeadline.substringAfter("· ").ifBlank { "18 W · Good" },
                sensorsHeadline = hubSummary.sensorsHeadline,
                displayHeadline = hubSummary.displayHeadline,
                socHeadline = hubSummary.socHeadline,
                labModuleCount = labCount,
                labPreviewShapes = labShapes,
                usedCheckResume = usedCheckResume
            )
        )
    }

    val uiState: StateFlow<ResourceState<ToolsWorkshopState>> = combine(
        baseStateFlow,
        registryMetaFlow
    ) { baseState, (recentIds, topCharger, firstPing) ->
        when (baseState) {
            is ResourceState.Success -> {
                val d = baseState.data
                val chargerPeak = topCharger?.let {
                    String.format(Locale.US, "Best %.1f W · %s", it.peakWatts, it.verdict.label)
                }
                val pingStatus = firstPing?.latencyMs?.let { ms -> "${firstPing.label}: $ms ms" }
                val statusCtx = ToolRegistryStatusContext(
                    cleanReclaimableLabel = "${Formatters.formatBytes(d.cleanReclaimableBytes)} reclaimable",
                    duplicatePairsLabel = "${d.duplicatePairsCount} sets ready",
                    screenshotsLabel = "${d.screenshotsCount} shots queued",
                    storageUsedLabel = "${d.storageUsedGb} of ${d.storageTotalGb} GB",
                    installedAppsLabel = "${d.installedAppsCount} installed",
                    backupLabel = "${d.backupCount} APKs · ${d.lastBackupLabel}",
                    labModulesLabel = "${d.labModuleCount} modules",
                    cpuLoadLabel = "${d.cpuLoadPercent.roundToInt()}% · ${d.governorLabel}",
                    batteryLabel = "${d.batteryPercent}% · ${d.batteryHeadline}",
                    usedCheckLabel = d.usedCheckResume?.let {
                        "Resume · ${it.passedChecks}/${it.totalChecks} passed"
                    } ?: "9-step check",
                    savedChargerPeakLabel = chargerPeak,
                    lastPingLabel = pingStatus
                )
                ResourceState.Success(
                    d.copy(
                        recentTools = ToolRegistry.recents(recentIds),
                        registryStatusContext = statusCtx,
                        totalToolsCount = ToolRegistry.entries.size
                    )
                )
            }
            else -> baseState
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ResourceState.Loading
    )

    fun retry() {
        viewModelScope.launch {
            systemRepository.recover()
            cleanRepository.refresh(simulateError = false)
            fileRepository.recover()
            screenshotRepository.refresh(simulateError = false)
            appRepository.refresh(simulateError = false)
            hardwareRepository.refresh(simulateError = false)
            labRepository.retryHub()
        }
    }

    class Factory(
        private val systemRepository: SystemRepository,
        private val cleanRepository: CleanRepository,
        private val fileRepository: FileRepository,
        private val screenshotRepository: ScreenshotRepository,
        private val appRepository: AppRepository,
        private val hardwareRepository: HardwareRepository,
        private val labRepository: LabRepository = FakeLabRepository(),
        private val usedCheckRepository: UsedCheckRepository? = null,
        private val preferencesRepository: PreferencesRepository? = null,
        private val utilityRepository: UtilityRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ToolsViewModel(
                systemRepository = systemRepository,
                cleanRepository = cleanRepository,
                fileRepository = fileRepository,
                screenshotRepository = screenshotRepository,
                appRepository = appRepository,
                hardwareRepository = hardwareRepository,
                labRepository = labRepository,
                usedCheckRepository = usedCheckRepository,
                preferencesRepository = preferencesRepository,
                utilityRepository = utilityRepository
            ) as T
        }
    }
}
