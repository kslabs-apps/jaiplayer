package com.ks.jaiplayer

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.TimingStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimingStoreTest {
    @Test fun persistsClampsResetsAndCapsEntries() {
        val raw = MemorySettingsStore()
        val store = TimingStore(raw, max = 3)

        store.set("file:///a.mkv", subtitleDelayMs = 200L, audioDelayMs = -100L, nowMs = 1L)
        assertEquals(200L, store.get("file:///a.mkv")?.subtitleDelayMs)
        assertEquals(-100L, store.get("file:///a.mkv")?.audioDelayMs)

        // Values clamp to ±60 s.
        store.set("file:///b.mkv", subtitleDelayMs = 99_000L, audioDelayMs = -99_000L, nowMs = 2L)
        assertEquals(TimingStore.MAX_DELAY_MS, store.get("file:///b.mkv")?.subtitleDelayMs)
        assertEquals(-TimingStore.MAX_DELAY_MS, store.get("file:///b.mkv")?.audioDelayMs)

        // Most recent entries stay when capped at max = 3.
        store.set("file:///c.mkv", subtitleDelayMs = 100L, audioDelayMs = 0L, nowMs = 3L)
        store.set("file:///d.mkv", subtitleDelayMs = 0L, audioDelayMs = 300L, nowMs = 4L)
        assertEquals(listOf("file:///d.mkv", "file:///c.mkv", "file:///b.mkv"), store.load().map { it.uri })
        assertNull(store.get("file:///a.mkv"))

        // Returning both delays to 0 removes the entry.
        store.set("file:///c.mkv", subtitleDelayMs = 0L, audioDelayMs = 0L, nowMs = 5L)
        assertNull(store.get("file:///c.mkv"))

        // Explicit reset removes the entry.
        store.reset("file:///d.mkv")
        assertNull(store.get("file:///d.mkv"))
        assertEquals(listOf("file:///b.mkv"), store.load().map { it.uri })
    }

    @Test fun skipsPrivateStreamLinks() {
        val raw = MemorySettingsStore()
        val store = TimingStore(raw)
        val secretUrl = "https://example.com/movie.mkv?token=supersecret123"

        store.set(secretUrl, subtitleDelayMs = 500L, audioDelayMs = 200L, nowMs = 1L)
        assertNull(store.get(secretUrl))
        assertTrue(store.load().isEmpty())
        assertTrue(raw.dump().none { "supersecret" in it })
    }

    @Test fun stripsLegacyPrivateOrZeroEntriesOnLoad() {
        val raw = MemorySettingsStore()
        raw.putString("timing.count", "3")
        raw.putString("timing.0.uri", "https://example.com/x.mkv?sig=secret")
        raw.putString("timing.0.val", "100,0,1")
        raw.putString("timing.1.uri", "file:///zero.mkv")
        raw.putString("timing.1.val", "0,0,2")
        raw.putString("timing.2.uri", "file:///keep.mkv")
        raw.putString("timing.2.val", "-200,100,3")

        val store = TimingStore(raw)
        val loaded = store.load()
        assertEquals(listOf("file:///keep.mkv"), loaded.map { it.uri })
        assertTrue(raw.dump().none { "secret" in it })
    }
}
