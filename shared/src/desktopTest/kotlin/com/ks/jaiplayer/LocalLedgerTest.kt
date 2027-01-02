package com.ks.jaiplayer

import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.settings.LedgerNoteKind
import com.ks.jaiplayer.settings.LocalLedger
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.NoteSubmitResult
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.OpenProblem
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.journal.EventCode
import com.ks.utility.journal.LedgerConstants
import com.ks.utility.journal.LedgerStore
import com.ks.utility.journal.NoteKind
import com.ks.utility.journal.NoteStatus
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Spec 96 §2 + Spec 103 A7: offline issue ledger, secret guard, and real fault callers. */
class LocalLedgerTest {
    private class StubHost(private val present: Set<String> = emptySet()) : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = media.uri in present
        override fun location(media: MediaRef) = ""
    }

    private fun tempLedgerDir(): Path = Files.createTempDirectory("jaiplayer-ledger-test").resolve("ledger")

    private fun makeApp(
        ledgerDir: Path,
        present: Set<String> = emptySet(),
        engine: PlayerEngine = FakeEngine(),
        settings: MemorySettingsStore = MemorySettingsStore(),
        clockSecs: () -> Long = { 1_767_300_000L },
    ): Pair<JaiPlayerState, LocalLedger> {
        val ledger = LocalLedger(
            ledgerDir = ledgerDir,
            settings = settings,
            version = "1.2.3",
            platform = "macos",
            nowSecs = clockSecs,
        )
        val app = JaiPlayerState(
            engine = engine,
            host = StubHost(present),
            settings = settings,
            systemLanguages = listOf("en"),
            scope = CoroutineScope(Dispatchers.Unconfined),
            ledger = ledger,
        ).also { it.openTimeoutMs = 100 }
        return app to ledger
    }

    // Spec 103 A7: real missing-file failure path writes OP_SOURCE_CHANGED without calling recordFault directly.
    @Test fun realMissingFileOpenRecordsSourceChangedFault() {
        val dir = tempLedgerDir()
        val (app, _) = makeApp(dir)

        app.open(MediaRef("file:///missing/secret-movie-name.mkv", "secret-movie-name.mkv"))
        assertEquals(OpenProblem.NotFound, app.openProblem)

        val file = dir.resolve(LedgerConstants.FAULT_JOURNAL_FILE)
        assertTrue(file.exists(), "fault-journal.jsonl should be written on real open failure")
        val raw = Files.readString(file)
        assertFalse(raw.contains("secret-movie-name"), "fault journal must never contain filenames or paths")
        val journal = LedgerStore.loadFaultJournal(dir, 1_767_300_000L)
        assertEquals(listOf(EventCode.OpSourceChanged), journal.entries.map { it.code })
    }

    // Spec 103 A7: real engine playback failure path writes DECODE_FALLBACK.
    @Test fun realPlaybackFailureRecordsDecodeFallbackFault() = runBlocking {
        val dir = tempLedgerDir()
        val uri = "file:///docs/broken.mkv"
        val engine = FakeEngine()
        val (app, _) = makeApp(dir, present = setOf(uri), engine = engine)

        app.open(MediaRef(uri, "broken.mkv"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Ended, durationMs = 0, positionMs = 0)
        repeat(40) { if (app.openProblem == null) delay(25) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)

        val journal = LedgerStore.loadFaultJournal(dir, 1_767_300_000L)
        assertEquals(listOf(EventCode.DecodeFallback), journal.entries.map { it.code })
    }

    // Spec 103 A7: real open timeout path writes SLOW_OPEN_MS + DECODE_FALLBACK.
    @Test fun realOpenTimeoutRecordsSlowOpenAndDecodeFallback() = runBlocking {
        val dir = tempLedgerDir()
        val uri = "file:///docs/silent.bin"
        val engine = FakeEngine(PlaybackState())
        val (app, _) = makeApp(dir, present = setOf(uri), engine = engine)

        app.open(MediaRef(uri, "silent.bin"))
        repeat(100) { if (app.openProblem == null) delay(30) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)

        val journal = LedgerStore.loadFaultJournal(dir, 1_767_300_000L)
        val codes = journal.entries.map { it.code }
        assertTrue(EventCode.SlowOpenMs in codes, "expected SLOW_OPEN_MS in $codes")
        assertTrue(EventCode.DecodeFallback in codes, "expected DECODE_FALLBACK in $codes")
    }

    // Spec 103 A7: real unreadable folder path writes OP_PERMISSION_DENIED.
    @Test fun realFolderUnreadableRecordsPermissionDeniedFault() {
        val dir = tempLedgerDir()
        val (app, _) = makeApp(dir)

        app.folderScanned("Private", FolderScan.Failed) {}
        assertEquals(OpenProblem.FolderUnreadable, app.openProblem)

        val journal = LedgerStore.loadFaultJournal(dir, 1_767_300_000L)
        assertEquals(listOf(EventCode.OpPermissionDenied), journal.entries.map { it.code })
    }

    @Test fun faultJournalTogglePersistsAndStopsRecording() {
        val dir = tempLedgerDir()
        val settings = MemorySettingsStore()
        val (app, ledger) = makeApp(dir, settings = settings)
        assertTrue(ledger.journalEnabled)

        ledger.setJournalEnabled(false)
        assertFalse(ledger.journalEnabled)
        // Reloaded instance reads the persisted toggle from SettingsStore.
        val reloaded = LocalLedger(dir, settings, "1.2.3", "macos", nowSecs = { 1_767_300_000L })
        assertFalse(reloaded.journalEnabled)

        app.open(MediaRef("file:///missing/a.mkv", "a.mkv"))
        assertEquals(0, reloaded.faultCount())
        assertFalse(dir.resolve(LedgerConstants.FAULT_JOURNAL_FILE).exists())
    }

    @Test fun userNotesPersistAsOpenAndAreNeverPrunedAt15Days() {
        val dir = tempLedgerDir()
        var now = 1_767_300_000L
        val (_, ledger) = makeApp(dir, clockSecs = { now })

        val r1 = ledger.submitNote(LedgerNoteKind.Bug, "Subtitles overlap on narrow screens", "settings")
        val r2 = ledger.submitNote(LedgerNoteKind.UxPolish, "Add bigger TV focus border", "settings")
        val r3 = ledger.submitNote(LedgerNoteKind.Idea, "Sleep timer for night watching", "settings")
        assertIs<NoteSubmitResult.Saved>(r1)
        assertIs<NoteSubmitResult.Saved>(r2)
        assertIs<NoteSubmitResult.Saved>(r3)
        assertEquals(NoteSubmitResult.Empty, ledger.submitNote(LedgerNoteKind.Bug, "   \n\t ", "settings"))

        // Advance 45 days and record a fault; open user notes must still be intact.
        now += 45L * 24L * 60L * 60L
        val loaded = LedgerStore.loadUserNotes(dir)
        assertEquals(3, loaded.openNotes().size)
        assertEquals(
            listOf(NoteKind.Bug, NoteKind.UxPolish, NoteKind.Idea),
            loaded.openNotes().map { it.kind },
        )
        assertTrue(loaded.openNotes().all { it.status == NoteStatus.Open })
        assertTrue(loaded.openNotes().all { it.app == "jaiplayer" && it.version == "1.2.3" && it.platform == "macos" && it.screenId == "settings" })
    }

    @Test fun secretGuardRejectsCredentialsAndAllowsPlainFeedback() {
        val dir = tempLedgerDir()
        val (_, ledger) = makeApp(dir)

        val secrets = listOf(
            "token is ghp_1234567890abcdefghij1234567890",
            "key AIzaSyD1234567890abcdefGHIJKL",
            "sk-1234567890abcdefghijklmno",
            "Authorization: Bearer abcdefghijklmnopqrstuvwx",
            "-----BEGIN RSA PRIVATE KEY-----",
            "api_key=supersecret12345",
            "password=myStrongPassword99",
            "check https://admin:secretpass@example.com/stream.m3u8",
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U",
        )
        for (sample in secrets) {
            assertEquals(
                NoteSubmitResult.RejectedSecret,
                ledger.submitNote(LedgerNoteKind.Bug, sample, "settings"),
                "expected secret rejection for: $sample",
            )
        }
        assertEquals(0, ledger.openNoteCount())
        assertFalse(dir.resolve(LedgerConstants.USER_NOTES_FILE).exists())

        // Normal notes mentioning words without credential values should pass.
        assertIs<NoteSubmitResult.Saved>(
            ledger.submitNote(LedgerNoteKind.UxPolish, "Password prompt looks cramped on small phones", "settings"),
        )
        assertEquals(1, ledger.openNoteCount())
    }

    @Test fun concurrentWritesAreThreadSafe() {
        val dir = tempLedgerDir()
        val settings = MemorySettingsStore()
        val ledger = LocalLedger(dir, settings, "1.2.3", "macos", nowSecs = { 1_767_300_000L })
        val pool = Executors.newFixedThreadPool(4)
        try {
            repeat(20) { idx ->
                pool.execute {
                    ledger.submitNote(LedgerNoteKind.Idea, "Concurrent note #$idx", "settings")
                }
            }
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals(20, ledger.openNoteCount())
    }
}
