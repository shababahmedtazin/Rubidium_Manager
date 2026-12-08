package com.shabab.rubidium

import com.shabab.rubidium.data.model.AppComponentsInfo
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppScopeTab
import com.shabab.rubidium.data.model.AppSigningInfo
import com.shabab.rubidium.data.model.AppSortField
import com.shabab.rubidium.data.model.SortDirection
import com.shabab.rubidium.data.real.apps.AppFilters
import com.shabab.rubidium.data.real.apps.AppIconCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFiltersTest {

    companion object {
        const val DAY: Long = 86_400_000L
        const val NOW: Long = 1_767_000_000_000L
        const val OWN: String = "com.shabab.rubidium"
    }

    private fun app(
        pkg: String = "com.example.app",
        name: String = "Example",
        isSystem: Boolean = false,
        installed: Long = NOW - 40 * DAY,
        updated: Long = NOW - 40 * DAY,
        lastUsed: Long = 0L,
        apk: Long = 10_000_000L,
        data: Long = 0L,
        cache: Long = 0L,
        battery: Float = 0f,
        wifi: Float = 0f,
        mobile: Float = 0f,
        targetSdk: Int = 34,
        debuggable: Boolean = false
    ) = AppRecord(
        packageName = pkg,
        name = name,
        versionName = "1.0",
        versionCode = 1,
        isSystem = isSystem,
        isRecentlyUpdated = false,
        installedMillis = installed,
        updatedMillis = updated,
        lastUsedMillis = lastUsed,
        apkSizeBytes = apk,
        dataSizeBytes = data,
        cacheSizeBytes = cache,
        batteryPercentToday = battery,
        battery7d = emptyList(),
        batteryForegroundFraction = 0f,
        wifiMbToday = wifi,
        mobileMbToday = mobile,
        wifi30dMb = emptyList(),
        mobile30dMb = emptyList(),
        dailyDataRank = 0,
        permissions = emptyList(),
        hueIndex = 0,
        minSdk = 31,
        targetSdk = targetSdk,
        installerSource = "Google Play",
        apkPath = "/data/app/base.apk",
        isDebuggable = debuggable,
        signing = AppSigningInfo(emptyList(), "", "", "", "", "", "", ""),
        components = AppComponentsInfo(emptyList(), emptyList(), emptyList(), emptyList()),
        nativeAbis = emptyList(),
        nativeLibraries = emptyList()
    )

    @Test fun recentUpdatedYesterdayIsRecent() {
        assertTrue(AppFilters.isRecent(app(updated = NOW - DAY), NOW))
    }

    @Test fun recentBoundary13DaysIsRecent() {
        assertTrue(AppFilters.isRecent(app(updated = NOW - 13 * DAY), NOW))
    }

    @Test fun recentBoundary15DaysIsNotRecent() {
        assertFalse(AppFilters.isRecent(app(updated = NOW - 15 * DAY), NOW))
    }

    @Test fun recentUsesMaxOfInstallAndUpdate() {
        assertTrue(AppFilters.isRecent(app(installed = NOW - 2 * DAY, updated = NOW - 40 * DAY), NOW))
        assertFalse(AppFilters.isRecent(app(installed = 0L, updated = 0L), NOW))
    }

    @Test fun unusedSystemIsNeverUnused() {
        assertFalse(AppFilters.isUnused30d(app(isSystem = true, lastUsed = 0L), NOW, OWN))
    }

    @Test fun unusedOwnAppIsNeverUnused() {
        assertFalse(AppFilters.isUnused30d(app(pkg = OWN, lastUsed = 0L), NOW, OWN))
    }

    @Test fun unusedNeverUsedCountsAsUnused() {
        assertTrue(AppFilters.isUnused30d(app(lastUsed = 0L), NOW, OWN))
    }

    @Test fun unusedUsed10DaysAgoIsNotUnused() {
        assertFalse(AppFilters.isUnused30d(app(lastUsed = NOW - 10 * DAY), NOW, OWN))
    }

    @Test fun unusedUsed40DaysAgoIsUnused() {
        assertTrue(AppFilters.isUnused30d(app(lastUsed = NOW - 40 * DAY), NOW, OWN))
    }

    @Test fun searchMatchesLabelCaseInsensitive() {
        assertTrue(AppFilters.matchesSearch(app(name = "Chrome"), "chrome"))
        assertTrue(AppFilters.matchesSearch(app(pkg = "com.google.android.chrome"), "CHROME"))
        assertFalse(AppFilters.matchesSearch(app(name = "Chrome"), "firefox"))
        assertTrue(AppFilters.matchesSearch(app(), ""))
        assertTrue(AppFilters.matchesSearch(app(), "   "))
    }

    @Test fun scopeFilters() {
        val list = listOf(
            app(pkg = "com.user.a"),
            app(pkg = "com.sys.b", isSystem = true),
            app(pkg = "com.user.c", updated = NOW - DAY)
        )
        assertEquals(listOf("com.user.a", "com.user.c"), AppFilters.applyScope(list, AppScopeTab.USER, NOW).map { it.packageName })
        assertEquals(listOf("com.sys.b"), AppFilters.applyScope(list, AppScopeTab.SYSTEM, NOW).map { it.packageName })
        assertEquals(3, AppFilters.applyScope(list, AppScopeTab.ALL, NOW).size)
        assertEquals(listOf("com.user.c"), AppFilters.applyScope(list, AppScopeTab.RECENT, NOW).map { it.packageName })
    }

    @Test fun sortByNameIsCaseInsensitive() {
        val list = listOf(app(name = "banana"), app(name = "Apple"), app(name = "cherry"))
        assertEquals(
            listOf("Apple", "banana", "cherry"),
            AppFilters.sortApps(list, AppSortField.NAME, SortDirection.ASC).map { it.name }
        )
        assertEquals(
            listOf("cherry", "banana", "Apple"),
            AppFilters.sortApps(list, AppSortField.NAME, SortDirection.DESC).map { it.name }
        )
    }

    @Test fun sortBySizeAndTargetSdk() {
        val list = listOf(
            app(pkg = "a", apk = 30L, targetSdk = 33),
            app(pkg = "b", apk = 10L, targetSdk = 35),
            app(pkg = "c", apk = 20L, targetSdk = 34)
        )
        assertEquals(
            listOf("b", "c", "a"),
            AppFilters.sortApps(list, AppSortField.SIZE, SortDirection.ASC).map { it.packageName }
        )
        assertEquals(
            listOf("b", "c", "a"),
            AppFilters.sortApps(list, AppSortField.TARGET_SDK, SortDirection.DESC).map { it.packageName }
        )
    }

    @Test fun sortByLastUsedPutsNoRecordFirstAsc() {
        val list = listOf(
            app(pkg = "a", lastUsed = NOW - DAY),
            app(pkg = "b", lastUsed = 0L),
            app(pkg = "c", lastUsed = NOW - 10 * DAY)
        )
        assertEquals(
            listOf("b", "c", "a"),
            AppFilters.sortApps(list, AppSortField.LAST_USED, SortDirection.ASC).map { it.packageName }
        )
    }

    @Test fun chunkedExactAndRemainder() {
        assertEquals(2, AppFilters.chunked((1..100).toList(), 50).size)
        assertEquals(3, AppFilters.chunked((1..101).toList(), 50).size)
        assertEquals(1, AppFilters.chunked((1..101).toList(), 50)[2].size)
        assertEquals(5, AppFilters.chunked((1..5).toList(), 1).size)
    }

    @Test fun relativeLastUsedText() {
        assertNull(AppFilters.relativeLastUsedText(0L, NOW))
        assertEquals("Used today", AppFilters.relativeLastUsedText(NOW - 3_600_000L, NOW))
        assertEquals("Used yesterday", AppFilters.relativeLastUsedText(NOW - 30 * 3_600_000L, NOW))
        assertEquals("Used 5 d ago", AppFilters.relativeLastUsedText(NOW - 5 * DAY, NOW))
        assertEquals("Used 1 mo ago", AppFilters.relativeLastUsedText(NOW - 40 * DAY, NOW))
        assertEquals("Used 1 y ago", AppFilters.relativeLastUsedText(NOW - 400 * DAY, NOW))
        // Future timestamps clamp to today, never a negative age.
        assertEquals("Used today", AppFilters.relativeLastUsedText(NOW + DAY, NOW))
    }

    @Test fun iconCacheEvictsByEntries() {
        val cache = AppIconCache<String>(maxEntries = 3, maxBytes = 10_000L, sizeOf = { 10L })
        cache.put("a", "A")
        cache.put("b", "B")
        cache.put("c", "C")
        cache.put("d", "D")
        assertNull(cache.get("a"))
        assertEquals("B", cache.get("b"))
        assertEquals(3, cache.size)
    }

    @Test fun iconCacheEvictsByBytes() {
        val cache = AppIconCache<String>(maxEntries = 120, maxBytes = 25L, sizeOf = { 10L })
        cache.put("a", "A")
        cache.put("b", "B")
        cache.put("c", "C")
        assertNull(cache.get("a"))
        assertEquals(20L, cache.bytes)
    }

    @Test fun iconCacheLruOrderKeepsRecentlyUsed() {
        val cache = AppIconCache<String>(maxEntries = 2, maxBytes = 10_000L, sizeOf = { 10L })
        cache.put("a", "A")
        cache.put("b", "B")
        cache.get("a") // touch "a" — "b" is now eldest
        cache.put("c", "C")
        assertNull(cache.get("b"))
        assertEquals("A", cache.get("a"))
    }

    @Test fun iconCacheReplaceAndRemove() {
        val cache = AppIconCache<String>(maxEntries = 10, maxBytes = 100L, sizeOf = { it.length.toLong() })
        cache.put("a", "AAAA")
        cache.put("a", "AA")
        assertEquals(2L, cache.bytes)
        cache.remove("a")
        assertNull(cache.get("a"))
        assertEquals(0L, cache.bytes)
        cache.put("b", "B")
        cache.clear()
        assertEquals(0, cache.size)
        assertEquals(0L, cache.bytes)
    }
}
