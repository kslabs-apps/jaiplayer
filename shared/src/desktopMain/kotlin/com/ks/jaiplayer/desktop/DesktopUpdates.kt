package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.update.appUpdater
import com.ks.utility.appupdate.DesktopInstaller
import com.ks.utility.appupdate.UpdatePlatform
import com.ks.utility.appupdate.ui.DesktopUpdateInstall
import com.ks.utility.appupdate.ui.SharedAppUpdates
import java.io.File

/** The running version: the packaged app and `run` pass it as -Djaiplayer.version (from the git tag). */
fun desktopAppVersion(): String = System.getProperty("jaiplayer.version")?.takeIf { it.isNotBlank() } ?: "0.0.0"

/** The updater of the desktop apps; null on a system it has no files for. [beforeQuit] saves and lets go of everything. */
fun desktopUpdater(settings: SettingsStore, isBusy: () -> Boolean, beforeQuit: () -> Unit): SharedAppUpdates? {
    val platform = UpdatePlatform.current() ?: return null
    val version = desktopAppVersion()
    val install = DesktopUpdateInstall(
        bundleId = "com.ks.jaiplayer", currentVersion = version, dir = File(DesktopVariant.cacheDir(), "update"),
        installer = DesktopInstaller(DesktopVariant.appName, beforeQuit),
    )
    return appUpdater(version, DesktopVariant.isDev, platform, settings, install, isBusy)
}
