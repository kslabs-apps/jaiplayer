package com.ks.jaiplayer.desktop

import com.ks.utility.selftest.SelfTestEnvironment
import kotlin.system.exitProcess

/**
 * The DEV build of the self-test entry (specs/self-test.md): `KS_SELFTEST=1` starts the app against a temporary folder,
 * drives its real window and ends with one result line. This folder is compiled only with `-PksVariant=dev`.
 */
const val KS_SELFTEST_ENABLED = true

/** What the media self-test of a desktop app allows by default: 240 seconds (specs/self-test.md). */
private const val MEDIA_TIMEOUT_SECONDS = 240

private fun environment(): SelfTestEnvironment? = SelfTestEnvironment.read(System.getenv(), defaultTimeoutSeconds = MEDIA_TIMEOUT_SECONDS)

/** True while a self-test run is under way. */
fun selfTestActive(): Boolean = environment() != null

/**
 * Called first in `main()`. On macOS the app runs as an accessory: no Dock icon, never activated, so it cannot take the
 * focus or come to the front (decision D55); its window is also not focusable and is ordered back (see [SelfTestRun]).
 */
fun prepareSelfTestProcess() {
    if (environment() == null) return
    if (System.getProperty("os.name").startsWith("Mac")) System.setProperty("apple.awt.UIElement", "true")
}

internal fun createSelfTestHooks(): SelfTestHooks? {
    val env = environment() ?: return null
    return try {
        SelfTestRun.create(env)
    } catch (e: Exception) {
        // Bad configuration or no room for the run's folder: the runner's code 2.
        System.err.println("KS_SELFTEST could not start: ${e.message}")
        exitProcess(2)
    }
}
