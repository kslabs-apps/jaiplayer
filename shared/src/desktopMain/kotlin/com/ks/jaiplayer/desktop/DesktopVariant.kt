package com.ks.jaiplayer.desktop

import java.io.File

/**
 * Production or DEV (KS-Suite release-cycle.md, "DEV and PROD side by side"). A DEV build
 * (`-PksVariant=dev`, which passes `-Djaiplayer.variant=dev`) installs next to the production app
 * and never touches it: its own name, settings, folders and single-instance lock, and no updater.
 */
object DesktopVariant {
    val isDev: Boolean = System.getProperty("jaiplayer.variant") == "dev"

    /** The name people see: the app, the window and the Dock or taskbar. */
    val appName: String = if (isDev) "JaiPlayer DEV" else "JaiPlayer"

    /** The data folders keep the app's first name, so plugins and downloads stay after the rename (specs/names.md). */
    internal val dataDirName: String = if (isDev) "KS JaiPlayer DEV" else "KS JaiPlayer"

    /** The `java.util.prefs` node for settings, recent files and resume positions. */
    val prefsNode: String = if (isDev) "com/ks/jaiplayer-dev" else "com/ks/jaiplayer"

    private val home: String get() = System.getProperty("user.home")
    private val windows: Boolean get() = System.getProperty("os.name").startsWith("Windows")

    /** macOS `~/Library/Application Support/<dataDirName>`, Windows `%APPDATA%\<dataDirName>`. */
    fun supportDir(): File =
        File(if (windows) System.getenv("APPDATA") ?: home else "$home/Library/Application Support", dataDirName)

    /** macOS `~/Library/Caches/com.ks.jaiplayer[.dev]`, Windows `%LOCALAPPDATA%\<dataDirName>`. */
    fun cacheDir(): File =
        if (windows) File(System.getenv("LOCALAPPDATA") ?: home, dataDirName)
        else File(home, "Library/Caches/com.ks.jaiplayer" + if (isDev) ".dev" else "")
}
