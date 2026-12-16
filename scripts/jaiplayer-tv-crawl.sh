#!/usr/bin/env bash
# JaiPlayer DEV screen crawl on the Google TV, D-pad only (device-screen-crawl skill). Source it, then call `k` and `shot`.
# Usage: ADB_SERIAL=… OUT=… LANG_CODE=en|hi source scripts/jaiplayer-tv-crawl.sh
set -u
export PKG=com.ks.jaiplayer.dev ACTIVITY=com.ks.jaiplayer.dev/com.ks.jaiplayer.android.MainActivity
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export LANG_EN=$root/shared/src/commonMain/lang/en.json LANG_HI=$root/shared/src/commonMain/lang/hi.json ALLOW="JaiPlayer,DEV,KS"
if [ -z "${CRAWL_LIB:-}" ]; then
  for p in "$root/../ks-suite-private/skills/device-screen-crawl/scripts/crawl-lib.sh" "$HOME/.gemini/config/skills/device-screen-crawl/scripts/crawl-lib.sh" "$HOME/.claude/skills/device-screen-crawl/scripts/crawl-lib.sh"; do
    if [ -f "$p" ]; then CRAWL_LIB="$p"; break; fi
  done
fi
source "${CRAWL_LIB:?crawl-lib.sh not found}"
# k KEY...: D-pad keys (UP DOWN LEFT RIGHT CENTER BACK HOME), each only while the app (or a known picker) is in front.
k() {
  local key code
  for key in "$@"; do
    guard_focus
    case $key in UP|DOWN|LEFT|RIGHT) code=DPAD_$key;; CENTER) code=DPAD_CENTER;; *) code=$key;; esac
    A shell input keyevent KEYCODE_$code; sleep 0.6
  done
}
focused() { A shell uiautomator dump /sdcard/crawl.xml >/dev/null 2>&1; A pull -q /sdcard/crawl.xml "$OUT/focus.xml"; python3 -I - "$OUT/focus.xml" <<'P'
import sys,xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("focused")=="true": print(n.get("text") or n.get("content-desc") or n.get("class"), n.get("bounds"))
P
}

# crawl_pass: Home, Settings (every row, Check for updates pressed twice), Open file with the test file, the player. D-pad only.
# The test file is /sdcard/Movies/aiDevTest/jp-test-clip.mp4 (aiDevTest only). Leaves the app on Home.
crawl_pass() {
  A shell am force-stop $PKG; A shell am start -n $ACTIVITY >/dev/null; sleep 3; shot home
  k DOWN; shot home-open-series; k DOWN DOWN; shot home-recent; k UP UP UP UP UP; shot home-settings-focus
  k CENTER; sleep 1; shot settings
  for i in 1 2 3 4 5 6 7 8 9; do k DOWN; shot settings-$i; done
  k UP; k CENTER; sleep 1; shot settings-check-1; k CENTER; sleep 1; shot settings-check-2
  k DOWN CENTER; sleep 1; shot home-after-settings   # Close
  k DOWN; k CENTER; sleep 2.5; shot open-file        # Open file…
  k CENTER; sleep 4; shot player; k CENTER; sleep 1; shot player-controls
  k RIGHT RIGHT RIGHT; shot player-controls-right; k BACK; sleep 1; shot home-after-player
}
