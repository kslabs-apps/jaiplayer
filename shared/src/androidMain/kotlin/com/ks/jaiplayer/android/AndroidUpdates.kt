package com.ks.jaiplayer.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.update.GitHubUpdater
import com.ks.jaiplayer.update.InstallerHost
import com.ks.jaiplayer.update.OpenedOn
import com.ks.jaiplayer.update.SignedSums
import com.ks.jaiplayer.update.UpdateInstaller
import com.ks.jaiplayer.update.UpdaterOwner
import com.ks.utility.appupdate.UpdatePlatform
import java.io.File

/**
 * Hands the verified APK to the system installer through a FileProvider URI. It keeps the application, never an activity
 * (AST-032): the installer opens from the screen attached to [host] now, or from the application when none is.
 */
class AndroidInstaller(private val app: Context, private val host: InstallerHost<Activity>) : UpdateInstaller {
    override fun downloadDir() = File(app.cacheDir, "update")

    override fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    /** The attached screen if it is still alive, else the application (which needs a new task). */
    private fun starter(): Context = host.current()?.takeUnless { it.isFinishing || it.isDestroyed } ?: app

    override fun open(file: File, signed: SignedSums?): OpenedOn {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        starter().startActivity(intent)
        return OpenedOn.Android
    }

    override fun openPermissionSettings() {
        runCatching {
            starter().startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/**
 * The process's one GitHub updater (AST-032): made by the first activity, kept by the application, so a recreated activity
 * gets the same updater and schedule and no activity is kept alive by it. The Play and DEV builds make none.
 */
object AndroidUpdates {
    private val owner = UpdaterOwner<GitHubUpdater>()
    private val host = InstallerHost<Activity>()

    /** The updater for [activity], attached as the installer's screen; null when [enabled] is false. */
    fun obtain(activity: Activity, settings: SettingsStore, platform: UpdatePlatform, enabled: Boolean): GitHubUpdater? {
        val updater = owner.obtain(enabled) {
            val app = activity.applicationContext
            val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "0.0.0"
            GitHubUpdater(GitHubUpdater.REPO, version, platform, settings, AndroidInstaller(app, host)).also { it.start() }
        }
        if (updater != null) host.attach(activity)
        return updater
    }

    /** [activity] is destroyed: the installer no longer opens from it. */
    fun detach(activity: Activity) = host.detach(activity)
}
