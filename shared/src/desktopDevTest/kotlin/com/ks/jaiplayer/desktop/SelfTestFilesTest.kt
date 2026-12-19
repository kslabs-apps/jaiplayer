package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.plugin.PrefixedSettings
import com.ks.jaiplayer.plugins.resume.ResumePositions
import com.ks.utility.selftest.SelfTestSandbox
import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.NoSuchFileException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** DEV builds only (src/desktopDevTest): the files the self-test run puts in its folder, and the settings store it uses. */
class SelfTestFilesTest {
    @Test
    fun theRunHoldsTwoCopiesOfTheClipAndTheEarlierReleasesSettings() {
        SelfTestSandbox.create("ks-selftest-test-").use { box ->
            val files = SelfTestFiles.write(box)
            val a = File(java.net.URI(files.clipA.uri))
            val b = File(java.net.URI(files.clipB.uri))
            assertTrue(a.isFile && b.isFile && a != b)
            assertContentEquals(a.readBytes(), b.readBytes())
            // A Matroska file (EBML header) of a minute or more of small video: the generated clip, not an empty file.
            assertContentEquals(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()), a.readBytes().copyOf(4))
            assertTrue(a.length() in 20_000..400_000, "the clip is ${a.length()} bytes")
            val store = FileSettingsStore(files.settingsFile)
            assertEquals("hi", store.getString("language"))
            assertEquals("dark", store.getString("theme"))
            // The earlier release's list holds a link with a token: the app's own start drops it (U4), the seed holds it.
            assertEquals("2", store.getString("plugin.resume.pos.count"))
            assertEquals(listOf(files.earlierMovieUri), ResumePositions(PrefixedSettings(store, "plugin.resume.")).load().map { it.uri })
            assertEquals("1", store.getString("plugin.resume.pos.count"))
        }
        // The folder is gone with the run.
    }

    @Test
    fun theStoreWritesThroughAndReadsItBack() {
        SelfTestSandbox.create("ks-selftest-test-").use { box ->
            val file = box.resolve("s.properties").toFile()
            val store = FileSettingsStore(file)
            assertEquals(null, store.getString("a"))
            store.putString("a", "b c=d:e")
            store.putString("हिन्दी", "ok")
            assertEquals("b c=d:e", FileSettingsStore(file).getString("a"))
            assertEquals("ok", FileSettingsStore(file).getString("हिन्दी"))
            store.putString("a", null)
            assertEquals(null, FileSettingsStore(file).getString("a"))
            assertFalse(File(file.parentFile, "s.properties.tmp").exists(), "no temporary file is left")
            assertNotNull(FileSettingsStore(file).getString("हिन्दी"))
        }
    }

    // issue: JP-045
    @Test
    fun aFileThatIsRefusedForAMomentIsReplacedAndOneThatStaysRefusedIsAnError() {
        var tries = 0
        whileRefused { if (++tries < 3) throw AccessDeniedException("s.properties") }
        assertEquals(3, tries)
        assertFailsWith<AccessDeniedException> { whileRefused(limitMs = 50) { throw AccessDeniedException("s.properties") } }
        var others = 0
        assertFailsWith<NoSuchFileException> { whileRefused { others++; throw NoSuchFileException("s.properties") } }
        assertEquals(1, others, "only a refusal is tried again")
    }
}
