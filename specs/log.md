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

# 2026-12-06

* **Update**: [Issues](issues.md): JP-027 (opening a file closes an earlier "Can't play" dialog) and JP-028 (only a file that played goes to Recent files).
* **Update**: [Issues](issues.md): JP-026: a missing path given on the command line shows the "can't be found" message instead of being ignored.
* **Update**: [Issues](issues.md): JP-024 (Help menu check: the whole answer scrolls into view in a small window) and JP-025 (a missing or non-media file gives a message in English and Hindi instead of a silent black player); the user guides say where the version is shown.
* **Update**: [Issues](issues.md): JP-023: the Check for updates answer sits below the button at full width on a phone. Device crawl of the DEV build on the test phone (English and Hindi) and TV: no other finding; `scripts/jaiplayer-crawl.sh` is the JaiPlayer driver.
* **Update**: [Issues](issues.md): JP-019 again: a DEV .msi gets a fresh ProductCode and PackageCode per build (jpackage's are the same for one version, error 1638); the check step refuses a DEV .msi that kept jpackage's.
* **Update**: [Issues](issues.md): JP-019 (DEV .msi replaces a same-version DEV build), JP-020 (Help menu scrolls to App updates, visible answer per press), JP-021 (long title wrap, routed to ks-utility).
* **Update**: [Issues](issues.md): JP-018: a DEV build has the "Check for updates" action (Settings on every platform, Help menu on desktop); it asks nothing and says it looks for no production version.
* **Update**: `README.md` (English) and `README.hi.md` (Hindi) are now user guides with the nine sections of the suite's `specs/user-docs.md`; the developer part is below the guide. The release checklist has the step "update README.md and README.hi.md".
* **Update**: [Issues](issues.md): JP-012 to JP-016 verified on the Windows laptop (round 4, 2026-12-06) with their fix commits.
* **New**: [Release notes 1.16.1](release-notes-1.16.1.md): the fixes in plain words; Windows is no longer a Beta (`beta-platforms` is empty, `ks-suite.json` drops the status).
* **Update**: [Issues](issues.md): JP-014 (window size after full screen) and JP-015 (F11 after closing a menu), Windows; the window now has a minimum size, remembers its frame (clamped to the screens) and the home screen lays out by width class. JP-016 (fatal reentry dialog leaving full screen) fixed and the minimum size set in the window'"'"'s own units. Round 3 (125% scaling findings): full-screen restore in the window system'"'"'s units, minimum in dp, Home scrolls.

# 2026-12-05

* **Update**: [Issues](issues.md): JP-012 and JP-013 (Windows menu bar language and theme), fixed by an app-drawn menu bar on Windows.

# 2026-12-04

* **New**: [Issues](issues.md): the issue ledger, backfilled with the issues fixed since 2026-11-30; their tests carry `// issue:` markers.
* **Update**: [Progress](progress.md): 1.15.0 published on every platform by the plain tag `v1.15.0`.
* **Update**: [Progress](progress.md): the 1.15.0 release by the plain tag, and why the four platform tags stay unreleased.
* **Update**: [Progress](progress.md) and [The fast DEV loop](dev-loop.md): ks-utility `v0.23.1`, release caller back at `@main`, the owner's pass of DEV `0b39de9`.
* **Update**: [Progress](progress.md): candidate DEV 1.15.0 `2816ed8`, the TV check and the owner's pass.

# 2026-12-02

* **Update**: [Progress](progress.md): checkpoint after round 3, candidate DEV 1.15.0 `b4dae2f`.
* **Update**: [Song tags](song-tags.md): the owner's decision, no images permission for folder covers.
* **Update**: [Song tags](song-tags.md): a library song stays a song in Recent after its tags rename it.
* **Add**: [Song tags](song-tags.md): songs show their title, artist, album and cover.

# 2026-12-01

* **Update**: [Progress](progress.md): the Google TV round and its test files.
* **Update**: [Progress](progress.md): the test phone round, its two fixes and the test files on the phone.
* **Update**: [Progress](progress.md): DEV 1.15.0, its checks and the owner's hand-test checklist.
* **Update**: [Progress](progress.md): the app switcher fix on Android and where it is verified.

# 2026-11-30

* **Update**: [Progress](progress.md): checkpoint at the end of phase 1, with the open items and next action for phase 2.
* **Update**: [Progress](progress.md) and the benchmarks data: 1.14.0 released on every platform and verified.
* **Update**: [Progress](progress.md) and [The fast DEV loop](dev-loop.md): ks-utility `v0.22.0`, release caller back at `@main`.
* **Update**: [Progress](progress.md): first device results of DEV 1.14.0.
* **Update**: [Progress](progress.md): the app moves to ks-utility's playback engine and shared player screen on `dev`.
* **Update**: [Progress](progress.md): Samsung Tizen and LG webOS withdrawn by the owner; the web app is reverted.
* **Update**: [Progress](progress.md) and the benchmarks data: 1.13.1 released and verified.
* **Update**: [Progress](progress.md): the player screen is frozen here and moves to ks-utility as `playback-ui`.
* **Update**: [Progress](progress.md): ks-utility v0.21.0, release caller back at `@main`.

# 2026-11-29

* **Update**: `budgets.json` and [Progress](progress.md): the Mac figures.
* **Update**: [Progress](progress.md) and the new `budgets.json`: size, start-up and CPU figures for the test phone and the TV (Mac pending), DEV loop times, TV screen sizes checked.
* **Update**: [Progress](progress.md): Windows releases as a beta from the next release (owner), until the owner's test on a real Windows machine.
* **Update**: [Per-platform plan](plan-per-platform.md) and others: macOS is Apple Silicon only after 1.13.0 (owner); the Intel build, libVLC download and release job are removed, and an Intel Mac is never offered the arm64 installer.
* **Update**: [Progress](progress.md): the test files on the devices listed, kept until development of JaiPlayer and StreamFlix is complete.
* **Creation**: [The fast DEV loop](dev-loop.md): `scripts/dev-loop.sh` tests what changed and installs the DEV build locally; one push and one CI DEV build per test round; a newer DEV build cancels the running one; FFmpeg goes into the build cache.
* **Update**: [Progress](progress.md), [Release 1.13 plan](plan-release-1.13.md), [Benchmarks](benchmarks.md) data: 1.13.0 released and verified, `playback-v1.0.0` tagged.
* **Creation**: [Benchmarks](benchmarks.md): one data file of every recorded measurement and the private page that shows it, updated at each release.
* **Update**: [Android playback CPU](plan-android-cpu.md), [Progress](progress.md): compile test builds the same way; a parallel measuring script recorded as a task.
* **Update**: [Progress](progress.md), [Release 1.13 plan](plan-release-1.13.md), [macOS playback](plan-macos-playback.md), [Android playback CPU](plan-android-cpu.md): the 1.13.0 candidate checked on the Mac, test phone and Google TV against 1.12.1; the Android 4× check closed.
* **Update**: [Playback contract](playback-contract.md): desktop plays pinned streams through a loopback proxy (owner's approval); [Playback module](playback-module.md), [Release 1.13 plan](plan-release-1.13.md) and [Progress](progress.md) updated.
* **Update**: [Playback contract](playback-contract.md): request headers for pinned servers, semver rules, the desktop evaluation and sizes (StreamFlix hand-off); [Release 1.13 plan](plan-release-1.13.md): the module tag comes with this release.
* **Update**: [Progress](progress.md): checkpoint for the 1.13.0 candidate.
* **Update**: [Playback contract](playback-contract.md) checked on the emulator; [Release 1.13 plan](plan-release-1.13.md): web links on desktop built and checked on the Mac.
* **Update**: [macOS playback](plan-macos-playback.md): the 1.13.0 performance trials (hidden window, blending, early open): no change kept.
* **Update**: [macOS playback](plan-macos-playback.md), [Plugins](plugins.md): Picture-in-Picture on macOS built, the shifted picture solved.
* **Creation**: [Release 1.13 plan](plan-release-1.13.md) and [Playback contract](playback-contract.md); pinned https on Android, error codes and the capability report built ([Playback module](playback-module.md) updated).

* **Update**: [Progress](progress.md): KS JaiPlayer 1.12.1 released and verified.
* **Update**: [Progress](progress.md): 1.12.1 DEV build `ff8d93c` built and smoke tested.
* **Add**: [Release version check](release-version-check.md), [Handoff to ks-utility - release versions](handoff-ks-utility-release-version.md); [Progress](progress.md): 1.12.0 published with a DEV version and marked pre-release; production builds take their version from the tag and every built file is checked; attestations verify with the ks-utility signer.
* **Update**: [Dependencies](dependencies.md), [Playback module](playback-module.md), [Third-party licences](licences.md): new dependency `androidx.media3:media3-exoplayer-hls` 1.11.1 for HLS on Android and Google TV (owner approved); +64 KB per release APK.
* **Add**: [Playback module](playback-module.md); [Module layout](module-layout.md), [Progress](progress.md): the engines moved into `:shared:playback`, with a start position, buffering state and streams on desktop.
* **Update**: [Progress](progress.md), [macOS playback](plan-macos-playback.md): 1.12.0 stress run and Mac recheck of the DEV build `9d9a815`.
* **Update**: [Smooth playback](smoothness.md): the speed test measures the sound that comes out (libVLC counts empty time-stretcher blocks as lost); 5.1 at high speed loses no sound.
* **Update**: [Smooth playback](smoothness.md): the 5.1 lost-buffer count at 2× and faster measured (no sound missing), one fix attempt not solved, options listed.
* **Update**: [macOS playback](plan-macos-playback.md): start time and memory measured with the video layer on, off and 1.11.3 (no regression); memory breakdown and start timeline; the video layer's held frames fixed (about 115 MB at 4K); ranked list for the next release.
* **Update**: [Android playback CPU](plan-android-cpu.md), [Progress](progress.md): VLC rerun at 1× on the test phone, two more 4K and HDR rounds, TV stress run with balanced seeks, DTS on the TV.
* **Update**: [Progress](progress.md), [macOS playback](plan-macos-playback.md), [Android playback CPU](plan-android-cpu.md), [Smooth playback](smoothness.md): the final DEV build (`15c62f7`) tested on the Mac, test phone and Google TV against VLC, IINA and MX Player; lost audio buffers with 5.1 sound at 2× and faster recorded as open (also in 1.11.3).
* **Update**: [Progress](progress.md), [macOS playback](plan-macos-playback.md): green strip fixed (only the visible picture is drawn or shown); Picture-in-Picture held back from 1.12.0 (picture misplaced in the PiP window on macOS); phone PiP and the TV checked.
* **Update**: [macOS playback](plan-macos-playback.md), [Smooth playback](smoothness.md), [Module layout](module-layout.md), [Progress](progress.md): the macOS native video layer (route A) built: AVSampleBufferDisplayLayer under the window, HDR metadata from MP4 and Matroska, frames skipped above the display rate, frame-shader fallback; measured.
* **Update**: [Playback plan](plan-playback.md), [macOS playback](plan-macos-playback.md), [Progress](progress.md): Gate 3 go, the owner approved route A of the native video layer trial for the full macOS implementation.

# 2026-11-28

* **Update**: [Audio codec compatibility](plan-audio-codecs.md): the Dolby decoder tested on the test phone (20-minute run) and emulators.
* **Update**: [macOS playback](plan-macos-playback.md): native video layer and true HDR trial (routes A AVSampleBufferDisplayLayer, B Metal EDR layer, C libVLC caopengllayer): measurements, checks, go/no-go, route A recommended; true HDR not measurable on this Mac's display.
* **Update**: [Audio codec compatibility](plan-audio-codecs.md), [Third-party licences](licences.md), [Module layout](module-layout.md): AC-3 and E-AC-3 software decoder added in `:shared:ffmpeg` (new dependency: FFmpeg 6.0.1 source, built here, LGPL-2.1; no new Maven artifact, `media3-decoder` already comes with ExoPlayer). Needed because some devices have no working Dolby decoder; adds 0.66 MB per processor type.
* **Add**: [Audio codec compatibility](plan-audio-codecs.md): P1-A matrix (8 codecs, test phone, emulators, macOS), options and recommendation.
* **Update**: [macOS playback](plan-macos-playback.md), [Smooth playback](smoothness.md), [Playback plan](plan-playback.md), [Progress](progress.md): HDR to SDR tone mapping on desktop (P0-B): cause, colour test, comparison with VLC, cost, and what true HDR output needs.
* **Update**: [Playback plan](plan-playback.md): the owner's player principles (platform hardware path first, no CPU/GPU frame copies, custom paths only for a measured reason).
* **Update**: [Playback plan](plan-playback.md), [Progress](progress.md): the owner's completion criteria, tracked as open or done; phase P2-M added.
* **Update**: [Android playback CPU](plan-android-cpu.md): the test phone Dolby failure (cause, also in 1.11.3) and the fix that keeps the video playing.
* **Add**: [Playback plan](plan-playback.md): the owner-approved phases and gates, P0 started (Android Dolby audio, macOS HDR colour); it replaces the playback optimization brief.
* **Update**: [Android playback CPU](plan-android-cpu.md): JaiPlayer DEV against VLC and MX Player on the test phone (CPU, memory, dropped frames, start, size, stress); 5.1 AC-3 and E-AC-3 stop playback in JaiPlayer.
* **Update**: [macOS playback](plan-macos-playback.md): JaiPlayer DEV against VLC and IINA on 1080p60, Blu-ray-style and 4K HDR files.
* **Add**: [macOS playback](plan-macos-playback.md): Job 2 measured: P010 cuts app CPU on 4K 10-bit from 51 to 34 %; 16-bit planar from software decoding measured worse and was dropped.
* **Update**: [Smooth playback](smoothness.md): VideoToolbox's 10-bit video stays 10-bit (P010) in the desktop frame path; 10-bit software decoding is converted to 8-bit as before, since 16-bit planar frames measured worse.
* **Update**: [Progress](progress.md): DEV builds of run 46108381085, the playback optimization brief's Job 1 done.
* **Update**: [Android playback CPU](plan-android-cpu.md): Phase 2 results: steps 1, 2 and 4 no measurable change (not kept), step 3 not done (it would silence a chosen effect until the next seek), step 5 kept (profileable release builds) with a trace showing an uncompiled fresh install; compiled, JaiPlayer equals MX's pipeline; rule: compile every player before comparing.
* **Update**: [Android playback CPU](plan-android-cpu.md) (Job 1 of the brief "Playback Optimization and StreamFlix Readiness"): the "MX Player 4× more efficient" claim corrected (app-only CPU; whole device the two are level), the rule to compare players on the whole device, the decoders confirmed hardware by their flags, Phase 2 replaced by Job 3; [Progress](progress.md) points to it.
* **Update**: [Android CPU optimization](plan-android-cpu.md): Phase 2 proposed, six steps, each A/B tested on the test phone, waiting for the owner's approval.
* **Update**: [Android CPU optimization](plan-android-cpu.md): whole-device CPU on the test phone, JaiPlayer 139–151 % against MX Player 157–177 % (MX's pipeline runs in mediaserver); 4K HEVC 10-bit decodes in hardware.
* **Add**: [Android CPU optimization](plan-android-cpu.md): the owner's brief, the measurement method, the test phone baseline, what is ruled out and what is left of Phase 1.
* **Update**: [DEV variant](dev-variant.md): the macOS DEV app claims video and audio files at rank Alternate like production, so Finder's Open With and `open -a` play the file (before, DEV started with no window).
* **Update**: [Smooth playback](smoothness.md): Skia's GPU texture cache limited to 64 MB (187 to 237 MB less memory while playing on macOS). [Bundled libVLC](plan-bundled-vlc-and-plugins.md): 99 plugins the app never uses left out (194 kept), and the macOS app no longer carries the other chip's Skia library: the arm64 dmg goes from 103.4 to 80.5 MB.

# 2026-11-27

* **Added**: [Audio effects](audio-effects.md): presets (Original, Bass boost, Music, Cinema, Dialogue boost, Loud and clear, Night mode, Vocal boost, Custom) for videos and for music, bass and dialogue levels, a 10-band equalizer; Android and Google TV with JaiPlayer's own processor (equalizer, compression, limiter, centre channel), desktop with libVLC's equalizer (tone only). [Plugins](plugins.md) lists it; on a phone the speed, episode and plugin buttons move to a second row of the player bar, so none is cut off.
* **Added**: [Progress](progress.md) and [Audit against the suite standards](plan-standards.md): class C confirmed, items classified, v1.11.3 size baseline, plan to the release pull request.
* **Added**: [DEV builds side by side](dev-variant.md): `-PksVariant=dev` builds KS JaiPlayer DEV, with its own Android ID (`com.ks.jaiplayer.dev`), macOS bundle ID, Windows upgrade code, names, DEV-marked icons and banner, data folders and settings, no file types claimed and no updater, so it installs next to production and never touches it (KS-Suite "DEV and PROD side by side").
* **Update**: on ks-utility v0.18.4; the release and bump workflows call ks-utility's shared workflows at `@main` (always its newest release), as KS-Suite's rule now asks.
* **Update**: on ks-utility v0.16.0, with the shared workflows called at the same tag; the bump workflow passes `KS_WORKFLOWS_TOKEN` so a move also updates those refs.
* **Update**: on ks-utility v0.15.0: the desktop update installer (Mac: open the dmg, say the app now closes, quit after 6 s) and its sentence now come from ks-utility's `appupdate`, replacing JaiPlayer's own copy; the release workflow runs ks-utility's `ks-suite-check`; `.github/workflows/ks-utility-bump.yml` moves to each new ks-utility tag the day it is released (tests first, then a push to dev).
* **Update**: macOS app updates: after opening the downloaded dmg the app shows that it now closes and quits 6 s later, as the Windows app does, so dragging the new app into Applications and choosing Replace always works (Finder will not replace a running app). Installing stays a drag; nothing installs silently.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): the three items left out are built: trackpad pinch on macOS (out for full screen, in to leave it), ProGuard shrinking for the macOS and Windows release builds (jars 38 MB → 21 MB), and Material You colours on the phone (Android 12+) outside the player, with a switch under This device. The app's accent is now the icon's blue instead of amber.
* **Update**: new KS JaiPlayer icon on every platform, drawn to stand apart from other players: a deep-blue tile with a white progress ring, a light-blue playhead dot in the ring's gap, and a white play mark. Android gets an adaptive launcher icon (round and themed variants), its own media-notification icon and picture-in-picture glyphs instead of the system ones; the Google TV banner carries the mark and the name set in Inter (SIL OFL) as outlines; the macOS `.icns`, Windows `.ico`, window icon and Play listing icon are redrawn to match.
* **Update**: the macOS and Windows apps now carry KS JaiPlayer's own icon (a dark play mark on amber, as on Android and inside the app) instead of Compose's default Kotlin logo: `desktop/mac/packaging/icon.icns` on the macOS icon grid, `desktop/windows/packaging/icon.ico` (16 to 256 px), and the window icon.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): macOS AppCDS archive made during packaging (warm start to first frame about 1.2–1.45 s instead of 2.0–2.2 s); Windows taskbar thumbnail buttons through observe-only thread hooks (not yet run on Windows).

# 2026-11-26

* **Update**: links to the KS-Suite repository and landing page now use `kumasumit/ks-suite` and `kumasumit.github.io/ks-suite` (renamed by the owner).
* **Update**: ks-utility moved to v0.14.0 (newest tag, before the release), in the submodule pin and the release workflow.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): fixed a crash on Android 8 to 12 (the update checker used `InputStream.readNBytes`); TV side panels and tunnelled playback; picture-in-picture source hint, its own buttons tested on Android 12, app controls hidden and orientation released in the window; desktop Tab focus; Reduce Motion.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): Windows folder picker (`IFileOpenDialog`) and system look for dialogs; taskbar thumbnail buttons left out (too risky without a Windows machine; the media overlay covers them).
* **Update**: [Per-platform optimization plan](plan-per-platform.md): macOS items built: VideoToolbox for files without subtitles (4K HEVC about 15 % CPU instead of 65 %), trackpad seeking and wheel volume, transparent title bar, Dock menu; start-up measured, AppCDS left for later.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): Windows System Media Transport Controls built (media overlay, media keys, lock screen; title, state, timeline, buttons), through WinRT COM and JNA; not yet run on Windows.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): TV rechecks done (50, 85 and 100 inch play, pause and resume, no crashes); step 2 complete.
* **Creation**: [Writing a desktop plugin](writing-plugins.md) added: third-party plugin jars for macOS and Windows (manifest-identified, off until turned on, versioned API 1), the Settings › Plugins section and the sample Loop plugin. [Plugins](plugins.md) and [Bundled libVLC and third-party plugins](plan-bundled-vlc-and-plugins.md) updated: section 2 built.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): step 7 (accessibility) built: subtitles drawn on Android in the system caption style (they were not shown before), the seek bar read as a time.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): step 6 (Windows) built: stay awake, single instance, file associations, jump list, dark title bar, `jdk.accessibility`.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): step 5 (macOS) partly built: Now Playing and media keys, display kept awake while playing, Window and Help menus.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): step 4 (phone) built: background audio, touch gestures (seek, volume, brightness, fill/fit, 2× while held), video orientation, predictive back. [Google Play](google-play.md): the media-playback foreground service declaration.
* **Update**: the GitHub owner is now `kumasumit` (renamed from `kumarsumit17` by the owner). The update checker, the release workflow (ks-utility's shared workflow), the submodule link and every document point at it. Copies up to v1.6.0 only accept downloads under the old name, so they cannot update themselves to the next release: people download it once by hand, after which in-app updates work again.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): platform tags again (owner's rule, KS-Suite d373527): `android-v`, `google-tv-v`, `mac-v`, `windows-v`, with a plain `vX.Y.Z` releasing every platform. 0368fb6 reverted. v1.6.0 already reads the release list, so it is the bridge release.

