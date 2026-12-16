---
type: Plan
title: Release 1.13 plan
description: The scope and acceptance criteria of the consolidated 1.13.0 candidate - the secure playback contract, macOS picture-in-picture and performance work.
tags: [plan, release, scope]
---

# Release 1.13 plan

Owner's priority (2026-11-29, KS-Suite progress): all remaining approved features, performance work
and the secure reusable playback contract in **one** consolidated DEV candidate where practical,
under the suite's autonomous-execution rule. Done work is not restarted. One release pull request.

## Scope and acceptance

| # | Item | Accepted when |
|---|---|---|
| 1 | [Playback contract](playback-contract.md): pinned https on Android, error codes, capability report | The tests in this repository pass: a pinned stream plays with the right key and is refused with another, on first and later requests; each error code is reached by its cause |
| 2 | Desktop pinned https through a [loopback proxy](playback-contract.md#desktop-pinned-streams) (owner, 2026-11-29: "Lets add it to 1.13.0") | Tests pass for: pinned key accepted, wrong key refused, byte range and seek, HLS, the local secret enforced; no keys or tokens in logs; it ends with the player; checked on macOS and Windows |
| 3 | Picture-in-Picture on macOS (parked from 1.12.0 by the owner) | The picture fills the PiP window, its buttons drive the player, normal playback is unchanged. If the shifted picture cannot be fixed, it stays out and is reported |
| 4 | Performance: no drawing while the window is hidden; the first two items of the ranked list in [macOS playback](plan-macos-playback.md); the Android 4× check (P1-D) | Each change is kept only with a before-and-after gain beyond noise, with playback unchanged |
| 5 | The Mac and Windows apps open web links | An http(s) link given to the app plays |
| 6 | Candidate | All tests pass, DEV builds for all platforms, checks on the Mac, the test phone and the Google TV, compared with 1.12.1 |

## Web links on desktop

A link given on the command line plays (macOS: `open -a "KS JaiPlayer" --args <link>`; Windows: the
exe with the link, also handed to a running window). On macOS, `open -a "KS JaiPlayer" <link>`
(without `--args`) plays only when the app already runs: macOS does not deliver a link at start to
an app that does not claim the `http` scheme, and claiming it would offer JaiPlayer as a web
browser. Checked on the Mac with a local server (MP4 and HLS); Windows not checked by hand.

## Not in this release

Server identity, pairing and remote access (StreamFlix's own); a playlist in the module; DASH on
Android.

## Candidate

`1f2fb25`, DEV run [46249299434](https://github.com/kslabs-apps/jaiplayer/actions/runs/46249299434):
all jobs green. Items 1 and 3–6 met; item 2 met on the Mac, while on Windows only its unit tests ran
(CI). Measurements: [macOS playback](plan-macos-playback.md), [Android playback](plan-android-cpu.md).

## Released

[v1.13.0](https://github.com/kslabs-apps/jaiplayer/releases/tag/v1.13.0) from `1f2fb25` on 2026-11-29, and `playback-v1.0.0` on the same commit.

## At the release

Owner's decision (2026-11-29): the module's tag is published with this release. After the owner
approves the exact commit and the release is out: tag that commit `playback-v1.0.0`, then send the
tag and the [contract](playback-contract.md) to the StreamFlix and KS-Suite sessions.

## Needs the owner or hardware (reported, not blocking the rest)

Real HDR films and a check on HDR screens; Windows by hand; listening tests of the audio presets.
