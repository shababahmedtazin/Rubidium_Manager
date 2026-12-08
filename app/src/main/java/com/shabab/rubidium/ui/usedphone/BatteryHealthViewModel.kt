package com.shabab.rubidium.ui.usedphone

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.health.RealBatteryHealthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * W9.3 — Battery health ViewModel.
 *
 * Wraps [RealBatteryHealthRepository]: the health snapshot (OS-reported
 * or session-estimated) and the user-entered rated capacity from the
 * "Add rated capacity" button. An invalid capacity is ignored by the
 * store, never persisted.
 */
class BatteryHealthViewModel(
    context: Context,
    private val repository: RealBatteryHealthRepository =
        RealBatteryHealthRepository(context)
) : ViewModel() {

    val state: StateFlow<ResourceState<BatteryHealthSnapshot>> =
        repository.observeBatteryHealth()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.refresh() }
        }
    }

    fun setRatedCapacityMah(mah: Int?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.setRatedCapacityMah(mah) }
        }
    }

    class Factory(
        private val context: Context,
        private val repository: RealBatteryHealthRepository =
            RealBatteryHealthRepository(context)
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BatteryHealthViewModel::class.java)) {
                return BatteryHealthViewModel(context = context, repository = repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
        }
    }
}
