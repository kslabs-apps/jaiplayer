package com.ks.jaiplayer.desktop

import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.player.audioExtensions
import com.ks.jaiplayer.player.naturalNameOrder
import com.ks.jaiplayer.settings.SettingsStore
import java.io.File
import java.net.URI
import java.util.prefs.Preferences

/** The file types offered in the Open dialog (others can still be dropped or opened with the app). */
val mediaExtensions = setOf(
    "mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "flv", "mpg", "mpeg", "ts", "m2ts", "mts", "3gp", "ogv",
) + audioExtensions

val subtitleExtensions = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "smi")

fun isMediaFile(file: File) = file.isFile && file.extension.lowercase() in mediaExtensions && !file.name.startsWith(".")

/**
 * The video and audio files in [paths]: files as they are, folders searched with their
 * subfolders (a series with season folders). Folders come out in natural name order
 * (Season 2 before Season 10, Episode 9 before Episode 10); hidden files are skipped.
 */
fun collectMedia(paths: List<File>, maxDepth: Int = 4): List<File> = paths.flatMap { path ->
    if (path.isDirectory) {
        path.walkTopDown().maxDepth(maxDepth)
            .onEnter { !it.name.startsWith(".") || it == path }
            .filter(::isMediaFile)
            .sortedWith(compareBy(naturalNameOrder) { it.relativeTo(path).invariantSeparatorsPath })
            .toList()
    } else {
        listOf(path).filter { it.isFile }
    }
}


fun fileOf(media: MediaRef): File? = runCatching { File(URI(media.uri)) }.getOrNull()

/** The folder of [file], with the home folder shortened to `~`. */
fun shortLocation(file: File): String {
    val parent = file.absoluteFile.parent ?: return ""
    val home = System.getProperty("user.home")
    return if (parent.startsWith(home)) "~" + parent.removePrefix(home) else parent
}

/**
 * Settings in `java.util.prefs`: a plist in ~/Library/Preferences on macOS, the registry on Windows.
 *
 * Saving to disk (`flush`) happens off the caller's thread and once for many values (AST-036): a write asks for one flush on
 * [later], a [batch] asks once after all its writes, and a flush already asked for covers what comes before it runs. Values
 * are in memory at once, so reads see them; [flushNow] saves before the app quits.
 */
class PrefsSettingsStore(
    private val prefs: Preferences = Preferences.userRoot().node(DesktopVariant.prefsNode),
    private val flush: () -> Unit = { prefs.flush() },
    private val later: (Runnable) -> Unit = FLUSHER::execute,
) : SettingsStore {
    private val asked = java.util.concurrent.atomic.AtomicBoolean(false)
    private val depth = ThreadLocal.withInitial { 0 }

    override fun getString(key: String): String? = prefs.get(key, null)

    override fun putString(key: String, value: String?) {
        if (value == null) prefs.remove(key) else prefs.put(key, value.take(Preferences.MAX_VALUE_LENGTH))
        if (depth.get() == 0) askFlush()
    }

    override fun batch(block: () -> Unit) {
        depth.set(depth.get() + 1)
        try { block() } finally { depth.set(depth.get() - 1) }
        if (depth.get() == 0) askFlush()
    }

    private fun askFlush() {
        if (asked.compareAndSet(false, true)) later(Runnable { asked.set(false); runCatching { flush() } })
    }

    /** Saves everything now, on this thread (the app quits). */
    fun flushNow() {
        asked.set(false)
        runCatching { flush() }
    }

    private companion object {
        /** One background thread for every store's flushes; it never keeps the app alive. */
        val FLUSHER: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "settings-flush").apply { isDaemon = true }
        }
    }
}
