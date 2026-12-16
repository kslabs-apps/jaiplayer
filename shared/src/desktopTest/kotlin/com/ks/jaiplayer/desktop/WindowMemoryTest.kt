package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.WidthClass
import com.ks.jaiplayer.ui.widthClassOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowMemoryTest {
    private val main = ScreenArea(0, 0, 1920, 1040)
    private val second = ScreenArea(1920, 0, 1280, 1000)

    // issue: JP-014
    @Test
    fun theFrameIsKeptAndComesBackExactly() {
        val store = MemorySettingsStore()
        val b = WindowBounds(200, 120, 630, 375, maximized = true)
        saveBounds(store, b)
        assertEquals(b, loadBounds(store))
        assertEquals(b, clampToScreens(b, listOf(main)))
    }

    // issue: JP-014
    @Test
    fun aWindowOnAMissingMonitorComesBackOnAScreenThatExists() {
        val onSecond = WindowBounds(2300, 100, 800, 600)
        val back = clampToScreens(onSecond, listOf(main))!!
        assertEquals(true, back.x >= 0 && back.x + back.width <= 1920)
        assertEquals(800, back.width)
        // With the monitor present it stays where it was.
        assertEquals(onSecond, clampToScreens(onSecond, listOf(main, second)))
    }

    // issue: JP-014
    @Test
    fun aTinyOrHugeFrameIsMadeUsable() {
        val tiny = clampToScreens(WindowBounds(0, 0, 100, 80), listOf(main))!!
        assertEquals(480, tiny.width); assertEquals(360, tiny.height)
        val huge = clampToScreens(WindowBounds(-500, -500, 9000, 9000), listOf(main))!!
        assertEquals(1920, huge.width); assertEquals(1040, huge.height)
        assertNull(clampToScreens(WindowBounds(0, 0, 800, 600), emptyList()))
    }

    // issue: JP-014
    @Test
    fun widthClassesFollowTheBoundaries() {
        assertEquals(WidthClass.Compact, widthClassOf(480f))
        assertEquals(WidthClass.Compact, widthClassOf(599.9f))
        assertEquals(WidthClass.Medium, widthClassOf(600f))
        assertEquals(WidthClass.Medium, widthClassOf(840f))
        assertEquals(WidthClass.Expanded, widthClassOf(841f))
    }
}
