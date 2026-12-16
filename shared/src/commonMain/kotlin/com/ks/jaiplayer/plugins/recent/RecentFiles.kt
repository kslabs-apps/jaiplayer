package com.ks.jaiplayer.plugins.recent

import com.ks.jaiplayer.player.KnownSongs
import com.ks.jaiplayer.player.PrivateLinks
import com.ks.jaiplayer.player.isSong
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.settings.writeChanges

/** The recently played files, newest first, kept in the app's settings. */
class RecentFiles(private val store: SettingsStore, private val max: Int = MAX_RECENT) {

    fun load(): List<MediaRef> {
        store.getString(SONGS_KEY)?.lineSequence()?.filter { it.isNotEmpty() && !PrivateLinks.isPrivate(it) }?.forEach(KnownSongs::add)
        val count = store.getString(COUNT_KEY)?.toIntOrNull()?.coerceIn(0, max) ?: 0
        val saved = (0 until count).mapNotNull { i ->
            val uri = store.getString("$PREFIX$i.uri") ?: return@mapNotNull null
            MediaRef(uri, store.getString("$PREFIX$i.title") ?: uri)
        }
        // Private stream links are never kept (AST-034): ones saved by an earlier version are removed on the first load.
        val kept = saved.filterNot { PrivateLinks.isPrivate(it.uri) }
        val songs = store.getString(SONGS_KEY)
        if (kept.size != saved.size || songs?.lineSequence()?.any(PrivateLinks::isPrivate) == true) save(kept)
        return kept
    }

    /** Puts [media] first; an entry for the same file moves rather than repeats. A private stream link is never added. */
    fun add(media: MediaRef): List<MediaRef> {
        if (PrivateLinks.isPrivate(media.uri)) return load()
        // A song named by its tags no longer shows what it is: remember it before the name changes.
        val before = load()
        if (isSong(media)) KnownSongs.add(media.uri)
        return save(withAdded(before, media, max))
    }

    fun remove(uri: String): List<MediaRef> = save(load().filterNot { it.uri == uri })

    fun clear(): List<MediaRef> = save(emptyList())

    /** Writes only the values that changed, in one batch (AST-036). */
    private fun save(list: List<MediaRef>): List<MediaRef> {
        val old = store.getString(COUNT_KEY)?.toIntOrNull() ?: 0
        val wanted = LinkedHashMap<String, String?>()
        list.forEachIndexed { i, m ->
            wanted["$PREFIX$i.uri"] = m.uri
            wanted["$PREFIX$i.title"] = m.title
        }
        for (i in list.size until old) {
            wanted["$PREFIX$i.uri"] = null
            wanted["$PREFIX$i.title"] = null
        }
        wanted[COUNT_KEY] = list.size.toString()
        wanted[SONGS_KEY] = list.filter { KnownSongs.contains(it.uri) && !PrivateLinks.isPrivate(it.uri) }.joinToString("\n") { it.uri }.ifEmpty { null }
        store.writeChanges(wanted)
        return list
    }

    companion object {
        const val MAX_RECENT = 20
        private const val PREFIX = "recent."
        private const val COUNT_KEY = "recent.count"
        private const val SONGS_KEY = "recent.songs"

        /** The list after playing [media]: it goes first, without duplicates, at most [max] long. */
        fun withAdded(list: List<MediaRef>, media: MediaRef, max: Int = MAX_RECENT): List<MediaRef> =
            (listOf(media) + list.filterNot { it.uri == media.uri }).take(max)
    }
}
