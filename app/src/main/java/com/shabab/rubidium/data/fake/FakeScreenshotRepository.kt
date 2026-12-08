package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.ScreenshotUndoToken
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeScreenshotRepository : ScreenshotRepository {

    private var currentItems: List<ScreenshotItem> = buildSeedScreenshots()
    private val screenshotsState = MutableStateFlow<ResourceState<List<ScreenshotItem>>>(
        ResourceState.Success(currentItems)
    )
    private val undoMap = mutableMapOf<String, List<ScreenshotItem>>()

    override fun observeScreenshots(): Flow<ResourceState<List<ScreenshotItem>>> =
        screenshotsState.asStateFlow()

    override suspend fun deleteScreenshots(ids: Set<String>): Result<ScreenshotUndoToken> {
        if (ids.isEmpty()) return Result.failure(IllegalArgumentException("No items selected"))
        val removed = currentItems.filter { it.id in ids }
        if (removed.isEmpty()) return Result.failure(IllegalArgumentException("Items not found"))
        val tokenId = UUID.randomUUID().toString()
        undoMap[tokenId] = currentItems
        currentItems = currentItems.filterNot { it.id in ids }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(ScreenshotUndoToken(tokenId, removed))
    }

    override suspend fun undoDelete(token: ScreenshotUndoToken): Result<Unit> {
        val snapshot = undoMap.remove(token.id)
            ?: return Result.failure(IllegalStateException("Undo expired"))
        currentItems = snapshot
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(Unit)
    }

    override suspend fun moveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int> {
        if (ids.isEmpty()) return Result.failure(IllegalArgumentException("No items selected"))
        var moved = 0
        currentItems = currentItems.map { item ->
            if (item.id in ids) {
                moved++
                item.copy(album = album)
            } else item
        }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(moved)
    }

    override suspend fun autoOrganizeAll(): Result<Map<ScreenshotAlbum, Int>> {
        // W8.5 — the seeds are already in their albums (album matches the
        // filename), so nothing moves; the ViewModel reports "Already
        // organized" for an empty map.
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(emptyMap())
    }

    override suspend fun restoreSamples() {
        currentItems = buildSeedScreenshots()
        screenshotsState.value = ResourceState.Success(currentItems)
    }

    override suspend fun refresh(simulateError: Boolean) {
        screenshotsState.value = ResourceState.Loading
        delay(220L)
        if (simulateError) {
            screenshotsState.value = ResourceState.Error("Could not scan Pictures/Screenshots directory.")
        } else {
            screenshotsState.value = ResourceState.Success(currentItems)
        }
    }

    private fun buildSeedScreenshots(): List<ScreenshotItem> {
        val now = 1742000000000L
        val day = 86_400_000L
        val kb = 1024L
        val mb = 1024L * 1024L

        return listOf(
            // Duplicate Stack 1 (3 copies - Chat receipt/conversation)
            ScreenshotItem(
                id = "ss_01",
                title = "Screenshot_Chat_Thread_01.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 2L * mb + 420L * kb,
                capturedMillis = now - 2 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.56f,
                duplicateGroupId = "dup_chat_1",
                qualityScore = 96,
                visualSeed = 11,
                hasNotificationBanner = false
            ),
            ScreenshotItem(
                id = "ss_02",
                title = "Screenshot_Chat_Thread_01_crop.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 2L * mb + 380L * kb,
                capturedMillis = now - 2 * day + 60_000L,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.56f,
                duplicateGroupId = "dup_chat_1",
                qualityScore = 71,
                visualSeed = 11,
                hasNotificationBanner = true
            ),
            ScreenshotItem(
                id = "ss_03",
                title = "Screenshot_Chat_Thread_01_fwd.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 2L * mb + 110L * kb,
                capturedMillis = now - 1 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.56f,
                duplicateGroupId = "dup_chat_1",
                qualityScore = 64,
                visualSeed = 11,
                hasNotificationBanner = true
            ),

            // Banking single
            ScreenshotItem(
                id = "ss_04",
                title = "Screenshot_Wire_Receipt.png",
                album = ScreenshotAlbum.BANKING,
                sizeBytes = 1L * mb + 840L * kb,
                capturedMillis = now - 4 * day,
                widthPx = 1080,
                heightPx = 2340,
                aspectRatio = 0.68f,
                qualityScore = 94,
                visualSeed = 22
            ),

            // Duplicate Stack 2 (3 copies - Social recipe card)
            ScreenshotItem(
                id = "ss_05",
                title = "Screenshot_Feed_Recipe_A.png",
                album = ScreenshotAlbum.SOCIAL,
                sizeBytes = 3L * mb + 150L * kb,
                capturedMillis = now - 7 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.52f,
                duplicateGroupId = "dup_social_2",
                qualityScore = 95,
                visualSeed = 33
            ),
            ScreenshotItem(
                id = "ss_06",
                title = "Screenshot_Feed_Recipe_B.png",
                album = ScreenshotAlbum.SOCIAL,
                sizeBytes = 3L * mb + 90L * kb,
                capturedMillis = now - 7 * day + 45_000L,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.52f,
                duplicateGroupId = "dup_social_2",
                qualityScore = 76,
                visualSeed = 33,
                hasNotificationBanner = true
            ),
            ScreenshotItem(
                id = "ss_07",
                title = "Screenshot_Feed_Recipe_C.png",
                album = ScreenshotAlbum.SOCIAL,
                sizeBytes = 2L * mb + 880L * kb,
                capturedMillis = now - 6 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.52f,
                duplicateGroupId = "dup_social_2",
                qualityScore = 68,
                visualSeed = 33
            ),

            // Games HUD (wide aspect)
            ScreenshotItem(
                id = "ss_08",
                title = "Screenshot_Apex_Victory.png",
                album = ScreenshotAlbum.GAMES,
                sizeBytes = 4L * mb + 610L * kb,
                capturedMillis = now - 3 * day,
                widthPx = 2400,
                heightPx = 1080,
                aspectRatio = 0.78f,
                qualityScore = 93,
                visualSeed = 44
            ),

            // Similar Pair 1 (Chat scroll captures)
            ScreenshotItem(
                id = "ss_09",
                title = "Screenshot_Flight_Convo_Top.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 1L * mb + 920L * kb,
                capturedMillis = now - 9 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.58f,
                similarGroupId = "sim_chat_1",
                qualityScore = 91,
                visualSeed = 51
            ),
            ScreenshotItem(
                id = "ss_10",
                title = "Screenshot_Flight_Convo_Mid.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 1L * mb + 960L * kb,
                capturedMillis = now - 9 * day + 15_000L,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.58f,
                similarGroupId = "sim_chat_1",
                qualityScore = 84,
                visualSeed = 52,
                hasNotificationBanner = true
            ),

            // Junk accidental lockscreen / volume slider shots
            ScreenshotItem(
                id = "ss_11",
                title = "Screenshot_Lockscreen_Pocket.png",
                album = ScreenshotAlbum.OTHER,
                sizeBytes = 1L * mb + 410L * kb,
                capturedMillis = now - 11 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.64f,
                isJunk = true,
                qualityScore = 32,
                visualSeed = 63,
                hasNotificationBanner = true
            ),
            ScreenshotItem(
                id = "ss_12",
                title = "Screenshot_Volume_Overlay.png",
                album = ScreenshotAlbum.OTHER,
                sizeBytes = 980L * kb,
                capturedMillis = now - 14 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.62f,
                isJunk = true,
                qualityScore = 28,
                visualSeed = 64
            ),

            // Duplicate Stack 3 (2 copies - Banking card setup)
            ScreenshotItem(
                id = "ss_13",
                title = "Screenshot_Vault_IBAN_1.png",
                album = ScreenshotAlbum.BANKING,
                sizeBytes = 1L * mb + 720L * kb,
                capturedMillis = now - 16 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.66f,
                duplicateGroupId = "dup_bank_3",
                qualityScore = 97,
                visualSeed = 71
            ),
            ScreenshotItem(
                id = "ss_14",
                title = "Screenshot_Vault_IBAN_2.png",
                album = ScreenshotAlbum.BANKING,
                sizeBytes = 1L * mb + 690L * kb,
                capturedMillis = now - 16 * day + 20_000L,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.66f,
                duplicateGroupId = "dup_bank_3",
                qualityScore = 72,
                visualSeed = 71,
                hasNotificationBanner = true
            ),

            // Similar Pair 2 (Social story)
            ScreenshotItem(
                id = "ss_15",
                title = "Screenshot_Design_Reel_1.png",
                album = ScreenshotAlbum.SOCIAL,
                sizeBytes = 2L * mb + 950L * kb,
                capturedMillis = now - 22 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.50f,
                similarGroupId = "sim_social_2",
                qualityScore = 90,
                visualSeed = 81
            ),
            ScreenshotItem(
                id = "ss_16",
                title = "Screenshot_Design_Reel_2.png",
                album = ScreenshotAlbum.SOCIAL,
                sizeBytes = 2L * mb + 890L * kb,
                capturedMillis = now - 22 * day + 8_000L,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.50f,
                similarGroupId = "sim_social_2",
                qualityScore = 82,
                visualSeed = 82
            ),

            // Old screenshots (>90 days)
            ScreenshotItem(
                id = "ss_17",
                title = "Screenshot_Boarding_Pass_Old.png",
                album = ScreenshotAlbum.OTHER,
                sizeBytes = 1L * mb + 540L * kb,
                capturedMillis = now - 115 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.60f,
                isOld = true,
                qualityScore = 88,
                visualSeed = 91
            ),
            ScreenshotItem(
                id = "ss_18",
                title = "Screenshot_Game_Leaderboard_Q3.png",
                album = ScreenshotAlbum.GAMES,
                sizeBytes = 3L * mb + 740L * kb,
                capturedMillis = now - 134 * day,
                widthPx = 2400,
                heightPx = 1080,
                aspectRatio = 0.76f,
                isOld = true,
                qualityScore = 86,
                visualSeed = 95
            ),
            ScreenshotItem(
                id = "ss_19",
                title = "Screenshot_Tax_Invoice_Old.png",
                album = ScreenshotAlbum.BANKING,
                sizeBytes = 1L * mb + 620L * kb,
                capturedMillis = now - 150 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.57f,
                isOld = true,
                qualityScore = 91,
                visualSeed = 99
            ),
            ScreenshotItem(
                id = "ss_20",
                title = "Screenshot_Chat_Meme_Old.png",
                album = ScreenshotAlbum.CHAT,
                sizeBytes = 2L * mb + 180L * kb,
                capturedMillis = now - 168 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.65f,
                isOld = true,
                isJunk = true,
                qualityScore = 44,
                visualSeed = 104
            ),
            ScreenshotItem(
                id = "ss_21",
                title = "Screenshot_Guild_Match_Lobby.png",
                album = ScreenshotAlbum.GAMES,
                sizeBytes = 3L * mb + 920L * kb,
                capturedMillis = now - 5 * day,
                widthPx = 2400,
                heightPx = 1080,
                aspectRatio = 0.74f,
                qualityScore = 92,
                visualSeed = 112
            ),
            ScreenshotItem(
                id = "ss_22",
                title = "Screenshot_Blank_Toast_Junk.png",
                album = ScreenshotAlbum.OTHER,
                sizeBytes = 740L * kb,
                capturedMillis = now - 19 * day,
                widthPx = 1080,
                heightPx = 2400,
                aspectRatio = 0.55f,
                isJunk = true,
                qualityScore = 25,
                visualSeed = 120,
                hasNotificationBanner = true
            )
        )
    }
}
