package com.shabab.rubidium.ui.now

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.PingHostEntry
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.domain.home.SuggestionInputsProvider
import com.shabab.rubidium.domain.possessiveOwner
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.files.FilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

enum class AttentionFamily {
    CLEAN,
    FILES,
    HARDWARE
}

data class AttentionItem(
    val id: String,
    val sentence: String,
    val subtitle: String,
    val targetToolId: String,
    val family: AttentionFamily
)

data class RecentPickItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val targetToolId: String,
    val family: AttentionFamily
)

data class VitalStatUi(
    val value: String = "—",
    val unit: String = "",
    val label: String = "",
    val isCharging: Boolean = false
)

data class NowUiState(
    val systemState: ResourceState<SystemSnapshot> = ResourceState.Loading,
    val cleanReclaimableBytes: Long = 2_480_000_000L,
    val cleanSegmentFractions: List<Float> = listOf(0.42f, 0.24f, 0.18f, 0.16f),
    val storageUsedBytes: Long = 128L * 1024L * 1024L * 1024L,
    val storageTotalBytes: Long = 256L * 1024L * 1024L * 1024L,
    val storageCategoryFractions: List<Float> = listOf(0.22f, 0.28f, 0.18f, 0.12f),
    val duplicateScreenshotsGbText: String = "1.2 GB",
    val blurryScreenshotsCount: Int = 18,
    val attentionItems: List<AttentionItem> = defaultAttentionItems("1.2 GB", "2.4 GB"),
    val attentionInitialized: Boolean = false,
    val recentPickups: List<RecentPickItem> = defaultRecentPickups(18),
    val showCommandPalette: Boolean = false,
    val recentSearches: List<String> = listOf("Clean", "Duplicates", "Thermal"),
    val ownerPossessive: String = "My",
    val deviceDisplayName: String = "Device",
    val plateHeadlineTitle: String = "My Device",
    val plateIdentitySubtitle: String = "",
    val isIdentityLoading: Boolean = true,
    val vitalStorageFree: VitalStatUi = VitalStatUi(label = "Storage free"),
    val vitalRamFree: VitalStatUi = VitalStatUi(label = "RAM free"),
    val vitalBattery: VitalStatUi = VitalStatUi(label = "Battery"),
    val vitalTemperature: VitalStatUi = VitalStatUi(label = "Temp"),
    val aboutModel: String = "—",
    val aboutMemory: String = "—",
    val aboutAndroid: String = "—",
    val aboutSystemUi: String = "—",
    val aboutSecurityPatch: String = "—",
    val aboutBuildNumber: String = "—",
    val imei1: String = "",
    val imei2: String = "",
    val imeiRevealed: Boolean = false,
    val usedCheckResume: UsedCheckResumeSummary? = null,
    val recentToolIds: List<String> = emptyList(),
    val recentTools: List<ToolEntry> = emptyList(),
    val registryStatusContext: ToolRegistryStatusContext = ToolRegistryStatusContext()
)

private fun defaultAttentionItems(
    screenshotGb: String,
    cleanGb: String
): List<AttentionItem> = listOf(
    AttentionItem(
        id = "attn_screenshots",
        sentence = "$screenshotGb of duplicate screenshots",
        subtitle = "Duplicates & blurry captures ready to trim",
        targetToolId = "screenshots",
        family = AttentionFamily.CLEAN
    ),
    AttentionItem(
        id = "attn_clean",
        sentence = "$cleanGb of cache and temp files",
        subtitle = "App shaders, logs & residual APKs",
        targetToolId = "clean",
        family = AttentionFamily.CLEAN
    ),
    AttentionItem(
        id = "attn_battery",
        sentence = "Background drain up 14% today",
        subtitle = "Check wakelocks & charge limits",
        targetToolId = "battery",
        family = AttentionFamily.HARDWARE
    )
)

