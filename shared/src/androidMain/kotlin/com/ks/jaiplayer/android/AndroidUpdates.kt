package com.ks.jaiplayer.android

import android.app.Activity
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.Screen
import com.ks.jaiplayer.update.appUpdater
import com.ks.utility.appupdate.UpdatePlatform
import com.ks.utility.appupdate.ui.AndroidUpdateInstall
import com.ks.utility.appupdate.ui.SharedAppUpdates
import java.lang.ref.WeakReference

/**
 * The process's one updater (AST-032): made by the first activity and kept, so a recreated activity gets the same one and
 * no activity is kept alive by it. The Play build makes none.
 */
object AndroidUpdates {
    private var updates: SharedAppUpdates? = null
    private var install: AndroidUpdateInstall? = null

    /** The state of the screen in front: an update is never shown over the player. */
    @Volatile private var front = WeakReference<JaiPlayerState>(null)

    /** The updater, with [activity] as the screen the system's windows open from. */
    fun obtain(activity: Activity, settings: SettingsStore, platform: UpdatePlatform): SharedAppUpdates {
        val installer = install ?: AndroidUpdateInstall(activity).also { install = it }
        installer.attach(activity)
        return updates ?: run {
            val app = activity.applicationContext
            val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "0.0.0"
            appUpdater(version, app.packageName.endsWith(".dev"), platform, settings, installer, { front.get()?.screen == Screen.Player })
                .also { updates = it }
        }
    }

    fun show(app: JaiPlayerState) {
        front = WeakReference(app)
    }
}
