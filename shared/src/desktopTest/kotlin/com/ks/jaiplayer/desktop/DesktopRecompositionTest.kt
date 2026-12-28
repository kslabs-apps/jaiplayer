package com.ks.jaiplayer.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.HomeScreen
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.JaiTheme
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.ProvideLanguage
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.awt.Frame
import java.awt.GraphicsEnvironment
import org.junit.Assume.assumeFalse
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec 17 B point 7 (JaiPlayer desktop scope): playback position ticks (4-5x/s) must never rebuild
 * desktop menus, sibling window content, or the home screen; real menu/home changes still update.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopRecompositionTest {
    private class StubHost : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    @Test fun menuPlaybackFlowDropsPositionTicksAndEmitsRealChanges() = runBlocking {
        val base = PlaybackState(
            status = PlaybackStatus.Playing,
            media = MediaRef("file:///synth.mp3", "synth.mp3"),
            durationMs = 30_000L,
            positionMs = 0L,
            speed = 1f,
        )
        val source = MutableStateFlow(base)
        val seen = mutableListOf<PlaybackState>()
        val job = launch(Dispatchers.Unconfined) {
            menuPlaybackFlow(source).take(3).toList(seen)
        }
        repeat(25) { i -> source.value = source.value.copy(positionMs = (i + 1) * 200L) }
        source.value = source.value.copy(status = PlaybackStatus.Paused)
        source.value = source.value.copy(speed = 1.5f)
        job.join()

        assertEquals(3, seen.size, "only initial + pause + speed should emit, never position ticks")
        assertEquals(PlaybackStatus.Playing, seen[0].status)
        assertEquals(PlaybackStatus.Paused, seen[1].status)
        assertEquals(1.5f, seen[2].speed)
    }

    @Test fun positionTicksDoNotRebuildMenusSiblingContentOrHomeScreen() {
        assumeFalse("requires a display for java.awt.Frame", GraphicsEnvironment.isHeadless())
        runComposeUiTest {
        val engine = FakeEngine(
            PlaybackState(
                status = PlaybackStatus.Playing,
                media = MediaRef("file:///synth-30s.mp3", "synth-30s.mp3"),
                durationMs = 30_000L,
                positionMs = 0L,
                hasVideo = false,
            ),
        )
        val app = JaiPlayerState(engine, StubHost(), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        val config = DesktopConfig(vlcLocations = emptyList(), systemLanguages = listOf("en"), ownMenuBar = true)
        val dummyWindow = Frame()

        var menuBuilds = 0
        var siblingBuilds = 0
        var homeSectionBuilds = 0
        var lastMenus: List<TopMenu> = emptyList()
        app.plugins.homeSections += { SideEffect { homeSectionBuilds++ } }

        setContent {
            JaiTheme(FormFactor.Desktop, dark = true, systemColors = null) {
                MaterialTheme {
                    ProvideLanguage(app.language) {
                        Column {
                            DesktopOwnMenuBar(app, config, darkScreen = true, quit = {}, window = dummyWindow) {
                                menuBuilds++
                                lastMenus = it
                            }
                            SideEffect { siblingBuilds++ }
                            HomeScreen(app)
                        }
                    }
                }
            }
        }
        waitForIdle()
        val initialPlayLabel = lastMenus[1].items.filterIsInstance<MenuItemNode>().first().label
        assertEquals("Pause", initialPlayLabel)
        menuBuilds = 0
        siblingBuilds = 0
        homeSectionBuilds = 0

        // 25 ticks x 200 ms = 5 seconds of playing audio
        repeat(25) { i ->
            engine.state.value = engine.state.value.copy(positionMs = (i + 1) * 200L)
            waitForIdle()
        }

        println("AFTER_POINT7_MENU_REBUILDS=$menuBuilds")
        println("AFTER_POINT7_SIBLING_REBUILDS=$siblingBuilds")
        println("AFTER_POINT7_HOME_REBUILDS=$homeSectionBuilds")
        assertEquals(0, menuBuilds, "menus must not rebuild on position ticks")
        assertEquals(0, siblingBuilds, "sibling window content must not rebuild on position ticks")
        assertEquals(0, homeSectionBuilds, "home screen must not rebuild on position ticks")

        // Real changes still update only the menu bar (not the sibling content or home screen).
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Paused)
        waitForIdle()
        assertEquals(1, menuBuilds, "pause must rebuild menus once")
        assertEquals("Play", lastMenus[1].items.filterIsInstance<MenuItemNode>().first().label)
        assertEquals(0, siblingBuilds, "pause must not rebuild sibling window content")
        assertEquals(0, homeSectionBuilds, "pause must not rebuild home screen")

        // Missing-engine error still updates the home screen card.
        onNodeWithText("The video player is missing").assertDoesNotExist()
        engine.state.value = engine.state.value.copy(error = PlayerError.EngineMissing)
        waitForIdle()
        onNodeWithText("The video player is missing").assertIsDisplayed()
        }
    }
}
