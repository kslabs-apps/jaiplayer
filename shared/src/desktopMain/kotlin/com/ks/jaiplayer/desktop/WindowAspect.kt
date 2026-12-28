package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.MIN_WINDOW_HEIGHT_DP
import com.ks.jaiplayer.ui.MIN_WINDOW_WIDTH_DP
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Displayed shape of a video frame after non-square pixels (SAR) and rotation are applied.
 */
internal data class VideoDisplayShape(
    val width: Int,
    val height: Int,
    val sarNum: Int = 1,
    val sarDen: Int = 1,
    val rotationDegrees: Int = 0,
) {
    private val normalizedRotation: Int = ((rotationDegrees % 360) + 360) % 360

    val isValid: Boolean
        get() = width > 0 && height > 0 && sarNum > 0 && sarDen > 0

    /** Width divided by height as shown on screen (SAR and 90°/270° rotation applied). */
    val displayAspectRatio: Double
        get() {
            if (!isValid) return 0.0
            val parWidth = width.toDouble() * sarNum.toDouble() / sarDen.toDouble()
            val rawHeight = height.toDouble()
            return if (normalizedRotation == 90 || normalizedRotation == 270) {
                rawHeight / parWidth
            } else {
                parWidth / rawHeight
            }
        }

    fun sameRatio(other: VideoDisplayShape?, tolerance: Double = ASPECT_TOLERANCE): Boolean {
        if (other == null || !isValid || !other.isValid) return false
        return abs(displayAspectRatio - other.displayAspectRatio) <= tolerance * max(displayAspectRatio, other.displayAspectRatio)
    }
}

internal const val ASPECT_TOLERANCE = 0.015

/** True when [current]'s content area (excluding [chromeHeight]) already matches [shape] within [tolerance]. */
internal fun sameContentShape(
    current: WindowBounds,
    shape: VideoDisplayShape,
    chromeHeight: Int = 0,
    tolerance: Double = ASPECT_TOLERANCE,
): Boolean {
    if (!shape.isValid) return false
    val contentH = (current.height - chromeHeight).coerceAtLeast(1)
    val currentRatio = current.width.toDouble() / contentH.toDouble()
    val target = shape.displayAspectRatio
    return abs(currentRatio - target) <= tolerance * max(currentRatio, target)
}

/**
 * Fits a normal floating window to [shape]'s displayed aspect ratio:
 * - keeps the longest side of the current content area, fits the other to the film;
 * - stays inside the usable [screen] (shrinking proportionally when needed);
 * - stays at or above [minWidth] × [minHeight] (allowing bars only when the minimum forces it);
 * - leaves the window unchanged when disabled, maximised, full screen, audio-only, or in PiP.
 */
internal fun fitWindowToVideo(
    current: WindowBounds,
    shape: VideoDisplayShape?,
    screen: ScreenArea,
    chromeHeight: Int = 0,
    minWidth: Int = MIN_WINDOW_WIDTH_DP,
    minHeight: Int = MIN_WINDOW_HEIGHT_DP,
    enabled: Boolean = true,
    maximized: Boolean = false,
    fullScreen: Boolean = false,
    hasVideo: Boolean = true,
    inPip: Boolean = false,
): WindowBounds {
    if (!enabled || maximized || fullScreen || !hasVideo || inPip || shape == null || !shape.isValid) {
        return current
    }
    if (sameContentShape(current, shape, chromeHeight)) {
        return current
    }
    val ratio = shape.displayAspectRatio
    val chrome = chromeHeight.coerceAtLeast(0)
    val currentContentH = (current.height - chrome).coerceAtLeast(1)
    val longest = max(current.width, currentContentH).toDouble()

    var contentW: Double
    var contentH: Double
    if (ratio >= 1.0) {
        contentW = longest
        contentH = longest / ratio
    } else {
        contentH = longest
        contentW = longest * ratio
    }

    val maxW = screen.width.coerceAtLeast(minWidth).toDouble()
    val maxContentH = (screen.height - chrome).coerceAtLeast((minHeight - chrome).coerceAtLeast(1)).toDouble()

    // Fit inside the usable screen proportionally while keeping the video shape.
    val shrink = minOf(1.0, maxW / contentW, maxContentH / contentH)
    contentW *= shrink
    contentH *= shrink

    // Respect MINIMUM_WINDOW: if the minimum forces a dimension up, try scaling the other side up
    // to preserve shape inside the screen; if that still cannot hold the shape, bars are allowed.
    val minContentH = (minHeight - chrome).coerceAtLeast(1).toDouble()
    if (contentW < minWidth) {
        val grow = minWidth / contentW
        contentW = minWidth.toDouble()
        contentH = (contentH * grow).coerceAtMost(maxContentH)
    }
    if (contentH < minContentH) {
        val grow = minContentH / contentH
        contentH = minContentH
        contentW = (contentW * grow).coerceAtMost(maxW)
    }

    val targetW = contentW.roundToInt().coerceIn(minWidth, screen.width.coerceAtLeast(minWidth))
    val targetH = (contentH.roundToInt() + chrome).coerceIn(minHeight, screen.height.coerceAtLeast(minHeight))

    val centerX = current.x + current.width / 2
    val centerY = current.y + current.height / 2
    val x = (centerX - targetW / 2).coerceIn(screen.x, (screen.x + screen.width - targetW).coerceAtLeast(screen.x))
    val y = (centerY - targetH / 2).coerceIn(screen.y, (screen.y + screen.height - targetH).coerceAtLeast(screen.y))
    return WindowBounds(x, y, targetW, targetH, maximized = false)
}

