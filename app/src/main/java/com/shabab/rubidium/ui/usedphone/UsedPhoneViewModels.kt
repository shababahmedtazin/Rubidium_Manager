package com.shabab.rubidium.ui.usedphone

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.BackGlassCondition
import com.shabab.rubidium.data.model.BatteryLogState
import com.shabab.rubidium.data.model.BodyCondition
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.ConditionWizardStep
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.ResaleCurrency
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenCondition
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import com.shabab.rubidium.data.model.UsageNetworkFilter
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SpecCheckViewModel(
    private val repository: UsedPhoneRepository
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    /** W10.4 — prefilled "Report model" text (model code + detected values, no IMEI). */
    private val _shareEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val shareEvents: SharedFlow<String> = _shareEvents.asSharedFlow()

    val uiState: StateFlow<ResourceState<SpecCheckSnapshot>> = repository.observeSpecCheck()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    fun selectCatalogModel(modelCode: String?) {
        viewModelScope.launch {
            repository.selectSpecCatalogModel(modelCode)
        }
    }

    fun setSimulatedDetectedModelCode(modelCode: String?) {
        viewModelScope.launch {
            repository.setSimulatedDetectedModelCode(modelCode)
        }
    }

    fun reportUnknownModel(modelCode: String) {
        viewModelScope.launch {
            val result = repository.reportUnknownModel(modelCode)
            result.onSuccess { text ->
                _shareEvents.emit(text)
                _events.emit("Report prepared — share to send it")
            }.onFailure { _events.emit("Unable to report model") }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refreshSpecCheck(simulateError = false)
        }
    }

    class Factory(private val repository: UsedPhoneRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SpecCheckViewModel(repository) as T
        }
    }
}

class BatteryLogViewModel(
    private val repository: UsedPhoneRepository
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<ResourceState<BatteryLogState>> = repository.observeBatteryLog()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    fun setDailySnapshotEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDailySnapshotEnabled(enabled)
            _events.emit(
                if (enabled) "Daily battery snapshot enabled" else "Daily battery snapshot paused"
            )
        }
    }

    fun captureDailySnapshot() {
        viewModelScope.launch {
            repository.captureDailySnapshot()
                .onSuccess { entry ->
                    val capacityText = entry.estimatedCapacityMah
                        ?.let { " · $it mAh (Estimated)" }.orEmpty()
                    _events.emit("Logged ${entry.dateLabel} snapshot$capacityText")
                }
                .onFailure {
                    _events.emit("Unable to log daily snapshot")
                }
        }
    }

    fun buildCsv(state: BatteryLogState): String = repository.buildBatteryLogCsv(state)

    fun retry() {
        viewModelScope.launch {
            repository.refreshBatteryLog(simulateError = false)
        }
    }

    class Factory(private val repository: UsedPhoneRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BatteryLogViewModel(repository) as T
        }
    }
}

data class DataUsageAppRank(
    val app: AppRecord,
    val usedMb: Float,
    val progress: Float
)

data class DataUsageUiState(
    val usageState: ResourceState<DataUsageSnapshot> = ResourceState.Loading,
    val usageAccessGranted: Boolean = true,
    val networkFilter: UsageNetworkFilter = UsageNetworkFilter.MOBILE,
    val rankedApps: List<DataUsageAppRank> = emptyList(),
    val limitInput: String = "50"
)