private fun defaultRecentPickups(screenshotCount: Int): List<RecentPickItem> = listOf(
    RecentPickItem(
        id = "pick_screenshots",
        title = "Screenshots",
        subtitle = "$screenshotCount blurry shots queued for review",
        targetToolId = "screenshots",
        family = AttentionFamily.CLEAN
    ),
    RecentPickItem(
        id = "pick_downloads",
        title = "Downloads",
        subtitle = "/Download · recent transfers & APKs",
        targetToolId = "file_browser_downloads",
        family = AttentionFamily.FILES
    ),
    RecentPickItem(
        id = "pick_battery",
        title = "Battery",
        subtitle = "82% · 18 W charge curve",
        targetToolId = "battery",
        family = AttentionFamily.HARDWARE
    )
)

class NowViewModel(
    private val systemRepository: SystemRepository,
    cleanRepository: CleanRepository,
    fileRepository: FileRepository,
    screenshotRepository: ScreenshotRepository,
    preferencesRepository: PreferencesRepository? = null,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val imeiStore: ImeiStore? = null,
    usedCheckRepository: UsedCheckRepository? = null,
    utilityRepository: UtilityRepository? = null,
    /** W9.5 — null in previews: Home falls back to the old fake inputs. */
    private val suggestionInputsProvider: SuggestionInputsProvider? = null
) : ViewModel() {

    private val samplingRateFlow = MutableStateFlow(SamplingRate.S_1)
    // W10.6 — exposed so Home's glance tiles can sample at the same
    // Settings interval as the Now system stream (was hardcoded 1 s
    // in each tile). RubidiumApp pushes preferences.monitoringRate in.
    val samplingRate: StateFlow<SamplingRate> = samplingRateFlow.asStateFlow()
    private val dismissedAttentionIdsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val showCommandPaletteFlow = MutableStateFlow(false)
    private val recentSearchesFlow = MutableStateFlow(listOf("Clean", "Duplicates", "Thermal"))
    private val polledIdentityFlow = MutableStateFlow<DeviceIdentitySnapshot?>(null)
    private val skeletonTimedOutFlow = MutableStateFlow(deviceIdentityRepository == null)
    private val imeiRevealedFlow = MutableStateFlow(false)

    /**
     * W9.5 — real suggestion inputs, loaded only while Home is visible
     * (NowScreen calls [refreshSuggestions] under
     * repeatOnLifecycle(STARTED)); null until the first load, and null
     * forever when no provider was supplied (previews). The provider
     * itself caches for 2 minutes, so the refresh loop below is cheap.
     */
    private val suggestionInputsFlow = MutableStateFlow<SuggestionInputs?>(null)
    val suggestionInputs: StateFlow<SuggestionInputs?> = suggestionInputsFlow

    suspend fun refreshSuggestions() {
        val provider = suggestionInputsProvider ?: return
        runCatching { provider.loadInputs() }
            .onSuccess { suggestionInputsFlow.value = it }
    }

    private var revealAutoHideJob: Job? = null
    private var clipboardClearJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val systemStreamFlow = samplingRateFlow.flatMapLatest { rate ->
        systemRepository.observeSystem(rate, isPaused = false)
    }

    private val prefsFlow = preferencesRepository?.preferences ?: flowOf(InstrumentPreferences())
    private val observedIdentityFlow = deviceIdentityRepository?.observeIdentity() ?: flowOf<DeviceIdentitySnapshot?>(null)
    private val imeiFlow = imeiStore?.imeiFlow ?: flowOf(ImeiData())
    private val usedCheckResumeFlow = usedCheckRepository?.observeResumeSummary() ?: flowOf(null)
    private val chargerComparisonsFlow = utilityRepository?.observeChargerComparisons() ?: flowOf(emptyList())
    private val pingHostsFlow = utilityRepository?.observePingHosts() ?: flowOf(emptyList())
    private val usedAndUtilityFlow = combine(
        usedCheckResumeFlow,
        chargerComparisonsFlow,
        pingHostsFlow
    ) { resume, chargers, pings ->
        Triple(resume, chargers.firstOrNull(), pings.firstOrNull { it.latencyMs != null })
    }

    private val effectiveIdentityFlow = combine(
        observedIdentityFlow,
        polledIdentityFlow
    ) { observed, polled ->
        polled ?: observed
    }

    private val identityMetaFlow = combine(
        prefsFlow,
        effectiveIdentityFlow,
        imeiFlow,
        skeletonTimedOutFlow,
        imeiRevealedFlow
    ) { prefs, identity, imeiData, skeletonDone, imeiRevealed ->
        IdentityMetaBundle(
            prefs = prefs,
            identity = identity,
            imeiData = imeiData,
            skeletonDone = skeletonDone,
            imeiRevealed = imeiRevealed
        )
    }

    private val uiMetaFlow = combine(
        dismissedAttentionIdsFlow,
        showCommandPaletteFlow,
        recentSearchesFlow,
        identityMetaFlow,
        usedAndUtilityFlow
    ) { dismissed, showPalette, recents, identityMeta, usedAndUtility ->
        MetaBundle(
            dismissedIds = dismissed,
            showPalette = showPalette,
            recents = recents,
            identityMeta = identityMeta,
            usedCheckResume = usedAndUtility.first,
            topCharger = usedAndUtility.second,
            firstPing = usedAndUtility.third
        )
    }

    val uiState: StateFlow<NowUiState> = combine(
        systemStreamFlow,
        cleanRepository.observeCategories(),
        fileRepository.observeNodes(),
        screenshotRepository.observeScreenshots(),
        uiMetaFlow
    ) { sysState, cleanState, filesState, shotsState, meta ->
        val dismissedIds = meta.dismissedIds
        val showPalette = meta.showPalette
        val recents = meta.recents
        val prefs = meta.identityMeta.prefs
        val identity = meta.identityMeta.identity
        val imeiData = meta.identityMeta.imeiData
        val skeletonDone = meta.identityMeta.skeletonDone
        val imeiRevealed = meta.identityMeta.imeiRevealed

        val cleanCats = (cleanState as? ResourceState.Success)?.data.orEmpty()
        val reclaimable = cleanCats.filter { it.enabled && it.id != CleanCategoryId.DUPLICATE_FILES }
            .sumOf { it.sizeBytes }
            .takeIf { it > 0L } ?: 2_480_000_000L
        val cleanTotal = reclaimable.toFloat().coerceAtLeast(1f)
        val segs = cleanCats.filter { it.sizeBytes > 0L }.take(4).map {
            (it.sizeBytes / cleanTotal).coerceIn(0.05f, 0.7f)
        }.ifEmpty { listOf(0.42f, 0.24f, 0.18f, 0.16f) }

        val nodes = (filesState as? ResourceState.Success)?.data.orEmpty()
        val (usedBytes, breakdownMap) = if (nodes.isNotEmpty()) {
            FilesViewModel.storageBreakdown(nodes, StorageVolume.INTERNAL)
        } else {
            (128L * 1024L * 1024L * 1024L) to emptyMap()
        }
        val totalCap = StorageVolume.INTERNAL.capacityBytes.toFloat().coerceAtLeast(1f)
        val storageFractions = if (breakdownMap.isNotEmpty()) {
            breakdownMap.values.take(4).map { (it / totalCap).coerceIn(0.04f, 0.45f) }
        } else {
            listOf(0.18f, 0.22f, 0.12f, 0.08f)
        }

        val shots = (shotsState as? ResourceState.Success)?.data.orEmpty()
        val shotDupOrJunk = shots.filter { it.duplicateGroupId != null || it.isJunk || it.qualityScore < 65 }
        val shotCount = shotDupOrJunk.size.takeIf { it > 0 } ?: 18
        val shotBytes = shotDupOrJunk.sumOf { it.sizeBytes }.takeIf { it > 0L } ?: (1_200_000_000L)

        val cleanLabel = Formatters.formatBytes(reclaimable)
        val shotLabel = Formatters.formatBytes(shotBytes)
        val attention = defaultAttentionItems(shotLabel, cleanLabel)
            .filterNot { it.id in dismissedIds }
            .take(3)

        val ownerPossessive = possessiveOwner(prefs.userName)
        val deviceDisplayName = prefs.deviceNameOverride.trim()
            .ifBlank { identity?.marketingName.orEmpty() }
            .ifBlank { "Device" }
        val plateHeadlineTitle = "$ownerPossessive $deviceDisplayName"

        val systemUiLabel = prefs.systemUiOverride.trim()
            .ifBlank { identity?.systemUi.orEmpty() }
        val releaseLabel = identity?.androidRelease?.takeIf { it.isNotBlank() }?.let { "Android $it" } ?: "—"
        val skinPart = systemUiLabel.ifBlank { "—" }
        val memoryPart = if (identity != null && identity.ramVariantGb > 0 && identity.romVariantGb > 0) {
            "${identity.ramVariantGb} GB + ${identity.romVariantGb} GB"
        } else {
            "—"
        }
        val plateSubtitle = "$releaseLabel · $skinPart · $memoryPart"

        val isLoading = (identity == null) && !skeletonDone

        val storageVital = formatByteVital(
            bytes = identity?.storageFreeBytes ?: 0L,
            label = "Storage free",
            decimalGb = true
        )
        val ramVital = formatByteVital(
            bytes = identity?.ramAvailBytes ?: 0L,
            label = "RAM free",
            decimalGb = false
        )
        val batVital = if (identity?.batteryPercent != null) {
            VitalStatUi(
                value = "${identity.batteryPercent}",
                unit = "%",
                label = "Battery",
                isCharging = identity.isBatteryCharging
            )
        } else {
            VitalStatUi(value = "—", unit = "", label = "Battery")
        }
        val tempC = identity?.batteryTempC
        val tempVital = if (tempC != null) {
            val displayVal = if (Formatters.useFahrenheit) {
                ((tempC * 9f / 5f) + 32f).roundToInt()
            } else {
                tempC.roundToInt()
            }
            VitalStatUi(
                value = "$displayVal",
                unit = if (Formatters.useFahrenheit) "°F" else "°C",
                label = "Temp"
            )
        } else {
            VitalStatUi(value = "—", unit = "", label = "Temp")
        }

        val marketing = prefs.deviceNameOverride.trim()
            .ifBlank { identity?.marketingName.orEmpty() }
        val code = identity?.modelCode.orEmpty()
        val aboutModel = when {
            marketing.isNotBlank() && code.isNotBlank() && !marketing.equals(code, ignoreCase = true) ->
                "$marketing ($code)"
            marketing.isNotBlank() -> marketing
            code.isNotBlank() -> code
            else -> "—"
        }
        val aboutMemory = if (identity != null && identity.ramVariantGb > 0 && identity.romVariantGb > 0) {
            "${identity.ramVariantGb} GB RAM · ${identity.romVariantGb} GB storage (Estimated)"
        } else {
            "—"
        }
        val aboutAndroid = if (identity != null && identity.androidRelease.isNotBlank() && identity.androidSdkInt > 0) {
            "Android ${identity.androidRelease} · API ${identity.androidSdkInt}"
        } else {
            "—"
        }
        val aboutSystemUi = systemUiLabel.ifBlank { "—" }
        val aboutPatch = identity?.securityPatch?.ifBlank { "—" } ?: "—"
        val aboutBuild = identity?.buildNumber?.ifBlank { "—" } ?: "—"

        val recentToolsList = ToolRegistry.recents(prefs.recentToolIds)
        val statusContext = ToolRegistryStatusContext(
            cleanReclaimableLabel = "$cleanLabel reclaimable",
            screenshotsLabel = "$shotCount shots queued",
            storageUsedLabel = "${(usedBytes / (1024L * 1024L * 1024L)).coerceAtLeast(1)} of ${StorageVolume.INTERNAL.capacityBytes / (1024L * 1024L * 1024L)} GB",
            usedCheckLabel = meta.usedCheckResume?.let {
                "Resume · ${it.passedChecks}/${it.totalChecks} passed"
            } ?: "9-step check",
            savedChargerPeakLabel = meta.topCharger?.let {
                String.format(Locale.US, "Best %.1f W · %s", it.peakWatts, it.verdict.label)
            },
            lastPingLabel = meta.firstPing?.latencyMs?.let { ms -> "${meta.firstPing.label}: $ms ms" }
        )

        NowUiState(
            systemState = sysState,
            cleanReclaimableBytes = reclaimable,
            cleanSegmentFractions = segs,
            storageUsedBytes = usedBytes,
            storageTotalBytes = StorageVolume.INTERNAL.capacityBytes,
            storageCategoryFractions = storageFractions,
            duplicateScreenshotsGbText = shotLabel,
            blurryScreenshotsCount = shotCount,
            attentionItems = attention,
            attentionInitialized = true,
            recentPickups = defaultRecentPickups(shotCount),
            showCommandPalette = showPalette,
            recentSearches = recents,
            ownerPossessive = ownerPossessive,
            deviceDisplayName = deviceDisplayName,
            plateHeadlineTitle = plateHeadlineTitle,
            plateIdentitySubtitle = plateSubtitle,
            isIdentityLoading = isLoading,
            vitalStorageFree = storageVital,
            vitalRamFree = ramVital,
            vitalBattery = batVital,
            vitalTemperature = tempVital,
            aboutModel = aboutModel,
            aboutMemory = aboutMemory,
            aboutAndroid = aboutAndroid,
            aboutSystemUi = aboutSystemUi,
            aboutSecurityPatch = aboutPatch,
            aboutBuildNumber = aboutBuild,
            imei1 = imeiData.imei1,
            imei2 = imeiData.imei2,
            imeiRevealed = imeiRevealed,
            usedCheckResume = meta.usedCheckResume,
            recentToolIds = prefs.recentToolIds,
            recentTools = recentToolsList,
            registryStatusContext = statusContext
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = NowUiState(isIdentityLoading = deviceIdentityRepository != null)
    )

    private data class IdentityMetaBundle(
        val prefs: InstrumentPreferences,
        val identity: DeviceIdentitySnapshot?,
        val imeiData: ImeiData,
        val skeletonDone: Boolean,
        val imeiRevealed: Boolean
    )

    private data class MetaBundle(
        val dismissedIds: Set<String>,
        val showPalette: Boolean,
        val recents: List<String>,
        val identityMeta: IdentityMetaBundle,
        val usedCheckResume: UsedCheckResumeSummary?,
        val topCharger: ChargerReadingRecord?,
        val firstPing: PingHostEntry?
    )

    suspend fun runVitalsPollingLoop() {
        val repo = deviceIdentityRepository ?: return
        while (coroutineContext.isActive) {
            runCatching { repo.refreshSnapshot() }
                .onSuccess { snapshot ->
                    polledIdentityFlow.value = snapshot
                    skeletonTimedOutFlow.value = true
                }
                .onFailure {
                    skeletonTimedOutFlow.value = true
                }
            delay(VITALS_REFRESH_MS)
        }
    }

    fun finishInitialSkeleton() {
        skeletonTimedOutFlow.value = true
    }

    fun toggleImeiReveal() {
        val next = !imeiRevealedFlow.value
        imeiRevealedFlow.value = next
        revealAutoHideJob?.cancel()
        if (next) {
            revealAutoHideJob = viewModelScope.launch {
                delay(IMEI_REVEAL_TIMEOUT_MS)
                imeiRevealedFlow.value = false
            }
        }
    }

    fun hideImeis() {
        revealAutoHideJob?.cancel()
        imeiRevealedFlow.value = false
    }

    fun saveImeis(imei1Raw: String, imei2Raw: String, onResult: (Boolean, String) -> Unit) {
        val store = imeiStore
        if (store == null) {
            onResult(false, "Secure IMEI storage unavailable")
            return
        }
        viewModelScope.launch {
            val result = store.saveImeis(imei1Raw, imei2Raw)
            if (result.isSuccess) {
                runCatching { deviceIdentityRepository?.refreshSnapshot() }
                    .onSuccess { if (it != null) polledIdentityFlow.value = it }
                val saved = result.getOrThrow()
                onResult(
                    true,
                    if (saved.hasAny) "IMEI encrypted and saved on device" else "Saved IMEIs cleared"
                )
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Invalid 15-digit IMEI")
            }
        }
    }

    fun copySensitiveClipboard(context: Context, label: String, value: String) {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, value).apply {
            val flagKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
            description.extras = PersistableBundle().apply {
                putBoolean(flagKey, true)
            }
        }
        cm.setPrimaryClip(clip)
        clipboardClearJob?.cancel()
        clipboardClearJob = viewModelScope.launch {
            delay(CLIPBOARD_CLEAR_DELAY_MS)
            val activeText = runCatching {
                cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            }.getOrNull()
            if (activeText == value) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        cm.clearPrimaryClip()
                    } else {
                        cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }
        }
    }

    fun setSamplingRate(rate: SamplingRate) {
        samplingRateFlow.value = rate
    }

    fun dismissAttention(id: String) {
        dismissedAttentionIdsFlow.value = dismissedAttentionIdsFlow.value + id
    }

    fun restoreAttention() {
        dismissedAttentionIdsFlow.value = emptySet()
    }

    fun setShowCommandPalette(show: Boolean) {
        showCommandPaletteFlow.value = show
    }

    fun recordRecentSearch(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        recentSearchesFlow.value = (listOf(clean) + recentSearchesFlow.value.filterNot {
            it.equals(clean, ignoreCase = true)
        }).take(5)
    }

    fun retry() {
        viewModelScope.launch {
            systemRepository.recover()
        }
    }

    private fun formatByteVital(
        bytes: Long,
        label: String,
        decimalGb: Boolean
    ): VitalStatUi {
        if (bytes <= 0L) return VitalStatUi(value = "—", unit = "", label = label)
        val gbBase = if (decimalGb) 1_000_000_000f else (1024f * 1024f * 1024f)
        val mbBase = if (decimalGb) 1_000_000f else (1024f * 1024f)
        val gb = bytes / gbBase
        return if (gb >= 1f) {
            val valText = if (gb >= 10f) {
                "${gb.roundToInt()}"
            } else {
                String.format(Locale.US, "%.1f", gb)
            }
            VitalStatUi(value = valText, unit = "GB", label = label)
        } else {
            val mb = (bytes / mbBase).roundToInt().coerceAtLeast(1)
            VitalStatUi(value = "$mb", unit = "MB", label = label)
        }
    }

    class Factory(
        private val systemRepository: SystemRepository,
        private val cleanRepository: CleanRepository,
        private val fileRepository: FileRepository,
        private val screenshotRepository: ScreenshotRepository,
        private val preferencesRepository: PreferencesRepository? = null,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val imeiStore: ImeiStore? = null,
        private val usedCheckRepository: UsedCheckRepository? = null,
        private val utilityRepository: UtilityRepository? = null,
        private val suggestionInputsProvider: SuggestionInputsProvider? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NowViewModel(
                systemRepository = systemRepository,
                cleanRepository = cleanRepository,
                fileRepository = fileRepository,
                screenshotRepository = screenshotRepository,
                preferencesRepository = preferencesRepository,
                deviceIdentityRepository = deviceIdentityRepository,
                imeiStore = imeiStore,
                usedCheckRepository = usedCheckRepository,
                utilityRepository = utilityRepository,
                suggestionInputsProvider = suggestionInputsProvider
            ) as T
        }
    }

    companion object {
        const val VITALS_REFRESH_MS = 2_000L
        const val SUGGESTION_REFRESH_MS = 120_000L
        const val IMEI_REVEAL_TIMEOUT_MS = 15_000L
        const val CLIPBOARD_CLEAR_DELAY_MS = 60_000L
        const val MASKED_IMEI_PATTERN = "•••• •••• •••• •••"
    }
}
