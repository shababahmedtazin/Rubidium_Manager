package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import kotlinx.coroutines.flow.Flow

interface SystemRepository {
    fun observeSystem(
        samplingRate: SamplingRate,
        isPaused: Boolean
    ): Flow<ResourceState<SystemSnapshot>>

    suspend fun setGovernor(governor: CpuGovernor)
    suspend fun setNetworkTransport(transport: NetworkTransport)
    suspend fun cycleThermalOverride()
    suspend fun simulateError()
    suspend fun recover()
}
