package com.ks.jaiplayer.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_match_frame_rate
import com.ks.jaiplayer.resources.settings_match_frame_rate_hint
import com.ks.jaiplayer.selftest.Dpad
import com.ks.jaiplayer.selftest.LANGUAGE_LABELS
import com.ks.jaiplayer.selftest.SETTINGS_LABELS
import com.ks.jaiplayer.selftest.ScreenNode
import com.ks.jaiplayer.selftest.TvRemote
import com.ks.jaiplayer.selftest.readDump
import com.ks.jaiplayer.selftest.screenBoxes
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.theme.ThemeModeSetting
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.selftest.LayoutAudit
import com.ks.utility.selftest.LayoutProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEV builds only: the plain part of the Android self-test (shared/selftest/common). The TV run's remote walks the real TV
 * screens here, so its way through the app is checked without a TV or an emulator.
 */
@OptIn(ExperimentalTestApi::class)
class TvRemoteTest {
    private object TvHost : PlatformHost {
        override val formFactor = FormFactor.Tv
        override val theme = ThemeModeSetting(MemorySettingsStore())
        override val deviceSettings = listOf(DeviceSetting(Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint, { true }, {}))
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    private fun DesktopComposeUiTest.screen(): List<ScreenNode> {
        fun read(n: SemanticsNode): ScreenNode = n.boundsInRoot.let { b ->
            ScreenNode(
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty(),
                b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt(),
                SemanticsProperties.VerticalScrollAxisRange in n.config, n.config.getOrNull(SemanticsProperties.Focused) == true, n.children.map(::read),
            )
        }
        waitForIdle()
        return onAllNodes(isRoot()).fetchSemanticsNodes().map(::read)
    }

