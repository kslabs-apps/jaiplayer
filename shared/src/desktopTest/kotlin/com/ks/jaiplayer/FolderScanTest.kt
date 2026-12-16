package com.ks.jaiplayer

import com.ks.jaiplayer.player.FolderEntry
import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.player.FolderScanner
import com.ks.jaiplayer.player.FolderSource
import com.ks.jaiplayer.player.scanFolder
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.OpenProblem
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AST-037 (JP-039): a picked folder is searched on an I/O thread, a new pick replaces a running search, and an empty folder,
 * a partly unreadable one and an unreadable one are told apart. Natural order and the depth limit stay.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FolderScanTest {
    /** A tree of folders by ID: a folder's children, or null when the provider refuses to list it. */
    private class Tree(private val folders: Map<String, List<FolderEntry>?>, private val delay: (String) -> Unit = {}) : FolderSource {
        val listed = mutableListOf<String>()
        override fun children(folderId: String): List<FolderEntry> {
            delay(folderId)
            synchronized(listed) { listed += folderId }
            return folders[folderId] ?: throw IOException("denied")
        }
    }

    private fun dir(id: String, name: String = id.substringAfterLast('/')) = FolderEntry(id, name, true, false, "")
    private fun file(id: String, name: String = id.substringAfterLast('/'), media: Boolean = true) = FolderEntry(id, name, false, media, "content://t/$id")

    private val series = mapOf(
        "root" to listOf(dir("root/Season 10"), dir("root/Season 2"), file("root/notes.txt", media = false), dir("root/.hidden"), dir("root/Extras")),
        "root/Season 10" to listOf(file("root/Season 10/E1.mkv")),
        "root/Season 2" to listOf(file("root/Season 2/E10.mkv"), file("root/Season 2/E2.mkv")),
        "root/.hidden" to listOf(file("root/.hidden/secret.mkv")),
        "root/Extras" to null,
    )

    // issue: JP-039
    @Test fun aDeniedSubfolderMakesThePartialResultVisibleAndKeepsNaturalOrder() = runBlocking {
        val result = scanFolder(Tree(series), "root")
        assertTrue(result is FolderScan.Partial, "$result")
        assertEquals(listOf("E2.mkv", "E10.mkv", "E1.mkv"), result.items.map { it.title }, "Season 2 before Season 10, E2 before E10")
        assertEquals(1, result.unreadFolders)
    }

    // issue: JP-039
    @Test fun emptyCompleteAndFailedAreToldApart() = runBlocking {
        assertEquals(FolderScan.Complete(emptyList()), scanFolder(Tree(mapOf("root" to listOf(file("root/a.txt", media = false)))), "root"))
        assertEquals(FolderScan.Failed, scanFolder(Tree(mapOf("root" to null)), "root"))
        val full = scanFolder(Tree(series - "root/Extras" + ("root" to series.getValue("root")!!.filterNot { it.id == "root/Extras" })), "root")
        assertTrue(full is FolderScan.Complete && full.items.size == 3)
    }

    // issue: JP-039
    @Test fun theDepthLimitStays() = runBlocking {
        val deep = (0..6).associate { d -> "f$d" to listOf(dir("f${d + 1}"), file("f$d/e$d.mkv", "e$d.mkv")) } + ("f7" to emptyList())
        val result = scanFolder(Tree(deep), "f0", maxDepth = 2) as FolderScan.Complete
        assertEquals(listOf("e0.mkv", "e1.mkv", "e2.mkv"), result.items.map { it.title })
    }

    // issue: JP-039
    @Test fun aSlowProviderNeverBlocksTheCallerAndAReselectionWins() = runBlocking {
        val io = Executors.newFixedThreadPool(2)
        val ui = Executors.newSingleThreadExecutor()
        try {
            val release = CountDownLatch(1)
            val entered = CountDownLatch(1)
            val slow = Tree(series) { if (it == "root") { entered.countDown(); release.await(5, TimeUnit.SECONDS) } }
            val fast = Tree(mapOf("other" to listOf(file("other/Film.mkv"))))
            val scanner = FolderScanner(CoroutineScope(ui.asCoroutineDispatcher()), io.asCoroutineDispatcher())
            val results = mutableListOf<Pair<String, FolderScan>>()
            val done = CompletableDeferred<Unit>()
            val started = System.nanoTime()
            scanner.scan(slow, "root", name = { "Series" }) { n, r -> results += n to r }
            assertTrue((System.nanoTime() - started) < 1_000_000_000, "the pick returns at once while the provider is slow")
            assertTrue(entered.await(5, TimeUnit.SECONDS), "the slow provider is being asked")
            scanner.scan(fast, "other", name = { "Films" }) { n, r -> results += n to r; done.complete(Unit) }
            withTimeout(5_000) { done.await() }
            release.countDown()
            Thread.sleep(200)
            assertEquals(listOf("Films"), results.map { it.first }, "the stale search never delivers")
            assertEquals(listOf("root"), synchronized(slow.listed) { slow.listed.toList() }, "the replaced search stops before its next folder")
            assertEquals(listOf("Film.mkv"), (results.single().second as FolderScan.Complete).items.map { it.title })
        } finally {
            io.shutdownNow(); ui.shutdownNow()
        }
    }

    // issue: JP-039
    @Test fun cancellingStopsBetweenFoldersAndDeliversNothing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tree = Tree(series)
        val scanner = FolderScanner(TestScope(dispatcher), dispatcher)
        var delivered = false
        scanner.scan(tree, "root") { _, _ -> delivered = true }
        scanner.cancel()
        advanceUntilIdle()
        assertTrue(!delivered)
        assertTrue(tree.listed.isEmpty(), "no folder listed after cancelling")
    }

    private class Host : PlatformHost {
        override val formFactor = FormFactor.Phone
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    // issue: JP-039
    @Test fun anEmptyOrUnreadableFolderGetsItsMessageAndFoundFilesPlay() {
        val app = JaiPlayerState(FakeEngine(), Host(), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        val opened = mutableListOf<List<MediaRef>>()
        app.folderScanned("Movies", FolderScan.Complete(emptyList())) { opened += it }
        assertEquals(OpenProblem.FolderEmpty, app.openProblem); assertEquals("Movies", app.openProblemName)
        app.openProblem = null
        app.folderScanned("Movies", FolderScan.Failed) { opened += it }
        assertEquals(OpenProblem.FolderUnreadable, app.openProblem)
        app.openProblem = null
        app.folderScanned("Movies", FolderScan.Partial(emptyList(), 2)) { opened += it }
        assertEquals(OpenProblem.FolderUnreadable, app.openProblem, "nothing readable is not called empty")
        app.openProblem = null
        val found = listOf(MediaRef("content://t/a", "a.mkv"))
        app.folderScanned("Movies", FolderScan.Partial(found, 1)) { opened += it }
        app.folderScanned("Movies", FolderScan.Complete(found)) { opened += it }
        assertNull(app.openProblem)
        assertEquals(listOf(found, found), opened)
    }
}
