---
type: Log
title: Log
description: Dated log of changes to JaiPlayer specifications.
tags: [log]
---

# 2026-12-19

* **Update**: [Module layout](module-layout.md) and [Issues](issues.md): the app's own updater is replaced by ks-utility's (`com.ks:utility-app-update-ui`, decision D67): off at first, every 3 days, a pop-up with Not now and Install. The tests of JP-017, JP-018, JP-034 and JP-035 moved to `AppUpdaterTest`.

# 2026-12-17

* **Update**: [Built-in self-test](self-test.md): the release build runs it on Mac, Windows and Android; on Google TV it is run on a real TV before each release, because adb does not see GitHub's TV emulator (run 49957794406).
* **Update**: [Built-in self-test](self-test.md): the size step's large window is no larger than the screen has room for (the GitHub Windows runner's is 1024x768; practice run 49955213540 stopped there).
* **Update**: [Built-in self-test](self-test.md): the step `tracks.dolby` on Android and Google TV (the app's own AC-3 decoder). [Issues](issues.md): `JP-043`, the smallest window on scaled Windows displays.
* **Fix**: [Built-in self-test](self-test.md): the last pixels of a list item scrolled almost out of sight are no layout fault (`TvRemoteTest`); found on a phone with Android 17.
* **Update**: [Built-in self-test](self-test.md): it reads the screen afresh each time, so it sees the focus move on a real Google TV, where it now passes.

# 2026-12-16

* **New**: [Names](names.md): the app is called JaiPlayer (JP-042); ids, data folders, upgrade codes and release file names keep the first name, pinned by `NamesTest`.
* **Fix**: [Issues](issues.md) JP-041: a Retina Mac's window can be as small as 480x360 points.
* **Update**: tests that read repository files read them the same with Windows line ends.
* **Update**: [Built-in self-test](self-test.md): green on macOS (the window below every other one, no focus taken) and on the phone emulator; the TV remote is tested on the real TV screens, and the TV suite has not run on a TV yet. Unit tests no longer take the Mac's focus.
* **Update**: the workflows follow trunk development: CI on `main` and pull requests (Linux, Windows; macOS by hand), shared workflows at `@release`, ks-utility `v0.32.0`.
* **Update**: every spec names devices neutrally (Google TV, test phone); `scripts/device-checks.sh` takes them from `TV_SERIAL`/`TV_MODEL` and `PHONE_SERIAL`/`PHONE_MODEL`, and the folder check is `scripts/phone-folder-check.sh`.
* **New**: `CHANGELOG.md`.
* **Update**: [Dependencies](dependencies.md): the test-only AndroidX runner, JUnit and UiAutomator of the Android self-test.
* **Update**: [Issues](issues.md) JP-021 is fixed by ks-utility KU-040 (long desktop titles stay on one line with an ellipsis; the pinned ks-utility commit holds it).
* **New**: [Built-in self-test](self-test.md): the DEV-only desktop self-test, the Android androidTest suites, the shared step ids and how production builds hold none of it (ARC-005 5.5).

# 2026-12-14

* **Update**: [Dependency verification](dependency-verification.md): plugin files from two repositories (seven reviewed `also-trust` values) and step 3, the Portal-first write (JP-040).
* **Update**: [Dependency verification](dependency-verification.md), plugin markers from two repositories; [Issues](issues.md) JP-040.
* **Update**: [Issues](issues.md) JP-039: Android folder opening searches on an I/O thread, keeps only the latest pick, and tells an empty or unreadable folder apart (AST-037).
* **Update**: [Issues](issues.md) JP-038: history writes only what changed, saved to disk once per batch off the playback path, and at quit (AST-036).
* **Update**: [Plugins](plugins.md) (private stream links), [Issues](issues.md) JP-036 and JP-037, PRIVACY.md and both user guides: a stream goes to Recent files only once it is seen to play (AST-035); private stream links are kept in memory only, removed from saved state and TV rows, and rows use opaque IDs (AST-034; owner, 2026-12-14).
* **Update**: [Issues](issues.md) JP-034 and JP-035: one GitHub updater and schedule per process on Android and Google TV; automatic checks, manual checks and installs never overlap, and a failed automatic check counts as the day's check (AST-032, AST-033).
* **Update**: [Dependency verification](dependency-verification.md): the metadata is written with `--refresh-dependencies`, so files a warm cache skips (an imported BOM's `.pom`) are recorded too; the first CI run stopped on one (JP-033).
* **New**: [Dependency verification](dependency-verification.md) and [Issues](issues.md) JP-033: strict SHA-256 Gradle dependency verification for the whole build, ks-utility's included builds and the Linux and Windows builds of per-system libraries included (owner D44, D45).
* **Update**: [Issues](issues.md) JP-032: the Windows checks prove coverage (own clip, playing evidence, previous and new build, blocked cases; AST-031).
* **Update**: [Issues](issues.md) JP-031 and [Writing plugins](writing-plugins.md): every Settings choice (Language, Theme, Screen rotation, On/Off device settings, plugins, automatic update check) is a drop-down showing its current value, on every platform, by one shared component (`SettingDropDown`); the suite's "Settings choices" rule.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): the phone player now turns with the phone (owner, 2026-12-14; ks-utility playback-ui `PlayerConfig.rotation`, pinned at `29c39fa`): upright, the picture stands on top in 16:9 with the title below it, with Rotate and Full screen buttons; sideways it fills the screen with a lock button and Exit full screen. Settings, Playback, Screen rotation: follow the phone (default), landscape for video, keep upright, in English and Hindi. This replaces the earlier rule that a video played in its picture's orientation. A song keeps its full-screen cover.
* **Update**: [Issues](issues.md) and [Progress](progress.md): bumped `ks-utility` to `v0.28.0`; fixed JP-010 (compact phone landscape empty Home clipping) and JP-011 (Google TV Settings overscan safe-area margins); wired `AppUpdate.removeInstalledDownloads` (`KU-037`) in `GitHubUpdater.start()` off the main thread and `Why.QUARANTINE_REMAINS` (`KU-038`) with English and Hindi texts; moved `RecentRow` file existence checks, desktop window bounds flushes, and `reduceMotion` pre-warming off the UI thread.

Older entries are archived in [archive/log-archive.md](archive/log-archive.md).
