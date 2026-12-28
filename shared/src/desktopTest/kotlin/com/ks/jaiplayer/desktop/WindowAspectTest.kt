package com.ks.jaiplayer.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.ks.jaiplayer.settings.MemorySettingsStore
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec 51 Part 1: window fits the film's displayed shape (SAR + rotation), stays inside the screen
 * and above MINIMUM_WINDOW, keeps drag ratio on both systems, restores Home on close and across
 * restart after a tall film, and restores the film frame after full screen.
 */
class WindowAspectTest {
    private val screen = ScreenArea(0, 0, 1920, 1080)
    private val home = WindowBounds(200, 120, 1120, 720)

    private fun assertRatio(expected: Double, bounds: WindowBounds, chromeHeight: Int = 0, tolerance: Double = 0.015) {
        val actual = bounds.width.toDouble() / (bounds.height - chromeHeight).toDouble()
        assertTrue(abs(actual - expected) <= tolerance * expected, "expected ratio $expected, got $actual for $bounds (chrome=$chromeHeight)")
    }

    @Test fun wide4by3TallRotatedAndNonSquarePixels() {
        // Wide 2.39:1 keeps longest side (1120) and shrinks height.
        val scope = VideoDisplayShape(2390, 1000)
        val wideBounds = fitWindowToVideo(home, scope, screen)
        assertEquals(1120, wideBounds.width)
        assertRatio(2.39, wideBounds)

        // 4:3 film keeps longest side (1120) and adjusts height to 840.
        val fourThree = VideoDisplayShape(1440, 1080)
        val fourThreeBounds = fitWindowToVideo(home, fourThree, screen)
        assertEquals(1120, fourThreeBounds.width)
        assertEquals(840, fourThreeBounds.height)

        // Tall 9:16 phone video keeps longest side as height (1120 clamped to screen 1080).
        val tall = VideoDisplayShape(1080, 1920)
        val tallBounds = fitWindowToVideo(home, tall, screen)
        assertEquals(1080, tallBounds.height)
        assertRatio(9.0 / 16.0, tallBounds)

        // Rotated 90° and 270° flip landscape dimensions into portrait.
        val rotated90 = VideoDisplayShape(1920, 1080, rotationDegrees = 90)
        assertRatio(9.0 / 16.0, fitWindowToVideo(home, rotated90, screen))
        val rotated270 = VideoDisplayShape(1920, 1080, rotationDegrees = 270)
        assertRatio(9.0 / 16.0, fitWindowToVideo(home, rotated270, screen))
        val rotated180 = VideoDisplayShape(1920, 1080, rotationDegrees = 180)
        assertRatio(16.0 / 9.0, fitWindowToVideo(home, rotated180, screen))

        // Non-square pixels (anamorphic 720x576 with SAR 64:45 -> 16:9).
        val anamorphic = VideoDisplayShape(720, 576, sarNum = 64, sarDen = 45)
        assertRatio(16.0 / 9.0, fitWindowToVideo(home, anamorphic, screen))
    }

    @Test fun tinyScreenAndBelowMinimumAllowBarsWhenForced() {
        val tinyScreen = ScreenArea(0, 0, 640, 480)
        val fittedTiny = fitWindowToVideo(home, VideoDisplayShape(1920, 1080), tinyScreen)
        assertTrue(fittedTiny.width <= tinyScreen.width && fittedTiny.height <= tinyScreen.height)
        assertTrue(fittedTiny.width >= 480 && fittedTiny.height >= 360)
        assertRatio(16.0 / 9.0, fittedTiny)

        // Ultra-wide film forced against MINIMUM_WINDOW height (360) stays >= 480x360.
        val ultraWide = VideoDisplayShape(4000, 1000)
        val minStart = WindowBounds(100, 100, 480, 360)
        val ultraFitted = fitWindowToVideo(minStart, ultraWide, ScreenArea(0, 0, 640, 480))
        assertTrue(ultraFitted.width >= 480 && ultraFitted.height >= 360)
        assertTrue(ultraFitted.width <= 640 && ultraFitted.height <= 480)
    }

    @Test fun sameShapeSettingOffAndExcludedModesChangeNothing() {
        val shape16by9 = VideoDisplayShape(1920, 1080)
        val alreadyFitted = WindowBounds(100, 100, 1280, 720)
        assertEquals(alreadyFitted, fitWindowToVideo(alreadyFitted, shape16by9, screen))

        val ctrl = DesktopWindowShapeController(initialHomeBounds = home)
        val first = ctrl.onVideoShape(home, shape16by9, screen, chromeHeight = 0, enabled = true, maximized = false, fullScreen = false, hasVideo = true, inPip = false)
        assertNotNull(first)
        // Next episode of the same shape produces zero resize.
        assertNull(ctrl.onVideoShape(first, VideoDisplayShape(1280, 720), screen, chromeHeight = 0, enabled = true, maximized = false, fullScreen = false, hasVideo = true, inPip = false))

        // Disabled, maximized, full screen, audio-only, PiP all leave bounds untouched.
        assertEquals(home, fitWindowToVideo(home, VideoDisplayShape(2390, 1000), screen, enabled = false))
        assertEquals(home, fitWindowToVideo(home, VideoDisplayShape(2390, 1000), screen, maximized = true))
        assertEquals(home, fitWindowToVideo(home, VideoDisplayShape(2390, 1000), screen, fullScreen = true))
        assertEquals(home, fitWindowToVideo(home, VideoDisplayShape(2390, 1000), screen, hasVideo = false))
        assertEquals(home, fitWindowToVideo(home, VideoDisplayShape(2390, 1000), screen, inPip = true))
    }