class DataUsageViewModel(
    private val usedPhoneRepository: UsedPhoneRepository,
    private val appRepository: AppRepository
) : ViewModel() {

    private val networkFilterFlow = MutableStateFlow(UsageNetworkFilter.MOBILE)
    private val limitInputFlow = MutableStateFlow("50")
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<DataUsageUiState> = combine(
        usedPhoneRepository.observeDataUsage(),
        appRepository.observeApps(),
        appRepository.observeUsageAccessGranted(),
        networkFilterFlow,
        limitInputFlow
    ) { usageRes, appsRes, granted, network, limitText ->
        val snapshot = (usageRes as? ResourceState.Success)?.data
        val apps = (appsRes as? ResourceState.Success)?.data.orEmpty()
        val ranked = if (snapshot != null && apps.isNotEmpty()) {
            computeAppRanking(apps, snapshot, network)
        } else {
            emptyList()
        }
        DataUsageUiState(
            usageState = usageRes,
            usageAccessGranted = granted,
            networkFilter = network,
            rankedApps = ranked,
            limitInput = limitText
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DataUsageUiState()
    )

    fun selectPeriod(period: DataUsagePeriod) {
        viewModelScope.launch {
            usedPhoneRepository.selectDataUsagePeriod(period)
        }
    }

    fun selectNetwork(network: UsageNetworkFilter) {
        networkFilterFlow.value = network
    }

    fun updateLimitInput(raw: String) {
        val cleaned = raw.filter { it.isDigit() || it == '.' }.take(6)
        limitInputFlow.value = cleaned
        val parsed = cleaned.toFloatOrNull()
        if (parsed != null && parsed >= 1f) {
            viewModelScope.launch {
                usedPhoneRepository.updatePlanLimitGb(parsed)
            }
        }
    }

    fun applyLimitPreset(limitGb: Float) {
        val text = if (limitGb % 1f == 0f) limitGb.toInt().toString() else limitGb.toString()
        limitInputFlow.value = text
        viewModelScope.launch {
            usedPhoneRepository.updatePlanLimitGb(limitGb)
            _events.emit("Monthly limit set to ${text} GB")
        }
    }

    fun adjustBillingCycleDay(delta: Int) {
        val current = (uiState.value.usageState as? ResourceState.Success)?.data?.plan?.billingCycleDay ?: 1
        val next = (current + delta).coerceIn(1, 28)
        setBillingCycleDay(next)
    }

    fun setBillingCycleDay(day: Int) {
        viewModelScope.launch {
            usedPhoneRepository.updateBillingCycleDay(day)
        }
    }

    fun setAlert80(enabled: Boolean) {
        val current100 = (uiState.value.usageState as? ResourceState.Success)?.data?.plan?.alertAt100Percent ?: true
        viewModelScope.launch {
            usedPhoneRepository.setPlanAlerts(alert80 = enabled, alert100 = current100)
        }
    }

    fun setAlert100(enabled: Boolean) {
        val current80 = (uiState.value.usageState as? ResourceState.Success)?.data?.plan?.alertAt80Percent ?: true
        viewModelScope.launch {
            usedPhoneRepository.setPlanAlerts(alert80 = current80, alert100 = enabled)
        }
    }

    fun toggleUsageAccess() {
        val next = !uiState.value.usageAccessGranted
        viewModelScope.launch {
            appRepository.setUsageAccessGranted(next)
            _events.emit(if (next) "Usage access active" else "Usage access revoked")
        }
    }

    fun grantUsageAccess() {
        viewModelScope.launch {
            appRepository.setUsageAccessGranted(true)
            _events.emit("Usage access granted")
        }
    }

    fun retry() {
        viewModelScope.launch {
            usedPhoneRepository.refreshDataUsage(simulateError = false)
        }
    }

    private fun computeAppRanking(
        apps: List<AppRecord>,
        snapshot: DataUsageSnapshot,
        network: UsageNetworkFilter
    ): List<DataUsageAppRank> {
        // W9.4 — the W7.3 per-app series covers the last 30 days, so the
        // CYCLE / MONTH windows take only the days actually elapsed in
        // the cycle / month (the old code used the fake's hardcoded
        // takeLast(19) for CYCLE and summed the whole 30-day series for
        // MONTH, overstating a young month). The series itself caps the
        // window at 30 days: a cycle that started 31 days ago loses its
        // oldest day (see docs/blockers.md, W9.4).
        val period = snapshot.period
        val scored = apps.map { app ->
            val mb = when (network) {
                UsageNetworkFilter.WIFI -> when (period) {
                    DataUsagePeriod.TODAY -> app.wifiMbToday
                    DataUsagePeriod.DAYS_7 -> app.wifi30dMb.takeLast(7).sum()
                    DataUsagePeriod.MONTH -> app.wifi30dMb.takeLast(snapshot.monthDaysElapsed.coerceIn(1, 30)).sum()
                    DataUsagePeriod.CYCLE -> app.wifi30dMb.takeLast(snapshot.cycleDaysElapsed.coerceIn(1, 30)).sum()
                }
                UsageNetworkFilter.MOBILE -> when (period) {
                    DataUsagePeriod.TODAY -> app.mobileMbToday
                    DataUsagePeriod.DAYS_7 -> app.mobile30dMb.takeLast(7).sum()
                    DataUsagePeriod.MONTH -> app.mobile30dMb.takeLast(snapshot.monthDaysElapsed.coerceIn(1, 30)).sum()
                    DataUsagePeriod.CYCLE -> app.mobile30dMb.takeLast(snapshot.cycleDaysElapsed.coerceIn(1, 30)).sum()
                }
            }
            app to mb
        }
            .filter { it.second > 0.5f }
            .sortedByDescending { it.second }
            .take(10)
        val maxMb = (scored.firstOrNull()?.second ?: 1f).coerceAtLeast(1f)
        return scored.map { (app, mb) ->
            DataUsageAppRank(
                app = app,
                usedMb = mb,
                progress = (mb / maxMb).coerceIn(0.05f, 1f)
            )
        }
    }

    class Factory(
        private val usedPhoneRepository: UsedPhoneRepository,
        private val appRepository: AppRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DataUsageViewModel(usedPhoneRepository, appRepository) as T
        }
    }
}

