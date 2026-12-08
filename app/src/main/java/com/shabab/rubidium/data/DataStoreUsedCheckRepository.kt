package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.StepLedStatus
import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckEvaluator
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckPersistedState
import com.shabab.rubidium.data.model.UsedCheckReportSnapshot
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.data.model.UsedCheckStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.usedCheckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_used_check"
)

class DataStoreUsedCheckRepository(
    context: Context? = null
) : UsedCheckRepository {

    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val inMemoryFlow = MutableStateFlow(UsedCheckPersistedState())
    private val inMemoryReportFlow = MutableStateFlow<UsedCheckReportSnapshot?>(null)

    private object Keys {
        val STATE_JSON = stringPreferencesKey("used_check_state_json")
        val REPORT_JSON = stringPreferencesKey("used_check_report_json")
    }

    override val state: Flow<UsedCheckPersistedState> = if (appContext != null) {
        appContext.usedCheckDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val raw = prefs[Keys.STATE_JSON]
                if (raw.isNullOrBlank()) {
                    UsedCheckPersistedState()
                } else {
                    runCatching { json.decodeFromString<UsedCheckPersistedState>(raw) }
                        .getOrDefault(UsedCheckPersistedState())
                }
            }
    } else {
        inMemoryFlow
    }

    override fun observeReportSnapshot(): Flow<UsedCheckReportSnapshot?> = if (appContext != null) {
        appContext.usedCheckDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val raw = prefs[Keys.REPORT_JSON]
                if (raw.isNullOrBlank()) {
                    null
                } else {
                    runCatching { json.decodeFromString<UsedCheckReportSnapshot>(raw) }.getOrNull()
                }
            }
    } else {
        inMemoryReportFlow
    }

    override suspend fun saveReportSnapshot(snapshot: UsedCheckReportSnapshot) {
        val ctx = appContext
        if (ctx != null) {
            ctx.usedCheckDataStore.edit { prefs ->
                prefs[Keys.REPORT_JSON] = json.encodeToString(snapshot)
            }
        } else {
            inMemoryReportFlow.value = snapshot
        }
    }

    override fun observeResumeSummary(): Flow<UsedCheckResumeSummary?> = state.map { current ->
        computeResumeSummary(current)
    }

    override suspend fun setMode(mode: UsedCheckMode) {
        updateState { current ->
            val maxIdx = UsedCheckCatalog.stepsFor(mode).lastIndex
            current.copy(
                mode = mode,
                currentStepIndex = current.currentStepIndex.coerceIn(0, maxIdx),
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun startOrResume(mode: UsedCheckMode) {
        updateState { current ->
            val maxIdx = UsedCheckCatalog.stepsFor(mode).lastIndex
            current.copy(
                mode = mode,
                hasStarted = true,
                completedVerdict = false,
                currentStepIndex = current.currentStepIndex.coerceIn(0, maxIdx),
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun selectStep(stepIndex: Int) {
        updateState { current ->
            val maxIdx = UsedCheckCatalog.stepsFor(current.mode).lastIndex
            current.copy(
                hasStarted = true,
                completedVerdict = false,
                currentStepIndex = stepIndex.coerceIn(0, maxIdx),
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setCheckStatus(
        checkId: String,
        status: UsedCheckStatus,
        forMode: UsedCheckMode?
    ) {
        updateState { current ->
            val targetMode = forMode ?: current.mode
            val now = System.currentTimeMillis()
            if (targetMode == UsedCheckMode.BUYING) {
                val updated = current.buyingStatuses.toMutableMap().apply { put(checkId, status) }
                current.copy(
                    hasStarted = true,
                    buyingStatuses = updated,
                    updatedAtMillis = now
                )
            } else {
                val updated = current.sellingStatuses.toMutableMap().apply { put(checkId, status) }
                current.copy(
                    hasStarted = true,
                    sellingStatuses = updated,
                    updatedAtMillis = now
                )
            }
        }
    }

    override suspend fun setCheckNote(checkId: String, note: String) {
        updateState { current ->
            val updated = current.checkNotes.toMutableMap()
            val trimmed = note.trim().take(240)
            if (trimmed.isEmpty()) updated.remove(checkId) else updated[checkId] = trimmed
            current.copy(checkNotes = updated, updatedAtMillis = System.currentTimeMillis())
        }
    }

    override suspend fun setBoxImeiInput(raw: String) {
        updateState { current ->
            val clean = raw.filter { it.isDigit() || it == ' ' || it == '-' }.take(24)
            current.copy(
                hasStarted = true,
                boxImeiInput = clean,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun markImeiOnlineChecked(checked: Boolean) {
        updateState { current ->
            current.copy(
                hasStarted = true,
                imeiOnlineChecked = checked,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun saveImeiCheckers(urls: List<String>) {
        val cleaned = urls.map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(8)
        updateState { current ->
            current.copy(
                imeiCheckerUrls = cleaned.ifEmpty { UsedCheckPersistedState.DEFAULT_IMEI_CHECKERS },
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun addPhotoUri(uri: String) {
        val clean = uri.trim()
        if (clean.isEmpty()) return
        updateState { current ->
            if (clean in current.attachedPhotoUris || current.attachedPhotoUris.size >= 8) {
                current
            } else {
                current.copy(
                    hasStarted = true,
                    attachedPhotoUris = current.attachedPhotoUris + clean,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
        }
    }

    override suspend fun removePhotoUri(uri: String) {
        updateState { current ->
            current.copy(
                attachedPhotoUris = current.attachedPhotoUris.filterNot { it == uri },
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setInspectorNotes(notes: String) {
        updateState { current ->
            current.copy(
                inspectorNotes = notes.take(500),
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setIncludeImeiInReport(include: Boolean) {
        updateState { current ->
            current.copy(
                includeImeiInReport = include,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setExportFormat(format: ConditionExportFormat) {
        updateState { current ->
            current.copy(
                exportFormat = format,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun finishToVerdict() {
        updateState { current ->
            current.copy(
                hasStarted = true,
                completedVerdict = true,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun reopenStepsFromVerdict() {
        updateState { current ->
            current.copy(
                hasStarted = true,
                completedVerdict = false,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun markReportSaved(path: String) {
        updateState { current ->
            current.copy(
                lastSavedReportPath = path,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun resetRun() {
        updateState { current ->
            UsedCheckPersistedState(
                mode = current.mode,
                imeiCheckerUrls = current.imeiCheckerUrls,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    private suspend fun updateState(transform: (UsedCheckPersistedState) -> UsedCheckPersistedState) {
        val ctx = appContext
        if (ctx != null) {
            ctx.usedCheckDataStore.edit { prefs ->
                val prev = prefs[Keys.STATE_JSON]?.let { raw ->
                    runCatching { json.decodeFromString<UsedCheckPersistedState>(raw) }.getOrNull()
                } ?: UsedCheckPersistedState()
                val next = transform(prev)
                prefs[Keys.STATE_JSON] = json.encodeToString(next)
            }
        } else {
            inMemoryFlow.update(transform)
        }
    }

    companion object {
        fun computeResumeSummary(current: UsedCheckPersistedState): UsedCheckResumeSummary? {
            val steps = UsedCheckCatalog.stepsFor(current.mode)
            val statuses = current.statusesFor(current.mode)
            val allItems = steps.flatMap { it.items }
            val checkedCount = allItems.count { (statuses[it.id] ?: UsedCheckStatus.UNTESTED) != UsedCheckStatus.UNTESTED }
            val passedCount = allItems.count { statuses[it.id] == UsedCheckStatus.PASS }
            val hasActivity = current.hasStarted || checkedCount > 0 || current.boxImeiInput.isNotBlank() || current.attachedPhotoUris.isNotEmpty()
            if (!hasActivity || (current.completedVerdict && !current.lastSavedReportPath.isNullOrBlank())) {
                return null
            }
            val completedSteps = steps.count { step ->
                val led = UsedCheckEvaluator.stepLed(step, statuses)
                led == StepLedStatus.PASS || led == StepLedStatus.WARN || led == StepLedStatus.FAIL
            }
            return UsedCheckResumeSummary(
                mode = current.mode,
                completedSteps = completedSteps,
                totalSteps = steps.size,
                passedChecks = passedCount,
                totalChecks = allItems.size,
                atVerdict = current.completedVerdict
            )
        }
    }
}
