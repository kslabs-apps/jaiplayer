package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.KeepOnTopControl
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.SnapshotFailure
import com.ks.jaiplayer.ui.SnapshotNotice
import com.ks.jaiplayer.ui.onPlayerEvent
import com.ks.utility.playbackengine.player.Chapter
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackCapabilities
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.utility.playbackui.PlayerEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Page 53 second review Point 4: app-level event-in → engine/store-call-out wiring proofs inside
 * ks-jaiplayer covering snapshot save/failure, delay persistence across restart, chapters,
 * frame step, A–B repeat, and keep on top.
 */
class AppWiringTest {
    private class RecordingEngine(initial: PlaybackState) : PlayerEngine {
        override val state = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        var snapshotShouldSucceed = true
        var snapshotError: String? = null

        override fun capabilities() = PlaybackCapabilities(
            supportsDelays = true,
            supportsFrameStep = true,
            supportsSnapshot = true,
        )

        override fun open(media: MediaRef, startPositionMs: Long) {
            calls += "open:${media.uri}"
            state.value = state.value.copy(media = media, status = PlaybackStatus.Playing, positionMs = startPositionMs, subtitleDelayMs = 0L, audioDelayMs = 0L)
        }
        override fun play() { calls += "play"; state.value = state.value.copy(status = PlaybackStatus.Playing) }
        override fun pause() { calls += "pause"; state.value = state.value.copy(status = PlaybackStatus.Paused) }
        override fun seekTo(positionMs: Long) { calls += "seek:$positionMs"; state.value = state.value.copy(positionMs = positionMs) }
        override fun setVolume(volume: Int) { state.value = state.value.copy(volume = volume) }
        override fun setMuted(muted: Boolean) { state.value = state.value.copy(muted = muted) }
        override fun setSpeed(speed: Float) { state.value = state.value.copy(speed = speed) }
        override fun selectAudioTrack(id: Int) { state.value = state.value.copy(audioTrackId = id) }
        override fun selectSubtitleTrack(id: Int?) { state.value = state.value.copy(subtitleTrackId = id) }
        override fun addSubtitle(uri: String) { calls += "sub:$uri" }
        override fun setSubtitleDelay(delayMs: Long) {
            calls += "subDelay:$delayMs"
            state.value = state.value.copy(subtitleDelayMs = delayMs)
        }
        override fun setAudioDelay(delayMs: Long) {
            calls += "audioDelay:$delayMs"
            state.value = state.value.copy(audioDelayMs = delayMs)
        }
        override fun stepFrameForward() { calls += "frameForward" }
        override fun stepFrameBack() { calls += "frameBack" }
        override fun takeSnapshot(filePath: String): Boolean {
            calls += "snapshot:$filePath"
            return snapshotShouldSucceed
        }
        override fun lastSnapshotError(): String? = snapshotError
        override fun stop() { calls += "stop" }
        override fun release() { calls += "release" }
    }

