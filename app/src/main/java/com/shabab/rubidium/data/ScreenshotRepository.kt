package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.ScreenshotUndoToken
import kotlinx.coroutines.flow.Flow

interface ScreenshotRepository {
    fun observeScreenshots(): Flow<ResourceState<List<ScreenshotItem>>>
    suspend fun deleteScreenshots(ids: Set<String>): Result<ScreenshotUndoToken>
    suspend fun undoDelete(token: ScreenshotUndoToken): Result<Unit>
    suspend fun moveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int>
    suspend fun autoOrganizeAll(): Result<Map<ScreenshotAlbum, Int>>
    suspend fun restoreSamples()
    suspend fun refresh(simulateError: Boolean = false)
}
