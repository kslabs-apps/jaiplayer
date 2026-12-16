package com.ks.jaiplayer.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState

/**
 * Remembers where the window was before full screen and puts it back exactly (JP-014): on Windows the frame
 * came back smaller and cropped, because it was left to the window system to restore itself.
 */
internal class FullScreenMemory {
    private var placement: WindowPlacement? = null
    private var size = androidx.compose.ui.unit.DpSize.Unspecified
    private var position: WindowPosition = WindowPosition.PlatformDefault
    // The window's own frame (the units the window system uses, whatever the Windows scale) before full screen.
    private var frame: java.awt.Rectangle? = null
    // The last normal (not maximised, not full screen) frame, kept so a maximised window can come back to it.
    private var normal: java.awt.Rectangle? = null

    /** Called while the window is in its normal state. */
    fun noteNormal(access: WindowAccess) {
        normal = access.bounds
    }

    fun enter(state: WindowState, access: WindowAccess? = null) {
        if (state.placement != WindowPlacement.Fullscreen) {
            placement = state.placement
            size = state.size
            position = state.position
            frame = access?.bounds
        }
        state.placement = WindowPlacement.Fullscreen
    }

    fun leave(state: WindowState) {
        // Always step out through the normal placement; a maximised window is maximised again in [settle].
        if (size.isSpecified && placement != WindowPlacement.Maximized) state.size = size
        if (position.isSpecified && placement != WindowPlacement.Maximized) state.position = position
        state.placement = WindowPlacement.Floating
    }

    /**
     * After the window system has left full screen, puts the frame back in the window's own units (on Windows at
     * 125% a frame restored by the system came back as 1/1.25 of its size, JP-014), maximises again if it was
     * maximised, and nudges the size so the content is laid out and drawn at the real scale.
     */
    suspend fun settle(state: WindowState, access: WindowAccess, pause: suspend () -> Unit = { kotlinx.coroutines.delay(150) }) {
        val wasMaximized = placement == WindowPlacement.Maximized
        val target = if (wasMaximized) normal else frame
        placement = null
        pause()
        if (target != null && access.bounds != target) access.bounds = target
        if (wasMaximized) {
            state.placement = WindowPlacement.Maximized
            pause()
            if (!access.maximized) access.maximized = true
        } else if (target != null) {
            // A one-pixel change and back makes the window lay out and draw at its real size and scale (JP-014c).
            // Each resize is posted as its own later event: a resize made while Compose is drawing or laying out
            // throws "Reentry into ignoringRedrawRequests" (JP-016).
            access.post { access.nudgeUp(); access.post { access.nudgeDown() } }
        }
    }
}

/** The part of a window the full-screen restore reads and sets, in the window system's own units. */
internal interface WindowAccess {
    var bounds: java.awt.Rectangle
    var maximized: Boolean
    /** Runs [block] later, as a separate event, never inside the call that is running now. */
    fun post(block: () -> Unit)
    fun nudgeUp()
    fun nudgeDown()
}

internal class FrameAccess(private val frame: java.awt.Frame) : WindowAccess {
    override var bounds: java.awt.Rectangle
        get() = frame.bounds
        set(value) { frame.bounds = value }
    override var maximized: Boolean
        get() = frame.extendedState and java.awt.Frame.MAXIMIZED_BOTH == java.awt.Frame.MAXIMIZED_BOTH
        set(value) { frame.extendedState = if (value) frame.extendedState or java.awt.Frame.MAXIMIZED_BOTH else frame.extendedState and java.awt.Frame.MAXIMIZED_BOTH.inv() }
    override fun post(block: () -> Unit) = javax.swing.SwingUtilities.invokeLater(block)
    private var nudged: java.awt.Rectangle? = null
    override fun nudgeUp() {
        val b = frame.bounds
        nudged = b
        frame.setSize(b.width + 1, b.height)
    }
    override fun nudgeDown() {
        nudged?.let { frame.setSize(it.width, it.height) }
        nudged = null
    }
}

/**
 * The minimum window size as a number of the window's own units at a Windows [scale]. On the laptop one unit is one
 * physical pixel, so 480x360 dp is 600x450 at 125% (the first fix used 480x360 pixels, JP-014).
 */
internal fun minimumPixels(scale: Float) =
    kotlin.math.round(com.ks.jaiplayer.ui.MIN_WINDOW_WIDTH_DP * scale).toInt() to kotlin.math.round(com.ks.jaiplayer.ui.MIN_WINDOW_HEIGHT_DP * scale).toInt()

/** The window size raised to the minimum at [scale] (Compose's window size holds the window's own units). */
internal fun atLeastMinimum(size: androidx.compose.ui.unit.DpSize, scale: Float): androidx.compose.ui.unit.DpSize {
    val (w, h) = minimumPixels(scale)
    return androidx.compose.ui.unit.DpSize(size.width.coerceAtLeast(w.dp), size.height.coerceAtLeast(h.dp))
}

/** The window's own units per dp on the screen it is on: the Windows scale, 1 on a Mac and when unknown. */
internal fun screenScale(frame: java.awt.Window): Float =
    unitsPerDp(runCatching { frame.graphicsConfiguration.defaultTransform.scaleX.toFloat() }.getOrDefault(1f))

/** [drawn]: how many pixels the screen draws per unit, which on a Retina Mac is 2 although a unit is a point (JP-041). */
internal fun unitsPerDp(drawn: Float, mac: Boolean = System.getProperty("os.name").startsWith("Mac")): Float =
    if (mac || !(drawn >= 1f)) 1f else drawn

/**
 * The shortcut handler for the whole window (JP-015): it sees every key whatever has the focus, so a shortcut
 * works right after a menu is closed with Escape, when no screen element holds the focus.
 */
internal fun windowShortcutHandler(ownMenuBar: Boolean, menus: () -> List<TopMenu>): (KeyEvent) -> Boolean =
    { event -> ownMenuBar && handleMenuShortcut(menus(), event) }

/** What the window handler does for a pressed key; the part the tests drive. */
internal fun windowShortcut(ownMenuBar: Boolean, menus: List<TopMenu>, key: Key): Boolean =
    ownMenuBar && runMenuShortcut(menus, key, ctrl = false, shift = false, alt = false, meta = false)
