package com.ks.jaiplayer.windows

import com.ks.jaiplayer.desktop.DesktopIntegration
import com.ks.jaiplayer.desktop.NowPlaying
import com.ks.jaiplayer.desktop.ScreenArea
import com.ks.jaiplayer.desktop.SizingEdge
import com.ks.jaiplayer.desktop.WindowBounds
import com.ks.jaiplayer.desktop.snapRectToAspectRatio
import com.ks.jaiplayer.player.PlayerAction
import com.ks.jaiplayer.ui.MIN_WINDOW_HEIGHT_DP
import com.ks.jaiplayer.ui.MIN_WINDOW_WIDTH_DP
import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import java.net.URI
import kotlin.math.roundToInt

/**
 * Windows integrations through JNA, with no native code to build:
 * - the display stays awake while a video plays (`SetThreadExecutionState`);
 * - each opened file goes to the taskbar and Start jump list (`SHAddToRecentDocs`);
 * - the title bar follows the theme, dark or light (`DwmSetWindowAttribute`, Windows 10 1809 and later).
 * - the system media overlay and media keys ([MediaControls], SMTC);
 * - previous, play/pause and next under the taskbar thumbnail ([ThumbBar]).
 * Every call is made on the window's thread, which lives as long as the app, as
 * `SetThreadExecutionState` requires. Anything that fails is skipped.
 */
class WindowsIntegration : DesktopIntegration {
    private var awake = false
    private var lastUri: String? = null
    private var media: MediaControls? = null
    private var thumbBar: ThumbBar? = null
    private var aspectHook: AspectRatioHook? = null

    override fun start(window: java.awt.Window, labels: com.ks.jaiplayer.desktop.IntegrationLabels, perform: (PlayerAction) -> Unit) {
        // The media overlay and media keys; button presses arrive on a Windows thread.
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return@runCatching
            media = MediaControls.create(hwnd) { action, _ -> javax.swing.SwingUtilities.invokeLater { perform(action) } }
        }
        // Previous, play/pause and next under the taskbar thumbnail.
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return@runCatching
            thumbBar = ThumbBar.create(hwnd, labels) { perform(it) }
        }
    }

    /** The title bar is dark on a dark screen and light on a light one. */
    override fun applyTheme(window: java.awt.Window, dark: Boolean) {
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return@runCatching
            val on = Memory(4).apply { setInt(0, if (dark) 1 else 0) }
            // DWMWA_USE_IMMERSIVE_DARK_MODE is 20 (19 before Windows 10 20H1).
            if (Dwm.INSTANCE.DwmSetWindowAttribute(hwnd, 20, on, 4) != 0) Dwm.INSTANCE.DwmSetWindowAttribute(hwnd, 19, on, 4)
        }
    }

    override fun update(nowPlaying: NowPlaying?, hasVideo: Boolean) {
        runCatching { media?.update(nowPlaying) }
        runCatching { thumbBar?.update(nowPlaying) }
        val wantAwake = nowPlaying?.playing == true && hasVideo
        if (wantAwake != awake) {
            runCatching {
                Kernel32.INSTANCE.SetThreadExecutionState(if (wantAwake) ES_CONTINUOUS or ES_DISPLAY_REQUIRED or ES_SYSTEM_REQUIRED else ES_CONTINUOUS)
                awake = wantAwake
            }
        }
        val uri = nowPlaying?.uri
        if (uri != null && uri != lastUri) {
            lastUri = uri
            runCatching {
                val file = URI(uri).takeIf { it.scheme == "file" }?.let(::File)
                if (file != null && file.isFile) Shell32.INSTANCE.SHAddToRecentDocs(SHARD_PATHW, WString(file.absolutePath))
            }
        }
    }

    override fun setContentAspectRatio(window: java.awt.Window, ratio: Double?, extraTopDp: Int) {
        val target = ratio?.takeIf { it.isFinite() && it > 0.0 }
        runCatching {
            val hook = aspectHook ?: run {
                val hwnd = Native.getWindowPointer(window) ?: return@runCatching
                AspectRatioHook.install(hwnd, window)?.also { aspectHook = it }
            } ?: return@runCatching
            hook.setRatio(target, extraTopDp)
        }
    }

    override fun stop() {
        aspectHook?.uninstall()
        aspectHook = null
        media?.close()
        if (awake) runCatching { Kernel32.INSTANCE.SetThreadExecutionState(ES_CONTINUOUS) }
        awake = false
    }

    @Suppress("FunctionName")
    private interface Kernel32 : Library {
        fun SetThreadExecutionState(flags: Int): Int
        companion object { val INSTANCE: Kernel32 by lazy { Native.load("kernel32", Kernel32::class.java) } }
    }

    @Suppress("FunctionName")
    private interface Shell32 : Library {
        fun SHAddToRecentDocs(flags: Int, path: WString)
        companion object { val INSTANCE: Shell32 by lazy { Native.load("shell32", Shell32::class.java) } }
    }

    @Suppress("FunctionName")
    private interface Dwm : Library {
        fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: Pointer, size: Int): Int
        companion object { val INSTANCE: Dwm by lazy { Native.load("dwmapi", Dwm::class.java) } }
    }

    private companion object {
        const val ES_CONTINUOUS = 0x80000000.toInt()
        const val ES_SYSTEM_REQUIRED = 0x00000001
        const val ES_DISPLAY_REQUIRED = 0x00000002
        const val SHARD_PATHW = 3
    }
}

/**
 * Intercepts Win32 `WM_SIZING` (`0x0214`) on the player window so edge/corner drags keep the
 * video's content aspect ratio (excluding borders, title bar, and the app-drawn menu bar) without flicker.
 */
