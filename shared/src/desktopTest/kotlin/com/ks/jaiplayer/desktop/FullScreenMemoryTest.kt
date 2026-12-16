package com.ks.jaiplayer.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FullScreenMemoryTest {
    // issue: JP-014
    @Test
    fun leavingFullScreenPutsTheWindowBackWhereAndHowBigItWas() {
        val state = WindowState(size = DpSize(630.dp, 375.dp), position = WindowPosition(200.dp, 120.dp))
        val memory = FullScreenMemory()
        memory.enter(state)
        assertEquals(WindowPlacement.Fullscreen, state.placement)
        // The window system changes the frame while full screen (here: small and at the corner, as on Windows).
        state.size = DpSize(500.dp, 320.dp)
        state.position = WindowPosition(0.dp, 0.dp)
        memory.leave(state)
        assertEquals(WindowPlacement.Floating, state.placement)
        assertEquals(DpSize(630.dp, 375.dp), state.size)
        assertEquals(WindowPosition(200.dp, 120.dp), state.position)
    }

    // issue: JP-014
    @Test
    fun aMaximisedWindowComesBackMaximised() {
        val state = WindowState(placement = WindowPlacement.Maximized, size = DpSize(900.dp, 600.dp))
        val memory = FullScreenMemory()
        val access = FakeAccess(java.awt.Rectangle(0, 0, 1536, 864), maximized = true)
        memory.enter(state, access)
        memory.leave(state)
        // Out of full screen the system leaves it borderless and not maximised (JP-014b): it is maximised again.
        access.maximized = false
        kotlinx.coroutines.test.runTest { memory.settle(state, access) { } }
        access.pump()
        assertEquals(WindowPlacement.Maximized, state.placement)
        assertTrue(access.maximized)
    }

    /**
     * A window whose resizes must not happen inside another resize or inside the call that is running (Compose throws
     * "Reentry into ignoringRedrawRequests" then, JP-016): at most one resize per event, and posted work runs as its own event.
     */
    private class FakeAccess(bounds: java.awt.Rectangle, override var maximized: Boolean = false) : WindowAccess {
        private val queue = ArrayDeque<() -> Unit>()
        private var resizesThisEvent = 0
        var nudges = 0
        override var bounds: java.awt.Rectangle = bounds
            set(value) { resize(); field = value }
        private fun resize() {
            resizesThisEvent++
            check(resizesThisEvent <= 1) { "Reentry into ignoringRedrawRequests: a second resize in the same event" }
        }
        override fun post(block: () -> Unit) { queue.addLast(block) }
        override fun nudgeUp() { resize(); nudges++ }
        override fun nudgeDown() { resize() }
        /** Runs every posted event, each as its own event. */
        fun pump() { while (queue.isNotEmpty()) { resizesThisEvent = 0; queue.removeFirst()() } }
        fun endEvent() { resizesThisEvent = 0 }
    }

    // issue: JP-014
    // issue: JP-016
    @Test
    fun theFrameComesBackInTheWindowsOwnUnitsAtEveryScale() {
        for (scale in listOf(1.25f, 1.5f, 1.75f, 2f)) {
            val state = WindowState(size = DpSize(1120.dp, 720.dp), position = WindowPosition(48.dp, 48.dp))
            val before = java.awt.Rectangle(48, 48, 1120, 720)
            val access = FakeAccess(before)
            val memory = FullScreenMemory()
            memory.enter(state, access)
            // The system comes back with the frame divided by the scale (the bug on the laptop).
            access.bounds = java.awt.Rectangle((48 / scale).toInt(), (48 / scale).toInt(), (1120 / scale).toInt(), (720 / scale).toInt())
            memory.leave(state)
            access.endEvent()
            // The first full-screen cycle of a fresh window: the restore must not resize twice in one event (JP-016).
            kotlinx.coroutines.test.runTest { memory.settle(state, access) { } }
            access.pump()
            assertEquals(before, access.bounds, "scale $scale")
            assertEquals(1, access.nudges, "the content is laid out again at scale $scale")
        }
    }

    // issue: JP-014
    @Test
    fun theMinimumIs480By360DpWhateverTheScale() {
        // The window's own units are physical pixels on the laptop: 480x360 dp is 600x450 at 125%.
        assertEquals(DpSize(600.dp, 450.dp), atLeastMinimum(DpSize(480.dp, 360.dp), 1.25f))
        assertEquals(DpSize(720.dp, 540.dp), atLeastMinimum(DpSize(480.dp, 360.dp), 1.5f))
        assertEquals(DpSize(840.dp, 630.dp), atLeastMinimum(DpSize(600.dp, 450.dp), 1.75f))
        assertEquals(DpSize(900.dp, 700.dp), atLeastMinimum(DpSize(900.dp, 700.dp), 1.25f))
        assertEquals(DpSize(480.dp, 360.dp), atLeastMinimum(DpSize(100.dp, 100.dp), 1f))
        assertEquals(600 to 450, minimumPixels(1.25f))
        assertEquals(720 to 540, minimumPixels(1.5f))
        assertEquals(840 to 630, minimumPixels(1.75f))
        assertEquals(480 to 360, minimumPixels(1f))
        assertEquals(960 to 720, minimumPixels(2f))
    }

    // The minimum is one size in dp; the window's own unit is a physical pixel, so a request at 150% for 640x480 is raised to
    // 720x540 units, which is 480x360 dp at every scale (JP-029: not a different minimum per scale).
    @Test
    fun theMinimumIsTheSameDpAtEveryScale() {
        for (scale in listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 3f)) {
            val (w, h) = minimumPixels(scale)
            assertEquals(480f, w / scale, 0.6f / scale)
            assertEquals(360f, h / scale, 0.6f / scale)
        }
        assertEquals(DpSize(720.dp, 540.dp), atLeastMinimum(DpSize(640.dp, 480.dp), 1.5f))
        assertEquals(DpSize(640.dp, 480.dp), atLeastMinimum(DpSize(640.dp, 480.dp), 1f))
    }

    // issue: JP-041
    @Test
    fun aRetinaMacsWindowHasTheSameMinimumInPoints() {
        assertEquals(1f, unitsPerDp(2f, mac = true))
        assertEquals(1.25f, unitsPerDp(1.25f, mac = false))
        assertEquals(1f, unitsPerDp(Float.NaN, mac = false))
        assertEquals(480 to 360, minimumPixels(unitsPerDp(2f, mac = true)))
    }

    // issue: JP-015
    @Test
    fun theWindowHandlerRunsShortcutsWithoutAnyScreenElementHoldingTheFocus() {
        var fullScreen = false
        val menus = listOf(TopMenu("View", true, listOf(MenuItemNode("Full screen", shortcut = MenuShortcut(Key.F11), onClick = { fullScreen = !fullScreen }))))
        assertTrue(windowShortcut(true, menus, Key.F11))
        assertTrue(fullScreen)
        assertFalse(windowShortcut(true, menus, Key.A))
    }

    // issue: JP-015
    @Test
    fun macKeepsItsSystemMenuShortcuts() {
        var ran = false
        val menus = listOf(TopMenu("View", true, listOf(MenuItemNode("Full screen", shortcut = MenuShortcut(Key.F11), onClick = { ran = true }))))
        assertFalse(windowShortcut(false, menus, Key.F11))
        assertFalse(ran)
    }
}
