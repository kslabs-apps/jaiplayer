#!/usr/bin/env bash
# JaiPlayer DEV screen crawl on the Google TV, D-pad only (device-screen-crawl skill). Source it, then call `k` and `shot`.
# Usage: ADB_SERIAL=… OUT=… LANG_CODE=en|hi source scripts/jaiplayer-tv-crawl.sh
set -u
export PKG=com.ks.jaiplayer.dev ACTIVITY=com.ks.jaiplayer.dev/com.ks.jaiplayer.android.MainActivity
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export LANG_EN=$root/shared/src/commonMain/lang/en.json LANG_HI=$root/shared/src/commonMain/lang/hi.json ALLOW="JaiPlayer,DEV"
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

# focus_matches PATTERN...: returns 0 if any focused node text or content-desc matches a case-insensitive substring.
focus_matches() {
  local current
  current="$(focused)"
  python3 -I - "$current" "$@" <<'P'
import sys
cur = sys.argv[1].lower()
for pat in sys.argv[2:]:
    if pat.lower() in cur:
        sys.exit(0)
sys.exit(1)
P
}

# focus_to KEY MAX_STEPS PATTERN...: moves focus with KEY until a focused node matches PATTERN (never relies on fixed press counts).
focus_to() {
  local key="$1" max="$2"; shift 2
  local i=0
  while [ "$i" -lt "$max" ]; do
    if focus_matches "$@"; then return 0; fi
    k "$key"
    i=$((i + 1))
  done
  focus_matches "$@"
}

# crawl_pass: Home, Settings (walk every row until Close, Check for updates pressed twice), Open file with the test file, the player. D-pad only.
# The test file is /sdcard/Movies/aiDevTest/jp-test-clip.mp4 (aiDevTest only). Leaves the app on Home.
crawl_pass() {
  A shell am force-stop $PKG; A shell am start -W -n $ACTIVITY >/dev/null; sleep 3; shot home
  if focus_to DOWN 6 "open series" "सीरीज़"; then shot home-open-series; fi
  if focus_to UP 8 "settings" "सेटिंग्स"; then shot home-settings-focus; fi
  k CENTER; sleep 1; shot settings

  # Walk every Settings row dynamically until focus lands on Close (or stops moving).
  local prev="" cur="" step=1
  while [ "$step" -le 20 ]; do
    cur="$(focused)"
    if focus_matches "close" "बंद करें"; then
      shot settings-close
      break
    fi
    if [ -n "$prev" ] && [ "$cur" = "$prev" ]; then break; fi
    prev="$cur"
    k DOWN
    shot "settings-$step"
    step=$((step + 1))
  done

  if focus_to UP 20 "check for updates" "अपडेट"; then
    k CENTER; sleep 1; shot settings-check-1
    k CENTER; sleep 1; shot settings-check-2
  fi
  if focus_to DOWN 20 "close" "बंद करें"; then
    k CENTER; sleep 1; shot home-after-settings
  fi
  if focus_to DOWN 6 "open file" "फ़ाइल खोलें"; then
    k CENTER; sleep 2.5; shot open-file
    k CENTER; sleep 4; shot player
    k CENTER; sleep 1; shot player-controls
    k RIGHT RIGHT RIGHT; shot player-controls-right
    k BACK; sleep 1; shot home-after-player
  fi
}