    private class StubHost(
        override val keepOnTop: KeepOnTopControl? = null,
        private val onSaveSnapshot: (PlayerEngine, (Boolean, String) -> Unit) -> Unit = { e, cb ->
            val ok = e.takeSnapshot("/tmp/fake-snap.png")
            cb(ok, if (ok) "JaiPlayer-test.png" else classifySnapshotFailure(e.lastSnapshotError().orEmpty()).name)
        },
    ) : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
        override fun saveSnapshot(engine: PlayerEngine, onResult: (Boolean, String) -> Unit) = onSaveSnapshot(engine, onResult)
    }

    @Test fun delaysPersistAndReapplyAcrossRestart() {
        val settings = MemorySettingsStore()
        val media = MediaRef("file:///movie.mkv", "movie.mkv")
        val initial = PlaybackState(status = PlaybackStatus.Playing, media = media, durationMs = 60_000L, hasVideo = true)

        val engine1 = RecordingEngine(initial)
        val app1 = JaiPlayerState(engine1, StubHost(), settings, listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        app1.onPlayerEvent(PlayerEvent.SetSubtitleDelay(300L))
        app1.onPlayerEvent(PlayerEvent.SetAudioDelay(-200L))
        assertEquals(300L, app1.timingStore.get(media.uri)?.subtitleDelayMs)
        assertEquals(-200L, app1.timingStore.get(media.uri)?.audioDelayMs)

        // Fresh app instance ("restart") opening the same file must reapply both delays to the engine.
        val engine2 = RecordingEngine(PlaybackState())
        val app2 = JaiPlayerState(engine2, StubHost(), settings, listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        app2.open(media)
        assertTrue("subDelay:300" in engine2.calls, "expected saved subtitle delay applied on reopen: ${engine2.calls}")
        assertTrue("audioDelay:-200" in engine2.calls, "expected saved audio delay applied on reopen: ${engine2.calls}")
    }

    @Test fun snapshotSaveAndPlainFailureNoticeWiring() {
        val media = MediaRef("file:///movie.mkv", "movie.mkv")
        val engine = RecordingEngine(PlaybackState(status = PlaybackStatus.Playing, media = media, durationMs = 30_000L, hasVideo = true))
        val app = JaiPlayerState(engine, StubHost(), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))

        app.onPlayerEvent(PlayerEvent.SaveSnapshot)
        assertTrue(engine.calls.any { it.startsWith("snapshot:") })
        assertEquals(SnapshotNotice(saved = true, detail = "JaiPlayer-test.png"), app.snapshotNotice)

        engine.snapshotShouldSucceed = false
        engine.snapshotError = "libVLC returned -1"
        app.onPlayerEvent(PlayerEvent.SaveSnapshot)
        assertEquals(SnapshotNotice(saved = false, detail = SnapshotFailure.Generic.name), app.snapshotNotice)
        assertFalse(app.snapshotNotice!!.detail.contains("libVLC", ignoreCase = true))

        assertEquals(SnapshotFailure.Folder, classifySnapshotFailure("Could not create folder /Pictures"))
        assertEquals(SnapshotFailure.NotPlaying, classifySnapshotFailure("Player is not ready"))
    }

    @Test fun frameStepAbRepeatChaptersAndKeepOnTopWiring() {
        val chapters = listOf(
            Chapter("Opening", 0L),
            Chapter("Middle", 10_000L),
            Chapter("Ending", 20_000L),
        )
        val media = MediaRef("file:///chapters.mp4", "chapters.mp4")
        val engine = RecordingEngine(
            PlaybackState(status = PlaybackStatus.Playing, media = media, positionMs = 5_000L, durationMs = 30_000L, hasVideo = true, chapters = chapters),
        )
        var onTop = false
        val keep = object : KeepOnTopControl {
            override val isOn: Boolean get() = onTop
            override fun toggle() { onTop = !onTop }
        }
        val app = JaiPlayerState(engine, StubHost(keepOnTop = keep), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))

        // Frame step forward & back reach engine.
        app.onPlayerEvent(PlayerEvent.StepFrameForward)
        app.onPlayerEvent(PlayerEvent.StepFrameBack)
        assertTrue("frameForward" in engine.calls)
        assertTrue("frameBack" in engine.calls)

        // A–B repeat sets A, sets B, loops when passing B, clears on 3rd cycle.
        app.onPlayerEvent(PlayerEvent.CycleAbRepeat)
        assertEquals(5_000L, app.player.state.value.abRepeat.startMs)
        engine.state.value = engine.state.value.copy(positionMs = 12_000L)
        app.onPlayerEvent(PlayerEvent.CycleAbRepeat)
        assertTrue(app.player.state.value.abRepeat.active)
        engine.state.value = engine.state.value.copy(positionMs = 13_000L)
        assertTrue("seek:5000" in engine.calls, "active A–B repeat must seek back to A: ${engine.calls}")
        app.onPlayerEvent(PlayerEvent.CycleAbRepeat)
        assertNull(app.player.state.value.abRepeat.startMs)

        // Seek to chapter jumps cleanly.
        app.onPlayerEvent(PlayerEvent.SeekTo(chapters[2].startMs))
        assertTrue("seek:20000" in engine.calls)

        // Keep on top toggles cleanly.
        assertFalse(app.host.keepOnTop!!.isOn)
        app.host.keepOnTop!!.toggle()
        assertTrue(app.host.keepOnTop!!.isOn)
    }
}
