package com.ks.jaiplayer.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.FakeUpdates
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_match_frame_rate
import com.ks.jaiplayer.resources.settings_match_frame_rate_hint
import com.ks.jaiplayer.resources.settings_tunneling
import com.ks.jaiplayer.resources.settings_tunneling_hint
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.jaiplayer.theme.ThemeModeSetting
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.ui.DropDownOption
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.LocalFormFactor
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.PluginInfo
import com.ks.jaiplayer.ui.PluginManager
import com.ks.jaiplayer.ui.STACK_BELOW
import com.ks.jaiplayer.ui.SettingDropDown
import com.ks.utility.appupdate.ui.UpdateTags
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakePlugins : PluginManager {
    val on = mutableMapOf("recent-files" to true)
    override val plugins = listOf(PluginInfo("recent-files", "Recent files", null, null))
    override fun isOn(id: String) = on[id] ?: false
    override fun set(id: String, on: Boolean) { this.on[id] = on }
    override fun openFolder() {}
}

private class SettingsHost(
    override val formFactor: FormFactor,
    val rotation: ScreenRotationSetting? = null,
    override val plugins: PluginManager? = null,
    override val deviceSettings: List<DeviceSetting> = emptyList(),
    override val theme: ThemeModeSetting = ThemeModeSetting(MemorySettingsStore()),
) : PlatformHost {
    override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
    override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
    override fun pickSubtitle(onPicked: (String) -> Unit) {}
    override fun exists(media: MediaRef) = true
    override fun location(media: MediaRef) = ""
    override val screenRotation get() = rotation
}

/**
 * The suite's "Settings choices" rule (KS-Suite specs/conventions.md, 2026-12-14): every setting
 * with a choice of values is a drop-down showing its current value; actions stay buttons.
 */
@OptIn(ExperimentalTestApi::class)
class SettingDropDownTest {
    private val colours = listOf("Red", "Green", "Blue")

    private fun options(values: List<String> = colours) = values.map { DropDownOption(it, it) }

    // ---- The component -------------------------------------------------------------------------

