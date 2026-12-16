---
type: Plan
title: macOS playback
description: How JaiPlayer's playback cost on macOS is measured, the results of Job 2 of the playback optimization brief (10-bit frame path), and the native video layer and true HDR trial, and the native video layer built from it.
tags: [macos, performance, playback, libvlc]
---

# macOS playback

Job 2 of the brief "Playback Optimization and StreamFlix Readiness". The [Android rule](plan-android-cpu.md) applies: compare on the whole device, with the same file, machine and method.

## Method
- MacBook, Apple M5 (10 cores), macOS 27.2.1, on battery, sound muted, nothing else building or playing.
- Release app images (`createReleaseDistributable`, DEV variant): **before** is `5cdace2`, **after** is the change, built the same way. Run from the executable with the file as argument and `JAIPLAYER_PERF=1`.
- The window is set to 1280×748; each run warms up for about 14 s and is then measured for 30 s. Runs alternate before and after, 2 rounds. A run with the window covered, or with another busy process, is thrown away.
- **Whole device**: busy time of all CPUs (`host_statistics`), percent of one core (1000 % in all). **App**, `VTDecoderXPCService`, `WindowServer`, `coreaudiod`: CPU time from `ps`. **GPU**: the mean of `ioreg`'s "Device Utilization %". **Memory**: `footprint`.
- Clips (made with ffmpeg, test pattern): 4K30 HEVC 10-bit 20 Mb/s without subtitles (VideoToolbox), the same with a subtitle track shown (software decoding), 1080p60 H.264 10 Mb/s (VideoToolbox, the control).
- Whole-system power (`AccumulatedSystemLoad`) was too noisy over 30 s to show a difference (5.7 to 17.8 W) and is not used.

## Change
libVLC 3 proposes a chroma to the video callbacks; the app always asked for 8-bit `I420`. For VideoToolbox's 10-bit frames (`CVPP`) it now asks for `P010`, a plain copy, and the GPU shader reads the 16-bit planes ([Smooth playback](smoothness.md)).

## Results
Two rounds each; all runs showed every frame, with no crash.

| Case | | App CPU | Whole device | GPU | Memory |
|---|---|---|---|---|---|
| 4K 10-bit, VideoToolbox | before | 50.7–51.3 % | 123–134 % | 20–42 % | 490–530 MB |
| | after (P010) | **33.2–34.6 %** | **116–120 %** | 35–37 % | 567–600 MB |
| 4K 10-bit + subtitles, software | before | 71.7–72.6 % | 136–141 % | 19–23 % | 1.57–1.62 GB |
| | tried: 16-bit planar to the GPU (`I0AL`) | 81.7–81.8 % | 156–165 % | 37–47 % | 1.69 GB |
| | after (converted to `I420` as before) | 70.9 % (1 clean round) | 141 % | 19 % | 1.56 GB |
| 1080p60 8-bit, VideoToolbox (path unchanged) | before | 32.9–33.5 % | 133–140 % | 30 % | 470 MB |
| | with the change | 31.1–31.7 % | 126–132 % | 29–30 % | 405 MB |

## Findings and decisions
- **Kept: P010.** App CPU for 4K 10-bit falls by about a third (17 points), the whole device by about 10 points. The cost: about 70 MB more memory (frames twice the size) and, in most runs, a busier GPU. Battery effect not proven either way.
- **Not kept: 16-bit planar from software decoding.** libVLC's conversion to 8-bit costs less than uploading frames twice the size: +10 CPU points and +15–25 for the whole device when it was tried.
- 8-bit video is unchanged.
- Colours: P010 of 3840 or 2160 and larger now uses BT.2020 weights (it used BT.709 before). HDR tone mapping came later (see "HDR colour").
- The test pattern is one kind of content; real films, Windows and Intel Macs are not measured.

## Against VLC and IINA