class ConditionReportViewModel(
    private val repository: UsedPhoneRepository
) : ViewModel() {

    private val _currentStep = MutableStateFlow(ConditionWizardStep.OVERVIEW)
    val currentStep: StateFlow<ConditionWizardStep> = _currentStep.asStateFlow()

    private val _lastSavedFile = MutableStateFlow<File?>(null)
    val lastSavedFile: StateFlow<File?> = _lastSavedFile.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<ResourceState<ConditionReportSnapshot>> = repository.observeConditionReport()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    fun goToStep(step: ConditionWizardStep) {
        _currentStep.value = step
    }

    fun nextStep() {
        val nextOrdinal = (_currentStep.value.ordinal + 1).coerceAtMost(ConditionWizardStep.entries.lastIndex)
        _currentStep.value = ConditionWizardStep.entries[nextOrdinal]
    }

    fun prevStep(): Boolean {
        val current = _currentStep.value
        if (current.ordinal > 0) {
            _currentStep.value = ConditionWizardStep.entries[current.ordinal - 1]
            return true
        }
        return false
    }

    fun setScreenCondition(condition: ScreenCondition) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(screen = condition) }
        }
    }

    fun setBodyCondition(condition: BodyCondition) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(body = condition) }
        }
    }

    fun setBackGlassCondition(condition: BackGlassCondition) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(backGlass = condition) }
        }
    }

    fun setButtonsAllWorking(allWorking: Boolean) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(buttonsAllWorking = allWorking) }
        }
    }

    fun setHasBox(hasBox: Boolean) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(hasBox = hasBox) }
        }
    }

    fun setHasCharger(hasCharger: Boolean) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(hasCharger = hasCharger) }
        }
    }

    fun adjustWarrantyMonths(delta: Int) {
        viewModelScope.launch {
            repository.updateConditionQuestions {
                it.copy(warrantyMonthsLeft = (it.warrantyMonthsLeft + delta).coerceIn(0, 36))
            }
        }
    }

    fun setPurchaseDateIso(dateIso: String) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(purchaseDateIso = dateIso.take(10)) }
        }
    }

    fun setOriginalPriceInput(price: String) {
        val cleaned = price.filter { it.isDigit() || it == '.' || it == ',' }.take(10)
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(originalPriceInput = cleaned) }
        }
    }

    fun setCurrency(currency: ResaleCurrency) {
        viewModelScope.launch {
            repository.updateConditionQuestions { it.copy(currency = currency) }
        }
    }

    fun setIncludeImei(include: Boolean) {
        viewModelScope.launch {
            repository.setConditionIncludeImei(include)
        }
    }

    fun setExportFormat(format: ConditionExportFormat) {
        viewModelScope.launch {
            repository.setConditionExportFormat(format)
        }
    }

    fun saveReport(context: Context, snapshot: ConditionReportSnapshot) {
        viewModelScope.launch {
            ConditionReportExporter.saveConditionReport(context, snapshot)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    _events.emit("Saved ${snapshot.exportFormat.label}: ${file.name}")
                }
                .onFailure {
                    _events.emit("Unable to save report")
                }
        }
    }

    fun shareReport(context: Context, snapshot: ConditionReportSnapshot) {
        viewModelScope.launch {
            ConditionReportExporter.shareConditionReport(context, snapshot)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    _events.emit("Prepared ${snapshot.exportFormat.label} share: ${file.name}")
                }
                .onFailure {
                    _events.emit("Unable to share report")
                }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refreshConditionReport(simulateError = false)
        }
    }

    class Factory(private val repository: UsedPhoneRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ConditionReportViewModel(repository) as T
        }
    }
}