    @Test
    fun itShowsTheCurrentValueAndOpensToAListWithTheChosenValueChecked() = runDesktopComposeUiTest(width = 600, height = 400) {
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), "Green", {}) } }
        onNodeWithTag("dropdown:colour").assertTextContains("Green", substring = true)
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size, "closed list shows nothing")
        onNodeWithTag("dropdown:colour").performClick()
        waitForIdle()
        for (i in 0..2) onNodeWithTag("dropdown:colour:item:$i").assertIsDisplayed()
        onNodeWithTag("dropdown:colour:item:1").assertIsSelected()
        assertFalse(isSelected("dropdown:colour:item:0"))
        onNodeWithTag("dropdown:colour:item:1").assertTextContains("✓", substring = true)
        assertFalse(onNodeWithTag("dropdown:colour:item:0").fetchSemanticsNode().config.toString().contains("✓"), "only the chosen value is checked")
    }

    @Test
    fun pickingAValueAppliesAtOnceClosesTheListAndReturnsTheFocus() = runDesktopComposeUiTest(width = 600, height = 400) {
        var chosen by mutableStateOf("Green")
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), chosen, { chosen = it }) } }
        onNodeWithTag("dropdown:colour").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:2").performClick()
        waitForIdle()
        assertEquals("Blue", chosen)
        onNodeWithTag("dropdown:colour").assertTextContains("Blue", substring = true)
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size, "the list closed")
        onNodeWithTag("dropdown:colour").assertIsFocused()
    }

    @Test
    fun backClosesTheListWithoutAChangeAndTheFocusReturns() = runDesktopComposeUiTest(width = 600, height = 400) {
        var chosen by mutableStateOf("Green")
        var changes = 0
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), chosen, { chosen = it; changes++ }) } }
        onNodeWithTag("dropdown:colour").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:0").assertIsDisplayed()
        onNodeWithTag("dropdown:colour:item:1").assertIsFocused()
        // Escape is the desktop's Back; on Android the Back button reaches the same onDismissRequest.
        onNodeWithTag("dropdown:colour:item:1").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size, "the list closed")
        assertEquals("Green", chosen)
        assertEquals(0, changes)
        onNodeWithTag("dropdown:colour").assertIsFocused()
    }

    @Test
    fun pickingTheValueAlreadyChosenChangesNothing() = runDesktopComposeUiTest(width = 600, height = 400) {
        var changes = 0
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), "Green", { changes++ }) } }
        onNodeWithTag("dropdown:colour").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:1").performClick()
        waitForIdle()
        assertEquals(0, changes)
        onNodeWithTag("dropdown:colour").assertIsFocused()
    }

    @Test
    fun theRemoteOpensMovesPicksAndTheFocusComesBack() = runDesktopComposeUiTest(width = 800, height = 500) {
        var chosen by mutableStateOf("Red")
        setContent {
            MaterialTheme { CompositionLocalProvider(LocalFormFactor provides FormFactor.Tv) { SettingDropDown("colour", "Colour", options(), chosen, { chosen = it }) } }
        }
        onNodeWithTag("dropdown:colour").requestFocus()
        waitForIdle()
        onNodeWithTag("dropdown:colour").assertIsFocused()
        // OK opens; the remote starts on the chosen value.
        onNodeWithTag("dropdown:colour").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:0").assertIsDisplayed()
        onNodeWithTag("dropdown:colour:item:0").assertIsFocused()
        // Down, Down, OK picks the third value and closes.
        onNodeWithTag("dropdown:colour:item:0").performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:1").assertIsFocused()
        onNodeWithTag("dropdown:colour:item:1").performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:2").assertIsFocused()
        onNodeWithTag("dropdown:colour:item:2").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        assertEquals("Blue", chosen)
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size, "OK closed the list")
        onNodeWithTag("dropdown:colour").assertIsFocused()
        // Open again and Back: nothing changes and the focus is back on the drop-down.
        onNodeWithTag("dropdown:colour").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:2").assertIsFocused()
        onNodeWithTag("dropdown:colour:item:2").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals("Blue", chosen)
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size, "Back closed the list")
        onNodeWithTag("dropdown:colour").assertIsFocused()
    }

    @Test
    fun theKeyboardOpensWithSpaceAndEnterPicks() = runDesktopComposeUiTest(width = 600, height = 400) {
        var chosen by mutableStateOf("Red")
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), chosen, { chosen = it }) } }
        onNodeWithTag("dropdown:colour").requestFocus()
        onNodeWithTag("dropdown:colour").performKeyInput { pressKey(Key.Spacebar) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:0").assertIsDisplayed()
        onNodeWithTag("dropdown:colour:item:0").performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        onNodeWithTag("dropdown:colour:item:1").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals("Green", chosen)
    }

    @Test
    fun aLongListScrollsInsideTheDropDown() = runDesktopComposeUiTest(width = 600, height = 500) {
        val many = (1..40).map { "Value $it" }
        setContent { MaterialTheme { SettingDropDown("many", "Many", options(many), "Value 1", {}) } }
        onNodeWithTag("dropdown:many").performClick()
        waitForIdle()
        val list = onNodeWithTag("dropdown:many:list").getBoundsInRoot()
        assertTrue(list.bottom - list.top <= 500.dp, "the list stays inside the window: $list")
        onNodeWithTag("dropdown:many:item:39").performScrollTo()
        waitForIdle()
        onNodeWithTag("dropdown:many:item:39").assertIsDisplayed()
    }

    @Test
    fun aDisabledDropDownDoesNotOpen() = runDesktopComposeUiTest(width = 600, height = 400) {
        setContent { MaterialTheme { SettingDropDown("colour", "Colour", options(), "Green", {}, enabled = false) } }
        onNodeWithTag("dropdown:colour").performClick()
        waitForIdle()
        assertEquals(0, onAllNodesWithTag("dropdown:colour:item:0").fetchSemanticsNodes().size)
    }

    // ---- Settings ------------------------------------------------------------------------------

    private val deviceSettings = listOf(
        DeviceSetting(Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint, { true }, {}),
        DeviceSetting(Res.string.settings_tunneling, Res.string.settings_tunneling_hint, { false }, {}),
    )

    private fun state(host: PlatformHost, store: MemorySettingsStore, updates: com.ks.utility.appupdate.ui.AppUpdates? = null) =
        JaiPlayerState(FakeEngine(), host, store, listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))

    // issue: JP-031
    @Test
    fun everyFormerChoiceInSettingsIsNowADropDownAndNoRadioButtonOrSwitchIsLeft() {
        val hosts = listOf(
            "phone" to SettingsHost(FormFactor.Phone, ScreenRotationSetting(MemorySettingsStore()), null, deviceSettings),
            "tv" to SettingsHost(FormFactor.Tv, null, null, deviceSettings),
            "desktop" to SettingsHost(FormFactor.Desktop, null, FakePlugins()),
        )
        for ((name, host) in hosts) for (language in listOf(LanguageChoice.English, LanguageChoice.Hindi)) {
            runDesktopComposeUiTest(width = 900, height = 3000) {
                val app = state(host, MemorySettingsStore(), FakeUpdates())
                app.chooseLanguage(language)
                app.showSettings = true
                setContent { JaiPlayerApp(app) }
                waitForIdle()
                val expected = buildList {
                    add("language"); add("theme")
                    add("sound.video"); add("sound.music")
                    if (host.formFactor == FormFactor.Tv) add("sound.tv_output")
                    if (host.rotation != null) add("rotation")
                    host.deviceSettings.indices.forEach { add("device.$it") }
                    if (host.plugins != null) add("plugin.recent-files")
                }
                for (id in expected) onNodeWithTag("dropdown:$id").assertIsDisplayed()
                val unwanted = SemanticsMatcher("a radio button or a switch") {
                    val role = it.config.getOrNull(SemanticsProperties.Role)
                    role == Role.RadioButton || role == Role.Switch || role == Role.Checkbox
                }
                // The suite's shared Updates section has the only switch (ks-utility, specs/app-update.md, D67).
                assertEquals(1, onAllNodesMatching(unwanted).size, "$name/$language: no other radio button, switch or checkbox is left in Settings")
                onNodeWithTag(UpdateTags.AUTOMATIC).assertIsOff()
                // The check for updates action stays a button.
                assertTrue(onAllNodesMatching(SemanticsMatcher("a button") { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }).isNotEmpty())
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesMatching(m: SemanticsMatcher) =
        onAllNodes(m).fetchSemanticsNodes()

    @Test
    fun languageShowsWhatSystemLanguageResolvesToAndAPickAppliesAtOnceAndIsRemembered() = runDesktopComposeUiTest(width = 900, height = 1600) {
        val store = MemorySettingsStore()
        val app = state(SettingsHost(FormFactor.Desktop), store)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithTag("dropdown:language").assertTextContains("System language (English)", substring = true)
        onNodeWithTag("dropdown:language").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:language:item:0").assertIsSelected()
        onNodeWithTag("dropdown:language:item:2").performClick()
        waitForIdle()
        assertEquals(LanguageChoice.Hindi, app.languageChoice)
        assertEquals(LanguageChoice.Hindi, LanguageChoice.parse(store.getString("language")), "remembered under the same key as before")
        // The screen is in Hindi now, and the field shows the new value.
        onNodeWithTag("dropdown:language").assertTextContains("हिंदी", substring = true)
        onNodeWithTag("dropdown:language").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:language:item:0").assertTextContains("सिस्टम की भाषा", substring = true)
        onNodeWithTag("dropdown:language:item:0").performClick()
        waitForIdle()
        assertEquals(LanguageChoice.System, app.languageChoice)
        // This test's system languages are English only, so System language follows to English at once.
        onNodeWithTag("dropdown:language").assertTextContains("System language (English)", substring = true)
    }

    @Test
    fun themeShowsSystemDefaultWithWhatItResolvesToAndAPickIsRemembered() = runDesktopComposeUiTest(width = 900, height = 1600) {
        val store = MemorySettingsStore()
        val theme = ThemeModeSetting(store)
        val app = state(SettingsHost(FormFactor.Desktop, theme = theme), store)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithTag("dropdown:theme").assertTextContains("System default (", substring = true)
        onNodeWithTag("dropdown:theme").performClick()
        waitForIdle()
        onNodeWithTag("dropdown:theme:item:0").assertIsSelected()
        onNodeWithTag("dropdown:theme:item:2").performClick()
        waitForIdle()
        assertEquals("dark", theme.selected)
        assertEquals("dark", store.getString("theme"))
        onNodeWithTag("dropdown:theme").assertTextContains("Dark", substring = true)
    }

    @Test
    fun onOffSettingsAndPluginsAreOnOffDropDownsAndEachChoiceAppliesAtOnce() = runDesktopComposeUiTest(width = 900, height = 3000) {
        val plugins = FakePlugins()
        val updates = FakeUpdates()
        var matchFrameRate = true
        val device = listOf(DeviceSetting(Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint, { matchFrameRate }, { matchFrameRate = it }))
        val app = state(SettingsHost(FormFactor.Desktop, null, plugins, device), MemorySettingsStore(), updates)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithTag("dropdown:device.0").assertTextContains("On", substring = true)
        onNodeWithTag("dropdown:device.0").performClick(); waitForIdle()
        onNodeWithTag("dropdown:device.0:item:1").performClick(); waitForIdle()
        assertFalse(matchFrameRate)
        onNodeWithTag("dropdown:device.0").assertTextContains("Off", substring = true)

        onNodeWithTag("dropdown:plugin.recent-files").performClick(); waitForIdle()
        onNodeWithTag("dropdown:plugin.recent-files:item:1").performClick(); waitForIdle()
        assertEquals(false, plugins.on["recent-files"])

        onNodeWithTag(UpdateTags.AUTOMATIC).performScrollTo().performClick(); waitForIdle()
        assertTrue(updates.state.value.automatic)
    }

    @Test
    fun screenRotationIsADropDownThatIsRememberedUnderTheSameKey() = runDesktopComposeUiTest(width = 900, height = 2000) {
        val store = MemorySettingsStore()
        val rotation = ScreenRotationSetting(store)
        val app = state(SettingsHost(FormFactor.Phone, rotation), store)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithTag("dropdown:rotation").performScrollTo()
        onNodeWithTag("dropdown:rotation").assertTextContains("Follow the phone", substring = true)
        onNodeWithTag("dropdown:rotation").performClick(); waitForIdle()
        onNodeWithTag("dropdown:rotation:item:2").performClick(); waitForIdle()
        assertEquals(com.ks.utility.playbackui.rotation.ScreenRotation.KeepUpright, rotation.chosen)
        assertEquals(com.ks.utility.playbackui.rotation.ScreenRotation.KeepUpright.id, store.getString(ScreenRotationSetting.KEY))
        onNodeWithTag("dropdown:rotation").assertTextContains("Keep upright", substring = true)
    }

    @Test
    fun noDropDownIsCutOffAtAnySizeScaleOrTextSizeInEnglishAndHindi() {
        val sizes = listOf(360 to 640, 480 to 360, 720 to 480, 1280 to 800)
        for ((w, h) in sizes) for (scale in listOf(1f, 2f)) for (fontScale in listOf(1f, 2f)) for (language in listOf(LanguageChoice.English, LanguageChoice.Hindi)) {
            val host = SettingsHost(FormFactor.Phone, ScreenRotationSetting(MemorySettingsStore()), FakePlugins(), deviceSettings)
            runDesktopComposeUiTest(width = (w * scale).toInt(), height = (h * scale).toInt()) {
                val app = state(host, MemorySettingsStore(), FakeUpdates())
                app.chooseLanguage(language)
                app.showSettings = true
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(scale, fontScale)) { JaiPlayerApp(app) }
                }
                waitForIdle()
                val dialog = onNode(isDialog()).getBoundsInRoot()
                for (id in listOf("language", "theme", "sound.video", "sound.music", "rotation", "device.0", "plugin.recent-files")) {
                    val node = onNodeWithTag("dropdown:$id")
                    node.performScrollTo()
                    node.assertIsDisplayed()
                    val b = node.getBoundsInRoot()
                    val where = "$id at ${w}x$h scale $scale font $fontScale $language: $b in $dialog"
                    assertTrue(b.left >= dialog.left && b.right <= dialog.right, "cut off sideways, $where")
                    assertTrue(b.right - b.left >= 100.dp, "squeezed, $where")
                    assertTrue(b.bottom - b.top >= 40.dp, "too short to touch, $where")
                }
            }
        }
    }

    @Test
    fun onGoogleTvTheRemoteOpensALanguageDropDownInsideSettingsAndBackLeavesItUnchanged() = runDesktopComposeUiTest(width = 960, height = 1200) {
        val app = state(SettingsHost(FormFactor.Tv, null, null, deviceSettings), MemorySettingsStore())
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithTag("dropdown:language").requestFocus()
        onNodeWithTag("dropdown:language").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        onNodeWithTag("dropdown:language:item:0").assertIsFocused()
        onNodeWithTag("dropdown:language:item:0").performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        onNodeWithTag("dropdown:language:item:1").assertIsFocused()
        onNodeWithTag("dropdown:language:item:1").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(LanguageChoice.System, app.languageChoice)
        assertEquals(0, onAllNodesWithTag("dropdown:language:item:0").fetchSemanticsNodes().size, "Back closed the list")
        onNodeWithTag("dropdown:language").assertIsFocused()
        assertTrue(app.showSettings, "Back closed the list, not Settings")
    }

    // ---- helpers -------------------------------------------------------------------------------

    private fun androidx.compose.ui.test.ComposeUiTest.isSelected(tag: String) =
        onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true

    /**
     * The list is still on the screen when the window gets wider and the field moves beside its label. The setting used
     * to make its field anew while it was laid out; Compose then measured the list it had just closed ("RootNodeOwner is already
     * disposed") and the window stood still.
     */
    // issue: JP-044
    @Test fun anOpenListOutlivesANewWindowSize() = runDesktopComposeUiTest(width = 1280, height = 800) {
        var width by mutableStateOf(STACK_BELOW - 40.dp)
        setContent {
            MaterialTheme {
                Column(Modifier.width(width)) {
                    SettingDropDown("theme", "Theme", listOf(DropDownOption(1, "Light"), DropDownOption(2, "Dark")), 1, {})
                }
            }
        }
        onNodeWithTag("dropdown:theme").performClick()
        onNodeWithTag("dropdown:theme:list").assertIsDisplayed()
        val narrow = onNodeWithTag("dropdown:theme").getBoundsInRoot()
        width = STACK_BELOW + 300.dp
        onNodeWithTag("dropdown:theme:list").assertIsDisplayed()
        val wide = onNodeWithTag("dropdown:theme").getBoundsInRoot()
        assertTrue(wide.top < narrow.top && wide.left > 100.dp, "beside its label: $wide, was $narrow")
        assertTrue(wide.right in width - 1.dp..width + 1.dp, "at the right edge: $wide")
    }
}
