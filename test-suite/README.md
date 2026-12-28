# JaiPlayer Test Suite

Permanent verification scripts for **JaiPlayer 1.19.0+** (Page 53, responsive UI matrix, and read-only real media checks).

## Rules

- **Only canonical emulators** (`ks-phone-36`, `ks-tv-36`, `ludo-android17`, `lumio-9-55in-tv14`). Do not create new AVDs.
- **Never touch the living-room TV (`192.168.1.7`).**
- **Read-only `~/Media`:** scripts pick the first file under `Movies`, `TV Shows`, `Songs`, or `Images` without writing next to it and without printing or committing titles/screenshots of personal media.
- **Format samples:** `~/aiDevTest/format-samples/` (`ac3-aac-2min.mkv`, `eac3-2min.mkv`, `hdr10-1080p.mp4`, `hdr10-4k.mp4`).
- **Keep `~/aiDevTest/sf-075`** intact (used by other KS-Suite checks).
- Serialize heavy Mac builds with `ks-lock.sh --build --timeout 900 --` (always `--no-daemon`, never `./gradlew --stop`).
- Serialize emulator runs with `ks-lock.sh --device emulator`.

## Scripts

1. **`responsive-matrix.sh [apk-path]`**
   Steps through all 6 canonical phone/tablet profiles on `ks-phone-36` using `adb shell wm size` and `wm density`:
   - `360x640 dp` (`720x1280 @ 320 dpi`)
   - `360x800 dp` (`720x1600 @ 320 dpi`)
   - `393x852 dp` (`1179x2556 @ 480 dpi`)
   - `412x915 dp` (`1080x2400 @ 420 dpi`)
   - Pixel 11 (`1080x2424 @ 420 dpi`)
   - Lenovo Idea Tab Pro (`1840x2944 @ 340 dpi`)

   Tests Home & Settings in **EN + HI**, font scale **1.0 + 1.3**, **portrait + landscape** where allowed, validating every UI dump with `check-dump.py` (no clipping, no overlap, no button under system bars, interactive touch targets `>= 48 dp`). Always resets `wm size`, `wm density`, `font_scale`, `user_rotation`, and app locale on exit.

2. **`check-dump.py <dump.xml> <screen_w> <screen_h> <density_dpi> [top_inset_px] [bottom_inset_px]`**
   Offline checker for `uiautomator dump` XML. Exits non-zero with exact offending nodes on any cut-off, overlap, system-bar collision, or `< 48 dp` clickable target.

3. **`real-media-check.sh [dev-app-binary]`**
   Read-only check against `~/Media` (`Movies`, `TV Shows`, `Songs`, `Images`) and `~/aiDevTest/format-samples/` (`ac3-aac-2min.mkv`, `eac3-2min.mkv`, `hdr10-1080p.mp4`, `hdr10-4k.mp4`). Confirms container parsing (`VideoShapeReader`), real-film launch without errors via `JAIPLAYER_STATE_FILE`, and verifies audio/subtitle delay, frame step, and snapshot capabilities (never logs or commits `~/Media` titles).

4. **Compose desktop matrix (`shared/src/desktopTest/kotlin/com/ks/jaiplayer/desktop/ResponsiveMatrixTest.kt`)**
   Runs inside `:shared:desktopTest` covering every phone/tablet/TV/desktop size (incl. `43"–85"` TV 5% overscan safe zone), EN + HI, Light + Dark, font scale `1.0` + `1.3`, portrait + landscape.
