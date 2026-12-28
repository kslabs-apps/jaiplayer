package com.ks.jaiplayer.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.JaiTheme
import com.ks.jaiplayer.ui.KeepOnTopControl
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.Player
import com.ks.jaiplayer.ui.ProvideLanguage
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.Frame
import java.awt.GraphicsEnvironment
import org.junit.Assume.assumeFalse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopKeepOnTopTest {
    private class StubHost(override val keepOnTop: KeepOnTopControl?) : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    @Test fun viewMenuAndPlayerToggleKeepOnTopOnlyWhenSupported() {
        assumeFalse("requires a display for java.awt.Frame", GraphicsEnvironment.isHeadless())
        runComposeUiTest {
        val flag = mutableStateOf(false)
        val control = object : KeepOnTopControl {
            override val isOn: Boolean get() = flag.value
            override fun toggle() { flag.value = !flag.value }
        }
        val engine = FakeEngine(
            PlaybackState(
                status = PlaybackStatus.Paused,
                media = MediaRef("file:///demo.mp4", "demo.mp4"),
                durationMs = 10_000L,
                hasVideo = true,
            ),
        )
        val app = JaiPlayerState(engine, StubHost(control), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        val config = DesktopConfig(vlcLocations = emptyList(), systemLanguages = listOf("en"), ownMenuBar = true)
        val dummyWindow = Frame()
        var lastMenus: List<TopMenu> = emptyList()

        setContent {
            JaiTheme(FormFactor.Desktop, dark = true, systemColors = null) {
                MaterialTheme {
                    ProvideLanguage(app.language) {
                        DesktopOwnMenuBar(app, config, darkScreen = true, quit = {}, window = dummyWindow) { lastMenus = it }
                        Player(app)
                    }
                }
            }
        }
        waitForIdle()

        val viewMenu = lastMenus.first { it.label == "View" }
        val keepItem = viewMenu.items.filterIsInstance<MenuItemNode>().first { it.label == "Keep window on top" }
        assertEquals(false, keepItem.checked)
        keepItem.onClick()
        waitForIdle()
        assertTrue(flag.value)
        val keepItemAfter = lastMenus.first { it.label == "View" }.items.filterIsInstance<MenuItemNode>().first { it.label == "Keep window on top" }
        assertEquals(true, keepItemAfter.checked)

        onNodeWithContentDescription("More").performClick()
        waitForIdle()
        onNodeWithText("Keep window on top · On").performClick()
        waitForIdle()
        assertFalse(flag.value)
        }
    }

    @Test fun omittedWhenKeepOnTopIsNull() {
        assumeFalse("requires a display for java.awt.Frame", GraphicsEnvironment.isHeadless())
        runComposeUiTest {
        val engine = FakeEngine(
            PlaybackState(
                status = PlaybackStatus.Paused,
                media = MediaRef("file:///demo.mp4", "demo.mp4"),
                durationMs = 10_000L,
                hasVideo = true,
            ),
        )
        val app = JaiPlayerState(engine, StubHost(null), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        val config = DesktopConfig(vlcLocations = emptyList(), systemLanguages = listOf("en"), ownMenuBar = true)
        val dummyWindow = Frame()
        var lastMenus: List<TopMenu> = emptyList()

        setContent {
            JaiTheme(FormFactor.Desktop, dark = true, systemColors = null) {
                MaterialTheme {
                    ProvideLanguage(app.language) {
                        DesktopOwnMenuBar(app, config, darkScreen = true, quit = {}, window = dummyWindow) { lastMenus = it }
                        Player(app)
                    }
                }
            }
        }
        waitForIdle()
        val viewMenu = lastMenus.first { it.label == "View" }
        assertTrue(viewMenu.items.filterIsInstance<MenuItemNode>().none { it.label == "Keep window on top" })
        onNodeWithContentDescription("More").performClick()
        waitForIdle()
        assertEquals(0, onAllNodesWithText("Keep window on top", substring = true).fetchSemanticsNodes().size)
        }
    }
}
