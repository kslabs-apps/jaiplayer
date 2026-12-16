package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/**
 * JP-019: a DEV .msi over an older build of the same version stopped with error 1638. scripts/msi-dev-upgrade.ps1 sets
 * the same-version flag (256) on the upgrade rows; Windows only, so here the wiring is checked, DEV builds only.
 */
class MsiDevUpgradeTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "scripts/msi-dev-upgrade.ps1").exists() }

    // issue: JP-019
    @Test
    fun theScriptSetsTheSameVersionFlagOnTheUpgradeRowsAndTheDevMsiRunsItOnly() {
        val script = File(root, "scripts/msi-dev-upgrade.ps1").text()
        assertContains(script, "-bor 256")
        assertContains(script, "-Check")
        // Two DEV builds of one version must not share jpackage's deterministic ProductCode (1638 otherwise).
        assertContains(script, "[guid]::NewGuid()")
        assertContains(script, "UPDATE ``Property`` SET ``Value``='${'$'}guid' WHERE ``Property``='ProductCode'")
        assertContains(script, "KsDevBuild")
        assertContains(script, "marker[0][0] -ne \$code[0][0]")
        // The same version is covered inclusively (flag 256), and the fixed UpgradeCode is not touched.
        assertContains(script, "-band 256")
        assertFalse(script.contains("SET ``Value``='${'$'}guid' WHERE ``Property``='UpgradeCode'"))
        val gradle = File(root, "desktop/windows/build.gradle.kts").text()
        assertContains(gradle, "scripts/msi-dev-upgrade.ps1")
        assertContains(gradle, "onlyIf { isDev && ")
    }
}
