---
type: Reference
title: Benchmarks
description: The measurement data file and the private benchmarks page that shows it, and how both are kept up to date at each release.
tags: [performance, benchmarks, release]
---

# Benchmarks

- **Data:** [benchmarks.json](benchmarks.json) is the source of truth for the page: one record per
  measurement (date, version, commit, device and OS, test, file or case, value, unit, method,
  precompiled), with the releases, devices and the page's version history. Only measured figures go
  in; an unknown field stays empty. The reasoning behind a figure stays in its own spec
  ([Android](plan-android-cpu.md), [macOS](plan-macos-playback.md),
  [Smooth playback](smoothness.md), [Engine benchmark](engine-benchmark.md),
  [Audio codecs](plan-audio-codecs.md)). Colour readings and memory breakdowns are only there.
- **Intel Macs:** dropped after 1.13.0. Its Intel figures stay as history; none are added.
- **Page:** [benchmarks.html](benchmarks.html), published privately as
  <https://claude.ai/artifact/5DeyxFmMfxVsGPKz3Gbhsa>, with the data file beside it.
- **Each release** (owner's request, 2026-11-29): as part of the release report, add the new
  measurements to the data file and republish the same page. The page shows which model and effort
  made it; each republish adds a `pageVersions` entry with the model and effort read from the
  session's own details.
