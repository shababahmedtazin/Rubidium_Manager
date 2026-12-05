package com.shabab.rubidium.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class ResumeEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val route: String
)

interface ResumeRepository {
    fun observeResume(): Flow<ResumeEntry?>
}

class FakeResumeRepository : ResumeRepository {
    override fun observeResume(): Flow<ResumeEntry?> = flowOf(null)
}
