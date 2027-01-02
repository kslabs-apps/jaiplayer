package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Guards MainActivity lifecycle invariants that require an Android Activity instance to exercise directly.
 */
class MainActivityLifecycleTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "shared/src/androidMain/kotlin/com/ks/jaiplayer/android/MainActivity.kt").exists() }

    private fun mainActivitySource(): String =
        File(root, "shared/src/androidMain/kotlin/com/ks/jaiplayer/android/MainActivity.kt").text()

    // issue: JP-048
    @Test
    fun onDestroyAlwaysReleasesEngineAllocatedInOnCreate() {
        val src = mainActivitySource()
        val onDestroy = src.substringAfter("override fun onDestroy()").substringBefore("\n    private fun ")
        assertFalse(
            onDestroy.contains("if (isFinishing) engine.release()"),
            "onDestroy must release engine unconditionally because onCreate always creates a new ExoPlayerEngine",
        )
        assertTrue(
            Regex("""(?m)^\s*engine\.release\(\)\s*$""").containsMatchIn(onDestroy),
            "onDestroy must call engine.release()",
        )
    }

    // issue: JP-049
    @Test
    fun onCreateHandlesViewIntentOnlyOnFreshLaunch() {
        val src = mainActivitySource()
        val onCreate = src.substringAfter("override fun onCreate(savedInstanceState: Bundle?)").substringBefore("override fun onNewIntent")
        assertTrue(
            onCreate.contains("if (savedInstanceState == null) handleViewIntent(intent)"),
            "onCreate must guard handleViewIntent(intent) with savedInstanceState == null so recreation does not reopen it",
        )
    }
}
