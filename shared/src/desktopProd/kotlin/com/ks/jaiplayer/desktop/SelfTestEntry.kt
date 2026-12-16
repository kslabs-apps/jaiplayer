package com.ks.jaiplayer.desktop

/**
 * The production build of the self-test entry (specs/self-test.md): nothing. The test is in `src/desktopDev`, which
 * only a DEV build (`-PksVariant=dev`) compiles, so this build holds none of it and `KS_SELFTEST` does nothing.
 */
const val KS_SELFTEST_ENABLED = false

/** True while a self-test run is under way; never in a production build. */
fun selfTestActive(): Boolean = false

/** Called first in `main()`: prepares the process for a self-test run (macOS: no Dock icon, never activated); nothing here. */
fun prepareSelfTestProcess() {}

internal fun createSelfTestHooks(): SelfTestHooks? = null
