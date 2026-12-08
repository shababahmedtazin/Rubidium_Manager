package com.shabab.rubidium.ui.now

import android.content.Context
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.domain.home.SuggestionItem
import com.shabab.rubidium.domain.home.SuggestionRules
import com.shabab.rubidium.domain.home.SuggestionSnooze
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.SectionHeader
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException

private val Context.suggestionSnoozeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_suggestion_snoozes"
)

private val SNOOZE_MAP_KEY = stringPreferencesKey("snoozed_until_json")

@Composable
fun SuggestionsCarousel(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    inputs: SuggestionInputs = remember { SuggestionInputs.fakeDefault() },
    onShowSnackbar: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    val snoozeMapFlow = remember(context) {
        context.applicationContext.suggestionSnoozeDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                SuggestionSnooze.decode(prefs[SNOOZE_MAP_KEY])
            }
    }
    val snoozeMap by snoozeMapFlow.collectAsStateWithLifecycle(
        initialValue = emptyMap(),
        minActiveState = Lifecycle.State.STARTED
    )

    val mergedInputs = remember(inputs, snoozeMap) {
        val combinedSnoozes = inputs.snoozedUntilByRuleId + snoozeMap
        inputs.copy(snoozedUntilByRuleId = combinedSnoozes)
    }

    val activeSuggestions = remember(mergedInputs) {
        SuggestionRules.evaluate(mergedInputs)
    }

    val snoozeForSevenDays: (SuggestionItem) -> Unit = { item ->
        val untilMillis = SuggestionSnooze.snoozeUntil(System.currentTimeMillis())
        scope.launch {
            saveSnooze(context.applicationContext, item.id, untilMillis)
            onShowSnackbar("Snoozed \"${item.title}\" for 7 days")
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("suggestions_section")
    ) {
        SectionHeader(
            title = "Suggested",
            actionLabel = if (activeSuggestions.isEmpty()) "All clear" else "${activeSuggestions.size} picks",
            actionColor = if (activeSuggestions.isEmpty()) colors.cleanHue else colors.signal,
            modifier = Modifier.padding(horizontal = spacing.pagePadding)
        )
        Spacer(Modifier.height(spacing.md))

        if (activeSuggestions.isEmpty()) {
            EmptyState(
                kind = EmptyStateKind.ALL_CLEAR,
                title = "All clear",
                guidance = "No active suggestions or warnings right now.",
                accentColor = colors.cleanHue,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pagePadding)
                    .testTag("suggestions_all_clear")
            )
        } else {
            val rowState = rememberLazyListState()
            val snapFling = rememberSnapFlingBehavior(lazyListState = rowState)

            // No Modifier.animateItem() here — deliberate (2026-12-07).
            // This list is rebuilt from live telemetry on every inputs
            // tick, so items appear/disappear while the snap fling is
            // running; placement animations on that path raced the
            // lookahead pass and crashed the app twice
            // ("place is called on a deactivated node" /
            // "Placement happened before lookahead",
            // LazyListMeasuredItem.kt:247, foundation 1.7.0). The BOM
            // bump to 1.8.2 fixes the framework side; the animation
            // stays off on this stream-fed list.
            LazyRow(
                state = rowState,
                flingBehavior = snapFling,
                contentPadding = PaddingValues(horizontal = spacing.pagePadding),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("suggestions_carousel")
            ) {
                itemsIndexed(
                    items = activeSuggestions,
                    key = { _, item -> item.id }
                ) { index, item ->
                    SuggestionCard(
                        item = item,
                        isMostUrgent = index == 0,
                        onOpenTool = onNavigateTool,
                        onDismissSnooze = snoozeForSevenDays,
                        modifier = Modifier
                    )
                }
            }
        }
    }
}

private suspend fun saveSnooze(
    context: Context,
    ruleId: String,
    untilMillis: Long
) {
    val now = System.currentTimeMillis()
    context.suggestionSnoozeDataStore.edit { prefs ->
        val existing = SuggestionSnooze.pruneExpired(
            SuggestionSnooze.decode(prefs[SNOOZE_MAP_KEY]),
            now
        )
        val updated = existing + (ruleId to untilMillis)
        prefs[SNOOZE_MAP_KEY] = SuggestionSnooze.encode(updated)
    }
}
