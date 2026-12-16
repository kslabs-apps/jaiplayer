---
type: Reference
title: Release notes 1.16.1
description: What KS JaiPlayer 1.16.1 fixes, in plain words, for the GitHub release page.
tags: [release, notes, windows]
---

# KS JaiPlayer 1.16.1

**Windows is no longer a Beta.** The owner has tried it on a real Windows 11 laptop, at several screen scales.

## Fixed on Windows

- The menu bar (File, Playback, View, Help) now changes language at once, with no restart (JP-012).
- The menu bar follows the theme: dark when the app is dark, light when it is light, and System default follows Windows (JP-013). The title bar follows too.
- Leaving full screen puts the window back exactly as it was: its size, its place, and maximised if it was maximised, at any Windows scale such as 125% or 150% (JP-014).
- The window cannot be made smaller than 480 x 360 (at the screen's scale), and the home screen scrolls, so nothing is cut off in a small window (JP-014).
- F11 works right after a menu is closed with Escape (JP-015).
- No more "Reentry into ignoringRedrawRequests" error when leaving full screen for the first time (JP-016).
- A file that is missing or is not media gives a message ("Can't play …") at once, in English and Hindi, instead of a black player; the message goes away when you open another file, and such a file is not added to Recent files (JP-025, JP-027, JP-028). A missing file given on the command line gets the same message (JP-026).
- Help, Check for updates shows its whole answer even in a small window, and the Check for updates button stays pressable on a phone and a TV (JP-022, JP-023, JP-024).
- A DEV build installs over an earlier DEV build of the same version (JP-019).
- The minimum window size is the same 480 x 360 at every Windows scale (JP-029).
- The window remembers its size and place when you close the app and open it again, and comes back on a screen that is still there.

## Known

- In a very small window, the volume slider can touch the "Audio" label in the player and a long title is cut off. This is in ks-utility's player screen and is planned there.

Built on ks-utility (the version is in the release notes the build writes).
