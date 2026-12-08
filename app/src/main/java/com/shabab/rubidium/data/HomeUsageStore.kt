package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.domain.tools.ToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.homeUsageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_home_usage_store"
)

@Serializable
data class ToolUsageRecord(
    val toolId: String,
    val openTimestampsMs: List<Long> = emptyList(),
    val lastOpenedAtMillis: Long = 0L
) {
    val openCount: Int
        get() = openTimestampsMs.size
}

@Serializable
data class StarterPick(
    val toolId: String,
    val label: String
)

@Serializable
private data class PersistedHomeUsage(
    val records: Map<String, ToolUsageRecord> = emptyMap(),
    val orderedRecents: List<String> = emptyList(),
    val pinnedToolIds: List<String> = emptyList()
)

data class HomeUsageSnapshot(
    val records: Map<String, ToolUsageRecord> = emptyMap(),
    val orderedRecents: List<String> = emptyList(),
    val pinnedToolIds: List<String> = emptyList(),
    val hasUsageData: Boolean = false,
    /** W9.5 — total opens inside the 30-day window. Starter picks show
     *  until this reaches [HomeUsageStore.STARTER_PICK_MIN_OPENS]. */
    val totalOpens: Int = 0,
    val starterPicks: List<StarterPick> = HomeUsageStore.DEFAULT_STARTER_PICKS,
    val suggestedToolIds: List<String> = HomeUsageStore.STARTER_PICK_IDS,
    val mostUsedToolIds: List<String> = emptyList()
)

