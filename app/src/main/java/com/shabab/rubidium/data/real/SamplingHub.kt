package com.shabab.rubidium.data.real

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/**
 * W3.2 — one shared ticker for every live sampler (Lab memory/SoC/
 * thermal/time-in-state, Performance System). Screens subscribe with
 * the interval they need; the hub runs a single coroutine at the
 * shortest requested interval and wakes only the subscribers whose
 * interval has elapsed. Refcounted: the ticker starts on the first
 * subscriber and stops when the last one leaves, so leaving a tab
 * stops the sampling.
 *
 * The scope is injectable so tests can pass a TestScope and drive the
 * ticker with virtual time. The clock is injectable for the same reason
 * (production: [SystemClock.elapsedRealtime]).
 */
class SamplingHub(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    private data class Subscriber(
        val intervalMs: Long,
        var lastEmittedMs: Long,
        val onTick: (Long) -> Unit
    )

    private val lock = Any()
    private val subscribers = LinkedHashMap<Any, Subscriber>()
    private var tickerJob: Job? = null
    private var tickIndex = 0L

    /** Diagnostics / tests: how many screens are sampling right now. */
    val activeSubscribers: Int
        get() = synchronized(lock) { subscribers.size }

    /** A flow of tick indices (0 immediately, then one per interval). */
    fun ticks(intervalMs: Long): Flow<Long> = callbackFlow {
        val id = Any()
        register(id, intervalMs) { tick -> trySend(tick) }
        // First value immediately so a screen never waits a full
        // interval for its first reading.
        trySend(0L)
        awaitClose { unregister(id) }
    }

    private fun register(id: Any, intervalMs: Long, onTick: (Long) -> Unit) {
        synchronized(lock) {
            subscribers[id] = Subscriber(
                intervalMs = intervalMs.coerceAtLeast(100L),
                lastEmittedMs = nowMs(),
                onTick = onTick
            )
            if (tickerJob?.isActive != true) {
                Log.d(TAG, "sampling hub started")
                tickerJob = scope.launch { runTicker() }
            }
        }
    }

    private fun unregister(id: Any) {
        synchronized(lock) {
            subscribers.remove(id)
            if (subscribers.isEmpty()) {
                tickerJob?.cancel()
                tickerJob = null
                Log.d(TAG, "sampling hub stopped")
            }
        }
    }

    private suspend fun runTicker() {
        while (true) {
            val interval = synchronized(lock) {
                subscribers.values.minOfOrNull { it.intervalMs } ?: return
            }
            delay(interval)
            val now = nowMs()
            val due = synchronized(lock) {
                subscribers.values
                    .filter { now - it.lastEmittedMs >= it.intervalMs }
                    .onEach { it.lastEmittedMs = now }
                    .map { it.onTick }
            }
            val tick = synchronized(lock) { ++tickIndex }
            due.forEach { it(tick) }
        }
    }

    companion object {
        private const val TAG = "SamplingHub"
    }
}