JaiPlayer DEV `63e650c` (CI build), VLC 3.0.24 and IINA 1.5.1 with their default settings, method as above (VLC and IINA have their own window chrome; video about 1280×720 in each). Files: 1080p60 H.264 10 Mb/s with AAC; Blu-ray style 1080p23.976 H.264 36 Mb/s with AC-3 5.1; 4K23.976 HEVC 10-bit HDR10-tagged 61 Mb/s with E-AC-3 5.1 (all test pattern). Clean runs only, 2 or 3 each; VLC on 4K has one.

| File | Player | App CPU | Whole device | GPU | Memory | Sound starts after |
|---|---|---|---|---|---|---|
| 1080p60 | JaiPlayer | 30–32 % | 126–138 % | 28–31 % | 406–424 MB | 0.85–1.3 s |
| | VLC | **12–13 %** | **98–121 %** | **5 %** | **174–188 MB** | 1.1–1.2 s |
| | IINA | 27 % | 138–151 % | 60–62 % | 531–555 MB | **0.7–1.0 s** |
| Blu-ray style | JaiPlayer | 18 % | 86–88 % | 13–15 % | 413–458 MB | 1.2–1.3 s |
| | VLC | **9 %** | **76–82 %** | **1–3 %** | **175 MB** | 1.1 s |
| | IINA | 13–14 % | 95–96 % | 28 % | 372–380 MB | **0.7 s** |
| 4K HDR | JaiPlayer | 34–36 % | 118–126 % | 35–37 % | 592–667 MB | 1.2–1.6 s |
| | VLC | **12 %** | **88 %** | **8 %** | **176–184 MB** | 1.1 s |
| | IINA | 15–17 % | 98–119 % | 37–62 % | 574–695 MB | **0.7–0.9 s** |

- **Size** (installed): JaiPlayer DEV 195 MB (dmg 83 MB), VLC 148 MB, IINA 197 MB; production 1.11.3 is 230 MB.
- **Stability**: no crash and no exit in any run; JaiPlayer showed every frame in uncovered runs. Runs are about a minute each; there is no long soak or seek stress on the Mac.
- **Picture**: on the HDR-tagged clip JaiPlayer's colours are paler than VLC's and IINA's: it has no HDR tone mapping. The clip is a synthetic pattern, so a real HDR film is still to be compared.
- **Reading it**: VLC costs the least because it draws decoder frames itself, while JaiPlayer copies every frame into memory and uploads it to the GPU. JaiPlayer is level with IINA at 1080p60 and behind it on 4K and start time.
- "Sound starts after" is the time from launch to the player's first power assertion for audio output, one method for all three. Power draw was too noisy to compare.

## HDR colour (P0-B of the [Playback plan](plan-playback.md))

- **Not new:** 1.11.3 shows the same washed-out picture as DEV `63e650c` on the Jellyfin HDR10 clips (window screenshots, 1080p and 4K HEVC 10-bit, PQ, BT.2020): the PQ signal was drawn as if it were SDR.
- **Change:** the colour description is read from the file (`VideoColour`, MP4/MOV `colr`/`mdcv`/`clli`, Matroska `Colour`), since libVLC 3 does not report it. HDR and BT.2020 frames use a second variant of the existing frame shader (`PlatformDesktop.kt`): PQ or HLG to linear light (1.0 = 100 nits), highlight desaturation (0.5, exponent 2), the Hable curve from the peak (MaxCLL, else the mastering peak, else 10,000 nits for PQ and 1,000 for HLG, as VLC 3), BT.2020 to BT.709, sRGB. All on the GPU in the same pass; no frame copy or CPU conversion. SDR in BT.709 keeps the unchanged shader. The curve was chosen against VLC: on the same source frame, mean colour of the picture within (−2, 0, −7) of VLC 3.0.24's.
- **Colour test:** `VideoColourTest` draws PQ (with and without a peak) and HLG colours through the real shader and matches `HdrReference`, the same maths written separately in double precision, within 3 of 255 for P010 and 6 for I420 (rounded to 8 bits as libVLC does); `VideoColourReadTest` covers the MP4 and Matroska readers. 71 desktop tests, none failing.
- **Against VLC (screenshots, same window size, frames about a second apart):** mean colour of the picture (non-black pixels) 1080p (107, 83, 148) against VLC (114, 82, 161), 4K (104, 84, 148) against (112, 83, 161); saturation (mean channel spread) 64–65 against 79, before 37–38.
- **Cost (MacBook M5 on battery, 30 s windows, clean runs, every frame drawn):**

