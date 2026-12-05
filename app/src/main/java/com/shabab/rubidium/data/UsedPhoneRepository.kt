package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.BatteryDailyLogEntry
import com.shabab.rubidium.data.model.BatteryLogState
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import kotlinx.coroutines.flow.Flow

interface UsedPhoneRepository {
    fun observeSpecCheck(): Flow<ResourceState<SpecCheckSnapshot>>
    suspend fun selectSpecCatalogModel(modelCode: String?)
    suspend fun setSimulatedDetectedModelCode(modelCode: String?)
    suspend fun reportUnknownModel(modelCode: String): Result<String>
    suspend fun refreshSpecCheck(simulateError: Boolean = false)

    fun observeBatteryLog(): Flow<ResourceState<BatteryLogState>>
    suspend fun setDailySnapshotEnabled(enabled: Boolean)
    suspend fun captureDailySnapshot(): Result<BatteryDailyLogEntry>
    fun buildBatteryLogCsv(state: BatteryLogState): String
    suspend fun refreshBatteryLog(simulateError: Boolean = false)

    fun observeDataUsage(): Flow<ResourceState<DataUsageSnapshot>>
    suspend fun selectDataUsagePeriod(period: DataUsagePeriod)
    suspend fun updatePlanLimitGb(limitGb: Float)
    suspend fun updateBillingCycleDay(day: Int)
    suspend fun setPlanAlerts(alert80: Boolean, alert100: Boolean)
    suspend fun refreshDataUsage(simulateError: Boolean = false)

    fun observeConditionReport(): Flow<ResourceState<ConditionReportSnapshot>>
    suspend fun updateConditionQuestions(transform: (ConditionQuestionsInput) -> ConditionQuestionsInput)
    suspend fun setConditionIncludeImei(include: Boolean)
    suspend fun setConditionExportFormat(format: ConditionExportFormat)
    suspend fun refreshConditionReport(simulateError: Boolean = false)
}
