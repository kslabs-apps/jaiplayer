package com.ks.jaiplayer.plugins.pip

import com.ks.jaiplayer.FakeEngine
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.vlc.PictureInPicture.Command
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Picture-in-Picture window's buttons drive the player; skips stay inside the file. */
class PictureInPicturePluginTest {
    @Test
    fun buttonsPlayPauseAndSkipWithinTheFile() {
        val engine = FakeEngine(PlaybackState(positionMs = 10_000, durationMs = 60_000))
        PictureInPicturePlugin.handle(engine, Command.Pause)
        PictureInPicturePlugin.handle(engine, Command.Play)
        PictureInPicturePlugin.handle(engine, Command.SkipBy(15.0))
        PictureInPicturePlugin.handle(engine, Command.SkipBy(-60.0))
        engine.state.value = engine.state.value.copy(positionMs = 55_000)
        PictureInPicturePlugin.handle(engine, Command.SkipBy(15.0))
        assertEquals(listOf("pause", "play", "seek 25000", "seek 0", "seek 60000"), engine.calls)
    }

    @Test
    fun withoutDurationSkipsOnlyStopAtTheStart() {
        val engine = FakeEngine(PlaybackState(positionMs = 5_000, durationMs = 0))
        PictureInPicturePlugin.handle(engine, Command.SkipBy(-15.0))
        PictureInPicturePlugin.handle(engine, Command.SkipBy(30.0))
        assertEquals(listOf("seek 0", "seek 30000"), engine.calls)
    }
}
