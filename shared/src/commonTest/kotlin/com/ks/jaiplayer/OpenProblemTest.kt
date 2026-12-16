package com.ks.jaiplayer

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.OpenProblem
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** JP-025: a missing path or a file that is not media opened a silent black player; now a message, and the screen stays. */
class OpenProblemTest {
    private class Host(private val present: Set<String>) : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = media.uri in present
        override fun location(media: MediaRef) = ""
    }

    /** An engine that opens the file but never finds a length: what a non-media file does. */
    private class SilentEngine : com.ks.utility.playbackengine.player.PlayerEngine by FakeEngine(PlaybackState()) // never reports a length

    private fun state(host: Host, engine: com.ks.utility.playbackengine.player.PlayerEngine = FakeEngine()) =
        JaiPlayerState(engine, host, MemorySettingsStore(), listOf("en"), emptyList(), scope = CoroutineScope(Dispatchers.Unconfined)).also { it.openTimeoutMs = 100 }

    // issue: JP-025
    @Test fun aMissingFileGivesAMessageAndTheHomeScreenStays() {
        val app = state(Host(emptySet()))
        app.open(MediaRef("file:///nowhere/video.mkv", "video.mkv"))
        assertEquals(OpenProblem.NotFound, app.openProblem)
        assertEquals("video.mkv", app.openProblemName)
        assertEquals(Screen.Home, app.screen)
    }

    // issue: JP-025
    @Test fun anEmptyPathOpensNothingAndSaysSo() {
        val app = state(Host(emptySet()))
        app.open(MediaRef("", ""))
        assertEquals(OpenProblem.NotFound, app.openProblem)
        assertEquals(Screen.Home, app.screen)
    }

    // issue: JP-025
    @Test fun aFileThatIsNotMediaIsClosedWithAMessageAfterAWhile() = runBlocking {
        val uri = "file:///docs/SHA256SUMS"
        val app = state(Host(setOf(uri)), SilentEngine())
        app.open(MediaRef(uri, "SHA256SUMS"))
        assertEquals(Screen.Player, app.screen)
        repeat(50) { if (app.openProblem == null) delay(50) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)
        assertEquals("SHA256SUMS", app.openProblemName)
        assertEquals(Screen.Home, app.screen)
    }

    @Test fun aGoodFileKeepsPlayingWithoutAMessage() = runBlocking {
        val uri = "file:///films/a.mkv"
        val engine = FakeEngine()
        val app = state(Host(setOf(uri)), engine)
        app.open(MediaRef(uri, "a.mkv"))
        engine.state.value = engine.state.value.copy(durationMs = 60_000, status = PlaybackStatus.Playing)
        delay(300)
        assertNull(app.openProblem)
        assertEquals(Screen.Player, app.screen)
    }

    // issue: JP-025
    @Test fun anEngineThatEndsWithNothingPlayedGivesTheMessageAtOnceNotAfterTheTimeout() = runBlocking {
        val uri = "file:///docs/notes.txt"
        val engine = FakeEngine()
        val app = state(Host(setOf(uri)), engine).also { it.openTimeoutMs = 60_000 }
        app.open(MediaRef(uri, "notes.txt"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Ended, durationMs = 0, positionMs = 0)
        repeat(40) { if (app.openProblem == null) delay(25) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)
        assertEquals(Screen.Home, app.screen)
    }

    /** A plugin that notes every file reported as opened, as Recent files does. */
    private class Opened : com.ks.jaiplayer.plugin.JaiPlugin {
        override val id = "test-opened"
        val uris = mutableListOf<String>()
        override fun install(context: com.ks.jaiplayer.plugin.PluginContext) = context.onMediaOpened { uris += it.uri }
    }

    private fun stateWith(host: Host, engine: com.ks.utility.playbackengine.player.PlayerEngine, plugin: Opened) =
        JaiPlayerState(engine, host, MemorySettingsStore(), listOf("en"), listOf(plugin), scope = CoroutineScope(Dispatchers.Unconfined)).also { it.openTimeoutMs = 100 }

    // issue: JP-027
    @Test fun openingAnotherFileClosesTheCantPlayDialog() = runBlocking {
        val bad = "file:///docs/SHA256SUMS"
        val good = "file:///films/a.mkv"
        val engine = FakeEngine()
        val app = state(Host(setOf(bad, good)), engine)
        app.open(MediaRef(bad, "SHA256SUMS"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Ended, durationMs = 0, positionMs = 0)
        repeat(40) { if (app.openProblem == null) delay(25) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)
        // A second launch opens a valid file while the dialog is up: the dialog goes.
        app.open(MediaRef(good, "a.mkv"))
        assertNull(app.openProblem)
        assertEquals(Screen.Player, app.screen)
    }

    // issue: JP-028
    @Test fun onlyAFileThatOpenedGoesToRecentFiles() = runBlocking {
        val bad = "file:///docs/SHA256SUMS"
        val good = "file:///films/a.mkv"
        val plugin = Opened()
        val engine = FakeEngine()
        val app = stateWith(Host(setOf(bad, good)), engine, plugin)
        app.open(MediaRef(bad, "SHA256SUMS"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Ended, durationMs = 0, positionMs = 0)
        repeat(40) { if (app.openProblem == null) delay(25) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem)
        assertEquals(emptyList(), plugin.uris, "a file that could not be played is not in Recent files")
        app.open(MediaRef(good, "a.mkv"))
        engine.state.value = engine.state.value.copy(durationMs = 60_000, status = PlaybackStatus.Playing)
        repeat(40) { if (plugin.uris.isEmpty()) delay(25) }
        assertEquals(listOf(good), plugin.uris)
    }
}
