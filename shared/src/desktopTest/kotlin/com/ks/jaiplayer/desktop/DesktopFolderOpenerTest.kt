package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.player.FolderEntry
import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.player.FolderSource
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec 17 B point 8: desktop folder opening, external open, and drag-and-drop scan off the UI thread,
 * keep natural order and missing-path reporting, expose loading state, and cancel cleanly.
 */
class DesktopFolderOpenerTest {
    private class SlowTree(
        private val folders: Map<String, List<FolderEntry>?>,
        private val onList: (String) -> Unit = {},
    ) : FolderSource {
        override fun children(folderId: String): List<FolderEntry> {
            onList(folderId)
            return folders[folderId] ?: throw IOException("denied")
        }
    }

    private fun dir(id: String) = FolderEntry(id, id.substringAfterLast('/'), isFolder = true, isMedia = false, uri = "")
    private fun file(id: String) = FolderEntry(id, id.substringAfterLast('/'), isFolder = false, isMedia = true, uri = "file:///$id")

    @Test fun localFolderScanReturnsImmediatelyWithoutBlockingCallerThread() = runBlocking {
        val home = System.getProperty("user.home")
        val existing = File(home, "aiDevTest/jai-c/folder-tree")
        val createdTemp = !existing.isDirectory
        val root = if (existing.isDirectory) existing else kotlin.io.path.createTempDirectory("jp-tree").toFile().also { dir ->
            for (s in 1..4) for (e in 1..250) {
                File(dir, "Season $s/Episode $e.mp4").apply { parentFile.mkdirs(); writeText("x") }
            }
        }
        val ui = Executors.newSingleThreadExecutor()
        val io = Executors.newSingleThreadExecutor()
        val scope = CoroutineScope(SupervisorJob() + ui.asCoroutineDispatcher())
        try {
            val opener = DesktopFolderOpener(scope, io.asCoroutineDispatcher())
            val done = CompletableDeferred<FolderScan>()
            val t0 = System.nanoTime()
            opener.openFolder(root) { _, result -> done.complete(result) }
            val callerMs = (System.nanoTime() - t0) / 1_000_000.0
            println("AFTER_POINT8_CALLER_RETURN_MS=${"%.2f".format(callerMs)}")
            assertTrue(callerMs < 5.0, "openFolder must return immediately off the UI thread (took $callerMs ms)")

            val result = withTimeout(5_000) { done.await() }
            assertTrue(result is FolderScan.Complete && result.items.size == 1000, "got $result")
            assertEquals("Episode 2.mp4", result.items[1].title, "natural episode ordering preserved")
            assertFalse(opener.isScanning)
        } finally {
            scope.cancel(); ui.shutdownNow(); io.shutdownNow()
            if (createdTemp) root.deleteRecursively()
        }
    }

    @Test fun slowFolderDoesNotBlockCallerAndNewSelectionCancelsPrevious() = runBlocking {
        val enteredSlow = CountDownLatch(1)
        val releaseSlow = CountDownLatch(1)
        val slowTree = SlowTree(
            mapOf(
                "slow" to listOf(dir("slow/sub"), file("slow/a.mkv")),
                "slow/sub" to listOf(file("slow/sub/b.mkv")),
            ),
        ) { id ->
            if (id == "slow") {
                enteredSlow.countDown()
                releaseSlow.await(5, TimeUnit.SECONDS)
            }
        }
        val fastTree = SlowTree(mapOf("fast" to listOf(file("fast/film.mkv"))))

        val ui = Executors.newSingleThreadExecutor()
        val io = Executors.newFixedThreadPool(2)
        val scope = CoroutineScope(SupervisorJob() + ui.asCoroutineDispatcher())
        try {
            val opener = DesktopFolderOpener(scope, io.asCoroutineDispatcher())
            val delivered = mutableListOf<String>()
            val fastDone = CompletableDeferred<Unit>()

            val t0 = System.nanoTime()
            opener.openFolder(File("slow"), source = slowTree) { name, _ -> delivered += name }
            val blockMs = (System.nanoTime() - t0) / 1_000_000.0
            println("AFTER_POINT8_SLOW_CALLER_RETURN_MS=${"%.2f".format(blockMs)}")
            assertTrue(blockMs < 5.0, "slow scan must not block caller ($blockMs ms)")
            assertTrue(opener.isScanning)
            assertTrue(enteredSlow.await(5, TimeUnit.SECONDS))

            // Superseding scan cancels the stale one and clears isScanning only when it finishes.
            opener.openFolder(File("fast"), source = fastTree) { name, result ->
                delivered += name
                assertTrue(result is FolderScan.Complete && result.items.single().title == "film.mkv")
                fastDone.complete(Unit)
            }
            withTimeout(5_000) { fastDone.await() }
            releaseSlow.countDown()
            Thread.sleep(150)

            assertEquals(listOf("fast"), delivered, "stale slow scan must never deliver")
            assertFalse(opener.isScanning)
        } finally {
            scope.cancel(); ui.shutdownNow(); io.shutdownNow()
        }
    }

