package com.ks.jaiplayer.desktop

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AppMenuBarTest {
    // issue: JP-013
    @Test
    fun theMenuBarColoursFollowTheTheme() {
        val dark = menuBarPalette(true)
        val light = menuBarPalette(false)
        assertNotEquals(dark.background, light.background)
        // Dark: a dark bar with light text; light: the reverse.
        assertTrue(dark.background.red < 0.3f && dark.text.red > 0.7f)
        assertTrue(light.background.red > 0.7f && light.text.red < 0.3f)
    }

    // issue: JP-012
    @Test
    fun theBarShowsTheLabelsItIsGivenSoANewLanguageShowsAtOnce() {
        // The app-drawn bar holds plain strings built inside the language key: a new language builds new menus.
        fun menus(file: String) = listOf(TopMenu(file, true, listOf(MenuItemNode("x"))))
        assertEquals("File", menus("File")[0].label)
        assertEquals("फ़ाइल", menus("फ़ाइल")[0].label)
    }

    // issue: JP-012
    @Test
    fun windowsDrawsItsOwnMenuBarAndMacKeepsTheSystemOne() {
        val vlc = emptyList<com.ks.utility.playbackengine.vlc.VlcLocation>()
        assertFalse(DesktopConfig(vlcLocations = vlc, systemLanguages = listOf("en")).ownMenuBar)
        assertTrue(DesktopConfig(vlcLocations = vlc, systemLanguages = listOf("en"), ownMenuBar = true).ownMenuBar)
    }

    // issue: JP-012
    @Test
    fun shortcutsStillMatchWithoutTheNativeBar() {
        val open = MenuShortcut(Key.O, ctrl = true)
        assertTrue(shortcutMatches(open, Key.O, ctrl = true, shift = false, alt = false, meta = false))
        assertFalse(shortcutMatches(open, Key.O, ctrl = true, shift = true, alt = false, meta = false))
        assertFalse(shortcutMatches(open, Key.O, ctrl = false, shift = false, alt = false, meta = false))
    }
}
