---
type: Specification
title: Release version check
description: How KS JaiPlayer picks a build's version, the check that stops a build whose files report the wrong one, and how to verify a release's attestations.
tags: [release, versioning, ci, attestation]
---

# Release version check

## Which version a build carries

| Build | Version |
|---|---|
| Production (`-PksVariant` not `dev`) | the release tag (`GITHUB_REF_NAME` on a tag run), else `-PversionName`, else the latest git tag; `X.Y.Z` only. `-PksDevVersion` is ignored |
| DEV (`-PksVariant=dev`) | `-PksDevVersion`, else `-PversionName` |

Code: `ReleaseVersions.choose` in `build.gradle.kts`.

## The check

Every APK, AAB, dmg and msi build is followed by a check of the built file itself; a wrong version
fails the build job, so the publish job never runs.

| File | What must report the version |
|---|---|
| APK | `versionName` (`aapt2`) |
| AAB | `versionName` in the bundle's manifest |
| dmg | `CFBundleShortVersionString` (numbers) and the app's own `jaiplayer.version` |
| msi | `ProductVersion` (numbers) and the app's own `jaiplayer.version` |

A production file reporting a `-dev` version, or any version other than the release's, fails. The
rules are tested with every test run (`testReleaseVersionRules`, part of `:shared:check`).
`-PksCheckFiles=<folder>` runs the check on other built files.

## Why (1.12.0)

1.12.0's files reported `1.12.0-dev+9d9a815`: ks-utility's release workflow passes `-PksDevVersion`
on production runs too, and the build preferred it. The app reads such a version as a DEV build and
never checks for updates. The check, run on the published 1.12.0 apk, aab and arm64 dmg, rejects all
three. DEV builds could not show the fault, so the production path is now what is checked.

## Verifying attestations

The release is built and attested by ks-utility's shared workflow, so the signer is not this
repository and `gh attestation verify -R` alone fails. Name the signer:

```bash
gh attestation verify <file> -R kslabs-apps/jaiplayer --signer-repo kslabs-apps/ks-utility --source-ref refs/tags/vX.Y.Z
```

All eight 1.12.0 assets verify this way, to commit `9d9a815`.
