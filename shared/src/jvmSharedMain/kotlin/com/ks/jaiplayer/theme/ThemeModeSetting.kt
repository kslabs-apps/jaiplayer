package com.ks.jaiplayer.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.settings.THEME_KEY
import com.ks.jaiplayer.settings.ThemeSetting
import com.ks.utility.theme.ThemeMode
import com.ks.utility.theme.ThemePreference

/**
 * The theme choice kept in the app's [SettingsStore] (per OS user; DEV and PROD have their own
 * stores), with ks-utility's [ThemePreference] doing the work.
 */
class ThemeModeSetting(store: SettingsStore) : ThemeSetting {
    private val preference = ThemePreference(load = { store.getString(THEME_KEY) }, save = { store.putString(THEME_KEY, it) })

    override val choices: List<String> = ThemeMode.entries.map { it.storedValue }

    override var selected: String by mutableStateOf(preference.mode.storedValue)
        private set

    override fun select(id: String) {
        preference.set(ThemeMode.parse(id))
        selected = preference.mode.storedValue
    }

    override fun isDark(systemIsDark: Boolean) = ThemeMode.parse(selected).isDark(systemIsDark)
}