class HomeUsageStore(
    context: Context? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val storeScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val inMemoryPayload = MutableStateFlow(PersistedHomeUsage())

    private object Keys {
        val USAGE_JSON = stringPreferencesKey("home_usage_json")
    }

    private val rawPayloadFlow: Flow<PersistedHomeUsage> = if (appContext != null) {
        appContext.homeUsageDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val raw = prefs[Keys.USAGE_JSON]
                val decoded = if (raw.isNullOrBlank()) {
                    PersistedHomeUsage()
                } else {
                    runCatching { json.decodeFromString<PersistedHomeUsage>(raw) }
                        .getOrDefault(PersistedHomeUsage())
                }
                pruneToWindow(decoded, nowProvider())
            }
    } else {
        inMemoryPayload.map { payload -> pruneToWindow(payload, nowProvider()) }
    }

    val usageSnapshot: StateFlow<HomeUsageSnapshot> = rawPayloadFlow
        .map { payload -> buildSnapshot(payload) }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeUsageSnapshot()
        )

    val usageByTool: StateFlow<Map<String, ToolUsageRecord>> = usageSnapshot
        .map { it.records }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyMap()
        )

    val recentToolIds: StateFlow<List<String>> = usageSnapshot
        .map { it.orderedRecents }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val pinnedToolIds: StateFlow<List<String>> = usageSnapshot
        .map { it.pinnedToolIds }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val mostUsedToolIds: StateFlow<List<String>> = usageSnapshot
        .map { it.mostUsedToolIds }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val starterPicks: StateFlow<List<StarterPick>> = usageSnapshot
        .map { it.starterPicks }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DEFAULT_STARTER_PICKS
        )

    val suggestedToolIds: StateFlow<List<String>> = usageSnapshot
        .map { it.suggestedToolIds }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = STARTER_PICK_IDS
        )

    fun recordOpenAsync(toolId: String, nowMillis: Long = nowProvider()) {
        storeScope.launch {
            recordOpen(toolId, nowMillis)
        }
    }

    suspend fun recordOpen(toolId: String, nowMillis: Long = nowProvider()) {
        val normalized = ToolRegistry.normalizeId(toolId)
        if (normalized.isEmpty()) return

        updatePayload(nowMillis) { current ->
            val existing = current.records[normalized]
            val updatedTimestamps = ((existing?.openTimestampsMs ?: emptyList()) + nowMillis)
                .takeLast(MAX_TIMESTAMPS_PER_TOOL)
            val updatedRecord = ToolUsageRecord(
                toolId = normalized,
                openTimestampsMs = updatedTimestamps,
                lastOpenedAtMillis = maxOf(existing?.lastOpenedAtMillis ?: 0L, nowMillis)
            )
            val updatedRecents = (listOf(normalized) + current.orderedRecents.filterNot { it == normalized })
                .take(MAX_RECENT_TOOLS)
            current.copy(
                records = current.records + (normalized to updatedRecord),
                orderedRecents = updatedRecents
            )
        }
    }

    suspend fun pinTool(toolId: String): Boolean {
        val normalized = ToolRegistry.normalizeId(toolId)
        if (normalized.isEmpty()) return false
        var accepted = false
        updatePayload(nowProvider()) { current ->
            val pins = current.pinnedToolIds
            when {
                normalized in pins -> {
                    accepted = true
                    current
                }
                pins.size >= MAX_PINNED_TOOLS -> {
                    accepted = false
                    current
                }
                else -> {
                    accepted = true
                    current.copy(pinnedToolIds = pins + normalized)
                }
            }
        }
        return accepted
    }

    suspend fun unpinTool(toolId: String) {
        val normalized = ToolRegistry.normalizeId(toolId)
        if (normalized.isEmpty()) return
        updatePayload(nowProvider()) { current ->
            current.copy(pinnedToolIds = current.pinnedToolIds.filterNot { it == normalized })
        }
    }

    suspend fun togglePin(toolId: String): Boolean {
        val normalized = ToolRegistry.normalizeId(toolId)
        if (normalized.isEmpty()) return false
        var nowPinned = false
        updatePayload(nowProvider()) { current ->
            val pins = current.pinnedToolIds
            if (normalized in pins) {
                nowPinned = false
                current.copy(pinnedToolIds = pins.filterNot { it == normalized })
            } else if (pins.size < MAX_PINNED_TOOLS) {
                nowPinned = true
                current.copy(pinnedToolIds = pins + normalized)
            } else {
                nowPinned = false
                current
            }
        }
        return nowPinned
    }

    suspend fun setPinnedOrder(toolIds: List<String>) {
        val cleaned = toolIds
            .map { ToolRegistry.normalizeId(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_PINNED_TOOLS)
        updatePayload(nowProvider()) { current ->
            current.copy(pinnedToolIds = cleaned)
        }
    }

    suspend fun clearUsage(clearPins: Boolean = false) {
        updatePayload(nowProvider()) { current ->
            current.copy(
                records = emptyMap(),
                orderedRecents = emptyList(),
                pinnedToolIds = if (clearPins) emptyList() else current.pinnedToolIds
            )
        }
    }

    private suspend fun updatePayload(
        nowMillis: Long,
        transform: (PersistedHomeUsage) -> PersistedHomeUsage
    ) {
        if (appContext != null) {
            appContext.homeUsageDataStore.edit { prefs ->
                val raw = prefs[Keys.USAGE_JSON]
                val current = if (raw.isNullOrBlank()) {
                    PersistedHomeUsage()
                } else {
                    runCatching { json.decodeFromString<PersistedHomeUsage>(raw) }
                        .getOrDefault(PersistedHomeUsage())
                }
                val prunedCurrent = pruneToWindow(current, nowMillis)
                val next = pruneToWindow(transform(prunedCurrent), nowMillis)
                prefs[Keys.USAGE_JSON] = json.encodeToString(next)
            }
        } else {
            inMemoryPayload.update { current ->
                val prunedCurrent = pruneToWindow(current, nowMillis)
                pruneToWindow(transform(prunedCurrent), nowMillis)
            }
        }
    }

    private fun pruneToWindow(
        payload: PersistedHomeUsage,
        nowMillis: Long
    ): PersistedHomeUsage {
        val cutoffMillis = nowMillis - WINDOW_30_DAYS_MS
        val validRecords = buildMap {
            payload.records.forEach { (rawId, rec) ->
                val id = ToolRegistry.normalizeId(rawId)
                if (id.isEmpty()) return@forEach
                val validStamps = rec.openTimestampsMs
                    .filter { it >= cutoffMillis }
                    .sorted()
                    .takeLast(MAX_TIMESTAMPS_PER_TOOL)
                val latest = validStamps.maxOrNull() ?: rec.lastOpenedAtMillis
                if (validStamps.isNotEmpty() || latest >= cutoffMillis) {
                    val effectiveStamps = if (validStamps.isNotEmpty()) validStamps else listOf(latest)
                    put(
                        id,
                        ToolUsageRecord(
                            toolId = id,
                            openTimestampsMs = effectiveStamps,
                            lastOpenedAtMillis = latest
                        )
                    )
                }
            }
        }

        val recents = payload.orderedRecents
            .map { ToolRegistry.normalizeId(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_RECENT_TOOLS)

        val pins = payload.pinnedToolIds
            .map { ToolRegistry.normalizeId(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_PINNED_TOOLS)

        return PersistedHomeUsage(
            records = validRecords,
            orderedRecents = recents,
            pinnedToolIds = pins
        )
    }

    private fun buildSnapshot(payload: PersistedHomeUsage): HomeUsageSnapshot {
        val hasUsage = payload.records.isNotEmpty() || payload.orderedRecents.isNotEmpty()
        val mostUsed = payload.records.values
            .sortedWith(
                compareByDescending<ToolUsageRecord> { it.openCount }
                    .thenByDescending { it.lastOpenedAtMillis }
            )
            .map { it.toolId }
        // Records are already pruned to the 30-day window, so this is
        // the windowed open count the starter-pick gate counts on.
        val totalOpens = payload.records.values.sumOf { it.openCount }
        val showingStarters = totalOpens < STARTER_PICK_MIN_OPENS

        val picksIfFresh = if (showingStarters) DEFAULT_STARTER_PICKS else emptyList()
        val suggested = if (showingStarters) {
            STARTER_PICK_IDS
        } else {
            (payload.pinnedToolIds + mostUsed + payload.orderedRecents)
                .distinct()
                .take(MAX_SUGGESTED_TOOLS)
        }

        return HomeUsageSnapshot(
            records = payload.records,
            orderedRecents = payload.orderedRecents,
            pinnedToolIds = payload.pinnedToolIds,
            hasUsageData = hasUsage,
            totalOpens = totalOpens,
            starterPicks = picksIfFresh,
            suggestedToolIds = suggested,
            mostUsedToolIds = mostUsed
        )
    }

    companion object {
        const val WINDOW_DAYS = 30
        const val WINDOW_30_DAYS_MS = 30L * 24L * 60L * 60L * 1000L
        const val MAX_RECENT_TOOLS = 20
        const val MAX_PINNED_TOOLS = 8
        /** W9.5 — starter picks show until this many opens are recorded. */
        const val STARTER_PICK_MIN_OPENS = 5
        private const val MAX_TIMESTAMPS_PER_TOOL = 500
        private const val MAX_SUGGESTED_TOOLS = 6

        val DEFAULT_STARTER_PICKS = listOf(
            StarterPick(toolId = "tests", label = "Quick check"),
            StarterPick(toolId = "battery_log", label = "Battery health"),
            StarterPick(toolId = "clean", label = "Storage insights"),
            StarterPick(toolId = "charger_tester", label = "Charger tester")
        )

        val STARTER_PICK_IDS: List<String> = DEFAULT_STARTER_PICKS.map { it.toolId }

        @Volatile
        private var instance: HomeUsageStore? = null

        fun get(context: Context): HomeUsageStore {
            return instance ?: synchronized(this) {
                instance ?: HomeUsageStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
