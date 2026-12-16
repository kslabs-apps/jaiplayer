package com.ks.jaiplayer

import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.PluginContext
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.OpenProblem
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlayerError
import com.ks.utility.playbackengine.player.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * AST-035 (JP-036): a slow stream may start, but it goes to Recent files only on positive playback evidence (playing, its
 * position rising), never because the open timeout passed or a length was reported.
 */
class StreamHistoryTest {
    private class Host : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    private class Opened : JaiPlugin {
        override val id = "test-opened"
        val uris = mutableListOf<String>()
        override fun install(context: PluginContext) = context.onMediaOpened { uris += it.uri }
    }

    private val engine = FakeEngine()
    private val opened = Opened()
    private val app = JaiPlayerState(engine, Host(), MemorySettingsStore(), listOf("en"), listOf(opened), scope = CoroutineScope(Dispatchers.Unconfined))
        .also { it.openTimeoutMs = 100 }

    private val live = "http://192.168.1.20:8096/live/channel1.m3u8"
    private val film = "https://home.example/films/film.mkv"

    private fun playAt(positionMs: Long, durationMs: Long = 0) {
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, buffering = false, positionMs = positionMs, durationMs = durationMs)
    }

    // issue: JP-036
    @Test fun aStreamBufferingPastTheTimeoutStaysOpenAndOutOfRecent() = runBlocking {
        app.open(MediaRef(live, "Channel 1"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, buffering = true, positionMs = 0)
        delay(400)
        assertEquals(Screen.Player, app.screen, "a slow stream may still start")
        assertNull(app.openProblem)
        assertEquals(emptyList(), opened.uris)
        assertNull(app.confirmedUri)
    }

    // issue: JP-036
    @Test fun aLiveStreamWithNoLengthThatStartsLateGoesToRecentOnceWhenItPlays() = runBlocking {
        app.open(MediaRef(live, "Channel 1"))
        engine.state.value = engine.state.value.copy(buffering = true, positionMs = 0)
        delay(300)
        assertEquals(emptyList(), opened.uris)
        playAt(0); playAt(1_000)
        assertEquals(listOf(live), opened.uris)
        playAt(2_000); playAt(3_000)
        assertEquals(listOf(live), opened.uris, "once")
        assertEquals(live, app.confirmedUri)
    }

    // issue: JP-036
    @Test fun aLengthAloneIsNoEvidence() = runBlocking {
        app.open(MediaRef(film, "Film"))
        playAt(0, durationMs = 5_400_000)
        delay(300)
        playAt(0, durationMs = 5_400_000)
        assertEquals(emptyList(), opened.uris)
        playAt(800, durationMs = 5_400_000)
        assertEquals(listOf(film), opened.uris)
    }

    // issue: JP-036
    @Test fun aStreamThatFailsIsNeverAddedBeforeOrAfterTheTimeout() = runBlocking {
        app.open(MediaRef(live, "Channel 1"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Error, error = PlayerError.Network)
        repeat(20) { if (app.openProblem == null) delay(10) }
        assertEquals(OpenProblem.CannotPlay, app.openProblem, "an error before the timeout gives the message, as before")
        app.open(MediaRef(film, "Film"))
        engine.state.value = engine.state.value.copy(buffering = true, positionMs = 0)
        delay(300)
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Error, error = PlayerError.Network)
        playAt(500); playAt(900)
        assertEquals(emptyList(), opened.uris, "an error after the timeout ends the wait: nothing is added")
    }

    // issue: JP-036
    @Test fun switchingItemsAddsOnlyTheOneThatPlayedAndOnlyOnce() = runBlocking {
        app.open(MediaRef(live, "Channel 1"))
        playAt(0)
        app.open(MediaRef(film, "Film"))
        // The first stream's late progress is no evidence for anything now.
        playAt(0); playAt(1_500)
        playAt(2_500)
        assertEquals(listOf(film), opened.uris)
    }

    // issue: JP-036
    @Test fun aLocalFileStillOpensOnItsLength() = runBlocking {
        val file = "file:///films/a.mkv"
        app.open(MediaRef(file, "a.mkv"))
        engine.state.value = engine.state.value.copy(durationMs = 60_000, status = PlaybackStatus.Playing)
        repeat(40) { if (opened.uris.isEmpty()) delay(10) }
        assertEquals(listOf(file), opened.uris)
    }
}
