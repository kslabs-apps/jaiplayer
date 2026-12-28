package com.ks.jaiplayer

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SystemBarsSyncTest {
    @Test fun homeDarkOnLightPhoneReappliesAcrossRotation() {
        val applied = mutableListOf<Boolean>()
        val posted = mutableListOf<() -> Unit>()
        val sync = SystemBarsSync(apply = { applied += it }, post = { posted += it })

        sync.onAppearanceChanged(true)
        assertEquals(listOf(true), applied)

        // Duplicate call with unchanged darkness is skipped.
        sync.onAppearanceChanged(true)
        assertEquals(listOf(true), applied)

        // Rotation triggers onConfigurationChanged without calling onAppearanceChanged.
        sync.onConfigurationChanged()
        assertEquals(listOf(true, true), applied)
        assertEquals(1, posted.size)
        posted.removeAt(0).invoke()
        assertEquals(listOf(true, true, true), applied)
    }

    @Test fun homeLightOnDarkPhoneReappliesAcrossRotation() {
        val applied = mutableListOf<Boolean>()
        val posted = mutableListOf<() -> Unit>()
        val sync = SystemBarsSync(apply = { applied += it }, post = { posted += it })

        sync.onAppearanceChanged(false)
        assertEquals(listOf(false), applied)

        sync.onAppearanceChanged(false)
        assertEquals(listOf(false), applied)

        sync.onConfigurationChanged()
        assertEquals(listOf(false, false), applied)
        assertEquals(1, posted.size)
        posted.removeAt(0).invoke()
        assertEquals(listOf(false, false, false), applied)
    }

    @Test fun playerFlowOnLightPhoneUsesLatestValueAfterTransitionToHome() {
        val applied = mutableListOf<Boolean>()
        val posted = mutableListOf<() -> Unit>()
        val sync = SystemBarsSync(apply = { applied += it }, post = { posted += it })

        // Light Home -> Player upright (darkScreen = true)
        sync.onAppearanceChanged(false)
        sync.onAppearanceChanged(true)
        assertEquals(listOf(false, true), applied)

        // Player rotated sideways, then back upright
        sync.onConfigurationChanged()
        posted.removeAt(0).invoke()
        sync.onConfigurationChanged()
        assertEquals(listOf(false, true, true, true, true), applied)
        assertEquals(1, posted.size)

        // Back to Light Home before the posted frame runs: posted frame must apply false, never stale true.
        sync.onAppearanceChanged(false)
        posted.removeAt(0).invoke()
        assertEquals(listOf(false, true, true, true, true, false, false), applied)
    }

    @Test fun configurationChangeBeforeFirstAppearanceDoesNothing() {
        val applied = mutableListOf<Boolean>()
        val posted = mutableListOf<() -> Unit>()
        val sync = SystemBarsSync(apply = { applied += it }, post = { posted += it })

        sync.onConfigurationChanged()
        assertTrue(applied.isEmpty())
        assertTrue(posted.isEmpty())
    }

    @Test fun mainActivityWiresSystemBarsWithoutShowingHiddenBars() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .first { File(it, "shared/src/androidMain/kotlin/com/ks/jaiplayer/android/MainActivity.kt").isFile }
        val src = File(root, "shared/src/androidMain/kotlin/com/ks/jaiplayer/android/MainActivity.kt").readText()
        assertTrue(src.contains("override fun onConfigurationChanged(newConfig: android.content.res.Configuration)"))
        assertTrue(src.contains("systemBars.onConfigurationChanged()"))
        assertTrue(src.contains("systemBars.onAppearanceChanged(darkScreen)"))

        val fnStart = src.indexOf("private fun applySystemBars(dark: Boolean)")
        assertTrue(fnStart >= 0, "applySystemBars must exist")
        val fnEnd = src.indexOf("\n    }", fnStart)
        val fnCode = src.substring(fnStart, fnEnd)
            .lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertTrue(fnCode.contains("isAppearanceLightStatusBars = !dark"))
        assertTrue(fnCode.contains("isAppearanceLightNavigationBars = !dark"))
        assertFalse(fnCode.contains("enableEdgeToEdge"), "applySystemBars must not call enableEdgeToEdge")
        assertFalse(fnCode.contains(".show("), "applySystemBars must not show hidden immersive bars")
    }
}
