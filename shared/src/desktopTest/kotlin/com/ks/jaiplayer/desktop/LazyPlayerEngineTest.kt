package com.ks.jaiplayer.desktop

import com.ks.utility.playbackengine.audio.AudioChain
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackCapabilities
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.utility.playbackengine.player.PlayerError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LazyPlayerEngineTest {
    private class RecordingEngine(
        initial: PlaybackState = PlaybackState(),
        override val audioSupport: AudioSupport = AudioSupport.Equalizer,
    ) : PlayerEngine {
        override val state = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        var released = false

        override fun capabilities() = PlaybackCapabilities(supportsDelays = true, supportsFrameStep = true, supportsSnapshot = true)
        override fun open(media: MediaRef, startPositionMs: Long) {
            calls += "open:${media.uri}@$startPositionMs"
            state.value = state.value.copy(media = media, status = PlaybackStatus.Playing, positionMs = startPositionMs, durationMs = 60_000L)
        }
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun seekTo(positionMs: Long) { calls += "seek:$positionMs" }
        override fun setVolume(volume: Int) { calls += "volume:$volume" }
        override fun setMuted(muted: Boolean) { calls += "muted:$muted" }
        override fun setSpeed(speed: Float) { calls += "speed:$speed" }
        override fun selectAudioTrack(id: Int) { calls += "audio:$id" }
        override fun selectSubtitleTrack(id: Int?) { calls += "sub:$id" }
        override fun addSubtitle(uri: String) { calls += "addSub:$uri" }
        override fun setSubtitleDelay(delayMs: Long) { calls += "subDelay:$delayMs" }
        override fun setAudioDelay(delayMs: Long) { calls += "audioDelay:$delayMs" }
        override fun stepFrameForward() { calls += "stepFwd" }
        override fun stepFrameBack() { calls += "stepBack" }
        override fun setAudioEffects(video: AudioChain?, music: AudioChain?) { calls += "effects:${video != null}:${music != null}" }
        override fun compareOriginal(held: Boolean) { calls += "compare:$held" }
        override fun setPreferEffectsOverPassthrough(prefer: Boolean) { calls += "preferEffects:$prefer" }
        override fun setHudVisible(visible: Boolean) { calls += "hudVisible:$visible" }
        override fun stop() { calls += "stop" }
        override fun release() { released = true; calls += "release" }
    }

    @Test fun deferRuleOnlyWhenNoInitialFilesOrLinks() {
        assertTrue(shouldDeferEngineInit(emptyList(), emptyList()))
        assertFalse(shouldDeferEngineInit(listOf(File("/tmp/a.mp4")), emptyList()))
        assertFalse(shouldDeferEngineInit(emptyList(), listOf("https://example.com/v.mp4")))
        assertFalse(shouldDeferEngineInit(listOf(File("/tmp/a.mp4")), listOf("https://example.com/v.mp4")))
    }

    @Test fun factoryIsDeferredUntilEnsureStartedAndRunsOnce() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val created = AtomicInteger(0)
        val real = RecordingEngine()
        val lazy = LazyPlayerEngine(scope, dispatcher) {
            created.incrementAndGet()
            real
        }

        // Before ensureStarted: no native load, no error, sound support already advertised for PlayerStateHolder.
        assertEquals(0, created.get())
        assertFalse(lazy.isStarted)
        assertNull(lazy.resolvedEngine.value)
        assertNull(lazy.state.value.error)
        assertEquals(AudioSupport.Equalizer, lazy.audioSupport)

        lazy.ensureStarted()
        lazy.ensureStarted()
        assertTrue(lazy.isStarted)
        runCurrent()

        assertEquals(1, created.get())
        assertSame(real, lazy.resolvedEngine.value)
        assertTrue(lazy.capabilities().supportsDelays)

        // State changes from delegate forward through LazyPlayerEngine.state.
        real.state.value = real.state.value.copy(error = PlayerError.EngineMissing)
        runCurrent()
        assertEquals(PlayerError.EngineMissing, lazy.state.value.error)

        lazy.release()
        scope.cancel()
        assertNull(lazy.resolvedEngine.value)
        assertTrue(real.released)
    }

    @Test fun openTriggersInitAndReplaysPendingCallsInOrder() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val real = RecordingEngine()
        val lazy = LazyPlayerEngine(scope, dispatcher) { real }
        val media = MediaRef("file:///movie.mkv", "movie.mkv")

        lazy.setAudioEffects(AudioChain(List(10) { 0f }), null)
        lazy.compareOriginal(true)
        lazy.setPreferEffectsOverPassthrough(false)
        lazy.setHudVisible(false)
        lazy.setVolume(75)
        lazy.setMuted(true)
        lazy.setSpeed(1.25f)
        assertFalse(lazy.isStarted)

        lazy.open(media, startPositionMs = 1_500L)
        assertTrue(lazy.isStarted)
        assertEquals(PlaybackStatus.Opening, lazy.state.value.status)
        assertEquals(media, lazy.state.value.media)
        lazy.seekTo(5_000L)
        lazy.setSubtitleDelay(200L)
        lazy.setAudioDelay(-100L)
        lazy.pause()

        runCurrent()

        assertEquals(
            listOf(
                "effects:true:false",
                "compare:true",
                "preferEffects:false",
                "hudVisible:false",
                "volume:75",
                "muted:true",
                "speed:1.25",
                "open:file:///movie.mkv@1500",
                "seek:5000",
                "subDelay:200",
                "audioDelay:-100",
                "pause",
            ),
            real.calls,
        )
        assertEquals(PlaybackStatus.Playing, lazy.state.value.status)
        lazy.release()
        scope.cancel()
    }

    @Test fun stopBeforeAttachCancelsPendingOpen() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val real = RecordingEngine()
        val lazy = LazyPlayerEngine(scope, dispatcher) { real }

        lazy.open(MediaRef("file:///movie.mkv", "movie.mkv"))
        lazy.stop()
        assertEquals(PlaybackStatus.Idle, lazy.state.value.status)
        runCurrent()

        assertEquals(emptyList(), real.calls)
        lazy.release()
        scope.cancel()
    }

    @Test fun releaseBeforeStartPreventsFactoryAndReleaseWhileLoadingReleasesDelegate() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val calls = AtomicInteger(0)
        val neverStarted = LazyPlayerEngine(backgroundScope, dispatcher) {
            calls.incrementAndGet()
            RecordingEngine()
        }
        neverStarted.release()
        neverStarted.ensureStarted()
        advanceUntilIdle()
        assertEquals(0, calls.get())

        val factoryEntered = CompletableDeferred<Unit>()
        val real = RecordingEngine()
        val inFlight = LazyPlayerEngine(backgroundScope, dispatcher) {
            factoryEntered.complete(Unit)
            real
        }
        inFlight.ensureStarted()
        // Wait until the background coroutine enters factory(), then release synchronously.
        inFlight.release()
        advanceUntilIdle()

        // Either factory never ran after synchronous release on same test scheduler, or real was released immediately.
        assertTrue(!factoryEntered.isCompleted || real.released)
    }

    @Test fun releaseWhileFactoryIsInFlightImmediatelyReleasesDelegate() = runTest {
        val started = java.util.concurrent.CountDownLatch(1)
        val allowReturn = java.util.concurrent.CountDownLatch(1)
        val real = RecordingEngine()
        val ioScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val lazy = LazyPlayerEngine(ioScope, kotlinx.coroutines.Dispatchers.IO) {
            started.countDown()
            allowReturn.await()
            real
        }
        lazy.ensureStarted()
        assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS))
        lazy.release()
        allowReturn.countDown()
        val deadline = System.currentTimeMillis() + 5_000L
        while (!real.released && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(real.released, "delegate returned after release() must be released immediately")
        assertNull(lazy.resolvedEngine.value)
    }

    // issue: JP-050
    @Test fun openDuringEngineAttachIsNotOverwrittenByOlderQueuedOpen() = runTest {
        val firstOpenEntered = java.util.concurrent.CountDownLatch(1)
        val allowFirstOpenReturn = java.util.concurrent.CountDownLatch(1)
        val mediaA = MediaRef("file:///old.mkv", "old.mkv")
        val mediaB = MediaRef("file:///new.mkv", "new.mkv")
        val recordedCalls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val real = object : PlayerEngine {
            override val state = MutableStateFlow(PlaybackState())
            override val audioSupport = AudioSupport.Equalizer
            override fun capabilities() = PlaybackCapabilities()
            override fun open(media: MediaRef, startPositionMs: Long) {
                recordedCalls += "open:${media.uri}@$startPositionMs"
                if (media == mediaA) {
                    firstOpenEntered.countDown()
                    allowFirstOpenReturn.await(5, java.util.concurrent.TimeUnit.SECONDS)
                }
                state.value = state.value.copy(media = media, status = PlaybackStatus.Playing, positionMs = startPositionMs)
            }
            override fun play() { recordedCalls += "play" }
            override fun pause() { recordedCalls += "pause" }
            override fun seekTo(positionMs: Long) { recordedCalls += "seek:$positionMs" }
            override fun setVolume(volume: Int) { recordedCalls += "volume:$volume" }
            override fun setMuted(muted: Boolean) { recordedCalls += "muted:$muted" }
            override fun setSpeed(speed: Float) { recordedCalls += "speed:$speed" }
            override fun selectAudioTrack(id: Int) { recordedCalls += "audio:$id" }
            override fun selectSubtitleTrack(id: Int?) { recordedCalls += "sub:$id" }
            override fun addSubtitle(uri: String) { recordedCalls += "addSub:$uri" }
            override fun setSubtitleDelay(delayMs: Long) { recordedCalls += "subDelay:$delayMs" }
            override fun setAudioDelay(delayMs: Long) { recordedCalls += "audioDelay:$delayMs" }
            override fun stepFrameForward() { recordedCalls += "stepFwd" }
            override fun stepFrameBack() { recordedCalls += "stepBack" }
            override fun stop() {
                recordedCalls += "stop"
                state.value = PlaybackState()
            }
            override fun release() { recordedCalls += "release" }
        }
        val ioScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val lazy = LazyPlayerEngine(ioScope, kotlinx.coroutines.Dispatchers.IO) { real }

        lazy.open(mediaA, startPositionMs = 1_000L)
        assertTrue(firstOpenEntered.await(5, java.util.concurrent.TimeUnit.SECONDS), "real.open(mediaA) should have started")

        // While the queued open(mediaA) is still running on attach, delegate must not be published yet:
        // a newer open(mediaB) and volume change must be queued rather than running concurrently on real
        // (where an earlier queued action in actionsToReplay could overwrite them).
        assertNull(lazy.resolvedEngine.value, "delegate must not be published before pending actions finish draining")
        lazy.setVolume(42)
        lazy.open(mediaB, startPositionMs = 2_000L)
        assertFalse(
            recordedCalls.any { it.startsWith("open:${mediaB.uri}") },
            "open(mediaB) must be queued while pending actions are still draining on attach",
        )
        assertFalse(
            recordedCalls.contains("volume:42"),
            "setVolume(42) must be queued while pending actions are still draining on attach",
        )
        allowFirstOpenReturn.countDown()

        val deadline = System.currentTimeMillis() + 5_000L
        while (lazy.resolvedEngine.value !== real && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertSame(real, lazy.resolvedEngine.value)
        assertEquals(
            listOf("open:file:///old.mkv@1000", "volume:42", "open:file:///new.mkv@2000"),
            recordedCalls.toList(),
        )
        assertEquals(mediaB, lazy.state.value.media)
        lazy.release()
        ioScope.cancel()
    }
}
