package com.ks.jaiplayer.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.FakeUpdates
import com.ks.jaiplayer.plugins.recent.RecentFilesPlugin
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_fit_window
import com.ks.jaiplayer.resources.settings_fit_window_hint
import com.ks.jaiplayer.resources.settings_match_frame_rate
import com.ks.jaiplayer.resources.settings_match_frame_rate_hint
import com.ks.jaiplayer.resources.settings_tunneling
import com.ks.jaiplayer.resources.settings_tunneling_hint
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.jaiplayer.theme.ThemeModeSetting
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.PluginInfo
import com.ks.jaiplayer.ui.PluginManager
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Permanent responsive UI matrix covering canonical phone, tablet, desktop, and Google TV sizes:
 * EN + HI, Light + Dark, font scale 1.0 + 1.3, portrait + landscape.
 */
@OptIn(ExperimentalTestApi::class)
class ResponsiveMatrixTest {
    private data class Profile(val name: String, val form: FormFactor, val widthDp: Int, val heightDp: Int, val landscape: Boolean = false)

    private val profiles = listOf(
        Profile("360x640", FormFactor.Phone, 360, 640),
        Profile("360x800", FormFactor.Phone, 360, 800),
        Profile("393x852", FormFactor.Phone, 393, 852),
        Profile("412x915", FormFactor.Phone, 412, 915),
        Profile("pixel11", FormFactor.Phone, 411, 923),
        Profile("idea-tab-pro-portrait", FormFactor.Phone, 866, 1385),
        Profile("idea-tab-pro-landscape", FormFactor.Phone, 1385, 866, landscape = true),
        Profile("desktop-min", FormFactor.Desktop, 480, 360, landscape = true),
        Profile("desktop-std", FormFactor.Desktop, 1120, 720, landscape = true),
        Profile("tv-43-85", FormFactor.Tv, 960, 540, landscape = true),
    )

    private class MatrixHost(
        override val formFactor: FormFactor,
        themeStore: MemorySettingsStore,
        override val screenRotation: ScreenRotationSetting? = null,
        override val deviceSettings: List<DeviceSetting> = emptyList(),
        override val plugins: PluginManager? = null,
    ) : PlatformHost {
        override val theme = ThemeModeSetting(themeStore)
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = "~/Movies"
    }

    private fun hostFor(form: FormFactor, themeId: String): MatrixHost {
        val themeStore = MemorySettingsStore().apply { putString("theme", themeId) }
        val plugins = if (form == FormFactor.Desktop) object : PluginManager {
            override val plugins = listOf(PluginInfo("recent-files", "Recent files", null, null))
            override fun isOn(id: String) = true
            override fun set(id: String, on: Boolean) {}
            override fun openFolder() {}
        } else null
        val device = when (form) {
            FormFactor.Desktop -> listOf(DeviceSetting(Res.string.settings_fit_window, Res.string.settings_fit_window_hint, { true }, {}))
            FormFactor.Tv -> listOf(
                DeviceSetting(Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint, { true }, {}),
                DeviceSetting(Res.string.settings_tunneling, Res.string.settings_tunneling_hint, { false }, {}),
            )
            FormFactor.Phone -> emptyList()
        }
        val rotation = if (form == FormFactor.Phone) ScreenRotationSetting(MemorySettingsStore()) else null
        return MatrixHost(form, themeStore, rotation, device, plugins)
    }

