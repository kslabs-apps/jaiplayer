package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.plugins.builtInPlugins
import com.ks.jaiplayer.settings.MemorySettingsStore
import kotlin.test.Test
import kotlin.test.assertNotNull

class PluginNamesTest {
    // issue: JP-009
    @Test fun everyBuiltInPluginNameComesFromTheLanguageFiles() {
        val plugins = builtInPlugins()
        for (p in plugins) assertNotNull(p.nameResource, "plugin ${p.id} has no language-file name, so Hindi shows it in English")
        // Settings builds its list from the same plugins, so the names reach it.
        val list = DesktopPlugins(MemorySettingsStore(), plugins, java.nio.file.Files.createTempDirectory("plugins").toFile()).plugins
        for (info in list) assertNotNull(info.nameResource, "${info.id} reaches Settings without its language-file name")
    }
}
