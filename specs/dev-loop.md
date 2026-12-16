---
type: Playbook
title: The fast DEV loop
description: How a fix goes from the code to the Mac, the phone and the TV without waiting for CI, and when the one CI DEV build runs.
tags: [dev, build, testing, ci]
---

# The fast DEV loop

For fixes during a test round (owner, 2026-11-29: DEV builds must be very fast).

1. Fix, then run `scripts/dev-loop.sh`. It runs the tests the changes touch, builds the DEV build on
   this Mac and installs it on the Mac and over adb on the phone and Google TV. A failed test stops
   it before anything is built or installed.
2. Batch the round's fixes. Commit as usual, and push `dev` **once per round**, not once per fix.
3. One CI DEV build per round, for the commit the owner accepts
   (`gh workflow run release.yml --ref dev -f version=X.Y.Z -f platform=all`, or one platform). It
   builds and verifies all platforms with every test, and stays the build a release is approved
   from ([Release 1.13 plan](plan-release-1.13.md) shows the form). A newer DEV build of the same
   platform cancels the one still running; tag releases are never cancelled.

## The script

`scripts/dev-loop.sh [mac] [phone] [tv] [--all-tests] [--plan]`

- Changes count from `origin/dev` (`KS_BASE=<commit>` picks another). After a push there are none:
  name the targets.
- Gradle files, the version catalog, the `ks-utility` pin and anything unknown count as everything.
- The Mac gets the app image without ProGuard, AppCDS or a dmg, as
  `/Applications/KS JaiPlayer DEV.app`; the app it replaces stays in `build/dev-loop/previous` until
  the next run. The phone and TV get the release APKs (R8), as CI builds them.
- Windows is built and tested only by CI.
- Not a place to measure start time or CPU: measure the CI build.

## Android signing

The phone and TV already hold DEV builds signed with the DEV key, so a local build needs the same
key. The owner puts a properties file outside the repository, by default
`~/.ks/jaiplayer-dev-signing.properties` (`KS_DEV_SIGNING` names another), with `storeFile` (full
path of the **DEV** keystore), `storePassword`, `keyAlias` and `keyPassword`, readable by the owner
only (`chmod 600`). Never the production key. The script passes the values to Gradle without
printing them. Without the file it skips Android and says so; it never uninstalls an app.

## Times

| | Before | Now |
|---|---|---|
| A fix on the Mac | a CI DEV build and a manual install: 12 to 25 min | 33 s for a changed desktop file (its tests, build, install; the M-series Mac, warm) |
| All tests, build and install on the Mac, warm | - | 20 s |
| Both release APKs, FFmpeg already built | - | 60 s |
| FFmpeg on a clean build | 40 s each time | under 1 s from the build cache |

CI DEV runs of 2026-11-29, before: 6.8 to 24.6 minutes (the last two green ones 12.1 and 13.9).
Every job started without a Gradle cache: ks-utility's shared workflow saved caches only on the
default branch, where these builds never run.

With ks-utility's `dev` 5aa7b62, all platforms, in seconds per job:

| Job | Before, 46249299434 | Filling the caches, 46280319359 | Cached, 46281486804 |
|---|---|---|---|
| Android and Google TV | 487 | 424 | 323 |
| macOS arm64 | 342 | 425 | 223 |
| Windows | 415 | 450 | 286 |
| macOS Intel | 630 | 571 | 597 |
| Whole run, minutes | 13.9 | 12.9 | 13.1 |

The whole run barely moved: the jobs run in parallel and the Intel one is the longest. Its tests
fell from 298 to 58 s, but building the dmg took 437 s against 290 s (one run each; the packaging
steps mostly do not come from the cache). Building only the platforms a round needs
(`-f platform=android`, `google-tv`, `mac` or `windows`) avoids it for Android and Windows rounds.

## Back on a ks-utility tag

`release.yml` calls ks-utility's release workflow at `@main` and the `ks-utility` pin is on its
newest tag, `v0.23.1`, which knows the `native-cache-*` inputs. To try unreleased ks-utility work
again, a DEV build moves the pin to the `dev` commit and the caller to `@dev`; both go back before a
production release.
