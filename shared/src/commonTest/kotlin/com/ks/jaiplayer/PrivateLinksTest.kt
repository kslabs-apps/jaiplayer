package com.ks.jaiplayer

import com.ks.jaiplayer.player.PrivateLinks
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugins.recent.RecentFiles
import com.ks.jaiplayer.plugins.recent.RecentFilesPlugin
import com.ks.jaiplayer.plugins.resume.ResumePlugin
import com.ks.jaiplayer.plugins.resume.ResumePositions
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AST-034 (JP-037; owner, 2026-12-14: "Leave them out"): stream links that carry temporary access information play, but are
 * kept in memory only: never in Recent files or resume positions, and gone after a restart. Plain links and local files
 * keep today's behaviour; private records saved by an earlier version are removed on the first load.
 */
class PrivateLinksTest {
    /** A marker that must never reach a saved value. */
    private val marker = "SECRETMARKER7f3a9c"

    private val privateLinks = listOf(
        "https://cdn.example.com/v/film.mkv?token=$marker",
        "https://bucket.s3.amazonaws.com/film.mp4?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Signature=$marker",
        "http://192.168.1.20:8096/stream/42?t=$marker",
        "https://user:$marker@home.example/film.mkv",
        "https://home.example/film.mkv#access_token=$marker",
        "https://home.example/s/eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.$marker/master.m3u8",
        "https://home.example/play/${marker}0123456789abcdefABCDEF/index.m3u8",
        "rtsp://admin:$marker@camera.local/stream1",
    )
    private val plainLinks = listOf(
        "https://home.example/films/The Film (2019).mkv",
        "http://192.168.1.20:8096/live/channel1.m3u8",
        "https://home.example/Season%202/Episode%2010.mkv",
        "https://home.example/films/The_Lord_of_the_Rings_Extended_Edition_2001.mkv",
    )
    private val localFiles = listOf(
        "file:///Users/me/Movies/film.mkv",
        "file:///C:/Users/me/Videos/a%20b.mkv",
        "content://com.android.externalstorage.documents/tree/primary%3AMovies/document/primary%3AMovies%2Ffilm.mkv",
        "content://media/external/video/media/42?x=1",
        "C:\\Users\\me\\Videos\\film.mkv",
        "/Users/me/Movies/film.mkv",
    )

    // issue: JP-037
    @Test fun theClassifierKeepsSecretsOutAndLeavesPlainLinksAndFilesAlone() {
        for (link in privateLinks) assertTrue(PrivateLinks.isPrivate(link), link)
        for (link in plainLinks + localFiles) assertFalse(PrivateLinks.isPrivate(link), link)
        for (link in privateLinks) {
            val name = PrivateLinks.safeName(link).orEmpty()
            assertFalse(marker in name, "the safe name of $link is $name")
        }
        assertEquals("film.mkv", PrivateLinks.safeName("https://cdn.example.com/v/film.mkv?token=$marker"))
        // Messages and desktop links never show a private link's token as its name.
        val tokenPath = "https://home.example/play/${marker}0123456789abcdefABCDEF"
        assertEquals("home.example", PrivateLinks.shownName(MediaRef(tokenPath, "")))
        assertEquals("home.example", PrivateLinks.safeTitled(MediaRef(tokenPath, "${marker}0123456789abcdefABCDEF")).title)
        assertEquals("Film", PrivateLinks.safeTitled(MediaRef(privateLinks.first(), "Film")).title)
        assertEquals(plainLinks.first(), PrivateLinks.shownName(MediaRef(plainLinks.first(), "")))
        assertEquals("home.example", PrivateLinks.safeName("https://home.example/s/abc.def.ghi0123456789/${marker}0123456789abcdefABCDEF"))
    }

    private class Host : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    /** The app with the real Recent files and Resume plugins on [store], as after a start. */
    private fun app(store: SettingsStore, engine: FakeEngine, published: MutableList<List<String>> = mutableListOf()): JaiPlayerState {
        val plugins: List<JaiPlugin> = listOf(RecentFilesPlugin(), ResumePlugin(now = { 1_000L }, onChanged = { list -> published += list.map { it.uri } }))
        return JaiPlayerState(engine, Host(), store, listOf("en"), plugins, scope = CoroutineScope(Dispatchers.Unconfined)).also { it.openTimeoutMs = 100 }
    }

    // issue: JP-037
    @Test fun aPrivateLinkPlaysButIsNeverSavedAndIsGoneAfterARestart() = runBlocking {
        val store = MemorySettingsStore()
        val engine = FakeEngine()
        val published = mutableListOf<List<String>>()
        val app = app(store, engine, published)
        val secret = privateLinks.first()
        app.open(MediaRef(secret, "Film"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, positionMs = 0, durationMs = 5_400_000)
        engine.state.value = engine.state.value.copy(positionMs = 1_000)
        engine.state.value = engine.state.value.copy(positionMs = 1_200_000)
        assertEquals(secret, app.confirmedUri, "it played")
        app.onBackground() // reports the position, as leaving the app does
        app.closePlayer()
        // A plain link played next is kept as before.
        val plain = plainLinks.first()
        app.open(MediaRef(plain, "The Film"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, positionMs = 0, durationMs = 5_400_000)
        engine.state.value = engine.state.value.copy(positionMs = 2_000)
        engine.state.value = engine.state.value.copy(positionMs = 1_200_000)
        app.onBackground()
        // After a restart: only the plain link is there; the marker is in no saved value and was never published to the TV row.
        assertEquals(listOf(plain), RecentFiles(prefixed(store, "recent-files")).load().map { it.uri })
        assertEquals(listOf(plain), ResumePositions(prefixed(store, "resume")).load().map { it.uri })
        assertFalse(store.dump().any { marker in it }, "no saved value holds the link: ${store.dump()}")
        assertFalse(published.flatten().any { marker in it })
    }

    // issue: JP-037
    @Test fun privateRecordsSavedByAnEarlierVersionAreRemovedOnTheFirstLoad() {
        val recentStore = MemorySettingsStore()
        val resumeStore = MemorySettingsStore()
        // What 1.16.2 saved: a private link between two plain entries, a private song in the songs list.
        val saved = listOf(localFiles.first(), privateLinks[1], plainLinks.first())
        saved.forEachIndexed { i, uri -> recentStore.putString("recent.$i.uri", uri); recentStore.putString("recent.$i.title", uri) }
        recentStore.putString("recent.count", "3")
        recentStore.putString("recent.songs", privateLinks[2])
        saved.forEachIndexed { i, uri ->
            resumeStore.putString("pos.$i.uri", uri); resumeStore.putString("pos.$i.title", "t$i"); resumeStore.putString("pos.$i.at", "600000,5400000,$i")
        }
        resumeStore.putString("pos.count", "3")
        assertEquals(listOf(localFiles.first(), plainLinks.first()), RecentFiles(recentStore).load().map { it.uri })
        assertEquals(listOf(localFiles.first(), plainLinks.first()), ResumePositions(resumeStore).load().map { it.uri })
        assertFalse(recentStore.dump().any { marker in it }, "${recentStore.dump()}")
        assertFalse(resumeStore.dump().any { marker in it }, "${resumeStore.dump()}")
        // Ordinary local-file resume is kept.
        assertEquals(600_000, ResumePositions(resumeStore).get(localFiles.first())?.positionMs)
    }

    private fun prefixed(store: SettingsStore, plugin: String) = object : SettingsStore {
        override fun getString(key: String) = store.getString("plugin.$plugin.$key")
        override fun putString(key: String, value: String?) = store.putString("plugin.$plugin.$key", value)
    }
}
