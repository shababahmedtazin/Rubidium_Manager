package com.shabab.rubidium.data.real.work

import android.content.Context
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.local.TrashItemEntity
import com.shabab.rubidium.data.real.files.FileIndexMath
import com.shabab.rubidium.data.real.files.StorageTotalsReader
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * W9.6 — debug helpers for verifying the scheduled jobs on a phone.
 * Developer options only; never called from production flows.
 */
object WorkDebug {

    /**
     * Seeds one expired trash item (a real file in the trash dir + its
     * Room row, `deletedAt` 31 days ago) so "Run job now → Trash purge"
     * has something to remove. Returns false when the file or the row
     * could not be written. The seeded file is a 12-byte text file —
     * never user content.
     */
    suspend fun seedExpiredTrashItem(context: Context): Boolean {
        val appContext = context.applicationContext
        return runCatching {
            val now = System.currentTimeMillis()
            val volumeRoot = "/storage/emulated/0"
            val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
            val uuid = UUID.randomUUID().toString().take(8)
            val name = "seed-expired-$uuid.txt"
            val trashPath = FileIndexMath.trashPath(volumeRoot, name, date, uuid)
            val file = File(trashPath)
            file.parentFile?.mkdirs()
            file.writeText("rubidium seed")
            val database = RubidiumDatabase.get(appContext)
            database.trashDao().insert(
                TrashItemEntity(
                    id = uuid,
                    originalPath = "$volumeRoot/Download/$name",
                    trashPath = trashPath,
                    name = name,
                    sizeBytes = file.length(),
                    isDir = false,
                    deletedAtMs = now - 31L * 86_400_000L,
                    volumeRoot = volumeRoot
                )
            )
            // The trash root hides from Gallery (W8.2); make sure the
            // marker exists even if this is the first trash use.
            File(volumeRoot, "${StorageTotalsReader.TRASH_DIR_NAME}/.nomedia")
                .runCatching { createNewFile() }
            true
        }.getOrDefault(false)
    }
}
