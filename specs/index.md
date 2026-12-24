---
okf_version: "0.2"
---

# Product specifications

* [Overview](overview.md) - What JaiPlayer is for, the platforms it runs on and its tech stack.
* [Desktop engine benchmark](engine-benchmark.md) - Measured comparison of libVLC and libmpv on macOS in KS JaiPlayer's own frame path, and the decision to stay on libVLC for the desktop builds.

# Plans

* [Issues](issues.md) - The ledger of JaiPlayer's issues, each with its ID, when it was found, its fix and the regression test that keeps it fixed.
* [Release notes 1.16.1](release-notes-1.16.1.md) - What 1.16.1 fixes, in plain words, and that Windows is no longer a Beta.
* [Progress](progress.md) - JaiPlayer's checkpoint: phase, work done, pending tasks, blockers and the exact next action.
* [Audit against the suite standards](plan-standards.md) - KS JaiPlayer checked against KS-Suite's architecture, security and storage standards, with each item classified and the plan for the next release.
* [Release 1.13 plan](plan-release-1.13.md) - The scope and acceptance criteria of the consolidated 1.13.0 candidate - the secure playback contract, macOS picture-in-picture and performance work.
* [The fast DEV loop](dev-loop.md) - How a fix goes from the code to the Mac, the phone and the TV without waiting for CI, and when the one CI DEV build runs.
* [Playback plan](plan-playback.md) - The consolidated, owner-approved playback plan (2026-11-28) in phases with gates; it replaces the "Playback Optimization and StreamFlix Readiness" brief.
* [Audio codec compatibility](plan-audio-codecs.md) - P1-A of the playback plan - which audio codecs play on each platform, the options for the missing ones with their licence, size and cost, and the recommendation for Gate 2.
* [Song tags](song-tags.md) - How JaiPlayer reads a song's title, artist, album and cover from the file and where they show.
* [Android playback CPU](plan-android-cpu.md) - How JaiPlayer's CPU use during Android playback is measured (whole device first), how it compares with other players, and what is ruled in or out.
* [macOS playback](plan-macos-playback.md) - How JaiPlayer's playback cost on macOS is measured, and the results of Job 2 of the playback optimization brief (10-bit frame path).
* [Per-platform optimization plan](plan-per-platform.md) - Approved plan for making each build (macOS, Windows, Android phone, Google TV) its own app with its own version, tuned to its OS.
* [Plan for the first milestone](plan-v1.md) - The playback engine on each platform, the shared player interface and UI, the first feature set, languages, packaging, build order and what is left for later.

# Specifications

* [Playback contract](playback-contract.md) - What a host app may rely on from the playback module - version, transport security, error codes and the capability report.
* [Plugins](plugins.md) - The minimal core of JaiPlayer and the plugin API that adds every other feature, with the built-in plugins.
* [Writing a desktop plugin](writing-plugins.md) - How to build a third-party JaiPlayer plugin as a jar for the macOS and Windows apps, and how the app finds, switches and loads it.
* [Release version check](release-version-check.md) - How JaiPlayer picks a build's version, the check that stops a build whose files report the wrong one, and how to verify a release's attestations.
* [Handoff to ks-utility - release versions](handoff-ks-utility-release-version.md) - What ks-utility's shared release workflow should change after KS JaiPlayer 1.12.0 was published with a DEV version.
* [Playback module](playback-module.md) - The playback engine of JaiPlayer as a Gradle module that another app can include - its API, how to add it, and what the host app takes on.
* [Audio effects](audio-effects.md) - The audio presets, bass and dialogue controls and custom equalizer of JaiPlayer, how each platform applies them, their limits, and how they are tested.
* [Smooth playback](smoothness.md) - How desktop video reaches the screen without stalls, how seeking and playback speed behave, and how smoothness is measured.
- [Benchmarks](benchmarks.md) - the measurement data file, the private benchmarks page, and the update rule at each release.

# Policies

* [Dependency verification](dependency-verification.md) - Every library and plugin Gradle downloads, ks-utility's included builds too, must match the SHA-256 in gradle/verification-metadata.xml, or the build stops; how to update the file when a dependency changes.
* [Constraints](constraints.md) - The platform constraints every change to JaiPlayer must keep.
* [Dependencies](dependencies.md) - Third-party dependencies are kept to the minimum; the order of preference and what must be reported for each new one.

# Reference

* [Module layout](module-layout.md) - Which Kotlin Multiplatform module holds what.
* [Third-party licences](licences.md) - The licence of every playback engine and library JaiPlayer uses or considered, and whether it fits the app's MIT licence.
* [Google Play](google-play.md) - What JaiPlayer needs on Google Play, what is ready in the repository, and the steps the owner does in the Play Console.
* [Bundled libVLC and third-party plugins](plan-bundled-vlc-and-plugins.md) - Proposal, awaiting the owner's choice, for shipping libVLC inside the desktop apps and for letting people add their own plugins.
* [Built-in self-test](self-test.md) - How a DEV build of JaiPlayer tests itself (KS_SELFTEST=1 on desktop, an androidTest suite on the phone and Google TV), what it covers, and why a production build holds none of it.
* [DEV builds side by side](dev-variant.md) - How a DEV build of JaiPlayer (-PksVariant=dev) installs next to the production app on every platform without touching it.
* [Names](names.md) - The app is called JaiPlayer since 2026-12-16; what people see has the new name, and everything an installed copy is found by keeps the first one, KS JaiPlayer.
* [Log](log.md) - Dated log of changes to JaiPlayer specifications.
* [Progress archive](archive/progress-archive.md) - Earlier checkpoints archived out of `progress.md`.
* [Log archive](archive/log-archive.md) - Earlier specification log entries archived out of `log.md`.