| File | Build | App CPU | Whole Mac | GPU | Memory |
|---|---|---|---|---|---|
| 4K HDR10 | before | 50.9–52.9 % | 113–133 % | 44.7–59.1 % | 603–631 MB |
| | tone-mapped | 52.1–58.8 % | 110–134 % | 50.3–57.5 % | 600–614 MB |
| 1080p HDR10 | before | 36.3–36.5 % | 86–104 % | 43.4–44.3 % | 485–492 MB |
| | tone-mapped | 35.3–36.8 % | 102–112 % | 46.8–47.7 % | 479–484 MB |
| 1080p SDR (Sintel) | before | 18.1–18.8 % | 81–84 % | 14.1 % | 463–477 MB |
| | tone-mapped build | 18.2–18.5 % | 73–87 % | 10.2–14.0 % | 462–494 MB |

  Interleaved 4K round: whole Mac 113–114 % before, 110–111 % after. No difference beyond noise; 1080p GPU about 3 points higher.
- **Limits:** a file whose container states no colours (some MP4s, http streams) still shows the old picture; the HEVC bitstream's own colour description is not read. The clips are synthetic patterns; real HDR films are not tested. Windows not tested (same shader).
- **True HDR output (not built):** IINA sends HDR to the display (EDR). JaiPlayer would need an extended-range drawing surface: a `CAMetalLayer` with `wantsExtendedDynamicRangeContent`, a linear or PQ colour space and a half-float pixel format, with tone mapping only to the display's current EDR headroom (`NSScreen.maximumExtendedDynamicRangeColorComponentValue`). Compose's Skia surface is 8-bit sRGB, so this belongs with the native video view trial (P1-C); on Windows it needs a DXGI HDR10 swap chain.

## Native video layer (route A, built 2026-11-29)

