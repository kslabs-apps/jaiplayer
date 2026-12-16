package com.ks.jaiplayer.player

import com.ks.utility.playbackengine.player.MediaRef

/** What a song file says about itself; every field is null where the file does not say. [art] is the cover picture (JPEG or PNG bytes). */
class SongTags(val title: String?, val artist: String?, val album: String?, val art: ByteArray? = null) {
    fun withoutArt() = if (art == null) this else SongTags(title, artist, album)

    companion object {
        /** A file read that said nothing: kept, so it is not read again. */
        val Empty = SongTags(null, null, null)
    }
}

/** Reads a song's tags on the platform (blocking, called off the interface thread); null when it cannot. [withArt] false skips the cover. */
fun interface TagReader {
    fun read(media: MediaRef, withArt: Boolean): SongTags?
}

/** A tag value worth showing: trimmed, not empty. */
fun cleanTag(value: String?): String? = value?.replace('\u0000', ' ')?.trim()?.takeIf { it.isNotEmpty() }
