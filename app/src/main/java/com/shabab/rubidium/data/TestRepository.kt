package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.TestResult
import kotlinx.coroutines.flow.Flow

interface TestRepository {
    fun observeSuiteState(): Flow<HardwareTestSuiteState>
    fun isTestSupported(testId: String): Boolean
    suspend fun saveResult(result: TestResult)
    suspend fun recordCompletedWizardRun(results: List<TestResult>)
    suspend fun resetAllResults()
    fun buildDiagnosticReport(state: HardwareTestSuiteState): String
}
