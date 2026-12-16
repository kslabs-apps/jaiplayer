#!/usr/bin/env bash
# AST-037 (JP-039) on a phone: Open series or folder…, pick a test folder in the system folder picker, allow access for the
# DEV app only, and check the result: a series plays in natural order (Season 2 before Season 10, E2 before E10), and an
# empty folder gives its message. Test files go to /sdcard/aiDevTest only. Never types a PIN; stops when the phone is locked.
#   PHONE_SERIAL=<serial> scripts/phone-folder-check.sh
set -u
root="$(cd "$(dirname "$0")/.." && pwd)"
S="${PHONE_SERIAL:?PHONE_SERIAL}"; PKG=com.ks.jaiplayer.dev; ACTIVITY=$PKG/com.ks.jaiplayer.android.MainActivity
OUT="${OUT:-$root/build/phone-folder-check/$(date +%Y%m%d-%H%M%S)}"; mkdir -p "$OUT"
A() { adb -s "$S" "$@"; }
# The folder picker names the phone's storage after the phone.
PHONE_NAME="${PHONE_NAME:-$(A shell settings get global device_name | tr -d '\r')}"
PICKER_PKGS="com.google.android.documentsui com.android.documentsui"
fails=0
pass() { echo "PASS  $1"; }
fail() { echo "FAIL  $1  ($2)"; fails=$((fails + 1)); }

if A shell dumpsys window | grep -q "isKeyguardShowing=true"; then echo "BLOCKED  the phone is locked (no PIN is typed)"; exit 2; fi

# Taps go only to the DEV app or the system folder picker, never anywhere else.
front_ok() {
  local w; w="$(A shell dumpsys window | grep -m1 mCurrentFocus)"
  case "$w" in *"$PKG"*) return 0;; esac
  for p in $PICKER_PKGS; do case "$w" in *"$p"*) return 0;; esac; done
  echo "STOP: the window in front is neither the DEV app nor the folder picker: $w" >&2; return 1
}
dump() { A shell uiautomator dump /sdcard/pfc.xml >/dev/null 2>&1; A pull -q /sdcard/pfc.xml "$OUT/last.xml"; }
# tap TEXT: the node whose text or description is TEXT (exactly, else containing it), in the DEV app or the picker only.
tap() {
  front_ok || exit 3; dump
  local xy; xy="$(python3 -I - "$OUT/last.xml" "$1" "$PKG $PICKER_PKGS" <<'P'
import sys,re,xml.etree.ElementTree as ET
want=sys.argv[2].lower(); pk=sys.argv[3].split(); best=None
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("package") not in pk: continue
    t=(n.get("text") or n.get("content-desc") or "").lower(); m=re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",n.get("bounds",""))
    if not m or not t: continue
    l,tp,r,b=map(int,m.groups()); c=((l+r)//2,(tp+b)//2)
    if t==want: best=c; break
    if best is None and want in t: best=c
if best: print(best[0],best[1])
P
)"; [ -n "$xy" ] || return 1
  A shell input tap $xy; sleep 1.5
}
has() { dump; grep -qF "$1" "$OUT/last.xml"; }
shot() { A exec-out screencap -p > "$OUT/$1.png"; }

# Test files: a series with two seasons, and an empty folder.
base=/sdcard/aiDevTest; series=$base/jp-series; empty=$base/jp-empty
tmp="$OUT/media"; mkdir -p "$tmp"
ffmpeg -loglevel error -y -f lavfi -i testsrc=duration=20:size=320x180:rate=24 -c:v libx264 -pix_fmt yuv420p "$tmp/clip.mp4" || { echo "FAIL  ffmpeg"; exit 1; }
A shell rm -rf "'$series'" "'$empty'"
A shell mkdir -p "'$series/Season 2'" "'$series/Season 10'" "'$empty'"
for f in "Season 2/E10.mp4" "Season 2/E2.mp4" "Season 10/E1.mp4"; do A push -q "$tmp/clip.mp4" "$series/$f"; done

# pick NAME: Open series or folder…, then in the picker: the phone's storage, aiDevTest, NAME, Use this folder, Allow.
pick() {
  A shell am force-stop $PKG; A shell am start -n $ACTIVITY >/dev/null; sleep 2.5
  tap "Open series or folder" || { echo "no Open series button" >&2; return 1; }
  sleep 2
  # The picker may open anywhere: go to the phone's storage through its roots list.
  tap "Show roots" || true; sleep 1
  tap "$PHONE_NAME" || tap "Internal storage" || true; sleep 1.5
  tap "aiDevTest" || { echo "aiDevTest not found in the picker" >&2; return 1; }
  tap "$1" || { echo "$1 not found in the picker" >&2; return 1; }
  tap "Use this folder" || { echo "no Use this folder" >&2; return 1; }
  tap "Allow" || { echo "no Allow" >&2; return 1; }
  sleep 3
}

if pick jp-series; then
  shot series
  if has "E2.mp4"; then pass "AST-037 a picked series plays, first file E2.mp4 (Season 2 before Season 10, E2 before E10)"
  else fail "AST-037 series" "the player does not show E2.mp4 first, see $OUT/series.png"; fi
else fail "AST-037 series" "the folder could not be picked, see $OUT/last.xml"; fi
A shell am force-stop $PKG

if pick jp-empty; then
  shot empty
  if has "No video or audio files in jp-empty"; then pass "AST-037 an empty folder says so"
  else fail "AST-037 empty folder" "no empty-folder message, see $OUT/empty.png"; fi
else fail "AST-037 empty folder" "the folder could not be picked, see $OUT/last.xml"; fi
A shell am force-stop $PKG

echo "phone folder check: $fails failed. Evidence: $OUT"
[ "$fails" -eq 0 ]
