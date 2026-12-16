package com.ks.jaiplayer.windows

import com.ks.jaiplayer.desktop.DesktopConfig
import com.ks.utility.playbackengine.desktop.isWebLink
import com.ks.jaiplayer.desktop.runDesktopApp
import com.ks.utility.playbackengine.vlc.BundledVlc
import com.ks.utility.playbackengine.vlc.VlcLocation
import java.io.File
import java.util.Locale

/** Windows entry point: the file ("Open with") or web link to play comes as a command-line argument. */
fun main(args: Array<String>) {
    com.ks.jaiplayer.desktop.prepareSelfTestProcess()
    val files = com.ks.jaiplayer.desktop.commandLineFiles(args)
    val links = args.filter(::isWebLink)
    // A second launch passes its files and links to the running window and ends here.
    // A self-test run (DEV build, KS_SELFTEST=1) is its own instance and neither claims nor hands over (no files of the owner's DEV app are touched).
    if (!com.ks.jaiplayer.desktop.selfTestActive() && !SingleInstance.claim(files, links)) return
    // Swing parts (dialogs, the fallback folder chooser) take the Windows look.
    runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
    runDesktopApp(
        DesktopConfig(
            vlcLocations = vlcLocations(),
            systemLanguages = listOf(Locale.getDefault().toLanguageTag()),
            initialFiles = files,
            initialLinks = links,
            integration = WindowsIntegration(),
            folderPicker = FolderPicker::pick,
            ownMenuBar = true,
        ),
    )
}

/**
 * The libVLC bundled in the app. JAIPLAYER_VLC_PATH (a VLC folder, for diagnosis only) replaces it;
 * an installed VLC is never looked for. libVLC finds its "plugins" folder next to libvlc.dll.
 */
private fun vlcLocations(): List<VlcLocation> {
    val override = System.getenv("JAIPLAYER_VLC_PATH")?.takeIf { it.isNotBlank() }?.let(::File)
    return if (override != null) listOf(VlcLocation(override)) else listOfNotNull(BundledVlc.location())
}
