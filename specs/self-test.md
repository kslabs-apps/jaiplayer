---
type: Specification
title: Built-in self-test
description: How a DEV build of JaiPlayer tests itself (KS_SELFTEST=1 on desktop, an androidTest suite on the phone and Google TV), what it covers, and why a production build holds none of it.
tags: [testing, dev, self-test, macos, windows, android, google-tv]
---

# Built-in self-test

The contract is ks-utility's [self-test](https://github.com/kslabs-apps/ks-utility/blob/main/specs/self-test.md) and its Kotlin helper `com.ks:utility-selftest`. A run prints one line, `KS_SELFTEST ks-jaiplayer PASS|FAIL ...`, and the release workflow refuses a PASS that lacks a step of `selftest-required.json`.

## Steps (the same ids on every platform)

| Step | What it proves |
|---|---|
| `u4.upgrade` | The settings an earlier release left (language Hindi, dark theme, a resume list with a private link, the old sound-mode names) start the app in Hindi and dark; the private link is dropped; the old sound modes read Cinema and Night. |
| `u1.language` | No English in the Hindi screen; English, Hindi and English again through the real Settings drop-down. |
| `u2.theme` | Light and dark through the drop-down; the saved choice and the picture's background follow. |
| `play.open` | The generated clip opens muted: duration about 200 s, with a picture. |
| `play.clock` | The position moves with the clock. |
| `play.seek` | Seek, pause holds, play, 2x and back. |
| `tracks.audio` | Two audio tracks; switching works. |
| `tracks.subtitle` | The embedded subtitle track can be chosen and switched off. |
| `tracks.dolby` | Android and Google TV only, so not in `selftest-required.json`: the app's own AC-3 decoder library loads, and an AC-3 and an E-AC-3 track give sound (`scripts/make-selftest-dolby-clip.sh`). |
| `playlist.next` | Next and previous move through a two-item playlist. |
| `resume` | The position is saved, and the next open asks and continues near it. |
| `u3.size` | At the smallest and a large window the home screen and Settings have no clipped, overlapping or off-screen item (`LayoutAudit`) in Hindi, and the player keeps playing. |

The player screen is not in the squeeze audit: its title row is ks-utility's (JP-021, fixed there as KU-040).

## Desktop (macOS, Windows)

* Started only by `KS_SELFTEST=1` in a DEV build (`-PksVariant=dev`). Run it with `node ks-utility/typescript/tools/run-selftest.mjs <app executable> --app ks-jaiplayer --required selftest-required.json`.
* It uses its own temporary folder (the clip, two copies of it, the earlier release's settings file, the plugins folder), removed at the end (`SelfTestSandbox`); nothing of the owner's DEV data or preferences is read or written, and no second-instance hand-over happens (Windows).
* It drives the real window through Compose's semantics tree (the same actions a screen reader uses), with no mouse or keyboard events. The window is never focusable, the process is an accessory app on macOS (`apple.awt.UIElement`), its window is one level below every ordinary window before it is first shown (`BehindEverything`; on Windows it is sent to the back), and the system integration (Now Playing, media keys) is not started, so the run never takes the focus.
* The media is `selftest-clip.mkv`: made by `scripts/make-selftest-clip.sh` from ffmpeg's own generators (nothing downloaded): 200 s of tiny H.264 video, two silent audio tracks (English, Hindi) and one embedded subtitle track.
* A failure line carries the step and a PNG of the window.

### Compiled out of production

`shared/build.gradle.kts` adds `src/desktopDev` (the test, the clip, `utility-selftest`) only when `-PksVariant=dev`; every other build compiles `src/desktopProd`, whose four declarations are stubs (`KS_SELFTEST_ENABLED = false`, no hooks, no process change). `SelfTestCompiledOutTest` runs in both builds and fails if a production build holds any self-test class, the helper or the clip, or if a DEV build lacks them. A production build ignores `KS_SELFTEST`.

## Android phone and Google TV

An `androidTest` suite (a separate test APK, `mobile/android` and `tv/google-tv`), run against the `.dev` package: `./gradlew -PksVariant=dev :mobile:android:connectedDebugAndroidTest -Pks.selftest=true` (and `:tv:google-tv:...`). It prints the result line to logcat and writes `selftest/result.txt` in the app's cache folder. On this Mac a real phone or TV may be connected too: set `ANDROID_SERIAL` to the emulator, so the suite never runs on it.

* The TV suite uses only the D-pad (`TvRemote`). What needs no Android class (reading the screen's dump, the layout boxes, the remote) is in `shared/selftest/common`; `TvRemoteTest`, part of a DEV build's desktop tests, walks the real TV screens with it.
* It passes on a real Google TV (2026-12-17, 11 steps) and on the phone emulator.

## Release

`.github/workflows/release.yml` passes `self-test`, `self-test-app`, `self-test-required`, `self-test-timeout` and the two Android task inputs to the shared release workflow ([release workflow](https://github.com/kslabs-apps/ks-utility/blob/main/specs/release-workflow.md)). `ci.yml` runs Linux and Windows on `main` and on pull requests; its macOS job runs only by hand.
