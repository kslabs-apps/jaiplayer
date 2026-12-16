---
type: Policy
title: Names
description: The app is called JaiPlayer since 2026-12-16; what people see has the new name, and everything an installed copy is found by keeps the first one, KS JaiPlayer.
tags: [names, identity, upgrade, dev-variant]
---

# Names

The owner decided on 2026-12-16 that every app takes its KS Labs name in its first release from `kslabs-apps`. KS JaiPlayer is now **JaiPlayer** (DEV: **JaiPlayer DEV**), on every platform and in Hindi too, in Latin letters. The Windows Start menu folder is **KS Labs**. Plans, the log, old release notes and measurements keep the name of their time.

# What never changes

`NamesTest` (`:shared:desktopTest`) pins these.

| What | Value (DEV) | Why |
|---|---|---|
| Application and bundle ID | `com.ks.jaiplayer` (`.dev`) | An update replaces the installed app; a Mac keeps its permissions and its default apps for files |
| Windows UpgradeCode | as in `desktop/windows/build.gradle.kts` | The installer removes the program with the old name |
| Settings, recent files, resume positions | `java.util.prefs` node `com/ks/jaiplayer` (`-dev`) | They stay |
| Plugins folder | `KS JaiPlayer/plugins` (`KS JaiPlayer DEV/plugins`) in Application Support or `%APPDATA%` | Added plugins stay |
| Downloads, and the single-instance lock on Windows | `~/Library/Caches/com.ks.jaiplayer`, `%LOCALAPPDATA%\KS JaiPlayer` | Old downloads are still cleaned up; a second launch finds a running older version |
| Release files, the updater's app id, the keystore, issue prefix | `ks-jaiplayer-…`, `com.ks.jaiplayer`, `JP` | Installed copies take their update by the file's name and id |
| Plugin manifest keys | `JaiPlayer-Plugin-…` | Never held the prefix |

# What follows the name

| What | Effect |
|---|---|
| Mac app file | `JaiPlayer.app` stands beside `KS JaiPlayer.app`: the old one goes to the Bin by hand, once |
| Windows install folder, program file, shortcuts | New (`JaiPlayer`, `JaiPlayer.exe`); the installer removes the old ones. Nothing a user owns is kept there. An icon pinned to the taskbar must be pinned again |
| Windows file types | Registered again by the new installer. Windows may ask once more which app opens a file |
| Android label, Google TV banner | Change with the update |

The app has no start at login, no firewall rule and no background service, so there is nothing else to move.

# Updating

- **By hand, once:** the KS JaiPlayer versions look for updates at the repository's old address.
- **Not tested yet:** the upgrade from an installed KS JaiPlayer on a real Windows computer.
