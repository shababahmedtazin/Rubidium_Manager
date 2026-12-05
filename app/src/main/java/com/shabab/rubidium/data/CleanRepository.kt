package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.data.model.StorageInsightNode
import kotlinx.coroutines.flow.Flow

interface CleanRepository {
    fun observeCategories(): Flow<ResourceState<List<CleanCategory>>>
    fun observeSuggestions(): Flow<List<SmartCleanSuggestion>>
    fun observeInsights(): Flow<List<StorageInsightNode>>
    fun observeAutoClean(): Flow<AutoCleanConfig>
    fun runScan(stepDelayMs: Long = 165L): Flow<CleanPhase>
    fun runClean(selectedIds: Set<CleanCategoryId>, stepDelayMs: Long = 110L): Flow<CleanPhase>
    suspend fun setCategoryEnabled(id: CleanCategoryId, enabled: Boolean)
    suspend fun undoLastClean(token: CleanUndoToken): Result<Unit>
    suspend fun dismissSuggestion(id: String)
    suspend fun restoreSuggestions()
    suspend fun applySuggestion(id: String): Result<String>
    suspend fun updateAutoClean(transform: (AutoCleanConfig) -> AutoCleanConfig)
    suspend fun refresh(simulateError: Boolean = false)
}
