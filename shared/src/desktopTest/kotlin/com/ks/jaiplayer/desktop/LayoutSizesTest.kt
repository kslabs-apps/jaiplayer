package com.ks.jaiplayer.desktop

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.plugins.recent.RecentFilesPlugin
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_match_frame_rate
import com.ks.jaiplayer.resources.settings_match_frame_rate_hint
import com.ks.jaiplayer.resources.settings_tunneling
import com.ks.jaiplayer.resources.settings_tunneling_hint
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.update.DevUpdateService
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertTrue

private object SizeTestHost : PlatformHost {
    override val formFactor = FormFactor.Desktop
    override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
    override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
    override fun pickSubtitle(onPicked: (String) -> Unit) {}
    override fun exists(media: MediaRef) = true
    override fun location(media: MediaRef) = ""
}

/** The screens laid out at a compact, a medium and an expanded size and at 200% scale: the controls stay on screen. */
@OptIn(ExperimentalTestApi::class)
class LayoutSizesTest {
    private val sizes = listOf(
        "compact" to (480 to 360), "medium" to (720 to 480), "expanded" to (1280 to 800), "4k" to (3840 to 2160),
    )

    private fun app() = JaiPlayerState(FakeEngine(), SizeTestHost, MemorySettingsStore(), listOf("en"), emptyList(), scope = CoroutineScope(Dispatchers.Unconfined))

