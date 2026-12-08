package com.shabab.rubidium.data

import kotlinx.coroutines.flow.Flow

data class ResumeEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val route: String,
    /** W9.5 — when the underlying progress was last touched; drives the 14-day expiry. */
    val updatedAtMillis: Long = 0L
)

interface ResumeRepository {
    fun observeResume(): Flow<ResumeEntry?>
}
