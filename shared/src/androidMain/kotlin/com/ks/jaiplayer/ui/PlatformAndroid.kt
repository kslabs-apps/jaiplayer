package com.ks.jaiplayer.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import com.ks.utility.playbackengine.player.MediaRef
import java.util.Locale

/** Android has no drag and drop of files into a full-screen player. */
actual fun Modifier.mediaDropTarget(onDrop: (List<MediaRef>) -> Unit): Modifier = this

@Composable
actual fun ProvideLanguage(language: String, content: @Composable () -> Unit) {
    // The chosen language is applied to this subtree without changing the system setting.
    // Compose resources read the JVM default locale as well as LocalConfiguration, so both are
    // set, and key() recomposes everything so strings already on screen change too.
    val base = LocalConfiguration.current
    val configuration = remember(base, language) {
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        Configuration(base).apply { setLocale(locale) }
    }
    CompositionLocalProvider(LocalConfiguration provides configuration) { key(language) { content() } }
}
