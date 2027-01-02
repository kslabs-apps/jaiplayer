<!-- ks-suite:managed:start -->
<!-- Auto-synced from KS-Suite. Read ../AGENTS.md for universal rules; wrap builds with ../scripts/quiet-build.sh. -->
<!-- ks-suite:managed:end -->

# ks-jaiplayer

Multi-platform media player for Android, Google TV, Windows, and macOS (`com.ks.jaiplayer`).

## Stack & Layout
- Kotlin Multiplatform + Compose Multiplatform.
- Playback: Media3/ExoPlayer on Android/Google TV; libVLC 3.x on macOS/Windows via our own JNA binding (not GPL-3.0 vlcj; `specs/licences.md`).
- Minimal core + `JaiPlugin`s (`specs/plugins.md`).
- **5 platform folders** (never rename/merge/remove): `mobile/android`, `tv/google-tv`, `desktop/windows`, `desktop/mac`, `mobile/ios` (`.gitkeep` only).
- Modules: `:shared:playback` (`PlayerEngine`, Media3/libVLC engines, HDR/colour, `MacVideoLayer`, no UI/plugins), `:shared` (`commonMain` UI/controls/plugins — **no platform imports**; `jvmSharedMain` updater; `desktopMain`; `androidMain` activity/manifest/PiP/updates), `:shared:ffmpeg` (Android LGPL AC-3/E-AC-3), `:desktop:{mac,windows}`, `:mobile:android`, `:tv:google-tv`.

## Invariants (do not break)
- **No ExoPlayer/libVLC in `commonMain`:** use `PlayerEngine` + `expect`/`actual` `VideoSurface`.
- **Separate phone & TV apps:** same package/version/keystore; TV `versionCode` +1,000,000,000, `leanback` required, `touchscreen` not required, `FORM_FACTOR` meta-data, D-pad navigable, `UpdatePlatform.GOOGLE_TV`/`ANDROID`.
- **Bundled LGPL libVLC 3.x** (`gradle/bundled-vlc.gradle.kts`, `VlcBundle.kt`): never fall back to system VLC (`JAIPLAYER_VLC_PATH` diagnosis only); show clear reinstall message if missing, never crash. macOS uses VideoToolbox without subs, software decode with subs.
- **macOS native video layer** (`shared/playback/native/JaiVideoLayer.m`, `MacVideoLayer`): IOSurface + `AVSampleBufferDisplayLayer` under transparent Compose window for HDR/colour; shader fallback on Windows or `JAIPLAYER_VIDEO_LAYER=0`.
- **Android system player:** audio focus, pause on unplug, decoder fallback, `PlayerSession` next/prev, auto-PiP on phone, R8 on release/Play builds (`specs/constraints.md`).
- **Shortcuts:** desktop keys (Space, arrows, F) match TV D-pad actions.
- **`ACTION_VIEW` handoff** for `video/*`, `audio/*` (`content`/`file`/`http`/`https`, plain http allowed, no extra headers required, `EXTRA_TITLE`).
- **`ks-utility`:** pinned submodule at `ks-utility/` (`includeBuild("ks-utility/kotlin")`), JVM-only (never `commonMain`); never edit inside this repo; auto-bumped by `ks-utility-bump.yml`.
- **Specs:** OKF v0.2 in `specs/` only (`specs/index.md`, `specs/log.md` `# YYYY-MM-DD`).

## Commands (wrap with `../scripts/quiet-build.sh`)
```bash
./gradlew :shared:desktopTest :shared:playback:desktopTest :shared:check
JAIPLAYER_TEST_MEDIA=<video> ./gradlew :shared:playback:desktopTest
./gradlew :mobile:android:installDebug   # or :tv:google-tv:installDebug
./gradlew :desktop:mac:run --args="<file or folder>"
./gradlew :desktop:mac:packageReleaseDmg # .msi on Windows/CI
./gradlew -PksVariant=dev <task>         # side-by-side DEV build
```
Needs Node 23.6+ for `lang.mjs`. Diagnosis flags: `JAIPLAYER_VLC_LOG`, `JAIPLAYER_TEST_VLC`, `JAIPLAYER_PERF=1`, `JAIPLAYER_NO_SMTC=1`, `JAIPLAYER_NO_THUMBBAR=1`, `JAIPLAYER_NO_HW=1`, `JAIPLAYER_VIDEO_LAYER=0`, `JAIPLAYER_TEST_STEPS`. Unused-chip Skia stripping in `gradle/app-cds.gradle.kts`. Use `graphify query` when `graphify-out/graph.json` exists; never read `build/`, `.gradle/`, `graphify-out/graph.json`.