/**
 * The bounds that should be saved to disk so a tall phone film never leaves a narrow Home screen after restart.
 */
internal fun persistableWindowBounds(
    latest: WindowBounds,
    inVideoMode: Boolean,
    homeBounds: WindowBounds?,
): WindowBounds = if (inVideoMode && homeBounds != null) {
    homeBounds.copy(maximized = latest.maximized)
} else {
    latest
}

/** Windows `WM_SIZING` edge/corner codes (`WMSZ_*`). */
enum class SizingEdge(val win32Code: Int) {
    Left(1),
    Right(2),
    Top(3),
    TopLeft(4),
    TopRight(5),
    Bottom(6),
    BottomLeft(7),
    BottomRight(8);

    companion object {
        fun fromWin32(code: Int): SizingEdge? = entries.firstOrNull { it.win32Code == code }
    }
}

/**
 * Pure Win32 `WM_SIZING` snapping: keeps the content area (`width - frameW`) × (`height - frameH`)
 * at [ratio] while dragging any edge or corner, honoring [minWidth] × [minHeight] and staying inside [screen].
 */
fun snapRectToAspectRatio(
    proposed: WindowBounds,
    edge: SizingEdge,
    ratio: Double,
    frameWidth: Int,
    frameHeight: Int,
    minWidth: Int = MIN_WINDOW_WIDTH_DP,
    minHeight: Int = MIN_WINDOW_HEIGHT_DP,
    screen: ScreenArea? = null,
): WindowBounds {
    if (ratio <= 0.0) return proposed
    val fw = frameWidth.coerceAtLeast(0)
    val fh = frameHeight.coerceAtLeast(0)
    val minContentW = (minWidth - fw).coerceAtLeast(1).toDouble()
    val minContentH = (minHeight - fh).coerceAtLeast(1).toDouble()
    val maxW = screen?.width?.coerceAtLeast(minWidth)?.toDouble() ?: Double.MAX_VALUE
    val maxH = screen?.height?.coerceAtLeast(minHeight)?.toDouble() ?: Double.MAX_VALUE

    var contentW = (proposed.width - fw).coerceAtLeast(1).toDouble()
    var contentH = (proposed.height - fh).coerceAtLeast(1).toDouble()

    when (edge) {
        SizingEdge.Left, SizingEdge.Right -> contentH = contentW / ratio
        SizingEdge.Top, SizingEdge.Bottom -> contentW = contentH * ratio
        SizingEdge.TopLeft, SizingEdge.TopRight, SizingEdge.BottomLeft, SizingEdge.BottomRight -> {
            // Follow whichever axis changed more relative to the ratio.
            if (contentW / contentH > ratio) contentH = contentW / ratio else contentW = contentH * ratio
        }
    }

    if (contentW < minContentW) {
        contentW = minContentW
        contentH = contentW / ratio
    }
    if (contentH < minContentH) {
        contentH = minContentH
        contentW = contentH * ratio
    }
    if (contentW + fw > maxW) {
        contentW = (maxW - fw).coerceAtLeast(minContentW)
        contentH = (contentW / ratio).coerceAtLeast(minContentH)
    }
    if (contentH + fh > maxH) {
        contentH = (maxH - fh).coerceAtLeast(minContentH)
        contentW = (contentH * ratio).coerceAtLeast(minContentW)
    }

    val newW = (contentW.roundToInt() + fw).coerceAtLeast(minWidth)
    val newH = (contentH.roundToInt() + fh).coerceAtLeast(minHeight)

    val anchorRight = edge == SizingEdge.Left || edge == SizingEdge.TopLeft || edge == SizingEdge.BottomLeft
    val anchorBottom = edge == SizingEdge.Top || edge == SizingEdge.TopLeft || edge == SizingEdge.TopRight
    val newX = if (anchorRight) proposed.x + proposed.width - newW else proposed.x
    val newY = if (anchorBottom) proposed.y + proposed.height - newH else proposed.y
    return WindowBounds(newX, newY, newW, newH, proposed.maximized)
}