The owner approved route A of the trial below (Gate 3), and it is now how macOS shows video.
- **Code:** `shared/playback/native/JaiVideoLayer.m` (Apple frameworks only) is built by `:desktop:mac:buildVideoLayer` (xcrun clang, for the build Mac's chip, 58 KB). It goes into the app's resources (`macos/libjaivideolayer.dylib`), and the app image task tracks it as an input. `MacVideoLayer` loads it and implements `NativeVideoOutput` (shared `desktopMain`), which `VlcPlayerEngine` tries before its own frame path.
- **How it works:** libVLC's video callbacks are the helper's C functions, so the JVM does no work per frame. libVLC writes each frame into IOSurface-backed `CVPixelBuffer`s, P010 for 10-bit and NV12 for 8-bit (10-bit software decoding stays 10-bit). The buffers are tagged with the file's primaries, transfer and matrix, or the frame path's guesses when the file states none, plus its HDR10 metadata. An `AVSampleBufferDisplayLayer` directly under Compose's layer shows them; Compose draws see-through (`compose.interop.blending`) and the video surface clears its area.
- **HDR metadata:** `VideoColour.hdr` keeps the mastering display (24 bytes) and light level (4 bytes) in the HEVC SEI layout that CoreVideo takes. MP4 `mdcv`/`clli` are copied as they are; Matroska `MasteringMetadata`, `MaxCLL` and `MaxFALL` are converted (`VideoColourReadTest`).
- **Visible size:** libVLC hands over the decoder's buffer (1920×1088 for 1080p); its format callback's `video_format_t` also holds the visible size, and the pixel buffers are made that size, with the padding as extended pixels (otherwise 8 unwritten, green rows show).
- **Display rate:** frames closer together than half a refresh are skipped (none at 1×). On 60 fps video at 60 Hz, 2× skips 42 of 120 frames a second and 4× skips 148 of 240.
- **Fallback:** without the helper, or with `JAIPLAYER_VIDEO_LAYER=0`, the app draws frames with the frame shader as before. Windows always does.
- **Measured** (packaged DEV app, 2 rounds, method above, the layer against the same app with `JAIPLAYER_VIDEO_LAYER=0`):
  - App CPU: 4K HDR10 26–28 % against 48.5 %; 1080p HDR10 15–18 % against 26–29 %; Sintel SDR 10–13 % against 16.5–17 %.
  - Memory: the same or lower.
  - Frames: every decoded frame shown.
  - Start-up: 0.96–1.02 s, the same as before.
  - GPU: down to 1.5 % on 1080p HDR in the clean round. Round 0's GPU and WindowServer figures were raised by other activity on the Mac.
  - Colour: as in the trial (1080p HDR10 mean (128, 82, 197), saturation 115).
  - Subtitles: show.
  - Speed, seek and pause: work (`JAIPLAYER_TEST_STEPS`).
- **Not done yet:**
  - True HDR on an XDR display and a real HDR film.
  - Clicking the controls by hand, image subtitles and moving between displays.

## Picture-in-Picture

Built on the video layer (2026-11-29): `AVPictureInPictureController` with a sample-buffer content
source; the window's play, pause and skip buttons drive the player.

- **The shifted picture that kept it out of 1.12.0** was macOS showing the layer at its own size in
  the Picture-in-Picture window (reproduced in a 100-line AppKit program, macOS 27.2, so not Java or
  Compose). While it runs, the layer is given the window's size, followed ten times a second. The
  window is found by its class name (`PIPPanel`); were that to change, the picture would only be
  shifted again.
- Resizing the layer while the window closes crashed macOS's PIPAgent on every exit (it restarts by
  itself), so the following stops as soon as closing begins; no crash since.
- Checked with the DEV app: 1080p and 4K fill the window; pause, play, exit, a second start,
  closing the video and quitting while it runs. Not checked: the window's own buttons and resizing
  it by hand (the Mac does not let a session click that window), macOS 12 to 26.
- Without the video layer (Windows, or the layer off) there is no Picture-in-Picture.

## Native video layer trial (2026-11-28)

Owner-approved feasibility trial: show video without the app copying, converting and uploading every frame, and show true HDR. Trial code only, off unless `JAIPLAYER_VIDEO_LAYER` is set, never in an installer: `desktop/mac/trial/JaiVideoLayer.m` (Apple APIs only, built by its `build.sh`, 83 KB for arm64) and `vlc/NativeVideoLayer.kt`. libVLC 3 stays; IINA was used only as a behaviour reference. Each route puts a native layer directly under Compose's drawing layer (`compose.interop.blending` makes Compose see-through, and the video surface clears a hole); libVLC's video callbacks are C functions in the helper, so the JVM does nothing per frame.

