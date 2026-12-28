package com.ks.jaiplayer.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Page 53 second review Point 1: proves open-film → immediate-Home with a deferred main thread
 * can never let the queued film aspect ratio overwrite Home, and that failures clear askedRatio.
 */
class MacAspectRatioTest {
    @Test fun openFilmThenImmediateHomeNeverOverwritesHome() {
        val pending = ArrayDeque<() -> Unit>()
        val applied = mutableListOf<Double?>()
        val dispatcher = AspectRatioDispatcher(
            enqueue = { pending.addLast(it) },
            apply = { ratio -> applied += ratio; true },
        )

        // Open a 16:9 film, then immediately return Home (null) before the main thread drains.
        dispatcher.request(16.0 / 9.0)
        dispatcher.request(null)
        assertEquals(2, pending.size)
        assertEquals(emptyList(), applied)

        // Drain queued callbacks: stale 16:9 request MUST be skipped; Home (null) wins.
        while (pending.isNotEmpty()) pending.removeFirst().invoke()
        assertEquals(listOf<Double?>(null), applied)
    }

    @Test fun failureClearsAskedRatioSoRetryRunsAgain() {
        val pending = ArrayDeque<() -> Unit>()
        var shouldSucceed = false
        val attempts = mutableListOf<Double?>()
        val dispatcher = AspectRatioDispatcher(
            enqueue = { pending.addLast(it) },
            apply = { ratio -> attempts += ratio; shouldSucceed },
        )

        // First attempt fails.
        dispatcher.request(16.0 / 9.0)
        pending.removeFirst().invoke()
        assertEquals(listOf<Double?>(16.0 / 9.0), attempts)

        // Retrying the same ratio MUST NOT be suppressed after failure.
        shouldSucceed = true
        dispatcher.request(16.0 / 9.0)
        pending.removeFirst().invoke()
        assertEquals(listOf<Double?>(16.0 / 9.0, 16.0 / 9.0), attempts)

        // Once applied, duplicate request is coalesced.
        dispatcher.request(16.0 / 9.0)
        assertEquals(0, pending.size)
    }

    @Test fun resetDropsStaleQueuedRatio() {
        val pending = ArrayDeque<() -> Unit>()
        val applied = mutableListOf<Double?>()
        val dispatcher = AspectRatioDispatcher(
            enqueue = { pending.addLast(it) },
            apply = { ratio -> applied += ratio; true },
        )
        dispatcher.request(2.39)
        dispatcher.reset()
        pending.removeFirst().invoke()
        assertEquals(emptyList(), applied)
    }
}
