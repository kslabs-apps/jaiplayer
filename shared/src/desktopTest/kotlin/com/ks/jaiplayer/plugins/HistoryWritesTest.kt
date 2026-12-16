package com.ks.jaiplayer.plugins

import com.ks.jaiplayer.desktop.PrefsSettingsStore
import com.ks.jaiplayer.plugins.recent.RecentFiles
import com.ks.jaiplayer.plugins.resume.ResumePositions
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.utility.playbackengine.player.MediaRef
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * AST-036 (JP-038): history writes only what changed and saves to disk once per batch, off the playback path; the last
 * position survives quitting. A counting store stands in for the disk.
 */
class HistoryWritesTest {
    /** Counts writes and saves to disk ([batch] is one save; a lone write is one save too). */
    private class CountingStore : SettingsStore {
        val values = MemorySettingsStore()
        var puts = 0
        var saves = 0
        private var inBatch = false
        override fun getString(key: String) = values.getString(key)
        override fun putString(key: String, value: String?) {
            puts++
            values.putString(key, value)
            if (!inBatch) saves++
        }
        override fun batch(block: () -> Unit) {
            if (inBatch) return block()
            inBatch = true
            try { block() } finally { inBatch = false }
            saves++
        }
        fun reset() { puts = 0; saves = 0 }
    }

    private val minute = 60_000L
    private val film = 90 * minute
    private fun uri(i: Int) = "file:///films/$i.mkv"

    private fun withEntries(n: Int): Pair<CountingStore, ResumePositions> {
        val store = CountingStore()
        val positions = ResumePositions(store)
        for (i in n downTo 1) positions.record(uri(i), "$i", 10 * minute, film, i.toLong())
        store.reset()
        return store to positions
    }

    // issue: JP-038
    @Test fun aPlayingFilesProgressWritesOneValueAndSavesOnceAt0And1And50Entries() {
        for (n in listOf(0, 1, 50)) {
            val (store, positions) = withEntries(n)
            val playing = if (n == 0) uri(99) else uri(1)
            positions.record(playing, "playing", 11 * minute, film, 1_000)
            val first = store.puts
            store.reset()
            positions.record(playing, "playing", 12 * minute, film, 2_000)
            assertEquals(1, store.puts, "$n entries: only the position changes")
            assertEquals(1, store.saves, "$n entries: one save")
            assertTrue(first <= 3 * (n + 1) + 1, "$n entries: the first record is bounded ($first)")
        }
    }

    // issue: JP-038
    @Test fun nothingChangedWritesNothing() {
        val (store, positions) = withEntries(5)
        positions.record(uri(1), "1", 10 * minute, film, 1)
        assertEquals(0, store.puts)
        assertEquals(0, store.saves)
        val recent = RecentFiles(store)
        recent.add(MediaRef(uri(1), "1"))
        store.reset()
        recent.add(MediaRef(uri(1), "1"))
        assertEquals(0, store.puts, "adding the file already first changes nothing")
    }

    // issue: JP-038
    @Test fun rapidSwitchingAndPausingSaveOncePerChange() {
        val (store, positions) = withEntries(50)
        repeat(20) { i -> positions.record(uri(if (i % 2 == 0) 1 else 2), "x", (10 + i) * minute, film, 100L + i) }
        assertEquals(20, store.saves, "one save per update, however many values move")
        store.reset()
        // Paused: the same position reported again writes nothing.
        repeat(5) { positions.record(uri(2), "x", 29 * minute, film, 119) }
        assertEquals(0, store.saves)
    }

    // issue: JP-038
    @Test fun evictionAtFiftyStaysCorrectAndClearsTheOldSlots() {
        val (store, positions) = withEntries(50)
        positions.record(uri(51), "51", 10 * minute, film, 51)
        assertEquals(1, store.saves)
        val kept = ResumePositions(store.values).load()
        assertEquals(50, kept.size)
        assertEquals(uri(51), kept.first().uri)
        assertTrue(kept.none { it.uri == uri(50) }, "the oldest goes")
        // Finished: the entry is forgotten and the list shrinks, one save.
        store.reset()
        positions.record(uri(51), "51", film - 1_000, film, 52)
        assertEquals(1, store.saves)
        assertEquals(49, ResumePositions(store.values).load().size)
        assertEquals(null, store.values.getString("pos.49.uri"), "no slot is left behind")
    }

    // issue: JP-038
    @Test fun theLastPositionSurvivesARestart() {
        val (store, positions) = withEntries(3)
        positions.record(uri(2), "2", 42 * minute, film, 9)
        assertEquals(42 * minute, ResumePositions(store.values).get(uri(2))?.positionMs)
    }

    private val node = Preferences.userRoot().node("com/ks/jaiplayer/test-history-writes-${ProcessHandle.current().pid()}")

    @AfterTest fun removeNode() = runCatching { node.removeNode() }.let {}

    // issue: JP-038
    @Test fun theDesktopStoreSavesOncePerBatchOffThePlaybackPathAndAtQuit() {
        var flushes = 0
        val pending = mutableListOf<Runnable>()
        val store = PrefsSettingsStore(node, flush = { flushes++ }, later = { pending += it })
        val positions = ResumePositions(store)
        for (i in 1..50) positions.record(uri(i), "$i", 10 * minute, film, i.toLong())
        assertEquals(0, flushes, "never on the caller's thread")
        assertEquals(1, pending.size, "one flush asked for many batches until it runs")
        pending.removeAt(0).run()
        assertEquals(1, flushes)
        positions.record(uri(50), "50", 11 * minute, film, 60)
        assertEquals(42 * 0 + 1, pending.size)
        // Quitting saves at once, whatever is pending.
        store.flushNow()
        assertEquals(2, flushes)
        assertEquals(11 * minute, ResumePositions(store).get(uri(50))?.positionMs)
    }
}
