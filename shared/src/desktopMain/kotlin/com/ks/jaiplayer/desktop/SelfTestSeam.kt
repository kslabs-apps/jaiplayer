package com.ks.jaiplayer.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowState
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.utility.playbackengine.player.PlayerEngine
import java.awt.Frame
import java.io.File

/**
 * The seam of the built-in self-test (specs/self-test.md, D61). The test itself is compiled only into DEV builds
 * (`-PksVariant=dev`, source folder `src/desktopDev`); a production build gets `src/desktopProd`, whose
 * [createSelfTestHooks] returns null, so it holds no test code and ignores `KS_SELFTEST`.
 */
internal interface SelfTestHooks {
    /** The settings of the run: a file in the run's own temporary folder, seeded as an earlier release left them. */
    val settings: SettingsStore

    /** The plugins folder of the run, so the user's own folder is never read or made. */
    val pluginsFolder: File

    /** The window exists and is not on screen yet; it is shown when this returns. */
    suspend fun beforeShow(window: Frame)

    /** Runs the flows once the window is shown, reports the result and ends the process. */
    @Composable
    fun Drive(scene: SelfTestScene)
}

/** What the flows drive: the real state, engine and window of the running app. */
internal class SelfTestScene(
    val app: JaiPlayerState,
    val engine: PlayerEngine,
    val window: ComposeWindow,
    val windowState: WindowState,
    /** Saves, stops and frees what the app holds (the engine's open files), so the run's folder can be removed. */
    val release: () -> Unit,
)
