package com.ks.jaiplayer.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.THEME_KEY
import com.ks.jaiplayer.ui.darkColors
import com.ks.jaiplayer.ui.lightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeModeSettingTest {
    @Test fun startsAsSystemDefaultAndOffersThreeChoices() {
        val theme = ThemeModeSetting(MemorySettingsStore())
        assertEquals("system", theme.selected)
        assertEquals(listOf("system", "light", "dark"), theme.choices)
    }

    @Test fun systemDefaultFollowsTheOsAndAChoiceDoesNot() {
        val theme = ThemeModeSetting(MemorySettingsStore())
        assertTrue(theme.isDark(true)); assertFalse(theme.isDark(false))
        theme.select("light")
        assertFalse(theme.isDark(true)); assertFalse(theme.isDark(false))
        theme.select("dark")
        assertTrue(theme.isDark(true)); assertTrue(theme.isDark(false))
    }

    @Test fun theChoiceIsSavedAndComesBackInTheNextRun() {
        val store = MemorySettingsStore()
        ThemeModeSetting(store).select("dark")
        assertEquals("dark", store.getString(THEME_KEY))
        assertEquals("dark", ThemeModeSetting(store).selected)
        ThemeModeSetting(store).select("system")
        assertEquals("system", ThemeModeSetting(store).selected)
    }

    @Test fun twoStoresKeepTheirOwnChoice() {
        val dev = MemorySettingsStore(); val prod = MemorySettingsStore()
        ThemeModeSetting(dev).select("light")
        assertNull(prod.getString(THEME_KEY))
        assertEquals("system", ThemeModeSetting(prod).selected)
    }

    @Test fun anUnknownSavedValueIsSystemDefault() {
        val store = MemorySettingsStore().apply { putString(THEME_KEY, "sepia") }
        assertEquals("system", ThemeModeSetting(store).selected)
    }

    private fun contrast(a: Color, b: Color): Double {
        val hi = maxOf(a.luminance(), b.luminance()) + 0.05; val lo = minOf(a.luminance(), b.luminance()) + 0.05
        return (hi / lo).toDouble()
    }

    @Test fun textIsReadableOnItsBackgroundInBothSchemes() {
        for ((name, c) in listOf("light" to lightColors, "dark" to darkColors)) {
            for ((pair, ratio) in listOf(
                "onBackground/background" to contrast(c.onBackground, c.background),
                "onSurface/surface" to contrast(c.onSurface, c.surface),
                "onSurfaceVariant/surfaceVariant" to contrast(c.onSurfaceVariant, c.surfaceVariant),
                "onSurfaceVariant/surfaceContainer" to contrast(c.onSurfaceVariant, c.surfaceContainer),
                "onSurfaceVariant/background" to contrast(c.onSurfaceVariant, c.background),
                "onPrimary/primary" to contrast(c.onPrimary, c.primary),
                "primary/background" to contrast(c.primary, c.background),
                "error/background" to contrast(c.error, c.background),
            )) assertTrue(ratio >= 4.5, "$name $pair is $ratio")
        }
    }
}