    /**
     * One key of the remote. The item with the focus gets it first; a direction it leaves alone moves the focus to the nearest
     * item that way in the top layer, which Android does by itself and a desktop window does not.
     */
    private fun DesktopComposeUiTest.pressKeyOf(key: Dpad) {
        fun focused() = onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()
        val before = focused()
        val code = when (key) {
            Dpad.Up -> Key.DirectionUp
            Dpad.Down -> Key.DirectionDown
            Dpad.Left -> Key.DirectionLeft
            Dpad.Right -> Key.DirectionRight
            Dpad.Ok -> Key.DirectionCenter
        }
        (if (before != null) onAllNodes(isFocused()).onLast() else onAllNodes(isRoot()).onLast()).performKeyInput { pressKey(code) }
        waitForIdle()
        if (key == Dpad.Ok || focused()?.id != before?.id) return
        fun items(n: SemanticsNode): List<SemanticsNode> = (if (SemanticsActions.RequestFocus in n.config) listOf(n) else emptyList()) + n.children.flatMap(::items)
        val items = items(onAllNodes(isRoot()).fetchSemanticsNodes().last())
        val from = before?.boundsInRoot
        val next = if (from == null) items.firstOrNull() else items.filter { item ->
            val to = item.boundsInRoot
            when (key) {
                Dpad.Up -> to.bottom <= from.top
                Dpad.Down -> to.top >= from.bottom
                Dpad.Left -> to.right <= from.left
                else -> to.left >= from.right
            }
        }.minByOrNull { (it.boundsInRoot.center - from.center).getDistanceSquared() }
        next?.config?.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.remote() = TvRemote(
        roots = { screen() },
        press = { key -> pressKeyOf(key) },
        await = { what, ready -> waitUntil(what, 5_000) { ready() } },
    )

    @Test
    fun theRemoteChangesLanguageAndThemeOnTheRealTvScreens() = runDesktopComposeUiTest(width = 960, height = 540) {
        val app = JaiPlayerState(FakeEngine(), TvHost, MemorySettingsStore(), listOf("en"), emptyList(), scope = CoroutineScope(Dispatchers.Unconfined))
        app.chooseLanguage(LanguageChoice.Hindi)
        app.host.theme.select("dark")
        setContent { JaiPlayerApp(app) }
        val remote = remote()
        fun labels() = screen().flatMap { it.all() }.flatMap { it.labels }

        // u1.language: the same choices as the run on a TV, in the same order.
        remote.openSettings()
        assertTrue(app.showSettings && labels().any { it in LANGUAGE_LABELS })
        remote.choose("हिंदी", "English")
        assertEquals(LanguageChoice.English, app.languageChoice)
        remote.choose("English", "हिंदी")
        assertEquals(LanguageChoice.Hindi, app.languageChoice)
        remote.choose("हिंदी", "English")
        remote.closeSettings()
        assertFalse(app.showSettings)

        // u2.theme: Settings again, from wherever the focus is now.
        for ((current, wanted) in listOf("Dark" to "Light", "Light" to "Dark")) {
            remote.openSettings()
            remote.choose(current, wanted)
            assertEquals(wanted.lowercase(), app.host.theme.selected)
            remote.closeSettings()
            assertFalse(app.showSettings)
        }
    }

    @Test
    fun anItemTheRemoteCannotReachFailsWithTheWayItWent() {
        val here = ScreenNode(listOf("Open file"), 0, 0, 10, 10, scrollable = false, focused = true, children = emptyList())
        var presses = 0
        val remote = TvRemote({ listOf(here) }, { presses++ }, { _, _ -> })
        val e = assertFailsWith<IllegalStateException> { remote.moveTo("Close") { it == "Close" } }
        assertTrue("Open file" in e.message!! && "Close" in e.message!!, e.message)
        // At the end of the way it turns, rather than press on.
        assertEquals(8, presses)
    }

    @Test
    fun aDumpReadsAsTheAppsOwnItemsCutToTheirScrollingArea() {
        val xml = """<?xml version='1.0' encoding='UTF-8'?><hierarchy rotation="0">
            <node text="12:30" content-desc="" package="com.android.systemui" scrollable="false" focused="false" bounds="[0,0][100,20]"/>
            <node text="" content-desc="" package="app" scrollable="false" focused="false" bounds="[0,0][1920,1080]">
              <node text="" content-desc="" package="app" scrollable="true" focused="false" bounds="[100,100][900,500]">
                <node text="Theme" content-desc="" package="app" scrollable="false" focused="false" bounds="[100,120][300,160]"/>
                <node text="Half shown" content-desc="" package="app" scrollable="false" focused="false" bounds="[100,480][300,540]"/>
                <node text="Out of sight" content-desc="" package="app" scrollable="false" focused="false" bounds="[100,600][300,640]"/>
              </node>
              <node text="" content-desc="सेटिंग्स" package="app" scrollable="false" focused="true" bounds="[1800,40][1860,100]"/>
            </node></hierarchy>"""
        val roots = readDump(xml.toByteArray(), "app")
        assertEquals(1, roots.size)
        assertEquals(listOf("Theme", "Half shown", "Out of sight", "सेटिंग्स"), roots.single().all().flatMap { it.labels })
        assertTrue(roots.single().all().single { it.focused }.labels.single() in SETTINGS_LABELS)
        val (window, screen) = screenBoxes(roots, 1920, 1080)
        assertEquals(listOf("Theme", "Half shown"), screen.children.single().children.first().children.map { it.id })
        assertEquals(emptyList(), LayoutAudit.audit(window, screen, tolerance = 2f, minSize = 8f).map { it.toString() })
    }

    // A taller phone's home screen cut the last row of the list to 7 pixels.
    @Test
    fun theLastSliverOfAListIsNoFaultButASqueezedItemIs() {
        fun item(label: String, top: Int, bottom: Int) = ScreenNode(listOf(label), 10, top, 60, bottom, scrollable = false, focused = false, children = emptyList())
        fun problems(scrollable: Boolean, vararg items: ScreenNode): List<String> {
            val (window, screen) = screenBoxes(listOf(ScreenNode(emptyList(), 0, 0, 400, 500, scrollable, false, items.toList())), 400, 800)
            return LayoutAudit.audit(window, screen, tolerance = 2f, minSize = 8f).map { "${it.problem} ${it.id}" }
        }
        assertEquals(emptyList(), problems(true, item("above", -40, 5), item("row", 100, 150), item("below", 493, 540)))
        assertEquals(listOf("SQUEEZED thin"), problems(true, item("thin", 100, 107)))
        assertEquals(listOf("SQUEEZED low"), problems(false, item("low", 493, 500)))
    }

    @Test
    fun overlappingItemsInADumpAreReported() {
        fun item(label: String, left: Int) = ScreenNode(listOf(label), left, 0, left + 100, 40, scrollable = false, focused = false, children = emptyList())
        val (window, screen) = screenBoxes(listOf(ScreenNode(emptyList(), 0, 0, 400, 400, false, false, listOf(item("a", 0), item("b", 50)))), 400, 400)
        assertEquals(listOf(LayoutProblem.OVERLAP), LayoutAudit.audit(window, screen).map { it.problem })
    }
}
