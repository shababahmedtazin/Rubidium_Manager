package com.shabab.rubidium.data.real.clean

/**
 * W8.4 — one item the Clean executor can delete.
 *
 * The UI model ([com.shabab.rubidium.data.model.CleanCategory]) only
 * carries the 20-item preview; the repository keeps the full item lists
 * from the last scan in memory as [CleanItem]s and hands them to the
 * executor. `isDirectory` is true for empty-folder items (the executor
 * renames the whole directory into the trash).
 */
data class CleanItem(
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean = false
)
