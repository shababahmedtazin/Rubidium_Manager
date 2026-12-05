package com.shabab.rubidium.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
import com.shabab.rubidium.domain.Formatters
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
}

data class AppsUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val searchQuery: String = "",
    val scopeTab: AppScopeTab = AppScopeTab.ALL,
    val selectedChipFilter: AppChipFilter? = null,
    val sortField: AppSortField = AppSortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val showSortSheet: Boolean = false,
    val selectedPackages: Set<String> = emptySet(),
    val pendingUninstallPackages: Set<String>? = null,
    val pendingClearCachePackage: String? = null,
    val detailTab: AppDetailTab = AppDetailTab.OVERVIEW,
    val detailDataNetwork: UsageNetworkFilter = UsageNetworkFilter.WIFI,
    val recentSearches: List<String> = listOf("Signal", "Firefox", "Termux")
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
        }

    val filteredApps: List<AppRecord>
        get() {
            val byScope = when (scopeTab) {
                AppScopeTab.USER -> allApps.filter { !it.isSystem }
                AppScopeTab.SYSTEM -> allApps.filter { it.isSystem }
                AppScopeTab.ALL -> allApps
            }

            val q = searchQuery.trim()
            val bySearch = if (q.isEmpty()) {
                byScope
            } else {
                byScope.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.packageName.contains(q, ignoreCase = true)
                }
            }

            val byChip = when (selectedChipFilter) {
                null -> bySearch
                AppChipFilter.LARGEST -> bySearch.sortedByDescending { it.totalSizeBytes }.take(20)
                AppChipFilter.NEWEST -> bySearch.sortedByDescending { it.updatedMillis }.take(20)
                AppChipFilter.TARGET_SDK -> bySearch.filter { it.targetSdk >= 35 }
                    .sortedByDescending { it.targetSdk }
                AppChipFilter.DEBUGGABLE -> bySearch.filter { it.isDebuggable }
            }

            if (sortField == AppSortField.NAME &&
                (selectedChipFilter == AppChipFilter.LARGEST ||
                    selectedChipFilter == AppChipFilter.NEWEST ||
                    selectedChipFilter == AppChipFilter.TARGET_SDK)
            ) {
                return if (sortDirection == SortDirection.ASC) byChip else byChip.reversed()
            }

            val comparator: Comparator<AppRecord> = when (sortField) {
                AppSortField.NAME -> compareBy { it.name.lowercase() }
                AppSortField.SIZE -> compareBy { it.totalSizeBytes }
                AppSortField.UPDATED -> compareBy { it.updatedMillis }
                AppSortField.TARGET_SDK -> compareBy { it.targetSdk }
                AppSortField.LAST_USED -> compareBy { it.lastUsedMillis }
            }
            return if (sortDirection == SortDirection.ASC) {
                byChip.sortedWith(comparator)
            } else {
                byChip.sortedWith(comparator.reversed())
            }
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
    val pendingClearCachePackage: String? = null,
    val detailTab: AppDetailTab = AppDetailTab.OVERVIEW,
    val detailDataNetwork: UsageNetworkFilter = UsageNetworkFilter.WIFI,
    val recentSearches: List<String> = listOf("Signal", "Firefox", "Termux")
)

class AppsViewModel(
    private val repository: AppRepository
) : ViewModel() {

    private val transient = MutableStateFlow(AppsTransient())
    private val _events = MutableSharedFlow<AppsEvent>()
    val events: SharedFlow<AppsEvent> = _events.asSharedFlow()

    val uiState: StateFlow<AppsUiState> = combine(
        repository.observeApps(),
        transient
    ) { appsState, trans ->
        val validPkgs = (appsState as? ResourceState.Success)?.data?.map { it.packageName }?.toSet() ?: emptySet()
        AppsUiState(
            appsState = appsState,
            searchQuery = trans.searchQuery,
            scopeTab = trans.scopeTab,
            selectedChipFilter = trans.chipFilter,
            sortField = trans.sortField,
            sortDirection = trans.sortDirection,
            showSortSheet = trans.showSortSheet,
            selectedPackages = trans.selectedPackages.intersect(validPkgs),
            pendingUninstallPackages = trans.pendingUninstall,
            pendingClearCachePackage = trans.pendingClearCachePackage,
            detailTab = trans.detailTab,
            detailDataNetwork = trans.detailDataNetwork,
            recentSearches = trans.recentSearches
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
        val next = if (transient.value.chipFilter == filter) null else filter
        transient.value = transient.value.copy(chipFilter = next)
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

    fun requestUninstall(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        transient.value = transient.value.copy(pendingUninstall = packageNames)
    }

    fun dismissUninstallDialog() {
        transient.value = transient.value.copy(pendingUninstall = null)
    }

    fun confirmUninstall(fromDetail: Boolean = false) {
        val targets = transient.value.pendingUninstall ?: return
        transient.value = transient.value.copy(pendingUninstall = null)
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

    fun undoUninstall(token: AppUndoToken) {
        viewModelScope.launch {
            repository.undoUninstall(token).onSuccess {
                _events.emit(AppsEvent.ShowMessage("Restored ${token.removedApps.size} app(s)"))
            }
        }
    }

    fun shareSelectedApks() {
        val pkgs = transient.value.selectedPackages
        if (pkgs.isEmpty()) return
        viewModelScope.launch {
            _events.emit(AppsEvent.ShowMessage("Prepared ${pkgs.size} APK bundle(s) for sharing"))
        }
    }

    fun backupSelected() {
        val pkgs = transient.value.selectedPackages.toList()
        if (pkgs.isEmpty()) return
        transient.value = transient.value.copy(selectedPackages = emptySet())
        viewModelScope.launch {
            _events.emit(AppsEvent.OpenBackupWithPackages(pkgs))
        }
    }

    fun openDetailFor(tab: AppDetailTab = AppDetailTab.OVERVIEW) {
        transient.value = transient.value.copy(detailTab = tab)
    }

    fun selectDetailTab(tab: AppDetailTab) {
        transient.value = transient.value.copy(detailTab = tab)
    }

    fun selectDetailNetwork(network: UsageNetworkFilter) {
        transient.value = transient.value.copy(detailDataNetwork = network)
    }

    fun requestClearCache(packageName: String) {
        transient.value = transient.value.copy(pendingClearCachePackage = packageName)
    }

    fun dismissClearCacheDialog() {
        transient.value = transient.value.copy(pendingClearCachePackage = null)
    }

    fun confirmClearCache() {
        val pkg = transient.value.pendingClearCachePackage ?: return
        transient.value = transient.value.copy(pendingClearCachePackage = null)
        clearAppCache(pkg)
    }

    fun clearAppCache(packageName: String) {
        viewModelScope.launch {
            repository.clearAppCache(packageName).onSuccess { freed ->
                _events.emit(
                    AppsEvent.ShowMessage(
                        if (freed > 0L) "Cleared estimated ${Formatters.formatBytes(freed)} cache"
                        else "Cache already empty"
                    )
                )
            }
        }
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

    fun openSystemAppInfo(appName: String) {
        viewModelScope.launch {
            _events.emit(AppsEvent.ShowMessage("Opened Android App Info for $appName"))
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
