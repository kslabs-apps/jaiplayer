package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/**
 * JP-051: legacy JDK-17 static `app.jsa` archiving conflicted with Temurin 25 + `jbr-api-1.9.0.jar`
 * (`Sealed: true`) when launching JaiPlayer.app from a relocated path, throwing
 * `SecurityException: sealing violation: can't seal package com.jetbrains: already defined`.
 */
class NoLegacyAppCdsTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "desktop/mac/build.gradle.kts").exists() }

    // issue: JP-051
    @Test
    fun macPackagingAndConfigHaveNoLegacyAppJsaOrAppCds() {
        val appCdsGradle = File(root, "gradle/app-cds.gradle.kts").text()
        val macGradle = File(root, "desktop/mac/build.gradle.kts").text()
        val desktopApp = File(root, "shared/src/desktopMain/kotlin/com/ks/jaiplayer/desktop/DesktopApp.kt").text()
        val releaseBuild = File(root, "release-build.json").text()

        // Strip code comments before checking for legacy identifiers so explanatory notes don't trip the guard.
        fun codeOnly(gradle: String) = gradle.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")

        val appCdsCode = codeOnly(appCdsGradle)
        val macCode = codeOnly(macGradle)
        for (forbidden in listOf("app.jsa", "AppCds", "appCds", "JAIPLAYER_CDS_TRAIN", "SharedArchiveFile", "-Xshare")) {
            assertFalse(appCdsCode.contains(forbidden), "gradle/app-cds.gradle.kts must not contain $forbidden")
            assertFalse(macCode.contains(forbidden), "desktop/mac/build.gradle.kts must not contain $forbidden")
        }
        assertContains(appCdsCode, "stripOtherChipSkia")
        assertContains(appCdsCode, "tasks.names.contains(")
        assertContains(macCode, "class-sharing.gradle.kts")

        assertFalse(
            File(root, "shared/src/desktopMain/kotlin/com/ks/jaiplayer/desktop/AppCds.kt").exists(),
            "Legacy AppCds.kt must remain deleted",
        )
        assertFalse(desktopApp.contains("JAIPLAYER_CDS_TRAIN"), "DesktopApp.kt must not contain JAIPLAYER_CDS_TRAIN")
        assertFalse(releaseBuild.contains("appCds"), "release-build.json must not invoke legacy appCds tasks")
        assertContains(releaseBuild, ":desktop:mac:vlcPluginCacheRelease")
        assertContains(releaseBuild, ":desktop:mac:vlcPluginCache")

        // When a built macOS app image is present, verify its launcher cfg and contents omit app.jsa.
        for (cfgRel in listOf(
            "desktop/mac/build/compose/binaries/main-release/app/JaiPlayer.app/Contents/app/JaiPlayer.cfg",
            "desktop/mac/build/compose/binaries/main/app/JaiPlayer DEV.app/Contents/app/JaiPlayer DEV.cfg",
        )) {
            val cfg = File(root, cfgRel)
            if (cfg.isFile) {
                val text = cfg.text()
                assertFalse(text.contains("app.jsa"), "$cfgRel must not reference app.jsa")
                assertFalse(text.contains("SharedArchiveFile"), "$cfgRel must not set SharedArchiveFile")
                assertFalse(text.contains("-Xshare"), "$cfgRel must not set -Xshare")
                assertFalse(File(cfg.parentFile, "app.jsa").exists(), "app.jsa must not exist beside $cfgRel")
            }
        }
    }
}
