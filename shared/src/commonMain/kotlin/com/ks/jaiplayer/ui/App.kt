package com.ks.jaiplayer.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.app_name
import com.ks.jaiplayer.resources.common_close
import com.ks.jaiplayer.resources.error_cannot_open
import com.ks.jaiplayer.resources.error_folder_empty
import com.ks.jaiplayer.resources.error_folder_unreadable
import com.ks.jaiplayer.resources.error_not_found
import com.ks.utility.appupdate.ui.UpdatePopup
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.Modifier

/** The whole app, the same on every platform; the platform only supplies [JaiPlayerState]. */
@Composable
fun JaiPlayerApp(app: JaiPlayerState) {
    ProvideLanguage(app.language) {
        // The player is always dark, like any video screen (its controls are white on the picture);
        // the other screens follow the theme choice, and System default follows the OS live.
        val inPlayer = app.screen == Screen.Player
        val dark = inPlayer || app.host.theme.isDark(isSystemInDarkTheme())
        JaiTheme(app.host.formFactor, dark, app.host.systemColors(dark).takeIf { !inPlayer }) {
            val saveableStateHolder = rememberSaveableStateHolder()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (app.screen) {
                    Screen.Home -> saveableStateHolder.SaveableStateProvider("home") { HomeScreen(app) }
                    Screen.Player -> Player(app)
                }
                val library = app.host.library
                val mode = app.browse
                if (library != null && mode != null && app.screen == Screen.Home) {
                    saveableStateHolder.SaveableStateProvider("browser-${mode.name}") {
                        MediaBrowser(
                            library = library,
                            mode = mode,
                            state = app.browserState,
                            onFile = { app.browsed(listOf(it)) },
                            onFolder = app::browsed,
                            onClose = { app.browse = null },
                        )
                    }
                }
                if (app.showSettings) SettingsDialog(app)
                app.updates?.let { UpdatePopup(it, stringResource(Res.string.app_name)) }
                app.openProblem?.let { problem ->
                    AlertDialog(
                        onDismissRequest = { app.openProblem = null },
                        modifier = Modifier.tvSafeArea(),
                        text = {
                            Text(
                                when (problem) {
                                    OpenProblem.NotFound -> stringResource(Res.string.error_not_found, app.openProblemName)
                                    OpenProblem.CannotPlay -> stringResource(Res.string.error_cannot_open, app.openProblemName)
                                    OpenProblem.FolderEmpty -> stringResource(Res.string.error_folder_empty, app.openProblemName)
                                    OpenProblem.FolderUnreadable -> stringResource(Res.string.error_folder_unreadable, app.openProblemName)
                                },
                            )
                        },
                        confirmButton = { TextButton(onClick = { app.openProblem = null }) { Text(stringResource(Res.string.common_close)) } },
                    )
                }
            }
        }
    }
}