private class AspectRatioHook private constructor(
    private val hwnd: Pointer,
    private val window: java.awt.Window,
    private val originalProc: Pointer,
) {
    @Volatile private var ratio: Double? = null
    @Volatile private var extraTopDp: Int = 0
    private var proc: WndProc? = null

    fun setRatio(ratio: Double?, extraTopDp: Int) {
        this.ratio = ratio
        this.extraTopDp = extraTopDp.coerceAtLeast(0)
    }

    fun uninstall() {
        runCatching { User32.INSTANCE.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, originalProc) }
        // Keep the callback pinned for the app's lifetime so late Win32 messages never jump to freed memory.
    }

    private fun handleSizing(wParam: Pointer?, lParam: Pointer?): Boolean {
        val target = ratio ?: return false
        val rectPtr = lParam ?: return false
        val edge = SizingEdge.fromWin32(Pointer.nativeValue(wParam).toInt()) ?: return false
        val left = rectPtr.getInt(0)
        val top = rectPtr.getInt(4)
        val right = rectPtr.getInt(8)
        val bottom = rectPtr.getInt(12)

        val winRect = Memory(16)
        val cliRect = Memory(16)
        if (!User32.INSTANCE.GetWindowRect(hwnd, winRect) || !User32.INSTANCE.GetClientRect(hwnd, cliRect)) return false
        val scale = window.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
        val scaleY = window.graphicsConfiguration?.defaultTransform?.scaleY ?: scale
        val frameW = (winRect.getInt(8) - winRect.getInt(0)) - (cliRect.getInt(8) - cliRect.getInt(0))
        val frameH = (winRect.getInt(12) - winRect.getInt(4)) - (cliRect.getInt(12) - cliRect.getInt(4)) +
            (extraTopDp * scaleY).roundToInt()
        val minW = (MIN_WINDOW_WIDTH_DP * scale).roundToInt()
        val minH = (MIN_WINDOW_HEIGHT_DP * scaleY).roundToInt()

        val bounds = window.graphicsConfiguration?.bounds
        val screen = bounds?.let {
            val i = window.graphicsConfiguration?.let { cfg -> java.awt.Toolkit.getDefaultToolkit().getScreenInsets(cfg) }
            val il = ((i?.left ?: 0) * scale).roundToInt()
            val it = ((i?.top ?: 0) * scaleY).roundToInt()
            val ir = ((i?.right ?: 0) * scale).roundToInt()
            val ib = ((i?.bottom ?: 0) * scaleY).roundToInt()
            ScreenArea(
                (bounds.x * scale).roundToInt() + il,
                (bounds.y * scaleY).roundToInt() + it,
                (bounds.width * scale).roundToInt() - il - ir,
                (bounds.height * scaleY).roundToInt() - it - ib,
            )
        }
        val snapped = snapRectToAspectRatio(
            proposed = WindowBounds(left, top, right - left, bottom - top),
            edge = edge,
            ratio = target,
            frameWidth = frameW,
            frameHeight = frameH,
            minWidth = minW,
            minHeight = minH,
            screen = screen,
        )
        rectPtr.setInt(0, snapped.x)
        rectPtr.setInt(4, snapped.y)
        rectPtr.setInt(8, snapped.x + snapped.width)
        rectPtr.setInt(12, snapped.y + snapped.height)
        return true
    }

    private fun interface WndProc : StdCallLibrary.StdCallCallback {
        fun invoke(hwnd: Pointer, msg: Int, wParam: Pointer?, lParam: Pointer?): Pointer?
    }

    @Suppress("FunctionName")
    private interface User32 : StdCallLibrary {
        fun GetWindowLongPtrW(hwnd: Pointer, index: Int): Pointer?
        fun SetWindowLongPtrW(hwnd: Pointer, index: Int, newProc: Pointer): Pointer?
        fun CallWindowProcW(prevProc: Pointer, hwnd: Pointer, msg: Int, wParam: Pointer?, lParam: Pointer?): Pointer?
        fun GetWindowRect(hwnd: Pointer, rect: Pointer): Boolean
        fun GetClientRect(hwnd: Pointer, rect: Pointer): Boolean
        companion object { val INSTANCE: User32 by lazy { Native.load("user32", User32::class.java) } }
    }

    companion object {
        private const val GWLP_WNDPROC = -4
        private const val WM_SIZING = 0x0214
        // Retained for the process lifetime so in-flight WndProc invocations stay valid.
        private val retainedCallbacks = mutableListOf<WndProc>()

        fun install(hwnd: Pointer, window: java.awt.Window): AspectRatioHook? {
            // Read the existing WndProc BEFORE installing our hook so synchronous messages never call NULL.
            val orig = User32.INSTANCE.GetWindowLongPtrW(hwnd, GWLP_WNDPROC)
            if (orig == null || Pointer.nativeValue(orig) == 0L) return null
            val hook = AspectRatioHook(hwnd, window, orig)
            val cb = WndProc { h, msg, wp, lp ->
                if (msg == WM_SIZING && hook.handleSizing(wp, lp)) {
                    Pointer.createConstant(1)
                } else {
                    User32.INSTANCE.CallWindowProcW(hook.originalProc, h, msg, wp, lp)
                }
            }
            hook.proc = cb
            val previous = User32.INSTANCE.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, CallbackReference.getFunctionPointer(cb))
                ?: return null
            if (Pointer.nativeValue(previous) == 0L) return null
            synchronized(retainedCallbacks) { retainedCallbacks += cb }
            return hook
        }
    }
}
