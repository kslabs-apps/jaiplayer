---
type: Policy
title: Dependencies
description: Third-party dependencies are kept to the minimum; the order of preference and what must be reported for each new one.
tags: [dependencies, gradle, policy]
---

# Dependencies

Third-party dependencies are kept to the minimum.

- Add a dependency only when writing it ourselves would be unreasonable or unsafe. Order of preference: the Kotlin standard library (in `commonMain`) or the platform's own APIs or a small amount of our own code; then a library already in `gradle/libs.versions.toml` (AndroidX and Compose bring many); a new one last.
- Always use a maintained library for TLS, cryptography and other security-critical code. Never hand-write those.
- Declare every dependency and its version in the version catalog `gradle/libs.versions.toml`; never write a version in a `build.gradle.kts`. Take only the artifacts used, not a whole BOM family for convenience.
- No dependency for convenience alone (dependency injection, networking wrappers, test helpers, small utilities): write those by hand.
- No analytics, crash-reporting or ad SDKs, ever.
- Libraries named in the other specs are candidates, not commitments. Justify each at the stage that first needs it.
- Every new dependency is reported with the reason it is needed and what it adds to the dependency tree (`./gradlew :app:dependencies`), and recorded in `specs/log.md` in the same commit.
- `androidx.media3:media3-exoplayer-hls` (Apache-2.0, owner approved 2026-11-29): HLS streams on Android and Google TV in the [playback module](playback-module.md), which ks-streamflix needs; writing an HLS player ourselves is not reasonable. Same version as ExoPlayer, one artifact and nothing else added to the dependency tree; release APKs grow by 64 KB (phone 3,179,844 → 3,245,380 bytes unsigned).
- `ks-utility`, the suite's own generic utilities, is a dependency of this app: a git submodule at `ks-utility/`, pinned to a commit and included as a Gradle build (`com.ks:utility`). It is first-party and has no third-party dependencies. Generic helpers go there; application-specific code stays here. How it is wired: `ks-utility/specs/usage.md`.
- `androidx.test:runner`, `androidx.test.ext:junit` and `androidx.test.uiautomator:uiautomator` (Apache-2.0): only in the Android self-test's separate test APK (`androidTestImplementation`, [Built-in self-test](self-test.md)), never in an APK or bundle a user installs. An instrumented test cannot start without the runner, and UiAutomator is the system's way to read and drive the screen. Added 2026-12-16; waiting for the owner's approval before the first release that uses the gate.
- `com.ks:utility-selftest` (ks-utility, first-party): DEV builds and the test APK only.
