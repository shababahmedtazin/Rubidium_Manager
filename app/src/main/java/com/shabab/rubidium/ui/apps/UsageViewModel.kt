package com.shabab.rubidium.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.UsageNetworkFilter
import com.shabab.rubidium.data.model.UsagePeriod
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UsageAppMetric(
    val app: AppRecord,
    val displayValue: Float,
    val progress: Float
)

data class UsageUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val usageAccessGranted: Boolean = true,
    val period: UsagePeriod = UsagePeriod.TODAY,
    val networkFilter: UsageNetworkFilter = UsageNetworkFilter.WIFI,
    /** W7.3 — Android hides per-app mobile data on this phone. */
    val mobileDataLimited: Boolean = false
) {
    private val allApps: List<AppRecord>
        get() = (appsState as? ResourceState.Success)?.data ?: emptyList()

    val batteryLeaderboard: List<UsageAppMetric>
        get() {
            val ranked = allApps
                .map { app ->
                    val raw = when (period) {
                        UsagePeriod.TODAY -> app.batteryPercentToday
                        UsagePeriod.WEEK -> if (app.battery7d.isNotEmpty()) {
                            app.battery7d.sum() / app.battery7d.size
                        } else {
                            0f
                        }
                        // W7.3 — real 30-day average; fall back to the 7-day
                        // average when the 30-day series is not loaded yet.
                        UsagePeriod.MONTH -> if (app.battery30d.isNotEmpty()) {
                            app.battery30d.sum() / app.battery30d.size
                        } else if (app.battery7d.isNotEmpty()) {
                            app.battery7d.sum() / app.battery7d.size
                        } else {
                            0f
                        }
                    }
                    app to raw
                }
                .sortedByDescending { it.second }
                .take(10)
            val max = (ranked.firstOrNull()?.second ?: 1f).coerceAtLeast(1f)
            return ranked.map { (app, value) ->
                UsageAppMetric(app = app, displayValue = value, progress = (value / max).coerceIn(0.05f, 1f))
            }
        }

    val dataLeaderboard: List<UsageAppMetric>
        get() {
            val ranked = allApps
                .map { app ->
                    val base = when (networkFilter) {
                        UsageNetworkFilter.WIFI -> when (period) {
                            UsagePeriod.TODAY -> app.wifiMbToday
                            UsagePeriod.WEEK -> app.wifi30dMb.takeLast(7).sum()
                            UsagePeriod.MONTH -> app.wifi30dMb.sum()
                        }
                        UsageNetworkFilter.MOBILE -> when (period) {
                            UsagePeriod.TODAY -> app.mobileMbToday
                            UsagePeriod.WEEK -> app.mobile30dMb.takeLast(7).sum()
                            UsagePeriod.MONTH -> app.mobile30dMb.sum()
                        }
                    }
                    app to base
                }
                .filter { it.second > 0.5f }
                .sortedByDescending { it.second }
                .take(10)
            val max = (ranked.firstOrNull()?.second ?: 1f).coerceAtLeast(1f)
            return ranked.map { (app, value) ->
                UsageAppMetric(app = app, displayValue = value, progress = (value / max).coerceIn(0.05f, 1f))
            }
        }
}

class UsageViewModel(
    private val repository: AppRepository
) : ViewModel() {

    private val periodFlow = MutableStateFlow(UsagePeriod.TODAY)
    private val networkFlow = MutableStateFlow(UsageNetworkFilter.WIFI)
    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<UsageUiState> = combine(
        repository.observeApps(),
        repository.observeUsageAccessGranted(),
        repository.observeMobileDataLimited(),
        periodFlow,
        networkFlow
    ) { apps, granted, mobileLimited, period, net ->
        UsageUiState(
            appsState = apps,
            usageAccessGranted = granted,
            period = period,
            networkFilter = net,
            mobileDataLimited = mobileLimited
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UsageUiState()
    )

    fun selectPeriod(period: UsagePeriod) {
        periodFlow.value = period
    }

    fun selectNetwork(network: UsageNetworkFilter) {
        networkFlow.value = network
    }

    fun grantUsageAccess() {
        viewModelScope.launch {
            repository.setUsageAccessGranted(true)
            _events.emit("Usage access granted")
        }
    }

    fun toggleUsageAccess() {
        val next = !uiState.value.usageAccessGranted
        viewModelScope.launch {
            repository.setUsageAccessGranted(next)
            _events.emit(if (next) "Usage access active" else "Usage access revoked")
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
            return UsageViewModel(repository) as T
        }
    }
}
