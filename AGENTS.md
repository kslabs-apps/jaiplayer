# JaiPlayer (`ks-jaiplayer`)

Multi-platform media player (`com.ks.jaiplayer`, Class C) for Android, Google TV, Windows, and macOS using Media3/ExoPlayer on Android/TV and bundled LGPL libVLC 3.x (via our own JNA binding, not GPL vlcj) on desktop.
Read `specs/index.md` first, then open only the spec page you need.

## Where Things Are

- `shared/playback/` — playback module (engine interface, Media3/libVLC engines, audio fallback, effects, colour/HDR, macOS `JaiVideoLayer.m`).
- `shared/src/commonMain/` — player controls, playlist, plugin API, built-in `JaiPlugin`s, full UI (no platform imports).
- `shared/src/jvmSharedMain/`, `desktopMain/`, `androidMain/` — updater wiring, desktop runner, shared Android activity/manifest/PiP/pickers.
- `shared/ffmpeg/` — Android LGPL FFmpeg AC-3/E-AC-3 decoders built from source.
- `desktop/mac/`, `desktop/windows/`, `mobile/android/`, `tv/google-tv/`, `mobile/ios/` (`.gitkeep`).
- `specs/` — OKF v0.2 specs, `progress.md`, `issues.md` (`JP`), `log.md`, and `archive/`.

## Commands

Wrap heavy Gradle builds with `../scripts/quiet-build.sh` (16 GB RAM build lock):

- Tests & language check: `../scripts/quiet-build.sh ./gradlew :shared:desktopTest :shared:playback:desktopTest :shared:check`
- Real libVLC test: `JAIPLAYER_TEST_MEDIA=<video> ../scripts/quiet-build.sh ./gradlew :shared:playback:desktopTest`
- Install Android / TV: `../scripts/quiet-build.sh ./gradlew :mobile:android:installDebug` / `:tv:google-tv:installDebug`
- Run on macOS: `../scripts/quiet-build.sh ./gradlew :desktop:mac:run --args="<file or folder>"`
- Package `.dmg` / `.msi`: `../scripts/quiet-build.sh ./gradlew :desktop:mac:packageReleaseDmg` / `:desktop:windows:packageReleaseMsi`
- DEV build side by side: `../scripts/quiet-build.sh ./gradlew -PksVariant=dev <task>`

Diagnostic flags: `JAIPLAYER_PERF=1`, `JAIPLAYER_VLC_PATH`, `JAIPLAYER_VLC_LOG`, `JAIPLAYER_NO_SMTC=1`, `JAIPLAYER_NO_THUMBBAR=1`, `JAIPLAYER_NO_HW=1`, `JAIPLAYER_VIDEO_LAYER=0`.

## Rules Broken Most Often

1. **Author & zero AI attribution (D60):** Commit with the git name that is already set, with no Co-authored-by or AI attribution lines.
2. **Never call platform code from `commonMain`:** Keep ExoPlayer/libVLC behind `PlayerEngine` and `expect`/`actual` `VideoSurface`. `ks-utility` is JVM-only (`jvmSharedMain`, `androidMain`, `desktopMain`).
3. **Never edit `ks-utility/` here:** Submodule pinned by tag (auto-bumped by `ks-utility-bump.yml`). Shared workflows stay at `@release`.
4. **Bundled LGPL libVLC only:** Never look for an installed VLC; never crash if loading fails. On macOS, files with subtitles decode in software (VideoToolbox cannot blend callback subtitles).
5. **Separate phone/TV apps & `ACTION_VIEW`:** TV `versionCode` adds `1_000_000_000`; TV must be D-pad navigable matching desktop shortcuts. Keep `ACTION_VIEW` working for `content`/`file`/`http`/`https` without extra headers.
6. **Testing & round limit (D80):** Every bug found in real use or testing gets a small, fast test that shows it, then the fix. The test stays in the suite for good. If it can't be automated, add a short check to the device round. A test round, and the whole suite, takes 20 minutes at most.
