---
type: Policy
title: Dependency verification
description: Every library and plugin Gradle downloads, ks-utility's included builds too, must match the SHA-256 in gradle/verification-metadata.xml, or the build stops; how to update the file when a dependency changes.
tags: [build, security, gradle, ci]
---

# Dependency verification

Owner decisions D44 and D45 (2026-12-14): production builds may reuse dependency caches only with Gradle's dependency verification, strict SHA-256 only.

## The rule
- `gradle/verification-metadata.xml` lists the SHA-256 of every file Gradle downloads for this build: plugins, libraries and their `.pom`/`.module` files, for this repository and the `ks-utility` included builds (`ks-utility/kotlin`, `playback-engine`, `playback-ui`). One file covers the whole composite build.
- `verify-metadata` is on and signatures are off (SHA-256 only, D45). There are no trusted artifacts, trusted keys or ignored keys: nothing is accepted without its own checksum.
- A file whose checksum differs, or a file with no entry, stops the build ("Dependency verification failed"), locally, in `scripts/prepush.sh`, in CI and in every release job. Checked 2026-12-14 by changing one checksum (`kotlinx-coroutines-core-jvm-1.11.0.jar`): `:shared:desktopTest` failed at once.
- The libVLC and FFmpeg downloads are not Gradle dependencies; their own pinned SHA-256 checks stay (`ks-utility/kotlin/playback-engine/bundled-vlc.gradle.kts`, `build-ffmpeg.sh`).
- Compiled-output caching for production stays off: the shared release workflow passes `--no-build-cache` to production packaging and starts production jobs with an empty Gradle cache (`cache-disabled`). `org.gradle.caching=true` in `gradle.properties` only speeds local and DEV builds.

## Systems
A Mac resolves the macOS builds of the libraries that differ per system: Skia (`skiko-awt-runtime-*`), Compose's `desktop-jvm-*` and Android's `aapt2`. CI also builds on Linux (tests, Android, Google TV) and Windows (the `.msi`), so their Linux and Windows builds are recorded too, by `gradle/verification-other-os.init.gradle.kts`, which reads the versions from the macOS entries already in the file.

## Updating the file
After a dependency, plugin, Gradle or ks-utility pin changes (the ks-utility bump workflow's pin moves included), on a Mac, with `ANDROID_HOME` set:

```bash
# 1. Everything CI builds, on every platform it can build here (Android, Google TV, the Play bundles, macOS, the Windows code, tests)
./gradlew --no-configuration-cache --continue --refresh-dependencies --write-verification-metadata sha256 help \
  :shared:desktopTest :shared:check :mobile:android:assembleRelease :tv:google-tv:assembleRelease \
  :mobile:android:bundlePlay :tv:google-tv:bundlePlay :desktop:mac:createReleaseDistributable :desktop:windows:compileKotlin
# 2. The Linux and Windows builds of the per-system libraries, at the versions step 1 recorded
./gradlew --no-configuration-cache --refresh-dependencies --write-verification-metadata sha256 \
  --init-script gradle/verification-other-os.init.gradle.kts resolveOtherOsArtifacts
# 3. The Plugin Portal's copies of plugin files it serves differently from Maven Central (see below)
./gradlew --no-configuration-cache --continue --refresh-dependencies --write-verification-metadata sha256 \
  --init-script gradle/verification-portal-first.init.gradle.kts -m help :shared:desktopTest :shared:check \
  :mobile:android:assembleRelease :tv:google-tv:assembleRelease :desktop:mac:createReleaseDistributable :desktop:windows:compileKotlin
# 4. The DEV variant, checked (not written): must pass
./gradlew -PksVariant=dev -PksDevVersion=0.0.0-dev+local :mobile:android:assembleRelease :desktop:mac:createReleaseDistributable
```

`--refresh-dependencies` matters: with a warm cache Gradle skips files it has already parsed (such as an imported BOM's `.pom`), never records them, and a fresh CI runner then stops on the missing entry (seen on the first CI run, 2026-12-14). Starting from an empty file (delete it first) also drops entries no longer used.

Then review the diff before committing: only the changed libraries' entries should change, each new entry must come from the expected group and repository, and the file must still have no `trusted-artifacts`, `trusted-key` or `ignored-keys`. Gradle adds entries and keeps the old ones; entries no longer used may be removed by hand. Commit the file with the change that needed it, run `scripts/prepush.sh`, and let the next DEV build confirm Linux, macOS and Windows.

A ks-utility pin that brings new dependencies fails verification until this is done: the bump commit then also carries the updated file.

## Plugin files from two repositories
Maven Central and the Gradle Plugin Portal serve different bytes for some plugin files. On 2026-12-14 these were the Kotlin JVM, Kotlin Multiplatform, Kotlin Compose compiler and Compose markers (`*.gradle.plugin-*.pom`), Compose's `compose-gradle-plugin-1.12.2.module`, and the hot-reload plugin's `.jar` and `.module`. The settings ask Central first and the Portal after it, so a runner whose Central request fails gets the Portal's copy, and a restored Gradle cache can hold it too. The DEV rehearsal and CI stopped on this (JP-040). Each such file therefore lists Central's checksum with the Portal's as `<also-trust>`, written by step 3. This is the only use of `also-trust`, and each value is one reviewed file, never a pattern or a key: a marker's `<dependency>` names the same plugin artifact and version, the hot-reload jars hold the same 1,111 files with the same contents (only the zip entries' metadata differs), and the `.module` files differ only in the checksums and sizes of their listed files. After step 3, review each new `also-trust` the same way; `DependencyVerificationTest` lists them.
