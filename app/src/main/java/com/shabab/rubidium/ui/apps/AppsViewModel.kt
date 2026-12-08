package com.shabab.rubidium.ui.apps

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppChipFilter
import com.shabab.rubidium.data.model.AppDetailTab
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppScopeTab
import com.shabab.rubidium.data.model.AppSortField
import com.shabab.rubidium.data.model.AppUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SortDirection
import com.shabab.rubidium.data.model.UsageNetworkFilter
import com.shabab.rubidium.data.real.apps.AppFilters
import com.shabab.rubidium.data.real.apps.UninstallQueue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AppsEvent {
    data class ShowMessage(val message: String) : AppsEvent
    data class ShowUndo(val message: String, val token: AppUndoToken) : AppsEvent
    data class OpenBackupWithPackages(val packages: List<String>) : AppsEvent
    data object NavigateBackFromDeletedDetail : AppsEvent

    /** W7.4 — the UI launches the system uninstall dialog for this package. */
    data class RequestSystemUninstall(val packageName: String) : AppsEvent

    /** W7.4 — the UI shares the prepared APK file(s) via a chooser. */
    data class ShareApks(val uris: List<Uri>, val fileNames: List<String>) : AppsEvent

    /** W7.4 — the user cancelled a system uninstall dialog; N packages remain. */
    data class UninstallCancelled(val remainingCount: Int) : AppsEvent
}

/**
 * W7.4 — the share targets that have split APKs. Sharing only the base APK
 * won't install on its own, so the UI warns first.
 */
data class ShareSplitInfo(
    val targets: Set<String>,
    val splitCounts: Map<String, Int>
)

data class AppsUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val usageAccessGranted: Boolean = false,
    val searchQuery: String = "",
    val scopeTab: AppScopeTab = AppScopeTab.ALL,
    val selectedChipFilter: AppChipFilter? = null,
    val sortField: AppSortField = AppSortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val showSortSheet: Boolean = false,
    val selectedPackages: Set<String> = emptySet(),
    val pendingUninstallPackages: Set<String>? = null,
    val detailTab: AppDetailTab = AppDetailTab.OVERVIEW,
    val detailDataNetwork: UsageNetworkFilter = UsageNetworkFilter.WIFI,
    val recentSearches: List<String> = listOf("Signal", "Firefox", "Termux"),
    /** W7.1 — explainer/info sheet (title to body) for gated chips. */
    val infoSheet: Pair<String, String>? = null,
    /** W7.3 — Android hides per-app mobile data on this phone. */
    val mobileDataLimited: Boolean = false,
    /** W7.4 — system-uninstall queue progress (done, total); null when idle. */
    val uninstallProgress: Pair<Int, Int>? = null,
    /** W7.4 — APK copy progress for files over 50 MB (label, fraction). */
    val shareProgress: Pair<String, Float>? = null,
    /** W7.4 — share targets with split APKs; the UI warns before sharing. */
    val pendingShareSplits: ShareSplitInfo? = null
) {
    val allApps: List<AppRecord>
        get() = (appsState as? ResourceState.Success)?.data ?: emptyList()

    val installedCount: Int get() = allApps.size
    val systemCount: Int get() = allApps.count { it.isSystem }
    val updatedCount: Int get() = allApps.count { it.isRecentlyUpdated }

    val scopedCount: Int
        get() = when (scopeTab) {
            AppScopeTab.USER -> allApps.count { !it.isSystem }
            AppScopeTab.SYSTEM -> allApps.count { it.isSystem }
            AppScopeTab.ALL -> allApps.size
            // W7.1 — Recent segment (installed/updated in the last 14 days).
            AppScopeTab.RECENT -> allApps.count { AppFilters.isRecent(it, System.currentTimeMillis()) }
        }

    val filteredApps: List<AppRecord>
        get() {
            val now = System.currentTimeMillis()
            val byScope = AppFilters.applyScope(allApps, scopeTab, now)

            val q = searchQuery.trim()
            val bySearch = if (q.isEmpty()) byScope else byScope.filter { AppFilters.matchesSearch(it, q) }

            val byChip = when (selectedChipFilter) {
                null -> bySearch
                AppChipFilter.LARGEST -> bySearch.sortedByDescending { it.totalSizeBytes }.take(AppFilters.CHIP_RESULT_LIMIT)
                AppChipFilter.NEWEST -> bySearch.sortedByDescending { it.updatedMillis }.take(AppFilters.CHIP_RESULT_LIMIT)
                AppChipFilter.TARGET_SDK -> bySearch.filter { it.targetSdk >= 35 }
                    .sortedByDescending { it.targetSdk }
                AppChipFilter.DEBUGGABLE -> bySearch.filter { it.isDebuggable }
                // W7.1/W7.3 — only reachable when usage data is really there
                // (toggleChipFilter gates the tap); never sorted by invented
                // numbers.
                AppChipFilter.BATTERY_HUNGRY -> bySearch
                    .sortedByDescending { it.batteryPercentToday }
                    .take(AppFilters.CHIP_RESULT_LIMIT)
                AppChipFilter.DATA_HUNGRY -> bySearch
                    .sortedByDescending { it.totalDataTodayMb }
                    .take(AppFilters.CHIP_RESULT_LIMIT)
                AppChipFilter.UNUSED_30D -> bySearch.filter {
                    AppFilters.isUnused30d(it, now, BuildConfig.APPLICATION_ID)
                }
            }

            if (sortField == AppSortField.NAME &&
                (selectedChipFilter == AppChipFilter.LARGEST ||
                    selectedChipFilter == AppChipFilter.NEWEST ||
                    selectedChipFilter == AppChipFilter.TARGET_SDK ||
                    selectedChipFilter == AppChipFilter.BATTERY_HUNGRY ||
                    selectedChipFilter == AppChipFilter.DATA_HUNGRY)
            ) {
                return if (sortDirection == SortDirection.ASC) byChip else byChip.reversed()
            }

            return AppFilters.sortApps(byChip, sortField, sortDirection)
        }
}

