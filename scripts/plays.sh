#!/usr/bin/env bash
# Opens the test clip in the DEV app on one Android device and checks that it really plays: the system's media session says
# "playing", the picture changes, and after a pause the position has moved. A screenshot alone once passed while the TV had
# found no file at all (2026-12-19).
#   ADB_SERIAL=… OUT=<folder> scripts/plays.sh <clip.mp4>
# The clip goes to Movies/aiDevTest only. The device has to be unlocked. Keys go to the DEV app only, and only while it is in front.
set -u
clip="${1:?usage: plays.sh <clip>}"; PKG=com.ks.jaiplayer.dev; name="$(basename "$clip")"
export PKG ADB_SERIAL="${ADB_SERIAL:?ADB_SERIAL is not set}" OUT="${OUT:?OUT is not set}"
# shellcheck disable=SC1090
source "${CRAWL_LIB:?CRAWL_LIB is not set: start this through scripts/device-checks.sh}"   # A: stops when somebody uses the device
stop() { echo "FAIL: $*"; A shell am force-stop "$PKG"; exit 1; }
crawl_start
A shell mkdir -p /sdcard/Movies/aiDevTest && A push -q "$clip" /sdcard/Movies/aiDevTest/ || stop "the clip could not be copied"
# Some devices leave a copied file "pending", which hides it from every app, until it is scanned.
A shell content call --uri content://media --method scan_file --arg "/storage/emulated/0/Movies/aiDevTest/$name" >/dev/null 2>&1
id=""
for _ in $(seq 1 20); do
  id="$(A shell content query --uri content://media/external/video/media --projection _id:_display_name:is_pending 2>/dev/null | tr -d '\r' | sed -n "s/.*_id=\([0-9]*\), _display_name=$name, is_pending=0.*/\1/p" | head -1)"
  [ -n "$id" ] && break; sleep 0.5
done
[ -n "$id" ] || stop "the device does not show the clip to apps"
A shell am force-stop "$PKG"
A shell am start -a android.intent.action.VIEW -t video/mp4 -d "content://media/external/video/media/$id" -p "$PKG" 2>&1 | grep -i error && stop "the app does not open a video"
session() { # state and position (ms) of the DEV app's media session
  A shell dumpsys media_session | python3 -I -c '
import re, sys
for block in re.split(r"\n(?=\s+\S.* \(userId=\d+\)\n)", sys.stdin.read()):
    if re.search(r"package=" + re.escape(sys.argv[1]) + r"\s", block):
        m = re.search(r"PlaybackState \{state=\w*\(?(\d+)\)?, position=(\d+)", block)
        if m: print(m[1], m[2]); break' "$PKG"
}
state=""; pos=0
for _ in $(seq 1 30); do read -r state pos < <(session); [ "${state:-}" = 3 ] && break; sleep 0.5; done
[ "${state:-}" = 3 ] || { A exec-out screencap -p > "$OUT/plays-not.png"; stop "it does not play (state ${state:-none}), see $OUT/plays-not.png"; }
A exec-out screencap -p > "$OUT/plays-1.png"; sleep 3; A exec-out screencap -p > "$OUT/plays-2.png"
A shell dumpsys window | grep -m1 mCurrentFocus | grep -q "$PKG" || stop "another app is in front"
A shell input keyevent KEYCODE_MEDIA_PAUSE
for _ in $(seq 1 10); do read -r state pos < <(session); [ "${state:-}" = 2 ] && break; sleep 0.3; done
[ "${state:-}" = 2 ] || stop "it does not pause (state ${state:-none})"
[ "${pos:-0}" -ge 2500 ] || stop "the position did not move: $pos ms"
cmp -s "$OUT/plays-1.png" "$OUT/plays-2.png" && stop "the picture stands still"
A shell am force-stop "$PKG"
echo "plays: paused at $pos ms, the picture changes"
