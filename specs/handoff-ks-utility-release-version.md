---
type: Plan
title: Handoff to ks-utility - release versions
description: What ks-utility's shared release workflow should change after KS JaiPlayer 1.12.0 was published with a DEV version.
tags: [handoff, ks-utility, release, ci]
---

# Handoff to ks-utility: release versions

Found 2026-11-29. **For ks-utility; nothing there was changed from this repository.**

**Fault.** `.github/workflows/kotlin-app-release.yml` always sets `dev_name`
(`<version>-dev+<sha7>`, step "DEV or production") and passes `-PksDevVersion=<dev_name>` to the
Android, macOS and Windows builds, on tag (production) runs too. An app that prefers it publishes a
DEV version: KS JaiPlayer 1.12.0 did, and its installs never check for updates.

**Wanted.**
1. Send the DEV version only for DEV builds: on a release run, do not pass `-PksDevVersion` (or pass
   it empty), and pass `-PversionName=<tag version>` as now.
2. Before publishing, verify in the workflow that every built file reports exactly the tag's version
   and no `-dev`: APK and AAB `versionName`, the dmg's `CFBundleShortVersionString` and the app's
   version, the msi's `ProductVersion`. KS JaiPlayer does this in its own build meanwhile
   ([Release version check](release-version-check.md)).
3. Check the other apps that call the workflow for the same preference.
4. In the release notes or docs, give the attestation command with
   `--signer-repo kslabs-apps/ks-utility`; without it verification fails.
