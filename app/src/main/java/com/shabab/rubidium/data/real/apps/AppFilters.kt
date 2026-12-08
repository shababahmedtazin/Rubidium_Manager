package com.shabab.rubidium.data.real.apps

import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppScopeTab
import com.shabab.rubidium.data.model.AppSortField
import com.shabab.rubidium.data.model.SortDirection
import java.util.Locale

/**
 * W7.1 — pure Apps list logic (no Android framework calls): segment
 * predicates, sort comparators, chunking, relative "last used" text and the
 * lazy icon LRU cache. The ViewModel delegates to these so the behaviour is
 * unit-tested without Robolectric.
 *
 * Honesty rules enforced here: nothing is ever sorted by a number the phone
 * did not report — callers must gate the battery/data chips on usage access
 * and on the data actually being present (see AppsViewModel).
 */
object AppFilters {

    /** W7.1 — "Recent" = installed or updated in the last 14 days. */
    const val RECENT_WINDOW_MS: Long = 14L * 86_400_000L

    /** W7.3 — "Unused 30d" = not used in the last 30 days (or never). */
    const val UNUSED_THRESHOLD_MS: Long = 30L * 86_400_000L

    /** Chip filters that re-sort instead of filtering show at most this many. */
    const val CHIP_RESULT_LIMIT: Int = 20

    fun isRecent(app: AppRecord, nowMillis: Long): Boolean {
        val latest = maxOf(app.installedMillis, app.updatedMillis)
        return latest > 0L && nowMillis - latest <= RECENT_WINDOW_MS
    }

    /**
     * W7.3 — unused in the last 30 days, or never used (lastUsedMillis == 0
     * means UsageStats has no record for the app, not "used at epoch").
     * System apps and Rubidium itself are never "unused".
     */
    fun isUnused30d(app: AppRecord, nowMillis: Long, ownPackageName: String): Boolean {
        if (app.isSystem || app.packageName == ownPackageName) return false
        if (app.lastUsedMillis <= 0L) return true
        return nowMillis - app.lastUsedMillis > UNUSED_THRESHOLD_MS
    }

    fun matchesSearch(app: AppRecord, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return app.name.contains(q, ignoreCase = true) ||
            app.packageName.contains(q, ignoreCase = true)
    }

    fun applyScope(apps: List<AppRecord>, scope: AppScopeTab, nowMillis: Long): List<AppRecord> =
        when (scope) {
            AppScopeTab.USER -> apps.filter { !it.isSystem }
            AppScopeTab.SYSTEM -> apps.filter { it.isSystem }
            AppScopeTab.ALL -> apps
            AppScopeTab.RECENT -> apps.filter { isRecent(it, nowMillis) }
        }

    fun comparator(field: AppSortField, direction: SortDirection): Comparator<AppRecord> {
        // Locale.US: name sort must not depend on the device locale
        // (Turkish 'i' etc. would otherwise reorder names).
        val base: Comparator<AppRecord> = when (field) {
            AppSortField.NAME -> compareBy { it.name.lowercase(Locale.US) }
            AppSortField.SIZE -> compareBy { it.totalSizeBytes }
            AppSortField.UPDATED -> compareBy { it.updatedMillis }
            AppSortField.TARGET_SDK -> compareBy { it.targetSdk }
            AppSortField.LAST_USED -> compareBy { it.lastUsedMillis }
        }
        return if (direction == SortDirection.ASC) base else base.reversed()
    }

    fun sortApps(apps: List<AppRecord>, field: AppSortField, direction: SortDirection): List<AppRecord> =
        apps.sortedWith(comparator(field, direction))

    /** W7.1 — the repository emits the list progressively in chunks of 50. */
    fun <T> chunked(list: List<T>, size: Int): List<List<T>> {
        require(size > 0) { "chunk size must be positive" }
        return list.chunked(size)
    }

    /**
     * Row subtitle text for the last-used time. Null when there is no usage
     * record (lastUsedMillis == 0) — the row then shows no last-used text
     * instead of inventing one.
     */
    fun relativeLastUsedText(lastUsedMillis: Long, nowMillis: Long): String? {
        if (lastUsedMillis <= 0L) return null
        val diff = (nowMillis - lastUsedMillis).coerceAtLeast(0L)
        val day = 86_400_000L
        return when {
            diff < day -> "Used today"
            diff < 2 * day -> "Used yesterday"
            diff < 30 * day -> "Used ${diff / day} d ago"
            diff < 365 * day -> "Used ${diff / (30 * day)} mo ago"
            else -> "Used ${diff / (365 * day)} y ago"
        }
    }
}

/**
 * W7.1 — lazy app-icon LRU cache (max 120 entries / 8 MB, prompt budget).
 * Generic over the value so the eviction policy is unit-testable without
 * Bitmap; production passes Bitmap::byteCount as [sizeOf].
 */
class AppIconCache<V>(
    private val maxEntries: Int = 120,
    private val maxBytes: Long = 8L * 1024 * 1024,
    private val sizeOf: (V) -> Long
) {
    private val map = object : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>): Boolean = false
    }
    private var bytesUsed = 0L

    val size: Int
        get() = synchronized(map) { map.size }

    val bytes: Long
        get() = synchronized(map) { bytesUsed }

    fun get(key: String): V? = synchronized(map) { map[key] }

    fun put(key: String, value: V) = synchronized(map) {
        val old = map.put(key, value)
        if (old != null) bytesUsed -= sizeOf(old)
        bytesUsed += sizeOf(value)
        evictLocked()
    }

    fun remove(key: String) = synchronized(map) {
        val old = map.remove(key)
        if (old != null) bytesUsed -= sizeOf(old)
    }

    fun clear() = synchronized(map) {
        map.clear()
        bytesUsed = 0L
    }

    private fun evictLocked() {
        val it = map.entries.iterator()
        while ((map.size > maxEntries || bytesUsed > maxBytes) && it.hasNext()) {
            val entry = it.next()
            bytesUsed -= sizeOf(entry.value)
            it.remove()
        }
    }
}
