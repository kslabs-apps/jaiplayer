---
type: Reference
title: Module layout
description: Which Kotlin Multiplatform module holds what.
tags: [modules, kmp, architecture]
---

# Module layout

| Gradle project | Folder | Holds |
|---|---|---|
| `:shared:playback` | `shared/playback/` | The [playback module](playback-module.md): `PlayerEngine`, `PlaybackState`, audio fallback and effects, `VlcPlayerEngine` and its JNA binding, `ExoPlayerEngine`, the video surfaces, the macOS video layer (`native/`, `MacVideoLayer`) |
| `:shared` | `shared/src/commonMain` | `PlayerController`, `Playlist`, the plugin API and built-in plugins, the whole Compose UI, language files (`lang/`). **No platform imports.** |
| | `shared/src/jvmSharedMain` | JVM code for desktop and Android: `appUpdater` (this app's settings for ks-utility's shared updater) |
| | `shared/src/desktopMain` | `runDesktopApp`, desktop integration and plugins |
| | `shared/src/androidMain` | The activity, media session, pickers, picture-in-picture, updates |
| `:shared:ffmpeg` | `shared/ffmpeg/` | Android only: FFmpeg's AC-3 and E-AC-3 decoders for both Android apps (`build-ffmpeg.sh` builds the pinned FFmpeg release; JNI wrapper and Kotlin renderer ported from Media3's `decoder_ffmpeg`). arm64-v8a and armeabi-v7a; x86_64 in debug builds only. Needs the NDK and CMake named in the version catalog ([Third-party licences](licences.md)) |
| `:desktop:mac` | `desktop/mac/` | macOS entry point and dmg packaging (builds the playback module's video layer) |
| `:desktop:windows` | `desktop/windows/` | Windows entry point and msi packaging |
| `:mobile:android` | `mobile/android/` | The phone app: `<app>-v<version>.apk` and `.aab`, with the phone launcher entry |
| `:tv:google-tv` | `tv/google-tv/` | The Google TV app: `<app>-v<version>-google-tv.apk` and `.aab`, with the Leanback launcher entry and banner |

Both Android apps run the same code from `shared/src/androidMain` (activity, manifest, pickers, picture-in-picture, updates); package name, version and signing are set once for both in the root `build.gradle.kts`.
| — | `mobile/ios/` | Empty: not a target |