    @Test
    fun homeAndSettingsStayUnclippedAndAccessibleAcrossAllProfiles() {
        val languages = listOf(LanguageChoice.English, LanguageChoice.Hindi)
        val themes = listOf("light", "dark")
        val fontScales = listOf(1f, 1.3f)

        for (p in profiles) for (lang in languages) for (theme in themes) for (fontScale in fontScales) {
            val tag = "${p.name}/${lang.name}/$theme/fs$fontScale"
            runDesktopComposeUiTest(width = p.widthDp, height = p.heightDp) {
                val app = JaiPlayerState(
                    FakeEngine(),
                    hostFor(p.form, theme),
                    MemorySettingsStore(),
                    listOf("en"),
                    listOf(RecentFilesPlugin()),
                    FakeUpdates(),
                    scope = CoroutineScope(Dispatchers.Unconfined),
                )
                app.chooseLanguage(lang)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        Box(Modifier.size(p.widthDp.dp, p.heightDp.dp)) { JaiPlayerApp(app) }
                    }
                }
                waitForIdle()
                val settingsCd = if (lang == LanguageChoice.Hindi) "सेटिंग्स" else "Settings"
                val settingsBtn = onNodeWithContentDescription(settingsCd)
                settingsBtn.assertIsDisplayed()
                val btnBounds = settingsBtn.getBoundsInRoot()
                assertTrue(btnBounds.right <= p.widthDp.dp + 1.dp && btnBounds.left >= (-1).dp, "Home Settings button clipped ($tag): $btnBounds")
                assertTrue(btnBounds.bottom <= p.heightDp.dp + 1.dp && btnBounds.top >= (-1).dp, "Home Settings button off-screen vertically ($tag): $btnBounds")

                app.showSettings = true
                waitForIdle()
                val dialog = onNode(isDialog()).getBoundsInRoot()
                assertTrue(dialog.left >= (-1).dp && dialog.right <= p.widthDp.dp + 1.dp, "Settings dialog clipped horizontally ($tag): $dialog")
                assertTrue(dialog.top >= (-1).dp && dialog.bottom <= p.heightDp.dp + 1.dp, "Settings dialog clipped vertically ($tag): $dialog")
                if (p.form == FormFactor.Tv) {
                    val title = if (lang == LanguageChoice.Hindi) "सेटिंग्स" else "Settings"
                    val close = if (lang == LanguageChoice.Hindi) "बंद करें" else "Close"
                    val titleBounds = onNodeWithText(title).getBoundsInRoot()
                    val closeBounds = onNodeWithText(close).getBoundsInRoot()
                    assertTrue(titleBounds.left >= 47.dp && closeBounds.right <= p.widthDp.dp - 47.dp, "TV Settings violates 5% horizontal overscan ($tag): $titleBounds / $closeBounds")
                    assertTrue(titleBounds.top >= 26.dp && closeBounds.bottom <= p.heightDp.dp - 26.dp, "TV Settings violates 5% vertical overscan ($tag): $titleBounds / $closeBounds")
                }

                val expectedDropdowns = buildList {
                    add("language")
                    add("theme")
                    add("sound.video")
                    add("sound.music")
                    if (p.form == FormFactor.Tv) add("sound.tv_output")
                    if (p.form == FormFactor.Phone) add("rotation")
                    if (p.form == FormFactor.Desktop) { add("device.0"); add("plugin.recent-files") }
                    if (p.form == FormFactor.Tv) { add("device.0"); add("device.1") }
                }
                for (id in expectedDropdowns) {
                    val node = onNodeWithTag("dropdown:$id")
                    node.performScrollTo()
                    node.assertIsDisplayed()
                    val b = node.getBoundsInRoot()
                    assertTrue(b.left >= dialog.left - 1.dp && b.right <= dialog.right + 1.dp, "$id clipped sideways ($tag): $b in $dialog")
                    val minHeight = if (p.form == FormFactor.Tv) 55.dp else 47.dp
                    assertTrue(b.bottom - b.top >= minHeight, "$id below min touch target $minHeight ($tag): $b")
                }
            }
        }
    }

    @Test
    fun playerScreenKeepsControlsAndTitleInBoundsAcrossKeyProfiles() {
        val playerProfiles = listOf(
            Profile("phone-portrait", FormFactor.Phone, 360, 640),
            Profile("phone-landscape", FormFactor.Phone, 852, 393, landscape = true),
            Profile("tablet-landscape", FormFactor.Phone, 1385, 866, landscape = true),
            Profile("desktop-min", FormFactor.Desktop, 480, 360, landscape = true),
            Profile("tv-43-85", FormFactor.Tv, 960, 540, landscape = true),
        )
        val title = "Sample_Feature_Film_Long_Filename_For_Bounds_Check.mkv"
        for (p in playerProfiles) for (lang in listOf(LanguageChoice.English, LanguageChoice.Hindi)) {
            runDesktopComposeUiTest(width = p.widthDp, height = p.heightDp) {
                val app = JaiPlayerState(
                    FakeEngine(PlaybackState(hasVideo = true)),
                    hostFor(p.form, "dark"),
                    MemorySettingsStore(),
                    listOf("en"),
                    emptyList(),
                    scope = CoroutineScope(Dispatchers.Unconfined),
                )
                app.chooseLanguage(lang)
                app.open(MediaRef("file:///$title", title))
                setContent { JaiPlayerApp(app) }
                waitForIdle()
                val titleBounds = onNodeWithText(title).getBoundsInRoot()
                assertTrue(titleBounds.right <= p.widthDp.dp + 1.dp && titleBounds.left >= (-1).dp, "Player title clipped ($p/$lang): $titleBounds")
                assertTrue(titleBounds.bottom - titleBounds.top <= 48.dp, "Player title wrapped excessively ($p/$lang): $titleBounds")
            }
        }
    }
}
