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
focused_from_xml() {
  python3 -I - "$1" <<'P'
import sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("focused") != "true":
        continue
    parts = []
    seen = set()
    for d in n.iter("node"):
        for attr in ("text", "content-desc"):
            val = (d.get(attr) or "").strip()
            if val and val not in seen:
                seen.add(val)
                parts.append(val)
    label = " ".join(parts) if parts else (n.get("class") or "")
    print(label, n.get("bounds") or "")
P
}

focused() {
  A shell uiautomator dump /sdcard/crawl.xml >/dev/null 2>&1
  A pull -q /sdcard/crawl.xml "$OUT/focus.xml"
  focused_from_xml "$OUT/focus.xml"
}

# focus_matches PATTERN...: returns 0 if any focused node (or its descendants) text or content-desc matches a case-insensitive substring.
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

crawl_fail() {
  local step="$1" detail="$2"
  mkdir -p "$OUT"
  printf 'MISSING_STEP\t%s\t%s\t-\n' "$step" "$detail" >> "$OUT/findings.tsv"
  FAILS=$((${FAILS:-0} + 1))
  echo "FAIL: $step ($detail)" >&2
  return 1
}

require_focus_to() {
  local step="$1" key="$2" max="$3"; shift 3
  if focus_to "$key" "$max" "$@"; then return 0; fi
  crawl_fail "$step" "focus never matched: $*"
}

verify_required_shots() {
  local missing=0 name
  for name in home settings-close settings-check-1 open-file player; do
    if [ ! -s "$OUT/$name.png" ]; then
      mkdir -p "$OUT"
      printf 'MISSING_SHOT\t%s\t-\t-\n' "$name" >> "$OUT/findings.tsv"
      FAILS=$((${FAILS:-0} + 1))
      echo "FAIL: missing required shot $name.png" >&2
      missing=1
    fi
  done
  [ "$missing" -eq 0 ]
}

# crawl_pass: Home, Settings (walk every row until Close, Check for updates pressed twice), Open file with the test file, the player. D-pad only.
# The test file is /sdcard/Movies/aiDevTest/jp-test-clip.mp4 (aiDevTest only). Leaves the app on Home.
crawl_pass() {
  local before_fails="${FAILS:-0}"
  A shell am force-stop $PKG; A shell am start -W -n $ACTIVITY >/dev/null; sleep 3; shot home
  if require_focus_to home-open-series DOWN 6 "open series" "सीरीज़"; then shot home-open-series; fi
  if require_focus_to home-settings-focus UP 8 "settings" "सेटिंग्स"; then
    shot home-settings-focus
    k CENTER; sleep 1; shot settings

    # Walk every Settings row dynamically until focus lands on Close (or stops moving).
    local prev="" cur="" step=1 reached_close=0
    while [ "$step" -le 20 ]; do
      cur="$(focused)"
      if focus_matches "close" "बंद करें"; then
        reached_close=1
        shot settings-close
        break
      fi
      if [ -n "$prev" ] && [ "$cur" = "$prev" ]; then break; fi
      prev="$cur"
      k DOWN
      shot "settings-$step"
      step=$((step + 1))
    done
    if [ "$reached_close" -eq 0 ]; then
      crawl_fail "settings-close" "walk stopped without reaching Close"
    fi

    if require_focus_to settings-check-1 UP 20 "check for updates" "अपडेट"; then
      # On TV, pressing Up from Close can jump over Check for updates to the auto-update switch.
      if focus_matches "automatically" "अपने आप"; then
        k DOWN
      fi
      if focus_matches "check for updates" "अपडेट जांचें" && ! focus_matches "automatically" "अपने आप"; then
        k CENTER; sleep 1; shot settings-check-1
        k CENTER; sleep 1; shot settings-check-2
      elif focus_matches "check for updates" "अपडेट"; then
        k CENTER; sleep 1; shot settings-check-1
        k CENTER; sleep 1; shot settings-check-2
      else
        crawl_fail "settings-check-1" "focus left Check for updates after stepping off auto-update switch"
      fi
    fi
    if require_focus_to settings-close-return DOWN 20 "close" "बंद करें"; then
      k CENTER; sleep 1; shot home-after-settings
    fi
  fi
  if require_focus_to open-file DOWN 6 "open file" "फ़ाइल खोलें"; then
    k CENTER; sleep 2.5; shot open-file
    k CENTER; sleep 4; shot player
    k CENTER; sleep 1; shot player-controls
    k RIGHT RIGHT RIGHT; shot player-controls-right
    k BACK; sleep 1; shot home-after-player
  fi
  verify_required_shots || true
  [ "${FAILS:-0}" -eq "$before_fails" ]
}
