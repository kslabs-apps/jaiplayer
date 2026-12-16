package com.ks.jaiplayer.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class MediaFoldersTest {
    @Test fun foldersExpandInEpisodeOrder() {
        val dir = createTempDirTree()
        val names = collectMedia(listOf(dir)).map { it.relativeTo(dir).invariantSeparatorsPath }
        assertEquals(listOf("Season 1/E2.mkv", "Season 1/E10.mkv", "Season 2/E1.mp4"), names)
        dir.deleteRecursively()
    }

    // issue: JP-026
    @Test fun aMissingCommandLinePathIsKeptSoThePlayerCanSayItIsNotFound() {
        val missing = File(kotlin.io.path.createTempDirectory("gone").toFile(), "nothing.mp4")
        val args = arrayOf(missing.path, "https://example.com/v.mp4")
        assertEquals(listOf(missing), commandLineFiles(args))
        assertEquals(listOf(missing), withMissing(commandLineFiles(args)))
    }

    private fun createTempDirTree(): File {
        val dir = kotlin.io.path.createTempDirectory("series").toFile()
        listOf("Season 2/E1.mp4", "Season 1/E10.mkv", "Season 1/E2.mkv", "Season 1/notes.txt", ".hidden/E0.mkv", "Season 1/._E3.mkv")
            .forEach { File(dir, it).apply { parentFile.mkdirs(); writeText("x") } }
        return dir
    }
}