/**
 * Coordinates switching between the free Home window frame and a film-shaped video window frame,
 * keeping Home's size across film close and app restart.
 */
internal class DesktopWindowShapeController(initialHomeBounds: WindowBounds? = null) {
    /** Saved normal Home frame before entering video mode. */
    var homeBounds: WindowBounds? = initialHomeBounds
        private set

    var inVideoMode: Boolean = false
        private set

    var activeShape: VideoDisplayShape? = null
        private set

    /** The content aspect ratio currently locked on the window, or null when free. */
    val lockedAspectRatio: Double?
        get() = if (inVideoMode) activeShape?.displayAspectRatio?.takeIf { it > 0.0 } else null

    fun noteHomeBounds(bounds: WindowBounds) {
        if (!inVideoMode) {
            homeBounds = bounds.copy(maximized = false)
        }
    }

    /**
     * Decides the new window bounds (or null if unchanged) when a film's [shape] is known.
     */
    fun onVideoShape(
        current: WindowBounds,
        shape: VideoDisplayShape?,
        screen: ScreenArea,
        chromeHeight: Int,
        enabled: Boolean,
        maximized: Boolean,
        fullScreen: Boolean,
        hasVideo: Boolean,
        inPip: Boolean,
    ): WindowBounds? {
        if (!enabled || !hasVideo || shape == null || !shape.isValid || maximized || fullScreen || inPip) {
            if (!enabled || !hasVideo) {
                activeShape = null
                inVideoMode = false
            }
            return null
        }
        // Record the free Home frame only once on transition into video mode.
        if (!inVideoMode && homeBounds == null) {
            homeBounds = current.copy(maximized = false)
        }
        val sameAsActive = inVideoMode && shape.sameRatio(activeShape)
        activeShape = shape
        inVideoMode = true
        if (sameAsActive) return null
        val fitted = fitWindowToVideo(
            current = current,
            shape = shape,
            screen = screen,
            chromeHeight = chromeHeight,
            enabled = true,
            maximized = false,
            fullScreen = false,
            hasVideo = true,
            inPip = false,
        )
        return fitted.takeIf { it != current }
    }

    /** Leaves video mode and returns the Home bounds to restore (if any). */
    fun exitVideoMode(): WindowBounds? {
        val restore = if (inVideoMode) homeBounds else null
        inVideoMode = false
        activeShape = null
        return restore
    }

    /** Bounds to persist to Settings so a tall film never overwrites Home's restart frame. */
    fun boundsToSave(latest: WindowBounds): WindowBounds =
        persistableWindowBounds(latest, inVideoMode, homeBounds)
}

/** Desktop setting: "Fit window to video" (default ON). */
internal class FitWindowSetting(private val store: SettingsStore) {
    fun isOn(): Boolean = store.getString(KEY)?.let { it != "false" } ?: true

    fun set(on: Boolean) {
        store.putString(KEY, if (on) "true" else "false")
    }

    companion object {
        const val KEY = "window.fitToVideo"
    }
}

/**
 * Coordinates macOS `NSWindow.setContentAspectRatio:` requests across threads (Page 53 review points 1 & 2):
 * - keeps [askedRatio] (updated immediately under lock) separate from [appliedRatio] (updated after main thread runs);
 * - ignores stale queued requests so open-film → immediate-Home can never overwrite Home with the film's shape;
 * - clears [askedRatio] on failure so retrying the same ratio is never suppressed.
 */
class AspectRatioDispatcher(
    private val enqueue: (() -> Unit) -> Unit,
    private val apply: (Double?) -> Boolean,
) {
    private val lock = Any()
    private var hasAsked = false
    private var askedRatio: Double? = null
    private var appliedRatio: Double? = null
    private var generation = 0L

    fun request(ratio: Double?) {
        val target = ratio?.takeIf { it.isFinite() && it > 0.0 }
        val myGen: Long
        synchronized(lock) {
            if (hasAsked && target == askedRatio) return
            hasAsked = true
            askedRatio = target
            myGen = ++generation
        }
        enqueue {
            val shouldRun = synchronized(lock) { myGen == generation }
            if (!shouldRun) return@enqueue
            val ok = runCatching { apply(target) }.getOrDefault(false)
            synchronized(lock) {
                if (ok) {
                    appliedRatio = target
                } else if (myGen == generation) {
                    hasAsked = false
                    askedRatio = appliedRatio
                }
            }
        }
    }

    fun reset() {
        synchronized(lock) {
            generation++
            hasAsked = false
            askedRatio = null
            appliedRatio = null
        }
    }
}