    @Test fun cancelClearsScanningStateAndDeliversNothing() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slowTree = SlowTree(mapOf("slow" to listOf(file("slow/a.mkv")))) {
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
        }
        val ui = Executors.newSingleThreadExecutor()
        val io = Executors.newSingleThreadExecutor()
        val scope = CoroutineScope(SupervisorJob() + ui.asCoroutineDispatcher())
        try {
            val opener = DesktopFolderOpener(scope, io.asCoroutineDispatcher())
            var delivered = false
            opener.openFolder(File("slow"), source = slowTree) { _, _ -> delivered = true }
            assertTrue(opener.isScanning)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            opener.cancel()
            assertFalse(opener.isScanning)
            release.countDown()
            Thread.sleep(150)
            assertFalse(delivered, "cancelled scan must not deliver")
        } finally {
            scope.cancel(); ui.shutdownNow(); io.shutdownNow()
        }
    }

    @Test fun expandMediaPathsHandlesMissingFilesAndFolders() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("jp-expand").toFile()
        try {
            val missing = File(root, "missing.mp4")
            val dir = File(root, "Season 1").apply { mkdirs() }
            File(dir, "E10.mkv").writeText("x")
            File(dir, "E2.mkv").writeText("x")
            File(dir, ".hidden.mkv").writeText("x")
            File(dir, "notes.txt").writeText("x")

            val kept: List<MediaRef> = expandMediaPaths(listOf(dir, missing), keepMissing = true)
            assertEquals(listOf("E2.mkv", "E10.mkv", "missing.mp4"), kept.map { it.title })

            val dropped: List<MediaRef> = expandMediaPaths(listOf(dir, missing), keepMissing = false)
            assertEquals(listOf("E2.mkv", "E10.mkv"), dropped.map { it.title })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun openPathsReturnsImmediatelyOnSlowFolder() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("jp-paths").toFile()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = SlowTree(mapOf(root.path to listOf(file("${root.path}/E1.mkv")))) {
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
        }
        val ui = Executors.newSingleThreadExecutor()
        val io = Executors.newSingleThreadExecutor()
        val scope = CoroutineScope(SupervisorJob() + ui.asCoroutineDispatcher())
        try {
            val opener = DesktopFolderOpener(scope, io.asCoroutineDispatcher())
            val done = CompletableDeferred<List<MediaRef>>()
            val t0 = System.nanoTime()
            opener.openPaths(listOf(root), keepMissing = true, source = slow) { done.complete(it) }
            val ms = (System.nanoTime() - t0) / 1_000_000.0
            assertTrue(ms < 5.0, "openPaths must return immediately ($ms ms)")
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            release.countDown()
            val items = withTimeout(5_000) { done.await() }
            assertEquals(listOf("E1.mkv"), items.map { it.title })
            assertFalse(opener.isScanning)
        } finally {
            scope.cancel(); ui.shutdownNow(); io.shutdownNow()
            root.deleteRecursively()
        }
    }
}
