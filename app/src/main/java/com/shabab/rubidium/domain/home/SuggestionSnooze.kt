package com.shabab.rubidium.domain.home

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * W9.5 — suggestion snooze persistence (7 days per suggestion id).
 *
 * Extracted from SuggestionsCarousel so the encode/decode/prune logic is
 * unit-testable and shared: the carousel keeps the same DataStore name
 * ("rubidium_suggestion_snoozes") and key ("snoozed_until_json"), so
 * snoozes saved by older builds still apply. A snooze hides its rule
 * until [SNOOZE_DURATION_MS] has passed; [SuggestionRules.evaluate]
 * does the filtering, this object only owns the stored map.
 */
object SuggestionSnooze {

    const val SNOOZE_DURATION_MS: Long = 7L * 24L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true }

    fun snoozeUntil(nowMillis: Long): Long = nowMillis + SNOOZE_DURATION_MS

    fun isSnoozed(snoozedUntilByRuleId: Map<String, Long>, ruleId: String, nowMillis: Long): Boolean {
        val until = snoozedUntilByRuleId[ruleId] ?: return false
        return until > nowMillis
    }

    /** Drops expired entries (until <= now); a corrupt map decodes to empty. */
    fun pruneExpired(snoozedUntilByRuleId: Map<String, Long>, nowMillis: Long): Map<String, Long> =
        snoozedUntilByRuleId.filterValues { it > nowMillis }

    fun encode(snoozedUntilByRuleId: Map<String, Long>): String =
        json.encodeToString(snoozedUntilByRuleId)

    fun decode(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Long>>(raw) }
            .getOrDefault(emptyMap())
    }
}
