package com.ks.jaiplayer.desktop

import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SnapshotPathsTest {
    @Test fun resolvesPicturesDirForMacAndWindows() {
        val mac = SnapshotPaths.picturesDir(userHome = "/Users/alex", userProfile = null, osName = "Mac OS X")
        assertEquals("/Users/alex/Pictures", mac.path.replace('\\', '/'))

        val win = SnapshotPaths.picturesDir(userHome = "/ignored", userProfile = "C:\\Users\\alex", osName = "Windows 11")
        assertEquals("C:/Users/alex/Pictures", win.path.replace('\\', '/'))
    }

    @Test fun buildsTimestampedNameAndAvoidsOverwrite() {
        val dir = Files.createTempDirectory("jai-snap-test").toFile()
        try {
            val now = Instant.parse("2026-12-27T10:15:30Z")
            val first = SnapshotPaths.nextSnapshotFile(dir, now = now, zone = ZoneOffset.UTC, createDir = true)
            assertEquals("JaiPlayer-20261227-101530.png", first.name)
            assertEquals(dir.path, first.parent)

            assertTrue(first.createNewFile())
            val second = SnapshotPaths.nextSnapshotFile(dir, now = now, zone = ZoneOffset.UTC)
            assertEquals("JaiPlayer-20261227-101530-1.png", second.name)
        } finally {
            dir.deleteRecursively()
        }
    }
}
