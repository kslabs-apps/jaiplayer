package com.ks.jaiplayer.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * The built-in self-test is in DEV builds only (specs/self-test.md, D61 section 4): a production build is compiled from the stub
 * folder `src/desktopProd`, so no class of the test, and not the ks-utility helper behind it, is in it. This test runs in both
 * builds (`-PksVariant=dev` and not) and says which one it found.
 */
class SelfTestCompiledOutTest {
    private val devBuild = System.getProperty("ks.variant.dev") == "true"

    private fun present(name: String): Boolean = runCatching { Class.forName(name, false, javaClass.classLoader) }.isSuccess

    @Test
    fun theSelfTestIsCompiledIntoADevBuildAndOutOfAProductionBuild() {
        assertEquals(devBuild, KS_SELFTEST_ENABLED)
        for (name in listOf(
            "com.ks.jaiplayer.desktop.SelfTestRun",
            "com.ks.jaiplayer.desktop.SelfTestFlows",
            "com.ks.jaiplayer.desktop.UiTree",
            "com.ks.jaiplayer.desktop.FileSettingsStore",
            // The ks-utility helper behind it.
            "com.ks.utility.selftest.SelfTestResult",
            "com.ks.utility.selftest.LayoutAudit",
        )) assertEquals(devBuild, present(name), "$name in a ${if (devBuild) "DEV" else "production"} build")
    }

    @Test
    fun theGeneratedClipIsInADevBuildOnly() {
        assertEquals(devBuild, javaClass.getResource("/selftest/selftest-clip.mkv") != null)
        assertEquals(devBuild, javaClass.getResource("/selftest/previous-release.properties") != null)
    }

    @Test
    fun withoutTheVariableNothingIsStartedAndNoProcessIsPrepared() {
        // This test run has no KS_SELFTEST: both builds start the app as usual.
        assertNull(createSelfTestHooks())
        assertFalse(selfTestActive())
        // The test process itself is an accessory app (shared/build.gradle.kts): look only at what the call sets.
        val before = System.clearProperty("apple.awt.UIElement")
        try {
            prepareSelfTestProcess()
            assertNull(System.getProperty("apple.awt.UIElement"), "the process must not become an accessory app without a self-test run")
        } finally {
            before?.let { System.setProperty("apple.awt.UIElement", it) }
        }
    }
}