    @Test fun fullScreenRestoreCloseHomeAndRestartAfterTallFilm() {
        val store = MemorySettingsStore()
        val fitSetting = FitWindowSetting(store)
        assertTrue(fitSetting.isOn(), "default is ON")
        fitSetting.set(false)
        assertFalse(fitSetting.isOn())
        fitSetting.set(true)
        assertTrue(fitSetting.isOn())

        val ctrl = DesktopWindowShapeController(initialHomeBounds = home)
        val tallFilm = VideoDisplayShape(1080, 1920)
        val tallBounds = assertNotNull(
            ctrl.onVideoShape(home, tallFilm, screen, chromeHeight = 0, enabled = true, maximized = false, fullScreen = false, hasVideo = true, inPip = false),
        )
        assertTrue(tallBounds.width < tallBounds.height)

        // While watching the tall film, persisted bounds stay Home's wide frame so restart never opens narrow.
        val savedDuringFilm = ctrl.boundsToSave(tallBounds)
        saveBounds(store, savedDuringFilm)
        assertEquals(home, loadBounds(store))

        // Entering and leaving full screen restores the film's exact frame.
        val state = WindowState(size = DpSize(tallBounds.width.dp, tallBounds.height.dp), position = WindowPosition(tallBounds.x.dp, tallBounds.y.dp))
        val fs = FullScreenMemory()
        fs.enter(state)
        state.size = DpSize(1920.dp, 1080.dp)
        fs.leave(state)
        assertEquals(WindowPlacement.Floating, state.placement)
        assertEquals(DpSize(tallBounds.width.dp, tallBounds.height.dp), state.size)

        // Closing the film restores Home's original size and frees the aspect lock.
        assertEquals(home, ctrl.exitVideoMode())
        assertNull(ctrl.lockedAspectRatio)
    }

    @Test fun windowsDragSnappingExcludesChromeAcrossAllEdges() {
        val fw = 16
        val fh = 39 + 28 // title bar + Windows app menu bar
        val ratio = 16.0 / 9.0
        for (edge in SizingEdge.entries) {
            val proposed = WindowBounds(100, 100, 900, 700)
            val snapped = snapRectToAspectRatio(proposed, edge, ratio, fw, fh, screen = screen)
            val contentW = snapped.width - fw
            val contentH = snapped.height - fh
            val actual = contentW.toDouble() / contentH.toDouble()
            assertTrue(abs(actual - ratio) <= 0.02, "edge $edge ratio $actual != $ratio ($snapped)")
            assertTrue(snapped.width >= 480 && snapped.height >= 360)
        }
        // Anchors opposite corner when dragging Left / Top.
        val leftDrag = snapRectToAspectRatio(WindowBounds(200, 100, 800, 500), SizingEdge.Left, ratio, fw, fh)
        assertEquals(1000, leftDrag.x + leftDrag.width)
        val topDrag = snapRectToAspectRatio(WindowBounds(200, 100, 800, 500), SizingEdge.Top, ratio, fw, fh)
        assertEquals(600, topDrag.y + topDrag.height)
    }

    @Test fun headerReaderParsesRealMp4AndMkvRotationAndSar() {
        val hasFfmpeg = runCatching { ProcessBuilder("ffmpeg", "-version").start().waitFor() == 0 }.getOrDefault(false)
        if (!hasFfmpeg) return
        val dir = kotlin.io.path.createTempDirectory("jp-shape").toFile()
        try {
            fun make(name: String, vararg args: String): File {
                val out = File(dir, name)
                val cmd = listOf("ffmpeg", "-y", "-loglevel", "error") + args + out.path
                check(ProcessBuilder(cmd).inheritIO().start().waitFor() == 0) { "ffmpeg failed: $cmd" }
                return out
            }
            val wide = make("wide.mp4", "-f", "lavfi", "-i", "color=c=black:s=640x360:d=0.2", "-c:v", "libx264", "-pix_fmt", "yuv420p")
            val wideShape = assertNotNull(VideoShapeReader.read(wide))
            assertTrue(abs(wideShape.displayAspectRatio - (16.0 / 9.0)) < 0.02, "$wideShape")

            val rot90 = make("rot90.mp4", "-display_rotation:v:0", "90", "-i", wide.path, "-c", "copy")
            val rotShape = assertNotNull(VideoShapeReader.read(rot90))
            assertTrue(abs(rotShape.displayAspectRatio - (9.0 / 16.0)) < 0.02, "$rotShape")

            val mkv = make("sar.mkv", "-f", "lavfi", "-i", "color=c=black:s=360x288:d=0.2", "-vf", "setsar=64/45", "-c:v", "libx264", "-pix_fmt", "yuv420p")
            val mkvShape = assertNotNull(VideoShapeReader.read(mkv))
            assertTrue(abs(mkvShape.displayAspectRatio - (16.0 / 9.0)) < 0.03, "$mkvShape")

            // Regression (Page 53 repair #3): 720x576 anamorphic 16:9 MP4 must NOT double-multiply pasp onto tkhd.
            val palWide = make("pal16x9.mp4", "-f", "lavfi", "-i", "color=c=black:s=720x576:d=0.2", "-vf", "setsar=64/45", "-c:v", "libx264", "-pix_fmt", "yuv420p")
            val palWideShape = assertNotNull(VideoShapeReader.read(palWide))
            assertTrue(abs(palWideShape.displayAspectRatio - (16.0 / 9.0)) < 0.02, "expected ~16:9, got $palWideShape")
        } finally {
            dir.deleteRecursively()
        }
    }
}
