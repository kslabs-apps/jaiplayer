package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.MIN_WINDOW_HEIGHT_DP
import com.ks.jaiplayer.ui.MIN_WINDOW_WIDTH_DP

/** A window's frame in logical pixels (the units the window system and Compose's dp share on desktop). */
internal data class WindowBounds(val x: Int, val y: Int, val width: Int, val height: Int, val maximized: Boolean = false)

/** A screen's visible area. */
internal data class ScreenArea(val x: Int, val y: Int, val width: Int, val height: Int)

private const val KEY = "window.bounds"

internal fun saveBounds(store: SettingsStore, b: WindowBounds) =
    store.putString(KEY, "${b.x},${b.y},${b.width},${b.height},${if (b.maximized) 1 else 0}")

internal fun loadBounds(store: SettingsStore): WindowBounds? {
    val p = store.getString(KEY)?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: return null
    return if (p.size == 5) WindowBounds(p[0], p[1], p[2], p[3], p[4] == 1) else null
}

/**
 * The saved frame made safe to show: at least the minimum size, no bigger than the screen it lands on, and
 * fully inside a screen that exists now (a second monitor may be gone). Null when nothing fits: let the
 * system place the window.
 */
internal fun clampToScreens(saved: WindowBounds, screens: List<ScreenArea>): WindowBounds? {
    if (screens.isEmpty()) return null
    val centre = saved.x + saved.width / 2 to saved.y + saved.height / 2
    val screen = screens.firstOrNull { centre.first in it.x until it.x + it.width && centre.second in it.y until it.y + it.height }
        ?: screens.first()
    val w = saved.width.coerceAtLeast(MIN_WINDOW_WIDTH_DP).coerceAtMost(screen.width.coerceAtLeast(MIN_WINDOW_WIDTH_DP))
    val h = saved.height.coerceAtLeast(MIN_WINDOW_HEIGHT_DP).coerceAtMost(screen.height.coerceAtLeast(MIN_WINDOW_HEIGHT_DP))
    val x = saved.x.coerceIn(screen.x, (screen.x + screen.width - w).coerceAtLeast(screen.x))
    val y = saved.y.coerceIn(screen.y, (screen.y + screen.height - h).coerceAtLeast(screen.y))
    return WindowBounds(x, y, w, h, saved.maximized)
}

/** The screens' usable areas now (taskbar and menu bar left out). */
internal fun currentScreens(): List<ScreenArea> {
    val env = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
    return runCatching {
        env.screenDevices.map { d ->
            val c = d.defaultConfiguration
            val b = c.bounds
            val i = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(c)
            ScreenArea(b.x + i.left, b.y + i.top, b.width - i.left - i.right, b.height - i.top - i.bottom)
        }
    }.getOrDefault(emptyList())
}
