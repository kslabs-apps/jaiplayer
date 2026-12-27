package com.ks.jaiplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ks.jaiplayer.player.FolderEntry
import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.player.FolderSource
import com.ks.utility.playbackengine.desktop.fileUri
import com.ks.utility.playbackengine.desktop.mediaRefOf
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.player.audioExtensions
import com.ks.jaiplayer.player.naturalNameOrder
import com.ks.jaiplayer.player.scanFolder
import com.ks.jaiplayer.settings.SettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.prefs.Preferences
import kotlin.coroutines.coroutineContext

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

/** Local filesystem tree backed by [FolderSource], reusing [scanFolder] so desktop scans stay cancellable and report unreadable folders. */
internal class FileFolderSource : FolderSource {
    override fun children(folderId: String): List<FolderEntry> {
        val dir = File(folderId)
        val listed = dir.listFiles() ?: throw IOException("Cannot read $folderId")
        return listed.map { child ->
            FolderEntry(
                id = child.path,
                name = child.name,
                isFolder = child.isDirectory,
                isMedia = isMediaFile(child),
                uri = fileUri(child),
            )
        }
    }
}

/**
 * Expands [paths] (files, folders, and optionally missing paths) off the UI thread.
 * Folders reuse [scanFolder] for natural order, hidden-file skipping, and cooperative cancellation.
 */
internal suspend fun expandMediaPaths(
    paths: List<File>,
    keepMissing: Boolean = false,
    maxDepth: Int = 4,
    source: FolderSource = FileFolderSource(),
): List<MediaRef> = buildList {
    for (path in paths) {
        coroutineContext.ensureActive()
        when {
            !path.exists() -> if (keepMissing) add(mediaRefOf(path))
            path.isDirectory -> when (val result = scanFolder(source, path.path, maxDepth)) {
                is FolderScan.Complete -> addAll(result.items)
                is FolderScan.Partial -> addAll(result.items)
                FolderScan.Failed -> Unit
            }
            path.isFile -> add(mediaRefOf(path))
        }
    }
}

/**
 * Runs desktop folder and path scans off the UI thread with latest-wins cancellation and an observable [isScanning] flag.
 */
internal class DesktopFolderOpener(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    var isScanning by mutableStateOf(false)
        private set

    private var job: Job? = null
    private var latest = 0

    fun openFolder(
        folder: File,
        source: FolderSource = FileFolderSource(),
        maxDepth: Int = 4,
        onResult: (String, FolderScan) -> Unit,
    ) {
        job?.cancel()
        val pick = ++latest
        isScanning = true
        job = scope.launch {
            try {
                val (name, result) = withContext(io) { folder.name to scanFolder(source, folder.path, maxDepth) }
                if (pick == latest) onResult(name, result)
            } finally {
                if (pick == latest) isScanning = false
            }
        }
    }

    fun openPaths(
        paths: List<File>,
        keepMissing: Boolean,
        source: FolderSource = FileFolderSource(),
        maxDepth: Int = 4,
        onResult: (List<MediaRef>) -> Unit,
    ) {
        job?.cancel()
        val pick = ++latest
        isScanning = true
        job = scope.launch {
            try {
                val items = withContext(io) { expandMediaPaths(paths, keepMissing, maxDepth, source) }
                if (pick == latest) onResult(items)
            } finally {
                if (pick == latest) isScanning = false
            }
        }
    }

    fun cancel() {
        latest++
        job?.cancel()
        isScanning = false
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
