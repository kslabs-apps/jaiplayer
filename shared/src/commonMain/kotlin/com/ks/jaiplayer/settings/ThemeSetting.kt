package com.ks.jaiplayer.settings

/**
 * The theme choice (System default, Light, Dark) as the shared interface sees it. The logic comes
 * from ks-utility's `utility-theme`, which is JVM-only, so each JVM platform wraps it
 * ([com.ks.jaiplayer.theme.ThemeModeSetting]); `commonMain` only holds the stored ids.
 */
interface ThemeSetting {
    /** The stored ids of the choices, in the order Settings lists them; empty when the app has no choice. */
    val choices: List<String>

    /** The id of the current choice. Read during composition: a change re-themes the app at once. */
    val selected: String

    fun select(id: String)

    /** Light or dark: the choice, or, for System default, [systemIsDark] (the OS, read live in Compose). */
    fun isDark(systemIsDark: Boolean): Boolean
}

/** No choice offered: always dark (previews and tests). */
object DarkOnlyTheme : ThemeSetting {
    override val choices: List<String> = emptyList()
    override val selected: String = "dark"
    override fun select(id: String) {}
    override fun isDark(systemIsDark: Boolean) = true
}

/** The settings key the theme choice is saved under. */
const val THEME_KEY = "theme"