# 2026-11-25

* **Update**: [Dependencies](dependencies.md): new dependency `androidx.tvprovider:tvprovider` 1.1.0 (Apache-2.0), owner's decision 3 in the per-platform plan: writes the Google TV Watch Next row, which has no platform API without it. Adds only `jspecify` 1.0.0; `androidx.annotation` and `androidx.core` were already in the tree.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): step 3 (Google TV) built: Continue watching row, hold to seek, up/down show the controls, frame-rate matching switch. [Plugins](plugins.md): new built-in Resume plugin.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): owner's decisions. Background audio on the phone and the Continue watching row on Google TV: yes (`androidx.tvprovider` added). Windows SMTC: after the other Windows items. [Bundled libVLC and third-party plugins](plan-bundled-vlc-and-plugins.md): section 2 (desktop plugin jars) approved.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): back to one version for every platform (new suite rule). One plain `vX.Y.Z` tag releases all four builds; the per-platform tags and the bridge release are dropped. Each build is still tuned to its platform.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): picture-in-picture buttons (media session on Android 13+, the app's own on Android 8 to 12); cold start measured with the library baseline profiles (about 180 ms on the emulator), so no app-specific profile generator for now.
* **Update**: [Per-platform optimization plan](plan-per-platform.md): TV results recorded. The R8 build plays on the 32 to 85 inch emulators with remote play/pause and no crashes; 100 inch needs a recheck.
* **Update**: [Dependencies](dependencies.md): `androidx.media3:media3-session` 1.11.1 added for the media session of both Android apps (headset, Bluetooth, TV remote, Assistant and picture-in-picture controls); it adds `androidx.media:media` 1.7.0, the rest (media3-common, Guava) was already there. [Constraints](constraints.md): Android audio focus, media session, decoder fallback, picture-in-picture auto-enter and R8. [Per-platform plan](plan-per-platform.md): step 2 tested on the 1080p TV emulator.
* **Update**: [Per-platform plan](plan-per-platform.md): step 1 built (one tag per platform, ks-utility v0.10.0) and step 2 partly built (Android audio focus, media session, decoder fallback, picture-in-picture auto-enter, R8).
* **Creation**: [Desktop engine benchmark](engine-benchmark.md) added: libVLC uses about half the CPU of libmpv in the app's frame path on macOS; the desktop builds stay on libVLC.
* **Update**: [Bundled libVLC](plan-bundled-vlc-and-plugins.md): libVLC's plugin cache is written into the finished app, so the first start after install takes about 1 s instead of over a minute.
* **Creation**: [Per-platform optimization plan](plan-per-platform.md) added: an audit of each build and a per-platform plan (look and input, startup, hardware decoding, packaging, media sessions and OS integrations, accessibility) with an own version per platform; approved by the owner with one tag per platform (`mac-v`, `windows-v`, `android-v`, `google-tv-v`).
* **Update**: [Constraints](constraints.md), [Third-party licences](licences.md) and [Bundled libVLC](plan-bundled-vlc-and-plugins.md): the desktop app plays only through its bundled libVLC and no longer looks for an installed VLC (owner's decision). `JAIPLAYER_VLC_PATH` stays for diagnosis; `-PnoBundledVlc` is gone.
* **Update**: `ks-utility` moved from `v0.7.0` to `v0.9.0` (more languages, the translation tools; [ks-utility translation tools](https://github.com/kslabs-apps/ks-utility/blob/main/specs/translating.md)).
* **Creation**: [Smooth playback](smoothness.md) added: desktop frames as YUV planes converted on the GPU through three rotating buffers (no copies, no shared waiting), coalesced seeks with live scrubbing, playback speed 0.25×–4× with a fine 0.05× control, the `JAIPLAYER_PERF` measurements and a speed test.
* **Update**: [Bundled libVLC and third-party plugins](plan-bundled-vlc-and-plugins.md): section 1 built (owner chose option a). The desktop installers carry libVLC 3.0.24 with only its LGPL plugins, selected from each plugin's declared licence plus a list of plugins that link GPL libraries; `COPYING.LIB` and `PLUGINS.txt` ship with it. Section 2 still awaits the owner.
* **Update**: [Constraints](constraints.md) and [Third-party licences](licences.md): desktop no longer needs VLC installed; the loader tries `JAIPLAYER_VLC_PATH`, an installed VLC, then the bundled copy.

# 2026-11-24

* **Creation**: [Bundled libVLC and third-party plugins](plan-bundled-vlc-and-plugins.md) added: proposal for bundling libVLC (LGPL plugins only, recommended) and desktop-only third-party plugin jars, awaiting the owner's choice.
* **Creation**: [Google Play](google-play.md) added: the Play bundles, the listing in `shared/play-listing/` (English and Hindi text, icon, feature graphic, TV banner, phone and TV screenshots), `PRIVACY.md`, the Play Console answers and the owner's steps.
* **Update**: [Constraints](constraints.md): the AABs are the Google Play build (`play` build type: no in-app updater, no `REQUEST_INSTALL_PACKAGES`); the APKs keep the updater. Releases also build an Intel dmg (ks-utility v0.7.0 `mac-intel`).
* **Update**: [Constraints](constraints.md): the Google TV app opens files through an in-app media browser (MediaStore, USB drives included, D-pad navigable) instead of the system picker many TVs lack; http(s) streams in Recent files show their host instead of "File not found".
* **Update**: [Constraints](constraints.md) and [Module layout](module-layout.md): separate phone and Google TV apps from v1.2.0. `mobile/android` and `tv/google-tv` are application modules with the same package name and keystore (TV versionCode + 1,000,000,000 for Google Play); the activity, manifest, pickers and updates moved to `shared/src/androidMain`; each app updates to its own build (ks-utility v0.6.0 `GOOGLE_TV`). v1.1.0 shipped the new update checker with one APK first, so installed copies choose the right file.

# 2026-11-23

* **Update**: [Constraints](constraints.md): `ACTION_VIEW` also accepts `http`/`https` stream links (ks-streamflix's "Open in KS JaiPlayer"), with plain http allowed and `EXTRA_TITLE` as the name.
* **Update**: Release: tag `v1.0.0` was never released: its run built and verified every file, but the shared workflow (ks-utility `v0.4.0`) named the signed APK `-UNSIGNED` and the publish check stopped it. The first release is `v1.0.1`, with ks-utility `v0.4.1`.
* **Creation**: [Plugins](plugins.md) added: a minimal core, the `JaiPlugin` API, the built-in Recent files and Tracks plugins.
* **Update**: [Plan for the first milestone](plan-v1.md): plugins, TV series and playback speed in the core, app updates, the shared release workflow, software decoding on macOS, first release v1.0.0.
* **Update**: [Overview](overview.md), [Constraints](constraints.md), [Module layout](module-layout.md): the built layout and engines (libVLC through JNA instead of vlcj).
* **Update**: [Dependencies](dependencies.md): first dependencies added, each with its reason: Compose Multiplatform (runtime, foundation, ui, material3 1.9.0, resources) for the one shared interface; kotlinx-coroutines (core, swing, android) for the engines' threads; JNA 5.19.1 to call libVLC without native code; Media3 1.11.1 (exoplayer, ui-compose) for Android and TV playback; androidx.activity-compose for the Android entry point. ks-utility pinned to v0.3.0 (language files, app updates).
* **Creation**: [Plan for the first milestone](plan-v1.md) approved by the owner: libVLC through our own JNA binding on desktop (instead of GPL-3.0 vlcj), Media3 ExoPlayer on Android and Google TV, one shared `PlayerEngine` interface and Compose Multiplatform UI.
* **Creation**: [Third-party licences](licences.md) added.

# 2026-11-21

* **Update**: [Dependencies](dependencies.md): `ks-utility` added as a git submodule for shared generic utilities.
* **Initialization**: `specs/` created as an Open Knowledge Format (OKF) v0.2 bundle with this log and `index.md`.
* **Creation**: [Overview](overview.md), [Constraints](constraints.md), [Module layout](module-layout.md) added as drafts, from `README.md` and `CLAUDE.md`.
* **Creation**: [Dependencies](dependencies.md) added: third-party dependencies are kept to the minimum.
