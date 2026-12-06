package com.shabab.rubidium.ui.usedphone

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.model.BatterySessionRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.history.RealBatteryHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * W9.3 — Battery history ViewModel.
 *
 * Wraps [RealBatteryHistoryRepository]. Delete and Clear-history keep
 * the deleted rows in memory so Undo can restore them with their
 * original ids; the rows are forgotten once a new delete/clear happens
 * or the screen is left (process-scoped Undo, like the Files trash
 * flow — it is not persisted across a restart).
 */
class BatteryHistoryViewModel(
    context: Context,
    private val repository: RealBatteryHistoryRepository =
        RealBatteryHistoryRepository(context)
) : ViewModel() {

    val state: StateFlow<ResourceState<List<BatterySessionRecord>>> =
        repository.observeSessions()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    /** Rows deleted by the last delete/clear, awaiting Undo (null = none). */
    private var deletedRows: List<BatterySessionEntity>? = null

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.refresh() }
        }
    }

    /** Deletes one session; returns true when a row was deleted. */
    fun deleteSession(id: String, onDeleted: (Int) -> Unit) {
        val sessionId = id.toLongOrNull() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val row = runCatching { repository.deleteSession(sessionId) }.getOrNull()
            if (row != null) {
                deletedRows = listOf(row)
                onDeleted(1)
            }
        }
    }

    /** Deletes every session; the count is reported for the snackbar. */
    fun clearAll(onCleared: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val rows = runCatching { repository.clearAllSessions() }.getOrDefault(emptyList())
            if (rows.isNotEmpty()) {
                deletedRows = rows
                onCleared(rows.size)
            }
        }
    }

    /** Restores the rows deleted by the last delete/clear, if any. */
    fun undoDelete() {
        val rows = deletedRows ?: return
        deletedRows = null
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.restoreSessions(rows) }
        }
    }

    class Factory(
        private val context: Context,
        private val repository: RealBatteryHistoryRepository =
            RealBatteryHistoryRepository(context)
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BatteryHistoryViewModel::class.java)) {
                return BatteryHistoryViewModel(context = context, repository = repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
        }
    }
}
