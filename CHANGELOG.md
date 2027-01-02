# Changelog

All notable changes to JaiPlayer, named KS JaiPlayer before. Versions follow [SemVer](https://semver.org/); the version comes from the git tag. Earlier releases are described on their release pages.

## [1.20.2] - 2027-01-02

- **macOS crash-on-launch fix & smaller app bundle (JP-051):** removed legacy static `app.jsa` AppCDS generation (`AppCds.kt`, `appCds*` tasks, and `JAIPLAYER_CDS_TRAIN`), which caused a `SecurityException: sealing violation` under the bundled Temurin 25 runtime when launched from a relocated path such as `/Applications/JaiPlayer.app`. Trims ~46 MB unpacked while keeping Temurin 25 `classes.jsa` class sharing and guarded `stripOtherChipSkia` removal.
- **Android & Google TV lifecycle fixes (JP-048, JP-049):** `MainActivity.onDestroy()` now always releases `ExoPlayerEngine` instead of only when finishing (preventing engine leaks on Activity recreation), and `MainActivity.onCreate()` handles `ACTION_VIEW` intents only on fresh launches (`savedInstanceState == null`) so recreation does not re-open the initial file.
- **Desktop lazy engine startup ordering (JP-050):** `LazyPlayerEngine.ensureStarted()` now drains all queued settings and actions before publishing the resolved engine delegate, so a newer `open()` or setting arriving during attachment is not overwritten by an older queued action.
- **Offline Diagnostics & Feedback ledger (Spec 96, A7):** added local-only, privacy-safe fault recording (no file paths, names, or network access) and 1-tap offline notes in Settings (English and Hindi), plus fault-record flush-before-publish ordering so records persist before `openProblem` is shown.
- **Smaller Mac disk images:** `scripts/mac/make-dmg.sh` now uses `ULMO` (LZMA) compression instead of `UDZO`.
- **Shared dependency update:** bumped `ks-utility` to `v0.44.4` (`e4d7320`, including atomic journal writes, read-only load with capped `.corrupt` sidecar preservation, and OS origin mark propagation in archive extraction).

## [1.20.1] - 2027-01-01

- **Softer-landing Night mode:** quieter booms and clearer dialogue, tuned with a gentler compressor curve (softer transitions, sub-bass cut, and centre dialogue boost), now also available on Mac and Windows with a safe EQ curve.
- **Sound & Audio Enhancer in Settings:** full drop-down controls for Movies and Music defaults, Cinema/Music auto presets, Clear dialogue, Loud & clear, Vocals, and Dialogue & Bass adjustments, kept in sync with the player panel.
- **Direct player bar controls & Playback Inspector:** added one-click **Sound** and **Speed** controls on the player bar, chapter tick marks on the seek bar, a clickable total vs. remaining/end-time clock, and a toggleable **Playback Inspector** (`Cmd+I` on Mac, `Ctrl+I` on Windows).
- **Faster startup & preserved Home state:** on Mac, JaiPlayer bundles Temurin 25 with class-data sharing (CDS) and waits to initialize libVLC until playback starts so Home opens faster. Returning from a video keeps your Home scroll position and open folder.
- **macOS video layer fix & release pin update:** sets `@rpath/libjaivideolayer.dylib` on macOS and updates the shared `ks-core` pin to `v0.42.1` (replaces failed `windows-v1.20.0` tag).

## [1.20.0] - 2026-12-31

- **Softer-landing Night mode:** quieter booms and clearer dialogue, tuned with a gentler compressor curve (softer transitions, sub-bass cut, and centre dialogue boost), now also available on Mac and Windows with a safe EQ curve.
- **Night mode on Dolby & DTS movies (Android / Google TV):** added a **TV audio output** setting so Google TV and Android TV (such as Lumio TV) can decode Dolby/AC-3, E-AC-3, and DTS to PCM so Night mode and Clear dialogue work on TV speakers, or keep passing encoded surround sound straight to a soundbar.
- **Sound & Audio Enhancer in Settings:** full drop-down controls for Movies and Music defaults, Cinema/Music auto presets, Clear dialogue, Loud & clear, Vocals, and Dialogue & Bass adjustments, kept in sync with the player panel. Sound panel headings also drop forced ALL CAPS so Hindi text stays crisp and readable.
- **Direct player bar controls & Playback Inspector:** added one-click **Sound** and **Speed** controls on the player bar, chapter tick marks on the seek bar, a clickable total vs. remaining/end-time clock, and a toggleable **Playback Inspector** (`Cmd+I` on Mac, `Ctrl+I` on Windows).
- **Faster startup & preserved Home state:** on Mac, JaiPlayer now bundles Temurin 25 with class-data sharing (CDS) and waits to initialize libVLC until playback starts so Home opens faster. Returning from a video keeps your Home scroll position and open folder.
- **Home resume progress bars:** recently watched items show a progress bar with resume time and duration.
- **Android Picture-in-Picture polish:** added a PiP button directly in the player controls when supported and hid extra buttons and snapshot notices while inside the PiP window.
- **Smaller Mac app icon:** repacked the macOS app icon from ~1.25 MB down to ~145 KB (dev icon from ~1.28 MB to ~134 KB).

## [1.19.0] - 2026-12-28

- **Desktop window fits the video (Spec 51, J1):** the player window automatically matches the video's aspect ratio when not in full screen, keeps that ratio while dragging a corner or edge, and detects stretched/anamorphic MP4 (`stsd`/`pasp`) shapes accurately on macOS and Windows. Added `Keep window on top` in the View menu and More menu (J5).
- **Audio & subtitle timing controls (J2, J3, J4):** added persistent per-file audio/subtitle delay store (`TimingStore`), chapter navigation support, safer snapshot path handling with plain English/Hindi error messages, and `--no-osd` + fixed timing row controls via KS Core `v0.39.0`.
- **Cleaner, calmer Settings:** merged Language and Theme under General, removed excess dividers, aligned plugin folder actions flush-left, softened drop-down borders, and widened the Settings dialog on Google TV (within the 5% overscan safe area) so rows sit comfortably side-by-side in English and Hindi.
- **Responsive UI test suite & own-computer desktop releases:** pinned `ks-utility` to `v0.39.0`, added `release-build.json`, `scripts/mac/` signing/packaging scripts, split `release.yml` to publish Mac/Windows drafts via `own-release-publish.yml`, and added permanent `ResponsiveMatrixTest` and `test-suite/` scripts (real read-only `~/Media` + format samples, scrollable-viewport dump checking, and landscape enforcement).
- **Clock and battery stay readable after turning the phone:** status and navigation bar icons keep the right contrast when you rotate the phone on Home or in the player, while hidden bars stay hidden during sideways playback.

## [1.18.0] - 2026-12-19

- **Updates that ask first:** the app looks for a new version only when you press Check for updates, or every 3 days if you turn that on. It shows what is new, and Install or Not now is your choice.
- **Safer updates on a Mac:** if a new version cannot start, the previous one comes back by itself, and Settings says so.
- **Smoother updates on Windows:** the app closes before the installer starts, so no file is in use.

## [1.17.1] - 2026-12-17

- **New name: JaiPlayer (JP-042).** KS JaiPlayer is now called JaiPlayer. Your settings, recent files, resume positions and plugins stay.
- **Install this version once by hand.** The KS JaiPlayer versions look for updates at the old address, so they do not find this one. Later versions update themselves again.
- **On a Mac:** drag the new app into Applications and open it. Once it has opened, move the old **KS JaiPlayer** from Applications to the Bin.
- **On Windows:** the installer removes the old program and keeps your settings. Pin the app to the taskbar again if you had it there; Windows may ask once more which app opens your videos.
- **On Android and Google TV:** the new version installs over the old one.
- **Newer Android phones:** Dolby sound also works on phones that use 16 KB memory pages.
- **Smaller windows on scaled displays (JP-041, JP-043):** on a Retina Mac, and on Windows above 100%, the window can be made as small as on other displays.
- **The phone player turns with the phone:** upright, the picture stands on top with the title below it; sideways it fills the screen and has a lock button. Settings, Playback, Screen rotation has the choices.
- **Settings in drop-downs (JP-031):** every setting with a choice, such as Language and Theme, is a drop-down that shows its current value, on every platform.
- **Long titles stay on one line (JP-021):** in a small desktop window a long file name in the player ends with "…" instead of wrapping.
- **Private stream links are not saved (JP-037):** a web link that may hold access details (a user name, a password, or anything after a "?") is left out of Recent files, resume positions and Continue watching, and one saved earlier is removed. A stream goes to Recent files only once it has played (JP-036).
- **Opening a folder on Android (JP-039):** a slow folder no longer freezes the screen, and an empty or unreadable one says so.
- **Update checks (JP-034, JP-035):** checks and installs never overlap, and the automatic check runs at most once a day, also after one that failed offline.
- **Less writing to disk while playing (JP-038):** history saves only what changed.
