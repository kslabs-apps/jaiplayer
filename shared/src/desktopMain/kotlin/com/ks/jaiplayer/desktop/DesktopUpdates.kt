package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.update.DevUpdateService
import com.ks.jaiplayer.update.GitHubUpdater
import com.ks.jaiplayer.update.OpenedOn
import com.ks.jaiplayer.update.SignedSums
import com.ks.jaiplayer.update.UpdateInstaller
import com.ks.jaiplayer.update.UpdateRefused
import com.ks.jaiplayer.update.UpdateService
import com.ks.utility.appupdate.UpdatePlatform
import com.ks.utility.appupdate.DesktopInstaller.Trust
import java.io.File
import com.ks.utility.appupdate.DesktopInstaller as Installer

/** The running version: the packaged app and `run` pass it as -Djaiplayer.version (from the git tag). */
fun desktopAppVersion(): String = System.getProperty("jaiplayer.version")?.takeIf { it.isNotBlank() } ?: "0.0.0"

/**
 * Where updates are downloaded, and ks-utility's desktop installer (`com.ks.utility.appupdate.
 * DesktopInstaller`), which first checks the release's signature against the suite's update keys. On macOS a signed update
 * replaces the app and opens it again; where it cannot, and for an unsigned release, the dmg is
 * opened and the app quits 6 s later so Finder can replace it. Windows starts the installer and
 * quits.
 */
class DesktopInstaller(
    beforeQuit: () -> Unit,
    private val trust: Trust = Trust("com.ks.jaiplayer", desktopAppVersion()),
    private val installer: Installer = Installer(DesktopVariant.appName, beforeQuit),
) : UpdateInstaller {
    override fun downloadDir(): File = File(DesktopVariant.cacheDir(), "update")

    override val checksSignature: Boolean get() = true

    override fun open(file: File, signed: SignedSums?): OpenedOn {
        if (signed == null) return opened(installer.open(file))
        return try {
            when (val result = installer.install(file, signed.sums, signed.signature, trust)) {
                Installer.Installation.Installing -> OpenedOn.MacInstalling
                is Installer.Installation.Handed -> handedOn(result.how, result.why)
            }
        } catch (e: Installer.RefusedException) {
            throw UpdateRefused(e)
        }
    }

    /** KU-038: when macOS quarantine remains, explain the hand-off before opening the disk image. */
    internal fun handedOn(how: Installer.Opened, why: Installer.Why): OpenedOn =
        if (why == Installer.Why.QUARANTINE_REMAINS) OpenedOn.MacQuarantined else opened(how)

    private fun opened(how: Installer.Opened) = when (how) {
        Installer.Opened.MAC -> OpenedOn.Mac
        Installer.Opened.WINDOWS -> OpenedOn.Windows
    }
}

fun desktopUpdater(settings: SettingsStore, beforeQuit: () -> Unit): UpdateService? {
    // A DEV build never offers production files (KS-Suite "DEV and PROD side by side"): it has the action, which says so.
    if (DesktopVariant.isDev) return DevUpdateService(desktopAppVersion())
    val platform = UpdatePlatform.current() ?: return null
    val installer = DesktopInstaller(beforeQuit)
    return GitHubUpdater(GitHubUpdater.REPO, desktopAppVersion(), platform, settings, installer).also { it.start() }
}

/**
 * Deletes the downloaded installers of this version and older at every start (JP-017, ks-utility KU-037), so the
 * 87 MB disk image of the version that now runs does not stay in the cache. An installer of a newer version stays.
 */
internal fun removeInstalledUpdates(dir: File, version: String): Int = com.ks.utility.appupdate.AppUpdate.removeInstalledDownloads(dir, version)