- **A, `avsb`:** libVLC writes each frame into an IOSurface-backed `CVPixelBuffer` (P010 for 10-bit, NV12 for 8-bit). The buffer is tagged with the file's primaries, transfer, matrix and MP4 `mdcv`/`clli`, and an `AVSampleBufferDisplayLayer` shows it. macOS does the YUV conversion, HDR (EDR) and tone mapping.
- **B, `metal`:** the same buffers as Metal textures (no copy) go through our YUV shader onto a `CAMetalLayer`. For HDR the layer is RGBA16Float with `wantsExtendedDynamicRangeContent`, a BT.2100 PQ or HLG colour space and `CAEDRMetadata` (HDR10 from the file's metadata, or HLG), so macOS maps to the headroom.
- **C, `vout`:** libVLC's own `caopengllayer` output with `glconv_cvpx` draws VideoToolbox frames itself (no copy at all). VLC 3.0.24 hands over an NSView; the trial moves its layer under Compose, keeps the view's size in step with the window, and answers the view's backing-scale questions for Retina. The bundled libVLC lacks those plugins, so C ran on VLC.app 3.0.24's libVLC (`JAIPLAYER_VLC_PATH`).

**Measured** (MacBook M5 on mains power and charging, so no battery drain; method and files as above; 2 alternating rounds each; same app image with and without the flag):

| File | Path | App CPU | GPU | WindowServer | Memory |
|---|---|---|---|---|---|
| 4K HDR10 60 fps | today | 47–57 % | 46–56 % | 18–30 % | 620–653 MB |
| | A | 33–35 % | **2 %** | 16–17 % | 631–675 MB |
| | B | 36–37 % | 10–12 % | 20–25 % | 837–861 MB |
| | C | **21–22 %** | 13–16 % | 10–14 % | **531–540 MB** |
| 1080p HDR10 60 fps | today | 32–33 % | 35 % | 16 % | 477–485 MB |
| | A | 18 % | **2 %** | 17 % | 470–500 MB |
| | B | 20–21 % | 7–8 % | 20 % | 524–545 MB |
| | C | **15–16 %** | 11–24 % | 10–25 % | 511–548 MB |
| Sintel 1080p SDR 24 fps | today | 18 % | 4 % | 10 % | 456–470 MB |
| | A | **12 %** | **2 %** | 12 % | 438–459 MB |
| | B | 13 % | 3–4 % | 9 % | 467–481 MB |
| | C | 12–14 % | 7–14 % | 11–21 % | 482–499 MB |

- **Overlap:** another session played video in the same DEV app (same bundle id) and in VLC in short bursts during the later runs, so the route C rows and the window checks may include its load. GPU and WindowServer are whole-Mac counters, so they are the figures most affected; app CPU is per process. Repeat C before relying on its GPU figures.
- **Frames:** every run showed every decoded frame (A and B), and C lost none at 1×. Time to first picture: today 0.96–1.00 s, A 0.96–0.98 s, B 0.97–1.07 s, C 1.65–1.85 s (VLC.app's larger plugin set loads more slowly; libVLC is ready after 1.1–1.3 s instead of 0.7 s). Whole-Mac CPU was too noisy this session to rank (other apps ran).
- **Speed, seek and pause** (`JAIPLAYER_TRIAL_STEPS`, 24, 30 and 60 fps files): 0.25× to 4× play with frame intervals steady (standard deviation under 2 ms at 1×, 2× and 4×), and seek, pause and resume work in all three routes. At 4× on 60 fps, A hands the layer 233 frames a second and B 118 (more than the screen shows: a full build should drop to the display rate); 4K software decoding tops out at 53 fps in both.
- **Under the controls:** the controls, title and seek bar draw over the video in all routes, and embedded text subtitles show (libVLC blends them in A and B; C draws them itself). Resize and full screen follow the window in all routes. Clicking the controls, image subtitles (PGS) and moving between displays were not tried (one display, and no window-control approval during the run).
- **Covered or minimized:** playback goes on in all routes. A stops drawing like today's path (WindowServer 4 %, GPU 5 %). B keeps rendering (GPU 12 %) until it watches occlusion. C partly (WindowServer 25 %).
- **Colour, 1080p HDR10** (mean of non-black pixels in sRGB, saturation as mean channel spread; frames a few seconds apart): QuickTime (107, 89, 201) spread 118, A (131, 81, 197) 116, B (142, 77, 194) 117. Both match QuickTime's saturation, so macOS's own tone mapping is used. C (108, 76, 166) 90 matches VLC (116, 73, 165) 92, since it is VLC's tone mapping. Today's shader gives (113, 83, 154) 71. A file without colour information gets today's guess (10-bit UHD BT.2020, HD BT.709) in A and B. In B an untagged SDR file looks lighter than in A (its SDR colour space needs fixing).
- **True HDR not measurable here:** this Mac's built-in Liquid Retina is not an XDR display. Its EDR headroom is 2.0 at most and stayed at 1.0 during playback, so A and B showed tone-mapped SDR. The comparison with IINA and QuickTime by eye on an HDR display, and the 20-minute real 4K HDR film (no film folder named yet), remain.
- **Picture-in-Picture:** A can use the system's (`AVPictureInPictureController` with a sample-buffer content source, macOS 12+); B and C have none built in.
- **Unchanged by construction:** audio effects and presets (no audio code touched). http and HLS: the desktop engine still opens only local files, a separate item (P2) that no route changes.

**Go / no-go:** A **go** (lowest GPU, app CPU 30–45 % lower, same start, macOS HDR and tone mapping, system PiP, stops drawing when hidden, bundled libVLC unchanged). B **go as a fallback** only if the tone mapping must be our own: more memory, keeps drawing when hidden. C **no-go**: least CPU and memory, but SDR only (libVLC 3 has no EDR output), and it needs extra libVLC plugins (caopengllayer, glconv_cvpx, OpenGL, which Apple has deprecated). It also needs fragile workarounds (moving a view's layer, Retina override), slower start-up, and no fill mode.

**Recommended:** route A for SDR and HDR alike (approved by the owner on 2026-11-29, Gate 3). What remains copied is libVLC's one copy of each VideoToolbox frame into the IOSurface (no conversion, no upload). Removing that too would need libVLC 4 or a decoder of our own.

**Full implementation, size and risk** (about 1–2 weeks):
- Build the helper in packaging (xcrun clang on the macOS runner), or call the Objective-C runtime through JNA to avoid a native build.
- Read Matroska HDR metadata.
- Drop frames above the display rate.
- Add fill mode and PiP.
- Keep Compose's see-through mode working: `compose.interop.blending` is experimental, and the layer is found by Skiko's class name `AWTMetalLayer`. Compose updates could break this; a test that checks the layer tree would catch it.
- The current shader path stays as the fallback and for Windows.

**Windows:** what carries over is the flag, the see-through hole in Compose, reading colours and HDR metadata, and the step script. The native part does not: a D3D11 swap chain under the window (`SetColorSpace1` and `SetHDRMetaData` for HDR10, or DirectComposition) plays A's role. libVLC 3's own direct3d11 output in a child window would play C's, and on Windows that one can send HDR.

## Final DEV build on this Mac (`15c62f7`)

Run [46211735737](https://github.com/kslabs-apps/jaiplayer/actions/runs/46211735737),
2026-11-29, arm64, video layer on, against VLC 3.0.24 and IINA 1.5.1, method as below, two runs each,
window uncovered, on battery. No crash in any run.

| File | Player | App | Whole Mac | GPU | Memory | Start |
|---|---|---|---|---|---|---|
| 1080p60 H.264 | JaiPlayer | 18 % | 110 % | 10 % | 467 MB | 1.5 s |
| | VLC | 13 % | 91 % | 4 % | 205 MB | 1.2 s |
| | IINA | 28 % | 137 % | 61 % | 634 MB | 0.8 s |
| 4K 10-bit | JaiPlayer | 22 % | 99 % | 7 % | 661 MB | 1.2 s |
| | VLC | 12 % | 84 % | 5 % | 184 MB | 1.2 s |
| | IINA | 17 % | 91 % | 37 % | 1020 MB | 0.7 s |
| 4K60 HDR10 | JaiPlayer | 36 % | 99 % | 8 % | 642 MB | 1.3 s |
| | VLC | 17 % | 75 % | 12 % | 196 MB | 1.2 s |
| | IINA | 33 % | 102 % | 72 % | 1072 MB | 0.7 s |

- **Open:** start 1.1–1.6 s and about 650 MB at 4K, against 0.82–0.85 s and 514 MB measured for
  `fe14942` (frame path). Not measured side by side, so a regression is possible but not shown.
- **Installed (disk use):** JaiPlayer DEV 195 MB, production 1.11.3 229 MB, VLC 147 MB, IINA 196 MB.
- **By hand, layer on and off:** player buttons, speed, subtitle and audio-effects menus, seek, full
  screen and back, resize, and Quit from the menu work; text (SRT) and image (PGS) subtitles show;
  no green row on the 1080p HDR10 clip or on Sintel. Escape leaves the video for the home screen.
  A text track switched on during playback appeared a few seconds later.

## Start time and memory (2026-11-29, before the release)

Same Mac, same files (1080p60 H.264, 4K23.976 HEVC 10-bit), same method for the video layer on, off
(`JAIPLAYER_VIDEO_LAYER=0`) and production 1.11.3: time from process start to the first picture
(`JAIPLAYER_PERF` marks) and `footprint` 60 s after launch, settings restored before every launch,
1280×748 window. Medians of three runs, `15c62f7` DEV build. The earlier slower figures came from
other files and another method; **no regression against 1.11.3 shows here**.

| | Layer on | Layer off | 1.11.3 |
|---|---|---|---|
| First picture, 1080p60 | 0.89 s | 0.95 s | 1.15 s |
| First picture, 4K | 1.13 s | 0.94 s | 1.34 s |
| Memory, 1080p60 | 477 MB | 503 MB | 774 MB |
| Memory, 4K | 695 MB | 677 MB | 878 MB |

The 4K gap between layer on and off is in the time before the app's `main`, which varies with the
disk cache and run order (0.21–0.41 s); from `main` to the first picture both take 0.71–0.74 s.

**Memory with the layer on, before the fix below** (`footprint` categories, one run; MB):

| | Home screen | 1080p60 | 4K |
|---|---|---|---|
| IOSurface (window and video buffers) | 102 | 112 | 319 |
| Other graphics (unmapped, owned) | 39 | 90 | 102 |
| IOAccelerator (graphics) | 32 | 36 | 37 |
| libVLC and other native (`malloc`) | 63 | 85 | 121 |
| Java runtime's anonymous memory | 79 | 54 | 57 |
| Mapped files | 33 | 33 | 33 |
| Total | 362 | 437 | 701 |

- **Java (Native Memory Tracking, committed, not all resident; home / 1080p / 4K):** heap 260 / 54 /
  54, thread stacks 87 / 93 / 93, garbage collector 61 / 54 / 54, class-data archive 39, metaspace
  17 / 19 / 19, code cache 10 / 14 / 15; total 482 / 283 / 286 MB.
- **VideoToolbox** decodes both files (`CVPN`, `CVPP` frames; decoder surfaces belong to
  `VTDecoderXPCService`, outside the app's footprint).
- **The frame path is idle with the layer on:** its three frame buffers are never allocated (its
  callbacks are not installed) and no video textures are made.
- **Cause found:** the layer held eight frames (8 × 23.8 MB at 4K). **Fixed:** a frame is let go once
  the layer has it. Three runs each, same local release build with only the helper changed: 4K 628 →
  512 MB, 1080p 424 → 428 MB (no change); same frames shown, 0–1 skipped in both.

**Start timeline, cold launch with a file** (fixed build built locally, medians of six runs;
1080p60 / 4K, ms from process start): `main` 440 / 322, libVLC ready 562 / 444, window composed
939 / 808, media opened 940 / 808, media started 972 / 837, first picture 1066 / 972. From start of
playback to the first picture (libVLC's read-ahead and the decoder): 94 / 138 ms.

- **Plugin cache:** valid; 37 of 194 plugins are loaded at launch. 1.11.3 loads all 293, so it
  rescans them, and its libVLC is ready about 0.6 s later.

**Tried for 1.13.0, nothing kept** (2026-11-29, DEV build, M-series MacBook Air):

- **See-through blending only while video shows** (rank 1): Compose's layer made opaque on the home
  screen: footprint 313 / 267 / 295 MB against 283 / 284 / 288 MB as it is (three launches each,
  25 s after start). No gain, and the home screen now holds 62 MB of IOSurface, not 85–102.
- **Opening a command-line file while the window is built** (rank 2): the first frame reached the
  layer about 400–450 ms sooner (seven launches: 560 against 959 ms at 1080p, 608 against 1061 ms
  at 4K), but the window cannot show it before it is built (about 0.85 s), so the film's first
  0.3 s or more would play unseen with sound. Not kept; starting paused and playing on first show
  would gain only the decoder's start (about 0.1 s).
- **Drawing while the window is hidden:** nothing to build. The frame path (Windows, or the layer
  off) already draws 4 frames a second against every frame (app CPU 3–15 % hidden against 17–29 %
  visible); with the video layer macOS draws nothing for a hidden window, and handing it only two
  frames a second showed no CPU change beyond noise (two rounds), so it was dropped.

**The ranking before that work:**

| # | Change | Expected saving, and how it is known |
|---|---|---|
| 1 | Window graphics buffers: see-through blending only while video shows (home screen holds 85–102 MB of IOSurface) | About 34 MB at the home screen: layer on 364 MB against off 330 MB, one run each |
| 2 | Open the file while the window is still being composed | Up to about 90–140 ms to the first picture; read from the timeline, not tried |
| 3 | Explain the 40–60 MB of other graphics memory added during playback | Unknown |
| 4 | Shorter start of the Java runtime (0.27–0.96 s before `main`, the largest and most variable step) | Unknown; a class-data archive is already used, and turning it off could not be measured (the app's own option wins) |
| – | Serial garbage collector | None: 45 MB **more** at 4K (two runs) |
| – | Small initial heap and tight free ratios | None shown: 506 against 514 MB (two runs) |
| – | Read-ahead for local files at 100 ms | None: first picture and memory unchanged (three runs) |
| – | Starting libVLC in parallel with the window | None: it already loads on its own thread and is ready before the window |
| – | Frame pool size | None left: the layer keeps only frames in flight; the frame path needs its three |

## Stress run and recheck (2026-11-29, 1.12.0)

- **Stress, 10 minutes, video layer on** (local release build of `5e0ab5b`'s code): 396 of 396 player
  steps (seeks, pause and resume, speeds 0.5×–4×), 16 files opened into the running app, 30 full
  screen changes and 16 resizes. No crash report, no error, no hang; 60 fps at the end; Quit from
  the menu clean. 4 of 34 full screen key presses changed nothing in the first 90 s; 10 later
  presses, half of them right after opening a file, all worked, so not reproduced.
- **Memory:** 596–814 MB while the 4K and 1080p files alternated. After 30 more files and 60 s on
  the 1080p file: 456 MB against 475 MB before them, so it does not keep growing.
- **DEV build** [46225057547](https://github.com/kslabs-apps/jaiplayer/actions/runs/46225057547)
  (`9d9a815`), layer on and off: no green row on either file; text and image subtitles after a seek;
  full screen and back; Quit from the menu; no error or crash report.

## Left for later
- 4K 10-bit with subtitles needs about 1.6 GB of memory and twice the CPU of hardware decoding, because subtitles force software decoding. Drawing subtitles in the app over hardware-decoded frames would remove that, and is a larger change.

## 1.13.0 candidate against 1.12.1 (2026-11-29, `1f2fb25` against `ff8d93c`)

DEV builds, this Mac, 3 rounds alternated, medians, 1.12.1 → 1.13.0:

| File | App CPU | Memory | First frame |
|---|---|---|---|
| 1080p60 | 16.8 → 16.8 % | 445 → 444 MB | 1165 → 1209 ms |
| 4K | 21.0 → 21.5 % | 532 → 513 MB | 1035 → 1091 ms |
| 4K HDR | 33.7 → 34.1 % | 549 → 538 MB | 1010 → 1042 ms |

Every frame drawn, no crash. The new build plays web MP4 and HLS links, and picture-in-picture fills
its window and quits without a crash report. Installers grow by under 0.1 MB.
