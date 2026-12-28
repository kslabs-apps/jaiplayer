# Changelog

All notable changes to JaiPlayer, named KS JaiPlayer before. Versions follow [SemVer](https://semver.org/); the version comes from the git tag. Earlier releases are described on their release pages.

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