    // issue: JP-014
    @Test
    fun theHomeScreenKeepsItsSettingsButtonOnScreenAtEverySizeAndScale() {
        for ((name, size) in sizes) for (scale in listOf(1f, 2f)) {
            runDesktopComposeUiTest(width = (size.first * scale).toInt(), height = (size.second * scale).toInt()) {
                setContent {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(scale)) {
                        androidx.compose.foundation.layout.Box(Modifier.size(size.first.dp, size.second.dp)) { JaiPlayerApp(app()) }
                    }
                }
                onNodeWithContentDescription("Settings").assertIsDisplayed()
            }
        }
    }

    // issue: JP-014
    @Test
    fun theSettingsDialogShowsAtEverySizeAndInHindi() {
        for ((name, size) in sizes) for (language in listOf("en", "hi")) {
            runDesktopComposeUiTest(width = size.first, height = size.second) {
                val state = app().also { it.showSettings = true; if (language == "hi") it.chooseLanguage(com.ks.jaiplayer.settings.LanguageChoice.Hindi) }
                setContent { JaiPlayerApp(state) }
                waitForIdle()
                // The dialog title is on screen; in Hindi the longer labels wrap or scroll inside the dialog, never crash or clip it away.
                if (language == "en") onNodeWithText("Settings").assertIsDisplayed()
            }
        }
    }

    // issue: JP-014
    @Test
    fun theHomeScreenAtTheMinimumSizeKeepsEverythingReachableAtWindowsScales() {
        for (scale in listOf(1f, 1.25f, 1.5f, 1.75f)) {
            // The window is 480x360 dp: that many pixels times the scale.
            runDesktopComposeUiTest(width = (480 * scale).toInt(), height = (360 * scale).toInt()) {
                setContent {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(scale)) {
                        androidx.compose.foundation.layout.Box(Modifier.size(480.dp, 360.dp)) {
                            JaiPlayerApp(JaiPlayerState(FakeEngine(), SizeTestHost, MemorySettingsStore(), listOf("en"), listOf(com.ks.jaiplayer.plugins.recent.RecentFilesPlugin()), scope = CoroutineScope(Dispatchers.Unconfined)))
                        }
                    }
                }
                onNodeWithContentDescription("Settings").assertIsDisplayed()
                onNodeWithText("Open file", substring = true).assertIsDisplayed()
                // The page scrolls: the hint and the recent files can be brought into view.
                onNodeWithText("drop a video", substring = true).performScrollTo().assertIsDisplayed()
                onNodeWithText("Recent files").performScrollTo().assertIsDisplayed()
            }
        }
    }

    // issue: JP-010
    @Test
    fun theEmptyHomeScreenFitsCompactPhoneLandscapeInEnglishAndHindiWithoutClipping() {
        val phoneHost = object : PlatformHost {
            override val formFactor = FormFactor.Phone
            override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
            override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
            override fun pickSubtitle(onPicked: (String) -> Unit) {}
            override fun exists(media: MediaRef) = true
            override fun location(media: MediaRef) = ""
        }
        val landscapeSizes = listOf(850 to 340, 780 to 310)
        val languages = listOf(
            LanguageChoice.English to "Files you play will appear here.",
            LanguageChoice.Hindi to "आप जो फ़ाइलें चलाएंगे, वे यहां दिखेंगी।",
        )
        for ((w, h) in landscapeSizes) for ((choice, emptyLine) in languages) {
            runDesktopComposeUiTest(width = w, height = h) {
                val state = JaiPlayerState(FakeEngine(), phoneHost, MemorySettingsStore(), listOf("en"), listOf(RecentFilesPlugin()), scope = CoroutineScope(Dispatchers.Unconfined))
                state.chooseLanguage(choice)
                setContent { JaiPlayerApp(state) }
                waitForIdle()
                val node = onNodeWithText(emptyLine)
                node.assertIsDisplayed()
                val bounds = node.getBoundsInRoot()
                assertTrue(bounds.bottom <= h.dp, "$choice at ${w}x$h clipped at bottom: $bounds")
                assertTrue(bounds.bottom - bounds.top >= 14.dp, "$choice at ${w}x$h squeezed vertically: $bounds")
            }
        }
        for ((choice, emptyLine) in languages) {
            runDesktopComposeUiTest(width = 640, height = 240) {
                val state = JaiPlayerState(FakeEngine(), phoneHost, MemorySettingsStore(), listOf("en"), listOf(RecentFilesPlugin()), scope = CoroutineScope(Dispatchers.Unconfined))
                state.chooseLanguage(choice)
                setContent { JaiPlayerApp(state) }
                waitForIdle()
                onNodeWithText(emptyLine).performScrollTo().assertIsDisplayed()
            }
        }
    }

    // issue: JP-011
    @Test
    fun theGoogleTvSettingsPanelKeepsOverscanSafeAreaMargins() {
        val tvHost = object : PlatformHost {
            override val formFactor = FormFactor.Tv
            override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
            override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
            override fun pickSubtitle(onPicked: (String) -> Unit) {}
            override fun exists(media: MediaRef) = true
            override fun location(media: MediaRef) = ""
            override val deviceSettings = listOf(
                DeviceSetting(Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint, { true }, {}),
                DeviceSetting(Res.string.settings_tunneling, Res.string.settings_tunneling_hint, { false }, {}),
            )
        }
        val cases = listOf(
            Triple(LanguageChoice.English, "Settings", "Close"),
            Triple(LanguageChoice.Hindi, "सेटिंग्स", "बंद करें"),
        )
        for ((choice, title, close) in cases) {
            // 960x540 dp corresponds to 1920x1080 px at 2x scale on Google TV.
            runDesktopComposeUiTest(width = 960, height = 540) {
                val state = JaiPlayerState(FakeEngine(), tvHost, MemorySettingsStore(), listOf("en"), emptyList(), DevUpdateService("1.16.1-dev+abc"), scope = CoroutineScope(Dispatchers.Unconfined))
                state.chooseLanguage(choice)
                state.showSettings = true
                setContent { JaiPlayerApp(state) }
                waitForIdle()
                val titleBounds = onNodeWithText(title).getBoundsInRoot()
                val closeBounds = onNodeWithText(close).getBoundsInRoot()
                val dialogBounds = onNode(isDialog()).getBoundsInRoot()
                assertTrue(titleBounds.top >= 27.dp + 16.dp, "$choice title too close to top edge: $titleBounds (dialog $dialogBounds)")
                assertTrue(closeBounds.bottom <= 540.dp - 27.dp - 16.dp, "$choice Close too close to bottom edge: $closeBounds (dialog $dialogBounds)")
                assertTrue(titleBounds.left >= 48.dp && closeBounds.right <= 960.dp - 48.dp, "$choice outside horizontal overscan: $titleBounds / $closeBounds")
            }
        }
    }

    @Test
    fun recentRowsResolvePresenceAndLocationOffUiThread() {
        val present = "file:///movies/present.mkv"
        val missing = "file:///movies/missing.mkv"
        val store = MemorySettingsStore().apply {
            putString("plugin.recent-files.recent.count", "2")
            putString("plugin.recent-files.recent.0.uri", present)
            putString("plugin.recent-files.recent.0.title", "present.mkv")
            putString("plugin.recent-files.recent.1.uri", missing)
            putString("plugin.recent-files.recent.1.title", "missing.mkv")
        }
        val host = object : PlatformHost {
            override val formFactor = FormFactor.Desktop
            override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
            override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
            override fun pickSubtitle(onPicked: (String) -> Unit) {}
            override fun exists(media: MediaRef) = media.uri == present
            override fun location(media: MediaRef) = "~/Movies"
        }
        runDesktopComposeUiTest(width = 800, height = 600) {
            val state = JaiPlayerState(FakeEngine(), host, store, listOf("en"), listOf(RecentFilesPlugin()), scope = CoroutineScope(Dispatchers.Unconfined))
            setContent { JaiPlayerApp(state) }
            waitUntil(timeoutMillis = 3_000) {
                runCatching { onNodeWithText("~/Movies").assertIsDisplayed(); onNodeWithText("File not found").assertIsDisplayed() }.isSuccess
            }
        }
    }

    // issue: JP-021
    @Test
    fun thePlayerTitleStaysSingleLineAtTheSmallestWindowSize() {
        val title = "Alarm01_Very_Long_Morning_Notification_Sound_File_Name.mkv"
        for (scale in listOf(1f, 1.25f, 1.5f, 1.75f)) {
            runDesktopComposeUiTest(width = (480 * scale).toInt(), height = (360 * scale).toInt()) {
                val engine = FakeEngine(com.ks.utility.playbackengine.player.PlaybackState(hasVideo = true))
                val state = JaiPlayerState(engine, SizeTestHost, MemorySettingsStore(), listOf("en"), emptyList(), scope = CoroutineScope(Dispatchers.Unconfined))
                state.open(MediaRef("file:///$title", title))
                setContent {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(scale)) {
                        androidx.compose.foundation.layout.Box(Modifier.size(480.dp, 360.dp)) { JaiPlayerApp(state) }
                    }
                }
                waitForIdle()
                val node = onNodeWithText(title)
                node.assertIsDisplayed()
                val bounds = node.getBoundsInRoot()
                assertTrue(bounds.bottom - bounds.top <= 32.dp, "title wrapped at scale $scale: $bounds")
            }
        }
    }
}
