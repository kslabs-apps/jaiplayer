package com.ks.jaiplayer

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * JP-033 (owner D44, D45): every file Gradle downloads is checked against its SHA-256 in gradle/verification-metadata.xml, with
 * nothing trusted or ignored, and the Linux and Windows builds that CI uses are listed next to the macOS ones a Mac records
 * (specs/dependency-verification.md). Gradle itself stops the build on a missing or different checksum.
 */
class DependencyVerificationTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "gradle/verification-metadata.xml").exists() }
    private val metadata by lazy { File(root, "gradle/verification-metadata.xml").readText() }

    // issue: JP-033
    @Test fun everyDownloadIsCheckedBySha256WithNothingTrustedOrIgnored() {
        assertContains(metadata, "<verify-metadata>true</verify-metadata>")
        assertContains(metadata, "<verify-signatures>false</verify-signatures>")
        for (blanket in listOf("trusted-artifacts", "trusted-key", "ignored-keys", "<trust ", "<pgp ", "<md5 ", "<sha1 ")) {
            assertFalse(metadata.contains(blanket), "no $blanket in the verification metadata")
        }
        val sha256 = """<sha256 value="[0-9a-f]{64}"[^>/]*(/>|>\s*(<also-trust value="[0-9a-f]{64}"/>\s*)+</sha256>)"""
        val artifacts = Regex("""<artifact name="[^"]+">\s*($sha256\s*)+</artifact>""").findAll(metadata).count()
        assertTrue(artifacts > 500, "every artifact has a SHA-256 ($artifacts)")
        assertTrue(Regex("<artifact ").findAll(metadata).count() == artifacts, "no artifact without its SHA-256")
        // The plugins and ks-utility's included builds are covered as well as the libraries.
        for (needed in listOf("com.android.application", "org.jetbrains.kotlin", "org.jetbrains.compose", "net.java.dev.jna")) assertContains(metadata, "group=\"$needed")
    }

    // issue: JP-033
    @Test fun theLinuxAndWindowsBuildsOfPerSystemLibrariesAreListed() {
        val components = Regex("""<component group="([^"]+)" name="([^"]+)" version="([^"]+)">""").findAll(metadata).map { it.destructured.toList() }.toList()
        val mac = components.filter { (_, name, _) -> name.endsWith("-macos-arm64") }
        assertTrue(mac.isNotEmpty())
        for ((group, name, version) in mac) for (os in listOf("linux-x64", "windows-x64")) {
            val other = name.removeSuffix("-macos-arm64") + "-" + os
            assertTrue(components.contains(listOf(group, other, version)), "$group:$other:$version is listed for CI")
        }
        for ((_, name, version) in components.filter { (group, name, _) -> group == "com.android.tools.build" && name == "aapt2" }) {
            assertContains(metadata, "$name-$version-linux.jar")
        }
        assertTrue(File(root, "gradle/verification-other-os.init.gradle.kts").isFile)
    }

    // issue: JP-040
    @Test fun pluginFilesFromTheGradlePluginPortalAreTrustedByTheirOwnChecksum() {
        // Maven Central and the Gradle Plugin Portal serve different bytes for these files; a runner whose Central request
        // fails gets the Portal's copy, so both reviewed checksums are listed (and nothing else is trusted).
        for (marker in listOf(
            "org.jetbrains.compose.gradle.plugin-1.12.2.pom",
            "org.jetbrains.kotlin.jvm.gradle.plugin-2.4.21.pom",
            "org.jetbrains.kotlin.multiplatform.gradle.plugin-2.4.21.pom",
            "org.jetbrains.kotlin.plugin.compose.gradle.plugin-2.4.21.pom",
            "compose-gradle-plugin-1.12.2.module",
            "hot-reload-gradle-plugin-1.2.0.jar",
            "hot-reload-gradle-plugin-1.2.0.module",
        )) {
            val entry = Regex("""<artifact name="${Regex.escape(marker)}">(.*?)</artifact>""", RegexOption.DOT_MATCHES_ALL).find(metadata)
            assertTrue(entry != null, "$marker is listed")
            assertEquals(2, Regex("""[0-9a-f]{64}""").findAll(entry.groupValues[1]).count(), "$marker: Central's and the Portal's checksum")
        }
        assertEquals(7, Regex("<also-trust ").findAll(metadata).count(), "only the reviewed files have a second checksum")
        assertTrue(File(root, "gradle/verification-portal-first.init.gradle.kts").isFile)
    }
}
