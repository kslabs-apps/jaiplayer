package com.ks.jaiplayer

import com.ks.jaiplayer.player.Playlist
import com.ks.jaiplayer.player.episodeListOf
import com.ks.jaiplayer.player.isSong
import com.ks.utility.playbackengine.player.MediaRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpisodesTest {
    private val film = MediaRef("file:///films/Film.mkv", "Film.mkv")
    private val song = MediaRef("file:///music/Song.FLAC", "Song.FLAC")

    @Test fun songsAreKnownByTheirNameOrAddress() {
        assertTrue(isSong(song))
        assertTrue(isSong(MediaRef("content://docs/document/primary%3AMusic%2Fa.mp3", "A")))
        assertTrue(isSong(MediaRef("http://host/a.m4a?token=x.mkv", "A")))
        assertFalse(isSong(film))
        assertFalse(isSong(MediaRef("http://host/stream", "Some film")))
    }

    @Test fun aSingleVideoHasNoList() = assertNull(episodeListOf(Playlist(listOf(film))))

    @Test fun aSingleSongIsAQueueOfOne() {
        val list = assertNotNull(episodeListOf(Playlist(listOf(song))))
        assertEquals(1, list.items.size)
        assertNotNull(list.items.single().song)
    }

    @Test fun onlyTheSoundFilesOfAMixedFolderAreSongs() {
        val list = assertNotNull(episodeListOf(Playlist(listOf(film, song), 1)))
        assertNull(list.items[0].song)
        assertNotNull(list.items[1].song)
        assertEquals(1, list.index)
    }

    // issue: JP-007
    @Test fun aLibraryAudioAddressIsASongWithoutAnExtension() {
        assertTrue(isSong(MediaRef("content://media/external/audio/media/42", "Monsoon Evening")))
        assertTrue(isSong(MediaRef("content://com.android.providers.media.documents/document/audio%3A42", "Monsoon Evening")))
        assertFalse(isSong(MediaRef("content://media/external/video/media/42", "Film")))
    }

    // issue: JP-007
    @Test fun aSongRenamedByItsTagsStaysASongInRecentAcrossRuns() {
        val store = com.ks.jaiplayer.settings.MemorySettingsStore()
        val uri = "content://some.provider/files/777"
        val opened = MediaRef(uri, "monsoon.mp3")
        com.ks.jaiplayer.plugins.recent.RecentFiles(store).add(opened)
        // The tags arrive: the same file is added again under its song name.
        com.ks.jaiplayer.plugins.recent.RecentFiles(store).add(MediaRef(uri, "Monsoon Evening"))
        assertTrue(isSong(MediaRef(uri, "Monsoon Evening")))
        assertEquals("content://some.provider/files/777", store.getString("recent.songs"))
    }
}
