package com.ks.jaiplayer.player

import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** One entry of a folder, as a document provider lists it. */
data class FolderEntry(val id: String, val name: String, val isFolder: Boolean, val isMedia: Boolean, val uri: String)

/** A tree of folders to search (Android: a document tree picked by the viewer). [children] may block and may throw. */
fun interface FolderSource {
    fun children(folderId: String): List<FolderEntry>
}

/** What a folder search found (AST-037): the three outcomes are told apart, so an incomplete list never looks complete. */
sealed interface FolderScan {
    /** Every folder was read; [items] may be empty. */
    data class Complete(val items: List<MediaRef>) : FolderScan

    /** Some folders could not be read (denied, gone, a provider error); [items] are what the others held. */
    data class Partial(val items: List<MediaRef>, val unreadFolders: Int) : FolderScan

    /** The chosen folder itself could not be read. */
    data object Failed : FolderScan
}

/**
 * Every video and audio file in the folder [rootId] of [source] and its subfolders down to [maxDepth], in episode order
 * (natural name order of the path: Season 2 before Season 10). Hidden entries are skipped. Cancellable between folders.
 */
suspend fun scanFolder(source: FolderSource, rootId: String, maxDepth: Int = 4): FolderScan {
    val found = mutableListOf<Pair<String, MediaRef>>()
    var unread = 0
    suspend fun walk(id: String, path: String, depth: Int, isRoot: Boolean): Boolean {
        coroutineContext.ensureActive()
        val children = try {
            source.children(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isRoot) unread++
            return false
        }
        for (entry in children) {
            if (entry.name.startsWith(".")) continue
            if (entry.isFolder) {
                if (depth < maxDepth) walk(entry.id, "$path${entry.name}/", depth + 1, isRoot = false)
            } else if (entry.isMedia) {
                found += "$path${entry.name}" to MediaRef(entry.uri, entry.name)
            }
        }
        return true
    }
    if (!walk(rootId, "", 0, isRoot = true)) return FolderScan.Failed
    val items = found.sortedWith(compareBy(naturalNameOrder) { it.first }).map { it.second }
    return if (unread > 0) FolderScan.Partial(items, unread) else FolderScan.Complete(items)
}

/**
 * Searches picked folders off the interface's thread (AST-037), one at a time: a new pick cancels the search still running,
 * and only the latest pick's result is delivered, on [scope]'s thread.
 */
class FolderScanner(private val scope: CoroutineScope, private val io: CoroutineDispatcher) {
    private var job: Job? = null
    private var latest = 0

    /** Whether a search is running (the interface stays usable meanwhile). */
    val isScanning: Boolean get() = job?.isActive == true

    /** Searches [rootId]; [name] (which may also ask the provider) is found on the I/O thread too. */
    fun scan(source: FolderSource, rootId: String, maxDepth: Int = 4, name: () -> String = { "" }, onResult: (String, FolderScan) -> Unit) {
        job?.cancel()
        val pick = ++latest
        job = scope.launch {
            val (found, result) = withContext(io) { runCatching(name).getOrDefault("") to scanFolder(source, rootId, maxDepth) }
            if (pick == latest) onResult(found, result)
        }
    }

    fun cancel() {
        latest++
        job?.cancel()
    }
}