private data class AppsTransient(
    val searchQuery: String = "",
    val scopeTab: AppScopeTab = AppScopeTab.ALL,
    val chipFilter: AppChipFilter? = null,
    val sortField: AppSortField = AppSortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val showSortSheet: Boolean = false,
    val selectedPackages: Set<String> = emptySet(),
    val pendingUninstall: Set<String>? = null,
    val detailTab: AppDetailTab = AppDetailTab.OVERVIEW,
    val detailDataNetwork: UsageNetworkFilter = UsageNetworkFilter.WIFI,
    val recentSearches: List<String> = listOf("Signal", "Firefox", "Termux"),
    val infoSheet: Pair<String, String>? = null,
    val uninstallProgress: Pair<Int, Int>? = null,
    val shareProgress: Pair<String, Float>? = null,
    val pendingShareSplits: ShareSplitInfo? = null
)

class AppsViewModel(
    private val repository: AppRepository
) : ViewModel() {

    private val transient = MutableStateFlow(AppsTransient())
    private val _events = MutableSharedFlow<AppsEvent>()
    val events: SharedFlow<AppsEvent> = _events.asSharedFlow()

    val uiState: StateFlow<AppsUiState> = combine(
        repository.observeApps(),
        repository.observeUsageAccessGranted(),
        repository.observeMobileDataLimited(),
        transient
    ) { appsState, usageAccessGranted, mobileDataLimited, trans ->
        val validPkgs = (appsState as? ResourceState.Success)?.data?.map { it.packageName }?.toSet() ?: emptySet()
        AppsUiState(
            appsState = appsState,
            usageAccessGranted = usageAccessGranted,
            searchQuery = trans.searchQuery,
            scopeTab = trans.scopeTab,
            selectedChipFilter = trans.chipFilter,
            sortField = trans.sortField,
            sortDirection = trans.sortDirection,
            showSortSheet = trans.showSortSheet,
            selectedPackages = trans.selectedPackages.intersect(validPkgs),
            pendingUninstallPackages = trans.pendingUninstall,
            detailTab = trans.detailTab,
            detailDataNetwork = trans.detailDataNetwork,
            recentSearches = trans.recentSearches,
            infoSheet = trans.infoSheet,
            mobileDataLimited = mobileDataLimited,
            uninstallProgress = trans.uninstallProgress,
            shareProgress = trans.shareProgress,
            pendingShareSplits = trans.pendingShareSplits
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppsUiState()
    )

    fun updateSearch(query: String) {
        transient.value = transient.value.copy(searchQuery = query)
    }

    fun recordSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + transient.value.recentSearches.filterNot {
            it.equals(clean, ignoreCase = true)
        }).take(5)
        transient.value = transient.value.copy(recentSearches = next)
    }

    fun selectScopeTab(tab: AppScopeTab) {
        transient.value = transient.value.copy(scopeTab = tab)
    }

    fun toggleChipFilter(filter: AppChipFilter) {
        // W7.1 — the usage-data chips never sort by invented numbers: without
        // usage access they open the explainer; with access but no usage data
        // yet (before W7.3 fills it) they open an info sheet instead.
        if (filter == AppChipFilter.BATTERY_HUNGRY ||
            filter == AppChipFilter.DATA_HUNGRY ||
            filter == AppChipFilter.UNUSED_30D
        ) {
            val state = uiState.value
            if (!state.usageAccessGranted) {
                transient.value = transient.value.copy(
                    infoSheet = "Usage access needed" to
                        "Battery, data and last-used numbers come from Android's " +
                        "usage stats. Grant usage access in system settings and " +
                        "these filters will work — nothing here is estimated."
                )
                return
            }
            val hasData = when (filter) {
                AppChipFilter.BATTERY_HUNGRY -> state.allApps.any { it.batteryPercentToday > 0f }
                AppChipFilter.DATA_HUNGRY -> state.allApps.any { it.totalDataTodayMb > 0f }
                AppChipFilter.UNUSED_30D -> state.allApps.any { it.lastUsedMillis > 0L }
                else -> true
            }
            if (!hasData) {
                transient.value = transient.value.copy(
                    infoSheet = "Available after the usage update" to
                        "Usage numbers are still being wired up — this filter " +
                        "will work once per-app battery, data and last-used " +
                        "readings land. Nothing is shown from guessed values."
                )
                return
            }
        }
        val next = if (transient.value.chipFilter == filter) null else filter
        transient.value = transient.value.copy(chipFilter = next)
    }

    fun dismissInfoSheet() {
        transient.value = transient.value.copy(infoSheet = null)
    }

    /** W7.1 — lazy row icon; null keeps the placeholder squircle. */
    suspend fun loadAppIcon(packageName: String): Bitmap? =
        repository.getAppIcon(packageName)

    /**
     * W7.2 — load the full detail record for the open detail screen. The
     * Real repo patches the list state, so the screen updates through
     * observeApps; errors surface as a message. Guarded against repeat
     * calls while one load is in flight.
     */
    private val detailLoadsInFlight = mutableSetOf<String>()

    fun loadDetail(packageName: String) {
        if (!detailLoadsInFlight.add(packageName)) return
        viewModelScope.launch {
            try {
                repository.getAppDetail(packageName).collect { state ->
                    if (state is ResourceState.Error) {
                        _events.emit(AppsEvent.ShowMessage(state.message))
                    }
                }
            } finally {
                detailLoadsInFlight.remove(packageName)
            }
        }
    }

    fun resetFilters() {
        transient.value = transient.value.copy(searchQuery = "", chipFilter = null)
    }

    fun setShowSortSheet(show: Boolean) {
        transient.value = transient.value.copy(showSortSheet = show)
    }

    fun setSort(field: AppSortField, direction: SortDirection) {
        transient.value = transient.value.copy(
            sortField = field,
            sortDirection = direction,
            showSortSheet = false
        )
    }

    fun toggleSelection(packageName: String) {
        val current = transient.value.selectedPackages
        val next = if (packageName in current) current - packageName else current + packageName
        transient.value = transient.value.copy(selectedPackages = next)
    }

    fun clearSelection() {
        transient.value = transient.value.copy(selectedPackages = emptySet())
    }

    fun launchApp(packageName: String) {
        viewModelScope.launch {
            repository.launchApp(packageName).onSuccess { msg ->
                _events.emit(AppsEvent.ShowMessage(msg))
            }
        }
    }

    // -- W7.4 — system-uninstall queue state -----------------------------------
    // The queue lives here (not in the UI) so a cancel + Continue resumes
    // from exactly where it stopped, and a rotation keeps the progress.
    private var uninstallQueue: UninstallQueue? = null
    private var uninstallNames: Map<String, String> = emptyMap()
    private var uninstallFromDetail: Boolean = false
    private var uninstallSkippedSystem: Int = 0

    fun requestUninstall(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        val all = uiState.value.allApps
        val isSelf = packageNames.contains(BuildConfig.APPLICATION_ID)
        val systemTargets = packageNames.filter { pkg ->
            all.firstOrNull { it.packageName == pkg }?.isSystem == true
        }
        val userTargets = packageNames - systemTargets.toSet() -
            if (isSelf) setOf(BuildConfig.APPLICATION_ID) else emptySet()
        when {
            // Nothing uninstallable: explain instead of showing the dialog.
            userTargets.isEmpty() -> {
                val (title, body) = if (isSelf && systemTargets.isEmpty()) {
                    "Rubidium can't uninstall itself" to
                        "Use Android Settings to uninstall Rubidium."
                } else {
                    "System apps can't be removed here" to
                        "System apps are protected. You can disable one in its App info page instead."
                }
                transient.value = transient.value.copy(infoSheet = title to body)
            }
            // Mixed selection: the dialog covers only the uninstallable ones;
            // the skipped count is folded into the final message.
            else -> {
                uninstallSkippedSystem = systemTargets.size + if (isSelf) 1 else 0
                transient.value = transient.value.copy(pendingUninstall = userTargets)
            }
        }
    }

    fun dismissUninstallDialog() {
        transient.value = transient.value.copy(pendingUninstall = null)
    }

    fun confirmUninstall(fromDetail: Boolean = false) {
        val targets = transient.value.pendingUninstall ?: return
        transient.value = transient.value.copy(pendingUninstall = null)
        if (repository.usesSystemUninstallDialog()) {
            // Real apps: one system dialog at a time, driven from the UI.
            val all = uiState.value.allApps
            uninstallNames = targets.associateWith { pkg ->
                all.firstOrNull { it.packageName == pkg }?.name ?: pkg
            }
            uninstallFromDetail = fromDetail
            uninstallQueue = UninstallQueue(targets.toList())
            val queue = uninstallQueue!!
            transient.value = transient.value.copy(
                selectedPackages = transient.value.selectedPackages - targets,
                uninstallProgress = 0 to queue.total
            )
            viewModelScope.launch {
                queue.peek()?.let { _events.emit(AppsEvent.RequestSystemUninstall(it)) }
            }
            return
        }
        // Fake: the repository removes the rows itself and hands back an undo token.
        viewModelScope.launch {
            repository.uninstallApps(targets).onSuccess { token ->
                transient.value = transient.value.copy(selectedPackages = emptySet())
                if (fromDetail) {
                    _events.emit(AppsEvent.NavigateBackFromDeletedDetail)
                }
                val label = if (token.removedApps.size == 1) {
                    "Uninstalled ${token.removedApps.first().name}"
                } else {
                    "Uninstalled ${token.removedApps.size} apps"
                }
                _events.emit(AppsEvent.ShowUndo(label, token))
            }.onFailure { err ->
                _events.emit(AppsEvent.ShowMessage(err.message ?: "Unable to uninstall"))
            }
        }
    }

    /**
     * W7.4 — result of one system uninstall dialog. RESULT_OK advances the
     * queue; RESULT_CANCELED stops it and offers a Continue for the rest.
     */
    fun onSystemUninstallResult(packageName: String, succeeded: Boolean) {
        val queue = uninstallQueue ?: return
        if (!succeeded) {
            transient.value = transient.value.copy(uninstallProgress = null)
            viewModelScope.launch {
                _events.emit(AppsEvent.UninstallCancelled(queue.remainingCount))
            }
            return
        }
        queue.markDone(packageName)
        transient.value = transient.value.copy(
            selectedPackages = transient.value.selectedPackages - packageName,
            uninstallProgress = queue.doneCount to queue.total
        )
        if (queue.isEmpty) {
            uninstallQueue = null
            transient.value = transient.value.copy(uninstallProgress = null)
            val label = if (queue.total == 1) {
                "Uninstalled ${uninstallNames[packageName] ?: packageName}"
            } else {
                "Uninstalled ${queue.total} apps"
            }
            val skipped = uninstallSkippedSystem
            uninstallSkippedSystem = 0
            viewModelScope.launch {
                _events.emit(
                    AppsEvent.ShowMessage(
                        label + if (skipped > 0) " · $skipped system app(s) skipped" else ""
                    )
                )
                if (uninstallFromDetail) {
                    _events.emit(AppsEvent.NavigateBackFromDeletedDetail)
                }
            }
        } else {
            viewModelScope.launch {
                queue.peek()?.let { _events.emit(AppsEvent.RequestSystemUninstall(it)) }
            }
        }
    }

    /** W7.4 — resume the queue after a cancel (re-shows the stopped dialog). */
    fun resumeUninstallQueue() {
        val queue = uninstallQueue ?: return
        val next = queue.peek() ?: return
        transient.value = transient.value.copy(
            uninstallProgress = queue.doneCount to queue.total
        )
        viewModelScope.launch {
            _events.emit(AppsEvent.RequestSystemUninstall(next))
        }
    }

    fun undoUninstall(token: AppUndoToken) {
        viewModelScope.launch {
            repository.undoUninstall(token).onSuccess {
                _events.emit(AppsEvent.ShowMessage("Restored ${token.removedApps.size} app(s)"))
            }
        }
    }

    /** W7.4 — share the base APK(s). Split apps warn first (see below). */
    fun shareApks(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        val all = uiState.value.allApps
        val splits = packageNames.mapNotNull { pkg ->
            val count = all.firstOrNull { it.packageName == pkg }?.splitCount ?: 0
            if (count > 0) pkg to count else null
        }.toMap()
        if (splits.isNotEmpty()) {
            transient.value = transient.value.copy(
                pendingShareSplits = ShareSplitInfo(packageNames, splits)
            )
            return
        }
        doShareApks(packageNames)
    }

    fun shareSelectedApks() {
        shareApks(transient.value.selectedPackages)
    }

    /** W7.4 — user accepted sharing only the base APK(s) despite splits. */
    fun confirmShareBase() {
        val targets = transient.value.pendingShareSplits?.targets ?: return
        transient.value = transient.value.copy(pendingShareSplits = null)
        doShareApks(targets)
    }

    fun dismissShareSplitDialog() {
        transient.value = transient.value.copy(pendingShareSplits = null)
    }

    private fun doShareApks(packageNames: Set<String>) {
        viewModelScope.launch {
            repository.prepareApkShare(packageNames) { label, fraction ->
                transient.value = transient.value.copy(
                    shareProgress = label to fraction
                )
            }.onSuccess { prep ->
                transient.value = transient.value.copy(shareProgress = null)
                _events.emit(AppsEvent.ShareApks(prep.uris, prep.fileNames))
            }.onFailure { err ->
                transient.value = transient.value.copy(shareProgress = null)
                _events.emit(AppsEvent.ShowMessage(err.message ?: "Could not prepare APK"))
            }
        }
    }

    fun backupSelected() {
        val pkgs = transient.value.selectedPackages.toList()
        if (pkgs.isEmpty()) return
        transient.value = transient.value.copy(selectedPackages = emptySet())
        backupPackages(pkgs.toSet())
    }

    /** W7.4 — open the Backup screen for these packages (e.g. from the split dialog). */
    fun backupPackages(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        viewModelScope.launch {
            _events.emit(AppsEvent.OpenBackupWithPackages(packageNames.toList()))
        }
    }

    /** W7.4 — detail-screen Backup button (same flow as the multi-select one). */
    fun backupSingle(packageName: String) {
        backupPackages(setOf(packageName))
    }

    /** W7.4 — the detail screen disables Launch when this is false. */
    fun canLaunch(packageName: String): Boolean = repository.canLaunch(packageName)

    fun openDetailFor(tab: AppDetailTab = AppDetailTab.OVERVIEW) {
        transient.value = transient.value.copy(detailTab = tab)
    }

    fun selectDetailTab(tab: AppDetailTab) {
        transient.value = transient.value.copy(detailTab = tab)
    }

    fun selectDetailNetwork(network: UsageNetworkFilter) {
        transient.value = transient.value.copy(detailDataNetwork = network)
    }

    fun togglePermission(packageName: String, permissionId: String, label: String) {
        viewModelScope.launch {
            repository.togglePermission(packageName, permissionId).onSuccess { granted ->
                _events.emit(
                    AppsEvent.ShowMessage(
                        "$label: ${if (granted) "Allowed" else "Denied"}"
                    )
                )
            }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refresh(simulateError = false)
        }
    }

    class Factory(private val repository: AppRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppsViewModel(repository) as T
        }
    }

}
