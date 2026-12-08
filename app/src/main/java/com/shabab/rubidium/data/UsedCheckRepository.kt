package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckPersistedState
import com.shabab.rubidium.data.model.UsedCheckReportSnapshot
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.data.model.UsedCheckStatus
import kotlinx.coroutines.flow.Flow

interface UsedCheckRepository {
    val state: Flow<UsedCheckPersistedState>
    fun observeResumeSummary(): Flow<UsedCheckResumeSummary?>
    suspend fun setMode(mode: UsedCheckMode)
    suspend fun startOrResume(mode: UsedCheckMode)
    suspend fun selectStep(stepIndex: Int)
    suspend fun setCheckStatus(checkId: String, status: UsedCheckStatus, forMode: UsedCheckMode? = null)
    suspend fun setCheckNote(checkId: String, note: String)
    suspend fun setBoxImeiInput(raw: String)
    suspend fun markImeiOnlineChecked(checked: Boolean)
    suspend fun saveImeiCheckers(urls: List<String>)
    suspend fun addPhotoUri(uri: String)
    suspend fun removePhotoUri(uri: String)
    suspend fun setInspectorNotes(notes: String)
    suspend fun setIncludeImeiInReport(include: Boolean)
    suspend fun setExportFormat(format: ConditionExportFormat)
    suspend fun finishToVerdict()
    suspend fun reopenStepsFromVerdict()
    /** W10.4 — the completed report snapshot (Buyer's report source). */
    suspend fun saveReportSnapshot(snapshot: UsedCheckReportSnapshot)
    fun observeReportSnapshot(): Flow<UsedCheckReportSnapshot?>
    suspend fun markReportSaved(path: String)
    suspend fun resetRun()
}
