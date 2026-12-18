package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The app is called JaiPlayer; everything an installed copy is found by keeps its first name, KS JaiPlayer (specs/names.md):
 * settings, plugins and permissions stay, and a new installer replaces the old program.
 */
class NamesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "ks-suite.json").exists() }
    private fun text(path: String) = File(root, path).text()
    private val suffix = if (DesktopVariant.isDev) " DEV" else ""

    // issue: JP-042
    @Test fun peopleSeeTheNewName() {
        assertEquals("JaiPlayer$suffix", DesktopVariant.appName)
        val name = "if (dev) \"JaiPlayer DEV\" else \"JaiPlayer\""
        assertContains(text("desktop/mac/build.gradle.kts"), "val appName = $name")
        assertContains(text("desktop/windows/build.gradle.kts"), "packageName = $name")
        assertContains(text("desktop/windows/build.gradle.kts"), "menuGroup = \"KS Labs\"")
        assertContains(text("build.gradle.kts"), "if (devVariant) \"JaiPlayer DEV\" else \"JaiPlayer\"")
        assertContains(text("ks-suite.json"), "\"name\": \"JaiPlayer\"")
        assertContains(text(".github/workflows/release.yml"), "\n      display-name: JaiPlayer\n")
        val shown = listOf("shared/src/commonMain/lang", "shared/play-listing/metadata").flatMap { dir -> File(root, dir).walkTopDown().filter { it.extension == "json" || it.extension == "txt" } }
        assertTrue(shown.size >= 8, "the language files and the store texts are read: ${shown.size}")
        for (file in shown + listOf("README.md", "README.hi.md", "PRIVACY.md").map { File(root, it) }) assertFalse("KS JaiPlayer" in file.text(), "$file still has the old name")
    }

    // issue: JP-042
    @Test fun anInstalledCopyKeepsItsSettingsPluginsAndDownloads() {
        assertEquals("KS JaiPlayer$suffix", DesktopVariant.supportDir().name, "the plugins folder")
        val windows = System.getProperty("os.name").startsWith("Windows")
        assertEquals(if (windows) "KS JaiPlayer$suffix" else "com.ks.jaiplayer" + if (DesktopVariant.isDev) ".dev" else "", DesktopVariant.cacheDir().name, "downloads, and the single-instance lock on Windows")
        assertEquals("com/ks/jaiplayer" + if (DesktopVariant.isDev) "-dev" else "", DesktopVariant.prefsNode)
        assertContains(text("desktop/windows/src/main/kotlin/com/ks/jaiplayer/windows/SingleInstance.kt"), "\"ks-jaiplayer-open-1\"", message = "a second launch reaches a running older version")
    }

    // issue: JP-042
    @Test fun anInstallerReplacesTheOldProgram() {
        assertContains(text("desktop/windows/build.gradle.kts"), "upgradeUuid = if (dev) \"b8e3c1d7-4f26-4a9e-8d05-7c2f9a61e4b0\" else \"5d0f2a4e-8a3b-4f7e-9c51-2b6f1e0c7a93\"")
        assertContains(text("desktop/mac/build.gradle.kts"), "bundleID = if (dev) \"com.ks.jaiplayer.dev\" else \"com.ks.jaiplayer\"")
        assertContains(text("shared/src/desktopMain/kotlin/com/ks/jaiplayer/desktop/DesktopUpdates.kt"), "bundleId = \"com.ks.jaiplayer\",", message = "the updater's app id")
        assertContains(text("build.gradle.kts"), "applicationId = \"com.ks.jaiplayer\"", message = "the phone and Google TV apps")
        val release = text(".github/workflows/release.yml")
        assertContains(release, "\n      app-name: ks-jaiplayer\n", message = "the release files' names")
        assertContains(release, "\n      renamed-from: \"KS JaiPlayer\"\n")
    }
}
