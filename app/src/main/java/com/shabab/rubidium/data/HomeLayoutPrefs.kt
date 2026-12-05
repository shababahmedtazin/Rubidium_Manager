package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.homeLayoutDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_home_layout_prefs"
)

@Serializable
enum class HomeSectionId(val label: String) {
    GLANCE("Glance"),
    SUGGESTED("Suggested"),
    MOST_USED("Most used"),
    CONTINUE("Continue"),
    POWER("Power")
}

@Serializable
enum class GlanceTileId(val label: String) {
    BATTERY("Battery"),
    STORAGE("Storage"),
    MEMORY("Memory"),
    THERMAL("Thermal"),
    NETWORK("Network"),
    HEALTH("Health")
}

@Serializable
data class HomeSectionPref(
    val section: HomeSectionId,
    val visible: Boolean = true
)

@Serializable
data class HomeLayoutConfig(
    val sections: List<HomeSectionPref> = defaultSections(),
    val glanceTileVisibility: Map<GlanceTileId, Boolean> = defaultGlanceVisibility()
) {
    val visibleSections: List<HomeSectionId>
        get() = sections.filter { it.visible }.map { it.section }

    val visibleGlanceTiles: List<GlanceTileId>
        get() = GlanceTileId.entries.filter { glanceTileVisibility[it] != false }

    fun isSectionVisible(section: HomeSectionId): Boolean =
        sections.firstOrNull { it.section == section }?.visible ?: true

    fun isGlanceTileVisible(tile: GlanceTileId): Boolean =
        glanceTileVisibility[tile] ?: true

    companion object {
        fun defaultSections(): List<HomeSectionPref> =
            HomeSectionId.entries.map { HomeSectionPref(section = it, visible = true) }

        fun defaultGlanceVisibility(): Map<GlanceTileId, Boolean> =
            GlanceTileId.entries.associateWith { true }
    }
}

class HomeLayoutPrefs(
    context: Context? = null,
    private val storeScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val inMemoryConfig = MutableStateFlow(HomeLayoutConfig())

    private object Keys {
        val LAYOUT_JSON = stringPreferencesKey("home_layout_prefs_json")
    }

    private val rawConfigFlow: Flow<HomeLayoutConfig> = if (appContext != null) {
        appContext.homeLayoutDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val raw = prefs[Keys.LAYOUT_JSON]
                val decoded = if (raw.isNullOrBlank()) {
                    HomeLayoutConfig()
                } else {
                    runCatching { json.decodeFromString<HomeLayoutConfig>(raw) }
                        .getOrDefault(HomeLayoutConfig())
                }
                normalizeConfig(decoded)
            }
    } else {
        inMemoryConfig.map(::normalizeConfig)
    }

    val layoutConfig: StateFlow<HomeLayoutConfig> = rawConfigFlow
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeLayoutConfig()
        )

    val sectionOrder: StateFlow<List<HomeSectionPref>> = layoutConfig
        .map { it.sections }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeLayoutConfig.defaultSections()
        )

    val visibleSections: StateFlow<List<HomeSectionId>> = layoutConfig
        .map { it.visibleSections }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeSectionId.entries
        )

    val glanceTileVisibility: StateFlow<Map<GlanceTileId, Boolean>> = layoutConfig
        .map { it.glanceTileVisibility }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeLayoutConfig.defaultGlanceVisibility()
        )

    val visibleGlanceTiles: StateFlow<List<GlanceTileId>> = layoutConfig
        .map { it.visibleGlanceTiles }
        .stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = GlanceTileId.entries
        )

    suspend fun setSectionVisible(section: HomeSectionId, visible: Boolean) {
        updateConfig { current ->
            val updated = current.sections.map { pref ->
                if (pref.section == section) pref.copy(visible = visible) else pref
            }
            current.copy(sections = updated)
        }
    }

    suspend fun setSectionOrder(orderedSections: List<HomeSectionId>) {
        updateConfig { current ->
            val visibilityBySection = current.sections.associate { it.section to it.visible }
            val mergedOrder = (orderedSections + HomeSectionId.entries).distinct()
            current.copy(
                sections = mergedOrder.map { sec ->
                    HomeSectionPref(section = sec, visible = visibilityBySection[sec] ?: true)
                }
            )
        }
    }

    suspend fun moveSection(fromIndex: Int, toIndex: Int) {
        updateConfig { current ->
            val mutable = current.sections.toMutableList()
            if (fromIndex !in mutable.indices || toIndex !in mutable.indices || fromIndex == toIndex) {
                return@updateConfig current
            }
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            current.copy(sections = mutable)
        }
    }

    suspend fun setGlanceTileVisible(tile: GlanceTileId, visible: Boolean) {
        updateConfig { current ->
            current.copy(
                glanceTileVisibility = current.glanceTileVisibility + (tile to visible)
            )
        }
    }

    suspend fun resetDefaults() {
        updateConfig { HomeLayoutConfig() }
    }

    private suspend fun updateConfig(transform: (HomeLayoutConfig) -> HomeLayoutConfig) {
        if (appContext != null) {
            appContext.homeLayoutDataStore.edit { prefs ->
                val raw = prefs[Keys.LAYOUT_JSON]
                val current = if (raw.isNullOrBlank()) {
                    HomeLayoutConfig()
                } else {
                    runCatching { json.decodeFromString<HomeLayoutConfig>(raw) }
                        .getOrDefault(HomeLayoutConfig())
                }
                val next = normalizeConfig(transform(normalizeConfig(current)))
                prefs[Keys.LAYOUT_JSON] = json.encodeToString(next)
            }
        } else {
            inMemoryConfig.update { current ->
                normalizeConfig(transform(normalizeConfig(current)))
            }
        }
    }

    private fun normalizeConfig(config: HomeLayoutConfig): HomeLayoutConfig {
        val dedupedSections = config.sections
            .distinctBy { it.section }
            .toMutableList()
        val presentSections = dedupedSections.map { it.section }.toSet()
        HomeSectionId.entries.forEach { sec ->
            if (sec !in presentSections) {
                dedupedSections.add(HomeSectionPref(section = sec, visible = true))
            }
        }

        val normalizedTiles = GlanceTileId.entries.associateWith { tile ->
            config.glanceTileVisibility[tile] ?: true
        }

        return HomeLayoutConfig(
            sections = dedupedSections,
            glanceTileVisibility = normalizedTiles
        )
    }

    companion object {
        @Volatile
        private var instance: HomeLayoutPrefs? = null

        fun get(context: Context): HomeLayoutPrefs {
            return instance ?: synchronized(this) {
                instance ?: HomeLayoutPrefs(context.applicationContext).also { instance = it }
            }
        }
    }
}
