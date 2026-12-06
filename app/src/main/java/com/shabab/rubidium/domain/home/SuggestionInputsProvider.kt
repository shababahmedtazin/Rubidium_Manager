package com.shabab.rubidium.domain.home

/**
 * W9.5 — loads the [SuggestionInputs] the Home "Suggested now" carousel
 * evaluates. The production implementation is
 * [com.shabab.rubidium.data.real.home.RealSuggestionInputs]; previews
 * and `useRealData = false` use [SuggestionInputs.fakeDefault] instead.
 *
 * Gathering is lazy with a 2-minute cache inside the implementation and
 * is only ever triggered while Home is visible (the caller loads under
 * `repeatOnLifecycle(STARTED)`), never while the app is in the
 * background.
 */
interface SuggestionInputsProvider {
    suspend fun loadInputs(nowMillis: Long = System.currentTimeMillis()): SuggestionInputs
}
